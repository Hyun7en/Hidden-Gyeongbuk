package com.hiddengyeongbuk.backend.ingest;

import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import com.hiddengyeongbuk.backend.ingest.client.SyncHeartbeatClient;
import com.hiddengyeongbuk.backend.ingest.translate.Translator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 수집 파이프라인 일 1회 배치 — Collect → Resolve → Merge → Translate 순으로 돈다.
 *
 * <p>번역은 병합이 끝난 뒤 <b>빠진 것만</b> 채운다. 안 채우면 새로 들어온 장소가 영문 화면에
 * 한글로 나온다. 무료 한도가 월 50만 자라 하루 건수와 글자 수를 제한하고, 넘치는 것은 다음 날
 * 이어서 채운다. 나중에 공식 번역이 오면 Merge가 덮어쓴다.
 *
 * <p>병합까지 끝나면 성공이나 실패를 밖에 알린다({@link SyncHeartbeatClient}). 번역 실패는 알리지 않는다.
 *
 * <p>TourAPI 개발계정은 오퍼레이션별 일 1,000건 한도가 있어 초기 전체 적재가 끝나기 전까지는
 * {@code sync.enabled=false}(기본값)로 꺼둔다.
 */
@Component
@ConditionalOnProperty(prefix = "sync", name = "enabled", havingValue = "true")
public class IncrementalSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(IncrementalSyncScheduler.class);

    /** 하루에 번역할 최대 건수. 활성 언어를 모두 합친 수다. */
    static final int DAILY_TRANSLATION_LIMIT = 50;

    /** 하루에 번역으로 보낼 최대 글자 수. 월 50만 자를 31일로 나눈 16,129자보다 조금 낮다. */
    static final int DAILY_TRANSLATION_CHARACTERS = 15_000;

    private final Collector collector;
    private final Resolver resolver;
    private final Merger merger;
    private final Translator translator;
    private final SyncHeartbeatClient heartbeat;

    public IncrementalSyncScheduler(
            Collector collector,
            Resolver resolver,
            Merger merger,
            Translator translator,
            SyncHeartbeatClient heartbeat) {
        this.collector = collector;
        this.resolver = resolver;
        this.merger = merger;
        this.translator = translator;
        this.heartbeat = heartbeat;
    }

    // 시간대를 못박는다 — 서버 기본 시간대가 UTC면 새벽 3시로 적은 배치가 낮 12시에 돈다.
    @Scheduled(cron = "${sync.cron:0 0 3 * * *}", zone = "Asia/Seoul")
    public void runDailySync() {
        log.info("수집 배치 시작");
        // 예외로 끝나도 실패 신호는 나가야 한다. 신호 쪽은 예외를 던지지 않아 원래 예외를 가리지 않는다.
        boolean succeeded = false;
        try {
            succeeded = collectAndMerge();
        } finally {
            heartbeat.send(succeeded);
        }
        // 수집과 병합은 이미 커밋됐다. 번역이 실패해도 그 결과는 유효하므로 배치를 실패로 만들지 않는다.
        try {
            translator.fillMissing(DAILY_TRANSLATION_LIMIT, DAILY_TRANSLATION_CHARACTERS);
        } catch (RuntimeException e) {
            log.error("번역 단계 실패 — 다음 배치에서 다시 채운다", e);
        }
    }

    /**
     * @return FAIL로 끝난 단계가 없으면 true. PARTIAL은 못 받은 것을 다음 날 다시 시도하므로 성공으로 본다
     */
    private boolean collectAndMerge() {
        // 언어 하나가 실패해도 Collector 안에서 격리되고, 성공한 언어만으로 Resolve·Merge를
        // 진행한다 — 전체를 멈추면 정상 수집된 언어까지 방치된다(아키텍처 §5.1).
        List<Collector.Result> collected = collector.collectAll();
        collected.forEach(result -> log.info("수집 완료: {}", result));
        log.info("판정 완료: {}", resolver.resolve());
        Merger.Result merged = merger.merge();
        log.info("병합 완료: {}", merged);
        return merged.status() != SyncStatus.FAIL
                && collected.stream().noneMatch(result -> result.status() == SyncStatus.FAIL);
    }
}
