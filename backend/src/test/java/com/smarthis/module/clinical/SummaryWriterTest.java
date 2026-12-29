package com.smarthis.module.clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

class SummaryWriterTest {
    @Test
    void localFallbackPreservesOriginalText() {
        var writer = new SummaryWriter("", "", "demo", new ObjectMapper());
        assertThat(writer.write("咳嗽").source()).isEqualTo("本地规则");
        assertThat(writer.write("咳嗽").value()).contains("咳嗽");
    }

    @Test
    void compatibleEndpointOnlyReceivesFixedKeywordsAndFailureFallsBack() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var sent = new AtomicReference<String>();
        server.createContext(
                "/v1/chat/completions",
                exchange -> {
                    try (exchange) {
                        var request =
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        StandardCharsets.UTF_8);
                        if (sent.getAndSet(request) != null) {
                            exchange.sendResponseHeaders(503, -1);
                            return;
                        }
                        byte[] body =
                                """
                                {"choices":[{"message":{"content":"咳嗽持续多久了？"}}]}
                                """
                                        .getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                    }
                });
        server.start();
        try {
            var writer =
                    new SummaryWriter(
                            "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/",
                            "demo",
                            "demo",
                            new ObjectMapper());
            assertThat(writer.write("赵测试咳嗽两天").value()).contains("咳嗽持续多久了？");
            assertThat(sent.get()).contains("咳嗽").doesNotContain("赵测试", "两天");
            assertThat(writer.write("咳嗽").source()).isEqualTo("本地规则");
        } finally {
            server.stop(0);
        }
    }
}
