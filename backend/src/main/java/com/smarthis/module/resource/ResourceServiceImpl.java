package com.smarthis.module.resource;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.auth.SysUser;

import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

@Service
public class ResourceServiceImpl implements ResourceService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.smarthis.module.resource.ClinicHours hours;

    private final DepartmentMapper departments;
    private final DoctorScheduleMapper slots;
    private final RosterService roster;
    private final org.springframework.jdbc.core.simple.JdbcClient db;
    private final com.smarthis.module.auth.SysUserMapper users;

    public ResourceServiceImpl(
            DepartmentMapper departments,
            DoctorScheduleMapper slots,
            com.smarthis.module.auth.SysUserMapper users,
            RosterService roster,
            org.springframework.jdbc.core.simple.JdbcClient db) {
        this.roster = roster;
        this.db = db;
        this.departments = departments;
        this.slots = slots;
        this.users = users;
    }

    private Department lock(long id) {
        return found(
                departments.selectOne(
                        new QueryWrapper<Department>().eq("id", id).last("for update")));
    }

    public static void fillOutpatientCounts(
            org.springframework.jdbc.core.simple.JdbcClient db, List<Department> result) {
        var waiting = new HashMap<Long, Integer>();
        db.sql(
                        """
select r.dept_id,count(distinct r.patient_id) from registration r join doctor_schedule s on s.id=r.schedule_id
join billing_record b on b.biz_type='REG' and b.biz_id=r.id and b.status='PAID'
where (r.status='WAITING' and s.work_date=current_date) or r.status='RETURN_WAIT' group by r.dept_id
""")
                .query(
                        rs -> {
                            while (rs.next()) waiting.put(rs.getLong(1), rs.getInt(2));
                            return true;
                        });
        for (var d : result)
            if ("OUTPATIENT".equals(d.deptType))
                d.currentQueueCount = waiting.getOrDefault(d.id, 0);
    }

    @Override
    public List<Department> departments() {
        var result = departments.selectList(new QueryWrapper<Department>().orderByAsc("id"));
        fillOutpatientCounts(db, result);
        if (Actor.is("PATIENT")) {
            var counts = com.smarthis.module.scheduling.ExamQueues.counts(db, 0);
            for (var d : result)
                if ("EXAM".equals(d.deptType)) d.currentQueueCount = counts.getOrDefault(d.id, 0);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Department save(Department input) {
        if (input.name != null) input.name = input.name.strip();
        require(
                input.name != null && !input.name.isEmpty() && input.name.length() <= 60,
                400,
                "科室名称需为 1 至 60 个字符");
        if (input.building != null) {
            input.building = input.building.strip();
            require(
                    !input.building.isEmpty() && input.building.length() <= 30,
                    400,
                    "楼栋名称需为 1 至 30 个字符");
        }
        boolean resume = false;
        if (input.id != null) {
            var current = lock(input.id);
            require(
                    Objects.equals(current.deptType, input.deptType)
                            && (input.code == null || current.code.equals(input.code)),
                    400,
                    "不能更改科室类别或编码");
            input.code = current.code;
            if ("OUTPATIENT".equals(current.deptType)) {
                resume = !current.enabled && Boolean.TRUE.equals(input.enabled);
                if (current.enabled && Boolean.FALSE.equals(input.enabled)) {
                    db.sql(
                                    "select id from doctor_schedule where dept_id=? and"
                                            + " work_date>=current_date for update")
                            .param(input.id)
                            .query(Long.class)
                            .list();
                    require(
                            db.sql(
                                            """
select id from registration where dept_id=? and (status in ('WAITING','IN_CONSULT','WAIT_EXAM','RETURN_WAIT')
or exists(select 1 from prescription p where p.reg_id=registration.id and p.status in ('PENDING_REVIEW','RETURNED')))
limit 1 for update
""")
                                    .param(input.id)
                                    .query(Long.class)
                                    .optional()
                                    .isEmpty(),
                            409,
                            "该门诊仍有候诊或接诊中的患者，请先完成接诊或处理退号");
                }
            }
        }
        if ("OUTPATIENT".equals(input.deptType)) {
            require(
                    input.floorNo == null || input.floorNo >= 1 && input.floorNo <= 99,
                    400,
                    "门诊楼层需在 1 至 99 之间");
            require(
                    departments.selectCount(
                                    new QueryWrapper<Department>()
                                            .eq("name", input.name)
                                            .ne(input.id != null, "id", input.id))
                            == 0,
                    409,
                    "已有同名科室，请核对门诊名称");
            if (input.code == null) {
                // 同名创建请求生成相同编码，由数据库唯一约束兜底。
                input.code =
                        UUID.nameUUIDFromBytes(
                                        input.name
                                                .toUpperCase(Locale.ROOT)
                                                .getBytes(StandardCharsets.UTF_8))
                                .toString()
                                .replace("-", "");
            }
        }
        require(
                input.code != null
                        && !input.code.isBlank()
                        && input.code.length() <= 32
                        && input.deptType != null
                        && Set.of("OUTPATIENT", "EXAM", "PHARMACY", "CASHIER")
                                .contains(input.deptType),
                400,
                "请填写有效科室信息");
        require(
                departments.selectCount(
                                new QueryWrapper<Department>()
                                        .eq("code", input.code)
                                        .ne(input.id != null, "id", input.id))
                        == 0,
                409,
                "科室编码已存在");
        require(
                (input.avgServiceMinutes == null
                                || input.avgServiceMinutes > 0 && input.avgServiceMinutes <= 1440)
                        && (input.currentQueueCount == null
                                || input.currentQueueCount >= 0 && input.currentQueueCount <= 10000)
                        && (input.zoneIndex == null
                                || input.zoneIndex >= 1 && input.zoneIndex <= 10),
                400,
                "排队或分区参数无效");
        require(
                (input.amMinutes == null || input.amMinutes >= 30 && input.amMinutes <= 300)
                        && (input.pmMinutes == null
                                || input.pmMinutes >= 30 && input.pmMinutes <= 240)
                        && (input.returnPercent == null
                                || input.returnPercent >= 0 && input.returnPercent <= 50),
                400,
                "请核对上下午时长和复诊预留比例");
        input.createdAt = null;
        if (input.id == null) departments.insert(input);
        else changed(departments.updateById(input));
        if (resume) roster.fill(input.id, LocalDate.now());
        return departments.selectById(input.id);
    }

    @Override
    public List<DoctorSchedule> schedules(LocalDate date, Long deptId) {
        var list =
                slots.selectList(
                        new QueryWrapper<DoctorSchedule>()
                                .eq("work_date", date == null ? LocalDate.now() : date)
                                .eq(deptId != null, "dept_id", deptId)
                                .inSql(
                                        "dept_id",
                                        "select id from department where enabled=1 and"
                                                + " dept_type='OUTPATIENT'")
                                .exists(
                                        "select 1 from sys_user u where"
                                            + " u.id=doctor_schedule.doctor_id and u.enabled=1 and"
                                            + " u.role='DOCTOR' and"
                                            + " u.dept_id=doctor_schedule.dept_id")
                                .orderByAsc("id"));
        var units =
                departments.selectList(null).stream()
                        .collect(java.util.stream.Collectors.toMap(d -> d.id, d -> d));
        var now = hours.now();
        for (var slot : list) {
            var unit = units.get(slot.deptId);
            var end = ClinicHours.end(slot.timeSlot, unit.amMinutes, unit.pmMinutes);
            slot.endTime = end.toString();
            slot.expired = ClinicHours.expired(slot.workDate, end, now);
            slot.dutyRequired = slot.workDate.equals(now.toLocalDate());
        }
        attachDoctorNames(list);
        return list;
    }

    // 一次批量取回姓名，避免前端对非种子医生只能显示「医生 #id」
    private void attachDoctorNames(List<DoctorSchedule> list) {
        var ids =
                list.stream()
                        .map(slot -> slot.doctorId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        if (ids.isEmpty()) return;
        var doctors =
                users.selectBatchIds(ids).stream()
                        .collect(java.util.stream.Collectors.toMap(u -> u.id, u -> u));
        for (var slot : list) {
            var doctor = doctors.get(slot.doctorId);
            if (doctor != null) {
                slot.doctorName = doctor.realName;
                slot.doctorOnDutyStatus = doctor.effectiveDuty();
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DoctorSchedule schedule(Slot input) {
        require(input.totalQuota() <= 10000, 400, "总号源需为 1–10000 的整数");
        var department = lock(input.deptId());
        var doctor =
                found(
                        users.selectOne(
                                new QueryWrapper<SysUser>()
                                        .eq("id", input.doctorId())
                                        .last("for update")));
        require(
                "DOCTOR".equals(doctor.role)
                        && doctor.enabled
                        && Objects.equals(doctor.deptId, input.deptId()),
                400,
                "医生与科室不匹配");
        require(department.enabled && "OUTPATIENT".equals(department.deptType), 409, "请选择开放的门诊科室");
        require(
                slots.selectCount(
                                new QueryWrapper<DoctorSchedule>()
                                        .eq("doctor_id", input.doctorId())
                                        .eq("work_date", input.workDate())
                                        .eq("time_slot", input.timeSlot()))
                        == 0,
                409,
                "该医生同日同时段已有排班，请调整日期或时段后重新提交");
        var end = ClinicHours.end(input.timeSlot(), department.amMinutes, department.pmMinutes);
        require(!ClinicHours.expired(input.workDate(), end, hours.now()), 409, "该班次已结束，请调整出诊日期或时段");
        var slot = new DoctorSchedule();
        slot.doctorId = input.doctorId();
        slot.deptId = input.deptId();
        slot.workDate = input.workDate();
        slot.timeSlot = input.timeSlot();
        slot.totalQuota = slot.remainQuota = input.totalQuota();
        slot.regFee = input.regFee();
        slots.insert(slot);
        var created = slots.selectById(slot.id);
        created.endTime = end.toString();
        created.expired = false;
        created.dutyRequired = created.workDate.equals(hours.now().toLocalDate());
        created.doctorName = doctor.realName;
        created.doctorOnDutyStatus = doctor.effectiveDuty();
        return created;
    }
}
