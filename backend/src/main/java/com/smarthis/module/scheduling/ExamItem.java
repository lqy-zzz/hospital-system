package com.smarthis.module.scheduling;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;

@TableName("exam_item")
public class ExamItem {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String examCode;
    public String category;
    public String name;
    public Long deptId;
    public Integer durationMinutes;
    public Integer prepMinutes;
    public Boolean requiresFasting;
    public BigDecimal price;
    public Boolean enabled;
}
