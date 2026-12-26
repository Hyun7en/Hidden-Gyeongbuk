package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

import com.hiddengyeongbuk.backend.domain.place.ResolutionStatus;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.BDDMockito;
import org.mockito.Mockito;

import static org.mockito.ArgumentMatchers.anyString;

/**
 * 소스가 내린 행(showflag=0)을 판정 대상에서 빼는 규칙.
 *
 * <p>동기화 목록은 소스에서 내려간 항목도 계속 내려보낸다. 지금까지 그 표시를 읽지 않아
 * 폐업한 식당·끝난 축제를 그대로 노출하고 있었다 — 2026-08-18 실측으로 15개 지역 국문
 * 2,204건 중 581건(26.4%)이 showflag=0이었다.
 *
 * <p>여기서 빼면 MATCHED가 되지 않고, MATCHED가 아니면 {@link StalePlaceSweeper}가 그 place를
 * 근거 없는 것으로 보고 지운다. 그래서 정리 로직을 따로 두지 않는다.
 */
class ResolverTest {

    private final StagingPlaceRepository repository = Mockito.mock(StagingPlaceRepository.class);
    private final SyncLogger syncLogger = Mockito.mock(SyncLogger.class);
    // 테스트가 수집 대상 판정에 의존하지 않도록, 쓰는 타입은 모두 수집 대상이라고 둔다.
    // 수집 대상에서 빠진 타입의 제외는 ContentTypeMappingTest가 따로 본다.
    private final ContentTypeMapping contentTypes = Mockito.mock(ContentTypeMapping.class);
    private final Resolver resolver = new Resolver(repository, new IdentityGrouper(), syncLogger, contentTypes);

    ResolverTest() {
        BDDMockito.given(contentTypes.isCollectable(anyString(), Mockito.any(Integer.class)))
                .willReturn(true);
    }

    private static StagingPlace staging(String lang, String contentId, Integer showFlag, double lat, double lng) {
        StagingPlace staging = StagingPlace.builder()
                .lang(lang)
                .sourceContentId(contentId)
                .sourceTypeId(12)
                .title("안동 하회마을")
                .lat(BigDecimal.valueOf(lat))
                .lng(BigDecimal.valueOf(lng))
                .build();
        staging.setShowFlag(showFlag);
        return staging;
    }

    private List<StagingPlace> givenPending(StagingPlace... rows) {
        List<StagingPlace> pending = new ArrayList<>(List.of(rows));
        BDDMockito.given(repository.findByResolutionStatus(ResolutionStatus.PENDING)).willReturn(pending);
        return pending;
    }

