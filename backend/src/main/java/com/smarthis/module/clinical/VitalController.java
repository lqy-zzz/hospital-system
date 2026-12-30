package com.smarthis.module.clinical;

import static com.smarthis.common.BusinessException.*;

import com.smarthis.common.*;
import com.smarthis.module.patient.PatientService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/patients/{id}/vitals")
public class VitalController {
    private final JdbcClient db;
    private final PatientService patients;

    public VitalController(JdbcClient db, PatientService patients) {
        this.db = db;
        this.patients = patients;
    }

    public record Input(
            @Positive Long regId,
            @NotNull @DecimalMin("25") @DecimalMax("50") @Digits(integer = 2, fraction = 1)
                    BigDecimal temperature,
            @NotNull @Min(1) @Max(350) Integer systolicBp,
            @NotNull @Min(1) @Max(250) Integer diastolicBp,
            @NotNull @Min(1) @Max(300) Integer heartRate,
            @NotNull @Min(0) @Max(100) Integer spo2,
            @NotNull @Min(1) @Max(100) Integer respiratoryRate) {
        Measurements values() {
            return new Measurements(
                    temperature, systolicBp, diastolicBp, heartRate, spo2, respiratoryRate);
        }
    }

    public record Vital(
            long id,
            long patientId,
            Long regId,
            BigDecimal temperature,
            int systolicBp,
            int diastolicBp,
            int heartRate,
            int spo2,
            int respiratoryRate,
            int abnormalFlag,
            long recordedBy,
            LocalDateTime recordedAt) {
        public List<String> getAlerts() {
            return new Measurements(
                            temperature, systolicBp, diastolicBp, heartRate, spo2, respiratoryRate)
                    .alerts();
        }
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PATIENT')")
    public Result<List<Vital>> list(@PathVariable long id) {
        patients.detail(id);
        return Result.ok(
                db.sql(
                                "select * from patient_vital where patient_id=? order by"
                                        + " recorded_at desc,id desc")
                        .param(id)
                        .query(Vital.class)
                        .list());
    }

    private int validate(long id, Input input) {
        patients.detail(id);
        if (input.regId() != null) {
            if (Actor.is("DOCTOR"))
                require(
                        db.sql(
                                        """
select r.id from registration r join sys_user u on u.id=r.doctor_id and u.dept_id=r.dept_id
where r.id=? and r.patient_id=? and r.doctor_id=? and r.status<>'CANCELLED'
""")
                                .params(input.regId(), id, Actor.id())
                                .query(Long.class)
                                .optional()
                                .isPresent(),
                        400,
                        "挂号与当前接诊关系不匹配");
            require(
                    db.sql(
                                            "select count(*) from registration where id=? and"
                                                    + " patient_id=? and status<>'CANCELLED'")
                                    .params(input.regId(), id)
                                    .query(Integer.class)
                                    .single()
                            == 1,
                    400,
                    "挂号与患者不匹配或已退号");
        }
        return input.values().alerts().isEmpty() ? 0 : 1;
    }

    @PostMapping
    @Transactional(rollbackFor = Exception.class)
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR')")
    public Result<Vital> add(@PathVariable long id, @Valid @RequestBody Input input) {
        int flag = validate(id, input);
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        db.sql(
                        """
insert into patient_vital(patient_id,reg_id,temperature,systolic_bp,diastolic_bp,heart_rate,spo2,respiratory_rate,abnormal_flag,recorded_by)
values(?,?,?,?,?,?,?,?,?,?)
""")
                .params(
                        id,
                        input.regId(),
                        input.temperature(),
                        input.systolicBp(),
                        input.diastolicBp(),
                        input.heartRate(),
                        input.spo2(),
                        input.respiratoryRate(),
                        flag,
                        Actor.id())
                .update(key, "id");
        return one(id, key.getKey().longValue());
    }

    private Result<Vital> one(long id, long vitalId) {
        return Result.ok(
                found(
                        db.sql("select * from patient_vital where id=? and patient_id=?")
                                .params(vitalId, id)
                                .query(Vital.class)
                                .optional()
                                .orElse(null)));
    }

    // 仅管理员可纠正或移除误录的实训数据，保留原记录时间。
    @PutMapping("/{vitalId}")
    @Transactional(rollbackFor = Exception.class)
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Vital> correct(
            @PathVariable long id, @PathVariable long vitalId, @Valid @RequestBody Input input) {
        int flag = validate(id, input);
        changed(
                db.sql(
                                """
update patient_vital set reg_id=?,temperature=?,systolic_bp=?,diastolic_bp=?,heart_rate=?,spo2=?,respiratory_rate=?,abnormal_flag=?,recorded_by=?
where id=? and patient_id=?
""")
                        .params(
                                input.regId(),
                                input.temperature(),
                                input.systolicBp(),
                                input.diastolicBp(),
                                input.heartRate(),
                                input.spo2(),
                                input.respiratoryRate(),
                                flag,
                                Actor.id(),
                                vitalId,
                                id)
                        .update());
        return one(id, vitalId);
    }

    @DeleteMapping("/{vitalId}")
    @Transactional(rollbackFor = Exception.class)
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Long> remove(@PathVariable long id, @PathVariable long vitalId) {
        changed(
                db.sql("delete from patient_vital where id=? and patient_id=?")
                        .params(vitalId, id)
                        .update());
        return Result.ok(vitalId);
    }
}
