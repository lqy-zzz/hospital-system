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
import java.util.ArrayList;
import java.util.List;

@org.springframework.test.context.TestPropertySource(properties = "smarthis.demo-sms=true")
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
        // 多请求共用回滚事务时，每次请求都从数据库读取上一步 JDBC 写入的新状态。
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            context.getBean(org.mybatis.spring.SqlSessionTemplate.class).clearCache();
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
        assertThat(result).doesNotContain("passwordHash");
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

    @Test
    void loginAndRefreshExposeTheSameProfileOnlyToItsOwner() throws Exception {
        for (String account :
                new String[] {"patient1", "dr_zhang", "cashier1", "pharm1", "admin"}) {
            var login = loginSession(account);
            var token = login.path("token").asString();
            var me = request(token, "/auth/me", null, 200);
            assertThat(me).isEqualTo(login.path("user"));
            assertThat(me.has("patientId")).isTrue();
            assertThat(me.path("patientId")).isEqualTo(login.path("patientId"));
            if ("patient1".equals(account)) {
                assertThat(me.path("id").asLong()).isEqualTo(6);
                long id = me.path("patientId").asLong();
                assertThat(id).isOne();
                assertThat(request(token, "/patients/" + id, null, 200).path("userId").asLong())
                        .isEqualTo(6);
                request(token, "/patients/2", null, 403);
                request(token, "/doctor/queue", null, 403);
            } else {
                assertThat(me.path("patientId").isNull()).isTrue();
            }
        }
    }

    @Test
    void unboundPatientCannotUseAccountIdOrFormerProfile() throws Exception {
        var original = login("patient1");
        try {
            db.sql("update patient_profile set user_id=null where id=1").update();
            var unbound = loginSession("patient1");
            assertThat(unbound.path("patientId").isNull()).isTrue();
            assertThat(unbound.path("user").path("patientId").isNull()).isTrue();
            for (var token : new String[] {original, unbound.path("token").asString()}) {
                assertThat(request(token, "/auth/me", null, 200).path("patientId").isNull())
                        .isTrue();
                request(token, "/patients/1", null, 403);
                request(token, "/patients/1/history", null, 403);
                request(token, "/registrations", "{\"patientId\":1,\"scheduleId\":1}", 403);
            }
        } finally {
            db.sql("update patient_profile set user_id=6 where id=1").update();
        }
    }

    @Test
    void refreshedSessionReflectsDutyChangesAndRejectsOtherRoles() throws Exception {
        String path = "/doctor/duty-status";
        String pause = "{\"onDutyStatus\":\"PAUSED\"}";
        request(login("cashier1"), path, pause, 403);
        var doctor = login("dr_zhang");
        try {
            request(doctor, path, pause, 200);
            assertThat(request(doctor, "/auth/me", null, 200).path("onDutyStatus").asString())
                    .isEqualTo("PAUSED");
        } finally {
            request(doctor, path, "{\"onDutyStatus\":\"ON_DUTY\"}", 200);
        }
    }

    @Test
    void todayRequiresFreshDoctorClockInButFutureBookingsRemainOpen() throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            // 使用独立档案，避免其他流程留下的同一时段挂号触发防重。
            db.sql("update patient_profile set user_id=null where user_id=6").update();
            db.sql(
                            "insert into patient_profile(user_id,patient_no,name,gender)"
                                    + " values(6,'DUTY-FRESH','打卡联测','OTHER')")
                    .update();
            long patientId =
                    db.sql("select id from patient_profile where user_id=6")
                            .query(Long.class)
                            .single();
            var doctor = login("dr_zhang");
            var patient = login("patient1");
            var cashier = login("cashier1");
            var admin = login("admin");
            String duty = "/doctor/duty-status";
            String book = "/registrations";
            String body = "{\"patientId\":" + patientId + ",\"scheduleId\":1}";
            var tomorrow = java.time.LocalDate.now().plusDays(1);
            db.sql("update doctor_schedule set work_date=? where id=2").param(tomorrow).update();
            var version =
                    db.sql("select version from doctor_schedule where id=1")
                            .query(Integer.class)
                            .single();
            var count = db.sql("select count(*) from billing_record").query(Long.class).single();
            db.sql("update sys_user set on_duty_status='ON_DUTY',duty_date=? where id=2")
                    .param(tomorrow.minusDays(2))
                    .update();
            assertThat(request(doctor, "/auth/me", null, 200).path("onDutyStatus").asString())
                    .isEqualTo("OFF_DUTY");
            var slot = request(patient, "/schedules", null, 200).get(0);
            assertThat(slot.path("dutyRequired").asBoolean()).isTrue();
            assertThat(slot.path("doctorOnDutyStatus").asString()).isEqualTo("OFF_DUTY");
            request(patient, book, body, 409);
            for (var state : List.of("OFF_DUTY", "PAUSED")) {
                request(doctor, duty, "{\"onDutyStatus\":\"" + state + "\"}", 200);
                for (String token : List.of(patient, cashier, admin))
                    request(token, book, body, 409);
                assertThat(
                                request(patient, "/schedules", null, 200)
                                        .get(0)
                                        .path("doctorOnDutyStatus")
                                        .asString())
                        .isEqualTo(state);
            }
            assertThat(
                            db.sql("select version from doctor_schedule where id=1")
                                    .query(Integer.class)
                                    .single())
                    .isEqualTo(version);
            assertThat(db.sql("select count(*) from billing_record").query(Long.class).single())
                    .isEqualTo(count);
            assertThat(
                            request(patient, "/schedules?date=" + tomorrow, null, 200)
                                    .get(0)
                                    .path("dutyRequired")
                                    .asBoolean())
                    .isFalse();
            request(patient, book, "{\"patientId\":" + patientId + ",\"scheduleId\":2}", 200);
            request(doctor, duty, "{\"onDutyStatus\":\"OFF_DUTY\"}", 200);
            request(cashier, book, "{\"patientId\":2,\"scheduleId\":2}", 200);
            request(doctor, duty, "{\"onDutyStatus\":\"ON_DUTY\"}", 200);
            request(patient, book, body, 200);
        } finally {
            manager.rollback(tx);
        }
    }

    @Test
    void busyDoctorCanTakeAnotherBookingButMustFinishBeforeCallingNextPatient() throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            var doctor = login("dr_zhang");
            var desk = login("cashier1");
            long first = 0;
            for (int id = 1; id <= 2; id++) {
                var reg =
                        request(
                                        desk,
                                        "/registrations",
                                        "{\"patientId\":" + id + ",\"scheduleId\":1}",
                                        200)
                                .path("id")
                                .asLong();
                var bill =
                        db.sql("select id from billing_record where biz_type='REG' and biz_id=?")
                                .param(reg)
                                .query(Long.class)
                                .single();
                request(desk, "/billing/" + bill + "/pay", "{\"payMethod\":\"MOCK_CASH\"}", 200);
                if (id == 1) {
                    first = reg;
                    request(doctor, "/doctor/registrations/" + first + "/call", "{}", 200);
                } else {
                    String call = "/doctor/registrations/" + reg + "/call";
                    request(doctor, call, "{}", 409);
                    assertThat(
                                    db.sql("select status from registration where id=?")
                                            .param(reg)
                                            .query(String.class)
                                            .single())
                            .isEqualTo("WAITING");
                    request(doctor, "/doctor/registrations/" + first + "/finish", "{}", 200);
                    request(doctor, call, "{}", 200);
                }
            }
        } finally {
            manager.rollback(tx);
        }
    }

    private void pastVisit(long patientId) {
        db.sql(
                        """
insert into registration(reg_no,patient_id,schedule_id,dept_id,doctor_id,queue_number,reg_fee,status)
values (?, ?,2,1,2,1,15.00,'COMPLETED')
""")
                .params("past-" + patientId, patientId)
                .update();
    }

    @Test
    void updatingAllergiesChangesTheNextAudit() throws Exception {
        var doctor = login("dr_zhang");
        String profile = "{\"name\":\"联调患者\",\"gender\":\"OTHER\",\"allergyTags\":\"%s\"}";
        long id = request(doctor, "/patients", profile.formatted(""), 200).path("id").asLong();
        pastVisit(id);
        String audit = "{\"patientId\":" + id + ",\"items\":[{\"drugId\":1,\"qty\":1}]}";
        String url = "/api/v1/patients/" + id;
        var blocked = request(doctor, "/analytics/overview", null, 200).path("blocked");
        for (String tags : new String[] {"", "青霉素", ""}) {
            exchange(
                    doctor,
                    put(url).contentType("application/json").content(profile.formatted(tags)),
                    200);
            var report = request(doctor, "/audit/prescription", audit, 200);
            assertThat(report.path("status").asString())
                    .isEqualTo(tags.isEmpty() ? "PASS" : "BLOCK");
        }
        assertThat(request(doctor, "/analytics/overview", null, 200).path("blocked"))
                .isEqualTo(blocked);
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
    void fractionalIdsAndQuantitiesCannotBeSilentlyTruncated() throws Exception {
        var doctor = login("dr_zhang");
        request(
                doctor,
                "/audit/prescription",
                """
                {"patientId":1,"items":[{"drugId":3,"qty":1.9}]}
                """,
                400);
        request(
                doctor,
                "/scheduling/optimize",
                """
                {"examCodes":["CT_CHEST"],"queueOverrides":{"5":0.7}}
                """,
                400);
        String publish = "/scheduling/simulate-queue";
        int before = ctQueue(doctor);
        request(doctor, publish, "{\"deptId\":5.9,\"currentQueueCount\":11}", 400);
        request(doctor, publish, "{\"deptId\":5,\"currentQueueCount\":-0.5}", 400);
        assertThat(ctQueue(doctor)).isEqualTo(before);
    }

    @Test
    void integerValidationPreservesDecimalPricesAndRejectsFractionalStock() throws Exception {
        var pharmacist = login("pharm1");
        String drug =
                """
{"drugCode":"DEMO_DECIMAL","name":"实训测试药","category":"测试","spec":"测试规格",
 "unit":"盒","price":12.35,"maxSingleDose":2,"stockQty":%s,"safetyStock":1,"batchNo":"LAB","expiresOn":"2099-01-01"}
""";
        for (String qty : new String[] {"1.9", "1e1"}) {
            request(pharmacist, "/pharmacy/drugs", drug.formatted(qty), 400);
        }
        var saved = request(pharmacist, "/pharmacy/drugs", drug.formatted("5"), 200);
        assertThat(saved.path("price").decimalValue()).isEqualByComparingTo("12.35");
        assertThat(saved.path("stockQty").asInt()).isEqualTo(5);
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
    void previewDoesNotWriteQueuesAndOnlyAuthorizedStaffCanPublish() throws Exception {
        var patient = login("patient1");
        var staff = login("cashier1");
        String publish = "/scheduling/simulate-queue";
        String change = "{\"deptId\":5,\"currentQueueCount\":25}";
        String preview = "{\"examCodes\":[\"CT_CHEST\"],\"queueOverrides\":{\"5\":10}}";
        assertThat(
                        request(patient, "/scheduling/optimize", preview, 200)
                                .path("steps")
                                .get(0)
                                .path("queueAhead")
                                .asInt())
                .isEqualTo(10);
        request(patient, publish, change, 403);
        assertThat(ctQueue(patient)).isEqualTo(18);
        try {
            request(staff, publish, change, 200);
            assertThat(ctQueue(patient)).isEqualTo(25);
        } finally {
            request(staff, publish, "{\"deptId\":5,\"currentQueueCount\":18}", 200);
        }
    }

    private int ctQueue(String token) throws Exception {
        for (var room : request(token, "/analytics/dept-congestion", null, 200))
            if (room.path("deptId").asInt() == 5) return room.path("queue").asInt();
        throw new AssertionError("缺少 CT 检查室");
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
        pastVisit(profile.path("id").asLong());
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
        String code =
                request(null, "/auth/patient-sms/signup", "{\"phone\":\"13800000911\"}", 200)
                        .path("demoCode")
                        .asString();
        String account =
                """
                {"username":"demo_user","password":"123456","realName":"演示用户","role":"ADMIN",
                 "phone":"13800000911","code":"%s"}
                """
                        .formatted(code);
        var user = request(null, "/auth/register", account, 200);
        assertThat(user.path("role").asString()).isEqualTo("PATIENT");
        request(null, "/auth/register", account, 409);
        var session = request(null, "/auth/login", account, 200);
        String token = session.path("token").asString();
        long id = session.path("patientId").asLong();
        assertThat(request(token, "/auth/me", null, 200).path("patientId").asLong()).isEqualTo(id);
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

    private List<Long> pendingPrescriptionIds(String pharmacist) throws Exception {
        var ids = new ArrayList<Long>();
        for (var row : request(pharmacist, "/pharmacy/prescriptions/pending", null, 200)) {
            ids.add(row.path("prescription").path("id").asLong());
        }
        return ids;
    }

    @Test
    void fullVisitAndInventoryRollback() throws Exception {
        var patient = login("patient1");
        var doctor = login("dr_zhang");
        var cashier = login("cashier1");
        var pharmacist = login("pharm1");
        var admin = login("admin");
        var before = request(admin, "/analytics/overview", null, 200);
        long patientId = request(patient, "/auth/me", null, 200).path("patientId").asLong();
        var reg =
                request(
                                patient,
                                "/registrations",
                                "{\"patientId\":" + patientId + ",\"scheduleId\":1}",
                                200)
                        .path("id")
                        .asLong();
        assertThat(request(doctor, "/doctor/queue", null, 200).size()).isZero();
        assertThat(request(doctor, "/doctor/summary", null, 200).path("waiting").asInt()).isZero();
        request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 409);
        var bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
        String pay = "{\"payMethod\":\"MOCK_CASH\"}";
        request(patient, "/billing/" + bill + "/pay", pay, 200);
        request(cashier, "/billing/" + bill + "/pay", pay, 409);
        assertThat(request(login("dr_li"), "/doctor/queue", null, 200).size()).isZero();
        var queued = request(doctor, "/doctor/queue", null, 200).get(0);
        assertThat(queued.path("id").asLong()).isEqualTo(reg);
        assertThat(queued.path("patientName").asString()).isEqualTo("赵测试");
        assertThat(queued.path("allergyTags").asString()).isEqualTo("青霉素");
        assertThat(queued.has("phone") || queued.has("idCardMasked")).isFalse();
        assertThat(request(doctor, "/doctor/summary", null, 200).path("waiting").asInt()).isOne();
        // 已付后仍要遵守打卡门禁，未采集标签不可在队列中伪造为无过敏。
        try {
            db.sql("update patient_profile set allergy_tags=null where id=1").update();
            var row = request(doctor, "/doctor/queue", null, 200).get(0);
            assertThat(row.path("allergyTags").isNull()).isTrue();
            request(doctor, "/doctor/duty-status", "{\"onDutyStatus\":\"PAUSED\"}", 200);
            request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 409);
            var precheck =
                    request(
                            doctor,
                            "/audit/prescription",
                            """
                            {"patientId":1,"items":[{"drugId":1,"qty":1}]}
                            """,
                            200);
            assertThat(precheck.path("status").asString()).isEqualTo("PASS");
        } finally {
            db.sql("update patient_profile set allergy_tags='青霉素' where id=1").update();
            request(doctor, "/doctor/duty-status", "{\"onDutyStatus\":\"ON_DUTY\"}", 200);
        }
        assertThat(
                        request(doctor, "/doctor/queue", null, 200)
                                .get(0)
                                .path("allergyTags")
                                .asString())
                .isEqualTo("青霉素");
        String current = "/doctor/current-consultation";
        request(null, current, null, 401);
        for (var other : List.of(admin, cashier, pharmacist, patient)) {
            request(other, current, null, 403);
        }
        assertThat(request(doctor, current, null, 200).isNull()).isTrue();
        request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 200);
        request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 409);
        assertThat(request(login("dr_li"), current + "?doctorId=2", null, 200).isNull()).isTrue();
        var active = request(doctor, current, null, 200);
        assertThat(active.path("id").asLong()).isEqualTo(reg);
        assertThat(active.path("status").asString()).isEqualTo("IN_CONSULT");
        assertThat(active.path("patientName").asString()).isEqualTo("赵测试");
        assertThat(active.path("allergyTags").asString()).isEqualTo("青霉素");
        assertThat(active.path("record").isNull()).isTrue();
        assertThat(active.toString()).doesNotContain("phone", "idCard", "emergencyNote");
        assertThat(request(doctor, "/doctor/queue", null, 200).size()).isZero();
        String head = "{\"regId\":" + reg + ",";
        request(
                doctor,
                "/doctor/records",
                head + "\"chiefComplaint\":\"测试\",\"diagnosis\":\"演示\"}",
                200);
        var resumed = request(login("dr_zhang"), current, null, 200);
        assertThat(resumed.path("record").path("diagnosis").asString()).isEqualTo("演示");
        assertThat(resumed.path("record").path("chiefComplaint").asString()).isEqualTo("测试");
        String rx = "/doctor/prescriptions";
        String item = "{\"drugId\":%d,\"qty\":%d,\"dosageUsage\":\"演示\"}";
        String items = head + "\"items\":[";
        request(doctor, rx, items + "{\"drugId\":3,\"qty\":1.9,\"dosageUsage\":\"演示\"}]}", 400);
        assertThat(request(patient, "/patients/1/history", null, 200).path("prescriptions").size())
                .isZero();
        var block = request(doctor, rx, items + item.formatted(1, 1) + "]}", 422);
        assertThat(block.get(0).path("reason").asString()).isNotBlank();
        assertThat(block.get(0).path("suggestion").asString()).isNotBlank();
        assertThat(block.get(0).path("ruleType").asString()).isEqualTo("ALLERGY");
        assertThat(request(patient, "/billing/pending", null, 200).size()).isZero();
        assertThat(request(admin, "/analytics/overview", null, 200).path("blocked").asLong())
                .isEqualTo(before.path("blocked").asLong() + 1);
        assertThat(
                        request(patient, "/patients/1/history", null, 200)
                                .path("prescriptions")
                                .get(0)
                                .path("status")
                                .asString())
                .isEqualTo("AUDIT_BLOCKED");
        var warned =
                request(
                        doctor,
                        rx,
                        items + item.formatted(2, 1) + "," + item.formatted(7, 4) + "]}",
                        200);
        assertThat(warned.path("audit").path("status").asString()).isEqualTo("WARN");
        assertThat(request(patient, "/billing/pending", null, 200).size()).isZero();
        long insufficientId = warned.path("prescription").path("id").asLong();
        var approved = request(doctor, rx, items + item.formatted(7, 1) + "]}", 200);
        long approvedId = approved.path("prescription").path("id").asLong();
        assertThat(approvedId).isPositive().isNotEqualTo(insufficientId);
        assertThat(insufficientId).isPositive();
        assertThat(approved.path("prescription").path("status").asString())
                .isEqualTo("PENDING_REVIEW");
        assertThat(request(patient, "/billing/pending", null, 200).size()).isZero();
        for (long id : List.of(insufficientId, approvedId)) {
            String review = "/pharmacy/reviews/" + id;
            request(doctor, review, "{\"approve\":true}", 403);
            request(pharmacist, review, "{\"approve\":true}", 200);
            request(pharmacist, review, "{\"approve\":true}", 409);
        }
        staffRooms();
        var order =
                request(
                        doctor,
                        "/doctor/exam-orders",
                        head + "\"examCodes\":[\"CT_CHEST\",\"US_ABD\",\"BLOOD_FAST\",\"ECG\"]}",
                        200);
        assertThat(order.path("naiveMinutes").asInt()).isEqualTo(157);
        assertThat(order.path("optimizedMinutes").asInt()).isEqualTo(117);
        assertThat(order.path("savedMinutes").asInt()).isEqualTo(40);
        assertThat(order.path("status").asString()).isEqualTo("PENDING_PAY");
        assertThat(
                        request(admin, "/analytics/overview", null, 200)
                                .path("averageSavedMinutes")
                                .asInt())
                .isEqualTo(40);
        var route =
                request(patient, "/scheduling/exam-orders/" + order.path("id").asLong(), null, 200);
        try {
            request(
                    doctor,
                    "/scheduling/simulate-queue",
                    "{\"deptId\":5,\"currentQueueCount\":10}",
                    200);
            assertThat(
                            request(
                                    patient,
                                    "/scheduling/exam-orders/" + order.path("id").asLong(),
                                    null,
                                    200))
                    .isEqualTo(route);
        } finally {
            request(
                    doctor,
                    "/scheduling/simulate-queue",
                    "{\"deptId\":5,\"currentQueueCount\":18}",
                    200);
        }
        assertThat(route.size()).isEqualTo(4);
        assertThat(route.get(3).path("endOffsetMin").asInt()).isEqualTo(117);
        assertThat(route.get(0).path("examCode").asString()).isEqualTo("ECG");
        request(doctor, "/doctor/registrations/" + reg + "/finish", "{}", 200);
        assertThat(request(doctor, current, null, 200).isNull()).isTrue();
        request(doctor, "/doctor/registrations/" + reg + "/finish", "{}", 409);
        var pending = request(cashier, "/billing/pending?patientId=1", null, 200);
        assertThat(pending.size()).isEqualTo(3);
        for (var b : pending)
            request(cashier, "/billing/" + b.path("id").asLong() + "/pay", pay, 200);
        assertThat(pendingPrescriptionIds(pharmacist))
                .containsExactlyInAnyOrder(insufficientId, approvedId);
        // 验证失败重试也不会更改库存、版本号或已收账款。
        var snapshot =
                db.sql("select id,stock_qty,version from drug where id in (2,7) order by id");
        var prior = snapshot.query().listOfRows();
        assertThat(prior).hasSize(2);
        for (int attempt = 0; attempt < 2; attempt++) {
            request(
                    pharmacist,
                    "/pharmacy/prescriptions/" + insufficientId + "/dispense",
                    "{}",
                    409);
            assertThat(snapshot.query().listOfRows()).isEqualTo(prior);
            assertThat(
                            db.sql(
                                            "select count(*) from billing_record where"
                                                + " biz_type='RX' and biz_id=? and status='PAID'")
                                    .param(insufficientId)
                                    .query(Integer.class)
                                    .single())
                    .isOne();
            assertThat(
                            db.sql("select status from prescription where id=?")
                                    .param(insufficientId)
                                    .query(String.class)
                                    .single())
                    .isEqualTo("PAID");
        }
        String dispense = "/pharmacy/prescriptions/" + approvedId + "/dispense";
        assertThat(request(pharmacist, dispense, "{}", 200).path("status").asString())
                .isEqualTo("DISPENSED");
        request(pharmacist, dispense, "{}", 409);
        assertThat(pendingPrescriptionIds(pharmacist)).containsExactly(insufficientId);
        var stocks = request(pharmacist, "/pharmacy/drugs", null, 200);
        assertThat(stocks.get(1).path("stockQty").asInt()).isEqualTo(95);
        assertThat(stocks.get(6).path("stockQty").asInt()).isEqualTo(2);
        var history = request(patient, "/patients/1/history", null, 200);
        assertThat(history.path("records").size()).isOne();
        assertThat(history.path("exams").get(0).path("status").asString()).isEqualTo("SCHEDULED");
        var revenue =
                request(admin, "/analytics/overview", null, 200).path("revenue").decimalValue();
        var receipts =
                request(cashier, "/billing/records", null, 200).path("todayTotal").decimalValue();
        assertThat(revenue).isEqualByComparingTo(receipts);
        // 挂号 15 + 检查 483 + 两张有效处方 (26 + 5 × 19.20)，整方发药失败不改变支付记录。
        assertThat(revenue.subtract(before.path("revenue").decimalValue()))
                .isEqualByComparingTo("620.00");
        assertThat(request(admin, "/analytics/daily-revenue", null, 200).size()).isEqualTo(3);
    }

    @Test
    void liveRouteExcludesSimulationOtherPatientsAndUnpaidWork() throws Exception {
        var patient = login("patient1");
        var admin = login("admin");
        var mine = "/scheduling/my-route";
        var queue = "/scheduling/queue";
        request(patient, queue, null, 403);
        request(admin, mine, null, 403);
        staffRooms();
        try {
            db.sql(
                            """
insert into exam_order(id,order_no,reg_id,patient_id,doctor_id,total_amount,status)
values(80001,'live-first',1,2,2,50,'SCHEDULED'),(80002,'live-mine',1,1,2,60,'SCHEDULED'),
(80003,'live-unpaid',1,1,2,80,'PENDING_PAY')
""")
                    .update();
            db.sql(
                            """
insert into exam_schedule_plan(id,exam_order_id,step_order,input_order,exam_code,exam_name,dept_id,floor_no,service_minutes)
values (81001,80001,1,1,'CT_CHEST','前一位',5,1,12),
(81002,80001,2,2,'CT_CHEST_1','前一位第二项',5,1,15),
(81003,80002,2,1,'CT_CHEST','本次胸部检查',5,1,6),
(81004,80002,1,2,'ECG','本次心电图',6,2,5),
(81005,80003,1,1,'US_ABD','未缴费',4,3,10)
""")
                    .update();
            db.sql(
                            """
insert into billing_record(bill_no,reg_id,patient_id,biz_type,biz_id,amount,status,paid_at)
values ('live-first',1,2,'EXAM',80001,50,'PAID','2026-10-01 08:00:00'),
('live-mine',1,1,'EXAM',80002,60,'PAID','2026-10-01 08:01:00')
""")
                    .update();
            var data = request(patient, mine, null, 200);
            assertThat(data.toString()).doesNotContain("前一位", "未缴费");
            var plan = data.path("plan");
            assertThat(plan.path("naiveSteps").get(0).path("queueAhead").asInt()).isOne();
            assertThat(plan.path("naiveSteps").get(0).path("waitMinutes").asInt()).isEqualTo(27);
            assertThat(plan.path("steps").get(0).path("examCode").asString()).isEqualTo("ECG");
            assertThat(plan.path("savedMinutes").asInt()).isPositive();
            request(admin, queue, null, 200);
            request(patient, queue + "/81003/complete", "{\"text\":\"实训检查报告\"}", 403);
            request(admin, queue + "/81005/complete", "{\"text\":\"实训检查报告\"}", 404);
            request(admin, queue + "/81001/complete", "{\"text\":\"实训检查报告\"}", 200);
            request(admin, queue + "/81001/complete", "{\"text\":\"实训检查报告\"}", 404);
            request(admin, queue + "/81002/complete", "{\"text\":\"实训检查报告\"}", 200);
            assertThat(
                            request(patient, mine, null, 200)
                                    .path("plan")
                                    .path("naiveSteps")
                                    .get(0)
                                    .path("queueAhead")
                                    .asInt())
                    .isZero();
            request(admin, queue + "/81003/complete", "{\"text\":\"实训检查报告\"}", 409);
            request(admin, queue + "/81004/complete", "{\"text\":\"实训检查报告\"}", 200);
            request(admin, queue + "/81003/complete", "{\"text\":\"实训检查报告\"}", 200);
            assertThat(
                            db.sql("select status from exam_order where id=80002")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("DONE");
        } finally {
            db.sql("delete from billing_record where bill_no in ('live-first','live-mine')")
                    .update();
            db.sql("delete from exam_schedule_plan where exam_order_id between 80001 and 80003")
                    .update();
            db.sql("delete from exam_order where id between 80001 and 80003").update();
        }
    }

    @Test
    void catalogManagementRestrictsEditsAndRejectsCycles() throws Exception {
        var admin = login("admin");
        var patient = login("patient1");
        String catalog = "/admin/exams";
        request(patient, catalog, null, 403);
        var list = request(admin, catalog, null, 200).path("items");
        assertThat(list.size()).isEqualTo(60);
        var groups = new java.util.HashSet<String>();
        for (var exam : list) groups.add(exam.path("category").asString());
        assertThat(groups).hasSize(9);
        String body =
                """
                {"name":"临时项目","examCode":"TEMP_EXAM","category":"专科检查","deptId":3,
                "price":23,"durationMinutes":8,"prepMinutes":2,"requiresFasting":false,
                "enabled":true,"prerequisites":[]}
                """
                        .strip();
        request(login("dr_zhang"), catalog, body, 403);
        request(admin, catalog, body.replace("\"deptId\":3", "\"deptId\":1"), 400);
        try {
            var newItem = request(admin, catalog, body, 200);
            request(admin, catalog, body, 409);
            String edit = "{\"id\":" + newItem.path("id").asLong() + "," + body.substring(1);
            request(
                    admin,
                    catalog,
                    edit.replace(
                            "[]",
                            "[{\"beforeExamCode\":\"TEMP_EXAM\",\"minGapMinutes\":0,\"reason\":\"循环\"}]"),
                    400);
            request(admin, catalog, edit.replace("true", "false"), 200);
            assertThat(request(patient, "/scheduling/exam-items", null, 200).toString())
                    .doesNotContain("TEMP_EXAM");
            request(admin, catalog, edit, 200);
            assertThat(request(patient, "/scheduling/exam-items", null, 200).toString())
                    .contains("TEMP_EXAM");
        } finally {
            db.sql("delete from exam_item where exam_code='TEMP_EXAM'").update();
        }
    }

    @Test
    void pendingOnlyRefundKeepsReportsAndNetPaid() throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            staffRooms();
            var admin = login("admin");
            var doctor = login("dr_zhang");
            var patient = login("patient1");
            var cashier = login("cashier1");
            String payment = "{\"payMethod\":\"MOCK_CASH\"}";
            var reg =
                    request(patient, "/registrations", "{\"patientId\":1,\"scheduleId\":1}", 200)
                            .path("id")
                            .asLong();
            var visit = "/doctor/registrations/" + reg;
            var bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
            request(patient, "/billing/" + bill + "/pay", payment, 200);
            request(doctor, visit + "/call", "{}", 200);
            for (var codes : List.of("\"CT_CHEST\",\"ECG\"", "\"CT_CHEST\""))
                request(
                        doctor,
                        "/doctor/exam-orders",
                        "{\"regId\":" + reg + ",\"examCodes\":[" + codes + "]}",
                        200);
            request(doctor, visit + "/finish", "{}", 200);
            for (var b : request(patient, "/billing/pending", null, 200))
                request(patient, "/billing/" + b.path("id").asLong() + "/pay", payment, 200);
            var exams = request(patient, "/scheduling/journey", null, 200).path("exams");
            var a = exams.get(0);
            var b = exams.get(1);
            var c = exams.get(2);
            String partial = "/scheduling/orders/" + a.path("orderId").asLong() + "/refund";
            String all = "/scheduling/orders/" + c.path("orderId").asLong() + "/refund";
            String why = "{\"reason\":\"实训改期\"}";
            request(
                    admin,
                    "/scheduling/queue/" + a.path("id").asLong() + "/complete",
                    "{\"text\":\"已查\"}",
                    200);
            request(cashier, partial, "{\"reason\":\"金额变化\",\"expectedAmount\":0}", 409);
            assertThat(request(cashier, partial, why, 200).decimalValue())
                    .isEqualByComparingTo(b.path("price").decimalValue());
            request(cashier, partial, why, 409);
            assertThat(request(admin, all, why, 200).decimalValue())
                    .isEqualByComparingTo(c.path("price").decimalValue());
            assertThat(request(cashier, "/billing/records", null, 200).toString())
                    .contains("refundAmount", "REFUNDED");
            var visitInfo = request(patient, "/scheduling/journey", null, 200);
            assertThat(visitInfo.path("visits").get(0).path("status").asString())
                    .isEqualTo("RETURN_WAIT");
            assertThat(visitInfo.path("exams").get(0).path("reportText").asString())
                    .isEqualTo("已查");
            assertThat(
                            db.sql(
                                            "select amount from billing_record where"
                                                    + " biz_type='EXAM' and biz_id=?")
                                    .param(a.path("orderId").asLong())
                                    .query(java.math.BigDecimal.class)
                                    .single())
                    .isEqualByComparingTo(a.path("price").decimalValue());
        } finally {
            manager.rollback(tx);
        }
    }

    @Test
    void batchesExpireAndEarliestUsableIsTakenFirst() throws Exception {
        var pharm = login("pharm1");
        var path = "/pharmacy/drugs";
        var id =
                request(
                                pharm,
                                path,
                                """
{"drugCode":"FEFO","name":"批次测试","category":"实训","spec":"实训","unit":"盒","price":5,"stockQty":3,"safetyStock":1,"maxSingleDose":1,"batchNo":"B","expiresOn":"2099-01-01"}
""",
                                200)
                        .path("id")
                        .asLong();
        var input =
                "{\"id\":" + id + ",\"stockQty\":2,\"batchNo\":\"A\",\"expiresOn\":\"2098-01-01\"}";
        request(pharm, path, input, 200);
        request(pharm, path, input.replace("2098", "2097"), 409);
        var stock = context.getBean(com.smarthis.module.pharmacy.StockWriter.class);
        stock.take(id, 1);
        assertThat(
                        db.sql("select remaining from drug_batch where drug_id=? and batch_no='A'")
                                .param(id)
                                .query(Integer.class)
                                .single())
                .isOne();
        db.sql("update drug_batch set expires_on='2001-01-01' where drug_id=? and batch_no='B'")
                .param(id)
                .update();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> stock.take(id, 2))
                .isInstanceOf(com.smarthis.common.BusinessException.class);
        assertThat(
                        db.sql("select stock_qty from drug where id=?")
                                .param(id)
                                .query(Integer.class)
                                .single())
                .isEqualTo(4);
        assertThat(request(pharm, path, null, 200).toString()).contains("\"expiredQty\":3");
    }

    @Test
    void expiredSlotsCannotBeBookedOrPaidAndClinicQueueCountsPaidOnly() throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            var patient = login("patient1");
            var doctor = login("dr_zhang");
            var body = "{\"patientId\":1,\"scheduleId\":1}";
            db.sql("update doctor_schedule set time_slot='AM' where id=1").update();
            db.sql("update department set am_minutes=30 where id=1").update();
            assertThat(request(patient, "/schedules", null, 200).get(0).path("expired").asBoolean())
                    .isTrue();
            request(patient, "/registrations", body, 409);
            db.sql("update department set am_minutes=180 where id=1").update();
            var reg = request(patient, "/registrations", body, 200).path("id").asLong();
            var bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
            var payment = "{\"payMethod\":\"MOCK_CASH\"}";
            var pay = "/billing/" + bill + "/pay";
            db.sql("update department set am_minutes=30 where id=1").update();
            request(patient, pay, payment, 409);
            assertThat(
                            request(patient, "/departments", null, 200)
                                    .get(0)
                                    .path("currentQueueCount")
                                    .asInt())
                    .isZero();
            db.sql("update department set am_minutes=180 where id=1").update();
            request(patient, pay, payment, 200);
            assertThat(
                            request(patient, "/departments", null, 200)
                                    .get(0)
                                    .path("currentQueueCount")
                                    .asInt())
                    .isOne();
            request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 200);
            assertThat(
                            request(patient, "/departments", null, 200)
                                    .get(0)
                                    .path("currentQueueCount")
                                    .asInt())
                    .isZero();
        } finally {
            manager.rollback(tx);
        }
    }

    private void race(String a, String pathA, String b, String pathB) throws Exception {
        var start = new java.util.concurrent.CountDownLatch(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<java.util.concurrent.Future<Integer>>();
            for (var attempt : List.of(List.of(a, pathA), List.of(b, pathB))) {
                results.add(
                        pool.submit(
                                () -> {
                                    start.countDown();
                                    start.await();
                                    return mvc.perform(
                                                    post("/api/v1" + attempt.get(1))
                                                            .header(
                                                                    "Authorization",
                                                                    "Bearer " + attempt.get(0))
                                                            .contentType("application/json")
                                                            .content("{}"))
                                            .andReturn()
                                            .getResponse()
                                            .getStatus();
                                }));
            }
            assertThat(List.of(results.getFirst().get(), results.getLast().get()))
                    .containsExactlyInAnyOrder(200, 409);
        }
    }

    @RepeatedTest(5)
    void arrivalAcrossVisitsSerializesAndMissedPatientsKeepPriority() throws Exception {
        var patient = login("patient1");
        String steps = "/scheduling/steps/", tech = "/scheduling/tech/";
        try {
            for (int dept : List.of(5, 6)) {
                db.sql(
                                """
insert into sys_user(username,password_hash,real_name,role,dept_id,on_duty_status,duty_date)
select ?,password_hash,'签到测试','TECH',?,'ON_DUTY',current_date from sys_user where username='patient1'
""")
                        .params("arrival-tech-" + dept, dept)
                        .update();
            }
            db.sql(
                            """
insert into sys_user(username,password_hash,real_name,role)
select 'arrival-second',password_hash,'第二位','PATIENT' from sys_user where username='patient1'
""")
                    .update();
            db.sql(
                            "update patient_profile set user_id=(select id from sys_user where"
                                    + " username='arrival-second') where id=2 and user_id is null")
                    .update();
            var second = login("arrival-second");
            var ct = login("arrival-tech-5");
            var ecg = login("arrival-tech-6");
            db.sql(
                            """
insert into exam_order(id,order_no,reg_id,patient_id,doctor_id,total_amount,status)
values (86001,'arrival-1',86001,1,2,50,'SCHEDULED'),(86002,'arrival-2',86002,1,2,60,'SCHEDULED'),
(86003,'arrival-3',86003,2,2,50,'SCHEDULED')
""")
                    .update();
            db.sql(
                            """
insert into exam_schedule_plan(id,exam_order_id,step_order,input_order,exam_code,exam_name,dept_id,floor_no,service_minutes)
values (87001,86001,1,1,'CT_CHEST','胸部检查',5,1,6),(87002,86002,1,1,'ECG','心电图',6,2,5),
(87003,86003,1,1,'CT_CHEST','胸部检查',5,1,6)
""")
                    .update();
            db.sql(
                            """
insert into billing_record(bill_no,reg_id,patient_id,biz_type,biz_id,amount,status,paid_at)
values ('arrival-1',86001,1,'EXAM',86001,50,'PAID','2026-10-01 08:00:00'),
('arrival-2',86002,1,'EXAM',86002,60,'PAID','2026-10-01 08:01:00'),
('arrival-3',86003,2,'EXAM',86003,50,'PAID','2026-10-01 08:02:00')
""")
                    .update();
            request(second, steps + "87001/check-in", "{}", 403);
            request(ct, steps + "87001/check-in", "{}", 403);
            race(patient, steps + "87001/check-in", patient, steps + "87002/check-in");
            var route = request(patient, "/scheduling/my-route", null, 200);
            var first = route.path("plan").path("steps").get(0).path("examCode").asString();
            var active = route.path("arrivals").path(first);
            assertThat(active.path("state").asString()).isEqualTo("READY");
            race(ct, tech + "87001/call", ecg, tech + "87002/call");
            boolean isCt = active.path("id").asLong() == 87001;
            request(patient, steps + (isCt ? 87002 : 87001) + "/check-in", "{}", 409);
            request(isCt ? ct : ecg, tech + active.path("id").asLong() + "/missed", "{}", 200);
            request(second, steps + "87003/check-in", "{}", 200);
            assertThat(
                            request(second, "/scheduling/my-route", null, 200)
                                    .path("plan")
                                    .path("steps")
                                    .get(0)
                                    .path("queueAhead")
                                    .asInt())
                    .isZero();
            request(ct, tech + "87003/call", "{}", 200);
            request(patient, steps + "87001/check-in", "{}", 200);
            assertThat(
                            request(patient, "/scheduling/my-route", null, 200)
                                    .path("plan")
                                    .path("steps")
                                    .get(0)
                                    .path("queueAhead")
                                    .asInt())
                    .isOne();
            request(ct, tech + "87003/missed", "{}", 200);
            request(second, steps + "87003/check-in", "{}", 200);
            request(ct, tech + "87003/call", "{}", 409);
            db.sql("update exam_schedule_plan set arrived_at='2020-01-01 10:00:00' where id=87001")
                    .update();
            request(ct, tech + "87001/call", "{}", 409);
            request(patient, steps + "87001/check-in", "{}", 200);
            request(ct, tech + "87001/call", "{}", 200);
        } finally {
            db.sql(
                            "delete from billing_record where bill_no in"
                                    + " ('arrival-1','arrival-2','arrival-3')")
                    .update();
            db.sql("delete from exam_schedule_plan where exam_order_id between 86001 and 86003")
                    .update();
            db.sql("delete from exam_order where id between 86001 and 86003").update();
            db.sql(
                            "update patient_profile set user_id=null where id=2 and user_id=(select"
                                    + " id from sys_user where username='arrival-second')")
                    .update();
            db.sql(
                            "delete from sys_user where username in"
                                    + " ('arrival-second','arrival-tech-5','arrival-tech-6')")
                    .update();
        }
    }

    private void staffRooms() {
        db.sql(
                        """
insert into sys_user(username,password_hash,real_name,role,dept_id,on_duty_status,duty_date)
select concat('fixture-tech-',d.id),'!','测试值班','TECH',d.id,'ON_DUTY',current_date
from department d where d.dept_type='EXAM' and not exists (
    select 1 from sys_user u where u.username=concat('fixture-tech-',d.id))
""")
                .update();
    }

    private String technician(String phone, int dept) throws Exception {
        var secret = java.util.UUID.randomUUID().toString();
        var data =
                json.writeValueAsString(
                        java.util.Map.of(
                                "phone",
                                phone,
                                "password",
                                secret,
                                "realName",
                                "联测医技",
                                "role",
                                "TECH"));
        var id = request(null, "/auth/signup", data, 200).path("id").asLong();
        String path = "/admin/users/" + id + "/review";
        request(login("admin"), path, "{\"approve\":true,\"deptId\":1}", 400);
        request(login("admin"), path, "{\"approve\":true,\"deptId\":" + dept + "}", 200);
        return request(
                        null,
                        "/auth/login",
                        json.writeValueAsString(
                                java.util.Map.of("username", phone, "password", secret)),
                        200)
                .path("token")
                .asString();
    }

    @Test
    void paidRoomReportsReturnVisitAndReviewedReplacement() throws Exception {
        // 在独立的回滚事务内走完整链路，避免污染原有统计和库存测试。
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            var tech = technician("13900000851", 5);
            var other = technician("13900000852", 6);
            var patient = login("patient1");
            var doctor = login("dr_zhang");
            var pharm = login("pharm1");
            var queue = "/scheduling/tech/queue";
            var journey = "/scheduling/journey";
            var reviews = "/pharmacy/reviews";
            String payment = "{\"payMethod\":\"MOCK_CASH\"}";
            request(tech, "/patients/1", null, 403);
            request(tech, journey, null, 403);
            request(patient, queue, null, 403);
            request(tech, reviews, null, 403);
            var reg =
                    request(patient, "/registrations", "{\"patientId\":1,\"scheduleId\":1}", 200)
                            .path("id")
                            .asLong();
            var visit = "/doctor/registrations/" + reg;
            var bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
            request(patient, "/billing/" + bill + "/pay", payment, 200);
            request(doctor, visit + "/call", "{}", 200);
            var header = "{\"regId\":" + reg + ",";
            var items = "\"items\":[{\"drugId\":7,\"qty\":1,\"dosageUsage\":\"示例\"}]}";
            db.sql(
                            "update sys_user set on_duty_status='OFF_DUTY' where username like"
                                    + " 'fixture-tech-%'")
                    .update();
            assertThat(request(tech, "/scheduling/tech/duty", null, 200).asBoolean()).isFalse();
            request(doctor, "/doctor/exam-orders", header + "\"examCodes\":[\"CT_CHEST\"]}", 409);
            request(tech, "/scheduling/tech/duty", "{\"onDuty\":true}", 200);
            request(other, "/scheduling/tech/duty", "{\"onDuty\":true}", 200);
            for (String code : List.of("CT_CHEST", "ECG"))
                request(
                        doctor,
                        "/doctor/exam-orders",
                        header + "\"examCodes\":[\"" + code + "\"]}",
                        200);
            request(doctor, "/doctor/prescriptions", header + items, 409);
            assertThat(request(doctor, visit + "/finish", "{}", 200).path("status").asString())
                    .isEqualTo("WAIT_EXAM");
            var progress = request(patient, journey, null, 200);
            assertThat(progress.path("visits").get(0).path("paidTotal").decimalValue())
                    .isPositive();
            var firstExam = progress.path("exams").get(0);
            assertThat(firstExam.path("price").decimalValue()).isPositive();
            db.sql("update exam_item set price=price+1 where exam_code='CT_CHEST'").update();
            assertThat(request(patient, journey, null, 200).path("exams").get(0).path("price"))
                    .isEqualTo(firstExam.path("price"));
            assertThat(request(tech, queue, null, 200).size()).isZero();
            for (var b : request(patient, "/billing/pending", null, 200))
                request(patient, "/billing/" + b.path("id").asLong() + "/pay", payment, 200);
            var ticket = request(tech, queue, null, 200).get(0);
            assertThat(ticket.path("examName").asString()).contains("CT");
            assertThat(request(other, queue, null, 200).size()).isOne();
            var step = "/scheduling/tech/" + ticket.path("id").asLong();
            String report = "{\"text\":\"实训报告已签发\"}";
            request(other, step + "/call", "{}", 403);
            request(tech, step + "/report", report, 409);
            request(tech, "/scheduling/tech/duty", "{\"onDuty\":false}", 409);
            var arrival = step.replace("/tech/", "/steps/");
            request(tech, step + "/call", "{}", 409);
            request(patient, arrival + "/check-in", "{}", 200);
            request(patient, arrival + "/check-in", "{}", 409);
            request(patient, arrival + "/leave", "{}", 200);
            request(patient, arrival + "/check-in", "{}", 200);
            var action = "/scheduling/orders/" + firstExam.path("orderId").asLong();
            request(patient, action + "/refund", "{\"reason\":\"改约\"}", 403);
            request(
                    patient,
                    action + "/reschedule",
                    "{\"date\":\"" + java.time.LocalDate.now().plusDays(1) + "\"}",
                    200);
            request(patient, arrival + "/check-in", "{}", 404);
            assertThat(request(tech, queue, null, 200).size()).isZero();
            assertThat(
                            request(patient, journey, null, 200)
                                    .path("exams")
                                    .get(0)
                                    .path("status")
                                    .asString())
                    .isEqualTo("RESCHEDULED");
            request(
                    patient,
                    action + "/reschedule",
                    "{\"date\":\"" + java.time.LocalDate.now() + "\"}",
                    200);
            db.sql("update sys_user set duty_date=null where role='TECH' and dept_id=5").update();
            assertThat(request(tech, "/scheduling/tech/duty", null, 200).asBoolean()).isFalse();
            request(patient, "/scheduling/my-route", null, 409);
            request(tech, step + "/call", "{}", 403);
            request(tech, "/scheduling/tech/duty", "{\"onDuty\":true}", 200);
            request(tech, step + "/call", "{}", 409);
            request(patient, arrival + "/check-in", "{}", 200);
            request(tech, step + "/call", "{}", 200);
            var firstCall = request(patient, "/scheduling/alerts", null, 200).toString();
            request(patient, arrival + "/leave", "{}", 409);
            request(other, step + "/missed", "{}", 403);
            request(tech, step + "/missed", "{}", 200);
            assertThat(request(patient, "/scheduling/alerts", null, 200).toString())
                    .contains("请重新签到");
            assertThat(request(tech, queue, null, 200).get(0).path("missed").asBoolean()).isTrue();
            request(tech, step + "/report", report, 409);
            request(patient, arrival + "/check-in", "{}", 200);
            request(tech, step + "/call", "{}", 200);
            request(tech, step + "/call", "{}", 409);
            assertThat(request(patient, "/scheduling/alerts", null, 200).toString())
                    .contains("已叫号")
                    .isNotEqualTo(firstCall);
            db.sql(
                            "insert into sys_user(username,password_hash,real_name,role) select"
                                + " 'fixture-alert',password_hash,'提醒测试','PATIENT' from sys_user"
                                + " where username='patient1'")
                    .update();
            db.sql(
                            "update patient_profile set user_id=(select id from sys_user where"
                                    + " username='fixture-alert') where id=2")
                    .update();
            assertThat(request(login("fixture-alert"), "/scheduling/alerts", null, 200).size())
                    .isZero();
            request(tech, "/scheduling/alerts", null, 403);
            request(tech, step + "/report", "{\"text\":\" \"}", 400);
            request(tech, "/scheduling/tech/duty", "{\"onDuty\":false}", 409);
            request(login("admin"), action + "/refund", "{\"reason\":\"测试\"}", 409);
            var peer = technician("13900000853", 5);
            request(peer, "/scheduling/tech/duty", "{\"onDuty\":true}", 200);
            var target =
                    request(tech, "/scheduling/tech/colleagues", null, 200)
                            .get(0)
                            .path("id")
                            .asLong();
            request(tech, step + "/handover", "{\"targetId\":" + target + "}", 200);
            request(tech, step + "/report", report, 409);
            request(tech, "/scheduling/tech/duty", "{\"onDuty\":false}", 200);
            request(peer, step + "/report", report, 200);
            assertThat(request(patient, "/scheduling/alerts", null, 200).toString())
                    .contains("报告已发布");
            tech = peer;
            request(tech, step + "/report", report, 404);
            assertThat(
                            request(patient, journey, null, 200)
                                    .path("exams")
                                    .get(0)
                                    .path("reportText")
                                    .asString())
                    .isEqualTo("实训报告已签发");
            request(doctor, visit + "/call", "{}", 409);
            step =
                    "/scheduling/tech/"
                            + request(other, queue, null, 200).get(0).path("id").asLong();
            request(patient, step.replace("/tech/", "/steps/") + "/check-in", "{}", 200);
            request(other, step + "/call", "{}", 200);
            request(other, step + "/report", report, 200);
            assertThat(request(doctor, "/doctor/queue", null, 200).get(0).path("status").asString())
                    .isEqualTo("RETURN_WAIT");
            request(login("dr_li"), visit + "/call", "{}", 409);
            request(doctor, visit + "/call", "{}", 200);
            var rx =
                    request(doctor, "/doctor/prescriptions", header + items, 200)
                            .path("prescription")
                            .path("id")
                            .asLong();
            assertThat(request(doctor, "/patients/1/medications", null, 200).toString())
                    .contains("布洛芬");
            request(doctor, visit + "/finish", "{}", 200);
            assertThat(request(pharm, reviews, null, 200).get(0).path("items").size()).isOne();
            request(login("admin"), "/admin/users/6/delete", "{\"username\":\"patient1\"}", 409);
            request(pharm, "/pharmacy/prescriptions/" + rx + "/dispense", "{}", 409);
            request(pharm, reviews + "/" + rx, "{\"approve\":false}", 400);
            request(pharm, reviews + "/" + rx, "{\"approve\":false,\"reason\":\"请核对用法\"}", 200);
            request(doctor, visit + "/call", "{}", 200);
            request(doctor, visit + "/finish", "{}", 409);
            assertThat(
                            request(doctor, reviews + "/returned/" + reg, null, 200)
                                    .get(0)
                                    .path("prescription")
                                    .path("reviewNote")
                                    .asString())
                    .isEqualTo("请核对用法");
            String replacement = header + "\"replacesId\":" + rx + "," + items;
            var revised =
                    request(doctor, "/doctor/prescriptions", replacement, 200)
                            .path("prescription")
                            .path("id")
                            .asLong();
            request(doctor, "/doctor/prescriptions", replacement, 409);
            request(doctor, visit + "/finish", "{}", 200);
            assertThat(request(patient, "/billing/pending", null, 200).size()).isZero();
            request(pharm, reviews + "/" + revised, "{\"approve\":true}", 200);
            assertThat(request(patient, "/billing/pending", null, 200).size()).isOne();
        } finally {
            manager.rollback(tx);
        }
    }

    @Test
    void mixedPrescriptionSeparatesPharmacyQueuesAndStock() throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            var admin = login("admin");
            var doctor = login("dr_zhang");
            var west = login("pharm1");
            var patient = login("patient1");
            long clinic =
                    db.sql("select id from department where code='TCM'").query(Long.class).single();
            long pharmacy =
                    db.sql("select id from department where code='TCM_PHARMACY'")
                            .query(Long.class)
                            .single();
            db.sql("update sys_user set dept_id=? where id=2").param(clinic).update();
            db.sql("update doctor_schedule set dept_id=? where id=1").param(clinic).update();
            db.sql(
                            """
insert into sys_user(username,password_hash,real_name,role,dept_id)
select 'fixture-tcm-reviewer',password_hash,'测试中药师','PHARMACIST',? from sys_user where id=5
""")
                    .param(pharmacy)
                    .update();
            var tcm = login("fixture-tcm-reviewer");
            long drug =
                    request(
                                    tcm,
                                    "/pharmacy/drugs",
                                    """
{"drugCode":"TCM-FIXTURE","name":"中药测试项","category":"实训","spec":"示例",
"unit":"包","price":5,"maxSingleDose":3,"stockQty":10,"safetyStock":2,"batchNo":"LAB","expiresOn":"2099-01-01"}
""",
                                    200)
                            .path("id")
                            .asLong();
            assertThat(request(west, "/pharmacy/drugs", null, 200).toString())
                    .doesNotContain("TCM-FIXTURE");
            request(
                    west,
                    "/pharmacy/drugs",
                    "{\"id\":"
                            + drug
                            + ",\"stockQty\":1,\"batchNo\":\"A\",\"expiresOn\":\"2099-01-01\"}",
                    403);
            long reg =
                    request(patient, "/registrations", "{\"patientId\":1,\"scheduleId\":1}", 200)
                            .path("id")
                            .asLong();
            var payment = "{\"payMethod\":\"MOCK_CASH\"}";
            long bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
            request(patient, "/billing/" + bill + "/pay", payment, 200);
            request(doctor, "/doctor/registrations/" + reg + "/call", "{}", 200);
            var issued =
                    request(
                                    doctor,
                                    "/doctor/prescriptions",
                                    """
{"regId":%d,"doseCount":2,"preparation":"实训说明","items":[{"drugId":2,"qty":1,"dosageUsage":"示例"},
{"drugId":%d,"qty":2,"dosageUsage":"示例"}]}
"""
                                            .formatted(reg, drug),
                                    200)
                            .path("prescriptions");
            assertThat(issued.size()).isEqualTo(2);
            assertThat(issued.get(0).path("pharmacyType").asString()).isEqualTo("WEST");
            assertThat(issued.get(1).path("pharmacyType").asString()).isEqualTo("TCM");
            assertThat(issued.get(1).path("doseCount").asInt()).isEqualTo(2);
            assertThat(issued.get(1).path("preparation").asString()).isEqualTo("实训说明");
            long westRx = issued.get(0).path("id").asLong(),
                    tcmRx = issued.get(1).path("id").asLong();
            String reviews = "/pharmacy/reviews";
            assertThat(
                            request(west, reviews, null, 200)
                                    .get(0)
                                    .path("prescription")
                                    .path("id")
                                    .asLong())
                    .isEqualTo(westRx);
            assertThat(
                            request(tcm, reviews, null, 200)
                                    .get(0)
                                    .path("prescription")
                                    .path("id")
                                    .asLong())
                    .isEqualTo(tcmRx);
            request(west, reviews + "/" + tcmRx, "{\"approve\":true}", 403);
            request(
                    admin,
                    "/pharmacy/drugs/" + drug + "/assignment",
                    "{\"pharmacyType\":\"WEST\"}",
                    409);
            request(tcm, reviews + "/" + tcmRx, "{\"approve\":true}", 200);
            bill = request(patient, "/billing/pending", null, 200).get(0).path("id").asLong();
            request(patient, "/billing/" + bill + "/pay", payment, 200);
            request(west, "/pharmacy/prescriptions/" + tcmRx + "/dispense", "{}", 409);
            request(tcm, "/pharmacy/prescriptions/" + tcmRx + "/dispense", "{}", 200);
            assertThat(
                            db.sql("select stock_qty from drug where id=?")
                                    .param(drug)
                                    .query(Integer.class)
                                    .single())
                    .isEqualTo(8);
        } finally {
            manager.rollback(tx);
        }
    }
}
