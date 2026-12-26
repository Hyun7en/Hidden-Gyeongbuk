package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;

import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import com.hiddengyeongbuk.backend.ingest.client.SyncHeartbeatClient;
import com.hiddengyeongbuk.backend.ingest.translate.Translator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.BDDMockito;
import org.mockito.Mockito;

/** 매일 수집이 끝났을 때 어떤 신호를 보내는지(#39). */
class IncrementalSyncSchedulerTest {

    private final Collector collector = Mockito.mock(Collector.class);
    private final Resolver resolver = Mockito.mock(Resolver.class);
    private final Merger merger = Mockito.mock(Merger.class);
    private final Translator translator = Mockito.mock(Translator.class);
    private final SyncHeartbeatClient heartbeat = Mockito.mock(SyncHeartbeatClient.class);
    private final IncrementalSyncScheduler scheduler =
            new IncrementalSyncScheduler(collector, resolver, merger, translator, heartbeat);

    @BeforeEach
    void everythingSucceeds() {
        givenCollected(SyncStatus.SUCCESS, SyncStatus.SUCCESS);
        givenMerged(SyncStatus.SUCCESS);
    }

    private void givenCollected(SyncStatus ko, SyncStatus en) {
        BDDMockito.given(collector.collectAll())
                .willReturn(List.of(
                        new Collector.Result("ko", 1, 0, 0, 0, 0, 0, 0, 0, 0, ko),
                        new Collector.Result("en", 1, 0, 0, 0, 0, 0, 0, 0, 0, en)));
    }

    private void givenMerged(SyncStatus status) {
        BDDMockito.given(merger.merge()).willReturn(new Merger.Result(0, 0, 0, 0, 0, 0, status));
    }

    private void thenSent(boolean succeeded) {
        BDDMockito.then(heartbeat).should().send(succeeded);
        BDDMockito.then(heartbeat).shouldHaveNoMoreInteractions();
    }

    @Test
    void 모두_성공하면_성공_신호를_한_번_보낸다() {
        scheduler.runDailySync();

        thenSent(true);
    }

    @Test
    void 언어_하나가_통째로_실패하면_나머지를_마치고_실패_신호를_보낸다() {
        givenCollected(SyncStatus.SUCCESS, SyncStatus.FAIL);

        scheduler.runDailySync();

        BDDMockito.then(merger).should().merge();
        BDDMockito.then(translator).should().fillMissing(anyInt(), anyInt());
        thenSent(false);
    }

    @Test
    void 일부만_실패한_것은_성공으로_본다() {
        givenCollected(SyncStatus.PARTIAL, SyncStatus.SUCCESS);
        givenMerged(SyncStatus.PARTIAL);

        scheduler.runDailySync();

        thenSent(true);
    }

    @Test
    void 병합이_모두_실패하면_실패_신호를_보낸다() {
        givenMerged(SyncStatus.FAIL);

        scheduler.runDailySync();

        thenSent(false);
    }

    @Test
    void 예외로_멈춰도_실패_신호를_보내고_원래_예외를_그대로_올린다() {
        IllegalStateException cause = new IllegalStateException("병합 실패");
        BDDMockito.given(merger.merge()).willThrow(cause);

        assertThatThrownBy(scheduler::runDailySync).isSameAs(cause);

        thenSent(false);
    }

    @Test
    void 번역이_실패해도_성공_신호를_보낸다() {
        BDDMockito.willThrow(new IllegalStateException("번역 실패")).given(translator).fillMissing(anyInt(), anyInt());

        scheduler.runDailySync();

        thenSent(true);
    }
}
