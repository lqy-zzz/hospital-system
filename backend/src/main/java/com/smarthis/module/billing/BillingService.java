package com.smarthis.module.billing;

import com.smarthis.module.patient.*;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.*;

public interface BillingService {
    record Payment(
            @NotNull @Pattern(regexp = "MOCK_CASH|MOCK_WECHAT|MOCK_ALIPAY") String payMethod) {}

    record Summary(List<BillingRecord> records, BigDecimal todayTotal) {}

    List<BillingRecord> pending(Long patientId);

    BillingRecord pay(long id, Payment payment);

    Summary records();
}
