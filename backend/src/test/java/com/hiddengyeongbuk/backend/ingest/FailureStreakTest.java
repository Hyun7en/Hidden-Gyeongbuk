package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import com.hiddengyeongbuk.backend.domain.sync.DataSyncLog;
import com.hiddengyeongbuk.backend.domain.sync.DataSyncLogRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.BDDMockito;
import org.mockito.Mockito;

/** 매일 수집의 실패가 며칠째 이어졌는지 세는 규칙(#103). */
class FailureStreakTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);

    private final DataSyncLogRepository repository = Mockito.mock(DataSyncLogRepository.class);
    private final FailureStreak streak = new FailureStreak(repository);
    private final List<DataSyncLog> runs = new ArrayList<>();

    /** {@code daysAgo}일 전 {@code hour}시에 돈 기록 하나. */
    private void ran(SyncPhase phase, String lang, int daysAgo, int hour, SyncStatus status) {
        runs.add(DataSyncLog.builder()
                .phase(phase)
                .lang(lang)
                .startedAt(TODAY.minusDays(daysAgo).atTime(hour, 0))
                .status(status)
                .build());
    }

    /** 오늘부터 거꾸로 적은 결과. */
    private void collected(String lang, SyncStatus... newestFirst) {
        for (int i = 0; i < newestFirst.length; i++) {
            ran(SyncPhase.COLLECT, lang, i, 3, newestFirst[i]);
        }
    }

    private boolean reachedLimit() {
        BDDMockito.given(repository.findByTargetOrderByStartedAtDesc(SyncLogger.DAILY_TARGET)).willReturn(runs);
        return streak.reachedLimit(TODAY);
    }

    @Test
    void 이틀까지는_알리지_않는다() {
        collected("en", SyncStatus.PARTIAL, SyncStatus.PARTIAL, SyncStatus.SUCCESS);

        assertThat(reachedLimit()).isFalse();
    }

    @Test
    void 사흘째면_알린다() {
        collected("en", SyncStatus.PARTIAL, SyncStatus.PARTIAL, SyncStatus.PARTIAL, SyncStatus.SUCCESS);

        assertThat(reachedLimit()).isTrue();
    }

    @Test
    void 통째로_실패한_날도_함께_센다() {
        collected("en", SyncStatus.PARTIAL, SyncStatus.FAIL, SyncStatus.PARTIAL);

        assertThat(reachedLimit()).isTrue();
    }

    @Test
    void 중간에_성공한_날이_있으면_다시_센다() {
        collected("en", SyncStatus.PARTIAL, SyncStatus.PARTIAL, SyncStatus.SUCCESS, SyncStatus.PARTIAL);

        assertThat(reachedLimit()).isFalse();
    }

    @Test
    void 언어가_다르면_이어진_것으로_보지_않는다() {
        collected("ko", SyncStatus.PARTIAL, SyncStatus.SUCCESS, SyncStatus.PARTIAL);
        collected("en", SyncStatus.SUCCESS, SyncStatus.PARTIAL, SyncStatus.SUCCESS);

        assertThat(reachedLimit()).isFalse();
    }

    @Test
    void 병합도_센다() {
        for (int daysAgo = 0; daysAgo < 3; daysAgo++) {
            ran(SyncPhase.MERGE, null, daysAgo, 3, SyncStatus.PARTIAL);
        }

        assertThat(reachedLimit()).isTrue();
    }

    @Test
    void 같은_날_여러_번_돌면_하루로_센다() {
        ran(SyncPhase.COLLECT, "en", 0, 12, SyncStatus.PARTIAL);
        ran(SyncPhase.COLLECT, "en", 0, 3, SyncStatus.PARTIAL);
        ran(SyncPhase.COLLECT, "en", 1, 3, SyncStatus.PARTIAL);

        assertThat(reachedLimit()).isFalse();
    }

    @Test
    void 같은_날_한_번이라도_성공했으면_된_날이다() {
        ran(SyncPhase.COLLECT, "en", 0, 3, SyncStatus.PARTIAL);
        ran(SyncPhase.COLLECT, "en", 1, 12, SyncStatus.PARTIAL);
        ran(SyncPhase.COLLECT, "en", 1, 3, SyncStatus.SUCCESS);
        ran(SyncPhase.COLLECT, "en", 2, 3, SyncStatus.PARTIAL);

        assertThat(reachedLimit()).isFalse();
    }

    @Test
    void 돌지_않은_날은_이어진_실패를_끊지_않는다() {
        ran(SyncPhase.COLLECT, "en", 0, 3, SyncStatus.PARTIAL);
        ran(SyncPhase.COLLECT, "en", 2, 3, SyncStatus.PARTIAL);
        ran(SyncPhase.COLLECT, "en", 3, 3, SyncStatus.PARTIAL);

        assertThat(reachedLimit()).isTrue();
    }

    @Test
    void 오늘_돌지_않은_언어의_예전_실패로는_알리지_않는다() {
        ran(SyncPhase.TRANSLATE, "ja", 1, 3, SyncStatus.FAIL);
        ran(SyncPhase.TRANSLATE, "ja", 2, 3, SyncStatus.FAIL);
        ran(SyncPhase.TRANSLATE, "ja", 3, 3, SyncStatus.FAIL);

        assertThat(reachedLimit()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(SyncStatus.class)
    void 번역은_하나도_못_채운_날만_실패로_본다(SyncStatus status) {
        for (int daysAgo = 0; daysAgo < 3; daysAgo++) {
            ran(SyncPhase.TRANSLATE, "en", daysAgo, 3, status);
        }

        assertThat(reachedLimit()).isEqualTo(status == SyncStatus.FAIL);
    }
}
