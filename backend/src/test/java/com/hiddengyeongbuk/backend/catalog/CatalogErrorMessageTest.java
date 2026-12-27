package com.hiddengyeongbuk.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hiddengyeongbuk.backend.catalog.course.CourseController;
import com.hiddengyeongbuk.backend.catalog.course.CourseRecommendationService;
import com.hiddengyeongbuk.backend.catalog.course.NoCourseFoundException;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import java.io.IOException;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.BDDMockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 오류 응답은 정해 둔 문구만 요청 언어로 준다(#104). 본문 전체를 비교하므로 다른 것이 섞이면 실패한다.
 *
 * <p>언어 목록은 application.yml의 실제 설정을 쓴다.
 */
@WebMvcTest({PlaceController.class, CourseController.class})
@EnableConfigurationProperties(LanguageRegistry.class)
class CatalogErrorMessageTest {

    /** 예외가 들고 있는 말. 응답에 나오면 안 된다. */
    private static final String INTERNAL = "SECRET com.hiddengyeongbuk.Internal";

    private static final Map<String, Map<String, String>> MESSAGES = Map.of(
            "ko",
            Map.of(
                    "NOT_FOUND", "요청한 항목을 찾을 수 없습니다.",
                    "INVALID_PARAM", "요청 값이 올바르지 않습니다.",
                    "NO_COURSE_FOUND", "조건에 맞는 코스를 만들 수 없습니다. 조건을 넓혀 주세요.",
                    "INTERNAL_ERROR", "일시적인 오류가 발생했습니다. 잠시 뒤 다시 시도해 주세요."),
            "en",
            Map.of(
                    "NOT_FOUND", "The requested item was not found.",
                    "INVALID_PARAM", "The request has an invalid value.",
                    "NO_COURSE_FOUND", "No course fits these conditions. Try widening them.",
                    "INTERNAL_ERROR", "Something went wrong. Please try again in a moment."));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LanguageRegistry languages;

    @MockitoBean
    private PlaceQueryService placeQueryService;

    @MockitoBean
    private CourseRecommendationService courseRecommendationService;

    private void thenOnly(MockHttpServletRequestBuilder request, int status, String code, String lang)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(content()
                        .json(
                                """
                                {"error": {"code": "%s", "message": "%s"}}"""
                                        .formatted(code, MESSAGES.get(lang).get(code)),
                                org.springframework.test.json.JsonCompareMode.STRICT));
    }

    private static MockHttpServletRequestBuilder recommend(String lang, String body) {
        return post("/api/courses/recommend")
                .param("lang", lang)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static final String TRIP =
            """
            {"hubId":1,"startDate":"2027-05-01","endDate":"2027-05-02","interests":[],"difficulty":"EASY"}""";

    private void givenRecommendFails(RuntimeException e) {
        BDDMockito.given(courseRecommendationService.recommend(any(), any(), any(), any(), any(), any(), anyString()))
                .willThrow(e);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ko", "en"})
    void 요청_값이_틀리면_어디가_틀렸든_같은_문구다(String lang) throws Exception {
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
            get("/api/places").param("lang", lang).param("size", "abc"),
            get("/api/places").param("lang", lang).param("size", "1000"),
            get("/api/places").param("lang", lang).param("placeType", "BOGUS"),
            get("/api/places/abc").param("lang", lang),
            get("/api/places/nearby").param("lang", lang),
            get("/api/courses").param("lang", lang).param("hubId", "1"),
            recommend(lang, "{"),
            recommend(lang, "{}"),
            recommend(lang, TRIP.replace("EASY", "BOGUS")),
        }) {
            thenOnly(request, 400, "INVALID_PARAM", lang);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ko", "en"})
    void 없는_항목과_만들_수_없는_코스와_예상_못한_오류도_정해_둔_문구다(String lang) throws Exception {
        BDDMockito.given(placeQueryService.getDetail(any(), anyString())).willThrow(new PlaceNotFoundException(999L));
        thenOnly(get("/api/places/999").param("lang", lang), 404, "NOT_FOUND", lang);

        givenRecommendFails(new NoCourseFoundException(INTERNAL));
        thenOnly(recommend(lang, TRIP), 422, "NO_COURSE_FOUND", lang);

        BDDMockito.reset(courseRecommendationService);
        givenRecommendFails(new IllegalStateException(INTERNAL));
        thenOnly(recommend(lang, TRIP), 500, "INTERNAL_ERROR", lang);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "xx", "ja"}, nullValues = "NULL")
    void 언어가_없거나_모르는_값이면_국문이다(String lang) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/places").param("size", "abc");
        thenOnly(lang == null ? request : request.param("lang", lang), 400, "INVALID_PARAM", "ko");
    }

    /** 언어를 켜면서 문구 파일을 빠뜨리면 그 언어의 화면에 국문이 나간다. */
    @Test
    void 켜_둔_언어마다_문구_파일이_있고_빠진_문구가_없다() throws IOException {
        Properties base = load("messages.properties");
        assertThat(base.stringPropertyNames()).hasSize(4);
        for (String lang : languages.activeCodes()) {
            if (!lang.equals(LanguageRegistry.BASE)) {
                Properties translated = load("messages_" + lang.replace('-', '_') + ".properties");
                assertThat(translated.stringPropertyNames()).as(lang).isEqualTo(base.stringPropertyNames());
            }
        }
    }

    private static Properties load(String name) throws IOException {
        return PropertiesLoaderUtils.loadProperties(new EncodedResource(new ClassPathResource(name), "UTF-8"));
    }
}
