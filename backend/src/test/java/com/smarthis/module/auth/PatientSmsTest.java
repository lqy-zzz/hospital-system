package com.smarthis.module.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.smarthis.IntegrationTest;
import com.smarthis.common.BusinessException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Clock;
import java.time.Instant;

class PatientSmsTest extends IntegrationTest {
    @Autowired JdbcClient db;
    @Autowired BCryptPasswordEncoder passwords;

    @Test
    void codesExpireAndCannotBeUsedAfterResend() {
        var clock = mock(Clock.class);
        var sms = new PatientSmsService(db, passwords, clock);
        var now = Instant.parse("2026-12-28T00:00:00Z");
        String phone = "13800000006";
        when(clock.instant()).thenReturn(now);
        String first = sms.send(phone).demoCode();
        when(clock.instant()).thenReturn(now.plusSeconds(59));
        assertThatThrownBy(() -> sms.send(phone)).isInstanceOf(BusinessException.class);
        when(clock.instant()).thenReturn(now.plusSeconds(60));
        String next = sms.send(phone).demoCode();
        assertThat(next).isNotEqualTo(first);
        assertThatThrownBy(() -> sms.reset(phone, first, "Example123"))
                .isInstanceOf(BusinessException.class);
        when(clock.instant()).thenReturn(now.plusSeconds(360));
        assertThatThrownBy(() -> sms.reset(phone, next, "Example123"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void signupCodesAreSingleUseAndExpireAfterFiveMinutes() {
        var clock = mock(Clock.class);
        var sms = new PatientSmsService(db, passwords, clock);
        var now = Instant.parse("2026-12-28T00:00:00Z");
        String phone = "13800000802";
        when(clock.instant()).thenReturn(now);
        String first = sms.sendSignup(phone).demoCode();
        when(clock.instant()).thenReturn(now.plusSeconds(60));
        String next = sms.sendSignup(phone).demoCode();
        assertThatThrownBy(() -> sms.verifySignup(phone, first))
                .isInstanceOf(BusinessException.class);
        sms.verifySignup(phone, next);
        assertThatThrownBy(() -> sms.verifySignup(phone, next))
                .isInstanceOf(BusinessException.class);
        String last = sms.sendSignup(phone).demoCode();
        when(clock.instant()).thenReturn(now.plusSeconds(360));
        assertThatThrownBy(() -> sms.verifySignup(phone, last))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void domainForwardingNeedsTrainingAndLoopbackAndSwitch() {
        for (String profile : java.util.List.of("team", "test", "dev")) {
            var env =
                    new MockEnvironment()
                            .withProperty("server.address", "127.0.0.1")
                            .withProperty("smarthis.demo-sms", "true");
            env.setActiveProfiles(profile);
            var req = new MockHttpServletRequest();
            req.setRemoteAddr("127.0.0.1");
            req.setServerName("clinic.example.test");
            assertThat(new PatientSmsAccess(env).available(req)).isEqualTo(!profile.equals("dev"));
            req.setRemoteAddr("192.0.2.20");
            req.addHeader("X-Forwarded-For", "127.0.0.1");
            assertThat(new PatientSmsAccess(env).available(req)).isFalse();
            env.setProperty("smarthis.demo-sms", "false");
            req.setRemoteAddr("::1");
            assertThat(new PatientSmsAccess(env).available(req)).isFalse();
        }
    }

    @Test
    void noSimulationByDefaultOnPersistentDatabaseOrExposedAddress() {
        var env =
                new MockEnvironment()
                        .withProperty("server.address", "127.0.0.1")
                        .withProperty("spring.datasource.url", "jdbc:mysql://localhost/demo");
        env.setActiveProfiles("dev");
        var sms = new PatientSmsService(db, passwords);
        var request = new MockHttpServletRequest();
        var body = new PatientSmsController.Request("13800000006");
        var controller = new PatientSmsController(sms, new PatientSmsAccess(env));
        assertThatThrownBy(() -> controller.send(request, body))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(
                        () ->
                                controller.signup(
                                        request, new PatientSmsController.Request("13800000801")))
                .isInstanceOf(BusinessException.class);
        env.setProperty("smarthis.demo-sms", "true");
        env.setProperty("server.address", "0.0.0.0");
        var exposed = new PatientSmsController(sms, new PatientSmsAccess(env));
        assertThatThrownBy(() -> exposed.send(request, body)).isInstanceOf(BusinessException.class);
    }
}
