package com.smarthis.module.analytics;

import static com.smarthis.common.BusinessException.*;
import static com.smarthis.module.patient.DeletedPatientCleanup.REMOVED_PROFILE_IDS;

import com.smarthis.common.Actor;
import com.smarthis.module.pharmacy.DrugMapper;
import com.smarthis.module.resource.ClinicScope;
import com.smarthis.module.resource.Department;
import com.smarthis.module.resource.DepartmentMapper;
import com.smarthis.module.resource.DoctorScheduleMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AnalyticsServiceImpl implements AnalyticsService {
    private static final String TODAY_FOR_RETAINED_PATIENTS =
            " where created_at>=current_date and created_at<? and patient_id not in ("
                    + REMOVED_PROFILE_IDS
                    + ")";

    private static final String FOR_CLINIC =
            " and (? is null or reg_id in (select id from registration where dept_id=?))";
    private static final Map<String, Integer> RUSH_HOUR_QUEUES =
            Map.of(
                    "INTERNAL", 8,
                    "CARDIO", 5,
                    "LAB_FAST", 6,
                    "US_ABD", 12,
                    "CT_ROOM", 18,
                    "ECG_ROOM", 1,
                    "PHARMACY", 7,
                    "CASHIER", 4);
    private static final Duration SAMPLE_WINDOW = Duration.ofMinutes(20);
    private static final Duration MINIMUM_SAMPLE_SPAN = Duration.ofSeconds(20);
    private static final Duration SAMPLE_INTERVAL = Duration.ofSeconds(10);
    private static final int MINIMUM_SAMPLE_COUNT = 3;
    private static final int MAXIMUM_SAMPLE_COUNT = 12;

    @org.springframework.beans.factory.annotation.Value("${smarthis.demo-data:true}")
    private boolean demoData;

    private final AnalyticsMapper revenueStats;
    private final JdbcClient db;
    private final DepartmentMapper departments;
    private final DoctorScheduleMapper slots;
    private final DrugMapper drugs;
    private final Map<Long, ArrayDeque<SampledQueue>> queueSamples = new ConcurrentHashMap<>();

    public AnalyticsServiceImpl(
            AnalyticsMapper revenueStats,
            JdbcClient db,
            DepartmentMapper departments,
            DoctorScheduleMapper slots,
            DrugMapper drugs) {
        this.revenueStats = revenueStats;
        this.db = db;
        this.departments = departments;
        this.slots = slots;
        this.drugs = drugs;
    }

    private record AuditCounts(long blocked, long warned) {}

    private record Savings(long total, BigDecimal average) {}

    @Override
    @Transactional(readOnly = true)
    public Overview overview(Long requested) {
        Long dept = ClinicScope.resolve(db, requested);
        boolean hospital = dept == null;
        record Visits(long waiting, long active, long completed) {}
        var visits =
                db.sql(
                                """
select count(distinct case when (r.status='RETURN_WAIT' or (r.status='WAITING' and s.work_date=current_date))
 and exists(select 1 from billing_record b where b.biz_type='REG' and b.biz_id=r.id and b.status='PAID') then r.patient_id end),
 count(case when r.status='IN_CONSULT' then 1 end),
 count(case when r.status='COMPLETED' and r.consult_end>=current_date and r.consult_end<? then 1 end)
from registration r join doctor_schedule s on s.id=r.schedule_id
where (? is null or r.dept_id=?) and r.patient_id not in (
"""
                                        + REMOVED_PROFILE_IDS
                                        + ")")
                        .params(LocalDate.now().plusDays(1), dept, dept)
                        .query((rs, i) -> new Visits(rs.getLong(1), rs.getLong(2), rs.getLong(3)))
                        .single();
        var tomorrow = LocalDate.now().plusDays(1);
        long registrations =
                db.sql(
                                "select count(*) from registration"
                                        + TODAY_FOR_RETAINED_PATIENTS
                                        + " and status <> 'CANCELLED' and (? is null or dept_id=?)")
                        .params(tomorrow, dept, dept)
                        .query(Long.class)
                        .single();
        BigDecimal revenue =
                !Actor.is("ADMIN")
                        ? null
                        : db.sql(
                                        "select coalesce(sum(amount),0) from billing_record where"
                                                + " paid_at>=CURRENT_DATE and paid_at<? and"
                                                + " status='PAID'"
                                                + FOR_CLINIC)
                                .params(tomorrow, dept, dept)
                                .query(BigDecimal.class)
                                .single();
        var audits =
                db.sql(
                                "select count(case when audit_status='BLOCK' then 1 end),count(case"
                                        + " when audit_status='WARN' then 1 end) from prescription"
                                        + TODAY_FOR_RETAINED_PATIENTS
                                        + FOR_CLINIC)
                        .params(tomorrow, dept, dept)
                        .query((rs, i) -> new AuditCounts(rs.getLong(1), rs.getLong(2)))
                        .single();
        var savings =
                db.sql(
                                "select"
                                    + " coalesce(sum(saved_minutes),0),coalesce(avg(saved_minutes),0)"
                                    + " from exam_order"
                                        + TODAY_FOR_RETAINED_PATIENTS
                                        + FOR_CLINIC)
                        .params(tomorrow, dept, dept)
                        .query((rs, i) -> new Savings(rs.getLong(1), rs.getBigDecimal(2)))
                        .single();
        Long lowStock =
                !hospital
                        ? null
                        : db.sql(
                                        "select count(*) from drug d where stock_qty - (select"
                                            + " coalesce(sum(remaining),0) from drug_batch b where"
                                            + " b.drug_id=d.id and b.expires_on<current_date) <="
                                            + " safety_stock and enabled=1")
                                .query(Long.class)
                                .single();
        return new Overview(
                dept,
                visits.waiting(),
                visits.active(),
                visits.completed(),
                registrations,
                revenue == null ? null : decimal(revenue).setScale(2, RoundingMode.HALF_UP),
                audits.blocked(),
                audits.warned(),
                savings.total(),
                savings.average().setScale(1, RoundingMode.HALF_UP),
                lowStock,
                demoData,
                LocalDateTime.now());
    }

    @Override
    public List<Congestion> congestion(Long requested) {
        Long dept = ClinicScope.resolve(db, requested);
        Instant sampledAt = Instant.now();
        var units = departments.selectList(null);
        if (!demoData) {
            com.smarthis.module.resource.ResourceServiceImpl.fillOutpatientCounts(db, units);
            var queues = com.smarthis.module.scheduling.ExamQueues.counts(db, 0);
            for (var d : units)
                if ("EXAM".equals(d.deptType)) d.currentQueueCount = queues.getOrDefault(d.id, 0);
        }
        // 检查调度仍需要检查室的公开排队人数。医生看板显式传入所归属的门诊。
        boolean includeExamRooms = requested == null && Actor.is("DOCTOR");
        return units.stream()
                .filter(d -> Boolean.TRUE.equals(d.enabled))
                .filter(d -> dept == null || dept.equals(d.id)
                        || (includeExamRooms && "EXAM".equals(d.deptType)))
                .map(d -> buildCongestion(d, sampledAt))
                .toList();
    }

    private Congestion buildCongestion(Department department, Instant sampledAt) {
        int queue = Math.max(0, department.currentQueueCount);
        int avgMinutes = Math.max(1, department.avgServiceMinutes);
        int waitMinutes = queue * avgMinutes;
        int load = loadPercent(waitMinutes);
        List<SampledQueue> samples = recordSample(department.id, queue, sampledAt);
        Forecast forecast = forecast(avgMinutes, samples);
        return new Congestion(
                department.id,
                department.code,
                department.name,
                department.deptType,
                avgMinutes,
                queue,
                waitMinutes,
                load,
                level(waitMinutes),
                sampledAt.atZone(ZoneId.systemDefault()).toLocalTime(),
                forecast.available(),
                forecast.note(),
                samples.size(),
                forecast.sampleWindowSeconds(),
                forecast.movingAverage(),
                forecast.peakValleyFactor(),
                samples.stream()
                        .map(
                                sample ->
                                        new QueueSample(
                                                sample.sampledAt()
                                                        .atZone(ZoneId.systemDefault())
                                                        .toLocalTime(),
                                                sample.queue()))
                        .toList(),
                forecast.points());
    }

    private Forecast forecast(int avgMinutes, List<SampledQueue> samples) {
        long windowSeconds =
                samples.size() < 2
                        ? 0
                        : Duration.between(
                                        samples.getFirst().sampledAt(),
                                        samples.getLast().sampledAt())
                                .toSeconds();
        if (samples.size() < MINIMUM_SAMPLE_COUNT) {
            return new Forecast(
                    false,
                    "真实队列样本 "
                            + samples.size()
                            + "/"
                            + MINIMUM_SAMPLE_COUNT
                            + "，仍在采样，暂不预测；当前队列不会冒充预测值。",
                    windowSeconds,
                    null,
                    null,
                    List.of());
        }
        if (windowSeconds < MINIMUM_SAMPLE_SPAN.toSeconds()) {
            return new Forecast(
                    false,
                    "采样窗口仅 "
                            + windowSeconds
                            + " 秒，尚未达到 "
                            + MINIMUM_SAMPLE_SPAN.toSeconds()
                            + " 秒，暂不预测。",
                    windowSeconds,
                    null,
                    null,
                    List.of());
        }

        double sum = samples.stream().mapToDouble(SampledQueue::queue).sum();
        double movingAverage = sum / samples.size();
        double maximum = samples.stream().mapToInt(SampledQueue::queue).max().orElse(0);
        double rawPeakValley = (maximum + 1) / (movingAverage + 1);
        double peakValley = clamp(rawPeakValley, 0.5, 3.0);
        double rawHourlyTrend =
                (samples.getLast().queue() - samples.getFirst().queue()) * 3600.0 / windowSeconds;
        double hourlyTrendCap = Math.max(2, movingAverage * 0.35);
        double hourlyTrend = clamp(rawHourlyTrend, -hourlyTrendCap, hourlyTrendCap);
        int firstQueue =
                (int)
                        Math.max(
                                0,
                                Math.round(
                                        samples.getLast().queue() * 0.55
                                                + movingAverage * 0.45
                                                + hourlyTrend));
        int secondQueue =
                (int)
                        Math.max(
                                0,
                                Math.round(
                                        samples.getLast().queue() * 0.35
                                                + movingAverage * 0.65
                                                + hourlyTrend * 0.5));
        List<ForecastPoint> points =
                List.of(point(1, firstQueue, avgMinutes), point(2, secondQueue, avgMinutes));
        return new Forecast(
                true,
                "基于近 20 分钟 "
                        + samples.size()
                        + " 个真实队列样本（同一 10 秒区间合并为 1 点），采用滑动平均与线性趋势外推；未纳入突发停诊、"
                        + "政策调整或极端事件。",
                windowSeconds,
                decimal(movingAverage),
                decimal(peakValley),
                points);
    }

    private ForecastPoint point(int hourOffset, int queue, int avgMinutes) {
        int wait = queue * avgMinutes;
        int load = loadPercent(wait);
        return new ForecastPoint(hourOffset, hourOffset + " 小时后", queue, wait, load, level(wait));
    }

    private List<SampledQueue> recordSample(long deptId, int queue, Instant sampledAt) {
        ArrayDeque<SampledQueue> history =
                queueSamples.computeIfAbsent(deptId, key -> new ArrayDeque<>());
        synchronized (history) {
            Instant cutoff = sampledAt.minus(SAMPLE_WINDOW);
            while (!history.isEmpty() && history.getFirst().sampledAt().isBefore(cutoff)) {
                history.removeFirst();
            }
            SampledQueue last = history.peekLast();
            if (last != null
                    && Duration.between(last.sampledAt(), sampledAt).compareTo(SAMPLE_INTERVAL)
                            < 0) {
                // 多窗口在同一采样区间内读取时合并：保留区间起点，以最新队列值覆盖该点。
                history.removeLast();
                history.addLast(new SampledQueue(last.sampledAt(), queue));
            } else {
                history.addLast(new SampledQueue(sampledAt, queue));
            }
            while (history.size() > MAXIMUM_SAMPLE_COUNT) history.removeFirst();
            return new ArrayList<>(history);
        }
    }

    @Override
    public List<DailyRevenue> revenue(Long deptId) {
        LocalDate today = LocalDate.now();
        return revenueStats.revenue(
                today.minusDays(6), today.plusDays(1), ClinicScope.resolve(db, deptId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String reset() {
        require(demoData, 403, "团队库不允许写入演示数据");
        for (var entry : RUSH_HOUR_QUEUES.entrySet()) {
            changed(
                    db.sql(
                                    "update department set current_queue_count=? where code=? and"
                                            + " enabled=1")
                            .params(entry.getValue(), entry.getKey())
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
        queueSamples.clear();
        return "早高峰演示场景已重置：科室排队、3 号排班余量和布洛芬库存已恢复；业务记录与患者档案保持不变";
    }

    private static int loadPercent(int waitMinutes) {
        return Math.floorDiv(waitMinutes * 100, 60);
    }

    private static String level(int waitMinutes) {
        if (waitMinutes >= 60) return "HIGH";
        if (waitMinutes >= 30) return "MEDIUM";
        return "LOW";
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static BigDecimal decimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    private record SampledQueue(Instant sampledAt, int queue) {}

    private record Forecast(
            boolean available,
            String note,
            long sampleWindowSeconds,
            BigDecimal movingAverage,
            BigDecimal peakValleyFactor,
            List<ForecastPoint> points) {}
}
