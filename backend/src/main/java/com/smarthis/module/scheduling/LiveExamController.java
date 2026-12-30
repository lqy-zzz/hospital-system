package com.smarthis.module.scheduling;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.resource.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/scheduling")
public class LiveExamController {
    private final JdbcClient db;
    private final ExamSchedulePlanMapper plans;
    private final ExamItemMapper items;
    private final ExamDependencyMapper edges;
    private final DepartmentMapper departments;

    public LiveExamController(
            JdbcClient db,
            ExamSchedulePlanMapper plans,
            ExamItemMapper items,
            ExamDependencyMapper edges,
            DepartmentMapper departments) {
        this.db = db;
        this.plans = plans;
        this.items = items;
        this.edges = edges;
        this.departments = departments;
    }

    record Line(long id, String orderNo, String examName, long deptId, LocalDateTime paidAt) {}

    @GetMapping("/queue")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<?> queue() {
        return Result.ok(
                db.sql(
                                "select s.id,o.order_no,s.exam_name,s.dept_id,b.paid_at "
                                        + ExamQueues.PAID
                                        + " order by b.paid_at,b.id,s.step_order")
                        .query(Line.class)
                        .list());
    }

    record Ticket(
            long id,
            String orderNo,
            String examName,
            String patientName,
            String status,
            LocalDateTime paidAt,
            Long technicianId,
            boolean arrived,
            boolean missed) {}

    @GetMapping("/tech/queue")
    @PreAuthorize("hasRole('TECH')")
    public Result<?> tickets() {
        return Result.ok(
                db.sql(
                                """
select s.id,o.order_no,s.exam_name,(select name from patient_profile where id=o.patient_id) as patient_name,
s.status,b.paid_at,s.technician_id,
case when s.arrived_at>=current_date then 1 else 0 end as arrived,
case when s.missed_at is not null then 1 else 0 end as missed
"""
                                        + ExamQueues.PAID
                                        + """
 and s.dept_id=(select dept_id from sys_user where id=? and enabled=1 and on_duty_status='ON_DUTY' and duty_date=current_date)
 order by case when s.status='CALLED' then 0 when s.arrived_at>=current_date then 1 else 2 end,
"""
                                        + ExamQueues.PRIORITY)
                        .param(Actor.id())
                        .query(Ticket.class)
                        .list());
    }

    record Duty(@jakarta.validation.constraints.NotNull Boolean onDuty) {}

    @GetMapping("/tech/duty")
    @PreAuthorize("hasRole('TECH')")
    public Result<?> duty() {
        return Result.ok(
                db.sql(
                                "select case when duty_date=current_date then on_duty_status else"
                                        + " 'OFF_DUTY' end from sys_user where id=?")
                        .param(Actor.id())
                        .query(String.class)
                        .single()
                        .equals("ON_DUTY"));
    }

    @PostMapping("/tech/duty")
    @PreAuthorize("hasRole('TECH')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> updateDuty(@jakarta.validation.Valid @RequestBody Duty input) {
        var room = room();
        if (input.onDuty()) ExamStaff.onDuty(db, room);
        else ExamStaff.leave(db, room, Actor.id());
        changed(
                db.sql(
                                """
update sys_user set on_duty_status=?,duty_date=current_date where id=? and enabled=1 and role='TECH'
                and exists(select 1 from department d where d.id=sys_user.dept_id and d.enabled=1
                and d.dept_type='EXAM')
""")
                        .params(input.onDuty() ? "ON_DUTY" : "OFF_DUTY", Actor.id())
                        .update());
        return Result.ok(input.onDuty());
    }

    private long room() {
        return found(
                db.sql("select dept_id from sys_user where id=? and role='TECH' and enabled=1")
                        .param(Actor.id())
                        .query(Long.class)
                        .optional()
                        .orElse(null));
    }

    record Colleague(long id, String name) {}

