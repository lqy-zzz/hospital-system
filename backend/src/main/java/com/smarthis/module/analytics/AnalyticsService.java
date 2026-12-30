package com.smarthis.module.analytics;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

public interface AnalyticsService {
    record Overview(
            Long deptId,
            long waiting,
            long inConsult,
            long completed,
            long registrations,
            BigDecimal revenue,
            long blocked,
            long warned,
            long totalSavedMinutes,
            BigDecimal averageSavedMinutes,
            Long lowStock,
            boolean demoData,
            LocalDateTime generatedAt) {}

    record ForecastPoint(
            int hourOffset,
            String label,
            int predictedQueue,
            int predictedWaitMinutes,
            int predictedLoadPercent,
            String predictedLevel) {}

    record QueueSample(LocalTime sampledAt, int queue) {}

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
            LocalTime sampledAt,
            boolean forecastAvailable,
            String forecastNote,
            int sampleCount,
            long sampleWindowSeconds,
            BigDecimal movingAverage,
            BigDecimal peakValleyFactor,
            List<QueueSample> recentSamples,
            List<ForecastPoint> forecast) {}

    Overview overview(Long deptId);

    List<Congestion> congestion(Long deptId);

    List<DailyRevenue> revenue(Long deptId);

    String reset();
}
