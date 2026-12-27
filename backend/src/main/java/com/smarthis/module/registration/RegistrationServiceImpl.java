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
    private final RegistrationMapper records;
    private final DoctorScheduleMapper schedules;
    private final PatientProfileMapper patients;
    private final BillingRecordMapper bills;
    private final JdbcClient db;

    public RegistrationServiceImpl(
            RegistrationMapper records,
            DoctorScheduleMapper schedules,
            PatientProfileMapper patients,
            BillingRecordMapper bills,
            JdbcClient db) {
        this.records = records;
        this.schedules = schedules;
        this.patients = patients;
        this.bills = bills;
        this.db = db;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Registration book(long patientId, long scheduleId) {
        found(patients.selectById(patientId));
        var slot = found(schedules.selectById(scheduleId));
        require(!slot.workDate.isBefore(LocalDate.now()), 409, "排班已过期");
        changed(schedules.book(scheduleId, slot.version));
        var reg = new Registration();
        reg.regNo = Actor.number("R");
        reg.patientId = patientId;
        reg.scheduleId = scheduleId;
        reg.doctorId = slot.doctorId;
        reg.deptId = slot.deptId;
        reg.regFee = slot.regFee;
        reg.status = "WAITING";
        reg.checkedInAt = LocalDateTime.now();
        int last =
                db.sql("select coalesce(max(queue_number),0) from registration where schedule_id=?")
                        .param(scheduleId)
                        .query(Integer.class)
                        .single();
        reg.queueNumber = Math.max(last, slot.totalQuota - slot.remainQuota) + 1;
        records.insert(reg);
        bills.create(reg, "REG", reg.id, reg.regFee);
        return reg;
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
        return records.selectById(id);
    }

    @Override
    public List<Registration> mine() {
        var profile =
                found(
                        patients.selectOne(
                                new QueryWrapper<PatientProfile>().eq("user_id", Actor.id())));
        return records.selectList(
                new QueryWrapper<Registration>().eq("patient_id", profile.id).orderByDesc("id"));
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
