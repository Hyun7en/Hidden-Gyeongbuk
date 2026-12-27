package com.hiddengyeongbuk.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hiddengyeongbuk.backend.ingest.admin.SyncAdminController;
import com.hiddengyeongbuk.backend.ingest.translate.TranslationAdminController;
import com.hiddengyeongbuk.backend.ingest.translate.title.TitleAdminController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** 프로필을 지정하지 않으면 운영 설정으로 뜨는지(ADR-031). 그래서 여기에는 @ActiveProfiles를 붙이지 않는다. */
@WebMvcTest({SyncAdminController.class, TranslationAdminController.class, TitleAdminController.class})
@Import(LanguageRegistryTestConfig.class)
class DefaultProfileTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 프로필을_지정하지_않으면_운영자용_주소가_404다() throws Exception {
        mockMvc.perform(get("/internal/sync/status")).andExpect(status().isNotFound());
        mockMvc.perform(post("/internal/translations")).andExpect(status().isNotFound());
        mockMvc.perform(post("/internal/titles/localize")).andExpect(status().isNotFound());
    }

    /** 실제 application.yml을 읽는다. 값을 직접 넣어 개발자 PC의 환경변수를 가린다. */
    private static ApplicationContextRunner withDbPassword(String password) {
        return new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("DB_PASSWORD=" + password)
                .withUserConfiguration(DatabasePasswordCheck.class);
    }

    @Test
    void 프로필을_지정하지_않았는데_DB_비밀번호가_비어_있으면_기동하지_않는다() {
        withDbPassword("").run(context -> assertThat(context)
                .getFailure()
                .hasMessageContaining("DB_PASSWORD"));
    }

    @Test
    void DB_비밀번호가_있으면_기동한다() {
        withDbPassword("secret").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void 로컬에서는_DB_비밀번호를_검사하지_않는다() {
        withDbPassword("")
                .withPropertyValues("spring.profiles.active=local")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(DatabasePasswordCheck.class));
    }
}
