package com.smarthis.module.doctor;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.audit.AuditService;
import com.smarthis.module.billing.BillingRecordMapper;
import com.smarthis.module.pharmacy.DrugMapper;
import com.smarthis.module.registration.*;
import com.smarthis.module.scheduling.*;

import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
public class DoctorServiceImpl implements DoctorService {
    private final RegistrationMapper regs;
    private final MedicalRecordMapper notes;
    private final PrescriptionMapper prescriptions;
    private final PrescriptionItemMapper lines;
    private final DrugMapper drugs;
    private final AuditService audit;
    private final SchedulingService scheduler;
    private final ExamOrderMapper orders;

    @org.springframework.beans.factory.annotation.Value("${smarthis.demo-data:true}")
    private boolean demoData;

    private final ExamItemMapper exams;
    private final ExamSchedulePlanMapper plans;
    private final BillingRecordMapper bills;
    private final JdbcClient db;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarthis.module.resource.ClinicHours hours;

    public DoctorServiceImpl(
            RegistrationMapper regs,
            MedicalRecordMapper notes,
            PrescriptionMapper prescriptions,
            PrescriptionItemMapper lines,
            DrugMapper drugs,
            AuditService audit,
            SchedulingService scheduler,
            ExamOrderMapper orders,
            ExamItemMapper exams,
            ExamSchedulePlanMapper plans,
            BillingRecordMapper bills,
            JdbcClient db) {
        this.regs = regs;
        this.notes = notes;
        this.prescriptions = prescriptions;
        this.lines = lines;
        this.drugs = drugs;
        this.audit = audit;
        this.scheduler = scheduler;
        this.orders = orders;
        this.exams = exams;
        this.plans = plans;
        this.bills = bills;
        this.db = db;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Duty duty(Duty input) {
        changed(
                db.sql(
                                "update sys_user set on_duty_status=?,duty_date=current_date where"
                                        + " id=? and role='DOCTOR' and enabled=1")
                        .params(input.onDutyStatus(), Actor.id())
                        .update());
        return input;
    }

    @Override
    public Summary summary() {
        return new Summary(
                regs.selectCount(today().eq("status", "COMPLETED")),
                regs.selectCount(waiting()),
                db
                        .sql(
                                """
select s.remain_quota,s.time_slot,d.am_minutes,d.pm_minutes from doctor_schedule s
join department d on d.id=s.dept_id and d.enabled=1
join sys_user u on u.id=s.doctor_id and u.dept_id=d.id
where s.doctor_id=? and s.work_date=CURRENT_DATE and s.status='OPEN'
""")
                        .param(Actor.id())
                        .query(
                                (r, i) ->
                                        hours.now()
                                                        .toLocalTime()
                                                        .isBefore(
                                                                com.smarthis.module.resource
                                                                        .ClinicHours.end(
                                                                        r.getString(2),
                                                                        r.getInt(3),
                                                                        r.getInt(4)))
                                                ? r.getInt(1)
                                                : 0)
                        .list()
                        .stream()
                        .mapToInt(Integer::intValue)
                        .sum());
    }

    @Override
    public List<Registration> queue() {
        return regs.selectList(waiting().orderByAsc("schedule_id", "queue_number"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Registration call(long regId) {
        // 先核对归属，再锁患者。不同医生各自的账号锁无法阻止同一患者跨诊室同时接诊。
        var patientId =
                db.sql(
                                """
select r.patient_id from registration r join sys_user u on u.id=r.doctor_id
and u.dept_id=r.dept_id join doctor_schedule s on s.id=r.schedule_id
and s.dept_id=r.dept_id and s.doctor_id=r.doctor_id
where r.id=? and r.doctor_id=? and r.status in ('WAITING','RETURN_WAIT')
""")
                        .params(regId, Actor.id())
                        .query(Long.class)
                        .optional();
        require(patientId.isPresent(), 409, "挂号已变更或不属于本人诊室");
        found(
                db.sql("select id from patient_profile where id=? for update")
                        .param(patientId.get())
                        .query(Long.class)
                        .optional()
                        .orElse(null));
        // 使用锁定读，避免可重复读下仍看到等待档案锁之前的旧快照。
        require(
                db.sql(
                                "select id from registration where patient_id=? and"
                                        + " status='IN_CONSULT' limit 1 for update")
                        .param(patientId.get())
                        .query(Long.class)
                        .optional()
                        .isEmpty(),
                409,
                "该患者正在其他诊室接诊，请先完成当前就诊");
        changed(
                db.sql(
                                """
update registration set status='IN_CONSULT', consult_start=CURRENT_TIMESTAMP,consult_end=null
where id=? and doctor_id=? and status in ('WAITING','RETURN_WAIT')
and exists(select 1 from billing_record where biz_id=? and biz_type='REG' and status='PAID')
and exists(select 1 from sys_user where id=? and dept_id=registration.dept_id and on_duty_status='ON_DUTY' and duty_date=current_date)
and (status='RETURN_WAIT' or schedule_id in (select id from doctor_schedule where work_date=CURRENT_DATE))
""")
                        .params(regId, Actor.id(), regId, Actor.id())
                        .update());
        return regs.selectById(regId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MedicalRecord record(Note input) {
        var reg = current(input.regId());
        var note = notes.selectOne(new QueryWrapper<MedicalRecord>().eq("reg_id", reg.id));
        if (note == null) note = new MedicalRecord();
        note.regId = reg.id;
        note.patientId = reg.patientId;
        note.doctorId = reg.doctorId;
        note.chiefComplaint = input.chiefComplaint();
        note.presentIllness = input.presentIllness();
        note.diagnosis = input.diagnosis();
        note.advice = input.advice();
        if (note.id == null) notes.insert(note);
        else changed(notes.updateById(note));
        return note;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Issued prescribe(Rx input) {
        var reg = current(input.regId());
        require(!openExams(reg.id), 409, "请等待检查报告齐全后再开处方");
        var report =
                audit.check(
                        reg.patientId,
                        input.items().stream()
                                .map(i -> new AuditService.Item(i.drugId(), i.qty()))
                                .toList());
        var selected = new HashMap<Long, com.smarthis.module.pharmacy.Drug>();
        // 与药品归属调整共用药品行锁，避免开单读到变更前的药房。
        drugs.selectList(
                        new QueryWrapper<com.smarthis.module.pharmacy.Drug>()
                                .in(
                                        "id",
                                        input.items().stream()
                                                .map(Line::drugId)
                                                .distinct()
                                                .toList())
                                .eq("enabled", 1)
                                .orderByAsc("id")
                                .last("for update"))
                .forEach(drug -> selected.put(drug.id, drug));
        Map<String, List<PrescriptionItem>> routed = new LinkedHashMap<>();
        for (var item : input.items()) {
            var drug = found(selected.get(item.drugId()));
            var line = new PrescriptionItem();
            line.drugId = drug.id;
            line.drugName = drug.name;
            line.unitPrice = drug.price;
            line.qty = item.qty();
            line.dosageUsage = item.dosageUsage();
            line.subtotal = drug.price.multiply(BigDecimal.valueOf(item.qty()));
            routed.computeIfAbsent(drug.pharmacyType, key -> new ArrayList<>()).add(line);
        }
        if (routed.containsKey("TCM")) {
            require(
                    input.doseCount() != null
                            && input.preparation() != null
                            && !input.preparation().isBlank(),
                    400,
                    "中药处方请填写剂数和煎服方式");
            require(
                    com.smarthis.module.pharmacy.PharmacyScope.canPrescribeTcm(db),
                    403,
                    "中药须由中医科医生开具");
        }
        if (input.replacesId() != null) {
            var previous =
                    db.sql(
                                    """
                                    select pharmacy_type from prescription where reg_id=? and id=?
                                    and status='RETURNED' for update
                                    """)
                            .params(reg.id, input.replacesId())
                            .query(String.class)
                            .optional();
            require(previous.isPresent(), 409, "该退回处方已处理或不属于本次就诊");
            require(
                    routed.keySet().equals(Set.of(previous.orElseThrow())),
                    400,
                    "退回重开时须保留原药房，其他药房请另开处方");
            if (!"BLOCK".equals(report.status())) {
                changed(
                        db.sql(
                                        "update prescription set status='REPLACED' where id=? and"
                                                + " status='RETURNED'")
                                .param(input.replacesId())
                                .update());
            }
        }
        var issued =
                routed.entrySet().stream()
                        .map(group -> issue(reg, input, report, group.getKey(), group.getValue()))
                        .toList();
        return new Issued(issued.getFirst(), report, issued);
    }

    private Prescription issue(
            Registration reg,
            Rx input,
            AuditService.Report report,
            String pharmacyType,
            List<PrescriptionItem> details) {
        var rx = new Prescription();
        rx.pharmacyType = pharmacyType;
        if ("TCM".equals(pharmacyType)) {
            rx.doseCount = input.doseCount();
            rx.preparation = input.preparation().strip();
        }
        rx.regId = reg.id;
        rx.patientId = reg.patientId;
        rx.doctorId = reg.doctorId;
        rx.rxNo = Actor.number("RX");
        rx.auditStatus = report.status();
        rx.auditSummary =
                String.join(
                        ",",
                        report.hits().stream().map(h -> h.ruleCode() + " " + h.reason()).toList());
        if (rx.auditSummary.length() > 990)
            rx.auditSummary = rx.auditSummary.substring(0, 990) + "…";
        boolean block = "BLOCK".equals(report.status());
        rx.status = block ? "AUDIT_BLOCKED" : "PENDING_REVIEW";
        rx.replacesId = input.replacesId();
        rx.totalAmount =
                details.stream()
                        .map(line -> line.subtotal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        prescriptions.insert(rx);
        for (var line : details) {
            line.prescriptionId = rx.id;
            lines.insert(line);
        }
        return rx;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExamOrder order(Exam input) {
        var reg = current(input.regId());
        var chosen =
                exams.selectList(
                        new QueryWrapper<ExamItem>()
                                .in("exam_code", input.examCodes())
                                .orderByAsc("id")
                                .last("for update"));
        Map<Long, Integer> ahead = new java.util.HashMap<>();
        for (long room : chosen.stream().map(e -> e.deptId).distinct().sorted().toList()) {
            var staff =
                    db.sql(
                                    """
select u.id from sys_user u join department d on d.id=u.dept_id
where d.id=? and d.enabled=1 and u.role='TECH' and u.enabled=1
and u.pending_review=0 and u.on_duty_status='ON_DUTY' and u.duty_date=current_date
order by u.id limit 1 for update
""")
                            .param(room)
                            .query(Long.class)
                            .optional();
            require(staff.isPresent(), 409, "检查室当前无在岗医技人员，请更换项目或稍后开单");
        }
        if (!demoData) {
            var counts = ExamQueues.counts(db, reg.patientId);
            for (var room : scheduler.catalog().departments())
                ahead.put(room.id, counts.getOrDefault(room.id, 0));
        }
        var plan = scheduler.optimize(input.examCodes(), ahead);
        var order = new ExamOrder();
        order.orderNo = Actor.number("EX");
        order.patientId = reg.patientId;
        order.regId = reg.id;
        order.doctorId = reg.doctorId;
        var prices = new HashMap<String, BigDecimal>();
        chosen.forEach(e -> prices.put(e.examCode, e.price));
        order.totalAmount = prices.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        order.naiveMinutes = plan.naiveMinutes();
        order.optimizedMinutes = plan.optimizedMinutes();
        order.savedMinutes = plan.savedMinutes();
        order.status = "PENDING_PAY";
        orders.insert(order);
        for (var step : plan.steps()) {
            var row = new ExamSchedulePlan();
            row.examOrderId = order.id;
            row.stepOrder = step.stepOrder();
            row.inputOrder = input.examCodes().indexOf(step.examCode()) + 1;
            row.examCode = step.examCode();
            row.examName = step.examName();
            row.orderPrice = prices.get(step.examCode());
            row.deptId = step.deptId();
            row.floorNo = step.floorNo();
            row.queueAhead = step.queueAhead();
            row.walkMinutes = step.walkMinutes();
            row.waitMinutes = step.waitMinutes();
            row.serviceMinutes = step.serviceMinutes();
            row.startOffsetMin = step.startOffsetMin();
            row.endOffsetMin = step.endOffsetMin();
            row.reason =
                    step.reason().length() > 190
                            ? step.reason().substring(0, 190) + "…"
                            : step.reason();
            plans.insert(row);
        }
        bills.create(reg, "EXAM", order.id, order.totalAmount);
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Registration finish(long regId) {
        current(regId);
        require(
                db.sql(
                                "select id from prescription where reg_id=? and status='RETURNED'"
                                        + " for update")
                        .param(regId)
                        .query(Long.class)
                        .list()
                        .isEmpty(),
                409,
                "有退回处方，请先修改重开或撤销");
        boolean waiting = openExams(regId);
        changed(
                db.sql(
                                "update registration set status=?,consult_end=case when ?=1 then"
                                        + " null else CURRENT_TIMESTAMP end where id=? and"
                                        + " status='IN_CONSULT'")
                        .params(waiting ? "WAIT_EXAM" : "COMPLETED", waiting ? 1 : 0, regId)
                        .update());
        return regs.selectById(regId);
    }

    private boolean openExams(long id) {
        return !db.sql(
                        "select id from exam_order where reg_id=? and status in"
                                + " ('PENDING_PAY','SCHEDULED') for update")
                .param(id)
                .query(Long.class)
                .list()
                .isEmpty();
    }

    private QueryWrapper<Registration> today() {
        return new QueryWrapper<Registration>()
                .eq("doctor_id", Actor.id())
                .apply(
                        "dept_id=(select dept_id from sys_user where id={0} and enabled=1)",
                        Actor.id())
                .inSql(
                        "schedule_id",
                        "select id from doctor_schedule s where (work_date=CURRENT_DATE or"
                                + " registration.status='RETURN_WAIT') and"
                                + " s.dept_id=registration.dept_id and"
                                + " s.doctor_id=registration.doctor_id");
    }

    private QueryWrapper<Registration> waiting() {
        return today().in("status", "WAITING", "RETURN_WAIT")
                .inSql(
                        "id",
                        "select biz_id from billing_record where biz_type='REG' and status='PAID'");
    }

    private Registration current(long id) {
        var reg =
                found(
                        regs.selectOne(
                                new QueryWrapper<Registration>().eq("id", id).last("FOR UPDATE")));
        require(
                reg.doctorId == Actor.id()
                        && db.sql("select id from sys_user where id=? and dept_id=? and enabled=1")
                                .params(Actor.id(), reg.deptId)
                                .query(Long.class)
                                .optional()
                                .isPresent(),
                403,
                "仅限接诊医生");
        require("IN_CONSULT".equals(reg.status), 409, "请先接诊");
        return reg;
    }
}
