package com.smarthis.module.auth;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
class PatientSmsAccess {
    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");
    private final boolean enabled;
    private final boolean training;

    PatientSmsAccess(Environment env) {
        training = env.matchesProfiles("team", "test");
        boolean memoryDemo =
                env.matchesProfiles("test")
                        && env.getProperty("spring.datasource.url", "").startsWith("jdbc:h2:mem:");
        enabled =
                env.matchesProfiles("test", "dev", "team")
                        && (training || LOOPBACK.contains(env.getProperty("server.address", "")))
                        && env.getProperty("smarthis.demo-sms", Boolean.class, memoryDemo);
    }

    boolean available(HttpServletRequest request) {
        String host = request.getServerName();
        return enabled
                && LOOPBACK.contains(request.getRemoteAddr())
                && (training
                        || LOOPBACK.contains(host)
                        || "localhost".equalsIgnoreCase(host)
                        || "[::1]".equals(host));
    }
}
