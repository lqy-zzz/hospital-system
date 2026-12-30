package com.smarthis.module.resource;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("doctor_schedule")
public class DoctorSchedule {
    @TableId(type = IdType.AUTO)
    public Long id;

    public Long doctorId;
    public Long deptId;
    public LocalDate workDate;
    public String timeSlot;
    public Integer totalQuota;
    public Integer remainQuota;
    public BigDecimal regFee;
    public String status;
    public Integer version;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;

    // 回填展示用，非表字段：前端无需再靠账号 ID 猜医生姓名
    @TableField(exist = false)
    public String doctorName;

    @TableField(exist = false)
    public String doctorOnDutyStatus;

    @TableField(exist = false)
    public boolean expired;

    @TableField(exist = false)
    public boolean dutyRequired;

    @TableField(exist = false)
    public String endTime;
}
