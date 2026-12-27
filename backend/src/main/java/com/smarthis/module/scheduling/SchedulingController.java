package com.smarthis.module.scheduling;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/scheduling")
public class SchedulingController {
    private final SchedulingService service;

    public SchedulingController(SchedulingService service) {
        this.service = service;
    }

    @GetMapping("/exam-items")
    public Result<?> catalog() {
        return Result.ok(service.catalog());
    }

    @GetMapping("/exam-orders/{orderId}")
    public Result<?> route(@PathVariable long orderId) {
        return Result.ok(service.route(orderId));
    }

    @PostMapping("/simulate-queue")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','CASHIER')")
    public Result<?> simulate(@Valid @RequestBody SchedulingService.Queue input) {
        return Result.ok(service.simulate(input));
    }

    @PostMapping("/optimize")
    public Result<?> optimize(@Valid @RequestBody SchedulingService.Request input) {
        return Result.ok(service.optimize(input.examCodes(), input.queueOverrides()));
    }
}
