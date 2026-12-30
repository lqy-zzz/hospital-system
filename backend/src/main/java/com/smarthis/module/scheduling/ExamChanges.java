package com.smarthis.module.scheduling;

import static com.smarthis.common.BusinessException.*;

import com.smarthis.common.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/scheduling/orders/{id}")
public class ExamChanges {
    private final JdbcClient db;

    public ExamChanges(JdbcClient db) {
        this.db = db;
    }

    record Change(@NotNull LocalDate date) {}

    record Refund(@NotBlank @Size(max = 200) String reason, BigDecimal expectedAmount) {}

    record Locked(long regId, long patientId, String status, BigDecimal totalAmount) {}

    record Step(String status, BigDecimal orderPrice) {}

    private Locked lock(long id) {
        var reg =
                found(
                        db.sql(
                                        "select id from registration where id=(select reg_id from"
                                                + " exam_order where id=?) for update")
                                .param(id)
                                .query(Long.class)
                                .optional()
                                .orElse(null));
        var order =
                found(
                        db.sql(
                                        "select reg_id,patient_id,status,total_amount from"
                                                + " exam_order where id=? for update")
                                .param(id)
                                .query(Locked.class)
                                .optional()
                                .orElse(null));
        if (Actor.is("PATIENT"))
            require(
                    db.sql("select id from patient_profile where id=? and user_id=?")
                            .params(order.patientId(), Actor.id())
                            .query(Long.class)
                            .optional()
                            .isPresent(),
                    403,
                    "仅限本人办理");
        require(
                reg == order.regId() && "SCHEDULED".equals(order.status()),
                409,
                "只可处理已缴费且尚未完成的检查单");
        return order;
    }

    @PostMapping("/reschedule")
    @PreAuthorize("hasAnyRole('PATIENT','ADMIN','CASHIER')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> change(@PathVariable long id, @Valid @RequestBody Change input) {
        lock(id);
        var date = input.date();
        require(
                !date.isBefore(LocalDate.now()) && !date.isAfter(LocalDate.now().plusDays(30)),
                400,
                "改约日期须为今天至未来30天");
        if (date.equals(LocalDate.now())) ExamStaff.requireStaff(db, id);
        require(
                db.sql(
                                "select id from exam_schedule_plan where exam_order_id=? and"
                                        + " status='CALLED' for update")
                        .param(id)
                        .query(Long.class)
                        .list()
                        .isEmpty(),
                409,
                "请先处理已叫号项目");
        changed(
                db.sql("update exam_order set appointment_date=? where id=? and status='SCHEDULED'")
                        .params(date, id)
                        .update());
        db.sql(
                        "update exam_schedule_plan set arrived_at=null,missed_at=null where"
                                + " exam_order_id=? and status='PENDING'")
                .param(id)
                .update();
        return Result.ok(date);
    }

    @PostMapping("/refund")
    @PreAuthorize("hasAnyRole('ADMIN','CASHIER')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> refund(@PathVariable long id, @Valid @RequestBody Refund input) {
        var order = lock(id);
        var rows =
                db.sql(
                                "select status,order_price from exam_schedule_plan where"
                                        + " exam_order_id=? for update")
                        .param(id)
                        .query(Step.class)
                        .list();
        require(rows.stream().noneMatch(r -> "CALLED".equals(r.status())), 409, "已叫号项目须先完成检查或交接");
        var left = rows.stream().filter(r -> "PENDING".equals(r.status())).toList();
        require(!left.isEmpty(), 409, "没有可退费的检查项目");
        boolean all = rows.size() == left.size();
        BigDecimal amount = order.totalAmount();
        if (!all) {
            require(
                    left.stream().noneMatch(r -> r.orderPrice() == null),
                    409,
                    "历史单价未留存，无法自动部分退费，请人工核对");
            amount = left.stream().map(Step::orderPrice).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        require(
                input.expectedAmount() == null || input.expectedAmount().compareTo(amount) == 0,
                409,
                "可退金额已变化，请刷新核对");
        require(amount.signum() >= 0 && amount.compareTo(order.totalAmount()) <= 0, 409, "退费金额异常");
        changed(
                db.sql(
                                """
update billing_record set status=?,amount=? where reg_id=? and patient_id=? and biz_type='EXAM'
and biz_id=? and status='PAID' and amount=?
""")
                        .params(
                                all ? "REFUNDED" : "PAID",
                                all ? amount : order.totalAmount().subtract(amount),
                                order.regId(),
                                order.patientId(),
                                id,
                                order.totalAmount())
                        .update());
        db.sql(
                        "update exam_schedule_plan set"
                                + " status='CANCELLED',arrived_at=null,missed_at=null where"
                                + " exam_order_id=? and status='PENDING'")
                .param(id)
                .update();
        changed(
                db.sql(
                                """
update exam_order set status=?,refund_amount=?,refund_reason=?,refunded_at=current_timestamp,refunded_by=?
where id=? and status='SCHEDULED'
""")
                        .params(
                                all ? "CANCELLED" : "DONE",
                                amount,
                                input.reason().strip(),
                                Actor.id(),
                                id)
                        .update());
        db.sql(
                        """
update registration set status='RETURN_WAIT' where id=? and status='WAIT_EXAM'
and not exists(select 1 from exam_order where reg_id=? and status in ('PENDING_PAY','SCHEDULED'))
""")
                .params(order.regId(), order.regId())
                .update();
        return Result.ok(amount);
    }
}
