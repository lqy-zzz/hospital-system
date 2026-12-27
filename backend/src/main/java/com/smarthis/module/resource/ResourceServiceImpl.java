package com.smarthis.module.resource;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;

import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

@Service
public class ResourceServiceImpl implements ResourceService {
    private final DepartmentMapper departments;
    private final DoctorScheduleMapper slots;
    private final com.smarthis.module.auth.SysUserMapper users;

    public ResourceServiceImpl(
            DepartmentMapper departments,
            DoctorScheduleMapper slots,
            com.smarthis.module.auth.SysUserMapper users) {
        this.departments = departments;
        this.slots = slots;
        this.users = users;
    }

    @Override
    public List<Department> departments() {
        return departments.selectList(new QueryWrapper<Department>().orderByAsc("id"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Department save(Department input) {
        require(
                input.name != null
                        && input.code != null
                        && input.deptType != null
                        && Set.of("OUTPATIENT", "EXAM", "PHARMACY", "CASHIER")
                                .contains(input.deptType),
                400,
                "请填写有效科室信息");
        require(
                (input.avgServiceMinutes == null
                                || input.avgServiceMinutes > 0 && input.avgServiceMinutes <= 1440)
                        && (input.currentQueueCount == null
                                || input.currentQueueCount >= 0 && input.currentQueueCount <= 10000)
                        && (input.zoneIndex == null
                                || input.zoneIndex >= 1 && input.zoneIndex <= 10),
                400,
                "排队或分区参数无效");
        input.createdAt = null;
        if (input.id == null) departments.insert(input);
        else changed(departments.updateById(input));
        return departments.selectById(input.id);
    }

    @Override
    public List<DoctorSchedule> schedules(LocalDate date, Long deptId) {
        return slots.selectList(
                new QueryWrapper<DoctorSchedule>()
                        .eq("work_date", date == null ? LocalDate.now() : date)
                        .eq(deptId != null, "dept_id", deptId)
                        .inSql(
                                "dept_id",
                                "select id from department where enabled=1 and"
                                    + " dept_type='OUTPATIENT'")
                        .exists(
                                "select 1 from sys_user u where u.id=doctor_schedule.doctor_id and"
                                    + " u.enabled=1 and u.role='DOCTOR' and"
                                    + " u.dept_id=doctor_schedule.dept_id")
                        .orderByAsc("id"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DoctorSchedule schedule(Slot input) {
        var doctor = found(users.selectById(input.doctorId()));
        require(
                "DOCTOR".equals(doctor.role)
                        && doctor.enabled
                        && Objects.equals(doctor.deptId, input.deptId()),
                400,
                "医生与科室不匹配");
        var department = found(departments.selectById(input.deptId()));
        require(department.enabled && "OUTPATIENT".equals(department.deptType), 409, "请选择开放的门诊科室");
        var slot = new DoctorSchedule();
        slot.doctorId = input.doctorId();
        slot.deptId = input.deptId();
        slot.workDate = input.workDate();
        slot.timeSlot = input.timeSlot();
        slot.totalQuota = slot.remainQuota = input.totalQuota();
        slot.regFee = input.regFee();
        slots.insert(slot);
        return slots.selectById(slot.id);
    }
}