    @GetMapping("/tech/colleagues")
    @PreAuthorize("hasRole('TECH')")
    public Result<?> colleagues() {
        return Result.ok(
                db.sql(
                                """
select id,real_name as name from sys_user where dept_id=? and role='TECH' and enabled=1
and id<>? and on_duty_status='ON_DUTY' and duty_date=current_date order by id
""")
                        .params(room(), Actor.id())
                        .query(Colleague.class)
                        .list());
    }

    record Transfer(long targetId) {}

    @PostMapping("/tech/{id}/handover")
    @PreAuthorize("hasRole('TECH')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> transfer(@PathVariable long id, @RequestBody Transfer target) {
        long room = room();
        var staff = ExamStaff.onDuty(db, room);
        require(
                staff.contains(Actor.id())
                        && staff.contains(target.targetId())
                        && target.targetId() != Actor.id(),
                403,
                "只可交接给同室在岗同事");
        changed(
                db.sql(
                                """
update exam_schedule_plan set handover_from=?,handover_at=current_timestamp,technician_id=?
where id=? and dept_id=? and status='CALLED' and technician_id=?
""")
                        .params(Actor.id(), target.targetId(), id, room, Actor.id())
                        .update());
        return Result.ok(true);
    }

    record Report(
            @jakarta.validation.constraints.NotBlank
                    @jakarta.validation.constraints.Size(max = 2000)
                    String text) {}

    @PostMapping("/tech/{id}/call")
    @PreAuthorize("hasRole('TECH')")
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Result<?> call(@PathVariable long id) {
        return process(id, Action.CALL, null);
    }

    @PostMapping("/tech/{id}/report")
    @PreAuthorize("hasRole('TECH')")
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Result<?> report(
            @PathVariable long id, @jakarta.validation.Valid @RequestBody Report input) {
        return process(id, Action.REPORT, input.text().strip());
    }

    @PostMapping("/queue/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Result<?> complete(
            @PathVariable long id, @jakarta.validation.Valid @RequestBody Report input) {
        return process(id, Action.REPORT, input.text().strip());
    }

    @PostMapping("/steps/{id}/check-in")
    @PreAuthorize("hasRole('PATIENT')")
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Result<?> checkIn(@PathVariable long id) {
        return process(id, Action.ARRIVE, null);
    }

    @PostMapping("/steps/{id}/leave")
    @PreAuthorize("hasRole('PATIENT')")
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Result<?> leave(@PathVariable long id) {
        return process(id, Action.LEAVE, null);
    }

    @PostMapping("/tech/{id}/missed")
    @PreAuthorize("hasRole('TECH')")
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Result<?> missed(@PathVariable long id) {
        return process(id, Action.MISSED, null);
    }

    private enum Action {
        ARRIVE,
        LEAVE,
        MISSED,
        CALL,
        REPORT
    }

