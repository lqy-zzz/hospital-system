package com.smarthis.module.registration;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.billing.*;
import com.smarthis.module.patient.*;
import com.smarthis.module.resource.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
public class RegistrationServiceImpl implements RegistrationService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.smarthis.module.resource.ClinicHours hours;

    private final RegistrationMapper records;
    private final DoctorScheduleMapper schedules;
    private final PatientProfileMapper patients;
    private final BillingRecordMapper bills;
    private final com.smarthis.module.auth.SysUserMapper users;
    private final JdbcClient db;

    public RegistrationServiceImpl(
            RegistrationMapper records,
            DoctorScheduleMapper schedules,
            PatientProfileMapper patients,
            BillingRecordMapper bills,
            com.smarthis.module.auth.SysUserMapper users,
            JdbcClient db) {
        this.records = records;
        this.schedules = schedules;
        this.patients = patients;
        this.bills = bills;
        this.users = users;
        this.db = db;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Registration book(long patientId, long scheduleId) {
        // 同一患者不论挂哪个科、哪位医生，均先在档案行串行化，再检查日期和时段。
        found(
                db.sql("select id from patient_profile where id=? for update")
                        .param(patientId)
                        .query(Long.class)
                        .optional()
                        .orElse(null));
        var profile = found(patients.selectById(patientId));
        if (profile.userId != null) {
            // 与账号删除互斥。窗口单独建档的患者无需登录账号。
            require(
                    db.sql("select id from sys_user where id=? and enabled=1 for update")
                            .param(profile.userId)
                            .query(Long.class)
                            .optional()
                            .isPresent(),
                    409,
                    "患者账号已失效，请重新核对档案");
        }
        var slot = found(schedules.selectById(scheduleId));
        hours.check(slot.id);
        // 同日挂号与暂停、离岗共用医生行锁。正在接诊不影响下一位患者排队。
        if (slot.workDate.equals(hours.now().toLocalDate())) {
            require(
                    db.sql(
                                    """
select id from sys_user where id=? and role='DOCTOR' and dept_id=?
and enabled=1 and pending_review=0 and on_duty_status='ON_DUTY'
and duty_date=current_date for update
""")
                            .params(slot.doctorId, slot.deptId)
                            .query(Long.class)
                            .optional()
                            .isPresent(),
                    409,
                    "该医生今日未打卡或已暂停接诊，请选择其他在岗医生或预约其他日期");
        }
        require(
                db.sql(
                                """
select r.id from registration r join doctor_schedule s on s.id=r.schedule_id
where r.patient_id=? and r.status in ('WAITING','IN_CONSULT','WAIT_EXAM','RETURN_WAIT')
and s.work_date=? and s.time_slot=? limit 1
""")
                        .params(patientId, slot.workDate, slot.timeSlot)
                        .query(Long.class)
                        .optional()
                        .isEmpty(),
                409,
                "该患者在本日此时段已有有效挂号，请先完成就诊或退号");
        changed(schedules.book(scheduleId, slot.version));
        var reg = new Registration();
        reg.regNo = Actor.number("R");
        reg.patientId = patientId;
        reg.scheduleId = scheduleId;
        reg.doctorId = slot.doctorId;
        reg.deptId = slot.deptId;
        reg.regFee = slot.regFee;
        reg.status = "WAITING";
        reg.triagePriority = "NORMAL";
        reg.checkedInAt = LocalDateTime.now();
        int last =
                db.sql("select coalesce(max(queue_number),0) from registration where schedule_id=?")
                        .param(scheduleId)
                        .query(Integer.class)
                        .single();
        reg.queueNumber = Math.max(last, slot.totalQuota - slot.remainQuota) + 1;
        records.insert(reg);
        bills.create(reg, "REG", reg.id, reg.regFee);
        return attach(reg, slot);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Registration cancel(long id) {
        var reg = found(records.selectById(id));
        authorize(reg.patientId);
        changed(
                db.sql("update registration set status='CANCELLED' where id=? and status='WAITING'")
                        .param(id)
                        .update());
        var slot = found(schedules.selectById(reg.scheduleId));
        changed(schedules.release(slot.id, slot.version));
        // 挂号单已持有行锁。未实收的账单随挂号作废，保留原始状态，不产生虚假退款。
        var bill =
                found(
                        bills.selectOne(
                                new QueryWrapper<BillingRecord>()
                                        .eq("biz_type", "REG")
                                        .eq("biz_id", id)
                                        .last("FOR UPDATE")));
        if ("PAID".equals(bill.status)) {
            changed(
                    db.sql(
                                    "update billing_record set status='REFUNDED' where id=? and"
                                            + " status='PAID'")
                            .param(bill.id)
                            .update());
        } else {
            require("UNPAID".equals(bill.status), 409, "挂号账单状态异常");
        }
        return attach(records.selectById(id), slot);
    }

    @Override
    public List<Registration> mine() {
        var profile =
                found(
                        patients.selectOne(
                                new QueryWrapper<PatientProfile>().eq("user_id", Actor.id())));
        var list =
                records.selectList(
                        new QueryWrapper<Registration>()
                                .eq("patient_id", profile.id)
                                .orderByDesc("id"));
        if (list.isEmpty()) return list;
        var slotIds =
                list.stream()
                        .map(reg -> reg.scheduleId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        var slotMap =
                slotIds.isEmpty()
                        ? Map.<Long, DoctorSchedule>of()
                        : schedules.selectBatchIds(slotIds).stream()
                                .collect(java.util.stream.Collectors.toMap(s -> s.id, s -> s));
        list.forEach(reg -> attach(reg, slotMap.get(reg.scheduleId)));
        return list;
    }

    // 挂号单本身只存 ID，这里补上就诊日期、时段与医生姓名，前端无需再按 ID 猜
    private Registration attach(Registration reg, DoctorSchedule slot) {
        if (reg == null || slot == null) return reg;
        reg.workDate = slot.workDate;
        reg.timeSlot = slot.timeSlot;
        var doctor = slot.doctorId == null ? null : users.selectById(slot.doctorId);
        reg.doctorName = doctor == null ? null : doctor.realName;
        return reg;
    }

    @Override
    public void authorize(long patientId) {
        if (Actor.is("PATIENT"))
            require(
                    Objects.equals(found(patients.selectById(patientId)).userId, Actor.id()),
                    403,
                    "仅限本人");
    }
}
