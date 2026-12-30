package com.smarthis.module.doctor;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("prescription")
public class Prescription {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String rxNo;
    public Long regId;
    public Long patientId;
    public Long doctorId;
    public BigDecimal totalAmount;
    public String auditStatus;
    public String auditSummary;
    public Long reviewedBy;
    public java.time.LocalDateTime reviewedAt;
    public String reviewNote;
    public Long replacesId;
    public String status;
    public String pharmacyType;
    public Integer doseCount;
    public String preparation;
    public Long dispensedBy;
    public LocalDateTime dispensedAt;
    public LocalDateTime createdAt;
}
