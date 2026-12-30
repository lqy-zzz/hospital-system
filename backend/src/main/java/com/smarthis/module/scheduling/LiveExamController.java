package com.smarthis.module.scheduling;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.resource.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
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

    @PostMapping("/queue/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(rollbackFor = Exception.class)
    public Result<?> complete(@PathVariable long id) {
        long order =
                found(
                        db.sql("select o.id " + ExamQueues.PAID + " and s.id=? for update")
                                .param(id)
                                .query(Long.class)
                                .optional()
                                .orElse(null));
        var rows =
                plans.selectList(new QueryWrapper<ExamSchedulePlan>().eq("exam_order_id", order));
        var step = found(plans.selectById(id));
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
        changed(
                db.sql(
                                "update exam_schedule_plan set"
                                    + " status='DONE',finished_at=current_timestamp where id=? and"
                                    + " status in ('PENDING','CALLED')")
                        .param(id)
                        .update());
        db.sql(
                        """
update exam_order set status='DONE' where id=? and status='SCHEDULED'
and not exists(select 1 from exam_schedule_plan where exam_order_id=? and status<>'DONE')
""")
                .params(order, order)
                .update();
        return Result.ok(true);
    }

    private int remaining(ExamSchedulePlan p, ExamDependency edge) {
        if (p.finishedAt == null || edge.minGapMinutes == 0) return 0;
        long millis =
                Duration.between(db.sql("select localtimestamp").query(LocalDateTime.class).single(), p.finishedAt.plusMinutes(edge.minGapMinutes))
                        .toMillis();
        return (int) Math.max(0, (millis + 59999) / 60000);
    }

    record Visit(long stepId, long patientId, long deptId, int serviceMinutes) {}

    record Route(
            SchedulingService.Plan plan,
            List<Department> rooms,
            int unpaid,
            List<String> fasting) {}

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
                                "select s.id as step_id,o.patient_id,s.dept_id,s.service_minutes "
                                        + ExamQueues.PAID
                                        + " order by b.paid_at,b.id,s.step_order")
                        .query(Visit.class)
                        .list();
        Set<Long> mine = new HashSet<>();
        Map<Long, Set<Long>> ahead = new HashMap<>();
        Map<Long, Integer> minutes = new HashMap<>(),
                wait = new HashMap<>(),
                count = new HashMap<>();
        for (var v : visits) {
            var people = ahead.computeIfAbsent(v.deptId(), d -> new HashSet<>());
            if (v.patientId() == patient) {
                mine.add(v.stepId());
                count.put(v.stepId(), people.size());
                wait.put(v.stepId(), minutes.getOrDefault(v.deptId(), 0));
            } else {
                people.add(v.patientId());
                minutes.merge(v.deptId(), v.serviceMinutes(), Integer::sum);
            }
        }
        if (mine.isEmpty()) return Result.ok(new Route(null, List.of(), unpaid, List.of()));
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
            require(room.enabled, 409, "检查室已暂停服务，请联系窗口核对");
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
            nodes.put(
                    item.examCode,
                    new SchedulingService.Node(
                            item, room, before, delay, wait.get(s.id), count.get(s.id)));
        }
        require(!nodes.isEmpty() && nodes.size() == mine.size(), 409, "检查状态已更新，请刷新");
        return Result.ok(
                new Route(
                        SchedulingService.calculate(new ArrayList<>(nodes.keySet()), nodes),
                        new ArrayList<>(usedRooms.values()),
                        unpaid,
                        fasting));
    }
}
