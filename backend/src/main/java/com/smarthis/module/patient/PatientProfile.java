package com.smarthis.module.patient;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("patient_profile")
public class PatientProfile {
    @TableId(type = IdType.AUTO)
    public Long id;

    public Long userId;
    public String patientNo;
    public String name;
    public String gender;
    public LocalDate birthDate;
    public String phone;
    public String idCardMasked;
    public String allergyTags;
    public String bloodType;
    public String emergencyNote;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
