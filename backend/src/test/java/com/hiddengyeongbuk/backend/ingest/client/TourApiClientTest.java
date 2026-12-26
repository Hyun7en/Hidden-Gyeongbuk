package com.hiddengyeongbuk.backend.ingest.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

/** 한도 소진과 인증 오류를 다른 실패와 구별하는지. 실제 API 대신 이 테스트가 띄운 서버가 답한다. */
class TourApiClientTest {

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

    private static String xml(String code, String message) {
        return """
                <OpenAPI_ServiceResponse><cmmMsgHeader><errMsg>SERVICE ERROR</errMsg>\
                <returnAuthMsg>%s</returnAuthMsg><returnReasonCode>%s</returnReasonCode></cmmMsgHeader>\
                </OpenAPI_ServiceResponse>""".formatted(message, code);
    }

    private static String json(String code) {
        return "{\"response\":{\"header\":{\"resultCode\":\"%s\",\"resultMsg\":\"M\"}}}".formatted(code);
    }

    private RuntimeException failure(int status, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        TourApiClient client = new TourApiClient(
                RestClient.builder(),
                new ObjectMapper(),
                new TourApiProperties("test-key", "http://localhost:" + server.getAddress().getPort(), "ETC", "test"));
        return catchThrowableOfType(RuntimeException.class, () -> client.fetchDetailImages("KorService2", "1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"20", "21", "22", "0022", "30", "31", "32", "33"})
    void 한도와_인증_오류는_한_번만_부르고_멈추라고_알린다(String code) {
        assertThat(failure(200, json(code))).isInstanceOf(TourApiBlockedException.class);
        assertThat(calls).hasValue(1);
    }

    @Test
    void XML로_온_한도_초과도_알아본다() {
        RuntimeException e = failure(200, xml("22", "LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR"));

        assertThat(e).isInstanceOf(TourApiBlockedException.class);
        assertThat(((TourApiException) e).resultCode()).isEqualTo("22");
        assertThat(e).hasMessageContaining("LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR");
    }

    @Test
    void 서버_오류_상태로_온_XML도_알아보고_재시도하지_않는다() {
        assertThat(failure(500, xml("30", "SERVICE_KEY_IS_NOT_REGISTERED_ERROR")))
                .isInstanceOf(TourApiBlockedException.class);
        assertThat(calls).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 429})
    void 본문을_몰라도_상태_코드로_알아본다(int status) {
        assertThat(failure(status, "Unauthorized")).isInstanceOf(TourApiBlockedException.class);
        assertThat(calls).hasValue(1);
    }

    @Test
    void 다른_오류는_멈추라고_알리지_않는다() {
        assertThat(failure(200, json("10")))
                .isInstanceOf(TourApiException.class)
                .isNotInstanceOf(TourApiBlockedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>점검 중</html>", ""})
    void 까닭을_모르는_응답도_멈추라고_알리지_않는다(String body) {
        assertThat(failure(200, body)).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"busy", "<returnReasonCode>04</returnReasonCode>"})
    void 일시적인_서버_오류는_세_번까지_부른다(String body) {
        assertThat(failure(503, body)).isNotInstanceOf(TourApiException.class);
        assertThat(calls).hasValue(3);
    }
}
