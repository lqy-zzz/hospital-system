package com.smarthis.module.audit;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("drug_audit_rule")
public class DrugAuditRule {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String ruleCode;
    public String ruleType;
    public String severity;
    public String targetA;
    public String targetB;
    public String reason;
    public String suggestion;
    public Boolean enabled;
}
