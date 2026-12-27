package com.smarthis.module.scheduling;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("exam_dependency")
public class ExamDependency {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String beforeExamCode;
    public String afterExamCode;
    public Integer minGapMinutes;
    public String reason;
}