    private Result<?> process(long id, Action action, String text) {
        // 先按患者串行化跨挂号、跨申请单的请求，再锁就诊和检查室。READ_COMMITTED 保证等待行锁后能读取上一个请求提交的状态。
        long patient =
                found(
                        db.sql(
                                        """
select id from patient_profile where id=(select o.patient_id from exam_order o
join exam_schedule_plan s on s.exam_order_id=o.id where s.id=?) for update
""")
                                .param(id)
                                .query(Long.class)
                                .optional()
                                .orElse(null));
        var reg =
                db.sql(
                                """
select id from registration where id=(select o.reg_id from exam_order o
join exam_schedule_plan s on s.exam_order_id=o.id where s.id=?) for update
""")
                        .param(id)
                        .query(Long.class)
                        .optional();
        if (Actor.is("PATIENT")) {
            require(
                    db.sql("select id from patient_profile where id=? and user_id=? for update")
                            .params(patient, Actor.id())
                            .query(Long.class)
                            .optional()
                            .isPresent(),
                    403,
                    "仅可操作本人检查项目");
        }
        if (action != Action.LEAVE) {
            long dept =
                    found(
                            db.sql(
                                            "select id from department where id=(select dept_id"
                                                + " from exam_schedule_plan where id=?) for update")
                                    .param(id)
                                    .query(Long.class)
                                    .optional()
                                    .orElse(null));
            if (Actor.is("TECH")) {
                require(
                        ExamStaff.onDuty(db, dept).contains(Actor.id()),
                        403,
                        "请先上班打卡，仅可操作本人检查室的项目");
            } else if (action == Action.ARRIVE) {
                require(!ExamStaff.onDuty(db, dept).isEmpty(), 409, "检查室当前无人值班，请稍后签到");
            }
        }
        long order =
                found(
                        db.sql("select o.id " + ExamQueues.PAID + " and s.id=? for update")
                                .param(id)
                                .query(Long.class)
                                .optional()
                                .orElse(null));
        if (action == Action.LEAVE) {
            changed(
                    db.sql(
                                    "update exam_schedule_plan set arrived_at=null where id=? and"
                                            + " status='PENDING' and arrived_at>=current_date")
                            .param(id)
                            .update());
            return Result.ok(true);
        }
        if (action == Action.MISSED) {
            changed(
                    db.sql(
                                    """
update exam_schedule_plan set status='PENDING',arrived_at=null,missed_at=current_timestamp,
technician_id=null,called_at=null,handover_from=null,handover_at=null
where id=? and status='CALLED' and technician_id=?
""")
                            .params(id, Actor.id())
                            .update());
            return Result.ok(true);
        }
        var step = found(plans.selectById(id));
        if (action != Action.REPORT || !"CALLED".equals(step.status)) {
            require(
                    db.sql(
                                    """
select s.id from exam_order o join exam_schedule_plan s on s.exam_order_id=o.id
where o.patient_id=? and o.status='SCHEDULED' and s.id<>?
and (s.status='CALLED' or (s.status='PENDING' and s.arrived_at>=current_date)) limit 1 for update
""")
                            .params(patient, id)
                            .query(Long.class)
                            .optional()
                            .isEmpty(),
                    409,
                    "已有其他检查签到或正在检查，请先撤销签到或完成检查");
        }
        var rows =
                plans.selectList(new QueryWrapper<ExamSchedulePlan>().eq("exam_order_id", order));
        for (var edge :
                edges.selectList(
                        new QueryWrapper<ExamDependency>().eq("after_exam_code", step.examCode))) {
            for (var prev : rows)
                if (prev.examCode.equals(edge.beforeExamCode)) {
                    require(
                            "DONE".equals(prev.status) && remaining(prev, edge) == 0,
                            409,
                            "请先完成前置项目并满足间隔要求");
                }
        }
        if (action == Action.ARRIVE) {
            changed(
                    db.sql(
                                    """
update exam_schedule_plan set arrived_at=current_timestamp,missed_at=null
where id=? and status='PENDING' and (arrived_at is null or arrived_at<current_date)
""")
                            .param(id)
                            .update());
            return Result.ok(true);
        }
        if (action == Action.CALL) {
            var first =
                    db.sql(
                                    "select s.id "
                                            + ExamQueues.PAID
                                            + " and s.dept_id=? and s.status='PENDING' and "
                                            + ExamQueues.READY
                                            + " order by "
                                            + ExamQueues.PRIORITY
                                            + " limit 1")
                            .param(step.deptId)
                            .query(Long.class)
                            .optional();
            require(first.isPresent() && first.get() == id, 409, "仅可按缴费顺序叫号已签到的患者，请刷新队列");
            changed(
                    db.sql(
                                    "update exam_schedule_plan set"
                                        + " status='CALLED',technician_id=?,call_round=call_round+1,called_at=current_timestamp"
                                        + " where id=? and status='PENDING' and"
                                        + " arrived_at>=current_date")
                            .params(Actor.id(), id)
                            .update());
            return Result.ok(true);
        }
        if (Actor.is("TECH"))
            require(
                    "CALLED".equals(step.status) && Objects.equals(step.technicianId, Actor.id()),
                    409,
                    "请由叫号人员提交报告");
        changed(
                db.sql(
                                """
update exam_schedule_plan set status='DONE',finished_at=current_timestamp,technician_id=?,report_text=?
where id=? and status in ('PENDING','CALLED')
""")
                        .params(Actor.id(), text, id)
                        .update());
        db.sql(
                        """
update exam_order set status='DONE' where id=? and status='SCHEDULED'
and not exists(select 1 from exam_schedule_plan where exam_order_id=? and status<>'DONE')
""")
                .params(order, order)
                .update();
        reg.ifPresent(
                r ->
                        db.sql(
                                        """
update registration set status='RETURN_WAIT' where id=? and status='WAIT_EXAM'
and not exists(select 1 from exam_order where reg_id=? and status in ('PENDING_PAY','SCHEDULED'))
""")
                                .params(r, r)
                                .update());
        return Result.ok(true);
    }

