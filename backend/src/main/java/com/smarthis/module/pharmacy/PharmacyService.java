package com.smarthis.module.pharmacy;

import com.smarthis.module.doctor.*;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.*;

public interface PharmacyService {
    record DrugView(@com.fasterxml.jackson.annotation.JsonUnwrapped Drug drug, boolean lowStock) {}

    record Pending(
            String patientName,
            String patientNo,
            Prescription prescription,
            List<PrescriptionItem> items) {}

    record Supply(
            Long id,
            String drugCode,
            String name,
            String category,
            String spec,
            String unit,
            @PositiveOrZero BigDecimal price,
            @Positive Integer maxSingleDose,
            @Positive int stockQty,
            @NotBlank @Size(max = 48) String batchNo,
            @NotNull @FutureOrPresent java.time.LocalDate expiresOn,
            @PositiveOrZero Integer safetyStock,
            @Pattern(regexp = "WEST|TCM") String pharmacyType) {}

    record Assignment(@NotNull @Pattern(regexp = "WEST|TCM") String pharmacyType) {}

    Drug assign(long id, Assignment input);

    void deduct(long id, int qty);

    List<DrugView> list();

    Drug save(Supply input);

    List<Pending> pending();

    Prescription dispense(long rxId);
}
