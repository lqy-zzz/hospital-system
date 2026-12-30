package com.smarthis.module.auth;

import static com.smarthis.common.BusinessException.require;

import com.smarthis.common.Result;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

/** 本机演示专用。模拟短信内容会显示在申请页面，不能用于验证真实号码所有权。 */
@RestController
@RequestMapping("/api/v1/auth")
public class PatientSmsController {
    private final PatientSmsService sms;
    private final PatientSmsAccess access;

    public PatientSmsController(PatientSmsService sms, PatientSmsAccess access) {
        this.sms = sms;
        this.access = access;
    }

    @org.springframework.beans.factory.annotation.Value("${smarthis.demo-data:true}")
    private boolean demoData;

    record Options(boolean patientSms, boolean patientSignupSms, boolean demoData) {}

    record Request(@NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone) {}

    record Reset(
            @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone,
            @NotBlank @Pattern(regexp = "[0-9]{6}") String code,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    @GetMapping("/reset-options")
    public Result<?> options(HttpServletRequest request) {
        boolean enabled = access.available(request);
        return Result.ok(new Options(enabled, enabled, demoData));
    }

    @PostMapping("/patient-sms")
    public Result<?> send(HttpServletRequest request, @Valid @RequestBody Request input) {
        require(access.available(request), 403, "未开启本机模拟短信，请使用管理员重置码");
        return Result.ok(sms.send(input.phone(), request.getHeader("X-Team-Account")));
    }

    @PostMapping("/patient-sms/signup")
    public Result<?> signup(HttpServletRequest request, @Valid @RequestBody Request input) {
        require(access.available(request), 403, "本机模拟短信未开启，暂时无法注册患者账号");
        return Result.ok(sms.sendSignup(input.phone()));
    }

    @PostMapping("/patient-sms/reset")
    public Result<?> reset(HttpServletRequest request, @Valid @RequestBody Reset input) {
        require(access.available(request), 403, "未开启本机模拟短信，请使用管理员重置码");
        return Result.ok(
                sms.reset(
                        input.phone(),
                        input.code(),
                        input.password(),
                        request.getHeader("X-Team-Account")));
    }
}
