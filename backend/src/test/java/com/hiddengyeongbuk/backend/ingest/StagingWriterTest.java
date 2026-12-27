package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.hiddengyeongbuk.backend.domain.place.ResolutionStatus;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.ingest.client.dto.AreaBasedSyncItem;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 원본이 바뀌었을 때 무엇을 지우고 무엇을 남기는지, 조회 표시를 언제 찍는지(ADR-030). */
class StagingWriterTest {

    private static final LocalDateTime FETCHED = LocalDateTime.of(2026, 12, 1, 3, 0);

    private final StagingPlaceRepository repository = mock(StagingPlaceRepository.class);
    private final StagingWriter writer = new StagingWriter(repository);

    /** 보류된 채로, 예전에 붙은 place와 받아 둔 사진, 개최 기간이 있는 행. */
    private final StagingPlace staging = StagingPlace.builder()
            .id(1L)
            .lang("ko")
            .sourceContentId("c1")
            .sourceTypeId(15)
            .showFlag(1)
            .sourceModifiedAt(LocalDateTime.of(2026, 1, 1, 0, 0))
            .resolutionStatus(ResolutionStatus.QUARANTINED)
            .quarantineReason("복수 후보")
            .resolvedPlaceId(7L)
            .detailImages("https://example.com/a.jpg")
            .imageFetchedAt(FETCHED)
            .eventStartDate(LocalDate.of(2026, 9, 1))
            .eventEndDate(LocalDate.of(2026, 9, 3))
            .introFetchedAt(FETCHED)
            .build();

    @BeforeEach
    void givenStaging() {
        given(repository.findByLangAndSourceContentId("ko", "c1")).willReturn(Optional.of(staging));
        given(repository.findById(1L)).willReturn(Optional.of(staging));
        given(repository.save(any())).willAnswer(call -> call.getArgument(0));
    }

    private StagingWriter.UpsertResult upsert(String modifiedTime) {
        return writer.upsert(
                "ko",
                "47",
                "170",
                new AreaBasedSyncItem(
                        "c1", "15", "봉화은어축제", "addr", "128.7", "36.8", null, null, "1", modifiedTime, "EV", null, null));
    }

    @Test
    void 원본이_바뀌면_판정과_사유와_조회_표시를_지우고_받아_둔_값은_남긴다() {
        StagingWriter.UpsertResult result = upsert("20260202000000");

        assertThat(result.changed()).isTrue();
        assertThat(staging.getResolutionStatus()).isEqualTo(ResolutionStatus.PENDING);
        assertThat(staging.getQuarantineReason()).isNull();
        assertThat(staging.getImageFetchedAt()).isNull();
        assertThat(staging.getIntroFetchedAt()).isNull();
        assertThat(staging.getResolvedPlaceId()).isEqualTo(7L);
        assertThat(staging.getDetailImages()).isEqualTo("https://example.com/a.jpg");
        assertThat(staging.getEventStartDate()).isEqualTo(LocalDate.of(2026, 9, 1));
    }

    @Test
    void 원본이_그대로면_판정과_조회_표시를_그대로_둔다() {
        StagingWriter.UpsertResult result = upsert("20260101000000");

        assertThat(result.changed()).isFalse();
        assertThat(staging.getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(staging.getQuarantineReason()).isEqualTo("복수 후보");
        assertThat(staging.getImageFetchedAt()).isEqualTo(FETCHED);
        assertThat(staging.getIntroFetchedAt()).isEqualTo(FETCHED);
    }

    @Test
    void 사진이_없는_응답이어도_물어봤다는_표시를_남긴다() {
        writer.applyImages(1L, List.of());

        assertThat(staging.getDetailImages()).isNull();
        assertThat(staging.getImageFetchedAt()).isAfter(FETCHED);
        assertThat(staging.getIntroFetchedAt()).isEqualTo(FETCHED);
    }

    @Test
    void 날짜가_없는_응답이어도_물어봤다는_표시를_남긴다() {
        writer.applyEventPeriod(1L, "", "0");

        assertThat(staging.getEventStartDate()).isNull();
        assertThat(staging.getEventEndDate()).isNull();
        assertThat(staging.getIntroFetchedAt()).isAfter(FETCHED);
        assertThat(staging.getImageFetchedAt()).isEqualTo(FETCHED);
    }

    @Test
    void 워터마크를_되돌려도_판정과_조회_표시는_그대로다() {
        writer.clearWatermark(1L);

        assertThat(staging.getSourceModifiedAt()).isNull();
        assertThat(staging.getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(staging.getQuarantineReason()).isEqualTo("복수 후보");
        assertThat(staging.getImageFetchedAt()).isEqualTo(FETCHED);
        assertThat(staging.getIntroFetchedAt()).isEqualTo(FETCHED);
    }
}
