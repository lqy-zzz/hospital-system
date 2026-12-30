package com.smarthis.module.patient;

import com.smarthis.module.doctor.*;
import com.smarthis.module.registration.*;
import com.smarthis.module.scheduling.*;

import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.*;

public interface PatientService {
    record Profile(
            @NotBlank String name,
            @NotNull @Pattern(regexp = "MALE|FEMALE|OTHER") String gender,
            LocalDate birthDate,
            String phone,
            String allergyTags,
            String bloodType,
            String emergencyNote,
            String idCardMasked) {}

    /** 检索列表只暴露窗口核对所需的必要字段，证件号始终为脱敏值。 */
    record Summary(
            long id,
            String patientNo,
            String name,
            String gender,
            LocalDate birthDate,
            String phone,
            String idCardMasked,
            String allergyTags,
            boolean canDetail,
            List<String> activeSlotsToday) {}

    record History(
            List<Registration> registrations,
            List<MedicalRecord> records,
            List<Prescription> prescriptions,
            List<ExamOrder> exams) {}

    List<Summary> search(String keyword);

    PatientProfile detail(long id);

    PatientProfile create(Profile input);

    PatientProfile update(long id, Profile input);

    History history(long id);
}
