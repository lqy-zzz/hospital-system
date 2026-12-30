package com.smarthis.module.resource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

@Service
@Transactional(rollbackFor = Exception.class)
public class RosterService {
    private final JdbcClient db;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarthis.module.resource.ClinicHours hours;

    public RosterService(JdbcClient db) {
        this.db = db;
    }

    public record Duty(
            LocalDate date,
            String shift,
            String clinic,
            int remaining,
            int total,
            boolean expired) {}

    public List<Duty> duties(long doctor) {
        var today = LocalDate.now();
        return db.sql(
                        """
select s.work_date, s.time_slot, d.name, s.remain_quota, s.total_quota,d.am_minutes,d.pm_minutes
from doctor_schedule s join department d on d.id=s.dept_id
join sys_user u on u.id=s.doctor_id and u.dept_id=s.dept_id
where s.doctor_id=? and s.work_date between ? and ? and s.status in ('OPEN','FULL')
and d.enabled=1 and d.dept_type='OUTPATIENT' and u.enabled=1
order by s.work_date, case s.time_slot when 'AM' then 1 when 'PM' then 2 else 3 end
""")
                .params(doctor, today, today.plusDays(6))
                .query(
                        (rs, row) ->
                                new Duty(
                                        rs.getDate(1).toLocalDate(),
                                        rs.getString(2),
                                        rs.getString(3),
                                        rs.getInt(4),
                                        rs.getInt(5),
                                        ClinicHours.expired(
                                                rs.getDate(1).toLocalDate(),
                                                ClinicHours.end(
                                                        rs.getString(2),
                                                        rs.getInt(6),
                                                        rs.getInt(7)),
                                                hours.now())))
                .list();
    }

    public int fill() {
        int created = 0;
        LocalDate today = LocalDate.now();
        for (long id :
                db.sql(
                                "select id from department where enabled=1 and"
                                        + " dept_type='OUTPATIENT' order by id")
                        .query(Long.class)
                        .list()) {
            created += fill(id, today);
        }
        return created;
    }

    // 和审核、手工加班按相同顺序锁定科室、医生，再读最新班次。
    public int fill(long dept, LocalDate today) {
        var minutes =
                db.sql(
                                """
                                select avg_service_minutes from department
                                where id=? and enabled=1 and dept_type='OUTPATIENT' for update
                                """)
                        .param(dept)
                        .query(Integer.class)
                        .optional();
        if (minutes.isEmpty()) return 0;
        var policy =
                db.sql("select am_minutes,pm_minutes,return_percent from department where id=?")
                        .param(dept)
                        .query((rs, i) -> new int[] {rs.getInt(1), rs.getInt(2), rs.getInt(3)})
                        .single();
        Map<Long, IntSummaryStatistics> history = new HashMap<>();
        db.sql(
                        """
select doctor_id,consult_start,consult_end from registration where dept_id=? and status='COMPLETED' and consult_start>=? and consult_end is not null
""")
                .params(dept, today.minusDays(28).atStartOfDay())
                .query(
                        rs -> {
                            while (rs.next()) {
                                long elapsed =
                                        java.time.Duration.between(
                                                        rs.getTimestamp(2).toLocalDateTime(),
                                                        rs.getTimestamp(3).toLocalDateTime())
                                                .toMinutes();
                                if (elapsed >= 2 && elapsed <= 120)
                                    history.computeIfAbsent(
                                                    rs.getLong(1), k -> new IntSummaryStatistics())
                                            .accept((int) elapsed);
                            }
                            return true;
                        });
        Map<DayShift, List<Integer>> demand = new HashMap<>();
        for (var sample :
                db.sql(
                                """
select s.work_date,s.time_slot,count(r.id)
from doctor_schedule s left join registration r on r.schedule_id=s.id
    and r.status<>'CANCELLED'
where s.dept_id=? and s.work_date>=? and s.work_date<? and s.status<>'CLOSED'
group by s.id,s.work_date,s.time_slot
""")
                        .params(dept, today.minusDays(28), today)
                        .query(
                                (rs, row) ->
                                        new Demand(
                                                rs.getDate(1).toLocalDate(),
                                                rs.getString(2),
                                                rs.getInt(3)))
                        .list()) {
            demand.computeIfAbsent(
                            new DayShift(sample.date().getDayOfWeek(), sample.shift()),
                            key -> new ArrayList<>())
                    .add(sample.registrations());
        }
        var doctors =
                db.sql(
                                """
select id from sys_user where dept_id=? and enabled=1 and pending_review=0
and role='DOCTOR' order by id for update
""")
                        .param(dept)
                        .query(Long.class)
                        .list();
        if (doctors.isEmpty()) return 0;

        Map<Long, Set<LocalDate>> work = new HashMap<>();
        Map<LocalDate, Load> loads = new HashMap<>();
        for (long doctor : doctors) work.put(doctor, new HashSet<>());
        // 两侧多读六天，避免跨周超排。已关闭的班次也占用当日，不自动重开。
        db.sql(
                        """
                        select doctor_id, work_date, time_slot, status from doctor_schedule
                        where dept_id=? and work_date between ? and ? for update
                        """)
                .params(dept, today.minusDays(6), today.plusDays(12))
                .query(
                        rs -> {
                            long doctor = rs.getLong(1);
                            if (!work.containsKey(doctor)) return;
                            LocalDate date = rs.getDate(2).toLocalDate();
                            work.get(doctor).add(date);
                            if (!"CLOSED".equals(rs.getString(4)))
                                loads.computeIfAbsent(date, k -> new Load()).add(rs.getString(3));
                        });

        int created = 0;
        for (long doctor : doctors) {
            var days = work.get(doctor);
            var candidates = new ArrayList<LocalDate>();
            for (int offset : new int[] {0, 1, 2, 4, 5, 3, 6}) {
                var day = today.plusDays(offset);
                if (!days.contains(day)) candidates.add(day);
                loads.computeIfAbsent(day, k -> new Load());
            }
            // 优先覆盖同科出诊较少的日期，人数相同时交替上下午。
            candidates.sort(
                    Comparator.<LocalDate>comparingInt(day -> loads.get(day).total())
                            .thenComparing(
                                    Comparator.comparingInt(
                                                    (LocalDate day) ->
                                                            forecast(demand, day, "AM")
                                                                    + forecast(demand, day, "PM"))
                                            .reversed()));
            for (var day : candidates) {
                if (!canAdd(days, day)) continue;
                var load = loads.get(day);
                int am = forecast(demand, day, "AM");
                int pm = forecast(demand, day, "PM");
                String shift = load.shift(day, doctor, am, pm);
                if (ClinicHours.expired(
                        day, ClinicHours.end("PM", policy[0], policy[1]), hours.now())) continue;
                if (ClinicHours.expired(
                        day, ClinicHours.end("AM", policy[0], policy[1]), hours.now()))
                    shift = "PM";
                int expected = "AM".equals(shift) ? am : pm;
                int capacity =
                        capacity(
                                policy["AM".equals(shift) ? 0 : 1],
                                policy[2],
                                minutes.get(),
                                history.get(doctor));
                int quota =
                        expected < 0
                                ? capacity
                                : Math.min(
                                        capacity,
                                        Math.max(
                                                (capacity + 1) / 2,
                                                expected + Math.max(1, capacity / 10)));
                db.sql(
                                """
insert into doctor_schedule(doctor_id,dept_id,work_date,time_slot,total_quota,remain_quota)
values(?,?,?,?,?,?)
""")
                        .params(doctor, dept, day, shift, quota, quota)
                        .update();
                days.add(day);
                load.add(shift);
                created++;
            }
        }
        return created;
    }

