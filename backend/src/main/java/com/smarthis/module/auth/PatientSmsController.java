package com.smarthis.module.auth;

import static com.smarthis.common.BusinessException.require;

import com.smarthis.common.Result;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

/** 本机演示专用。模拟短信内容会显示在申请页面，不能用于验证真实号码所有权。 */
@RestController
@RequestMapping("/api/v1/auth")
public class PatientSmsController {
    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");
    private final PatientSmsService sms;
    private final boolean enabled;

    public PatientSmsController(PatientSmsService sms, Environment env) {
        this.sms = sms;
        boolean memoryDemo =
                env.matchesProfiles("test")
                        && env.getProperty("spring.datasource.url", "").startsWith("jdbc:h2:mem:");
        enabled =
                env.matchesProfiles("test", "dev")
                        && LOOPBACK.contains(env.getProperty("server.address", ""))
                        && env.getProperty("smarthis.demo-sms", Boolean.class, memoryDemo);
    }

    record Options(boolean patientSms) {}

    record Request(@NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone) {}

    record Reset(
            @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone,
            @NotBlank @Pattern(regexp = "[0-9]{6}") String code,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    private boolean available(HttpServletRequest request) {
        String host = request.getServerName();
        return enabled
                && LOOPBACK.contains(request.getRemoteAddr())
                && (LOOPBACK.contains(host)
                        || "localhost".equalsIgnoreCase(host)
                        || "[::1]".equals(host));
    }

    @GetMapping("/reset-options")
    public Result<?> options(HttpServletRequest request) {
        return Result.ok(new Options(available(request)));
    }

    @PostMapping("/patient-sms")
    public Result<?> send(HttpServletRequest request, @Valid @RequestBody Request input) {
        require(available(request), 403, "未开启本机模拟短信，请使用管理员重置码");
        return Result.ok(sms.send(input.phone()));
    }

    @PostMapping("/patient-sms/reset")
    public Result<?> reset(HttpServletRequest request, @Valid @RequestBody Reset input) {
        require(available(request), 403, "未开启本机模拟短信，请使用管理员重置码");
        return Result.ok(sms.reset(input.phone(), input.code(), input.password()));
    }
}
