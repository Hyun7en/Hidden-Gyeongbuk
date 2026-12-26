package com.hiddengyeongbuk.backend.ingest.translate.title;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslation;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslationRepository;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import com.hiddengyeongbuk.backend.support.llm.GeminiClient;
import com.hiddengyeongbuk.backend.support.llm.GeminiException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.BDDMockito;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/** 제목 작업이 멈췄을 때 진짜 원인을 알려 주는지. localize와 review가 같은 규칙을 쓰는지도 본다. */
class BatchFailuresTest {

    private static final RuntimeException LIMIT = gemini(HttpClientErrorException.create(
            HttpStatus.TOO_MANY_REQUESTS, "", HttpHeaders.EMPTY, new byte[0], null));
    private static final RuntimeException OVERLOAD = gemini(HttpServerErrorException.create(
            HttpStatus.SERVICE_UNAVAILABLE, "", HttpHeaders.EMPTY, new byte[0], null));
    private static final RuntimeException TIMEOUT =
            gemini(new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out")));
    private static final RuntimeException REFUSED =
            gemini(new ResourceAccessException("I/O error", new ConnectException("Connection refused")));
    private static final RuntimeException UNAUTHORIZED = gemini(HttpClientErrorException.create(
            HttpStatus.UNAUTHORIZED, "", HttpHeaders.EMPTY, new byte[0], null));
    private static final RuntimeException UNREADABLE = new IllegalStateException("JSON 배열을 찾지 못함");

    /** GeminiClient가 던지는 모양 그대로. */
    private static RuntimeException gemini(Exception cause) {
        return new GeminiException("Gemini API 호출 실패", cause);
    }

    private static String stopReason(RuntimeException... errors) {
        BatchFailures failures = new BatchFailures();
        String reason = null;
        for (RuntimeException e : errors) {
            assertThat(reason).isNull();
            reason = failures.add(e);
        }
        return reason;
    }

    @Test
    void 원인이_하나면_그_원인만_적는다() {
        assertThat(stopReason(LIMIT, LIMIT, LIMIT)).isEqualTo("연속 3배치 실패 — 한도 소진(429)");
        assertThat(stopReason(OVERLOAD, OVERLOAD, OVERLOAD)).isEqualTo("연속 3배치 실패 — 서버 과부하(5xx)");
        assertThat(stopReason(TIMEOUT, TIMEOUT, TIMEOUT)).isEqualTo("연속 3배치 실패 — 응답 없음(시간 초과)");
        assertThat(stopReason(REFUSED, UNAUTHORIZED, UNREADABLE)).isEqualTo("연속 3배치 실패 — 기타 오류(로그 확인)");
    }

    @Test
    void 원인이_섞이면_원인마다_몇_번인지_적는다() {
        assertThat(stopReason(OVERLOAD, LIMIT, OVERLOAD))
                .isEqualTo("연속 3배치 실패 — 서버 과부하(5xx) 2번, 한도 소진(429) 1번");
    }

    @Test
    void 중간에_성공하면_처음부터_다시_센다() {
        BatchFailures failures = new BatchFailures();
        failures.add(LIMIT);
        failures.add(LIMIT);
        failures.reset();

        assertThat(failures.add(OVERLOAD)).isNull();
        assertThat(failures.add(OVERLOAD)).isNull();
        assertThat(failures.add(OVERLOAD)).isEqualTo("연속 3배치 실패 — 서버 과부하(5xx)");
    }

    @Test
    void localize와_review가_같은_사유로_멈춘다(@TempDir Path workDir) {
        TitleCandidateLoader loader = Mockito.mock(TitleCandidateLoader.class);
        BDDMockito.given(loader.load("en")).willReturn(IntStream.range(0, 5)
                .mapToObj(i -> new TitleCandidate(
                        i,
                        "id" + i,
                        "AC",
                        "숫골",
                        "설명글",
                        "경북 안동시",
                        PlaceTranslation.builder()
                                .placeId((long) i)
                                .lang("en")
                                .title("Male bone")
                                .source(TranslationSource.TRANSLATE)
                                .build()))
                .toList());
        GeminiClient gemini = Mockito.mock(GeminiClient.class);
        BDDMockito.given(gemini.generate(any())).willThrow(OVERLOAD, TIMEOUT, OVERLOAD, OVERLOAD, TIMEOUT, OVERLOAD);
        TitleProperties oneByOne = new TitleProperties(workDir.toString(), 200, 1, 0);
        ObjectMapper mapper = new ObjectMapper();
        TitleBatchParser parser = new TitleBatchParser(mapper);

        String localize = new TitleLocalizer(
                        loader,
                        oneByOne,
                        gemini,
                        parser,
                        Mockito.mock(PlaceTranslationRepository.class),
                        Mockito.mock(ApplicationEventPublisher.class))
                .localize("en", 10, false)
                .stoppedBy();
        String review = new TitleReviewer(loader, oneByOne, gemini, parser, mapper)
                .review("en", 10)
                .stoppedBy();

        assertThat(localize).isEqualTo("연속 3배치 실패 — 서버 과부하(5xx) 2번, 응답 없음(시간 초과) 1번");
        assertThat(review).isEqualTo(localize);
        // 다섯 배치 가운데 세 번씩만 부르고 멈춘다.
        BDDMockito.then(gemini).should(Mockito.times(6)).generate(any());
    }
}
