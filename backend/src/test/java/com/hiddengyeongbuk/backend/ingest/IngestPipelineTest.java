package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import com.hiddengyeongbuk.backend.domain.hub.Hub;
import com.hiddengyeongbuk.backend.domain.hub.HubRepository;
import com.hiddengyeongbuk.backend.domain.place.FestivalDetail;
import com.hiddengyeongbuk.backend.domain.place.FestivalDetailRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceImageRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslation;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslationRepository;
import com.hiddengyeongbuk.backend.domain.place.ResolutionStatus;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import com.hiddengyeongbuk.backend.domain.region.Region;
import com.hiddengyeongbuk.backend.domain.region.RegionRepository;
import com.hiddengyeongbuk.backend.domain.sync.DataSyncLog;
import com.hiddengyeongbuk.backend.domain.sync.DataSyncLogRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import com.hiddengyeongbuk.backend.ingest.admin.SyncStatusResponse;
import com.hiddengyeongbuk.backend.ingest.admin.SyncStatusService;
import com.hiddengyeongbuk.backend.ingest.client.SyncHeartbeatClient;
import com.hiddengyeongbuk.backend.ingest.client.TourApiClient;
import com.hiddengyeongbuk.backend.ingest.client.dto.AreaBasedSyncItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailCommonItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailIntroItem;
import com.hiddengyeongbuk.backend.ingest.translate.Translator;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.BDDMockito;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 매일 자동 수집이 하는 일(수집 → 판정 → 병합)을 H2에서 처음부터 끝까지 돌린다. 가짜로 두는 것은
 * TourAPI 응답뿐이다.
 *
 * <p>단계별 단위 테스트만으로는 "앞 단계가 남긴 상태 때문에 뒤 단계가 지우는" 사고를 못 잡는다.
 * 테스트 트랜잭션으로 감싸지 않는 것도 같은 이유다 — 항목·그룹마다 따로 커밋되는 운영과 같게 둔다.
 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    Collector.class,
    StagingWriter.class,
    Resolver.class,
    IdentityGrouper.class,
    Merger.class,
    MergeWriter.class,
    PlaceExtrasWriter.class,
    StalePlaceSweeper.class,
    SyncLogger.class,
    FailureStreak.class,
    SyncStatusService.class
})
@EnableConfigurationProperties({ContentTypeMapping.class, LanguageRegistry.class})
@TestPropertySource(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
class IngestPipelineTest {

    private static final String KO = "KorService2";
    private static final String EN = "EngService2";
    private static final String BEFORE = "20260918000000";
    private static final String AFTER = "20261226000000";

    @MockitoBean
    private TourApiClient tourApiClient;

    @MockitoBean
    private Translator translator;

    @Autowired
    private Collector collector;

    @Autowired
    private Resolver resolver;

    @Autowired
    private Merger merger;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private RegionRepository regions;

    @Autowired
    private StagingPlaceRepository staging;

    @Autowired
    private PlaceRepository places;

    @Autowired
    private PlaceTranslationRepository translations;

    @Autowired
    private PlaceImageRepository images;

    @Autowired
    private FestivalDetailRepository festivals;

    @Autowired
    private DataSyncLogRepository syncLogs;

    @Autowired
    private FailureStreak failureStreak;

    @Autowired
    private SyncStatusService syncStatus;

    @BeforeEach
    void seedRegion() {
        Hub hub = hubs.save(Hub.builder().code("PIPE").lat(BigDecimal.ONE).lng(BigDecimal.ONE).build());
        regions.save(Region.builder().ldongRegnCd("47").ldongSignguCd("170").hub(hub).build());
        BDDMockito.given(tourApiClient.fetchDetailImages(anyString(), anyString())).willReturn(List.of());
        BDDMockito.given(tourApiClient.fetchDetailCommon(anyString(), anyString())).willReturn(Optional.empty());
    }

    @AfterEach
    void cleanUp() {
        staging.deleteAll();
        translations.deleteAll();
        images.deleteAll();
        festivals.deleteAll();
        places.deleteAll();
        regions.deleteAll();
        hubs.deleteAll();
        syncLogs.deleteAll();
    }

    private static AreaBasedSyncItem item(String id, String type, String title, String showflag, String modified) {
        String category = "15".equals(type) ? "EV" : "HS";
        return new AreaBasedSyncItem(
                id, type, title, "addr", "128.5180000", "36.5390000", null, null, showflag, modified, category, null,
                null);
    }

    private void givenList(String service, AreaBasedSyncItem... items) {
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(
                        eq(service), anyString(), anyString(), anyInt(), anyInt()))
                .willReturn(List.of(items));
    }

    private void runDailySync() {
        runDailySync(Mockito.mock(SyncHeartbeatClient.class));
    }

    private void runDailySync(SyncHeartbeatClient heartbeat) {
        new IncrementalSyncScheduler(collector, resolver, merger, translator, failureStreak, heartbeat).runDailySync();
    }

    private StagingPlace row(String lang, String contentId) {
        return staging.findByLangAndSourceContentId(lang, contentId).orElseThrow();
    }

    /** 국문 두 곳(하회마을·병산서원)이 서로 가깝고, 영문은 하회마을에만 있다. */
    private void givenTwoPlacesOneWithEnglish() {
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE), item("k2", "12", "병산서원", "1", BEFORE));
        givenList(EN, item("e1", "76", "Hahoe Village (하회마을)", "1", BEFORE));
        runDailySync();
        assertThat(places.count()).isEqualTo(2);
        assertThat(translations.count()).isEqualTo(3);
    }

    @Test
    void 외부_API가_전부_실패하면_FAIL이_쌓이고_다시_되면_0으로_돌아온다() {
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(
                        anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .willThrow(new IllegalStateException("연결 실패"));
        runDailySync();
        runDailySync();

        assertThat(collectStatus("ko").lastStatus()).isEqualTo(SyncStatus.FAIL);
        assertThat(collectStatus("ko").consecutiveFailures()).isEqualTo(2);
        assertThat(collectStatus("en").consecutiveFailures()).isEqualTo(2);

        BDDMockito.reset(tourApiClient);
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE));
        runDailySync();

        assertThat(collectStatus("ko").lastStatus()).isEqualTo(SyncStatus.SUCCESS);
        assertThat(collectStatus("ko").consecutiveFailures()).isZero();
    }

    private SyncStatusResponse.PhaseStatus collectStatus(String lang) {
        return syncStatus.status().phases().stream()
                .filter(p -> p.phase() == SyncPhase.COLLECT && lang.equals(p.lang()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void 영문만_바뀌고_근처_다른_국문이_함께_바뀌어도_공식_영문이_남는다() {
        givenTwoPlacesOneWithEnglish();
        Long placeId = row("en", "e1").getResolvedPlaceId();

        // 짝인 k1은 그대로라 MATCHED로 남고, 바뀐 e1과 k2만 다시 판정된다.
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE), item("k2", "12", "병산서원", "1", AFTER));
        givenList(EN, item("e1", "76", "Hahoe Folk Village (하회마을)", "1", AFTER));
        runDailySync();

        assertThat(row("en", "e1").getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(row("en", "e1").getResolvedPlaceId()).isEqualTo(placeId);
        PlaceTranslation english = translations.findByPlaceIdAndLang(placeId, "en").orElseThrow();
        assertThat(english.getSource()).isEqualTo(TranslationSource.OFFICIAL);
        assertThat(english.getTitle()).isEqualTo("Hahoe Folk Village (하회마을)");
        assertThat(places.count()).isEqualTo(2);
    }

    @Test
    void 수집이_전부_실패해도_아무것도_지워지지_않는다() {
        givenTwoPlacesOneWithEnglish();

        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(
                        anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .willThrow(new IllegalStateException("22 요청 제한 초과"));
        runDailySync();

        assertThat(places.count()).isEqualTo(2);
        assertThat(translations.count()).isEqualTo(3);
    }

    @Test
    void 번역이_실패해도_수집과_병합_결과는_그대로_남는다() {
        BDDMockito.willThrow(new IllegalStateException("번역 실패")).given(translator).fillMissing(anyInt(), anyInt());

        givenTwoPlacesOneWithEnglish();

        BDDMockito.then(translator).should().fillMissing(50, 15_000);
        assertThat(row("ko", "k2").getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
    }

    /** 어제와 그제의 매일 수집이 이 상태로 끝난 것으로 둔다. */
    private void givenPastTwoDays(String target, SyncStatus status) {
        for (int daysAgo = 1; daysAgo <= 2; daysAgo++) {
            syncLogs.save(DataSyncLog.builder()
                    .phase(SyncPhase.COLLECT)
                    .lang("en")
                    .target(target)
                    .startedAt(LocalDateTime.now().minusDays(daysAgo))
                    .status(status)
                    .build());
        }
    }

    /** 오늘 영문 목록에서 상세 하나를 못 받아 일부 실패로 끝난다. */
    private SyncHeartbeatClient runPartlyFailingToday() {
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE));
        givenList(EN, item("e1", "76", "Hahoe Village (하회마을)", "1", BEFORE), item("e2", "76", null, "1", BEFORE));
        BDDMockito.given(tourApiClient.fetchDetailCommon(EN, "e1")).willThrow(new IllegalStateException("timeout"));
        SyncHeartbeatClient heartbeat = Mockito.mock(SyncHeartbeatClient.class);
        runDailySync(heartbeat);
        assertThat(syncLogs.findByTargetOrderByStartedAtDesc(SyncLogger.DAILY_TARGET))
                .filteredOn(run -> "en".equals(run.getLang()))
                .first()
                .extracting(DataSyncLog::getStatus)
                .isEqualTo(SyncStatus.PARTIAL);
        return heartbeat;
    }

    @Test
    void 일부_실패가_오늘로_사흘째면_실패_신호를_보낸다() {
        givenPastTwoDays(SyncLogger.DAILY_TARGET, SyncStatus.PARTIAL);

        BDDMockito.then(runPartlyFailingToday()).should().send(false);
    }

    @Test
    void 수동으로_돌린_수집의_실패는_이어진_날에_넣지_않는다() {
        givenPastTwoDays("전체 지역", SyncStatus.PARTIAL);
        givenPastTwoDays("region=1", SyncStatus.FAIL);

        BDDMockito.then(runPartlyFailingToday()).should().send(true);
    }

    @Test
    void 수동으로_돌리면_매일_수집과_다른_이름으로_남는다() {
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE));
        givenList(EN);

        collector.collectAll();
        resolver.resolve();
        merger.merge();
        assertThat(syncLogs.findByTargetOrderByStartedAtDesc(SyncLogger.DAILY_TARGET)).isEmpty();

        runDailySync();
        assertThat(syncLogs.findByTargetOrderByStartedAtDesc(SyncLogger.DAILY_TARGET))
                .extracting(DataSyncLog::getPhase)
                .containsExactlyInAnyOrder(SyncPhase.COLLECT, SyncPhase.COLLECT, SyncPhase.MERGE);
    }

    @Test
    void 목록이_비어_와도_아무것도_지워지지_않는다() {
        givenTwoPlacesOneWithEnglish();

        givenList(KO);
        givenList(EN);
        runDailySync();

        assertThat(places.count()).isEqualTo(2);
        assertThat(translations.count()).isEqualTo(3);
    }

    @Test
    void 상세를_못_받은_채_내려간_장소가_다시_표출되면_그때_상세를_받는다() {
        // 내려가 있는 동안 modifiedtime이 저장되므로, 다시 표출될 때 그 값이 그대로면
        // "안 바뀐 항목"으로 보여 설명도 못 받고 판정에서도 영영 빠진다.
        givenList(EN);
        givenList(KO, item("k1", "12", "하회마을", "0", BEFORE));
        runDailySync();
        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailCommon(anyString(), anyString());
        assertThat(row("ko", "k1").getResolutionStatus()).isEqualTo(ResolutionStatus.EXCLUDED);

        BDDMockito.given(tourApiClient.fetchDetailCommon(KO, "k1"))
                .willReturn(Optional.of(new DetailCommonItem(
                        "k1", "12", "하회마을", "addr", "강이 마을을 감싸고 돈다.", null, null, null, null)));
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE));
        runDailySync();

        StagingPlace shown = row("ko", "k1");
        assertThat(shown.getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(translations.findByPlaceIdAndLang(shown.getResolvedPlaceId(), "ko").orElseThrow().getOverview())
                .isEqualTo("강이 마을을 감싸고 돈다.");

        // 한 번 받았으면 그다음 수집에서는 다시 부르지 않는다.
        runDailySync();
        BDDMockito.then(tourApiClient).should(Mockito.times(1)).fetchDetailCommon(anyString(), anyString());
    }

    @Test
    void 축제_날짜는_소스가_준_값_그대로_저장하고_소스가_바꾸면_따라_바뀐다() {
        givenList(EN);
        givenList(KO, item("f1", "15", "곶감축제", "1", BEFORE));
        BDDMockito.given(tourApiClient.fetchDetailIntro(KO, "f1", 15))
                .willReturn(Optional.of(new DetailIntroItem("f1", "20260123", "20260125")));
        runDailySync();

        givenList(KO, item("f1", "15", "곶감축제", "1", AFTER));
        BDDMockito.given(tourApiClient.fetchDetailIntro(KO, "f1", 15))
                .willReturn(Optional.of(new DetailIntroItem("f1", "20270122", "20270124")));
        runDailySync();

        FestivalDetail festival =
                festivals.findById(row("ko", "f1").getResolvedPlaceId()).orElseThrow();
        assertThat(festival.getStartDate()).isEqualTo(LocalDate.of(2027, 1, 22));
        assertThat(festival.getEndDate()).isEqualTo(LocalDate.of(2027, 1, 24));
    }

    @Test
    void 같은_장소에_영문이_하나_더_들어와도_장소와_원래_공식_영문이_남는다() {
        givenTwoPlacesOneWithEnglish();
        Long placeId = row("en", "e1").getResolvedPlaceId();

        givenList(
                EN,
                item("e1", "76", "Hahoe Village (하회마을)", "1", BEFORE),
                item("e2", "76", "Hahoe Folk Village (하회마을)", "1", AFTER));
        runDailySync();

        assertThat(row("en", "e1").getResolutionStatus()).isEqualTo(ResolutionStatus.MATCHED);
        assertThat(row("en", "e2").getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(row("en", "e2").getResolvedPlaceId()).isNull();
        PlaceTranslation english = translations.findByPlaceIdAndLang(placeId, "en").orElseThrow();
        assertThat(english.getSource()).isEqualTo(TranslationSource.OFFICIAL);
        assertThat(english.getTitle()).isEqualTo("Hahoe Village (하회마을)");
        assertThat(places.count()).isEqualTo(2);
        assertThat(translations.count()).isEqualTo(3);

        // 원래 영문이 나중에 바뀌어 다시 판정돼도 그 행이 자리를 지킨다.
        givenList(
                EN,
                item("e1", "76", "Hahoe Village, Andong (하회마을)", "1", AFTER),
                item("e2", "76", "Hahoe Folk Village (하회마을)", "1", "20261227000000"));
        runDailySync();

        assertThat(row("en", "e2").getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(translations.findByPlaceIdAndLang(placeId, "en").orElseThrow().getTitle())
                .isEqualTo("Hahoe Village, Andong (하회마을)");
    }

    @Test
    void 처음부터_영문_둘이_겹쳐_들어오면_둘_다_보류하고_국문_장소는_만든다() {
        givenList(KO, item("k1", "12", "하회마을", "1", BEFORE));
        givenList(
                EN,
                item("e1", "76", "Hahoe Village (하회마을)", "1", BEFORE),
                item("e2", "76", "Hahoe Folk Village (하회마을)", "1", BEFORE));
        runDailySync();

        assertThat(row("en", "e1").getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        assertThat(row("en", "e2").getResolutionStatus()).isEqualTo(ResolutionStatus.QUARANTINED);
        Long placeId = row("ko", "k1").getResolvedPlaceId();
        assertThat(places.findById(placeId)).isPresent();
        assertThat(translations.findByPlaceIdAndLang(placeId, "ko")).isPresent();
        assertThat(translations.findByPlaceIdAndLang(placeId, "en")).isEmpty();
    }
}
