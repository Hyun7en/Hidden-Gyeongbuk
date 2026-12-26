package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/** 실제 {@code application.yml}의 매핑으로 확인한다 — 언어마다 축제 번호가 다르다. */
@SpringJUnitConfig(
        classes = ContentTypeMappingTest.Config.class,
        initializers = ConfigDataApplicationContextInitializer.class)
class ContentTypeMappingTest {

    @EnableConfigurationProperties(ContentTypeMapping.class)
    static class Config {}

    @Autowired
    private ContentTypeMapping mapping;

    @Test
    void 축제인지는_언어별_번호로_판정한다() {
        assertThat(mapping.isFestival("ko", "15")).isTrue();
        assertThat(mapping.isFestival("en", "85")).isTrue();
        // 다른 언어의 번호, 관광지, 매핑에 없는 값은 축제가 아니다.
        assertThat(mapping.isFestival("en", "15")).isFalse();
        assertThat(mapping.isFestival("ko", "12")).isFalse();
        assertThat(mapping.isFestival("ko", "25")).isFalse();
        assertThat(mapping.isFestival("ko", null)).isFalse();
        assertThat(mapping.isFestival("ko", "x")).isFalse();
    }
}
