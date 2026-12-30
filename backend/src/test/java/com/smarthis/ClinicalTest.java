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

@org.springframework.test.context.TestPropertySource(properties = {"AI_API_BASE=", "AI_API_KEY="})
@DirtiesContext
class ClinicalTest extends IntegrationTest {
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
        // 体征用例以医生已接诊过该患者为前提。
        if (db.sql("select count(*) from registration where reg_no='vital-history'")
                        .query(Integer.class)
                        .single()
                == 0)
            db.sql(
                            """
insert into registration(reg_no,patient_id,schedule_id,dept_id,doctor_id,queue_number,reg_fee,status)
values ('vital-history',1,1,1,2,1,15.00,'COMPLETED')
""")
                    .update();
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

    static final String PATH = "/patients/1/vitals";
    static final String NORMAL =
            """
{"temperature":37.4,"systolicBp":139,"diastolicBp":60,"heartRate":100,"spo2":95,"respiratoryRate":18}
""";
    static final String ABNORMAL =
            """
{"temperature":37.5,"systolicBp":140,"diastolicBp":59,"heartRate":59,"spo2":94,"respiratoryRate":20}
""";

    @Test
    void doctorRecordsAndOwnerReads() throws Exception {
        var saved = request(login("dr_zhang"), PATH, NORMAL, 200);
        assertThat(saved.path("recordedBy").asInt()).isEqualTo(2);
        assertThat(saved.path("abnormalFlag").asInt()).isZero();
        assertThat(request(login("patient1"), PATH, null, 200).get(0)).isEqualTo(saved);
    }

    @Test
    void abnormalThresholdsAndDirections() throws Exception {
        var saved = request(login("dr_zhang"), PATH, ABNORMAL, 200);
        assertThat(saved.path("abnormalFlag").asInt()).isOne();
        assertThat(saved.path("alerts").toString()).contains("体温↑", "收缩压↑", "舒张压↓", "心率↓", "血氧↓");
        var other =
                request(
                        login("dr_zhang"),
                        PATH,
                        ABNORMAL.replace("140", "89").replace("59", "101"),
                        200);
        assertThat(other.path("alerts").toString()).contains("收缩压↓", "舒张压↑", "心率↑");
    }

    @Test
    void ownerCannotChangeOrReadOthers() throws Exception {
        var token = login("patient1");
        request(token, PATH, NORMAL, 403);
        request(token, "/patients/2/vitals", null, 403);
        request(token, "/patients/2/bills", null, 403);
        request(token, "/patients/2/medications", null, 403);
        request(null, PATH, null, 401);
    }

    @Test
    void deskAndPharmacyCannotReadOrWrite() throws Exception {
        for (var name : new String[] {"cashier1", "pharm1"}) {
            var token = login(name);
            request(token, PATH, null, 403);
            request(token, PATH, NORMAL, 403);
        }
    }

    @Test
    void rejectInvalidOrMismatchedRecords() throws Exception {
        var token = login("dr_zhang");
        request(token, PATH, "{}", 400);
        request(token, PATH, NORMAL.replace("95", "101"), 400);
        request(token, PATH, NORMAL.replace("37.4", "37.46"), 400);
        request(token, PATH, NORMAL.replace("{", "{\"regId\":999999,"), 400);
        request(token, "/patients/999999/vitals", NORMAL, 404);
    }

    @Test
    void administratorCorrectsOnlyMatchingRecords() throws Exception {
        var token = login("admin");
        var id = request(token, PATH, NORMAL, 200).path("id").asLong();
        String url = "/api/v1" + PATH + "/" + id;
        exchange(login("dr_zhang"), delete(url), 403);
        exchange(token, delete(url.replace("/1/", "/2/")), 409);
        assertThat(
                        exchange(
                                        token,
                                        put(url).contentType("application/json").content(ABNORMAL),
                                        200)
                                .path("abnormalFlag")
                                .asInt())
                .isOne();
        exchange(token, delete(url), 200);
        assertThat(
                        db.sql("select count(*) from patient_vital where id=?")
                                .param(id)
                                .query(Integer.class)
                                .single())
                .isZero();
    }

    @Test
    void urgentTriageRequiresManualAssessment() throws Exception {
        var result =
                request(
                        login("dr_zhang"),
                        "/ai/triage",
                        "{\"symptoms\":\"胸痛，呼吸困难\",\"age\":65}",
                        200);
        assertThat(result.path("priority").asString()).isEqualTo("URGENT");
        assertThat(result.path("department").asString()).isEqualTo("急诊科");
    }

    @Test
    void optionalVitalsCanRaisePriority() throws Exception {
        var token = login("admin");
        var input = "{\"symptoms\":\"复诊\"";
        assertThat(request(token, "/ai/triage", input + "}", 200).path("priority").asString())
                .isEqualTo("NORMAL");
        assertThat(
                        request(token, "/ai/triage", input + ",\"vitals\":{\"spo2\":94}}", 200)
                                .path("priority")
                                .asString())
                .isEqualTo("PRIORITY");
    }

    @Test
    void draftDoesNotPersistOrInventDiagnosis() throws Exception {
        var before = db.sql("select count(*) from medical_record").query(Integer.class).single();
        var result =
                request(
                        login("dr_zhang"),
                        "/ai/soap-draft",
                        "{\"symptoms\":\"复诊\",\"vitals\":{\"heartRate\":99},\"allergyTags\":\"青霉素\"}",
                        200);
        assertThat(result.path("s").asString()).contains("复诊");
        assertThat(result.path("o").asString()).contains("99");
        assertThat(result.path("a").asString()).contains("待医生");
        assertThat(result.path("p").asString()).isNotBlank();
        assertThat(result.path("risks").toString()).contains("青霉素");
        assertThat(db.sql("select count(*) from medical_record").query(Integer.class).single())
                .isEqualTo(before);
    }

    @Test
    void assistantAndBillingRespectRoles() throws Exception {
        var token = login("dr_zhang");
        request(token, "/patients/1/bills", null, 403);
        for (var path : new String[] {"/ai/triage", "/ai/soap-draft"}) {
            request(login("patient1"), path, "{\"symptoms\":\"复诊\"}", 403);
            request(token, path, "{\"symptoms\":\" \"}", 400);
        }
    }

    @Test
    void priorityRequiresPaidVisitAndAssignedDoctor() throws Exception {
        var desk = login("cashier1");
        var reg = request(desk, "/registrations", "{\"patientId\":2,\"scheduleId\":1}", 200);
        var path = "/doctor/registrations/" + reg.path("id").asLong() + "/priority";
        var doctor = login("dr_zhang");
        var input = "{\"priority\":\"PRIORITY\"}";
        request(doctor, path, input, 409);
        long bill =
                db.sql("select id from billing_record where reg_id=? and biz_type='REG'")
                        .param(reg.path("id").asLong())
                        .query(Long.class)
                        .single();
        request(desk, "/billing/" + bill + "/pay", "{\"payMethod\":\"MOCK_CASH\"}", 200);
        request(login("dr_li"), path, input, 409);
        request(doctor, path, input, 200);
        assertThat(request(doctor, "/doctor/queue", null, 200).toString()).contains("PRIORITY");
    }
}
