package com.smarthis.common;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/** 恢复医生本人尚未结束的接诊。单次查询同时取得最新档案标签和本次已保存病历。 */
@RestController
public class ConsultationContextController {
    private final JdbcClient db;

    public ConsultationContextController(JdbcClient db) {
        this.db = db;
    }

    public record Note(
            String chiefComplaint, String presentIllness, String diagnosis, String advice) {}

    public record Consultation(
            long id,
            long patientId,
            long scheduleId,
            int queueNumber,
            String status,
            String patientName,
            String allergyTags,
            LocalDateTime consultStart,
            Note record) {}

    @GetMapping("/api/v1/doctor/current-consultation")
    @PreAuthorize("hasRole('DOCTOR')")
    public Result<Consultation> current() {
        // 旧版本可能留下多条进行中的接诊。按开始顺序逐一恢复，完诊后再读取下一条。
        var current =
                db.sql(
                                """
select r.id, r.patient_id, r.schedule_id, r.queue_number, r.status, r.consult_start,
       p.name, p.allergy_tags, m.id as note_id, m.chief_complaint, m.present_illness,
       m.diagnosis, m.advice
from registration r
left join patient_profile p on p.id=r.patient_id
left join medical_record m on m.reg_id=r.id
    and m.patient_id=r.patient_id and m.doctor_id=r.doctor_id
join sys_user u on u.id=r.doctor_id and u.dept_id=r.dept_id and u.enabled=1
where r.doctor_id=? and r.status='IN_CONSULT'
order by r.consult_start, r.id limit 1
""")
                        .param(Actor.id())
                        .query(this::readConsultation)
                        .optional();
        return Result.ok(current.orElse(null));
    }

    private Consultation readConsultation(ResultSet rs, int row) throws SQLException {
        return new Consultation(
                rs.getLong("id"),
                rs.getLong("patient_id"),
                rs.getLong("schedule_id"),
                rs.getInt("queue_number"),
                rs.getString("status"),
                rs.getString("name"),
                rs.getString("allergy_tags"),
                rs.getObject("consult_start", LocalDateTime.class),
                rs.getObject("note_id") == null
                        ? null
                        : new Note(
                                rs.getString("chief_complaint"), rs.getString("present_illness"),
                                rs.getString("diagnosis"), rs.getString("advice")));
    }
}
