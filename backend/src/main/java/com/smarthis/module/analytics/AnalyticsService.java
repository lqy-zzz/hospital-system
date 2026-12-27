package com.smarthis.module.analytics;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

public interface AnalyticsService {
    record Overview(
            long registrations,
            BigDecimal revenue,
            long blocked,
            long warned,
            long totalSavedMinutes,
            BigDecimal averageSavedMinutes,
            long lowStock,
            LocalDateTime generatedAt) {}

    record ForecastPoint(
            int hourOffset,
            String label,
            int predictedQueue,
            int predictedWaitMinutes,
            int predictedLoadPercent,
            String predictedLevel) {}

    record Congestion(
            long deptId,
            String code,
            String name,
            String deptType,
            int avgServiceMinutes,
            int queue,
            int waitMinutes,
            int hourlyLoadPercent,
            String level,
            BigDecimal movingAverage,
            BigDecimal peakValleyFactor,
            List<ForecastPoint> forecast) {}

    Overview overview();

    List<Congestion> congestion();

    List<DailyRevenue> revenue();

    String reset();
}
