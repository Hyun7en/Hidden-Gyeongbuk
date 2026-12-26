package com.hiddengyeongbuk.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 전체 스프링 컨텍스트 로딩 확인. Flyway가 기동 시 실제 MySQL에 접속하므로
 * 실제 DB(docker compose up -d mysql)가 필요한 통합 테스트다.
 *
 * 실행 방법 (build.gradle이 루트 .env를 자동으로 읽어 환경변수로 주입한다):
 *   ./gradlew integrationTest --tests "*BackendApplicationIT"
 */
@SpringBootTest
@ActiveProfiles("local") // 운영자용 컨트롤러까지 모두 올려 본다
class BackendApplicationIT {

	@Test
	void contextLoads() {
	}

}
