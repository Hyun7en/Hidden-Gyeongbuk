package com.hiddengyeongbuk.backend.ingest.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

/** 수집 신호. 실제 주소 대신 이 테스트가 띄운 서버가 답하고, 재시도는 1ms부터 기다린다. */
@ExtendWith(OutputCaptureExtension.class)
class SyncHeartbeatClientTest {

    private static final String SECRET = "secret-check-id";

    private final List<String> received = new CopyOnWriteArrayList<>();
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

    private void respondWith(int status, String... bodies) {
        server.createContext("/", exchange -> {
            received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            byte[] body = bodies[Math.min(received.size(), bodies.length) - 1].getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private String url() {
        return "http://localhost:" + server.getAddress().getPort() + "/" + SECRET;
    }

    private static SyncHeartbeatClient client(String url) {
        return new SyncHeartbeatClient(RestClient.builder(), url, 1);
    }

    @Test
    void 성공은_받은_주소로_실패는_fail을_붙여_보낸다(CapturedOutput output) {
        respondWith(200, "OK");

        client(url()).send(true);
        client(url()).send(false);

        assertThat(received).containsExactly("POST /" + SECRET, "POST /" + SECRET + "/fail");
        assertThat(output).doesNotContain(SECRET);
    }

    @Test
    void 주소가_비어_있으면_아무것도_보내지_않는다(CapturedOutput output) {
        client("").send(false);
        client(" ").send(true);

        assertThat(output).doesNotContain("신호");
    }

    @Test
    void 한_번_놓쳐도_다시_보낸다() {
        respondWith(200, "OK (rate limited)", "OK");

        client(url()).send(true);

        assertThat(received).hasSize(2);
    }

    @Test
    void 오류로_답하면_세_번까지_보내고_주소_없이_경고만_남긴다(CapturedOutput output) {
        respondWith(500, "error");

        client(url()).send(true);

        assertThat(received).hasSize(3);
        assertThat(output).contains("신호를 보내지 못했다").doesNotContain(SECRET);
    }

    @Test
    void 없는_주소면_200으로_답해도_접수되지_않은_것으로_본다(CapturedOutput output) {
        respondWith(200, "OK (not found)");

        client(url()).send(true);

        assertThat(output).contains("접수하지 않음").doesNotContain(SECRET);
    }

    @Test
    void 연결할_수_없거나_주소_형식이_틀려도_예외를_던지지_않고_주소를_남기지_않는다(CapturedOutput output) {
        String unreachable = url();
        server.stop(0);

        client(unreachable).send(false);
        client("https://exa mple/" + SECRET).send(false);

        assertThat(output).contains("신호를 보내지 못했다").doesNotContain(SECRET);
    }
}
