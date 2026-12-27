package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.ResolutionStatus;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.BDDMockito;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

/** 병합 기록(MERGE)에 남는 내용. 운영에서는 이 기록이 배치 결과를 볼 유일한 근거다. */
class MergerTest {

    private final StagingPlaceRepository staging = Mockito.mock(StagingPlaceRepository.class);
    private final PlaceRepository places = Mockito.mock(PlaceRepository.class);
    private final MergeWriter writer = Mockito.mock(MergeWriter.class);
    private final StalePlaceSweeper sweeper = Mockito.mock(StalePlaceSweeper.class);
    private final SyncLogger syncLogger = Mockito.mock(SyncLogger.class);

    private final Merger merger = new Merger(
            staging,
            places,
            new IdentityGrouper(),
            writer,
            sweeper,
            syncLogger,
            Mockito.mock(ApplicationEventPublisher.class));

    @BeforeEach
    void oneMatchedPlace() {
        BDDMockito.given(staging.findByResolutionStatus(ResolutionStatus.MATCHED))
                .willReturn(List.of(StagingPlace.builder().lang("ko").sourceContentId("1").build()));
        BDDMockito.given(writer.write(anyList())).willReturn(new MergeWriter.Written(true, 1, false));
    }

    @Test
    void 병합_전후_place_수를_기록한다() {
        BDDMockito.given(places.count()).willReturn(1302L, 1256L);
        BDDMockito.given(sweeper.sweep()).willReturn(new StalePlaceSweeper.Result(0, 47, 0, 0));

        merger.merge();

        ArgumentCaptor<String> breakdown = ArgumentCaptor.forClass(String.class);
        BDDMockito.then(syncLogger)
                .should()
                .record(eq(SyncPhase.MERGE), isNull(), anyString(), any(), eq(SyncStatus.SUCCESS), anyInt(), breakdown.capture(), isNull());
        assertThat(breakdown.getValue()).endsWith("placesBefore=1302, placesAfter=1256");
    }

    @Test
    void 정리를_건너뛰었으면_실패_사유를_남겨_PARTIAL이_되게_한다() {
        BDDMockito.given(sweeper.sweep()).willReturn(new StalePlaceSweeper.Result(0, 0, 0, 70));

        merger.merge();

        ArgumentCaptor<String> failMessage = ArgumentCaptor.forClass(String.class);
        BDDMockito.then(syncLogger)
                .should()
                .record(eq(SyncPhase.MERGE), any(), anyString(), any(), eq(SyncStatus.PARTIAL), anyInt(), anyString(), failMessage.capture());
        assertThat(failMessage.getValue()).contains("70건").contains("5%");
    }

    @Test
    void 모든_그룹이_실패하면_FAIL로_기록한다() {
        BDDMockito.given(writer.write(anyList())).willThrow(new IllegalStateException("저장 실패"));
        BDDMockito.given(sweeper.sweep()).willReturn(new StalePlaceSweeper.Result(0, 0, 0, 0));

        assertThat(merger.merge().status()).isEqualTo(SyncStatus.FAIL);

        thenLogged(SyncStatus.FAIL);
    }

    @Test
    void 보류는_실패로_세지_않는다() {
        BDDMockito.given(writer.write(anyList())).willReturn(new MergeWriter.Written(false, 0, true));
        BDDMockito.given(sweeper.sweep()).willReturn(new StalePlaceSweeper.Result(0, 0, 0, 0));

        merger.merge();

        thenLogged(SyncStatus.SUCCESS);
    }

    @Test
    void 병합_도중_멈추면_FAIL로_기록하고_오류를_그대로_올린다() {
        BDDMockito.given(sweeper.sweep()).willThrow(new IllegalStateException("정리 실패"));

        assertThatThrownBy(merger::merge).hasMessage("정리 실패");

        thenLogged(SyncStatus.FAIL);
    }

    private void thenLogged(SyncStatus status) {
        BDDMockito.then(syncLogger)
                .should()
                .record(eq(SyncPhase.MERGE), isNull(), anyString(), any(), eq(status), anyInt(), any(), any());
    }
}
