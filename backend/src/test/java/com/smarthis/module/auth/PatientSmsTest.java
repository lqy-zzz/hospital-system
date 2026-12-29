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
    void noSimulationByDefaultOnPersistentDatabaseOrExposedAddress() {
        var env =
                new MockEnvironment()
                        .withProperty("server.address", "127.0.0.1")
                        .withProperty("spring.datasource.url", "jdbc:mysql://localhost/demo");
        env.setActiveProfiles("dev");
        var sms = new PatientSmsService(db, passwords);
        var request = new MockHttpServletRequest();
        var body = new PatientSmsController.Request("13800000006");
        var controller = new PatientSmsController(sms, env);
        assertThatThrownBy(() -> controller.send(request, body))
                .isInstanceOf(BusinessException.class);
        env.setProperty("smarthis.demo-sms", "true");
        env.setProperty("server.address", "0.0.0.0");
        var exposed = new PatientSmsController(sms, env);
        assertThatThrownBy(() -> exposed.send(request, body)).isInstanceOf(BusinessException.class);
    }
}
