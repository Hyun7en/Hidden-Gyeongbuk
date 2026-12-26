package com.hiddengyeongbuk.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 전체 스프링 컨텍스트 로딩 확인. Flyway가 기동 시 실제 MySQL에 접속하므로
 * 임시 MySQL을 띄우는 통합 테스트다(MySqlContainerConfig).
 *
 * 실행 방법 (Docker가 떠 있어야 한다):
 *   ./gradlew integrationTest --tests "*BackendApplicationIT"
 */
@SpringBootTest
@Import(MySqlContainerConfig.class)
@ActiveProfiles("local") // 운영자용 컨트롤러까지 모두 올려 본다
class BackendApplicationIT {

	@Test
	void contextLoads() {
	}

}
