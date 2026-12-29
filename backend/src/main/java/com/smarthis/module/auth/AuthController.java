package com.smarthis.module.auth;

import com.smarthis.common.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final AuthService service;

    private final PatientSmsAccess smsAccess;

    public AuthController(AuthService service, PatientSmsAccess smsAccess) {
        this.smsAccess = smsAccess;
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
    public Result<?> register(
            HttpServletRequest request, @Valid @RequestBody AuthService.Account input) {
        requireSignupSms(request);
        return Result.ok(service.register(input));
    }

    @PostMapping("/auth/signup")
    public Result<?> signup(
            HttpServletRequest request, @Valid @RequestBody AuthService.Signup input) {
        if ("PATIENT".equals(input.role())) requireSignupSms(request);
        return Result.ok(service.signup(input));
    }

    private void requireSignupSms(HttpServletRequest request) {
        BusinessException.require(smsAccess.available(request), 403, "本机模拟短信未开启，暂时无法注册患者账号");
    }

    @PostMapping("/auth/reset-password")
    public Result<?> reset(@Valid @RequestBody AuthService.Reset input) {
        service.reset(input);
        return Result.ok(true);
    }

    @PostMapping("/admin/users/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> review(@PathVariable long id, @Valid @RequestBody AuthService.Review input) {
        service.review(id, input);
        return Result.ok(true);
    }

    @PostMapping("/admin/users/{id}/delete")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> deleteAccount(
            @PathVariable long id, @Valid @RequestBody AuthService.DeleteAccount input) {
        service.deleteAccount(id, input);
        return Result.ok(true);
    }

    @PostMapping("/admin/users/{id}/reset-code")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> resetCode(@PathVariable long id) {
        return Result.ok(service.issueReset(id));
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