    public static int capacity(int duration, int reserve, int average, IntSummaryStatistics stats) {
        int perVisit = average;
        if (stats != null && stats.getCount() >= 3)
            perVisit =
                    Math.clamp(
                            (stats.getSum() + stats.getCount() - 1) / stats.getCount(),
                            Math.max(1, (average + 1) / 2),
                            average * 2);
        return Math.max(1, duration * (100 - reserve) / (100 * perVisit));
    }

    private record DayShift(java.time.DayOfWeek weekday, String shift) {}

    private record Demand(LocalDate date, String shift, int registrations) {}

    private static int forecast(Map<DayShift, List<Integer>> history, LocalDate day, String shift) {
        var samples = history.getOrDefault(new DayShift(day.getDayOfWeek(), shift), List.of());
        if (samples.size() < 2) return -1;
        int total = samples.stream().mapToInt(Integer::intValue).sum();
        return total == 0 ? -1 : (int) Math.ceil((double) total / samples.size());
    }

    private static boolean canAdd(Set<LocalDate> days, LocalDate day) {
        for (int start = -6; start <= 0; start++) {
            int count = 0;
            for (int i = start; i < start + 7; i++)
                if (days.contains(day.plusDays(i)) && ++count >= 5) return false;
        }
        return true;
    }

    private static class Load {
        int am, pm;

        void add(String shift) {
            if ("AM".equals(shift)) am++;
            if ("PM".equals(shift)) pm++;
        }

        int total() {
            return am + pm;
        }

        String shift(LocalDate date, long doctor, int amDemand, int pmDemand) {
            if (am == 0 && pm > 0) return "AM";
            if (pm == 0 && am > 0) return "PM";
            if (amDemand >= 0 && pmDemand >= 0) {
                int amPressure = amDemand * (pm + 1);
                int pmPressure = pmDemand * (am + 1);
                if (amPressure != pmPressure) return amPressure > pmPressure ? "AM" : "PM";
            }
            if (am == pm) return (date.toEpochDay() + doctor) % 2 == 0 ? "AM" : "PM";
            return am < pm ? "AM" : "PM";
        }
    }

    public record Staffing(long deptId, int doctors) {}

    public List<Staffing> staffing() {
        return db.sql(
                        """
                        select dept_id, count(*) from sys_user where enabled=1 and pending_review=0
                        and role='DOCTOR' and dept_id is not null group by dept_id
                        """)
                .query((rs, row) -> new Staffing(rs.getLong(1), rs.getInt(2)))
                .list();
    }
}
