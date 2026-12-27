package com.smarthis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.*;

import java.nio.charset.StandardCharsets;

@DirtiesContext
class WorkflowTest extends IntegrationTest {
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
        if (token != null) builder.header("Authorization", "Bearer " + token);
        var result =
                mvc.perform(builder)
                        .andExpect(status().is(code))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        var response = json.readTree(result);
        assertThat(response.path("code").asInt()).isEqualTo(code);
        assertThat(result).doesNotContain("passwordHash");
        return response.path("data");
    }

    private String login(String name) throws Exception {
        return request(
                        null,
                        "/auth/login",
                        "{\"username\":\"" + name + "\",\"password\":\"123456\"}",
                        200)
                .path("token")
                .asString();
    }

    @Test
    void rolesAndOwnership() throws Exception {
        request(null, "/auth/me", null, 401);
        request("invalid", "/auth/me", null, 401);
        var patient = login("patient1");
        request(patient, "/patients/2/history", null, 403);
        request(patient, "/admin/users", null, 403);
        request(patient, "/audit/prescription", "{}", 403);
        request(patient, "/registrations", "{\"patientId\":2,\"scheduleId\":1}", 403);
        request(patient, "/scheduling/optimize", "{\"examCodes\":[]}", 400);
        var admin = login("admin");
        request(admin, "/admin/users", null, 200);
        request(admin, "/demo/reset-rush-hour", "{}", 200);
    }

    @Test
    void roleChangesAndDisabledAccountsInvalidateSessions() throws Exception {
        var token = login("dr_li");
        try {
            db.sql("update sys_user set enabled=0 where id=3").update();
            request(token, "/auth/me", null, 401);
            db.sql("update sys_user set enabled=1, role='PATIENT' where id=3").update();
            request(token, "/doctor/summary", null, 401);
        } finally {
            db.sql("update sys_user set enabled=1, role='DOCTOR' where id=3").update();
        }
    }

    @Test
    void passwordLimitUsesUtf8Bytes() throws Exception {
        String input =
                """
                {"username":"long_pass","realName":"演示","password":"%s"}
                """
                        .formatted("测".repeat(25));
        request(null, "/auth/register", input, 400);
    }

    @Test
    void unavailableDepartmentCannotSellSlots() throws Exception {
        var token = login("patient1");
        int remaining =
                db.sql("select remain_quota from doctor_schedule where id=1")
                        .query(Integer.class)
                        .single();
        try {
            db.sql("update department set enabled=0 where id=1").update();
            request(token, "/registrations", "{\"patientId\":1,\"scheduleId\":1}", 409);
            assertThat(
                            db.sql("select remain_quota from doctor_schedule where id=1")
                                    .query(Integer.class)
                                    .single())
                    .isEqualTo(remaining);
        } finally {
            db.sql("update department set enabled=1 where id=1").update();
        }
    }

    @Test
    void queueChangesRequireAnExplicitCountAndActiveRoom() throws Exception {
        var token = login("dr_zhang");
        String endpoint = "/scheduling/simulate-queue";
        try {
            request(token, endpoint, "{\"deptId\":6}", 400);
            db.sql("update department set enabled=0 where id=6").update();
            request(token, endpoint, "{\"deptId\":6,\"currentQueueCount\":0}", 409);
            var catalog = request(token, "/scheduling/exam-items", null, 200);
            assertThat(catalog.toString()).doesNotContain("ECG");
            request(token, "/scheduling/optimize", "{\"examCodes\":[\"ECG\"]}", 409);
        } finally {
            db.sql("update department set enabled=1, current_queue_count=1 where id=6").update();
        }
    }

    @Test
    void classNameAllergyTagIsNotMissed() throws Exception {
        var token = login("dr_zhang");
        var profile =
                request(
                        token,
                        "/patients",
                        """
                        {"name":"测试患者","gender":"OTHER","allergyTags":"其他， 青霉素类 "}
                        """,
                        200);
        var result =
                request(
                        token,
                        "/audit/prescription",
                        """
                        {"patientId":%d,"items":[{"drugId":1,"qty":1}]}
                        """
                                .formatted(profile.path("id").asLong()),
                        200);
        assertThat(result.path("status").asString()).isEqualTo("BLOCK");
    }

    @Test
    void selfRegistrationAndCancellation() throws Exception {
        String account =
                """
                {"username":"demo_user","password":"123456","realName":"演示用户","role":"ADMIN"}
                """;
        var user = request(null, "/auth/register", account, 200);
        assertThat(user.path("role").asString()).isEqualTo("PATIENT");
        request(null, "/auth/register", account, 409);
        var session = request(null, "/auth/login", account, 200);
        String token = session.path("token").asString();
        long id = session.path("patientId").asLong();
        request(token, "/patients/" + id, null, 200);
        var reg =
                request(
                        token,
                        "/registrations",
                        "{\"patientId\":" + id + ",\"scheduleId\":2}",
                        200);
        String cancel = "/registrations/" + reg.path("id").asLong() + "/cancel";
        long unpaid = request(token, "/billing/pending", null, 200).get(0).path("id").asLong();
        request(login("patient1"), cancel, "{}", 403);
        request(token, cancel, "{}", 200);
        request(token, cancel, "{}", 409);
        request(token, "/billing/" + unpaid + "/pay", "{\"payMethod\":\"MOCK_CASH\"}", 409);
        assertThat(
                        db.sql("select status from billing_record where id=?")
                                .param(unpaid)
                                .query(String.class)
                                .single())
                .isEqualTo("UNPAID");
        assertThat(request(token, "/billing/pending", null, 200).size()).isZero();
        assertThat(request(token, "/registrations/my", null, 200).get(0).path("status").asString())
                .isEqualTo("CANCELLED");
        assertThat(request(token, "/schedules", null, 200).get(1).path("remainQuota").asInt())
                .isEqualTo(30);
        var paidReg =
                request(
                        token,
                        "/registrations",
                        "{\"patientId\":" + id + ",\"scheduleId\":2}",
                        200);
        long paid = request(token, "/billing/pending", null, 200).get(0).path("id").asLong();
        request(token, "/billing/" + paid + "/pay", "{\"payMethod\":\"MOCK_CASH\"}", 200);
        request(token, "/registrations/" + paidReg.path("id").asLong() + "/cancel", "{}", 200);
        assertThat(
                        db.sql("select status from billing_record where id=?")
                                .param(paid)
                                .query(String.class)
                                .single())
                .isEqualTo("REFUNDED");
    }

    @Test
    void fullVisitAndInventoryRollback() throws Exception {
        var patient = login("patient1");
        var doctor = login("dr_zhang");
        var cashier = login("cashier1");
        var pharmacist = login("pharm1");
        var reg =
                request(patient, "/registrations", "{\"patientId\":1,\"scheduleId\":1}", 200)
                        .path("id")
                        .asLong();
        assertThat(request(doctor, "/doctor/queue", null, 200).size()).isZero();
        assertThat(request(doctor, "/doctor/summary", null, 200).path("waiting").asInt()).isZero();
        request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 409);
        var bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
        String pay = "{\"payMethod\":\"MOCK_CASH\"}";
        request(patient, "/billing/" + bill + "/pay", pay, 200);
        request(cashier, "/billing/" + bill + "/pay", pay, 409);
        assertThat(request(doctor, "/doctor/queue", null, 200).get(0).path("id").asLong())
                .isEqualTo(reg);
        assertThat(request(doctor, "/doctor/summary", null, 200).path("waiting").asInt()).isOne();
        request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 200);
        String head = "{\"regId\":" + reg + ",";
        request(
                doctor,
                "/doctor/records",
                head + "\"chiefComplaint\":\"测试\",\"diagnosis\":\"演示\"}",
                200);
        String rx = "/doctor/prescriptions";
        String item = "{\"drugId\":%d,\"qty\":%d,\"dosageUsage\":\"演示\"}";
        String items = head + "\"items\":[";
        var block = request(doctor, rx, items + item.formatted(1, 1) + "]}", 422);
        assertThat(block.get(0).path("ruleType").asString()).isEqualTo("ALLERGY");
        assertThat(request(patient, "/billing/pending", null, 200).size()).isZero();
        request(doctor, rx, items + item.formatted(2, 1) + "," + item.formatted(7, 4) + "]}", 200);
        request(doctor, rx, items + item.formatted(7, 1) + "]}", 200);
        var order =
                request(
                        doctor,
                        "/doctor/exam-orders",
                        head + "\"examCodes\":[\"CT_CHEST\",\"ECG\"]}",
                        200);
        var route =
                request(patient, "/scheduling/exam-orders/" + order.path("id").asLong(), null, 200);
        assertThat(route.get(0).path("examCode").asString()).isEqualTo("ECG");
        request(doctor, "/doctor/registrations/" + reg + "/finish", "{}", 200);
        var pending = request(cashier, "/billing/pending?patientId=1", null, 200);
        assertThat(pending.size()).isEqualTo(3);
        for (var b : pending)
            request(cashier, "/billing/" + b.path("id").asLong() + "/pay", pay, 200);
        for (var p : request(pharmacist, "/pharmacy/prescriptions/pending", null, 200)) {
            String path =
                    "/pharmacy/prescriptions/"
                            + p.path("prescription").path("id").asLong()
                            + "/dispense";
            request(pharmacist, path, "{}", p.path("items").size() == 2 ? 409 : 200);
            request(pharmacist, path, "{}", 409);
        }
        var stocks = request(pharmacist, "/pharmacy/drugs", null, 200);
        assertThat(stocks.get(1).path("stockQty").asInt()).isEqualTo(95);
        assertThat(stocks.get(6).path("stockQty").asInt()).isEqualTo(2);
        var history = request(patient, "/patients/1/history", null, 200);
        assertThat(history.path("records").size()).isOne();
        assertThat(history.path("exams").get(0).path("status").asString()).isEqualTo("SCHEDULED");
        assertThat(request(login("admin"), "/analytics/daily-revenue", null, 200).size())
                .isEqualTo(3);
    }
}
