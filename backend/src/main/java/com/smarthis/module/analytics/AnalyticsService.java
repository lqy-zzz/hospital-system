package com.smarthis.module.analytics;

import java.math.BigDecimal;
import java.util.*;

public interface AnalyticsService {
    record Overview(
            long registrations,
            BigDecimal revenue,
            long blocked,
            BigDecimal averageSavedMinutes,
            long lowStock) {}

    record Congestion(
            long deptId,
            String name,
            int queue,
            int waitMinutes,
            int hourlyLoadPercent,
            String level) {}

    Overview overview();

    List<Congestion> congestion();

    List<DailyRevenue> revenue();

    String reset();
}
