package com.hiddengyeongbuk.backend.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 오류 응답은 톰캣이 다시 만들기 때문에 MockMvc가 아니라 실제 톰캣으로 본다. DB는 쓰지 않는다.
 * 화면과 정적 파일은 {@code src/test/resources/static}에 둔 시험용 파일이다.
 */
@SpringBootTest(
        classes = ResponseHeaderFilterTest.WebOnly.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ResponseHeaderFilterTest {

    @EnableAutoConfiguration(
            exclude = {
                DataSourceAutoConfiguration.class,
                HibernateJpaAutoConfiguration.class,
                FlywayAutoConfiguration.class
            })
    @Import({ResponseHeaderFilter.class, SpaForwardingConfig.class, Api.class})
    static class WebOnly {}

    @RestController
    static class Api {
        @GetMapping("/api/ok")
        String ok() {
            return "ok";
        }

        @GetMapping("/api/broken")
        String broken() {
            throw new IllegalStateException("시험용 오류");
        }
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @ParameterizedTest
    @CsvSource({
        "/, 200", // 첫 화면
        "/regions/1, 200", // SPA 폴백
        "/app.js, 200", // 정적 파일
        "/api/ok, 200",
        "/missing.js, 404",
        "/api/missing, 404",
        "/api/broken, 500"
    })
    void 모든_응답에_기본_헤더가_있다(String path, int status) {
        ResponseEntity<String> response = restTemplate.getForEntity(path, String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        HttpHeaders headers = response.getHeaders();
        assertThat(headers.get("X-Content-Type-Options")).containsExactly("nosniff");
        assertThat(headers.get("X-Frame-Options")).containsExactly("DENY");
        assertThat(headers.get("Referrer-Policy")).containsExactly("strict-origin-when-cross-origin");
    }
}
