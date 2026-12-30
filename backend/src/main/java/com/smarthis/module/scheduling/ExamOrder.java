package com.smarthis.module.scheduling;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("exam_order")
public class ExamOrder {
    @TableId(type = IdType.AUTO)
    public Long id;

    public java.time.LocalDate appointmentDate;
    public BigDecimal refundAmount;
    public String orderNo;
    public Long regId;
    public Long patientId;
    public Long doctorId;
    public BigDecimal totalAmount;
    public Integer naiveMinutes;
    public Integer optimizedMinutes;
    public Integer savedMinutes;
    public String status;
    public LocalDateTime createdAt;
}