    private int remaining(ExamSchedulePlan p, ExamDependency edge) {
        if (p.finishedAt == null || edge.minGapMinutes == 0) return 0;
        long millis =
                Duration.between(
                                db.sql("select localtimestamp").query(LocalDateTime.class).single(),
                                p.finishedAt.plusMinutes(edge.minGapMinutes))
                        .toMillis();
        return (int) Math.max(0, (millis + 59999) / 60000);
    }

    record Visit(long stepId, long patientId, long deptId, int serviceMinutes, String state) {}

    record Arrival(long id, String state, String reason) {}

    private static class Load {
        final Set<Long> people = new HashSet<>();
        int minutes;

        void add(Visit v) {
            people.add(v.patientId());
            minutes += v.serviceMinutes();
        }
    }

    record Route(
            SchedulingService.Plan plan,
            List<Department> rooms,
            int unpaid,
            List<String> fasting,
            Map<String, Arrival> arrivals) {}

    @GetMapping("/my-route")
    @PreAuthorize("hasRole('PATIENT')")
    @Transactional(readOnly = true)
    public Result<?> mine() {
        long patient =
                found(
                        db.sql("select id from patient_profile where user_id=?")
                                .param(Actor.id())
                                .query(Long.class)
                                .optional()
                                .orElse(null));
        int unpaid =
                db.sql(
                                "select count(*) from exam_order where patient_id=? and"
                                        + " status='PENDING_PAY'")
                        .param(patient)
                        .query(Integer.class)
                        .single();
        var visits =
                db.sql(
                                """
select s.id as step_id,o.patient_id,s.dept_id,s.service_minutes,
case when s.status='CALLED' then 'CALLED' when s.arrived_at>=current_date then 'READY'
when s.missed_at is not null then 'MISSED' else 'RESERVED' end as state
"""
                                        + ExamQueues.PAID
                                        + " order by case when s.status='CALLED' then 0 else 1 end,"
                                        + ExamQueues.PRIORITY)
                        .query(Visit.class)
                        .list();
        var states = new HashMap<Long, String>();
        var reserved = new HashMap<Long, Load>();
        var onsite = new HashMap<Long, Load>();
        var wait = new HashMap<Long, Integer>();
        var count = new HashMap<Long, Integer>();
        Long current = null;
        for (var v : visits) {
            boolean called = v.state().equals("CALLED");
            boolean active = called || v.state().equals("READY");
            var all = reserved.computeIfAbsent(v.deptId(), d -> new Load());
            var ready = onsite.computeIfAbsent(v.deptId(), d -> new Load());
            if (v.patientId() == patient) {
                if (active && current == null) current = v.stepId();
                states.put(v.stepId(), v.state());
                var ahead = active ? ready : all;
                count.put(v.stepId(), called ? 0 : ahead.people.size());
                wait.put(v.stepId(), called ? 0 : ahead.minutes);
            } else {
                if (!v.state().equals("MISSED")) all.add(v);
                if (active) ready.add(v);
            }
        }
        var mine = states.keySet();
        if (mine.isEmpty())
            return Result.ok(new Route(null, List.of(), unpaid, List.of(), Map.of()));
        var arrivals = new LinkedHashMap<String, Arrival>();
        var rows =
                plans.selectList(
                        new QueryWrapper<ExamSchedulePlan>()
                                .inSql(
                                        "exam_order_id",
                                        "select id from exam_order where patient_id="
                                                + patient
                                                + " and status='SCHEDULED'")
                                .orderByAsc("exam_order_id", "input_order", "id"));
        var catalog =
                items.selectList(null).stream().collect(Collectors.toMap(i -> i.examCode, i -> i));
        var rooms =
                departments
                        .selectList(new QueryWrapper<Department>().eq("dept_type", "EXAM"))
                        .stream()
                        .collect(Collectors.toMap(r -> r.id, r -> r));
        var staffed =
                new HashSet<>(
                        db.sql(
                                        """
select distinct dept_id from sys_user where role='TECH' and enabled=1
and pending_review=0 and on_duty_status='ON_DUTY' and duty_date=current_date and dept_id is not null
""")
                                .query(Long.class)
                                .list());
        var deps = edges.selectList(null);
        var nodes = new LinkedHashMap<String, SchedulingService.Node>();
        var usedRooms = new LinkedHashMap<Long, Department>();
        var fasting = new ArrayList<String>();
        // 跨单同名检查也保留每一行。依赖按原申请单分别计算。
        var names = new HashMap<Long, String>();
        var unique = new HashSet<String>();
        for (var s : rows)
            if (mine.contains(s.id))
                names.put(s.id, unique.add(s.examCode) ? s.examCode : s.examCode + "#" + s.id);
        for (var s : rows) {
            if (!mine.contains(s.id)) continue;
            var room = found(rooms.get(s.deptId));
            if (current == null) {
                require(room.enabled, 409, "检查室已暂停服务，请联系窗口核对");
                require(staffed.contains(room.id), 409, room.name + "当前无在岗医技人员，请先联系窗口，暂勿前往");
            }
            if (usedRooms.putIfAbsent(room.id, room) == null)
                room.currentQueueCount = count.get(s.id);
            var source = found(catalog.get(s.examCode));
            var item = new ExamItem();
            item.examCode = names.get(s.id);
            item.name = s.examName;
            item.deptId = s.deptId;
            item.durationMinutes = s.serviceMinutes;
            item.prepMinutes = source.prepMinutes;
            if (source.requiresFasting) fasting.add(item.name);
            var before = new ArrayList<ExamDependency>();
            int delay = 0;
            for (var edge : deps)
                if (edge.afterExamCode.equals(s.examCode)) {
                    for (var p : rows)
                        if (p.examOrderId.equals(s.examOrderId)
                                && p.examCode.equals(edge.beforeExamCode)) {
                            if ("DONE".equals(p.status))
                                delay = Math.max(delay, remaining(p, edge));
                            else {
                                var copy = new ExamDependency();
                                copy.beforeExamCode = names.get(p.id);
                                copy.minGapMinutes = edge.minGapMinutes;
                                before.add(copy);
                            }
                        }
                }
            String reason =
                    !before.isEmpty() ? "请先完成前置检查" : delay > 0 ? "还需间隔 " + delay + " 分钟" : "";
            arrivals.put(item.examCode, new Arrival(s.id, states.get(s.id), reason));
            nodes.put(
                    item.examCode,
                    new SchedulingService.Node(
                            item, room, before, delay, wait.get(s.id), count.get(s.id)));
        }
        require(!nodes.isEmpty() && nodes.size() == mine.size(), 409, "检查状态已更新，请刷新");
        return Result.ok(
                new Route(
                        SchedulingService.calculate(
                                new ArrayList<>(nodes.keySet()), nodes, names.get(current)),
                        new ArrayList<>(usedRooms.values()),
                        unpaid,
                        fasting,
                        arrivals));
    }
}
