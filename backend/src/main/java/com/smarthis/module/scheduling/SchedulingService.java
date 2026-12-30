package com.smarthis.module.scheduling;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.smarthis.common.Actor;
import com.smarthis.module.patient.*;
import com.smarthis.module.resource.*;

import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class SchedulingService {
    public record Request(
            @NotEmpty List<@NotBlank String> examCodes, Map<Long, Integer> queueOverrides) {}

    public record Queue(
            @Positive long deptId, @NotNull @Min(0) @Max(10000) Integer currentQueueCount) {}

    public record Catalog(
            List<ExamItem> items,
            List<ExamDependency> dependencies,
            List<Department> departments) {}

    public record Step(
            int stepOrder,
            String examCode,
            String examName,
            long deptId,
            int floorNo,
            int queueAhead,
            int walkMinutes,
            int waitMinutes,
            int prepMinutes,
            int serviceMinutes,
            int startOffsetMin,
            int endOffsetMin,
            String reason) {}

    public record Plan(
            List<String> naiveOrder,
            List<String> optimizedOrder,
            int naiveMinutes,
            int optimizedMinutes,
            int savedMinutes,
            List<Step> steps,
            List<Step> naiveSteps) {}

    private final ExamItemMapper items;
    private final ExamDependencyMapper edges;
    private final DepartmentMapper departments;
    private final ExamOrderMapper orders;
    private final ExamSchedulePlanMapper plans;
    private final PatientProfileMapper patients;

    public SchedulingService(
            ExamItemMapper items,
            ExamDependencyMapper edges,
            DepartmentMapper departments,
            ExamOrderMapper orders,
            ExamSchedulePlanMapper plans,
            PatientProfileMapper patients) {
        this.items = items;
        this.edges = edges;
        this.departments = departments;
        this.orders = orders;
        this.plans = plans;
        this.patients = patients;
    }

    public Catalog catalog() {
        var all = snapshot();
        var active = all.departments().stream().map(d -> d.id).collect(Collectors.toSet());
        var available = all.items().stream().filter(i -> active.contains(i.deptId)).toList();
        var codes = available.stream().map(i -> i.examCode).collect(Collectors.toSet());
        return new Catalog(
                available,
                all.dependencies().stream()
                        .filter(
                                e ->
                                        codes.contains(e.beforeExamCode)
                                                && codes.contains(e.afterExamCode))
                        .toList(),
                all.departments());
    }

    private Catalog snapshot() {
        return new Catalog(
                items.selectList(new QueryWrapper<ExamItem>().eq("enabled", 1).orderByAsc("id")),
                edges.selectList(null),
                departments.selectList(
                        new QueryWrapper<Department>().eq("dept_type", "EXAM").eq("enabled", 1)));
    }

    @Transactional(rollbackFor = Exception.class)
    public Queue simulate(Queue input) {
        var dept = found(departments.selectById(input.deptId()));
        require("EXAM".equals(dept.deptType), 400, "请选择检查科室");
        changed(
                departments.update(
                        new UpdateWrapper<Department>()
                                .set("current_queue_count", input.currentQueueCount())
                                .eq("id", input.deptId())
                                .eq("dept_type", "EXAM")
                                .eq("enabled", 1)));
        return input;
    }

    public List<ExamSchedulePlan> route(long orderId) {
        var order = found(orders.selectById(orderId));
        if (Actor.is("PATIENT")) {
            require(
                    Objects.equals(found(patients.selectById(order.patientId)).userId, Actor.id()),
                    403,
                    "仅限本人");
        }
        require(
                Actor.is("ADMIN")
                        || Actor.is("PATIENT")
                        || (Actor.is("DOCTOR") && Objects.equals(order.doctorId, Actor.id())),
                403,
                "仅限本人和开单医生查看");
        return plans.selectList(
                new QueryWrapper<ExamSchedulePlan>()
                        .eq("exam_order_id", orderId)
                        .orderByAsc("step_order"));
    }

    public Plan optimize(List<String> codes, Map<Long, Integer> overrides) {
        require(
                codes != null && !codes.isEmpty() && new HashSet<>(codes).size() == codes.size(),
                400,
                "检查项目不能为空或重复");
        var catalog = snapshot();
        var rooms = catalog.departments().stream().collect(Collectors.toMap(r -> r.id, r -> r));
        if (overrides != null)
            overrides.forEach(
                    (id, count) -> {
                        require(
                                rooms.containsKey(id)
                                        && count != null
                                        && count >= 0
                                        && count <= 10000,
                                400,
                                "排队参数无效");
                        rooms.get(id).currentQueueCount = count;
                    });
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (var item : catalog.items()) {
            if (!codes.contains(item.examCode)) continue;
            require(rooms.containsKey(item.deptId), 409, "检查室暂停服务");
            nodes.put(
                    item.examCode,
                    new Node(
                            item,
                            rooms.get(item.deptId),
                            new ArrayList<>(),
                            0,
                            rooms.get(item.deptId).currentQueueCount
                                    * rooms.get(item.deptId).avgServiceMinutes,
                            rooms.get(item.deptId).currentQueueCount));
        }
        require(nodes.size() == codes.size(), 400, "存在未知或停用的检查项目");
        for (var edge : catalog.dependencies()) {
            if (nodes.containsKey(edge.beforeExamCode) && nodes.containsKey(edge.afterExamCode))
                nodes.get(edge.afterExamCode).before.add(edge);
        }
        return calculate(codes, nodes);
    }

    static Plan calculate(List<String> codes, Map<String, Node> nodes) {
        return calculate(codes, nodes, null);
    }

    static Plan calculate(List<String> codes, Map<String, Node> nodes, String current) {
        // 签到后固定当前项目，两条路线均从同一检查室出发，只优化剩余项目。
        var path = new ArrayList<Step>();
        var done = new HashSet<String>();
        if (current != null) {
            codes = new ArrayList<>(codes);
            codes.remove(current);
            codes.addFirst(current);
            path.add(nodes.get(current).next(nodes, path, false));
            done.add(current);
        }
        // 对照组按输入顺序计时，仅供比较，不作为可执行路线。
        List<Step> naive = new ArrayList<>();
        List<Step> legalInput = new ArrayList<>();
        for (var code : codes) {
            var node = nodes.get(code);
            if (legalInput != null) {
                var step = node.next(nodes, legalInput, true);
                if (step == null) legalInput = null;
                else legalInput.add(step);
            }
            naive.add(node.next(nodes, naive, false));
        }
        var best = new Search(nodes).solve(path, done);
        // 即使扩展目录后搜索预算耗尽，合法的输入顺序也可作为保底路线。
        if (legalInput != null
                && legalInput.getLast().endOffsetMin() < best.getLast().endOffsetMin())
            best = List.copyOf(legalInput);
        int baseline = naive.getLast().endOffsetMin();
        int optimized = best.getLast().endOffsetMin();
        return new Plan(
                codes,
                best.stream().map(Step::examCode).toList(),
                baseline,
                optimized,
                baseline - optimized,
                best,
                naive);
    }

    record Node(
            ExamItem item,
            Department room,
            List<ExamDependency> before,
            int readyAfter,
            int queueMinutes,
            int queueCount) {
        Step next(Map<String, Node> nodes, List<Step> path, boolean enforce) {
            int elapsed = 0, walk = 0, ready = readyAfter;
            if (!path.isEmpty()) {
                Step last = path.getLast();
                elapsed = last.endOffsetMin();
                Department previous = nodes.get(last.examCode()).room;
                walk =
                        2 * Math.abs(previous.floorNo - room.floorNo)
                                + (Math.abs(previous.zoneIndex - room.zoneIndex) + 1) / 2;
            }
            for (var edge : before) {
                var prev =
                        path.stream()
                                .filter(s -> edge.beforeExamCode.equals(s.examCode()))
                                .findFirst();
                if (prev.isEmpty() && enforce) return null;
                if (prev.isPresent())
                    ready = Math.max(ready, prev.get().endOffsetMin() + edge.minGapMinutes);
            }
            // 已在队列中的患者随时间消化，准备、最小间隔与队列可以重叠。
            int arrived = elapsed + walk + item.prepMinutes;
            int start = Math.max(Math.max(arrived, ready), queueMinutes);
            String reason =
                    before.isEmpty()
                            ? "无前置限制"
                            : "前置已满足 "
                                    + before.stream()
                                            .map(
                                                    e ->
                                                            nodes.get(e.beforeExamCode).item.name
                                                                    + (e.minGapMinutes > 0
                                                                            ? "（间隔≥"
                                                                                    + e.minGapMinutes
                                                                                    + "分钟）"
                                                                            : ""))
                                            .collect(Collectors.joining("、"));
            if (readyAfter > 0) reason += "，已完成的前置项目还需间隔 " + readyAfter + " 分钟";
            if (!enforce) reason = "按输入顺序估算，仅供对照";
            reason +=
                    "，"
                            + room.name
                            + "前方排队 "
                            + queueCount
                            + " 人，预计到达并准备后等待 "
                            + (start - arrived)
                            + " 分钟";
            return new Step(
                    path.size() + 1,
                    item.examCode,
                    item.name,
                    room.id,
                    room.floorNo,
                    queueCount,
                    walk,
                    start - arrived,
                    item.prepMinutes,
                    item.durationMinutes,
                    start,
                    start + item.durationMinutes,
                    reason);
        }
    }

    // 拓扑可选集按增量耗时贪心展开。首条路径建立上界，继续剪枝搜索以避免局部最优。
    private static class Search {
        private final Map<String, Node> nodes;
        private List<Step> best;
        private int budget = 50000;

        Search(Map<String, Node> nodes) {
            this.nodes = nodes;
            if (nodes.size() > 10) budget = Math.max(nodes.size(), 50000 / nodes.size());
        }

        List<Step> solve(List<Step> path, Set<String> done) {
            if (done.size() == nodes.size()) {
                if (best == null || path.getLast().endOffsetMin() < best.getLast().endOffsetMin())
                    best = List.copyOf(path);
                return best;
            }
            List<Step> candidates = new ArrayList<>();
            for (var node : nodes.values()) {
                if (done.contains(node.item.examCode)) continue;
                Step step = node.next(nodes, path, true);
                if (step != null) candidates.add(step);
            }
            require(!candidates.isEmpty(), 400, "医学检查依赖存在环，无法排程");
            candidates.sort(Comparator.comparingInt(Step::endOffsetMin));
            for (var step : candidates) {
                if (best != null
                        && (budget <= 0 || step.endOffsetMin() >= best.getLast().endOffsetMin()))
                    break;
                budget--;
                path.add(step);
                done.add(step.examCode());
                solve(path, done);
                done.remove(step.examCode());
                path.removeLast();
            }
            return best;
        }
    }
}
