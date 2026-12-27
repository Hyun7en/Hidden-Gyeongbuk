package com.hiddengyeongbuk.backend.ingest.translate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslation;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslationRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import com.hiddengyeongbuk.backend.ingest.SyncLogger;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import com.hiddengyeongbuk.backend.support.PlaceDataChangedEvent;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.BDDMockito;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 백필 루프의 중단 조건.
 *
 * <p>2026-08-17에 일일 할당량이 소진된 뒤에도 남은 후보를 계속 두드려, 후보마다 22초(재시도 21초
 * + 페이싱 1초)를 태우며 {@code limit}까지 갔다. {@code limit=300}이면 1시간 45분이다. 할당량은
 * 어차피 거부된 요청에 소모되지 않으니 잃은 것은 시간뿐이지만, 그 시간이 매일 반복된다.
 *
 * <p>여기서 지키는 것은 <b>재시도를 다 소진한 실패 하나면 즉시 멈춘다</b>는 규칙과, 그 신호가
 * 아닌 실패는 <b>다음 후보로 넘어간다</b>는 구분이다.
 */
class TranslatorTest {

    private final TranslateClient client = Mockito.mock(TranslateClient.class);
    private final PlaceRepository places = Mockito.mock(PlaceRepository.class);
    private final PlaceTranslationRepository translations = Mockito.mock(PlaceTranslationRepository.class);
    private final LanguageRegistry languages = Mockito.mock(LanguageRegistry.class);
    private final SyncLogger syncLogger = Mockito.mock(SyncLogger.class);
    private final ApplicationEventPublisher events = Mockito.mock(ApplicationEventPublisher.class);

    private final Translator translator =
            new Translator(client, places, translations, languages, syncLogger, events);

    TranslatorTest() {
        // 재확인 대기를 10ms로 줄인다 — 단위 테스트가 60초를 실제로 잘 수는 없다.
        translator.quotaRecheckWaitMs = 10;
    }

    private static Place place(long id) {
        Place p = Place.builder().build();
        ReflectionTestUtils.setField(p, "id", id);
        return p;
    }

    /** 후보 n곳, 각 장소에 국문 원문 한 줄. */
    private void given(int n) {
        BDDMockito.given(languages.resolve("en")).willReturn("en");
        BDDMockito.given(languages.isSupported("en")).willReturn(true);
        BDDMockito.given(places.findAll())
                .willReturn(IntStream.rangeClosed(1, n).mapToObj(i -> place(i)).toList());
        BDDMockito.given(translations.findByLang("en")).willReturn(List.of());
        BDDMockito.given(translations.findByPlaceId(anyLongArg()))
                .willAnswer(inv -> List.of(PlaceTranslation.builder()
                        .placeId(inv.getArgument(0))
                        .lang(LanguageRegistry.BASE)
                        .title("안동")
                        .addr("경상북도 안동시")
                        .source(TranslationSource.OFFICIAL)
                        .build()));
    }

    private static Long anyLongArg() {
        return org.mockito.ArgumentMatchers.anyLong();
    }

    @Test
    void 대기_후에도_실패하면_일일_할당량으로_보고_중단한다() {
        given(50);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willReturn(List.of("Andong", "Andong-si")) // 1곳 성공
                .willThrow(new TranslateExhaustedException("재시도 4회를 모두 소진했다", null));

        Translator.BackfillResult r = translator.backfill("en", 50);

        assertThat(r.translated()).isEqualTo(1);
        assertThat(r.failed()).isEqualTo(1);
        // 50곳 중 2곳만 손댔다 — 나머지는 건드리지 않았다.
        assertThat(r.remaining()).isEqualTo(48);
        assertThat(r.stoppedBy()).contains("일일 할당량").contains("대기 후에도 실패");
        // 성공 1 + 소진 1 + 대기 후 재확인 1 = 3회. 안 멈추면 50번 호출되고 그만큼 시간을 태운다.
        BDDMockito.then(client).should(Mockito.times(3)).translate(anyList(), anyString(), anyString());
    }

    @Test
    void 대기_후_성공하면_분당_제한으로_보고_배치를_계속한다() {
        // 분당 창 기반 제한이면 기다리면 풀린다. 여기서 배치를 접으면 남은 후보를 헛되게 미룬다.
        given(3);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateExhaustedException("재시도 4회를 모두 소진했다", null))
                .willReturn(List.of("Andong", "Andong-si")); // 대기 후 재확인부터 계속 성공

        Translator.BackfillResult r = translator.backfill("en", 10);

