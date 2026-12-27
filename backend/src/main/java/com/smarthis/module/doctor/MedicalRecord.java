package com.smarthis.module.doctor;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("medical_record")
public class MedicalRecord {
    @TableId(type = IdType.AUTO)
    public Long id;

    public Long regId;
    public Long patientId;
    public Long doctorId;
    public String chiefComplaint;
    public String presentIllness;
    public String diagnosis;
    public String advice;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
