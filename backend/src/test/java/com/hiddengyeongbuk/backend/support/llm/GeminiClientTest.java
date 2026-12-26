package com.hiddengyeongbuk.backend.support.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** 재시도 규칙. 실제 API 대신 이 테스트가 띄운 서버가 답하고, 대기 시간은 1ms부터 시작한다. */
class GeminiClientTest {

    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void 과부하가_세_번_이어져도_네_번째에_성공하면_결과를_준다() {
        respondWith(503, 503, 503, 200);

        assertThat(client().generate("제목")).isEqualTo("Buseoksa");
        assertThat(calls).hasValue(4);
    }

    @Test
    void 과부하가_계속되면_네_번_만에_포기한다() {
        respondWith(503);

        assertThatThrownBy(() -> client().generate("제목")).isInstanceOf(GeminiException.class);
        assertThat(calls).hasValue(4);
    }

    @Test
    void 한도_초과는_재시도하지_않는다() {
        respondWith(429);

        assertThatThrownBy(() -> client().generate("제목")).isInstanceOf(GeminiException.class);
        assertThat(calls).hasValue(1);
    }

    /** 부를 때마다 다음 상태 코드로 답한다. 다 쓰면 마지막 코드를 되풀이한다. */
    private void respondWith(int... statuses) {
        byte[] body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Buseoksa\"}]}}]}"
                .getBytes(StandardCharsets.UTF_8);
        server.createContext("/", exchange -> {
            int status = statuses[Math.min(calls.getAndIncrement(), statuses.length - 1)];
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private GeminiClient client() {
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        return new GeminiClient(
                RestClient.builder(), new ObjectMapper(), new GeminiProperties("test-key", baseUrl, "test-model"), 1);
    }
}
