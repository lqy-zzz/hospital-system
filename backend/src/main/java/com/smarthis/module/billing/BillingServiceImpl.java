package com.smarthis.module.billing;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.patient.*;
import com.smarthis.module.resource.ClinicScope;

import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class BillingServiceImpl implements BillingService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.smarthis.module.resource.ClinicHours hours;

    private final BillingRecordMapper bills;
    private final PatientProfileMapper patients;
    private final JdbcClient db;

    public BillingServiceImpl(
            BillingRecordMapper bills, PatientProfileMapper patients, JdbcClient db) {
        this.bills = bills;
        this.patients = patients;
        this.db = db;
    }

    private QueryWrapper<BillingRecord> scope(Long deptId) {
        var query = new QueryWrapper<BillingRecord>();
        if (deptId != null)
            query.apply(
                    "reg_id in (select id from registration where dept_id={0})",
                    ClinicScope.resolve(db, deptId));
        return query;
    }

    @Override
    public List<BillingRecord> pending(Long patientId, Long deptId) {
        if (Actor.is("PATIENT"))
            patientId =
                    found(
                                    patients.selectOne(
                                            new QueryWrapper<PatientProfile>()
                                                    .eq("user_id", Actor.id())))
                            .id;
        return bills.selectList(
                scope(deptId)
                        .eq("status", "UNPAID")
                        .notInSql("reg_id", "select id from registration where status='CANCELLED'")
                        .eq(patientId != null, "patient_id", patientId)
                        .orderByAsc("id"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BillingRecord pay(long id, Payment payment) {
        var bill = found(bills.selectById(id));
        if (Actor.is("PATIENT"))
            require(
                    Objects.equals(found(patients.selectById(bill.patientId)).userId, Actor.id()),
                    403,
                    "仅限本人");
        if ("EXAM".equals(bill.bizType)) {
            db.sql("select id from registration where id=? for update")
                    .param(bill.regId)
                    .query(Long.class)
                    .single();
            com.smarthis.module.scheduling.ExamStaff.requireStaff(db, bill.bizId);
        }
        // 与退号统一按挂号单、账单的顺序加锁，避免退号后通过旧账单 ID 支付。
        if ("REG".equals(bill.bizType)) {
            var state =
                    db.sql("select status from registration where id=? for update")
                            .param(bill.regId)
                            .query(String.class)
                            .optional();
            require(state.filter("WAITING"::equals).isPresent(), 409, "挂号单已失效");
            hours.check(
                    db.sql("select schedule_id from registration where id=?")
                            .param(bill.regId)
                            .query(Long.class)
                            .single());
        }
        changed(
                db.sql(
                                """
update billing_record set status='PAID', pay_method=?, cashier_id=?, paid_at=CURRENT_TIMESTAMP
where id=? and status='UNPAID'
""")
                        .param(payment.payMethod())
                        .param(Actor.is("PATIENT") ? null : Actor.id())
                        .param(id)
                        .update());
        switch (bill.bizType) {
            case "RX" ->
                    changed(
                            db.sql(
                                            "update prescription set status='PAID' where id=? and"
                                                    + " status='PENDING_PAY'")
                                    .param(bill.bizId)
                                    .update());
            case "EXAM" ->
                    changed(
                            db.sql(
                                            "update exam_order set status='SCHEDULED' where id=?"
                                                    + " and status='PENDING_PAY'")
                                    .param(bill.bizId)
                                    .update());
            case "REG" -> {
                /* 挂号单的 WAITING 与缴费状态分开维护。 */
            }
            default -> throw new BusinessException(409, "未知单据类型");
        }
        return bills.selectById(id);
    }

    @Override
    public Summary records(Long deptId) {
        var today = LocalDate.now().atStartOfDay();
        var records = bills.selectList(scope(deptId).isNotNull("paid_at").orderByDesc("paid_at"));
        var byOrder = new java.util.HashMap<Long, BillingRecord>();
        for (var bill : records) if ("EXAM".equals(bill.bizType)) byOrder.put(bill.bizId, bill);
        if (!byOrder.isEmpty())
            db.sql(
                            """
select o.id,o.status,o.appointment_date,o.refund_amount,
case when count(case when p.status='CALLED' then 1 end)>0 then null
when count(case when p.status='DONE' then 1 end)=0 then o.total_amount
when count(case when p.status='PENDING' and p.order_price is null then 1 end)>0 then null
else sum(case when p.status='PENDING' then p.order_price else 0 end) end as refundable
from exam_order o join exam_schedule_plan p on p.exam_order_id=o.id
where o.id in (:ids) group by o.id,o.status,o.appointment_date,o.refund_amount,o.total_amount
""")
                    .param("ids", byOrder.keySet())
                    .query(
                            rs -> {
                                while (rs.next()) {
                                    var b = byOrder.get(rs.getLong(1));
                                    b.orderStatus = rs.getString(2);
                                    b.appointmentDate = rs.getObject(3, LocalDate.class);
                                    b.refundAmount = rs.getBigDecimal(4);
                                    b.refundable = rs.getBigDecimal(5);
                                }
                                return true;
                            });
        return new Summary(
                records,
                records.stream()
                        .filter(b -> b.status.equals("PAID") && !b.paidAt.isBefore(today))
                        .map(b -> b.amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
    }
}
