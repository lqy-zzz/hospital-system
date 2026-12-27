package com.smarthis.module.analytics;

import static com.smarthis.common.BusinessException.*;

import com.smarthis.module.pharmacy.DrugMapper;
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

@Service
public class AnalyticsServiceImpl implements AnalyticsService {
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

    private final AnalyticsMapper revenueStats;
    private final JdbcClient db;
    private final DepartmentMapper departments;
    private final DoctorScheduleMapper slots;
    private final DrugMapper drugs;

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

    @Override
    public Overview overview() {
        long registrations =
                db.sql(
                                "select count(*) from registration where created_at>=CURRENT_DATE"
                                        + " and status <> 'CANCELLED'")
                        .query(Long.class)
                        .single();
        BigDecimal revenue =
                db.sql(
                                "select coalesce(sum(amount),0) from billing_record where"
                                        + " paid_at>=CURRENT_DATE and paid_at<? and status='PAID'")
                        .param(LocalDate.now().plusDays(1))
                        .query(BigDecimal.class)
                        .single();
        long blocked =
                db.sql(
                                "select count(*) from prescription where created_at>=CURRENT_DATE"
                                        + " and audit_status='BLOCK'")
                        .query(Long.class)
                        .single();
        long warned =
                db.sql(
                                "select count(*) from prescription where created_at>=CURRENT_DATE"
                                        + " and audit_status='WARN'")
                        .query(Long.class)
                        .single();
        long totalSavedMinutes =
                db.sql("select coalesce(sum(saved_minutes),0) from exam_order")
                        .query(Long.class)
                        .single();
        BigDecimal averageSavedMinutes =
                decimal(
                                db.sql("select coalesce(avg(saved_minutes),0) from exam_order")
                                        .query(BigDecimal.class)
                                        .single())
                        .setScale(1, RoundingMode.HALF_UP);
        long lowStock =
                db.sql(
                                "select count(*) from drug where stock_qty <= safety_stock and"
                                        + " enabled=1")
                        .query(Long.class)
                        .single();
        return new Overview(
                registrations,
                decimal(revenue).setScale(2, RoundingMode.HALF_UP),
                blocked,
                warned,
                totalSavedMinutes,
                averageSavedMinutes,
                lowStock,
                LocalDateTime.now());
    }

    @Override
    public List<Congestion> congestion() {
        LocalTime now = LocalTime.now();
        return departments.selectList(null).stream()
                .filter(d -> Boolean.TRUE.equals(d.enabled))
                .map(d -> buildCongestion(d, now))
                .toList();
    }

    private Congestion buildCongestion(Department department, LocalTime now) {
        int queue = Math.max(0, department.currentQueueCount);
        int avgMinutes = Math.max(1, department.avgServiceMinutes);
        int waitMinutes = queue * avgMinutes;
        int load = loadPercent(waitMinutes);
        List<HourlyCount> samples = hourlyDemand(department);
        Forecast forecast = forecast(queue, avgMinutes, samples, now);
        return new Congestion(
                department.id,
                department.code,
                department.name,
                department.deptType,
                avgMinutes,
                queue,
                waitMinutes,
                load,
                level(load),
                forecast.movingAverage(),
                forecast.peakValleyFactor(),
                forecast.points());
    }

    private Forecast forecast(
            int queue,
            int avgMinutes,
            List<HourlyCount> samples,
            LocalTime now) {
        Map<Integer, Long> byHour = new HashMap<>();
        for (HourlyCount sample : samples) byHour.put(sample.hour(), sample.count());

        double[] series = new double[4];
        series[0] = queue;
        for (int offset = 1; offset < series.length; offset++) {
            int hour = Math.floorMod(now.getHour() - offset, 24);
            series[offset] = byHour.getOrDefault(hour, 0L);
        }
        double sum = Arrays.stream(series).sum();
        double maximum = Arrays.stream(series).max().orElse(0);
        double movingAverage = sum / series.length;
        double rawPeakValley = (maximum + 1) / (movingAverage + 1);
        double peakValley = clamp(rawPeakValley, 0.5, 3.0);
        double trendFactor = clamp(1 + (peakValley - 1) * 0.05, 0.96, 1.08);

        int firstQueue =
                (int)
                        Math.max(
                                0,
                                Math.round(
                                        (queue * 0.62 + movingAverage * 0.38) * trendFactor));
        int secondQueue =
                (int)
                        Math.max(
                                0,
                                Math.round(
                                        (queue * 0.38 + movingAverage * 0.62) * trendFactor));
        List<ForecastPoint> points =
                List.of(
                        point(1, firstQueue, avgMinutes),
                        point(2, secondQueue, avgMinutes));
        return new Forecast(
                decimal(movingAverage), decimal(peakValley), points);
    }

