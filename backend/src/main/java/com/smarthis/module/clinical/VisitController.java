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
@RequestMapping("/api/v1")
public class VisitController {
    private final JdbcClient db;
    private final PatientService patients;

    public VisitController(JdbcClient db, PatientService patients) {
        this.db = db;
        this.patients = patients;
    }

    public record Finished(
            long id,
            long patientId,
            String patientName,
            int queueNumber,
            LocalDateTime consultEnd,
            long deptId) {}

    @GetMapping("/doctor/completed")
    @PreAuthorize("hasRole('DOCTOR')")
    public Result<List<Finished>> completed() {
        return Result.ok(
                db.sql(
                                """
select r.id,r.patient_id,p.name patient_name,r.queue_number,r.consult_end,r.dept_id
from registration r join patient_profile p on r.patient_id=p.id join doctor_schedule d on d.id=r.schedule_id
join sys_user u on u.id=r.doctor_id and u.dept_id=r.dept_id and u.enabled=1
where r.doctor_id=? and d.work_date=current_date and r.status='COMPLETED' order by r.consult_end desc
""")
                        .param(Actor.id())
                        .query(Finished.class)
                        .list());
    }

    public record Priority(@NotNull @Pattern(regexp = "URGENT|PRIORITY|NORMAL") String priority) {}

    @PostMapping("/doctor/registrations/{id}/priority")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional(rollbackFor = Exception.class)
    public Result<Priority> confirm(@PathVariable long id, @Valid @RequestBody Priority input) {
        changed(
                db.sql(
                                """
update registration set triage_priority=? where id=? and doctor_id=? and status='WAITING'
and exists(select 1 from sys_user u where u.id=registration.doctor_id and u.dept_id=registration.dept_id)
and schedule_id in (select id from doctor_schedule where work_date=current_date)
and id in (select biz_id from billing_record where biz_type='REG' and status='PAID')
""")
                        .params(input.priority(), id, Actor.id())
                        .update());
        return Result.ok(input);
    }

    public record Bill(
            String billNo,
            String bizType,
            BigDecimal amount,
            String status,
            LocalDateTime createdAt) {}

    @GetMapping("/patients/{id}/bills")
    @PreAuthorize("hasAnyRole('ADMIN','PATIENT')")
    public Result<List<Bill>> bills(@PathVariable long id) {
        patients.detail(id);
        return Result.ok(
                db.sql(
                                """
select b.bill_no,b.biz_type,b.amount,b.status,b.created_at from billing_record b
join registration r on r.id=b.reg_id where b.patient_id=? and (r.status<>'CANCELLED' or b.status='REFUNDED')
order by b.id desc
""")
                        .param(id)
                        .query(Bill.class)
                        .list());
    }

    public record Line(long id, long prescriptionId, String drugName, int qty, String dosageUsage) {}

    @GetMapping("/patients/{id}/medications")
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PATIENT')")
    public Result<List<Line>> medications(@PathVariable long id) {
        patients.detail(id);
        return Result.ok(
                db.sql(
                                """
select i.id,i.prescription_id,i.drug_name,i.qty,i.dosage_usage from prescription_item i
join prescription p on p.id=i.prescription_id where p.patient_id=? and p.status in ('PENDING_REVIEW','RETURNED','PENDING_PAY','PAID','DISPENSED','REPLACED')
order by p.id desc,i.id
""")
                        .param(id)
                        .query(Line.class)
                        .list());
    }
}
