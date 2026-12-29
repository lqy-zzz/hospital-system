package com.smarthis.module.clinical;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** 可选的主诉整理，仅传固定词表中的症状，不传患者自由文本、身份、过敏史及体征。 */
@Component
class SummaryWriter {
    private final String base, key, model;
    private final ObjectMapper json;
    private final HttpClient client =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    SummaryWriter(
            @Value("${AI_API_BASE:}") String base,
            @Value("${AI_API_KEY:}") String key,
            @Value("${AI_MODEL:gpt-4o-mini}") String model,
            ObjectMapper json) {
        this.base = base;
        this.key = key;
        this.model = model;
        this.json = json;
    }

    record Text(String value, String source) {}

    Text write(String symptoms) {
        var local = new Text("患者自述：" + symptoms.trim(), "本地规则");
        if (base.isBlank() || key.isBlank()) return local;
        var tags =
                List.of("胸痛", "呼吸困难", "咳嗽", "发热", "心悸", "头痛", "腹痛", "咽痛", "心慌", "高热").stream()
                        .filter(symptoms::contains)
                        .toList();
        if (tags.isEmpty()) return local;
        try {
            var url = URI.create(base.replaceAll("/+$", "") + "/chat/completions");
            if (!"https".equalsIgnoreCase(url.getScheme())
                    && !List.of("localhost", "127.0.0.1").contains(url.getHost())) return local;
            var body =
                    Map.of(
                            "model",
                            model,
                            "messages",
                            List.of(
                                    Map.of(
                                            "role",
                                            "user",
                                            "content",
                                            "仅列出与下列症状相关、需要医生追问的一个简短中文问题，不给出诊断或用药建议。"
                                                    + String.join("、", tags))));
            var request =
                    HttpRequest.newBuilder(url)
                            .timeout(Duration.ofSeconds(5))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + key)
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            json.writeValueAsString(body)))
                            .build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                var hint =
                        json.readTree(response.body())
                                .at("/choices/0/message/content")
                                .asString("")
                                .trim();
                if (!hint.isBlank() && hint.length() <= 100 && hint.endsWith("？"))
                    return new Text(local.value() + "\n建议追问（待核对）：" + hint, "本地规则与模型辅助");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            /* 不记录含鉴权信息的请求或异常 */
        }
        return local;
    }
}