    private ForecastPoint point(int hourOffset, int queue, int avgMinutes) {
        int wait = queue * avgMinutes;
        int load = loadPercent(wait);
        return new ForecastPoint(
                hourOffset,
                hourOffset + " 小时后",
                queue,
                wait,
                load,
                level(load));
    }

    private List<HourlyCount> hourlyDemand(Department department) {
        String type = department.deptType == null ? "" : department.deptType.toUpperCase(Locale.ROOT);
        return switch (type) {
            case "OUTPATIENT" ->
                    db.sql(
                                    "select extract(hour from created_at) hour_bucket, count(*) total"
                                            + " from registration where created_at>=CURRENT_DATE"
                                            + " and dept_id=? and status<>'CANCELLED' group by"
                                            + " extract(hour from created_at)")
                            .param(department.id)
                            .query((rs, row) -> new HourlyCount(rs.getInt(1), rs.getLong(2)))
                            .list();
            case "EXAM" ->
                    db.sql(
                                    "select extract(hour from o.created_at) hour_bucket,"
                                            + " count(distinct o.id) total from exam_order o join"
                                            + " exam_schedule_plan p on p.exam_order_id=o.id where"
                                            + " o.created_at>=CURRENT_DATE and p.dept_id=? group"
                                            + " by extract(hour from o.created_at)")
                            .param(department.id)
                            .query((rs, row) -> new HourlyCount(rs.getInt(1), rs.getLong(2)))
                            .list();
            case "PHARMACY" ->
                    db.sql(
                                    "select extract(hour from created_at) hour_bucket, count(*) total"
                                            + " from prescription where"
                                            + " created_at>=CURRENT_DATE group by extract(hour from"
                                            + " created_at)")
                            .query((rs, row) -> new HourlyCount(rs.getInt(1), rs.getLong(2)))
                            .list();
            case "CASHIER" ->
                    db.sql(
                                    "select extract(hour from created_at) hour_bucket, count(*) total"
                                            + " from billing_record where"
                                            + " created_at>=CURRENT_DATE group by extract(hour from"
                                            + " created_at)")
                            .query((rs, row) -> new HourlyCount(rs.getInt(1), rs.getLong(2)))
                            .list();
            default -> List.of();
        };
    }

    @Override
    public List<DailyRevenue> revenue() {
        LocalDate today = LocalDate.now();
        return revenueStats.revenue(today.minusDays(6), today.plusDays(1));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String reset() {
        for (var entry : RUSH_HOUR_QUEUES.entrySet()) {
            changed(
                    db.sql(
                                    "update department set current_queue_count=? where code=? and"
                                            + " enabled=1")
                            .params(entry.getValue(), entry.getKey())
                            .update());
        }
        changed(
                db.sql(
                                "update patient_profile set allergy_tags='青霉素',"
                                        + " emergency_note='青霉素类药物严重皮疹过敏史（演示重置）'"
                                        + " where patient_no='P20261227001'")
                        .update());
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
        return "早高峰演示场景已重置：排队、过敏史、余号和库存均已恢复，业务记录已保留";
    }

    private static int loadPercent(int waitMinutes) {
        return (int) Math.round(waitMinutes * 100.0 / 60.0);
    }

    private static String level(int loadPercent) {
        if (loadPercent >= 90) return "HIGH";
        if (loadPercent >= 50) return "MEDIUM";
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

    private record HourlyCount(int hour, long count) {}

    private record Forecast(
            BigDecimal movingAverage,
            BigDecimal peakValleyFactor,
            List<ForecastPoint> points) {}
}
