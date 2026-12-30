package com.smarthis.module.scheduling;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.Result;
import com.smarthis.module.resource.DepartmentMapper;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/exams")
@PreAuthorize("hasRole('ADMIN')")
public class ExamAdminController {
    private final ExamItemMapper items;
    private final ExamDependencyMapper edges;
    private final SchedulingService service;
    private final DepartmentMapper rooms;
    private final JdbcClient db;

    public ExamAdminController(
            ExamItemMapper items,
            ExamDependencyMapper edges,
            SchedulingService service,
            DepartmentMapper rooms,
            JdbcClient db) {
        this.items = items;
        this.edges = edges;
        this.service = service;
        this.rooms = rooms;
        this.db = db;
    }

    public record Prerequisite(
            @NotBlank String beforeExamCode,
            @Min(0) @Max(1440) int minGapMinutes,
            @NotBlank @Size(max = 200) String reason) {}

    public record Edit(
            Long id,
            @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,31}") String examCode,
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Size(max = 32) String category,
            @Positive long deptId,
            @Min(1) @Max(480) int durationMinutes,
            @Min(0) @Max(480) int prepMinutes,
            @NotNull Boolean requiresFasting,
            @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal price,
            @NotNull Boolean enabled,
            @NotNull @Size(max = 60) List<@NotNull @Valid Prerequisite> prerequisites) {}

    @GetMapping
    public Result<?> list() {
        return Result.ok(
                new SchedulingService.Catalog(
                        items.selectList(new QueryWrapper<ExamItem>().orderByAsc("id")),
                        edges.selectList(null),
                        service.catalog().departments()));
    }

    @PostMapping
    @Transactional(rollbackFor = Exception.class)
    public Result<?> save(@Valid @RequestBody Edit input) {
        // 串行化目录变更，避免两次并发编辑各自通过校验却组合出环。
        db.sql("select id from exam_item order by id for update").query(Long.class).list();
        var room = found(rooms.selectById(input.deptId()));
        require(room.enabled && "EXAM".equals(room.deptType), 400, "请选择启用的检查室");
        var item = input.id() == null ? new ExamItem() : found(items.selectById(input.id()));
        String code = input.examCode();
        require(item.id == null || code.equals(item.examCode), 400, "已建项目不能更改编码");
        var all = items.selectList(null);
        var known = new HashSet<String>();
        for (var other : all) {
            known.add(other.examCode);
            require(
                    Objects.equals(other.id, item.id)
                            || (!other.name.equals(input.name().strip())
                                    && !other.examCode.equalsIgnoreCase(code)),
                    409,
                    "项目名称或编码已存在");
        }
        Map<String, List<String>> next = new HashMap<>();
        for (var edge : edges.selectList(null)) {
            if (!edge.afterExamCode.equals(code))
                next.computeIfAbsent(edge.beforeExamCode, k -> new ArrayList<>())
                        .add(edge.afterExamCode);
        }
        Set<String> seen = new HashSet<>();
        var queue = new ArrayDeque<String>();
        queue.add(code);
        while (!queue.isEmpty()) {
            String at = queue.remove();
            if (seen.add(at)) queue.addAll(next.getOrDefault(at, List.of()));
        }
        var used = new HashSet<String>();
        for (var p : input.prerequisites()) {
            require(!seen.contains(p.beforeExamCode()), 400, "检查依赖存在环");
            require(
                    known.contains(p.beforeExamCode()) && used.add(p.beforeExamCode()),
                    400,
                    "前置项目不存在或重复");
        }
        if (item.id != null) {
            var previous =
                    edges
                            .selectList(
                                    new QueryWrapper<ExamDependency>().eq("after_exam_code", code))
                            .stream()
                            .map(e -> new Prerequisite(e.beforeExamCode, e.minGapMinutes, e.reason))
                            .toList();
            if (!new HashSet<>(previous).equals(new HashSet<>(input.prerequisites()))
                    || item.deptId != input.deptId()
                    || item.prepMinutes != input.prepMinutes()
                    || !item.requiresFasting.equals(input.requiresFasting())) {
                require(
                        db.sql(
                                                """
select count(*) from exam_schedule_plan s join exam_order o on o.id=s.exam_order_id
where s.exam_code=? and o.status in ('PENDING_PAY','SCHEDULED')
""")
                                        .param(code)
                                        .query(Long.class)
                                        .single()
                                == 0,
                        409,
                        "尚有未完成检查单，暂不能更改地点或前置条件");
            }
        }
        item.examCode = code;
        item.name = input.name().strip();
        item.category = input.category().strip();
        item.deptId = input.deptId();
        item.durationMinutes = input.durationMinutes();
        item.prepMinutes = input.prepMinutes();
        item.requiresFasting = input.requiresFasting();
        item.price = input.price();
        item.enabled = input.enabled();
        if (item.id == null) changed(items.insert(item));
        else changed(items.updateById(item));
        edges.delete(new QueryWrapper<ExamDependency>().eq("after_exam_code", code));
        for (var p : input.prerequisites()) {
            var edge = new ExamDependency();
            edge.beforeExamCode = p.beforeExamCode();
            edge.afterExamCode = code;
            edge.reason = p.reason();
            edge.minGapMinutes = p.minGapMinutes();
            changed(edges.insert(edge));
        }
        return Result.ok(item);
    }
}
