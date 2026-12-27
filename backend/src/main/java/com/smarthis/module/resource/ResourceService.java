package com.smarthis.module.resource;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public interface ResourceService {
    record Slot(
            @Positive long doctorId,
            @Positive long deptId,
            @NotNull @FutureOrPresent LocalDate workDate,
            @NotNull @Pattern(regexp = "AM|PM|NIGHT") String timeSlot,
            @Positive int totalQuota,
            @NotNull @PositiveOrZero BigDecimal regFee) {}

    List<Department> departments();

    Department save(Department input);

    List<DoctorSchedule> schedules(LocalDate date, Long deptId);

    DoctorSchedule schedule(Slot input);
}
