package com.hiddengyeongbuk.backend.ingest.client;

import com.hiddengyeongbuk.backend.support.ExternalApiHttp;
import com.hiddengyeongbuk.backend.support.Retry;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 매일 수집이 끝났다는 신호를 Healthchecks.io에 보낸다(#39). 정해진 시각이 지나도 신호가 없으면 그쪽에서
 * 메일을 보내므로, 서버가 꺼져 수집이 아예 돌지 않은 날도 알 수 있다.
 *
 * <p>주소가 비어 있으면 아무것도 하지 않는다. 신호를 못 보내도 수집 결과에는 영향이 없다.
 *
 * <p><b>주소는 비밀값이다.</b> 아는 사람은 누구나 신호를 보낼 수 있다. HTTP 예외의 메시지에는 주소가
 * 섞여 있으므로 예외도, 메시지도 로그에 넘기지 않고 종류만 남긴다.
 */
@Component
public class SyncHeartbeatClient {

    private static final Logger log = LoggerFactory.getLogger(SyncHeartbeatClient.class);

    private static final int READ_TIMEOUT_MS = 5_000;
    /** 신호 하나를 놓치면 수집이 안 돈 것으로 알림이 오므로 몇 번 더 보낸다. */
    private static final int MAX_ATTEMPTS = 3;
    private static final long INITIAL_BACKOFF_MS = 1_000;

    private final RestClient restClient;
    private final String url;
    private final long initialBackoffMs;

    @Autowired
    public SyncHeartbeatClient(RestClient.Builder builder, @Value("${sync.heartbeat-url:}") String url) {
        this(builder, url, INITIAL_BACKOFF_MS);
    }

    /** 테스트가 재시도를 기다리지 않도록 대기 시간을 받는다. */
    SyncHeartbeatClient(RestClient.Builder builder, String url, long initialBackoffMs) {
        this.restClient = ExternalApiHttp.restClient(builder, READ_TIMEOUT_MS);
        this.url = url.strip();
        this.initialBackoffMs = initialBackoffMs;
    }

    /** 성공이면 받은 주소로, 실패면 그 뒤에 {@code /fail}을 붙여 보낸다. 예외를 던지지 않는다. */
    public void send(boolean succeeded) {
        if (url.isEmpty()) {
            return;
        }
        String result = succeeded ? "성공" : "실패";
        try {
            Retry.withBackoff(MAX_ATTEMPTS, initialBackoffMs, e -> true, () -> post(succeeded ? url : url + "/fail"));
            log.info("수집 {} 신호를 보냈다", result);
        } catch (RuntimeException e) {
            log.warn("수집 {} 신호를 보내지 못했다. 수집 결과에는 영향이 없다: {}", result, e.getMessage());
        }
    }

    private Void post(String target) {
        String answer;
        try {
            answer = restClient.post().uri(URI.create(target)).retrieve().body(String.class);
        } catch (RuntimeException e) {
            throw new IllegalStateException(e.getClass().getSimpleName()); // 원인을 넘기지 않는다. 주소가 들어 있다
        }
        // 없는 주소나 호출 제한도 200으로 답하고 본문으로만 구분한다.
        if (answer == null || !answer.strip().equals("OK")) {
            throw new IllegalStateException("받는 쪽이 접수하지 않음(주소가 틀렸거나 호출 제한)");
        }
        return null;
    }
}
