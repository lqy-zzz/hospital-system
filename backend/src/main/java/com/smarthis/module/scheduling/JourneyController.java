package com.smarthis.module.scheduling;

import com.smarthis.common.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/scheduling")
public class JourneyController {
    private final JdbcClient db;

    public JourneyController(JdbcClient db) {
        this.db = db;
    }

    record Visit(
            long id,
            String regNo,
            String department,
            String doctorName,
            LocalDate workDate,
            int queueNumber,
            String status,
            String payment,
            java.math.BigDecimal paidTotal,
            java.math.BigDecimal dueTotal,
            String diagnosis,
            String advice) {}

    record Exam(
            long id,
            long regId,
            String examName,
            String room,
            java.math.BigDecimal price,
            int floorNo,
            String status,
            String reportText,
            LocalDateTime finishedAt,
            String reporter,
            long orderId,
            LocalDate appointmentDate,
            java.math.BigDecimal refundAmount) {}

    record Rx(
            long id,
            long regId,
            String rxNo,
            String pharmacyType,
            String status,
            String reviewNote,
            LocalDateTime dispensedAt,
            Integer doseCount,
            String preparation) {}

    record Progress(List<Visit> visits, List<Exam> exams, List<Rx> prescriptions) {}

    record Alert(String eventKey, String message) {}

    @GetMapping("/alerts")
    @PreAuthorize("hasRole('PATIENT')")
    public Result<?> alerts() {
        var alerts =
                db.sql(
                                """
select concat('visit-',r.id,'-',r.status) as event_key,
case when r.status='IN_CONSULT' then concat(d.name,' 已叫号，请到诊室') else concat('请返回',d.name,' 等候复诊') end as message
from registration r join department d on d.id=r.dept_id join patient_profile p on p.id=r.patient_id
where p.user_id=:uid and r.status in ('IN_CONSULT','RETURN_WAIT')
union all
select concat('exam-',s.id,'-',s.status,'-',s.call_round),
case when s.status='PENDING' then concat(d.name,' 未到场，已保留排队资格，到达后请重新签到')
when s.status='CALLED' then concat(d.name,' 已叫号，请前往检查') else concat(s.exam_name,' 报告已发布') end
from exam_schedule_plan s join exam_order o on o.id=s.exam_order_id join patient_profile p on p.id=o.patient_id join department d on d.id=s.dept_id
where p.user_id=:uid and ((s.status='PENDING' and s.missed_at is not null and o.status='SCHEDULED') or s.status='CALLED' or (s.status='DONE' and s.finished_at>=current_date))
union all
select concat('rx-',r.id),case when r.pharmacy_type='TCM' then '请到中药房取药' else '请到西药房取药' end
from prescription r join patient_profile p on p.id=r.patient_id where r.status='PAID' and p.user_id=:uid
""")
                        .param("uid", Actor.id())
                        .query(Alert.class)
                        .list();
        return Result.ok(alerts);
    }

    @GetMapping("/journey")
    @PreAuthorize("hasRole('PATIENT')")
    @Transactional(readOnly = true)
    public Result<?> journey() {
        var user = Actor.id();
        var visits =
                db.sql(
                                """
select r.id,r.reg_no,d.name as department,u.real_name as doctor_name,s.work_date,r.queue_number,
r.status,b.status as payment,
(select coalesce(sum(a.amount),0) from billing_record a where a.reg_id=r.id and a.status='PAID') as paid_total,
(select coalesce(sum(a.amount),0) from billing_record a where a.reg_id=r.id and a.status='UNPAID') as due_total,
m.diagnosis,m.advice
from registration r join patient_profile p on r.patient_id=p.id
join doctor_schedule s on s.id=r.schedule_id join department d on r.dept_id=d.id
join sys_user u on u.id=r.doctor_id
left join billing_record b on b.biz_type='REG' and b.biz_id=r.id and b.patient_id=p.id
left join medical_record m on m.reg_id=r.id and m.patient_id=p.id
where p.user_id=? and r.status<>'CANCELLED' order by r.id desc
""")
                        .param(user)
                        .query(Visit.class)
                        .list();
        var exams =
                db.sql(
                                """
select s.id,o.reg_id,s.exam_name,d.name as room,coalesce(s.order_price,case when (select count(*) from exam_schedule_plan h where h.exam_order_id=o.id)=1
    then o.total_amount end) as price,s.floor_no,
case when o.status='PENDING_PAY' then o.status when s.status='PENDING' and o.appointment_date>current_date then 'RESCHEDULED'
when s.status='PENDING' and s.arrived_at>=current_date then 'READY'
when s.status='PENDING' and s.missed_at is not null then 'MISSED' else s.status end as status,
s.report_text,s.finished_at,u.real_name as reporter,o.id as order_id,o.appointment_date,o.refund_amount
from exam_order o join patient_profile p on o.patient_id=p.id
join exam_schedule_plan s on o.id=s.exam_order_id join department d on d.id=s.dept_id
left join sys_user u on u.id=s.technician_id
where p.user_id=? order by o.id,s.step_order
""")
                        .param(user)
                        .query(Exam.class)
                        .list();
        var rx =
                db.sql(
                                """
select x.id,x.reg_id,x.rx_no,x.pharmacy_type,x.status,x.review_note,x.dispensed_at,x.dose_count,x.preparation
from prescription x join patient_profile p on p.id=x.patient_id
where p.user_id=? and x.status not in ('AUDIT_BLOCKED','REPLACED','CANCELLED') order by x.id
""")
                        .param(user)
                        .query(Rx.class)
                        .list();
        return Result.ok(new Progress(visits, exams, rx));
    }
}
