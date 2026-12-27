package com.smarthis.common;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.smarthis.module.auth.AuthController;
import com.smarthis.module.auth.AuthService;
import com.smarthis.module.auth.SysUser;
import com.smarthis.module.doctor.DoctorController;
import com.smarthis.module.registration.Registration;

import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 仅为已授权的会话和医生队列补齐跨模块展示字段，保留原响应字段和顺序。 */
@RestControllerAdvice(assignableTypes = {AuthController.class, DoctorController.class})
public class PatientContextAdvice implements ResponseBodyAdvice<Result<?>> {
    private final JdbcClient db;

    public PatientContextAdvice(JdbcClient db) {
        this.db = db;
    }

    record UserView(@JsonUnwrapped SysUser user, Long patientId) {}

    record LoginView(String token, UserView user, Long patientId) {}

    record QueueView(
            @JsonUnwrapped Registration registration, String patientName, String allergyTags) {}

    private record PatientLabel(long id, String name, String allergyTags) {}

    @Override
    public boolean supports(
            MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) {
        if (method.getMethod() == null || method.getParameterType() != Result.class) return false;
        var name = method.getMethod().getName();
        var type = method.getContainingClass();
        return (AuthController.class.isAssignableFrom(type)
                        && (name.equals("login") || name.equals("me")))
                || (DoctorController.class.isAssignableFrom(type) && name.equals("queue"));
    }

    @Override
    public Result<?> beforeBodyWrite(
            Result<?> body,
            MethodParameter method,
            MediaType mediaType,
            Class<? extends HttpMessageConverter<?>> converter,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body == null || body.code() != 200) return body;
        Object data =
                switch (body.data()) {
                    case AuthService.Login login ->
                            new LoginView(
                                    login.token(),
                                    new UserView(login.user(), login.patientId()),
                                    login.patientId());
                    case SysUser user -> new UserView(user, profileId(user));
                    case List<?> rows
                            when !rows.isEmpty() && rows.getFirst() instanceof Registration ->
                            queue(rows.stream().map(Registration.class::cast).toList());
                    default -> body.data();
                };
        return new Result<>(body.code(), body.message(), data, body.timestamp());
    }

    private Long profileId(SysUser user) {
        if (!"PATIENT".equals(user.role)) return null;
        return db.sql("select id from patient_profile where user_id=?")
                .param(user.id)
                .query(Long.class)
                .optional()
                .orElse(null);
    }

    private List<QueueView> queue(List<Registration> rows) {
        // 复用医生服务已按医生、当日、缴费状态筛选的结果，不逐条加载完整档案。
        var ids = rows.stream().map(r -> r.patientId).distinct().toList();
        var labels =
                db
                        .sql(
                                "select id, name, allergy_tags from patient_profile where id in"
                                        + " (:ids)")
                        .param("ids", ids)
                        .query(
                                (rs, n) ->
                                        new PatientLabel(
                                                rs.getLong("id"),
                                                rs.getString("name"),
                                                rs.getString("allergy_tags")))
                        .list()
                        .stream()
                        .collect(Collectors.toMap(PatientLabel::id, Function.identity()));
        return rows.stream()
                .map(
                        r -> {
                            var label = labels.get(r.patientId);
                            return new QueueView(
                                    r,
                                    label == null ? null : label.name(),
                                    label == null ? null : label.allergyTags());
                        })
                .toList();
    }
}
