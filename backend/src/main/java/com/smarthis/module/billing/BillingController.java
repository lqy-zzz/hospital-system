package com.smarthis.module.billing;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {
    private final BillingService service;

    public BillingController(BillingService service) {
        this.service = service;
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('CASHIER','PATIENT','ADMIN')")
    public Result<?> pending(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long deptId) {
        return Result.ok(service.pending(patientId, deptId));
    }

    @PostMapping("/{billId}/pay")
    @PreAuthorize("hasAnyRole('CASHIER','PATIENT','ADMIN')")
    public Result<?> pay(
            @PathVariable long billId, @Valid @RequestBody BillingService.Payment input) {
        return Result.ok(service.pay(billId, input));
    }

    @GetMapping("/records")
    @PreAuthorize("hasAnyRole('CASHIER','ADMIN')")
    public Result<?> records(@RequestParam(required = false) Long deptId) {
        return Result.ok(service.records(deptId));
    }
}
