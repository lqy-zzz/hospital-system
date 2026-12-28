package com.smarthis.common;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.DeserializationFeature;

@Configuration(proxyBeanMethods = false)
class JsonInputConfig {
    @Bean
    JsonMapperBuilderCustomizer rejectFractionalIntegers() {
        // 在校验前阻止把 1.9 盒、-0.5 人或小数 ID 截断为合法整数。金额仍使用 BigDecimal。
        return builder -> builder.disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    }
}
