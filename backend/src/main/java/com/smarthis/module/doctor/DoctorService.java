package com.smarthis.module.doctor;

import com.smarthis.module.audit.AuditService;
import com.smarthis.module.registration.*;
import com.smarthis.module.scheduling.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.*;

public interface DoctorService {
    record Duty(@NotNull @Pattern(regexp = "ON_DUTY|PAUSED|OFF_DUTY") String onDutyStatus) {}

    record Summary(long completed, long waiting, int remainQuota) {}

    record Note(
            @Positive long regId,
            @NotBlank String chiefComplaint,
            String presentIllness,
            @NotBlank String diagnosis,
            String advice) {}

    record Line(@Positive long drugId, @Positive int qty, @NotBlank String dosageUsage) {}

    record Rx(
            @Positive long regId,
            @Positive Long replacesId,
            @Min(1) @Max(99) Integer doseCount,
            @Size(max = 200) String preparation,
            @NotEmpty List<@Valid @NotNull Line> items) {}

    record Issued(
            Prescription prescription,
            AuditService.Report audit,
            List<Prescription> prescriptions) {}

    record Exam(@Positive long regId, @NotEmpty List<@NotBlank String> examCodes) {}

    Duty duty(Duty input);

    Summary summary();

    List<Registration> queue();

    Registration call(long regId);

    MedicalRecord record(Note input);

    Issued prescribe(Rx input);

    ExamOrder order(Exam input);

    Registration finish(long regId);
}
