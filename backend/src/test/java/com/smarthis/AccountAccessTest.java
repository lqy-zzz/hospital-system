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

@org.springframework.test.context.TestPropertySource(properties = "smarthis.demo-sms=true")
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
        // 回滚事务里各次请求必须重新读取前一步写入的账单。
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

    @Test
    @org.springframework.transaction.annotation.Transactional
    void departmentScopeRejectsUnauthorizedAndInvalidRequests() throws Exception {
        var doctor = login("dr_zhang");
        var admin = login("admin");
        var patient = login("patient1");
        var desk = login("cashier1");
        var overview = "/analytics/overview";
        var queues = "/analytics/dept-congestion";
        var trend = "/analytics/daily-revenue";
        var own = request(doctor, overview, null, 200);
        assertThat(own.path("deptId").asLong()).isEqualTo(1);
        assertThat(own.get("revenue") == null || own.get("revenue").isNull()).isTrue();
        assertThat(own.get("lowStock") == null || own.get("lowStock").isNull()).isTrue();
        for (var room : request(doctor, queues, null, 200)) {
            if (!"EXAM".equals(room.path("deptType").asString()))
                assertThat(room.path("deptId").asInt()).isEqualTo(1);
        }
        assertThat(request(doctor, queues + "?deptId=1", null, 200).size()).isEqualTo(1);
        for (String endpoint : java.util.List.of(overview, queues)) {
            request(doctor, endpoint + "?deptId=1", null, 200);
            request(doctor, endpoint + "?deptId=2", null, 403);
        }
        request(doctor, trend + "?deptId=1", null, 403);
        request(desk, overview + "?deptId=1", null, 403);
        request(desk, trend + "?deptId=1", null, 403);
        request(patient, queues + "?deptId=1", null, 403);
        request(patient, "/billing/pending?deptId=1", null, 403);
        request(doctor, "/billing/records?deptId=1", null, 403);
        request(login("pharm1"), queues + "?deptId=1", null, 403);
        db.sql("update department set enabled=0 where id=2").update();
        for (String endpoint :
                java.util.List.of(
                        overview, queues, trend, "/billing/pending", "/billing/records")) {
            for (long id : new long[] {0, -1, 2, 5, 9999999})
                request(admin, endpoint + "?deptId=" + id, null, 400);
        }
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void registrationDepartmentDeterminesEveryBillAndDashboardMetric() throws Exception {
        var admin = login("admin");
        var desk = login("cashier1");
        String overview = "/analytics/overview?deptId=";
        String history = "/billing/records?deptId=";
        String pending = "/billing/pending?deptId=";
        String trend = "/analytics/daily-revenue?deptId=";
        for (int dept = 1; dept <= 2; dept++) {
            db.sql(
                            """
insert into registration(reg_no,patient_id,schedule_id,dept_id,doctor_id,queue_number,reg_fee,status)
values(?,1,?,?,?,1,10,'WAITING')
""")
                    .params("scope-" + dept, dept == 1 ? 1 : 3, dept, dept + 1)
                    .update();
            long id =
                    db.sql("select id from registration where reg_no=?")
                            .param("scope-" + dept)
                            .query(Long.class)
                            .single();
            db.sql(
                            """
insert into billing_record(bill_no,reg_id,patient_id,biz_type,biz_id,amount,status,paid_at)
values(?,?,1,'REG',?,?,'PAID',current_timestamp),
(?,?,1,'EXAM',?,?,'PAID',current_timestamp),
(?,?,1,'RX',?,?,'UNPAID',null),
(?,?,1,'RX',?,99,'REFUNDED',current_timestamp)
""")
                    .params(
                            "reg-" + dept,
                            id,
                            id,
                            10 * dept,
                            "exam-" + dept,
                            id,
                            id,
                            20 * dept,
                            "rx-" + dept,
                            id,
                            id,
                            dept,
                            "refund-" + dept,
                            id,
                            id + 20)
                    .update();
            db.sql(
                            "insert into"
                                + " prescription(rx_no,reg_id,patient_id,doctor_id,audit_status)"
                                + " values(?,?,1,?,?)")
                    .params("scope-" + dept, id, dept + 1, dept == 1 ? "WARN" : "BLOCK")
                    .update();
            db.sql(
                            "insert into"
                                + " exam_order(order_no,reg_id,patient_id,doctor_id,saved_minutes)"
                                + " values(?,?,1,?,?)")
                    .params("exam-" + dept, id, dept + 1, 7 * dept)
                    .update();
        }
        for (int dept = 1; dept <= 2; dept++) {
            var kpi = request(admin, overview + dept, null, 200);
            assertThat(kpi.path("registrations").asInt()).isEqualTo(1);
            assertThat(kpi.path("waiting").asInt()).isEqualTo(1);
            assertThat(kpi.path("revenue").decimalValue())
                    .isEqualByComparingTo(String.valueOf(30 * dept));
            assertThat(kpi.path("warned").asInt()).isEqualTo(dept == 1 ? 1 : 0);
            assertThat(kpi.path("blocked").asInt()).isEqualTo(dept == 1 ? 0 : 1);
            assertThat(kpi.path("totalSavedMinutes").asInt()).isEqualTo(7 * dept);
            var rows = request(admin, trend + dept, null, 200);
            assertThat(rows.size()).isEqualTo(2);
            assertThat(
                            rows.get(0)
                                    .path("amount")
                                    .decimalValue()
                                    .add(rows.get(1).path("amount").decimalValue()))
                    .isEqualByComparingTo(kpi.path("revenue").decimalValue());
            var rooms = request(admin, "/analytics/dept-congestion?deptId=" + dept, null, 200);
            assertThat(rooms.size()).isEqualTo(1);
            assertThat(rooms.get(0).path("deptId").asInt()).isEqualTo(dept);
            for (String token : java.util.List.of(desk, admin)) {
                var bills = request(token, history + dept, null, 200);
                assertThat(bills.path("records").size()).isEqualTo(3);
                for (var row : bills.path("records"))
                    assertThat(row.path("billNo").asString()).endsWith("-" + dept);
                assertThat(bills.path("todayTotal").decimalValue())
                        .isEqualByComparingTo(kpi.path("revenue").decimalValue());
                var due = request(token, pending + dept, null, 200);
                assertThat(due.size()).isEqualTo(1);
                assertThat(due.get(0).path("billNo").asString()).isEqualTo("rx-" + dept);
                assertThat(request(token, pending + dept + "&patientId=2", null, 200).size())
                        .isZero();
            }
        }
        assertThat(request(desk, "/billing/records", null, 200).path("todayTotal").decimalValue())
                .isEqualByComparingTo("90");
        db.sql("update registration set status='IN_CONSULT' where reg_no='scope-1'").update();
        db.sql(
                        "update registration set status='COMPLETED',consult_end=current_timestamp"
                                + " where reg_no='scope-2'")
                .update();
        assertThat(request(admin, overview + 1, null, 200).path("inConsult").asInt()).isEqualTo(1);
        assertThat(request(admin, overview + 1, null, 200).path("completed").asInt()).isZero();
        assertThat(request(admin, overview + 2, null, 200).path("completed").asInt()).isEqualTo(1);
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
        var data = verifiedSignup(phone);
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
                        + request(null, "/auth/signup", verifiedSignup(phone), 200)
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
        long id = request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
        String path = "/admin/users/" + id + "/reset-code";
        String code = request(login("admin"), path, "{}", 200).path("code").asString();
        db.sql("update sys_user set reset_expires_at='2000-01-01 00:00:00' where id=?")
                .param(id)
                .update();
        request(null, "/auth/reset-password", reset(phone, code), 400);
    }

    private static final String SMS = "/auth/patient-sms";

    private static final String SIGNUP_SMS = SMS + "/signup";

    private String withCode(String phone, String code) {
        return signup(phone, "PATIENT").replace("{", "{\"code\":\"" + code + "\",");
    }

    private String verifiedSignup(String phone) throws Exception {
        return withCode(
                phone,
                request(null, SIGNUP_SMS, phoneBody(phone), 200).path("demoCode").asString());
    }

    @Test
    void registrationRequiresTheCodeForThisPhoneOnBothEndpoints() throws Exception {
        String phone = "13800000811";
        String legacy = signup(phone, "PATIENT").replace("{", "{\"username\":\"legacy\",");
        request(null, "/auth/register", legacy, 400);
        request(null, "/auth/signup", signup(phone, "PATIENT"), 400);
        request(null, SIGNUP_SMS, phoneBody("13800000006"), 409);
        request(null, SIGNUP_SMS, phoneBody("invalid"), 400);
        String data = verifiedSignup(phone);
        request(null, SIGNUP_SMS, phoneBody(phone), 429);
        request(null, "/auth/signup", data.replace(phone, "13800000812"), 400);
        request(null, "/auth/signup", withCode(phone, "000000"), 400);
        request(null, "/auth/login", credentials(phone, "Example123"), 401);
        request(null, "/auth/signup", data, 200);
        request(null, "/auth/signup", data, 409);
        request(null, SIGNUP_SMS, phoneBody(phone), 409);
        request(
                null,
                SMS + "/reset",
                smsReset(phone, json.readTree(data).path("code").asString()),
                400);
    }

    @Test
    void registrationFailsAfterFiveErrorsAndForNonLocalClients() throws Exception {
        String phone = "13800000813";
        String data = verifiedSignup(phone);
        for (String path : java.util.List.of(SIGNUP_SMS, "/auth/signup")) {
            exchange(
                    null,
                    post("/api/v1" + path)
                            .contentType("application/json")
                            .content(path.equals(SIGNUP_SMS) ? phoneBody(phone) : data)
                            .with(
                                    req -> {
                                        req.setRemoteAddr("192.0.2.1");
                                        return req;
                                    }),
                    403);
        }
        for (int i = 0; i < 5; i++) request(null, "/auth/signup", withCode(phone, "000000"), 400);
        request(null, "/auth/signup", data, 400);
        request(null, SIGNUP_SMS, phoneBody(phone), 429);
    }

    private String phoneBody(String phone) {
        return "{\"phone\":\"" + phone + "\"}";
    }

    @Test
    void deletionRequiresAdminAndConfirmationAndPreservesVisitHistory() throws Exception {
        String admin = login("admin");
        String phone = "13800000773";
        long id = request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
        String body = credentials(phone, "Example123");
        var session = request(null, "/auth/login", body, 200);
        String token = session.path("token").asString();
        long profile = session.path("patientId").asLong();
        String path = "/admin/users/" + id;
        String confirm = "{\"username\":\"" + phone + "\"}";
        request(token, path + "/delete", confirm, 403);
        request(admin, "/admin/users/1/delete", "{\"username\":\"admin\"}", 403);
        request(admin, path + "/delete", "{\"username\":\"other\"}", 409);
        String resetCode = request(admin, path + "/reset-code", "{}", 200).path("code").asString();
        String sms = request(null, SMS, phoneBody(phone), 200).path("demoCode").asString();
        String booking = "{\"patientId\":" + profile + ",\"scheduleId\":1}";
        long reg = request(token, "/registrations", booking, 200).path("id").asLong();
        request(admin, path + "/delete", confirm, 409);
        assertThat(
                        db.sql(
                                        "select count(*) from billing_record where patient_id=? and"
                                                + " status='UNPAID'")
                                .param(profile)
                                .query(Integer.class)
                                .single())
                .isOne();
        request(admin, "/admin/users/2/delete", "{\"username\":\"dr_zhang\"}", 409);
        assertThat(
                        db.sql("select status from doctor_schedule where id=1")
                                .query(String.class)
                                .single())
                .isEqualTo("OPEN");
        request(token, "/registrations/" + reg + "/cancel", "{}", 200);
        request(admin, path + "/delete", confirm, 200);
        request(admin, path + "/delete", confirm, 404);
        request(admin, path + "/reset-code", "{}", 409);
        request(token, "/auth/me", null, 401);
        request(null, "/auth/login", body, 401);
        request(null, "/auth/reset-password", reset(phone, resetCode), 400);
        assertThat(request(admin, "/admin/users?size=100", null, 200).toString())
                .doesNotContain(phone, "deleted-");
        request(admin, "/registrations", booking, 409);
        assertThat(
                        db.sql(
                                        "select count(*) from billing_record where reg_id=? and"
                                                + " patient_id=?")
                                .params(reg, profile)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        db.sql("select count(*) from registration where id=? and patient_id=?")
                                .params(reg, profile)
                                .query(Long.class)
                                .single())
                .isOne();
        long newId = request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
        assertThat(newId).isNotEqualTo(id);
        request(null, SMS + "/reset", smsReset(phone, sms), 400);
        assertThat(request(null, "/auth/login", body, 200).path("patientId").asLong())
                .isNotEqualTo(profile);
    }

    @Test
    void dashboardDropsDeletedPatientsWithoutErasingCompletedVisitsOrReleasingConsumedQuota()
            throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            var admin = login("admin");
            String path = "/analytics/overview";
            String phone = "13800000783";
            var uid = request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
            var patient =
                    db.sql("select id from patient_profile where user_id=?")
                            .param(uid)
                            .query(Long.class)
                            .single();
            var before = request(admin, path, null, 200);
            long start = before.path("registrations").asLong();
            String reg =
                    """
insert into registration(reg_no,patient_id,schedule_id,dept_id,doctor_id,queue_number,reg_fee,status)
values(?,?,1,1,2,50,15,?)
""";
            db.sql(
                            "insert into patient_profile(patient_no,name,gender)"
                                    + " values('KPI-WALK','窗口挂号','OTHER')")
                    .update();
            var walk =
                    db.sql("select id from patient_profile where patient_no='KPI-WALK'")
                            .query(Long.class)
                            .single();
            db.sql(reg).params("keep-walk", walk, "WAITING").update();
            db.sql(reg).params("skip-cancel", walk, "CANCELLED").update();
            db.sql(reg).params("keep-complete", patient, "COMPLETED").update();
            var visit =
                    db.sql("select id from registration where reg_no='keep-complete'")
                            .query(Long.class)
                            .single();
            db.sql(
                            "insert into"
                                + " prescription(rx_no,patient_id,reg_id,doctor_id,audit_status,status)"
                                + " values('KPI-RX',?,?,2,'BLOCK','AUDIT_BLOCKED')")
                    .params(patient, visit)
                    .update();
            db.sql(
                            "insert into"
                                + " exam_order(order_no,patient_id,reg_id,doctor_id,saved_minutes,status)"
                                + " values('KPI-EXAM',?,?,2,13,'DONE')")
                    .params(patient, visit)
                    .update();
            db.sql("update sys_user set enabled=0 where id=?").param(uid).update();
            var withVisits = request(admin, path, null, 200);
            assertThat(withVisits.path("registrations").asLong()).isEqualTo(start + 2);
            assertThat(withVisits.path("totalSavedMinutes").asLong())
                    .isEqualTo(before.path("totalSavedMinutes").asLong() + 13);
            assertThat(withVisits.path("blocked").asLong())
                    .isEqualTo(before.path("blocked").asLong() + 1);
            db.sql("update sys_user set enabled=1 where id=?").param(uid).update();
            request(
                    admin,
                    "/admin/users/" + uid + "/delete",
                    "{\"username\":\"" + phone + "\"}",
                    200);
            var after = request(admin, path, null, 200);
            assertThat(after.path("registrations").asLong()).isEqualTo(start + 1);
            for (String field :
                    java.util.List.of(
                            "blocked", "warned", "totalSavedMinutes", "averageSavedMinutes"))
                assertThat(after.path(field)).isEqualTo(before.path(field));
            var remaining = "select remain_quota from doctor_schedule where id=1";
            var original = db.sql(remaining).query(Integer.class).single();
            db.sql(reg).params("legacy-call", patient, "IN_CONSULT").update();
            db.sql(reg).params("legacy-exam", patient, "WAIT_EXAM").update();
            assertThat(request(admin, path, null, 200).path("registrations").asLong())
                    .isEqualTo(start + 1);
            var cleanup = new com.smarthis.module.patient.DeletedPatientCleanup(db);
            cleanup.reconcile();
            cleanup.reconcile();
            assertThat(
                            db.sql("select status from registration where patient_id=?")
                                    .param(patient)
                                    .query(String.class)
                                    .list())
                    .containsExactlyInAnyOrder("CANCELLED", "CANCELLED", "COMPLETED");
            assertThat(db.sql(remaining).query(Integer.class).single()).isEqualTo(original);
            assertThat(request(admin, path, null, 200).path("registrations").asLong())
                    .isEqualTo(start + 1);
        } finally {
            manager.rollback(tx);
        }
    }

    @Test
    void patientRemovalClearsOnlyOwnBillsAndReconcilesOldDeletions() throws Exception {
        var manager =
                context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        var tx =
                manager.getTransaction(
                        new org.springframework.transaction.support.DefaultTransactionDefinition());
        try {
            String admin = login("admin");
            String phone = "13800000782";
            var user =
                    request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
            long profile =
                    db.sql("select id from patient_profile where user_id=?")
                            .param(user)
                            .query(Long.class)
                            .single();
            String insert =
                    """
insert into billing_record(bill_no,reg_id,patient_id,biz_type,biz_id,amount,status,paid_at)
values(?,10001,?,?,10001,?, ?,current_timestamp)
""";
            db.sql(insert).params("stay-active", 1, "REG", 7, "PAID").update();
            db.sql(
                            "insert into patient_profile(patient_no,name,gender)"
                                    + " values('WALK-IN','窗口档案','OTHER')")
                    .update();
            var walkIn =
                    db.sql("select id from patient_profile where patient_no='WALK-IN'")
                            .query(Long.class)
                            .single();
            db.sql(insert).params("stay-walkin", walkIn, "REG", 3, "PAID").update();
            var baseline = request(admin, "/billing/records", null, 200);
            var overview = request(admin, "/analytics/overview", null, 200).path("revenue");
            var daily = request(admin, "/analytics/daily-revenue", null, 200);
            db.sql(insert).params("remove-reg", profile, "REG", 15, "PAID").update();
            db.sql(insert).params("remove-exam", profile, "EXAM", 83, "PAID").update();
            db.sql(insert).params("remove-rx", profile, "RX", 5, "REFUNDED").update();
            db.sql(
                            "insert into"
                                + " billing_record(bill_no,reg_id,patient_id,biz_type,biz_id,amount)"
                                + " values('remove-unpaid',10001,?,'RX',10002,2)")
                    .param(profile)
                    .update();
            var old = new com.smarthis.module.patient.DeletedPatientCleanup(db);
            db.sql("update sys_user set enabled=0 where id=?").param(user).update();
            old.reconcile();
            assertThat(
                            request(admin, "/billing/records", null, 200)
                                    .path("todayTotal")
                                    .decimalValue())
                    .isEqualByComparingTo(
                            baseline.path("todayTotal")
                                    .decimalValue()
                                    .add(new java.math.BigDecimal("98")));
            db.sql("update sys_user set enabled=1 where id=?").param(user).update();
            request(
                    admin,
                    "/admin/users/" + user + "/delete",
                    "{\"username\":\"" + phone + "\"}",
                    200);
            assertThat(
                            db.sql("select count(*) from billing_record where patient_id=?")
                                    .param(profile)
                                    .query(Integer.class)
                                    .single())
                    .isZero();
            assertThat(request(admin, "/billing/records", null, 200).path("todayTotal"))
                    .isEqualTo(baseline.path("todayTotal"));
            assertThat(request(admin, "/analytics/overview", null, 200).path("revenue"))
                    .isEqualTo(overview);
            assertThat(request(admin, "/analytics/daily-revenue", null, 200)).isEqualTo(daily);
            db.sql(insert).params("legacy", profile, "RX", 9, "PAID").update();
            old.reconcile();
            old.reconcile();
            assertThat(request(admin, "/billing/records", null, 200).toString())
                    .contains("stay-active", "stay-walkin")
                    .doesNotContain("legacy", "remove-");
        } finally {
            manager.rollback(tx);
        }
    }

    @Test
    void newOutpatientClinicRequiresAdminAndIsAvailableForDoctorReview() throws Exception {
        String admin = login("admin");
        String clinic =
                """
                {"deptType":"OUTPATIENT","name":" 儿科测试门诊 ","building":"二号楼",
                 "floorNo":3,"zoneIndex":2,"avgServiceMinutes":12}
                """;
        request(login("dr_zhang"), "/departments", clinic, 403);
        request(login("patient1"), "/departments", clinic, 403);
        request(admin, "/departments", clinic.replace("儿科测试门诊", " "), 400);
        request(admin, "/departments", clinic.replace("二号楼", " "), 400);
        request(admin, "/departments", clinic.replace(":3", ":0"), 400);
        request(admin, "/departments", clinic.replace(":2", ":11"), 400);
        request(admin, "/departments", clinic.replace(":12", ":0"), 400);
        var created = request(admin, "/departments", clinic, 200);
        assertThat(created.path("name").asString()).isEqualTo("儿科测试门诊");
        assertThat(created.path("enabled").asBoolean()).isTrue();
        assertThat(created.path("currentQueueCount").asInt()).isZero();
        assertThat(created.path("code").asString()).hasSize(32);
        request(admin, "/departments", clinic.replace(" 儿科测试门诊 ", "儿科测试门诊"), 409);
        String application = signup("13800000777", "DOCTOR");
        var doctor = request(null, "/auth/signup", application, 200);
        long dept = created.path("id").asLong();
        request(
                admin,
                "/admin/users/" + doctor.path("id").asLong() + "/review",
                "{\"approve\":true,\"deptId\":" + dept + "}",
                200);
        var session = loginFromSignup(application);
        assertThat(session.path("user").path("deptId").asLong()).isEqualTo(dept);
    }

    @Test
    void onlyAdminsCanManageClinicsAndRunRosters() throws Exception {
        var admin = login("admin");
        var doctor = login("dr_zhang");
        String path = "/admin/roster";
        request(admin, "/doctor/roster", null, 403);
        var duties = request(doctor, "/doctor/roster", null, 200);
        assertThat(duties.size()).isGreaterThanOrEqualTo(5);
        for (var duty : duties) assertThat(duty.path("clinic").asString()).isEqualTo("呼吸内科");
        request(doctor, path, null, 403);
        request(login("patient1"), path, "{}", 403);
        assertThat(request(admin, path, null, 200).size()).isGreaterThanOrEqualTo(2);
        var created =
                request(
                        admin,
                        "/departments",
                        """
                        {"deptType":"OUTPATIENT","name":"联测骨科"}
                        """,
                        200);
        String id = created.path("id").asString();
        String body =
                """
                {"id":%s,"deptType":"OUTPATIENT","name":"联测骨科新址","floorNo":5,"enabled":false}
                """
                        .formatted(id);
        request(doctor, "/departments", body, 403);
        request(admin, "/departments", body.replace("OUTPATIENT", "EXAM"), 400);
        request(admin, "/departments", body.replace("联测骨科新址", "全科门诊"), 409);
        request(admin, "/departments", body.replace(":5,", ":0,"), 400);
        var edited = request(admin, "/departments", body, 200);
        assertThat(edited.path("name").asString()).isEqualTo("联测骨科新址");
        assertThat(edited.path("floorNo").asInt()).isEqualTo(5);
        assertThat(edited.path("enabled").asBoolean()).isFalse();
        var applicant = request(null, "/auth/signup", signup("13800000753", "DOCTOR"), 200);
        String review = "/admin/users/" + applicant.path("id").asLong() + "/review";
        String approval = "{\"approve\":true,\"deptId\":" + id + "}";
        request(admin, review, approval, 400);
        request(admin, "/departments", body.replace("false", "true"), 200);
        request(admin, review, approval, 200);
        var slots = request(admin, "/schedules?deptId=" + id, null, 200);
        assertThat(slots.size()).isOne();
        long slot = slots.get(0).path("id").asLong();
        request(admin, "/departments", body, 200);
        assertThat(request(admin, "/schedules?deptId=" + id, null, 200).size()).isZero();
        request(admin, "/admin/roster", "{}", 200);
        request(admin, "/departments", body.replace("false", "true"), 200);
        assertThat(request(admin, "/schedules?deptId=" + id, null, 200).get(0).path("id").asLong())
                .isEqualTo(slot);
        db.sql(
                        """
insert into registration(reg_no,patient_id,schedule_id,dept_id,doctor_id,queue_number,reg_fee)
values ('roster-test',1,?,?,?,1,15.00)
""")
                .params(slot, Long.parseLong(id), applicant.path("id").asLong())
                .update();
        request(admin, "/departments", body, 409);
    }

    private JsonNode loginFromSignup(String application) throws Exception {
        var input = json.readTree(application);
        String body =
                credentials(input.path("phone").asString(), input.path("password").asString());
        return request(null, "/auth/login", body, 200);
    }

    @Test
    void directoryHidesDeletedAccountsButPreservesWalkInsAndNewRegistrations() throws Exception {
        String admin = login("admin");
        String phone = "13800000776";
        String profile = "{\"name\":\"WalkIn\",\"gender\":\"OTHER\",\"phone\":\"" + phone + "\"}";
        var walkIn = request(admin, "/patients", profile, 200);
        String application = verifiedSignup(phone).replace("新用户", "ArchivedPatient");
        var user = request(null, "/auth/signup", application, 200);
        String byPhone = "/patients?keyword=" + phone;
        assertThat(request(admin, byPhone, null, 200).size()).isEqualTo(2);
        var session = loginFromSignup(application);
        String path = "/patients/" + session.path("patientId").asLong();
        String card = request(admin, path, null, 200).path("patientNo").asString();
        String audit =
                "{\"patientId\":"
                        + session.path("patientId").asLong()
                        + ",\"items\":[{\"drugId\":1,\"qty\":1}]}";
        request(admin, "/audit/prescription", audit, 200);
        request(login("pharm1"), "/audit/prescription", audit, 403);
        request(
                admin,
                "/admin/users/" + user.path("id").asLong() + "/delete",
                "{\"username\":\"" + phone + "\"}",
                200);
        for (String token : java.util.List.of(admin, login("dr_zhang"), login("cashier1"))) {
            assertThat(request(token, "/patients", null, 200).toString()).doesNotContain(card);
            assertThat(request(token, "/patients?keyword=" + card, null, 200).size()).isZero();
            assertThat(request(token, "/patients?keyword=ArchivedPatient", null, 200).size())
                    .isZero();
            var matches = request(token, byPhone, null, 200);
            assertThat(matches.size()).isEqualTo(1);
            assertThat(matches.get(0).path("id").asLong()).isEqualTo(walkIn.path("id").asLong());
        }
        exchange(
                admin, put("/api/v1" + path).contentType("application/json").content(profile), 409);
        request(admin, path + "/history", null, 200);
        request(admin, "/audit/prescription", audit, 404);
        request(login("pharm1"), "/audit/prescription", audit, 403);
        String replacement = verifiedSignup(phone);
        request(null, "/auth/signup", replacement, 200);
        var current = request(admin, byPhone, null, 200);
        assertThat(current.size()).isEqualTo(2);
        assertThat(current.toString()).doesNotContain(card);
        var fresh = loginFromSignup(replacement);
        request(fresh.path("token").asString(), path + "/history", null, 403);
    }

    @Test
    void pendingApplicationsUseReviewAndApprovedStaffCanBeDeleted() throws Exception {
        String admin = login("admin");
        String phone = "13800000774";
        long id = request(null, "/auth/signup", signup(phone, "DOCTOR"), 200).path("id").asLong();
        String path = "/admin/users/" + id;
        String confirm = "{\"username\":\"" + phone + "\"}";
        request(admin, path + "/delete", confirm, 409);
        request(admin, path + "/review", "{\"approve\":true,\"deptId\":1}", 200);
        var query = "select status from doctor_schedule where doctor_id=?";
        assertThat(db.sql(query).param(id).query(String.class).list())
                .hasSize(5)
                .containsOnly("OPEN");
        request(admin, path + "/delete", confirm, 200);
        request(admin, "/admin/roster", "{}", 200);
        assertThat(db.sql(query).param(id).query(String.class).list())
                .hasSize(5)
                .containsOnly("CLOSED");
        request(null, "/auth/login", credentials(phone, "Example123"), 401);
    }

    @Test
    void exactLookupIsMinimalAndDoctorMustHaveAVisit() throws Exception {
        var desk = login("cashier1");
        var doctor = login("dr_zhang");
        var other = login("dr_li");
        var admin = login("admin");
        assertThat(request(desk, "/patients", null, 200).size()).isZero();
        assertThat(request(desk, "/patients?keyword=1380000", null, 200).size()).isZero();
        var lookup = "/patients?keyword=13800000006";
        var row = request(desk, lookup, null, 200).get(0);
        assertThat(row.path("phone").asString()).isEqualTo("138****0006");
        assertThat(row.toString()).doesNotContain("青霉素", "5101", "1998-05-12");
        assertThat(request(admin, lookup, null, 200).get(0).path("phone").asString())
                .isEqualTo("13800000006");
        var id =
                request(
                                admin,
                                "/patients",
                                "{\"name\":\"跨科核对\",\"gender\":\"OTHER\",\"allergyTags\":\"花粉\"}",
                                200)
                        .path("id")
                        .asLong();
        String base = "/patients/" + id;
        String exact = "/patients?keyword=跨科核对";
        assertThat(request(doctor, "/patients", null, 200).toString()).doesNotContain("跨科核对");
        assertThat(request(doctor, "/patients?keyword=跨科", null, 200).size()).isZero();
        assertThat(request(doctor, exact, null, 200).get(0).path("canDetail").asBoolean())
                .isFalse();
        for (var suffix : java.util.List.of("", "/history", "/vitals", "/medications"))
            request(doctor, base + suffix, null, 403);
        var reg =
                request(desk, "/registrations", "{\"patientId\":" + id + ",\"scheduleId\":1}", 200);
        assertThat(
                        request(desk, exact, null, 200)
                                .get(0)
                                .path("activeSlotsToday")
                                .get(0)
                                .asString())
                .isEqualTo("AM");
        assertThat(request(doctor, exact, null, 200).toString()).doesNotContain("花粉");
        assertThat(request(doctor, "/patients", null, 200).toString()).contains("跨科核对");
        for (var suffix : java.util.List.of("", "/history", "/vitals")) {
            request(doctor, base + suffix, null, 200);
            request(other, base + suffix, null, 403);
        }
        request(desk, "/registrations/" + reg.path("id").asLong() + "/cancel", "{}", 200);
        request(doctor, base, null, 403);
        assertThat(request(desk, exact, null, 200).get(0).path("activeSlotsToday").size()).isZero();
        assertThat(
                        request(admin, "/schedules", null, 200)
                                .get(0)
                                .path("doctorOnDutyStatus")
                                .asString())
                .isEqualTo("ON_DUTY");
    }

    @Test
    void approvedStaffCanResetOnTrainingDomainButNotWithAnotherDeviceBinding() throws Exception {
        var admin = login("admin");
        for (var entry : java.util.Map.of("DOCTOR", 1, "CASHIER", 8, "PHARMACIST", 7).entrySet()) {
            var phone = "1390000030" + entry.getValue();
            long id =
                    request(null, "/auth/signup", signup(phone, entry.getKey()), 200)
                            .path("id")
                            .asLong();
            request(null, SMS, phoneBody(phone), 400);
            request(
                    admin,
                    "/admin/users/" + id + "/review",
                    "{\"approve\":true,\"deptId\":" + entry.getValue() + "}",
                    200);
            var old = loginFromSignup(signup(phone, entry.getKey())).path("token").asString();
            var send =
                    post("/api/v1" + SMS)
                            .contentType("application/json")
                            .content(phoneBody(phone))
                            .with(
                                    r -> {
                                        r.setServerName("training.example.test");
                                        r.setRemoteAddr("127.0.0.1");
                                        return r;
                                    });
            exchange(null, send.header("X-Team-Account", "1"), 403);
            var code =
                    exchange(
                                    null,
                                    post("/api/v1" + SMS)
                                            .contentType("application/json")
                                            .content(phoneBody(phone))
                                            .header("X-Team-Account", Long.toString(id))
                                            .with(
                                                    r -> {
                                                        r.setServerName("training.example.test");
                                                        r.setRemoteAddr("::1");
                                                        return r;
                                                    }),
                                    200)
                            .path("demoCode")
                            .asString();
            var body = smsReset(phone, code);
            request(null, SMS + "/reset", body, 200);
            request(null, SMS + "/reset", body, 400);
            request(old, "/auth/me", null, 401);
            request(
                    null,
                    "/auth/login",
                    credentials(phone, json.readTree(body).path("password").asString()),
                    200);
        }
    }

    private String smsReset(String phone, String code) {
        return reset(phone, code).replace("username", "phone");
    }

    @Test
    void patientSmsRevokesSessionsAndAdminCode() throws Exception {
        String phone = "13800000601";
        long id = request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
        String old = credentials(phone, "Example123");
        String token = request(null, "/auth/login", old, 200).path("token").asString();
        String previous =
                request(login("admin"), "/admin/users/" + id + "/reset-code", "{}", 200)
                        .path("code")
                        .asString();
        var msg = request(null, SMS, phoneBody(phone), 200);
        String code = msg.path("demoCode").asString();
        assertThat(code).matches("[0-9]{6}");
        assertThat(msg.path("expiresInSeconds").asInt()).isEqualTo(300);
        assertThat(msg.path("resendAfterSeconds").asInt()).isEqualTo(60);
        request(null, SMS, phoneBody(phone), 429);
        request(null, "/auth/reset-password", reset(phone, code), 400);
        request(null, SMS + "/reset", smsReset("13800000006", code), 400);
        var result = request(null, SMS + "/reset", smsReset(phone, code), 200);
        assertThat(result.path("username").asString()).isEqualTo(phone);
        request(null, SMS + "/reset", smsReset(phone, code), 400);
        request(null, "/auth/reset-password", reset(phone, previous), 400);
        request(token, "/auth/me", null, 401);
        request(null, "/auth/login", old, 401);
        request(null, "/auth/login", credentials(phone, "NewExample123"), 200);
    }

    @Test
    void smsUnavailableForRemoteRequestsAdminsAndInvalidNumbers() throws Exception {
        assertThat(request(null, "/auth/reset-options", null, 200).path("patientSms").asBoolean())
                .isTrue();
        exchange(
                null,
                post("/api/v1" + SMS)
                        .contentType("application/json")
                        .content(phoneBody("13800000006"))
                        .with(
                                req -> {
                                    req.setRemoteAddr("192.0.2.1");
                                    return req;
                                }),
                403);
        for (String phone :
                java.util.List.of("13800000001", "13800000000", "13800000999", "invalid")) {
            request(null, SMS, phoneBody(phone), 400);
            request(null, SMS + "/reset", smsReset(phone, "123456"), 400);
        }
    }

    @Test
    void repeatedErrorsInvalidatePatientCode() throws Exception {
        String phone = "13800000602";
        request(null, "/auth/signup", verifiedSignup(phone), 200);
        String code = request(null, SMS, phoneBody(phone), 200).path("demoCode").asString();
        for (int i = 0; i < 5; i++) request(null, SMS + "/reset", smsReset(phone, "000000"), 400);
        request(null, SMS + "/reset", smsReset(phone, code), 400);
        request(null, SMS, phoneBody(phone), 429);
    }

    @Test
    void smsRechecksEligibilityAndRejectsSharedPhone() throws Exception {
        String phone = "13800000603";
        long id = request(null, "/auth/signup", verifiedSignup(phone), 200).path("id").asLong();
        String code = request(null, SMS, phoneBody(phone), 200).path("demoCode").asString();
        db.sql("update sys_user set enabled=0 where id=?").param(id).update();
        request(null, SMS + "/reset", smsReset(phone, code), 400);
        request(null, SMS, phoneBody(phone), 400);
        db.sql("update sys_user set enabled=1 where id=?").param(id).update();
        // 模拟旧数据中已存在的同号账号，新注册不允许再创建这种记录。
        db.sql("update sys_user set phone=? where username='patient1'").param(phone).update();
        try {
            request(null, SMS, phoneBody(phone), 400);
            request(null, SMS + "/reset", smsReset(phone, code), 400);
        } finally {
            db.sql("update sys_user set phone='13800000006' where username='patient1'").update();
        }
    }
}