        assertThat(r.translated()).isEqualTo(3);
        assertThat(r.failed()).isZero();
        assertThat(r.remaining()).isZero();
        assertThat(r.stoppedBy()).isNull();
    }

    @Test
    void 대기_후_재확인은_배치당_한_번만_쓴다() {
        // 매번 60초를 쉬면 배치가 무한정 늘어난다. 두 번째 소진에서는 바로 접는다.
        given(10);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateExhaustedException("1차 소진", null))
                .willReturn(List.of("Andong", "Andong-si")) // 대기 후 재확인 성공
                .willThrow(new TranslateExhaustedException("2차 소진", null));

        Translator.BackfillResult r = translator.backfill("en", 10);

        assertThat(r.translated()).isEqualTo(1);
        assertThat(r.stoppedBy()).contains("이미 사용함");
        // 1차 소진 + 재확인 + 2차 소진 = 3회. 두 번째는 대기 없이 바로 중단한다.
        BDDMockito.then(client).should(Mockito.times(3)).translate(anyList(), anyString(), anyString());
    }

    @Test
    void 그_장소만의_실패는_다음_후보로_넘어간다() {
        // 원문이 이상한 한 곳 때문에 배치 전체가 멈추면 안 된다.
        given(3);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateException("응답에서 번역 결과를 찾지 못함", null))
                .willReturn(List.of("Andong", "Andong-si"))
                .willReturn(List.of("Andong", "Andong-si"));

        Translator.BackfillResult r = translator.backfill("en", 10);

        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.translated()).isEqualTo(2);
        assertThat(r.remaining()).isZero();
        assertThat(r.stoppedBy()).isNull();
    }

    @Test
    void 정상_완주하면_중단_사유가_없다() {
        given(2);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willReturn(List.of("Andong", "Andong-si"));

        Translator.BackfillResult r = translator.backfill("en", 10);

        assertThat(r.translated()).isEqualTo(2);
        assertThat(r.stoppedBy()).isNull();
        assertThat(r.remaining()).isZero();
    }

    @Test
    void limit에_닿으면_사유를_남기고_멈춘다() {
        given(10);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willReturn(List.of("Andong", "Andong-si"));

        Translator.BackfillResult r = translator.backfill("en", 3);

        assertThat(r.translated()).isEqualTo(3);
        assertThat(r.remaining()).isEqualTo(7);
        assertThat(r.stoppedBy()).contains("limit");
    }

    // ── 매일 자동 번역 ────────────────────────────────────────────────────────

    @Test
    void 번역_키가_없으면_번역도_기록도_하지_않는다() {
        given(3);
        BDDMockito.given(languages.activeCodes()).willReturn(List.of("ko", "en"));
        BDDMockito.given(client.isConfigured()).willReturn(false);

        translator.fillMissing(50, 15_000);

        BDDMockito.then(client).should(Mockito.never()).translate(anyList(), anyString(), anyString());
        BDDMockito.then(syncLogger).shouldHaveNoInteractions();
        BDDMockito.then(events).shouldHaveNoInteractions();
    }

    @Test
    void 하루_상한은_모든_언어를_합쳐서_센다() {
        // 국문이 없는 곳은 1번뿐이고, 영문은 다섯 곳 모두 없다. 1번의 원문은 일문이다.
        given(5);
        BDDMockito.given(client.isConfigured()).willReturn(true);
        BDDMockito.given(languages.activeCodes()).willReturn(List.of("ko", "en"));
        BDDMockito.given(languages.resolve("ko")).willReturn("ko");
        BDDMockito.given(languages.isSupported("ko")).willReturn(true);
        BDDMockito.given(translations.findByLang("ko"))
                .willReturn(IntStream.rangeClosed(2, 5).mapToObj(i -> row(i, "ko")).toList());
        BDDMockito.given(translations.findByPlaceId(1L)).willReturn(List.of(row(1, "ja")));
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willReturn(List.of("Andong", "Andong-si"));

        translator.fillMissing(3, 15_000);

        BDDMockito.then(client).should(Mockito.times(1)).translate(anyList(), anyString(), eq("ko"));
        BDDMockito.then(client).should(Mockito.times(2)).translate(anyList(), anyString(), eq("en"));
        // 번역이 끝나면 조회 캐시가 비워져야 한다.
        BDDMockito.then(events).should(Mockito.times(2)).publishEvent(any(PlaceDataChangedEvent.class));
    }

    @Test
    void 할당량이_떨어지면_다음_언어로_넘어가지_않는다() {
        given(2);
        BDDMockito.given(client.isConfigured()).willReturn(true);
        BDDMockito.given(languages.activeCodes()).willReturn(List.of("en", "ja"));
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateExhaustedException("재시도 4회를 모두 소진했다", null));

        translator.fillMissing(50, 15_000);

        BDDMockito.then(client).should(Mockito.never()).translate(anyList(), anyString(), eq("ja"));
    }

    @Test
    void 번역이_예외로_끝나면_실패로_기록하고_예외를_그대로_올린다() {
        given(1);
        BDDMockito.given(client.isConfigured()).willReturn(true);
        BDDMockito.given(languages.activeCodes()).willReturn(List.of("en"));
        IllegalStateException cause = new IllegalStateException("조회 실패");
        BDDMockito.given(places.findAll()).willThrow(cause);

        assertThatThrownBy(() -> translator.fillMissing(50, 15_000)).isSameAs(cause);

        BDDMockito.then(syncLogger)
                .should()
                .record(
                        eq(SyncPhase.TRANSLATE), eq("en"), eq(SyncLogger.DAILY_TARGET), any(), eq(SyncStatus.FAIL),
                        eq(0), any(), eq("조회 실패"));
    }

    @Test
    void 축제를_먼저_번역한다() {
        given(3);
        Place festival = place(9);
        festival.setPlaceType(PlaceType.EV);
        BDDMockito.given(places.findAll()).willReturn(List.of(place(1), place(2), festival));
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willReturn(List.of("Andong", "Andong-si"));

        translator.backfill("en", 1);

        ArgumentCaptor<PlaceTranslation> saved = ArgumentCaptor.forClass(PlaceTranslation.class);
        BDDMockito.then(translations).should().save(saved.capture());
        assertThat(saved.getValue().getPlaceId()).isEqualTo(9L);
    }

    // ── 하루 글자 수 상한. given()의 장소는 하나가 10자(제목 2 + 주소 8)다 ──────────────

    @Test
    void 다음_장소를_보내면_글자_수_상한을_넘을_때_보내기_전에_멈춘다() {
        givenDaily(5);

        translator.fillMissing(50, 39);

        BDDMockito.then(client).should(Mockito.times(3)).translate(anyList(), anyString(), anyString());
        assertThat(loggedBreakdown("en")).contains("중단=글자 수 상한").contains("characters=30", "remaining=2");
    }

    @Test
    void 글자_수_상한에_딱_맞는_장소까지는_보낸다() {
        givenDaily(5);

        translator.fillMissing(50, 40);

        BDDMockito.then(client).should(Mockito.times(4)).translate(anyList(), anyString(), anyString());
    }

    @Test
    void 글자_수는_실제로_보내는_만큼_잘린_설명으로_센다() {
        givenDaily(2);
        givenOverview("가".repeat(5_000));

        // 한 곳이 2 + 3,000 + 8 = 3,010자다. 자르기 전 길이로 세면 한 곳도 못 보낸다.
        translator.fillMissing(50, 3_010);

        BDDMockito.then(client).should(Mockito.times(1)).translate(anyList(), anyString(), anyString());
    }

    @Test
    void 글자_수_상한은_모든_언어를_합쳐서_센다() {
        // 국문은 1번만 비어 있고 원문이 2자다. 영문은 10자씩 네 곳이다.
        givenDaily(5);
        BDDMockito.given(languages.activeCodes()).willReturn(List.of("ko", "en"));
        BDDMockito.given(languages.resolve("ko")).willReturn("ko");
        BDDMockito.given(languages.isSupported("ko")).willReturn(true);
        BDDMockito.given(translations.findByLang("ko"))
                .willReturn(IntStream.rangeClosed(2, 5).mapToObj(i -> row(i, "ko")).toList());
        BDDMockito.given(translations.findByPlaceId(1L)).willReturn(List.of(row(1, "ja")));
        // 영문 후보는 국문 원문(10자)이 있는 2~5번만 남긴다.
        BDDMockito.given(translations.findByLang("en")).willReturn(List.of(row(1, "en")));

        // 언어마다 따로 세면 영문을 두 곳(20자) 보낼 수 있는 값이다.
        translator.fillMissing(50, 21);

        BDDMockito.then(client).should(Mockito.times(1)).translate(anyList(), anyString(), eq("ko"));
        BDDMockito.then(client).should(Mockito.times(1)).translate(anyList(), anyString(), eq("en"));
        assertThat(loggedBreakdown("en")).contains("중단=글자 수 상한");
    }

    @Test
    void 실패한_시도의_글자_수도_상한에서_뺀다() {
        givenDaily(5);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateException("응답에서 번역 결과를 찾지 못함", null))
                .willReturn(List.of("Andong", "Andong-si"));

        translator.fillMissing(50, 20);

        BDDMockito.then(client).should(Mockito.times(2)).translate(anyList(), anyString(), anyString());
        // 기록하는 글자 수는 성공분뿐이다.
        assertThat(loggedBreakdown("en")).contains("translated=1", "failed=1", "characters=10", "중단=글자 수 상한");
    }

    @Test
    void 대기_후_재확인도_글자_수_상한에서_뺀다() {
        givenDaily(5);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateExhaustedException("재시도 4회를 모두 소진했다", null))
                .willReturn(List.of("Andong", "Andong-si"));

        translator.fillMissing(50, 20);

        // 첫 시도 10자 + 재확인 10자로 상한을 다 썼다.
        BDDMockito.then(client).should(Mockito.times(2)).translate(anyList(), anyString(), anyString());
        assertThat(loggedBreakdown("en")).contains("translated=1", "failed=0", "중단=글자 수 상한");
    }

    @Test
    void 재확인하면_글자_수_상한을_넘을_때는_다시_보내지_않는다() {
        givenDaily(5);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willThrow(new TranslateExhaustedException("재시도 4회를 모두 소진했다", null));

        translator.fillMissing(50, 19);

        BDDMockito.then(client).should(Mockito.times(1)).translate(anyList(), anyString(), anyString());
        assertThat(loggedBreakdown("en")).contains("translated=0", "failed=1", "중단=글자 수 상한");
    }

    @Test
    void 건수_상한이_먼저_걸리면_그_사유를_남긴다() {
        givenDaily(5);

        translator.fillMissing(2, 1_000);

        BDDMockito.then(client).should(Mockito.times(2)).translate(anyList(), anyString(), anyString());
        assertThat(loggedBreakdown("en")).contains("중단=limit 2").doesNotContain("글자 수 상한");
    }

    @Test
    void 수동_백필에는_글자_수_상한이_없다() {
        givenDaily(6);
        givenOverview("가".repeat(3_000));

        Translator.BackfillResult r = translator.backfill("en", 10);

        assertThat(r.charactersUsed()).isEqualTo(6 * 3_010); // 하루 상한 15,000자보다 많다
        assertThat(r.stoppedBy()).isNull();
    }

    /** 영문만 비어 있는 장소 n곳과, 번역 키가 있고 늘 성공하는 번역. */
    private void givenDaily(int n) {
        given(n);
        BDDMockito.given(client.isConfigured()).willReturn(true);
        BDDMockito.given(languages.activeCodes()).willReturn(List.of("en"));
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willAnswer(inv -> inv.getArgument(0));
    }

    private void givenOverview(String overview) {
        BDDMockito.given(translations.findByPlaceId(anyLongArg()))
                .willAnswer(inv -> List.of(korean(inv.getArgument(0), overview)));
    }

    private String loggedBreakdown(String lang) {
        ArgumentCaptor<String> breakdown = ArgumentCaptor.forClass(String.class);
        BDDMockito.then(syncLogger).should().record(any(), eq(lang), any(), any(), any(), anyInt(), breakdown.capture(), any());
        return breakdown.getValue();
    }

    private static PlaceTranslation korean(long placeId) {
        return korean(placeId, null);
    }

    private static PlaceTranslation korean(long placeId, String overview) {
        return PlaceTranslation.builder()
                .placeId(placeId)
                .lang(LanguageRegistry.BASE)
                .title("안동")
                .overview(overview)
                .addr("경상북도 안동시")
                .source(TranslationSource.OFFICIAL)
                .build();
    }

    private static PlaceTranslation row(long placeId, String lang) {
        return PlaceTranslation.builder()
                .placeId(placeId)
                .lang(lang)
                .title("t")
                .addr("a")
                .source(TranslationSource.OFFICIAL)
                .build();
    }

    @Test
    void 사용_글자_수를_원문_기준으로_센다() {
        // 무료 한도가 월 50만 자라 이 값이 예산 관리의 근거다. 구글도 원문 기준으로 센다.
        given(1);
        BDDMockito.given(client.translate(anyList(), anyString(), anyString()))
                .willReturn(List.of("Andong", "Andong-si"));

        Translator.BackfillResult r = translator.backfill("en", 1);

        // "안동"(2) + "경상북도 안동시"(8, 공백 포함)
        assertThat(r.charactersUsed()).isEqualTo(10);
    }
}
