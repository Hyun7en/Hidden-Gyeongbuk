package com.hiddengyeongbuk.backend.ingest.translate.title;

import java.net.SocketTimeoutException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

/**
 * 연속으로 실패한 배치를 원인별로 세고, 멈출 때 그 원인을 알려 준다.
 *
 * <p>원인마다 할 일이 다르다 — 한도 소진이면 한도가 풀린 다음에, 서버 과부하면 시간을 두고 다시 돌린다.
 * 2026년 9월에 503으로 멈춘 것을 "쿼터 소진 추정"이라고 남겨 원인을 잘못 짚은 적이 있다.
 */
class BatchFailures {

    /** 연속으로 이만큼 실패하면 멈춘다. 계속 두드려도 시간과 한도만 버린다. */
    private static final int MAX_CONSECUTIVE = 3;

    private final Map<String, Integer> countByReason = new LinkedHashMap<>();

    void reset() {
        countByReason.clear();
    }

    /** @return 멈춰야 하면 그 사유, 계속해도 되면 {@code null} */
    String add(RuntimeException e) {
        countByReason.merge(reasonOf(e), 1, Integer::sum);
        int consecutive = countByReason.values().stream().mapToInt(Integer::intValue).sum();
        if (consecutive < MAX_CONSECUTIVE) {
            return null;
        }
        String reasons = countByReason.size() == 1
                ? countByReason.keySet().iterator().next()
                : countByReason.entrySet().stream()
                        .map(entry -> entry.getKey() + " " + entry.getValue() + "번")
                        .collect(Collectors.joining(", "));
        return "연속 %d배치 실패 — %s".formatted(consecutive, reasons);
    }

    private static String reasonOf(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpClientErrorException.TooManyRequests) {
                return "한도 소진(429)";
            }
            if (cause instanceof HttpServerErrorException) {
                return "서버 과부하(5xx)";
            }
            if (cause instanceof SocketTimeoutException) {
                return "응답 없음(시간 초과)";
            }
        }
        return "기타 오류(로그 확인)";
    }
}
