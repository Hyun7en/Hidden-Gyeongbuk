package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import com.hiddengyeongbuk.backend.domain.region.Region;
import com.hiddengyeongbuk.backend.domain.region.RegionRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import com.hiddengyeongbuk.backend.ingest.client.TourApiBlockedException;
import com.hiddengyeongbuk.backend.ingest.client.TourApiClient;
import com.hiddengyeongbuk.backend.ingest.client.dto.AreaBasedSyncItem;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailCommonItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailImageItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailIntroItem;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.BDDMockito;
import org.mockito.InOrder;
import org.mockito.Mockito;

/**
 * 상세(detailCommon2) 실패가 <b>영구 손실이 되지 않는지</b>를 지키는 테스트.
 *
 * <p>목록 응답에 overview가 없어 장소마다 상세를 한 번 더 부르는데, upsert는 그 전에 별도
 * 트랜잭션으로 커밋된다. 워터마크를 되돌리지 않으면 다음 수집에서 unchanged로 판정돼 상세를
 * 영영 다시 부르지 않는다 — 호출 한도(오퍼레이션별 일 1,000건)에 걸리는 전량 수집에서 실제로
 * 밟게 되는 경로다.
 *
 * <p>외부 API도 DB도 쓰지 않는다. 여기서 실제 TourAPI를 부르면 검증하려는 그 한도를 테스트가
 * 갉아먹는다.
 */
class CollectorTest {

    private static final String LANG = "ko";
    private static final String SERVICE = "KorService2";
    private static final Long STAGING_ID = 42L;

    private final TourApiClient tourApiClient = Mockito.mock(TourApiClient.class);
    private final StagingWriter stagingWriter = Mockito.mock(StagingWriter.class);
    private final ContentTypeMapping contentTypes = Mockito.mock(ContentTypeMapping.class);
    private final LanguageRegistry languages = Mockito.mock(LanguageRegistry.class);
    private final RegionRepository regionRepository = Mockito.mock(RegionRepository.class);
    private final SyncLogger syncLogger = Mockito.mock(SyncLogger.class);

    private final Collector collector =
            new Collector(tourApiClient, stagingWriter, contentTypes, languages, regionRepository, syncLogger);

    private static AreaBasedSyncItem item() {
        return new AreaBasedSyncItem(
                "2465071", "32", "가경재", "경상북도 안동시 하회남촌길 69-5", "128.5175868107", "36.5376537450", null,
                null, "0", "20250922111143", "AC", "AC03", "AC030200");
    }

