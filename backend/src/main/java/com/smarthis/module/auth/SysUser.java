package com.smarthis.module.auth;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("sys_user")
public class SysUser {
    @TableId(type = IdType.AUTO)
    public Long id;

    public String username;
    @com.fasterxml.jackson.annotation.JsonIgnore public String passwordHash;
    public String realName;
    public String role;
    public String phone;
    public Long deptId;
    public String onDutyStatus;
    @com.fasterxml.jackson.annotation.JsonIgnore public java.time.LocalDate dutyDate;

    @com.fasterxml.jackson.annotation.JsonGetter("onDutyStatus")
    public String effectiveDuty() {
        if (("DOCTOR".equals(role) || "TECH".equals(role))
                && !java.time.LocalDate.now().equals(dutyDate)) return "OFF_DUTY";
        return onDutyStatus;
    }

    public Boolean enabled;
    public Boolean pendingReview;
    @com.fasterxml.jackson.annotation.JsonIgnore public Integer credentialVersion;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
