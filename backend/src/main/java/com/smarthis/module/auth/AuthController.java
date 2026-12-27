package com.smarthis.module.auth;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @GetMapping("/health")
    public Result<?> healthStatus() {
        return Result.ok("UP");
    }

    @PostMapping("/auth/login")
    public Result<?> login(@Valid @RequestBody AuthService.Credentials input) {
        return Result.ok(service.login(input));
    }

    @PostMapping("/auth/register")
    public Result<?> register(@Valid @RequestBody AuthService.Account input) {
        return Result.ok(service.register(input));
    }

    @GetMapping("/auth/me")
    public Result<?> me() {
        return Result.ok(service.me());
    }

    @GetMapping("/admin/users")
    @PreAuthorize("hasAnyRole('ADMIN')")
    public Result<?> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(service.list(page, size));
    }

    @PostMapping("/admin/users")
    @PreAuthorize("hasAnyRole('ADMIN')")
    public Result<?> add(@Valid @RequestBody AuthService.Account input) {
        return Result.ok(service.add(input));
    }
}
