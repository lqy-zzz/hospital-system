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
            String emergencyNote) {}

    record History(
            List<Registration> registrations,
            List<MedicalRecord> records,
            List<Prescription> prescriptions,
            List<ExamOrder> exams) {}

    List<PatientProfile> search(String keyword);

    PatientProfile detail(long id);

    PatientProfile create(Profile input);

    PatientProfile update(long id, Profile input);

    History history(long id);
}