    /** 한 지역에 항목 하나만 있는 상황. 목록은 정상이고 상세만 흔들리게 둔다. */
    private Collector.Result collectOneItem() {
        Region region = Region.builder().ldongRegnCd("47").ldongSignguCd("170").build();
        BDDMockito.given(regionRepository.findById(1L)).willReturn(Optional.of(region));
        BDDMockito.given(languages.serviceNameOf(LANG)).willReturn(SERVICE);
        BDDMockito.given(contentTypes.isCollectable(eq(LANG), anyString())).willReturn(true);
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .willReturn(List.of(item()));
        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, true, false, true, true, 32));

        return collector.collectRegion(LANG, 1L, 100);
    }

    @Test
    void 상세_조회가_실패하면_워터마크를_지워_다음_수집에서_재시도하게_한다() {
        // 호출 한도 초과(에러코드 22)가 이 경로로 온다.
        BDDMockito.given(tourApiClient.fetchDetailCommon(anyString(), anyString()))
                .willThrow(new IllegalStateException("22 요청 제한 초과"));

        Collector.Result result = collectOneItem();

        BDDMockito.then(stagingWriter).should().clearWatermark(STAGING_ID);
        assertThat(result.detailFailed()).isEqualTo(1);
        // 목록에서 훑은 항목 수는 그대로 1이어야 한다 — detailFailed는 upserted의 부분집합이라
        // total()에 더하면 산수가 어긋난다.
        assertThat(result.upserted()).isEqualTo(1);
        assertThat(result.failed()).isZero();
    }

    @Test
    void 상세를_받았는데_설명이_없으면_워터마크를_지우지_않는다() {
        // 원본에 overview가 없는 장소(실측: 음식점 92%)다. 이걸 실패로 보면 매 수집마다
        // 무한 재시도가 되어 호출 한도를 그날 다 쓴다.
        BDDMockito.given(tourApiClient.fetchDetailCommon(anyString(), anyString()))
                .willReturn(Optional.of(new DetailCommonItem(
                        "2465071", "32", "가경재", "경상북도 안동시 하회남촌길 69-5", null, null, null, null, null)));

        Collector.Result result = collectOneItem();

        BDDMockito.then(stagingWriter).should(Mockito.never()).clearWatermark(any());
        BDDMockito.then(stagingWriter).should(Mockito.never()).applyOverview(any(), any());
        assertThat(result.detailFailed()).isZero();
    }

    @Test
    void 상세를_정상적으로_받으면_overview를_채우고_워터마크를_유지한다() {
        BDDMockito.given(tourApiClient.fetchDetailCommon(anyString(), anyString()))
                .willReturn(Optional.of(new DetailCommonItem(
                        "2465071", "32", "가경재", "경상북도 안동시 하회남촌길 69-5", "하회마을 안에 있는 고택이다.",
                        null, null, null, null)));

        Collector.Result result = collectOneItem();

        BDDMockito.then(stagingWriter).should().applyOverview(STAGING_ID, "하회마을 안에 있는 고택이다.");
        BDDMockito.then(stagingWriter).should(Mockito.never()).clearWatermark(any());
        assertThat(result.detailFailed()).isZero();
        assertThat(result.upserted()).isEqualTo(1);
    }

    @Test
    void 안_바뀐_항목은_상세를_아예_부르지_않는다() {
        // 한도를 지키는 핵심 동작이라 회귀로 묶어 둔다.
        Region region = Region.builder().ldongRegnCd("47").ldongSignguCd("170").build();
        BDDMockito.given(regionRepository.findById(1L)).willReturn(Optional.of(region));
        BDDMockito.given(languages.serviceNameOf(LANG)).willReturn(SERVICE);
        BDDMockito.given(contentTypes.isCollectable(eq(LANG), anyString())).willReturn(true);
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .willReturn(List.of(item()));
        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, false, false, true, true, 32));

        Collector.Result result = collector.collectRegion(LANG, 1L, 100);

        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailCommon(anyString(), anyString());
        assertThat(result.unchanged()).isEqualTo(1);
        assertThat(result.upserted()).isZero();
    }

    @Test
    void 소스가_내린_장소는_바뀌었어도_상세를_부르지_않는다() {
        // 미표출 항목까지 상세를 부르면 한 번 수집에 하루 한도(1,000건)를 넘는다.
        Region region = Region.builder().ldongRegnCd("47").ldongSignguCd("170").build();
        BDDMockito.given(regionRepository.findById(1L)).willReturn(Optional.of(region));
        BDDMockito.given(languages.serviceNameOf(LANG)).willReturn(SERVICE);
        BDDMockito.given(contentTypes.isCollectable(eq(LANG), anyString())).willReturn(true);
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .willReturn(List.of(item()));
        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, true, true, false, false, 32));

        Collector.Result result = collector.collectRegion(LANG, 1L, 100);

        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailCommon(anyString(), anyString());
        assertThat(result.upserted()).isEqualTo(1);
        assertThat(result.detailFailed()).isZero();
    }

    // ── 사진·축제 기간 추가 조회 ──────────────────────────────────────────────
    // 둘 다 1건당 1회라 목록(100건당 1회)과 비용 차원이 다르다. 아끼는 규칙을 회귀로 묶는다.

    /** 사진·축제 조회 경로를 타도록 준비한다. {@code sourceTypeId}가 축제인지까지 정한다. */
    private Collector.Result collectWithExtras(
            boolean hidden, boolean imageFetched, boolean introFetched, PlaceType fallback) {
        Region region = Region.builder().ldongRegnCd("47").ldongSignguCd("170").build();
        BDDMockito.given(regionRepository.findById(1L)).willReturn(Optional.of(region));
        BDDMockito.given(languages.serviceNameOf(LANG)).willReturn(SERVICE);
        BDDMockito.given(contentTypes.isCollectable(eq(LANG), anyString())).willReturn(true);
        BDDMockito.given(contentTypes.fallbackPlaceType(eq(LANG), any()))
                .willReturn(Optional.ofNullable(fallback));
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .willReturn(List.of(item()));
        // changed=false로 둔다 — 기존 행 전부가 그 상태이고, 그래도 사진은 받아야 한다.
        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, false, hidden, imageFetched, introFetched, 15));
        return collector.collectRegion(LANG, 1L, 100);
    }

    @Test
    void 안_바뀐_항목이어도_사진은_받는다() {
        // 사진·축제 기간은 나중에 추가돼 기존 행 전부가 미조회 상태다. changed만 보면 소스가
        // modifiedtime을 바꿀 때까지 영영 안 채워진다 — overview와 규칙이 다른 이유다.
        BDDMockito.given(tourApiClient.fetchDetailImages(anyString(), anyString()))
                .willReturn(List.of(new DetailImageItem("1", "http://a/1.jpg", null, "1", null)));

        Collector.Result r = collectWithExtras(false, false, true, null);

        BDDMockito.then(stagingWriter).should().applyImages(STAGING_ID, List.of("http://a/1.jpg"));
        assertThat(r.unchanged()).isEqualTo(1);
        assertThat(r.images()).isEqualTo(1);
    }

    @Test
    void 이미_물어본_사진은_다시_묻지_않는다() {
        collectWithExtras(false, true, true, null);
        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailImages(anyString(), anyString());
    }

    @Test
    void 사진이_0건이어도_물어봤다는_표시를_남긴다() {
        // 표시를 안 남기면 사진 없는 장소를 매 수집마다 영원히 다시 묻는다.
        BDDMockito.given(tourApiClient.fetchDetailImages(anyString(), anyString())).willReturn(List.of());

        Collector.Result r = collectWithExtras(false, false, true, null);

        BDDMockito.then(stagingWriter).should().applyImages(STAGING_ID, List.of());
        assertThat(r.images()).isZero();
        assertThat(r.imageFailed()).isZero();
    }

    @Test
    void 사진_조회가_실패하면_표시를_안_남겨_다음_수집이_재시도한다() {
        BDDMockito.given(tourApiClient.fetchDetailImages(anyString(), anyString()))
                .willThrow(new IllegalStateException("22 요청 제한 초과"));

        Collector.Result r = collectWithExtras(false, false, true, null);

        BDDMockito.then(stagingWriter).should(Mockito.never()).applyImages(any(), any());
        // 워터마크는 건드리지 않는다 — 지우면 overview 재조회까지 유발해 예산을 두 배로 쓴다.
        BDDMockito.then(stagingWriter).should(Mockito.never()).clearWatermark(any());
        assertThat(r.imageFailed()).isEqualTo(1);
    }

    @Test
    void 소스가_내린_장소는_사진도_기간도_묻지_않는다() {
        // showflag=0은 Resolver가 EXCLUDED로 보내 place를 만들지 않는다. 사진을 받아도 쓸 데가
        // 없으므로 호출을 아낀다(국문 기준 258건).
        collectWithExtras(true, false, false, PlaceType.EV);

        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailImages(anyString(), anyString());
        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailIntro(anyString(), anyString(), anyInt());
    }

    @Test
    void 축제가_아니면_개최_기간을_묻지_않는다() {
        // detailIntro2는 타입마다 응답이 달라 축제가 아니면 우리가 쓸 필드가 아예 없다.
        collectWithExtras(false, true, false, PlaceType.AC);
        BDDMockito.then(tourApiClient).should(Mockito.never()).fetchDetailIntro(anyString(), anyString(), anyInt());
    }

    @Test
    void 축제면_개최_기간을_받아_담는다() {
        BDDMockito.given(tourApiClient.fetchDetailIntro(anyString(), anyString(), anyInt()))
                .willReturn(Optional.of(new DetailIntroItem("1", "20260925", "20260927")));

        Collector.Result r = collectWithExtras(false, true, false, PlaceType.EV);

        BDDMockito.then(stagingWriter).should().applyEventPeriod(STAGING_ID, "20260925", "20260927");
        assertThat(r.events()).isEqualTo(1);
    }

    @Test
    void 축제인데_기간이_비어_있어도_물어봤다는_표시를_남긴다() {
        // 소스가 기간을 안 준 축제가 실재한다. 표시를 안 남기면 매번 다시 묻는다.
        BDDMockito.given(tourApiClient.fetchDetailIntro(anyString(), anyString(), anyInt()))
                .willReturn(Optional.of(new DetailIntroItem("1", null, null)));

        collectWithExtras(false, true, false, PlaceType.EV);

        BDDMockito.then(stagingWriter).should().applyEventPeriod(STAGING_ID, null, null);
    }

    // ── 자동 수집의 처리 순서 ─────────────────────────────────────────────────
    // 하루 호출 한도에 걸리면 뒤에 있는 항목이 상세를 못 받는다. 날짜가 지나면 쓸모없는 축제가
    // 먼저 받아야 한다.

    private static final String FESTIVAL = "15";
    private static final String PLACE = "12";

    private static AreaBasedSyncItem item(String contentId, String typeId) {
        return new AreaBasedSyncItem(
                contentId, typeId, contentId, "addr", "128.5", "36.5", null, null, "1", "20260922111143", null, null, null);
    }

    /** 지역 둘(앞 170, 뒤 770)을 순서대로 도는 상황. 모든 항목이 새로 바뀌었다. */
    private void givenTwoRegions() {
        BDDMockito.given(regionRepository.findByActiveTrue()).willReturn(List.of(region("170"), region("770")));
        BDDMockito.given(languages.serviceNameOf(LANG)).willReturn(SERVICE);
        BDDMockito.given(contentTypes.isCollectable(eq(LANG), anyString())).willReturn(true);
        BDDMockito.given(contentTypes.isFestival(LANG, FESTIVAL)).willReturn(true);
        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, true, false, true, true, 12));
    }

    private static Region region(String signguCd) {
        return Region.builder().id(Long.valueOf(signguCd)).ldongRegnCd("47").ldongSignguCd(signguCd).build();
    }

    private BDDMockito.BDDMyOngoingStubbing<List<AreaBasedSyncItem>> givenPage(String signguCd, int pageNo) {
        return BDDMockito.given(tourApiClient.fetchAreaBasedSyncList(
                eq(SERVICE), eq("47"), eq(signguCd), eq(pageNo), anyInt()));
    }

    /** 상세를 부른 순서. */
    private List<String> detailOrder() {
        ArgumentCaptor<String> ids = ArgumentCaptor.forClass(String.class);
        BDDMockito.then(tourApiClient).should(Mockito.atLeast(0)).fetchDetailCommon(eq(SERVICE), ids.capture());
        return ids.getAllValues();
    }

    @Test
    void 뒤쪽_지역의_축제가_앞쪽_지역의_일반_장소보다_먼저_상세를_받는다() {
        givenTwoRegions();
        givenPage("170", 1).willReturn(List.of(item("a1", PLACE), item("a2", FESTIVAL), item("a3", PLACE)));
        givenPage("770", 1).willReturn(List.of(item("b1", PLACE), item("b2", FESTIVAL), item("b3", FESTIVAL)));

        Collector.Result r = collector.collectLanguage(LANG);

        // 축제끼리, 나머지끼리의 순서는 목록 그대로다.
        assertThat(detailOrder()).containsExactly("a2", "b2", "b3", "a1", "a3", "b1");
        assertThat(r.upserted()).isEqualTo(6);
        // 순서가 섞여도 항목은 자기 지역으로 저장된다.
        BDDMockito.then(stagingWriter).should().upsert(LANG, "47", "770", item("b2", FESTIVAL));
        BDDMockito.then(stagingWriter).should().upsert(LANG, "47", "170", item("a1", PLACE));
        // 목록 호출은 지역마다 한 번 그대로다.
        BDDMockito.then(tourApiClient)
                .should(Mockito.times(2))
                .fetchAreaBasedSyncList(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    void 한_지역의_목록이_실패해도_받은_항목과_뒤쪽_지역을_처리하고_실패한_지역을_기록한다() {
        givenTwoRegions();
        List<AreaBasedSyncItem> fullPage =
                IntStream.range(0, 100).mapToObj(i -> item("a" + i, i == 99 ? FESTIVAL : PLACE)).toList();
        givenPage("170", 1).willReturn(fullPage);
        givenPage("170", 2).willThrow(new IllegalStateException("연결 실패"));
        givenPage("770", 1).willReturn(List.of(item("b1", PLACE)));

        Collector.Result r = collector.collectLanguage(LANG);

        assertThat(r.upserted()).isEqualTo(101);
        assertThat(detailOrder()).hasSize(101).startsWith("a99", "a0").endsWith("b1");
        thenLogged(SyncStatus.PARTIAL, r, "목록을 못 받은 지역 [170]: 연결 실패");
    }

    @Test
    void 항목_하나가_실패해도_나머지를_계속_처리한다() {
        givenTwoRegions();
        givenPage("170", 1).willReturn(List.of(item("a1", FESTIVAL), item("a2", PLACE)));
        givenPage("770", 1).willReturn(List.of(item("b1", PLACE)));
        BDDMockito.given(stagingWriter.upsert(LANG, "47", "170", item("a1", FESTIVAL)))
                .willThrow(new IllegalStateException("적재 실패"));

        Collector.Result r = collector.collectLanguage(LANG);

        assertThat(r.failed()).isEqualTo(1);
        assertThat(detailOrder()).containsExactly("a2", "b1");
        thenLogged(SyncStatus.PARTIAL, r, null);
    }

    // ── 실패의 기록과 중단 ────────────────────────────────────────────────────

    private static final TourApiBlockedException LIMIT =
            new TourApiBlockedException("22", "LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR", "");

    private void thenLogged(SyncStatus status, Collector.Result r, String failMessage) {
        assertThat(r.status()).isEqualTo(status);
        BDDMockito.then(syncLogger)
                .should()
                .record(
                        eq(SyncPhase.COLLECT), eq(LANG), eq("전체 지역"), any(), eq(status), eq(r.total()),
                        eq(r.breakdown()), eq(failMessage));
    }

    private String blocked() {
        return "호출 한도 소진 또는 인증 오류로 중단: " + LIMIT.getMessage();
    }

    @Test
    void 전부_성공하면_SUCCESS로_기록한다() {
        givenTwoRegions();
        givenPage("170", 1).willReturn(List.of(item("a1", PLACE)));

        thenLogged(SyncStatus.SUCCESS, collector.collectLanguage(LANG), null);
    }

    @Test
    void 모든_지역의_목록이_실패하면_FAIL로_기록한다() {
        givenTwoRegions();
        givenPage("170", 1).willThrow(new IllegalStateException("연결 실패"));
        givenPage("770", 1).willThrow(new IllegalStateException("연결 실패"));

        thenLogged(SyncStatus.FAIL, collector.collectLanguage(LANG), "목록을 못 받은 지역 [170, 770]: 연결 실패");
    }

    @Test
    void 목록에서_한도가_소진되면_다음_지역을_부르지_않는다() {
        givenTwoRegions();
        givenPage("170", 1).willThrow(LIMIT);

        Collector.Result r = collector.collectLanguage(LANG);

        BDDMockito.then(tourApiClient)
                .should(Mockito.times(1))
                .fetchAreaBasedSyncList(anyString(), anyString(), anyString(), anyInt(), anyInt());
        thenLogged(SyncStatus.FAIL, r, blocked());
    }

    @Test
    void 상세에서_한도가_소진되면_남은_항목을_건드리지_않고_그_항목은_다시_받게_한다() {
        givenTwoRegions();
        givenPage("170", 1).willReturn(List.of(item("a1", PLACE), item("a2", PLACE), item("a3", PLACE)));
        BDDMockito.given(tourApiClient.fetchDetailCommon(SERVICE, "a2")).willThrow(LIMIT);

        Collector.Result r = collector.collectLanguage(LANG);

        assertThat(detailOrder()).containsExactly("a1", "a2");
        BDDMockito.then(stagingWriter).should().clearWatermark(STAGING_ID);
        // 저장하지 않은 항목은 다음 수집에서 새로 바뀐 것으로 보인다.
        BDDMockito.then(stagingWriter).should(Mockito.never()).upsert(LANG, "47", "170", item("a3", PLACE));
        thenLogged(SyncStatus.PARTIAL, r, blocked());
    }

    @Test
    void 사진이나_축제_기간에서_한도가_소진돼도_멈춘다() {
        givenTwoRegions();
        BDDMockito.given(contentTypes.fallbackPlaceType(eq(LANG), any())).willReturn(Optional.of(PlaceType.EV));
        givenPage("170", 1).willReturn(List.of(item("a1", FESTIVAL), item("a2", FESTIVAL)));

        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, false, false, false, true, 15));
        BDDMockito.given(tourApiClient.fetchDetailImages(anyString(), anyString())).willThrow(LIMIT);
        assertThat(collector.collectLanguage(LANG).imageFailed()).isEqualTo(1);

        BDDMockito.given(stagingWriter.upsert(anyString(), anyString(), anyString(), any(AreaBasedSyncItem.class)))
                .willReturn(new StagingWriter.UpsertResult(STAGING_ID, false, false, true, false, 15));
        BDDMockito.given(tourApiClient.fetchDetailIntro(anyString(), anyString(), anyInt())).willThrow(LIMIT);
        assertThat(collector.collectLanguage(LANG).eventFailed()).isEqualTo(1);

        BDDMockito.then(stagingWriter).should(Mockito.never()).applyImages(any(), any());
        BDDMockito.then(stagingWriter).should(Mockito.never()).applyEventPeriod(any(), any(), any());
    }

    @Test
    void 한_언어가_한도에_걸려도_다음_언어는_수집한다() {
        // 한도는 언어 서비스마다 따로다.
        givenTwoRegions();
        BDDMockito.given(languages.activeCodes()).willReturn(List.of(LANG, "en"));
        BDDMockito.given(languages.serviceNameOf("en")).willReturn("EngService2");
        BDDMockito.given(contentTypes.isCollectable(eq("en"), anyString())).willReturn(true);
        givenPage("170", 1).willThrow(LIMIT);
        BDDMockito.given(tourApiClient.fetchAreaBasedSyncList("EngService2", "47", "170", 1, 100))
                .willReturn(List.of(item("e1", PLACE)));

        List<Collector.Result> results = collector.collectAll();

        assertThat(results).extracting(Collector.Result::upserted).containsExactly(0, 1);
    }

    @Test
    void 단일_지역_수집은_목록_순서대로_한_쪽씩_받아_처리한다() {
        givenTwoRegions();
        BDDMockito.given(regionRepository.findById(1L)).willReturn(Optional.of(region("170")));
        List<AreaBasedSyncItem> fullPage = IntStream.range(0, 100).mapToObj(i -> item("a" + i, PLACE)).toList();
        givenPage("170", 1).willReturn(fullPage);
        givenPage("170", 2).willReturn(List.of(item("a100", FESTIVAL)));

        collector.collectRegion(LANG, 1L, Integer.MAX_VALUE);

        assertThat(detailOrder()).hasSize(101).startsWith("a0").endsWith("a99", "a100");
        InOrder order = Mockito.inOrder(tourApiClient);
        order.verify(tourApiClient).fetchAreaBasedSyncList(SERVICE, "47", "170", 1, 100);
        order.verify(tourApiClient).fetchDetailCommon(SERVICE, "a99");
        order.verify(tourApiClient).fetchAreaBasedSyncList(SERVICE, "47", "170", 2, 100);
        order.verify(tourApiClient).fetchDetailCommon(SERVICE, "a100");
    }
}
