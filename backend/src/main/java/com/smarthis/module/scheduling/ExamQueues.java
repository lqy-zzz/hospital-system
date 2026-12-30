package com.smarthis.module.scheduling;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.*;

public final class ExamQueues {
    private ExamQueues() {}

    // 平台缴费即入队。同秒缴费以账单编号稳定排序，不读取模拟排队字段。
    static final String PAID =
            """
from exam_order o join billing_record b on b.biz_type='EXAM' and b.biz_id=o.id
and b.patient_id=o.patient_id and b.status='PAID'
join exam_schedule_plan s on s.exam_order_id=o.id
where o.status='SCHEDULED' and (o.appointment_date is null or o.appointment_date<=current_date) and s.status in ('PENDING','CALLED')
""";

    static final String READY = "s.arrived_at>=current_date";
    static final String PRIORITY = "b.paid_at,b.id,s.step_order,s.id";

    public static Map<Long, Integer> counts(JdbcClient db, long excludePatient) {
        var result = new HashMap<Long, Integer>();
        db.sql(
                        "select s.dept_id,count(distinct o.patient_id) "
                                + PAID
                                + " and o.patient_id<>? group by s.dept_id")
                .param(excludePatient)
                .query(
                        rs -> {
                            while (rs.next()) result.put(rs.getLong(1), rs.getInt(2));
                            return true;
                        });
        return result;
    }
}
