package com.smarthis.module.patient;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/patients")
public class PatientController {
    private final PatientService service;

    public PatientController(PatientService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','CASHIER')")
    public Result<?> search(@RequestParam(defaultValue = "") String keyword) {
        var rows = service.search(keyword);
        if (Actor.is("CASHIER") && keyword.isBlank()) {
            return new Result<>(200, "请按姓名、就诊卡号或手机号精确检索", rows, System.currentTimeMillis());
        }
        return Result.ok(rows);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','CASHIER')")
    public Result<?> create(@Valid @RequestBody PatientService.Profile input) {
        return Result.ok(service.create(input));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PATIENT')")
    public Result<?> detail(@PathVariable long id) {
        return Result.ok(service.detail(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PATIENT')")
    public Result<?> update(
            @PathVariable long id, @Valid @RequestBody PatientService.Profile input) {
        return Result.ok(service.update(id, input));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PATIENT')")
    public Result<?> history(@PathVariable long id) {
        return Result.ok(service.history(id));
    }
}
