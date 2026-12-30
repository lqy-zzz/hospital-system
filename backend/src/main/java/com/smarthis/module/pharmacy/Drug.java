package com.smarthis.module.pharmacy;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("drug")
public class Drug {
    @TableId(type = IdType.AUTO)
    public Long id;

    public record Batch(String batchNo, java.time.LocalDate expiresOn, int remaining) {}

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    public java.util.List<Batch> batches;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    public int expiredQty;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    public int nearExpiryQty;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    public int usableQty;

    public String drugCode;
    public String name;
    public String category;
    public String pharmacyType;
    public String spec;
    public String unit;
    public BigDecimal price;
    public Integer maxSingleDose;
    public Integer stockQty;
    public Integer safetyStock;
    public Integer version;
    public Boolean enabled;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
