package com.hiddengyeongbuk.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.hiddengyeongbuk.backend.catalog.course.CourseRecommendationService;
import com.hiddengyeongbuk.backend.support.LanguageRegistryTestConfig;
import com.hiddengyeongbuk.backend.support.OpenApiConfig;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 커밋한 {@code openapi.json}이 지금 코드의 API와 같은지. 프론트 타입({@code frontend/src/api/schema.ts})이
 * 이 파일에서 만들어지므로, 응답 필드를 바꾸면 여기서 걸리고 프론트까지 고쳐야 CI가 통과한다.
 *
 * <p>컨트롤러를 고르지 않고 모두 올린다. 새 컨트롤러가 문서에서 빠지지 않게 하기 위함이다.
 */
@WebMvcTest
@Import({LanguageRegistryTestConfig.class, OpenApiConfig.class})
@ImportAutoConfiguration({
    SpringDocConfiguration.class,
    SpringDocConfigProperties.class,
    SpringDocWebMvcConfiguration.class
})
class OpenApiContractTest {

    private static final Path COMMITTED = Path.of("openapi.json");
    private static final Path CURRENT = Path.of("build/openapi.json");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HubQueryService hubQueryService;

    @MockitoBean
    private MetaQueryService metaQueryService;

    @MockitoBean
    private PlaceQueryService placeQueryService;

    @MockitoBean
    private RegionQueryService regionQueryService;

    @MockitoBean
    private CourseRecommendationService courseRecommendationService;

    @Test
    void 커밋한_문서가_지금_코드의_API와_같다() throws Exception {
        String raw = mockMvc.perform(get("/v3/api-docs"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        // 키를 정렬해 코드의 선언 순서만 바뀐 것은 다르다고 보지 않는다.
        ObjectMapper mapper = new ObjectMapper()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
        String current = mapper.writeValueAsString(mapper.readValue(raw, Object.class)) + "\n";
        Files.writeString(CURRENT, current);

        assertThat(Files.exists(COMMITTED) ? Files.readString(COMMITTED) : "")
                .as("API 형식이 바뀌었다. backend/에서 `cp build/openapi.json openapi.json`, "
                        + "frontend/에서 `npm run api:types`를 하고 프론트를 맞춘 뒤 함께 커밋한다")
                .isEqualTo(current);
    }
}
