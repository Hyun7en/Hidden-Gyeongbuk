package com.hiddengyeongbuk.backend.support;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** 외부 API 클라이언트들이 함께 쓰는 HTTP 설정. 읽기 타임아웃은 API마다 달라 호출부가 정한다. */
public final class ExternalApiHttp {

    private static final int CONNECT_TIMEOUT_MS = 5_000;

    private ExternalApiHttp() {}

    public static RestClient restClient(RestClient.Builder builder, int readTimeoutMs) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        requestFactory.setReadTimeout(readTimeoutMs);
        return builder.requestFactory(requestFactory).build();
    }

    /** 오류 메시지에 싣기 위해 응답 원문을 앞에서부터 maxLength자까지만 남긴다. */
    public static String abbreviate(String body, int maxLength) {
        if (body == null) {
            return "null";
        }
        return body.length() > maxLength ? body.substring(0, maxLength) : body;
    }
}
