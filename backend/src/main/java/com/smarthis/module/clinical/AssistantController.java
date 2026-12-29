package com.smarthis.module.clinical;

import com.smarthis.common.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/ai")
@PreAuthorize("hasAnyRole('ADMIN','DOCTOR')")
public class AssistantController {
    private final SummaryWriter writer;

    public AssistantController(SummaryWriter writer) {
        this.writer = writer;
    }

    public record Interview(
            @NotBlank @Size(max = 500) String symptoms,
            @Min(0) @Max(130) Integer age,
            @Valid Measurements vitals,
            @Size(max = 255) String allergyTags) {}

    public record Triage(
            String department,
            String priority,
            List<String> risks,
            String summary,
            String source) {}

    public record Draft(
            String s, String o, String a, String p, List<String> risks, String source) {}

    private List<String> risks(Interview i) {
        var result = new ArrayList<String>();
        if (i.vitals() != null) result.addAll(i.vitals().alerts());
        result.add(
                i.allergyTags() == null || i.allergyTags().isBlank()
                        ? "过敏史未采集，请当面核对"
                        : "核对过敏史：" + i.allergyTags().trim());
        result.add("处方须经医生确认并通过前置审方");
        return result;
    }

    @PostMapping("/triage")
    public Result<Triage> triage(@Valid @RequestBody Interview i) {
        var risks = risks(i);
        boolean urgent = i.symptoms().matches("(?s).*(胸痛|胸部压迫|呼吸困难|喘不过气|意识不清|昏迷).*");
        boolean priority =
                i.vitals() != null && !i.vitals().alerts().isEmpty()
                        || i.symptoms().matches("(?s).*(高热|心悸|心慌).*");
        String department =
                urgent ? "急诊科" : i.symptoms().matches("(?s).*(心悸|心慌|血压).*") ? "心内科门诊" : "呼吸与全科门诊";
        if (urgent) risks.addFirst("请立即联系现场急诊人员评估");
        var text = writer.write(i.symptoms());
        return Result.ok(
                new Triage(
                        department,
                        urgent ? "URGENT" : priority ? "PRIORITY" : "NORMAL",
                        risks,
                        (i.age() == null ? "" : i.age() + "岁，")
                                + text.value()
                                + "。"
                                + (i.vitals() == null ? "体征待测" : i.vitals().summary()),
                        text.source()));
    }

    @PostMapping("/soap-draft")
    public Result<Draft> draft(@Valid @RequestBody Interview i) {
        var text = writer.write(i.symptoms());
        return Result.ok(
                new Draft(
                        text.value(),
                        i.vitals() == null ? "体征待测" : i.vitals().summary(),
                        "待医生问诊及查体后评估",
                        "核对过敏史、既往用药及体征，诊疗计划由医生填写。",
                        risks(i),
                        text.source()));
    }
}
