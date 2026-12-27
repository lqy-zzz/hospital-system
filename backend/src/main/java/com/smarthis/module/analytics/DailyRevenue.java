package com.smarthis.module.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyRevenue(LocalDate day, String bizType, BigDecimal amount) {}
