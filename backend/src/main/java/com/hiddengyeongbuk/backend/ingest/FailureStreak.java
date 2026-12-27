package com.hiddengyeongbuk.backend.ingest;

import com.hiddengyeongbuk.backend.domain.sync.DataSyncLog;
import com.hiddengyeongbuk.backend.domain.sync.DataSyncLogRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 매일 수집의 같은 단계와 언어가 며칠째 온전히 끝나지 못했는지 센다(#103). 일부 실패는 다음 날 다시
 * 시도하면 풀리므로 하루 이틀은 넘기지만, 이어지면 저절로 풀리지 않는 문제다.
 *
 * <p>{@code data_sync_log}에 {@link SyncLogger#DAILY_TARGET}으로 남긴 기록만 본다. 수동으로 돌린 것은
 * 세지 않는다.
 */
@Component
public class FailureStreak {

    private static final Logger log = LoggerFactory.getLogger(FailureStreak.class);

    /** 이만큼 이어지면 알린다. */
    static final int LIMIT_DAYS = 3;

    private final DataSyncLogRepository syncLogs;

    public FailureStreak(DataSyncLogRepository syncLogs) {
        this.syncLogs = syncLogs;
    }

    /**
     * {@code today}까지 {@link #LIMIT_DAYS}일 이상 이어진 실패가 있는지. 오늘 기록이 없는 단계와 언어는
     * 보지 않는다. 언어를 끄거나 번역 키를 뺀 뒤에도 예전 실패로 계속 알리게 되기 때문이다.
     */
    public boolean reachedLimit(LocalDate today) {
        Map<String, TreeMap<LocalDate, Boolean>> failedByDay = new LinkedHashMap<>();
        for (DataSyncLog run : syncLogs.findByTargetOrderByStartedAtDesc(SyncLogger.DAILY_TARGET)) {
            String key = run.getLang() == null ? run.getPhase().name() : run.getPhase() + " " + run.getLang();
            // 같은 날 여러 번 돌았으면 하루로 세고, 한 번이라도 됐으면 된 날이다.
            failedByDay
                    .computeIfAbsent(key, k -> new TreeMap<>())
                    .merge(run.getStartedAt().toLocalDate(), isFailure(run), Boolean::logicalAnd);
        }

        boolean reached = false;
        for (var entry : failedByDay.entrySet()) {
            if (!entry.getValue().containsKey(today)) {
                continue;
            }
            // 기록이 없는 날은 건너뛴다. 이어진 실패를 끊는 것은 된 날뿐이다.
            long days = entry.getValue().descendingMap().values().stream()
                    .takeWhile(failed -> failed)
                    .count();
            if (days >= LIMIT_DAYS) {
                log.warn("{} 단계가 {}일째 온전히 끝나지 못했다", entry.getKey(), days);
                reached = true;
            }
        }
        return reached;
    }

    /** 번역은 하루 상한 때문에 다 못 채우는 것이 정상이라, 하나도 못 채운 날만 실패로 본다. */
    private static boolean isFailure(DataSyncLog run) {
        return run.getPhase() == SyncPhase.TRANSLATE
                ? run.getStatus() == SyncStatus.FAIL
                : run.getStatus() != SyncStatus.SUCCESS;
    }
}
