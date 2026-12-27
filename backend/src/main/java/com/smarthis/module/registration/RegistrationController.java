package com.smarthis.module.registration;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/registrations")
public class RegistrationController {
    private final RegistrationService service;

    public RegistrationController(RegistrationService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('PATIENT','CASHIER','ADMIN')")
    public Result<?> book(@Valid @RequestBody RegistrationService.Booking input) {
        service.authorize(input.patientId());
        return Result.ok(service.book(input.patientId(), input.scheduleId()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('PATIENT','CASHIER','ADMIN')")
    public Result<?> cancel(@PathVariable long id) {
        return Result.ok(service.cancel(id));
    }

    @GetMapping("/my")
    @PreAuthorize("hasAnyRole('PATIENT')")
    public Result<?> mine() {
        return Result.ok(service.mine());
    }
}
