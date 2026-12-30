package com.smarthis.module.scheduling;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("exam_schedule_plan")
public class ExamSchedulePlan {
    @TableId(type = IdType.AUTO)
    public Long id;

    public Long examOrderId;
    public Integer stepOrder;
    public Integer inputOrder;
    public java.time.LocalDateTime finishedAt;
    public String examCode;
    public String examName;
    public java.math.BigDecimal orderPrice;
    public Long deptId;
    public Integer floorNo;
    public Integer queueAhead;
    public Integer walkMinutes;
    public Integer waitMinutes;
    public Integer serviceMinutes;
    public Integer startOffsetMin;
    public Integer endOffsetMin;
    public String reason;
    public Long technicianId;
    public java.time.LocalDateTime arrivedAt;
    public java.time.LocalDateTime missedAt;
    public java.time.LocalDateTime calledAt;
    public String reportText;
    public String status;
}
