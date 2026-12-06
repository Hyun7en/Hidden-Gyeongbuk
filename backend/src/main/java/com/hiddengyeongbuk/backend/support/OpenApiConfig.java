package com.hiddengyeongbuk.backend.support;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API 문서(Swagger UI) 머리말과 서버 주소(ADR-027). 문서의 정본은 Notion API 명세서이고, 이것은
 * 코드에서 자동 생성되는 참고용이다.
 *
 * <p><b>서버 주소를 상대경로 {@code /}로 고정하는 이유.</b> 운영은 Cloudflare Tunnel이 https를
 * 종단하고 앱에는 http로 넘긴다. springdoc 기본값은 요청을 보고 {@code http://hiddengyeongbuk.com}을
 * 적어, https 페이지의 "Try it out"이 mixed content로 막힌다. 상대경로는 로컬·운영 어디서든 문서를
 * 연 그 출처로 호출한다.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Hidden Gyeongbuk API")
                        .version("v1")
                        .description("Places and hub-based course recommendations for 15 depopulating regions"
                                + " of Gyeongsangbuk-do. Every endpoint takes `lang` (default `ko`)."))
                .servers(List.of(new Server().url("/")));
    }
}
