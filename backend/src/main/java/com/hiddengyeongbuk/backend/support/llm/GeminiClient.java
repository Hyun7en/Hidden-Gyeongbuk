package com.hiddengyeongbuk.backend.support.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hiddengyeongbuk.backend.support.ExternalApiHttp;
import com.hiddengyeongbuk.backend.support.Retry;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Gemini Flash generateContent REST 호출(외부 API 연동 설계서 4장).
 *
 * <p><b>쓰는 곳은 제목 localization 하나뿐이다</b>(ADR-026). 설명글·주소 번역은 Google Cloud
 * Translation이 담당하며 여기로 오지 않는다 — ADR-013이 "요약은 정보 손실"을 이유로 물린 결정이
 * 그대로 유효하다. ADR-026은 그 결정을 뒤집은 것이 아니라 <b>제목만 떼어낸 것</b>이다:
 * 제목은 평균 7.8자라 문맥이 없어 번역 API가 고유명사를 뜻으로 풀어버린다(숫골 → "Male bone").
 *
 * gemini.model 기본값은 gemini-flash-latest다 — 구글이 "현재 권장 Flash 모델"을 계속
 * 가리켜주는 별칭이라, 특정 버전을 박아두면 몇 달 뒤 또 단종/차단으로 깨지는 문제를 피한다
 * (2026-07-16 실측: gemini-2.0-flash 429 단종, gemini-2.5-flash 404 신규계정 차단, 존재하지도
 * 않는 gemini-3-flash 404를 차례로 겪은 뒤 이 별칭으로 정착). application.yml 참고.
 */
@Component
public class GeminiClient {

    /** 과부하(503)는 몇 초 만에 풀리지 않을 때가 많다. 3초, 6초, 12초를 쉬며 네 번까지 부른다. */
    private static final int MAX_ATTEMPTS = 4;
    private static final long INITIAL_BACKOFF_MS = 3_000;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final GeminiProperties properties;
    private final long initialBackoffMs;

    @Autowired
    public GeminiClient(RestClient.Builder builder, ObjectMapper objectMapper, GeminiProperties properties) {
        this(builder, objectMapper, properties, INITIAL_BACKOFF_MS);
    }

    /** 테스트가 재시도를 기다리지 않도록 대기 시간을 받는다. */
    GeminiClient(
            RestClient.Builder builder, ObjectMapper objectMapper, GeminiProperties properties, long initialBackoffMs) {
        // Gemini flash-latest는 thinking 모델이라 응답에 시간이 좀 걸릴 수 있어 여유를 둔다.
        this.restClient = ExternalApiHttp.restClient(builder, 30_000);
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.initialBackoffMs = initialBackoffMs;
    }

    public String generate(String prompt) {
        String url = properties.baseUrl() + "/models/" + properties.model() + ":generateContent?key="
                + URLEncoder.encode(properties.apiKey(), StandardCharsets.UTF_8);
        Map<String, Object> body =
                Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));

        String responseBody = Retry.withBackoff(MAX_ATTEMPTS, initialBackoffMs, GeminiClient::isTransient, () -> {
            try {
                return restClient
                        .post()
                        .uri(url)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);
            } catch (RestClientException e) {
                throw new GeminiException("Gemini API 호출 실패: " + e.getMessage(), e);
            }
        });
        return extractText(responseBody);
    }

    // 네트워크 타임아웃·5xx(예: 503 "high demand")만 재시도한다. 401/404 같은 설정 오류는 다시
    // 불러도 같고, 429(한도 초과)는 하루 20회뿐인 한도를 재시도가 더 먹는다.
    private static boolean isTransient(RuntimeException e) {
        Throwable cause = e.getCause();
        return cause instanceof ResourceAccessException || cause instanceof HttpServerErrorException;
    }

    private String extractText(String responseBody) {
        JsonNode root;
        try {
            root = objectMapper.readTree(responseBody);
        } catch (Exception e) {
            throw new GeminiException("Gemini 응답이 JSON이 아님. 원문(앞 300자): " + ExternalApiHttp.abbreviate(responseBody, 300), e);
        }
        JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
        if (textNode.isMissingNode() || textNode.asText().isBlank()) {
            throw new GeminiException(
                    "Gemini 응답에서 요약 텍스트를 찾지 못함. 원문(앞 300자): " + ExternalApiHttp.abbreviate(responseBody, 300), null);
        }
        return textNode.asText().trim();
    }
}
