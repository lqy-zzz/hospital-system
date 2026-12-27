package com.smarthis.module.analytics;

import com.smarthis.common.*;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AnalyticsController {
    private final AnalyticsService service;

    public AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/analytics/overview")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR')")
    public Result<?> overview() {
        return Result.ok(service.overview());
    }

    @GetMapping("/analytics/dept-congestion")
    public Result<?> congestion() {
        return Result.ok(service.congestion());
    }

    @GetMapping("/analytics/daily-revenue")
    @PreAuthorize("hasAnyRole('ADMIN')")
    public Result<?> revenue() {
        return Result.ok(service.revenue());
    }

    @PostMapping("/demo/reset-rush-hour")
    @PreAuthorize("hasAnyRole('ADMIN')")
    public Result<?> reset() {
        return Result.ok(service.reset());
    }
}
