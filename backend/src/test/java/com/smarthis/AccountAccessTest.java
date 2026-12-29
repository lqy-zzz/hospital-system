package com.smarthis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.*;

import java.nio.charset.StandardCharsets;

@DirtiesContext
class AccountAccessTest extends IntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired ObjectMapper json;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient db;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    Filter security;

    MockMvc mvc;

    @BeforeEach
    void init() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    private JsonNode request(String token, String path, String body, int code) throws Exception {
        var url = "/api/v1" + path;
        var builder =
                body == null ? get(url) : post(url).contentType("application/json").content(body);
        return exchange(token, builder, code);
    }

    private JsonNode exchange(String token, MockHttpServletRequestBuilder builder, int code)
            throws Exception {
        if (token != null) builder.header("Authorization", "Bearer " + token);
        var result =
                mvc.perform(builder)
                        .andExpect(status().is(code))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        var response = json.readTree(result);
        assertThat(response.path("code").asInt()).isEqualTo(code);
        assertThat(result).doesNotContain("passwordHash", "credentialVersion", "resetCodeHash");
        return response.path("data");
    }

    private JsonNode loginSession(String name) throws Exception {
        return request(
                null,
                "/auth/login",
                "{\"username\":\"" + name + "\",\"password\":\"123456\"}",
                200);
    }

    private String login(String name) throws Exception {
        return loginSession(name).path("token").asString();
    }

    private String signup(String phone, String role) {
        return """
        {"phone":"%s","realName":"新用户","role":"%s","password":"Example123"}
        """
                .formatted(phone, role);
    }

    private String credentials(String phone, String password) {
        return """
        {"username":"%s","password":"%s"}
        """
                .formatted(phone, password);
    }

    @Test
    void newPatientGetsSeparateProfileEvenWhenContactMatches() throws Exception {
        String phone = "13900000007";
        var data = signup(phone, "PATIENT");
        var user = request(null, "/auth/signup", data, 200);
        assertThat(user.path("enabled").asBoolean()).isTrue();
        request(null, "/auth/signup", signup(phone, "DOCTOR"), 409);
        var login = request(null, "/auth/login", credentials(phone, "Example123"), 200);
        assertThat(login.path("patientId").asLong()).isGreaterThan(3);
        request(login.path("token").asString(), "/patients/2", null, 403);
    }

    @Test
    void invalidSignupsAreRejected() throws Exception {
        request(null, "/auth/signup", signup("13800000011", "ADMIN"), 400);
        request(null, "/auth/signup", signup("invalid", "PATIENT"), 400);
        request(
                null,
                "/auth/signup",
                signup("13800000011", "PATIENT").replace("Example123", "123456"),
                400);
        request(null, "/auth/signup", signup("13800000002", "PATIENT"), 409);
    }

    @Test
    void staffRequireReviewAndMatchingDepartment() throws Exception {
        String admin = login("admin");
        String patient = login("patient1");
        for (var entry : java.util.Map.of("DOCTOR", 1, "PHARMACIST", 7, "CASHIER", 8).entrySet()) {
            String phone = "1380000010" + entry.getValue();
            var user = request(null, "/auth/signup", signup(phone, entry.getKey()), 200);
            String path = "/admin/users/" + user.path("id").asLong();
            assertThat(user.path("enabled").asBoolean()).isFalse();
            assertThat(user.path("pendingReview").asBoolean()).isTrue();
            String body = credentials(phone, "Example123");
            request(null, "/auth/login", body, 403);
            request(null, "/auth/login", credentials(phone, "wrongpass"), 401);
            request(admin, path + "/reset-code", "{}", 409);
            String approval = "{\"approve\":true,\"deptId\":" + entry.getValue() + "}";
            request(patient, path + "/review", approval, 403);
            request(admin, path + "/review", "{\"approve\":true,\"deptId\":4}", 400);
            request(admin, path + "/review", approval, 200);
            request(admin, path + "/review", "{\"approve\":false}", 409);
            var logged = request(null, "/auth/login", body, 200);
            assertThat(logged.path("user").path("role").asString()).isEqualTo(entry.getKey());
            assertThat(logged.path("user").path("deptId").asInt()).isEqualTo(entry.getValue());
            assertThat(logged.path("patientId").isNull()).isTrue();
        }
    }

    @Test
    void rejectOnlyPendingApplications() throws Exception {
        String data = signup("13800000201", "CASHIER");
        String admin = login("admin");
        var user = request(null, "/auth/signup", data, 200);
        request(admin, "/admin/users/2/review", "{\"approve\":false}", 409);
        request(
                admin,
                "/admin/users/" + user.path("id").asLong() + "/review",
                "{\"approve\":false}",
                200);
        request(null, "/auth/signup", data, 200);
    }

    private String reset(String username, String code) {
        return """
        {"username":"%s","code":"%s","password":"NewExample123"}
        """
                .formatted(username, code);
    }

    @Test
    void oneTimeResetInvalidatesPriorCodesAndSession() throws Exception {
        String phone = "13800000301";
        String path =
                "/admin/users/"
                        + request(null, "/auth/signup", signup(phone, "PATIENT"), 200)
                                .path("id")
                                .asLong()
                        + "/reset-code";
        String old = credentials(phone, "Example123");
        String token = request(null, "/auth/login", old, 200).path("token").asString();
        String admin = login("admin");
        request(null, path, "{}", 401);
        request(token, path, "{}", 403);
        request(admin, "/admin/users/1/reset-code", "{}", 409);
        String previous = request(admin, path, "{}", 200).path("code").asString();
        String code = request(admin, path, "{}", 200).path("code").asString();
        request(null, "/auth/reset-password", reset(phone, previous), 400);
        request(null, "/auth/reset-password", reset("patient1", code), 400);
        request(null, "/auth/reset-password", reset(phone, code), 200);
        request(null, "/auth/reset-password", reset(phone, code), 400);
        request(token, "/auth/me", null, 401);
        request(null, "/auth/login", old, 401);
        var fresh = request(null, "/auth/login", credentials(phone, "NewExample123"), 200);
        request(fresh.path("token").asString(), "/auth/me", null, 200);
    }

    @Test
    void expiredResetIsRejected() throws Exception {
        String phone = "13800000302";
        long id = request(null, "/auth/signup", signup(phone, "PATIENT"), 200).path("id").asLong();
        String path = "/admin/users/" + id + "/reset-code";
        String code = request(login("admin"), path, "{}", 200).path("code").asString();
        db.sql("update sys_user set reset_expires_at='2000-01-01 00:00:00' where id=?")
                .param(id)
                .update();
        request(null, "/auth/reset-password", reset(phone, code), 400);
    }
}
