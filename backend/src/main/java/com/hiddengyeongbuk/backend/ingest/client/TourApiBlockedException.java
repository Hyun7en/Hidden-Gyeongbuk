package com.hiddengyeongbuk.backend.ingest.client;

/**
 * 호출 한도 소진이나 인증 오류. 다시 불러도, 다른 항목을 불러도 같은 답이 오므로 호출부는 남은 호출을
 * 하지 않는다.
 */
public class TourApiBlockedException extends TourApiException {

    public TourApiBlockedException(String resultCode, String resultMsg, String rawBodySnippet) {
        super(resultCode, resultMsg, rawBodySnippet);
    }
}
