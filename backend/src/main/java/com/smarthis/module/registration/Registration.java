package com.smarthis.module.registration;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("registration")
public class Registration {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String regNo;
    public Long patientId;
    public Long scheduleId;
    public Long deptId;
    public Long doctorId;
    public Integer queueNumber;
    public BigDecimal regFee;
    public String status;
    public String triagePriority;
    public LocalDateTime checkedInAt;
    public LocalDateTime consultStart;
    public LocalDateTime consultEnd;
    public LocalDateTime createdAt;

    // 以下三项随挂号单回填，便于前端展示「哪天哪个时段、哪位医生」，非表字段
    @TableField(exist = false)
    public LocalDate workDate;

    @TableField(exist = false)
    public String timeSlot;

    @TableField(exist = false)
    public String doctorName;
}
