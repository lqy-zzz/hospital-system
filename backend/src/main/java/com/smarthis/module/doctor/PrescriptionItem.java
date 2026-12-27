package com.smarthis.module.doctor;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;

@TableName("prescription_item")
public class PrescriptionItem {
    @TableId(type = IdType.AUTO)
    public Long id;

    public Long prescriptionId;
    public Long drugId;
    public String drugName;
    public Integer qty;
    public BigDecimal unitPrice;
    public String dosageUsage;
    public BigDecimal subtotal;
}
