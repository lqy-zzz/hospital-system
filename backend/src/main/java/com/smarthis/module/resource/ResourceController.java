package com.smarthis.module.resource;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ResourceController {
    private final ResourceService service;

    private final RosterService roster;

    @GetMapping("/doctor/roster")
    @PreAuthorize("hasRole('DOCTOR')")
    public Result<?> duties() {
        return Result.ok(roster.duties(Actor.id()));
    }

    @GetMapping("/admin/roster")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> staffing() {
        return Result.ok(roster.staffing());
    }

    @PostMapping("/admin/roster")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> fill() {
        return Result.ok(roster.fill());
    }

    public ResourceController(ResourceService service, RosterService roster) {
        this.roster = roster;
        this.service = service;
    }

    @GetMapping("/departments")
    public Result<?> departments() {
        return Result.ok(service.departments());
    }

    @PostMapping("/departments")
    @PreAuthorize("hasAnyRole('ADMIN')")
    public Result<?> save(@RequestBody Department input) {
        return Result.ok(service.save(input));
    }

    @GetMapping("/schedules")
    public Result<?> schedules(
            @RequestParam(required = false) java.time.LocalDate date,
            @RequestParam(required = false) Long deptId) {
        return Result.ok(service.schedules(date, deptId));
    }

    @PostMapping("/schedules")
    @PreAuthorize("hasAnyRole('ADMIN')")
    public Result<?> schedule(@Valid @RequestBody ResourceService.Slot input) {
        return Result.ok(service.schedule(input));
    }
}