    @Test
    void 이미_MATCHED인_행은_비교만_하고_바꾸거나_세지_않는다() {
        StagingPlace matchedKo = staging("ko", "1", 1, 36.5, 128.6);
        matchedKo.setResolutionStatus(ResolutionStatus.MATCHED);
        // 근처에 있지만 이름이 달라, 다시 판정하면 보류가 될 영문 행이다.
        StagingPlace matchedEn = staging("en", "8", 1, 36.5, 128.6);
        matchedEn.setTitle("Byeongsanseowon (병산서원)");
        matchedEn.setResolutionStatus(ResolutionStatus.MATCHED);
        BDDMockito.given(repository.findByResolutionStatus(ResolutionStatus.MATCHED))
                .willReturn(List.of(matchedKo, matchedEn));
        StagingPlace changedEn = staging("en", "9", 1, 36.5, 128.6);
        changedEn.setTitle("Andong Hahoe Village (안동 하회마을)");
        List<StagingPlace> pending = givenPending(changedEn);

        Resolver.Result result = resolver.resolve();

        assertThat(changedEn.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(matchedEn.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(matchedEn.getQuarantineReason()).isNull();
        assertThat(result).isEqualTo(new Resolver.Result(1, 0, 0, 1));
        BDDMockito.then(repository).should().saveAll(pending);
    }

    @Test
    void 미표출_행은_EXCLUDED가_되고_판정에서_빠진다() {
        StagingPlace hidden = staging("ko", "1", 0, 36.5, 128.6);
        givenPending(hidden);

        Resolver.Result result = resolver.resolve();

        assertThat(hidden.getResolutionStatus()).isEqualTo(ResolutionStatus.EXCLUDED);
        assertThat(result.excluded()).isEqualTo(1);
        assertThat(result.matched()).isZero();
        assertThat(result.groups()).isZero();
    }

    @Test
    void showflag가_null이면_모름이라_그대로_판정한다() {
        // 이 컬럼이 생기기 전에 수집한 행이 null이다. 미표출로 읽으면 확인도 안 한 장소를 지운다.
        StagingPlace unknown = staging("ko", "1", null, 36.5, 128.6);
        givenPending(unknown);

        Resolver.Result result = resolver.resolve();

        assertThat(unknown.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(result.excluded()).isZero();
    }

    @Test
    void 표출_행은_그대로_판정한다() {
        StagingPlace shown = staging("ko", "1", 1, 36.5, 128.6);
        givenPending(shown);

        Resolver.Result result = resolver.resolve();

        assertThat(shown.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(result.excluded()).isZero();
    }

    @Test
    void 수집_대상에서_빠진_타입은_이미_쌓인_행도_제외된다() {
        // 음식점 제외(ADR-025)처럼 설정만 고치고 재판정하면 끝나야 한다. staging 행은 지우지
        // 않으므로, 결정이 바뀌면 설정을 되돌려 재판정하는 것만으로 복구된다 — 외부 API를
        // 다시 부르지 않는다(ADR-016).
        StagingPlace dropped = staging("ko", "1", 1, 36.5, 128.6);
        dropped.setSourceTypeId(39);
        givenPending(dropped);
        BDDMockito.given(contentTypes.isCollectable("ko", 39)).willReturn(false);

        Resolver.Result result = resolver.resolve();

        assertThat(dropped.getResolutionStatus()).isEqualTo(ResolutionStatus.EXCLUDED);
        assertThat(result.excluded()).isEqualTo(1);
    }

    @Test
    void 국문이_내려가도_영문이_살아_있으면_그_장소는_남는다() {
        // "어느 한 언어에만 존재하는 장소도 버리지 않는다"(ADR-016). 언어별로 따로 판정한다.
        StagingPlace hiddenKo = staging("ko", "1", 0, 36.5, 128.6);
        StagingPlace shownEn = staging("en", "9", 1, 36.5, 128.6);
        givenPending(hiddenKo, shownEn);

        Resolver.Result result = resolver.resolve();

        assertThat(hiddenKo.getResolutionStatus()).isEqualTo(ResolutionStatus.EXCLUDED);
        assertThat(shownEn.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(result.excluded()).isEqualTo(1);
        assertThat(result.matched()).isEqualTo(1);
    }

    @Test
    void 저장이_실패하면_FAIL로_기록하고_오류를_그대로_올린다() {
        BDDMockito.given(repository.findByResolutionStatus(ResolutionStatus.PENDING))
                .willThrow(new IllegalStateException("DB 오류"));

        assertThatThrownBy(resolver::resolve).hasMessage("DB 오류");

        BDDMockito.then(syncLogger)
                .should()
                .record(
                        eq(SyncPhase.RESOLVE), isNull(), anyString(), any(), eq(SyncStatus.FAIL), anyInt(), isNull(),
                        eq("DB 오류"));
    }

    @Test
    void 같은_언어가_겹쳐_보류되는_행은_이미_MATCHED여도_보류로_바꾼다() {
        // 판정까지만 끝나고 병합되지 않은 행이다. MATCHED로 두면 다음 병합이 이 행을 쓴다.
        StagingPlace matchedKo = staging("ko", "1", 1, 36.5, 128.6);
        matchedKo.setResolutionStatus(ResolutionStatus.MATCHED);
        StagingPlace matchedEn = staging("en", "8", 1, 36.5, 128.6);
        matchedEn.setTitle("Hahoe Village (안동 하회마을)");
        matchedEn.setResolutionStatus(ResolutionStatus.MATCHED);
        BDDMockito.given(repository.findByResolutionStatus(ResolutionStatus.MATCHED))
                .willReturn(List.of(matchedKo, matchedEn));
        StagingPlace addedEn = staging("en", "9", 1, 36.5, 128.6);
        addedEn.setTitle("Andong Hahoe Village (안동 하회마을)");
        givenPending(addedEn);

        Resolver.Result result = resolver.resolve();

        assertThat(matchedKo.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(matchedEn.getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(matchedEn.getQuarantineReason()).startsWith("같은 언어 중복");
        assertThat(addedEn.getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(result).isEqualTo(new Resolver.Result(0, 2, 0, 0));
        BDDMockito.then(repository).should().saveAll(List.of(addedEn, matchedEn));
    }
}
