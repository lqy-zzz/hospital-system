package com.smarthis.module.resource;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DoctorScheduleMapper extends BaseMapper<DoctorSchedule> {
    @Update(
            """
UPDATE doctor_schedule SET status = CASE WHEN remain_quota = 1 THEN 'FULL' ELSE 'OPEN' END,
    remain_quota = remain_quota - 1, version = version + 1
WHERE id = #{id} AND status = 'OPEN' AND remain_quota >= 1 AND version = #{version}
  AND EXISTS (SELECT 1 FROM department d WHERE d.id = doctor_schedule.dept_id
              AND d.enabled = 1 AND d.dept_type = 'OUTPATIENT')
  AND EXISTS (SELECT 1 FROM sys_user u WHERE u.id = doctor_schedule.doctor_id
              AND u.enabled = 1 AND u.role = 'DOCTOR' AND u.dept_id = doctor_schedule.dept_id
              AND (doctor_schedule.work_date > CURRENT_DATE OR
                   (doctor_schedule.work_date = CURRENT_DATE AND u.on_duty_status='ON_DUTY' AND u.duty_date=CURRENT_DATE)))
""")
    int book(long id, int version);

    @Update(
            """
UPDATE doctor_schedule SET status = CASE WHEN status = 'FULL' THEN 'OPEN' ELSE status END,
    remain_quota = remain_quota + 1, version = version + 1
WHERE id = #{id} AND remain_quota < total_quota AND version = #{version}
""")
    int release(long id, int version);
}
