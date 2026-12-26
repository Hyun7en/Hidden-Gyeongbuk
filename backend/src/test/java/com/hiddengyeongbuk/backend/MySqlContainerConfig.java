package com.hiddengyeongbuk.backend;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.MySQLContainer;

/**
 * 통합 테스트(*IT)가 쓰는 임시 MySQL. 빈 DB에 Flyway를 처음부터 적용하고, 테스트가 끝나면 사라진다.
 *
 * <p>*IT는 이 설정을 {@code @Import}한다. 빠뜨리면 로컬 DB로 가지 않고 접속에 실패한다(build.gradle의 DB_HOST).
 */
@TestConfiguration(proxyBeanMethods = false)
public class MySqlContainerConfig {

    /**
     * 테스트 클래스마다 새로 띄우면 30초 넘게 걸려 하나를 함께 쓴다. 버전은 docker-compose.yml, 접속 인자는
     * application.yml과 맞춘다.
     */
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withUrlParam("serverTimezone", "Asia/Seoul")
            .withUrlParam("characterEncoding", "UTF-8")
            .withUrlParam("useUnicode", "true");

    @Bean
    @ServiceConnection
    MySQLContainer<?> mysql() {
        return MYSQL;
    }
}
