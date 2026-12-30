package com.smarthis.module.pharmacy;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/pharmacy")
public class PharmacyController {
    private final PharmacyService service;

    public PharmacyController(PharmacyService service) {
        this.service = service;
    }

    @GetMapping("/drugs")
    @PreAuthorize("hasAnyRole('PHARMACIST','DOCTOR','ADMIN')")
    public Result<?> list() {
        return Result.ok(service.list());
    }

    @PostMapping("/drugs")
    @PreAuthorize("hasAnyRole('PHARMACIST','ADMIN')")
    public Result<?> save(@Valid @RequestBody PharmacyService.Supply input) {
        return Result.ok(service.save(input));
    }

    @PostMapping("/drugs/{id}/assignment")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> assign(@PathVariable long id, @Valid @RequestBody PharmacyService.Assignment input) {
        return Result.ok(service.assign(id, input));
    }

    @GetMapping("/prescriptions/pending")
    @PreAuthorize("hasAnyRole('PHARMACIST','ADMIN')")
    public Result<?> pending() {
        return Result.ok(service.pending());
    }

    @PostMapping("/prescriptions/{rxId}/dispense")
    @PreAuthorize("hasAnyRole('PHARMACIST','ADMIN')")
    public Result<?> dispense(@PathVariable long rxId) {
        return Result.ok(service.dispense(rxId));
    }
}
