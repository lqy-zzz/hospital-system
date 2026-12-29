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
        if ("OUTPATIENT".equals(input.deptType) && input.id == null) {
            require(
                    input.floorNo == null || input.floorNo >= 1 && input.floorNo <= 99,
                    400,
                    "门诊楼层需在 1 至 99 之间");
            require(
                    departments.selectCount(new QueryWrapper<Department>().eq("name", input.name))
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
        input.createdAt = null;
        if (input.id == null) departments.insert(input);
        else changed(departments.updateById(input));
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
                                        "select 1 from sys_user u where u.id=doctor_schedule.doctor_id and"
                                            + " u.enabled=1 and u.role='DOCTOR' and"
                                            + " u.dept_id=doctor_schedule.dept_id")
                                .orderByAsc("id"));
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
        var names =
                users.selectBatchIds(ids).stream()
                        .collect(java.util.stream.Collectors.toMap(u -> u.id, u -> u.realName));
        list.forEach(slot -> slot.doctorName = names.get(slot.doctorId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DoctorSchedule schedule(Slot input) {
        require(input.totalQuota() <= 10000, 400, "总号源需为 1–10000 的整数");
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
        var department = found(departments.selectById(input.deptId()));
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
        var slot = new DoctorSchedule();
        slot.doctorId = input.doctorId();
        slot.deptId = input.deptId();
        slot.workDate = input.workDate();
        slot.timeSlot = input.timeSlot();
        slot.totalQuota = slot.remainQuota = input.totalQuota();
        slot.regFee = input.regFee();
        slots.insert(slot);
        var created = slots.selectById(slot.id);
        created.doctorName = doctor.realName;
        return created;
    }
}
