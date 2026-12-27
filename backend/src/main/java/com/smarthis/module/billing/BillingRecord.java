package com.smarthis.module.billing;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_record")
public class BillingRecord {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String billNo;
    public Long regId;
    public Long patientId;
    public String bizType;
    public Long bizId;
    public BigDecimal amount;
    public String payMethod;
    public String status;
    public Long cashierId;
    public LocalDateTime paidAt;
    public LocalDateTime createdAt;
}
