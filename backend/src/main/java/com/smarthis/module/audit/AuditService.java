package com.smarthis.module.audit;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.module.patient.PatientProfileMapper;
import com.smarthis.module.pharmacy.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class AuditService {
    public record Item(@NotNull @Positive Long drugId, @Positive int qty) {}

    public record Request(@Positive long patientId, @NotEmpty List<@NotNull @Valid Item> items) {}

    public record Hit(
            String ruleCode,
            String ruleType,
            String severity,
            List<String> drugs,
            String reason,
            String suggestion) {}

    public record Report(String status, List<Hit> hits, long elapsedMs) {}

    private final PatientProfileMapper patients;
    private final DrugMapper drugs;
    private final DrugAuditRuleMapper rules;

    public AuditService(
            PatientProfileMapper patients, DrugMapper drugs, DrugAuditRuleMapper rules) {
        this.patients = patients;
        this.drugs = drugs;
        this.rules = rules;
    }

    public Report check(long patientId, List<Item> items) {
        long start = System.nanoTime();
        var patient = patients.selectOne(PatientProfileMapper.directory().eq("id", patientId));
        require(patient != null, 404, "患者档案不存在或已归档，请重新选择患者");
        Set<String> tags =
                Arrays.stream(Objects.toString(patient.allergyTags, "").split("[,，]"))
                        .map(String::trim)
                        .collect(Collectors.toSet());
        require(items != null && !items.isEmpty(), 400, "处方不能为空");
        Map<Long, Long> amounts = new TreeMap<>();
        for (var item : items) {
            require(item.drugId() != null && item.qty() > 0, 400, "药品及数量无效");
            amounts.merge(item.drugId(), (long) item.qty(), Long::sum);
        }
        var selected =
                drugs.selectList(
                        new QueryWrapper<Drug>().eq("enabled", 1).in("id", amounts.keySet()));
        require(selected.size() == amounts.size(), 400, "药品不存在或已停用");
        List<Hit> hits = new ArrayList<>();
        for (var rule :
                rules.selectList(
                        new QueryWrapper<DrugAuditRule>().eq("enabled", 1).orderByAsc("id"))) {
            var matched = new LinkedHashSet<String>();
            for (var a : selected) {
                switch (rule.ruleType) {
                    case "ALLERGY" -> {
                        // 同时接受规则关键词和规则明确关联的药品分类，不做模糊匹配。
                        String target = Objects.requireNonNullElse(rule.targetB, rule.targetA);
                        if ((tags.contains(rule.targetA) || tags.contains(target))
                                && matches(a, target)) matched.add(a.name);
                    }
                    case "INTERACTION", "DUPLICATE" -> {
                        if (!matches(a, rule.targetA)) continue;
                        for (var b : selected) {
                            if (a == b
                                    || !matches(
                                            b,
                                            Objects.requireNonNullElse(rule.targetB, rule.targetA)))
                                continue;
                            if ("DUPLICATE".equals(rule.ruleType) && !a.category.equals(b.category))
                                continue;
                            matched.add(a.name);
                            matched.add(b.name);
                        }
                    }
                    case "OVERDOSE" -> {
                        if (matches(a, rule.targetA) && amounts.get(a.id) > a.maxSingleDose)
                            matched.add(a.name);
                    }
                    default -> throw new IllegalStateException("未识别的审方规则 " + rule.ruleCode);
                }
            }
            if (!matched.isEmpty())
                hits.add(
                        new Hit(
                                rule.ruleCode,
                                rule.ruleType,
                                rule.severity,
                                List.copyOf(matched),
                                rule.reason,
                                rule.suggestion));
        }
        boolean blocked = hits.stream().anyMatch(h -> "BLOCK".equals(h.severity()));
        return new Report(
                blocked ? "BLOCK" : hits.isEmpty() ? "PASS" : "WARN",
                hits,
                (System.nanoTime() - start) / 1_000_000);
    }

    private boolean matches(Drug drug, String target) {
        return "*".equals(target) || drug.drugCode.equals(target) || drug.category.equals(target);
    }
}
