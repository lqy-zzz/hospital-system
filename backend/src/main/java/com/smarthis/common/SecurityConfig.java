package com.smarthis.common;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.*;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.web.SecurityFilterChain;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    BCryptPasswordEncoder passwords() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json, JdbcClient db)
            throws Exception {
        var authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        // 签名与有效期由资源服务器校验。账号停用、重置密码或角色变更后立即拒绝旧令牌。
        Converter<Jwt, AbstractAuthenticationToken> checked =
                jwt -> {
                    var active =
                            db.sql(
                                            "select role from sys_user where id=? and enabled=1 and"
                                                    + " credential_version=?")
                                    .param(Long.valueOf(jwt.getSubject()))
                                    .param((Number) jwt.getClaim("cv"))
                                    .query(String.class)
                                    .optional();
                    if (active.isEmpty() || !active.get().equals(jwt.getClaimAsString("role"))) {
                        throw new InvalidBearerTokenException("账号状态已变化");
                    }
                    return converter.convert(jwt);
                };
        return http.csrf(c -> c.disable())
                .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        c ->
                                c.requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/auth/login",
                                                "/api/v1/auth/register",
                                                "/api/v1/auth/signup",
                                                "/api/v1/auth/reset-password",
                                                "/api/v1/auth/patient-sms",
                                                "/api/v1/auth/patient-sms/signup",
                                                "/api/v1/auth/patient-sms/reset")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.GET, "/api/v1/auth/reset-options")
                                        .permitAll()
                                        .requestMatchers(
                                                "/swagger-ui.html",
                                                "/swagger-ui/**",
                                                "/v3/api-docs/**",
                                                "/api/v1/health")
                                        .permitAll()
                                        .requestMatchers("/api/v1/audit/**")
                                        .hasAnyRole("DOCTOR", "ADMIN")
                                        .requestMatchers("/api/v1/doctor/**")
                                        .hasRole("DOCTOR")
                                        .requestMatchers("/api/v1/admin/**", "/api/v1/demo/**")
                                        .hasRole("ADMIN")
                                        .requestMatchers(
                                                "/api/v1/auth/me",
                                                "/api/v1/departments",
                                                "/api/v1/scheduling/tech/**")
                                        .authenticated()
                                        .requestMatchers("/api/v1/**")
                                        .hasAnyRole(
                                                "PATIENT",
                                                "DOCTOR",
                                                "CASHIER",
                                                "PHARMACIST",
                                                "ADMIN")
                                        .anyRequest()
                                        .authenticated())
                .oauth2ResourceServer(
                        c ->
                                c.jwt(j -> j.jwtAuthenticationConverter(checked))
                                        .authenticationEntryPoint(
                                                (req, res, ex) -> reject(res, json, 401)))
                .exceptionHandling(
                        c ->
                                c.authenticationEntryPoint((req, res, ex) -> reject(res, json, 401))
                                        .accessDeniedHandler(
                                                (req, res, ex) -> reject(res, json, 403)))
                .build();
    }

    private static void reject(HttpServletResponse response, ObjectMapper json, int code)
            throws IOException {
        response.setStatus(code);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(
                response.getOutputStream(),
                Result.error(code, code == 401 ? "请重新登录" : "无权限", null));
    }
}
