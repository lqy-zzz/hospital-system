package com.smarthis.module.resource;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("department")
public class Department {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String code;
    public String name;
    public String deptType;
    public String building;
    public Integer floorNo;
    public Integer zoneIndex;
    public Integer avgServiceMinutes;
    public Integer amMinutes;
    public Integer pmMinutes;
    public Integer returnPercent;
    public Integer currentQueueCount;
    public Boolean enabled;
    public LocalDateTime createdAt;
}
