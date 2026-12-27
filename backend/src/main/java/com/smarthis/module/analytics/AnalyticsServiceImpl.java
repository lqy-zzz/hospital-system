package com.smarthis.module.analytics;

import static com.smarthis.common.BusinessException.*;

import com.smarthis.common.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class AnalyticsServiceImpl implements AnalyticsService {
    private final AnalyticsMapper stats;
    private final JdbcClient db;
    private final com.smarthis.module.resource.DepartmentMapper departments;
    private final com.smarthis.module.resource.DoctorScheduleMapper slots;
    private final com.smarthis.module.pharmacy.DrugMapper drugs;

    public AnalyticsServiceImpl(
            AnalyticsMapper stats,
            JdbcClient db,
            com.smarthis.module.resource.DepartmentMapper departments,
            com.smarthis.module.resource.DoctorScheduleMapper slots,
            com.smarthis.module.pharmacy.DrugMapper drugs) {
        this.stats = stats;
        this.db = db;
        this.departments = departments;
        this.slots = slots;
        this.drugs = drugs;
    }

    @Override
    public Overview overview() {
        return new Overview(
                db.sql(
                                "select count(*) from registration where created_at>=CURRENT_DATE"
                                        + " and status <> 'CANCELLED'")
                        .query(Long.class)
                        .single(),
                db.sql(
                                "select coalesce(sum(amount),0) from billing_record where"
                                        + " paid_at>=CURRENT_DATE and status='PAID'")
                        .query(BigDecimal.class)
                        .single(),
                db.sql(
                                "select count(*) from prescription where created_at>=CURRENT_DATE"
                                        + " and audit_status='BLOCK'")
                        .query(Long.class)
                        .single(),
                db.sql(
                                "select coalesce(avg(saved_minutes),0) from exam_order where"
                                        + " created_at>=CURRENT_DATE")
                        .query(BigDecimal.class)
                        .single(),
                db.sql("select count(*) from drug where stock_qty <= safety_stock and enabled=1")
                        .query(Long.class)
                        .single());
    }

    @Override
    public List<Congestion> congestion() {
        return departments.selectList(null).stream()
                .filter(d -> d.enabled)
                .map(
                        d -> {
                            int minutes = d.currentQueueCount * d.avgServiceMinutes;
                            return new Congestion(
                                    d.id,
                                    d.name,
                                    d.currentQueueCount,
                                    minutes,
                                    minutes * 100 / 60,
                                    minutes >= 60 ? "HIGH" : minutes >= 30 ? "MEDIUM" : "LOW");
                        })
                .toList();
    }

    @Override
    public List<DailyRevenue> revenue() {
        return stats.revenue(LocalDate.now().minusDays(6));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String reset() {
        int[] queues = {8, 5, 6, 12, 18, 1, 7, 4};
        for (int i = 0; i < queues.length; i++) {
            changed(
                    db.sql("update department set current_queue_count=? where id=?")
                            .params(queues[i], i + 1)
                            .update());
        }
        var ibuprofen = found(drugs.selectById(7));
        changed(
                db.sql(
                                "update drug set stock_qty=3, version=version+1 where id=7 and"
                                        + " drug_code='IBUP_200' and version=?")
                        .param(ibuprofen.version)
                        .update());
        var slot = found(slots.selectById(3));
        changed(
                db.sql(
                                "update doctor_schedule set"
                                    + " remain_quota=1,status='OPEN',version=version+1 where id=3"
                                    + " and version=?")
                        .param(slot.version)
                        .update());
        return "已恢复演示排队人数、最后一个号源和布洛芬库存，保留业务记录";
    }
}
