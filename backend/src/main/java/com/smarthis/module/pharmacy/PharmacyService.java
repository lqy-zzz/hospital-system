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
            @PositiveOrZero Integer safetyStock) {}

    void deduct(long id, int qty);

    List<DrugView> list();

    Drug save(Supply input);

    List<Pending> pending();

    Prescription dispense(long rxId);
}
