package com.smarthis.module.pharmacy;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.billing.BillingRecordMapper;
import com.smarthis.module.doctor.*;
import com.smarthis.module.registration.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/pharmacy/reviews")
public class ReviewController {
    private final JdbcClient db;
    private final RegistrationMapper regs;
    private final PrescriptionMapper prescriptions;
    private final PrescriptionItemMapper lines;
    private final BillingRecordMapper bills;

    public ReviewController(
            JdbcClient db,
            RegistrationMapper regs,
            PrescriptionMapper prescriptions,
            PrescriptionItemMapper lines,
            BillingRecordMapper bills) {
        this.db = db;
        this.regs = regs;
        this.prescriptions = prescriptions;
        this.lines = lines;
        this.bills = bills;
    }

    record Context(
            long id,
            String patientName,
            String patientNo,
            String allergyTags,
            String diagnosis,
            String doctorName,
            String department) {}

    record Review(Context context, Prescription prescription, List<PrescriptionItem> items) {}

    record Decision(@NotNull Boolean approve, @Size(max = 500) String reason) {}

    @GetMapping
    @PreAuthorize("hasRole('PHARMACIST')")
    @Transactional(readOnly = true)
    public Result<?> queue() {
        var rows =
                db.sql(
                                """
select x.id,p.name as patient_name,p.patient_no,p.allergy_tags,m.diagnosis,u.real_name as doctor_name,d.name as department
from prescription x join patient_profile p on p.id=x.patient_id
join registration r on r.id=x.reg_id and r.patient_id=x.patient_id
join department d on d.id=r.dept_id join sys_user u on u.id=x.doctor_id
left join medical_record m on m.reg_id=r.id
where x.status='PENDING_REVIEW' and x.audit_status<>'BLOCK' and x.pharmacy_type=? order by x.id
""")
                        .param(PharmacyScope.forActor(db))
                        .query(Context.class)
                        .list();
        return Result.ok(
                rows.stream()
                        .map(
                                row ->
                                        new Review(
                                                row,
                                                prescriptions.selectById(row.id()),
                                                items(row.id())))
                        .toList());
    }

    private List<PrescriptionItem> items(long id) {
        return lines.selectList(
                new QueryWrapper<PrescriptionItem>().eq("prescription_id", id).orderByAsc("id"));
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasRole('PHARMACIST')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> review(@PathVariable long id, @Valid @RequestBody Decision input) {
        String note = Objects.toString(input.reason(), "").strip();
        require(input.approve() || !note.isBlank(), 400, "请填写退回原因");
        var reg =
                found(
                        regs.selectOne(
                                new QueryWrapper<Registration>()
                                        .inSql(
                                                "id",
                                                "select reg_id from prescription where id=" + id)
                                        .last("for update")));
        var rx =
                found(
                        prescriptions.selectOne(
                                new QueryWrapper<Prescription>().eq("id", id).last("for update")));
        PharmacyScope.requireAccess(PharmacyScope.forActor(db), rx.pharmacyType);
        require(
                Objects.equals(rx.patientId, reg.patientId)
                        && "PENDING_REVIEW".equals(rx.status)
                        && !"BLOCK".equals(rx.auditStatus),
                409,
                "处方已处理或无法审核");
        changed(
                db.sql(
                                """
update prescription set status=?,reviewed_by=?,reviewed_at=current_timestamp,review_note=?
where id=? and status='PENDING_REVIEW'
""")
                        .params(input.approve() ? "PENDING_PAY" : "RETURNED", Actor.id(), note, id)
                        .update());
        if (input.approve()) bills.create(reg, "RX", id, rx.totalAmount);
        else
            db.sql(
                            "update registration set status='RETURN_WAIT',consult_end=null where"
                                    + " id=? and status='COMPLETED'")
                    .param(reg.id)
                    .update();
        return Result.ok(true);
    }

    @GetMapping("/returned/{regId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public Result<?> returned(@PathVariable long regId) {
        requireCurrent(regId);
        return Result.ok(
                prescriptions
                        .selectList(
                                new QueryWrapper<Prescription>()
                                        .eq("reg_id", regId)
                                        .eq("status", "RETURNED")
                                        .orderByAsc("id"))
                        .stream()
                        .map(rx -> new Review(null, rx, items(rx.id)))
                        .toList());
    }

    @PostMapping("/returned/{regId}/{id}/cancel")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> cancel(@PathVariable long regId, @PathVariable long id) {
        requireCurrent(regId);
        changed(
                db.sql(
                                "update prescription set status='CANCELLED' where id=? and reg_id=?"
                                        + " and status='RETURNED'")
                        .params(id, regId)
                        .update());
        return Result.ok(true);
    }

    private void requireCurrent(long regId) {
        require(
                db.sql(
                                """
select r.id from registration r join sys_user u on u.id=r.doctor_id and r.dept_id=u.dept_id
where r.id=? and r.doctor_id=? and r.status='IN_CONSULT' for update
""")
                        .params(regId, Actor.id())
                        .query(Long.class)
                        .optional()
                        .isPresent(),
                403,
                "仅限本次接诊医生");
    }
}
