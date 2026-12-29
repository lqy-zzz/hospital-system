package com.smarthis.module.clinical;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.*;

public record Measurements(
        @DecimalMin("25") @DecimalMax("50") @Digits(integer = 2, fraction = 1)
                BigDecimal temperature,
        @Min(1) @Max(350) Integer systolicBp,
        @Min(1) @Max(250) Integer diastolicBp,
        @Min(1) @Max(300) Integer heartRate,
        @Min(0) @Max(100) Integer spo2,
        @Min(1) @Max(100) Integer respiratoryRate) {

    // 阈值仅用于本地实训。分诊允许部分体征，缺失项不参与判定。
    public List<String> alerts() {
        var alerts = new ArrayList<String>();
        if (temperature != null && temperature.compareTo(new BigDecimal("37.5")) >= 0)
            alerts.add("体温↑");
        if (systolicBp != null && systolicBp >= 140) alerts.add("收缩压↑");
        if (systolicBp != null && systolicBp < 90) alerts.add("收缩压↓");
        if (diastolicBp != null && diastolicBp >= 90) alerts.add("舒张压↑");
        if (diastolicBp != null && diastolicBp < 60) alerts.add("舒张压↓");
        if (heartRate != null && heartRate > 100) alerts.add("心率↑");
        if (heartRate != null && heartRate < 60) alerts.add("心率↓");
        if (spo2 != null && spo2 < 95) alerts.add("血氧↓");
        return alerts;
    }

    public String summary() {
        var parts = new ArrayList<String>();
        if (temperature != null) parts.add("体温" + temperature + "℃");
        if (systolicBp != null) parts.add("收缩压" + systolicBp + " mmHg");
        if (diastolicBp != null) parts.add("舒张压" + diastolicBp + " mmHg");
        if (heartRate != null) parts.add("心率" + heartRate + "次/分");
        if (spo2 != null) parts.add("血氧" + spo2 + "%");
        if (respiratoryRate != null) parts.add("呼吸" + respiratoryRate + "次/分");
        return parts.isEmpty() ? "体征待测" : String.join("，", parts);
    }
}
