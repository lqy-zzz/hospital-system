package com.smarthis.module.registration;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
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
    public LocalDateTime checkedInAt;
    public LocalDateTime consultStart;
    public LocalDateTime consultEnd;
    public LocalDateTime createdAt;
}
