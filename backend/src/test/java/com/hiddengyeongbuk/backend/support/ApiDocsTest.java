package com.hiddengyeongbuk.backend.support;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hiddengyeongbuk.backend.catalog.HubController;
import com.hiddengyeongbuk.backend.catalog.HubQueryService;
import com.hiddengyeongbuk.backend.ingest.Collector;
import com.hiddengyeongbuk.backend.ingest.Merger;
import com.hiddengyeongbuk.backend.ingest.Resolver;
import com.hiddengyeongbuk.backend.ingest.admin.SyncAdminController;
import com.hiddengyeongbuk.backend.ingest.admin.SyncStatusService;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * API 문서(ADR-027)가 SPA 폴백({@link SpaForwardingConfig})에 먹히지 않고, 문서에는 /api만 나오는지.
 *
 * <p>/internal 컨트롤러를 일부러 같이 올린다(local 프로파일) — 운영엔 그 빈이 없어 문서에 나올 수
 * 없지만, 로컬 문서에서 paths-to-match가 걸러 내는지는 빈이 있어야 확인된다.
 */
@WebMvcTest({HubController.class, SyncAdminController.class})
@ActiveProfiles("local")
@Import({LanguageRegistryTestConfig.class, OpenApiConfig.class})
@ImportAutoConfiguration({
    SpringDocConfiguration.class,
    SpringDocConfigProperties.class,
    SpringDocWebMvcConfiguration.class,
    SwaggerConfig.class,
    SwaggerUiConfigProperties.class,
    SwaggerUiOAuthProperties.class
})
class ApiDocsTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HubQueryService hubQueryService;

    @MockitoBean
    private Collector collector;

    @MockitoBean
    private Resolver resolver;

    @MockitoBean
    private Merger merger;

    @MockitoBean
    private SyncStatusService syncStatusService;

    @Test
    void 문서에는_api_경로만_나오고_internal은_빠진다() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/hubs']").exists())
                .andExpect(jsonPath("$.paths['/internal/sync/status']").doesNotExist());
    }

    @Test
    void 서버_주소는_상대경로라_https_페이지에서_mixed_content가_나지_않는다() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.servers[0].url").value("/"));
    }

    @Test
    void swagger_ui_페이지가_SPA_폴백에_가려지지_않는다() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("swagger-ui")));
    }
}
