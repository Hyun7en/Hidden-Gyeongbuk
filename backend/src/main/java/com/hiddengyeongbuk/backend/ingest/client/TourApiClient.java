package com.hiddengyeongbuk.backend.ingest.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hiddengyeongbuk.backend.ingest.client.dto.AreaBasedSyncItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailCommonItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailImageItem;
import com.hiddengyeongbuk.backend.ingest.client.dto.DetailIntroItem;
import com.hiddengyeongbuk.backend.support.ExternalApiHttp;
import com.hiddengyeongbuk.backend.support.Retry;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class TourApiClient {

    private static final int MAX_ATTEMPTS = 3;
    private static final long INITIAL_BACKOFF_MS = 500;
    // TourAPI 문서상 05=타임아웃만 일시적 오류다. 22(요청 제한 초과)는 짧게 재시도해도 안 풀리고,
    // 30/31/32(키·기간·IP 오류)는 재시도로 절대 해결되지 않으므로 재시도 대상에서 뺀다.
    private static final String RESULT_CODE_TIMEOUT = "05";
    /** 결과 없음. 사진·소개정보에서는 실패가 아니라 정상 결과다(아래 requireSuccessOrEmpty). */
    private static final String RESULT_CODE_NO_DATA = "03";

    /**
     * 남은 호출을 해 봐야 소용없는 코드. 20 접근 거부, 21 키 일시 중지, 22 호출 한도 초과, 30 미등록 키,
     * 31 기간 만료, 32 미등록 IP, 33 서명 없는 호출.
     */
    private static final Set<String> BLOCKED_CODES = Set.of("20", "21", "22", "30", "31", "32", "33");
    /** 같은 뜻의 HTTP 상태 — 인증 실패, 권한 없음, 한도 초과. */
    private static final Set<Integer> BLOCKED_STATUSES = Set.of(401, 403, 429);
    /** API 앞의 관문이 거절하면 {@code _type=json}이어도 XML로 답한다. */
    private static final Pattern GATEWAY_CODE = Pattern.compile("<returnReasonCode>\\s*(\\d+)\\s*<");
    private static final Pattern GATEWAY_MESSAGE = Pattern.compile("<returnAuthMsg>\\s*([^<]*?)\\s*<");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final TourApiProperties properties;

    public TourApiClient(RestClient.Builder builder, ObjectMapper objectMapper, TourApiProperties properties) {
        this.restClient = ExternalApiHttp.restClient(builder, 15_000);
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    /**
     * 언어 서비스의 areaBasedSyncList2. 서비스명은 언어 레지스트리에서 온다 —
     * 언어별 메서드를 두면 언어를 늘릴 때마다 클라이언트에 분기가 생긴다(ADR-018).
     *
     * <p>각 언어 서비스는 자기만의 contentId 공간을 갖는다(실측). 그래서 다른 언어의
     * contentId를 재사용하지 않고, 언어마다 이 목록을 독자적으로 받아 staging에 쌓는다.
     */
    public List<AreaBasedSyncItem> fetchAreaBasedSyncList(
            String serviceName, String lDongRegnCd, String lDongSignguCd, int pageNo, int numOfRows) {
        return Retry.withBackoff(MAX_ATTEMPTS, INITIAL_BACKOFF_MS, TourApiClient::isTransient, () -> {
            String body = get(
                    serviceName,
                    "/areaBasedSyncList2",
                    Map.of(
                            "lDongRegnCd", lDongRegnCd,
                            "lDongSignguCd", lDongSignguCd,
                            "pageNo", String.valueOf(pageNo),
                            "numOfRows", String.valueOf(numOfRows)));
            return requireSuccess(body, AreaBasedSyncItem.class);
        });
    }

    /** 상세 조회. contentId는 그 언어 서비스에서 받은 값이어야 한다 — 언어 간 재사용 불가. */
    public Optional<DetailCommonItem> fetchDetailCommon(String serviceName, String contentId) {
        return Retry.withBackoff(MAX_ATTEMPTS, INITIAL_BACKOFF_MS, TourApiClient::isTransient, () -> {
            // detailCommon2(v2)는 v1의 defaultYN/overviewYN/addrinfoYN 등 YN 플래그를 받지 않는다.
            // contentId만 넘기면 overview를 포함한 기본 필드가 항상 반환된다 (외부 API 연동 설계서 2.7).
            String body = get(serviceName, "/detailCommon2", Map.of("contentId", contentId));
            return requireSuccess(body, DetailCommonItem.class).stream().findFirst();
        });
    }

    /**
     * 추가 이미지 목록. <b>목록 응답의 firstimage는 대표 한 장뿐</b>이라 갤러리를 만들려면
     * 이 오퍼레이션이 따로 필요하다(외부 API 연동 설계서 §2.3).
     *
     * <p>{@code imageYN=Y}가 사진이고 {@code N}은 음식 메뉴판이다(§2.7). 우리는 사진만 받는다.
     *
     * <p><b>결과가 0건인 것은 실패가 아니다.</b> 이미지가 아예 없는 장소가 흔하므로 빈 목록을
     * 그대로 돌려주고, 호출부가 "물어봤다"는 표시를 남겨 다음 수집에서 다시 묻지 않게 한다.
     */
    public List<DetailImageItem> fetchDetailImages(String serviceName, String contentId) {
        return Retry.withBackoff(MAX_ATTEMPTS, INITIAL_BACKOFF_MS, TourApiClient::isTransient, () -> {
            String body = get(
                    serviceName, "/detailImage2", Map.of("contentId", contentId, "imageYN", "Y"));
            return requireSuccessOrEmpty(body, DetailImageItem.class);
        });
    }

    /**
     * 소개 정보. 우리는 축제 개최 기간만 쓴다.
     *
     * <p><b>{@code contentTypeId}가 필수다</b> — 이 오퍼레이션은 타입마다 응답 필드가 완전히
     * 달라서 서버가 무엇을 돌려줄지 알아야 한다(§2.7). 그래서 호출부가 staging에 저장해 둔
     * 그 언어의 원본 타입 코드를 그대로 넘겨야 한다(ko=15, en=85 …).
     */
    public Optional<DetailIntroItem> fetchDetailIntro(String serviceName, String contentId, int contentTypeId) {
        return Retry.withBackoff(MAX_ATTEMPTS, INITIAL_BACKOFF_MS, TourApiClient::isTransient, () -> {
            String body = get(
                    serviceName,
                    "/detailIntro2",
                    Map.of("contentId", contentId, "contentTypeId", String.valueOf(contentTypeId)));
            return requireSuccessOrEmpty(body, DetailIntroItem.class).stream().findFirst();
        });
    }

    private static boolean isTransient(RuntimeException e) {
        if (e instanceof ResourceAccessException || e instanceof HttpServerErrorException) {
            return true;
        }
        return e instanceof TourApiException tourApiException
                && RESULT_CODE_TIMEOUT.equals(tourApiException.resultCode());
    }

    /**
     * "데이터가 없다"를 <b>실패가 아니라 빈 결과</b>로 다룬다.
     *
     * <p>{@link #requireSuccess}는 {@code 0000}이 아닌 모든 코드를 예외로 올린다. 목록·상세에는
     * 그게 맞지만 <b>사진·소개정보에는 치명적</b>이다 — 사진이 없는 장소가 흔한데 그때 NODATA가
     * 오면 호출부가 "못 받았다"로 보고 "물어봤다" 표시를 남기지 않는다. 그러면 <b>매 수집마다
     * 영원히 다시 묻게 되고</b>, 1건당 1회짜리 호출이라 그날 예산을 그것만으로 태운다.
     * overview에서 이미 겪은 함정과 같은 모양이며, 여기서는 예외 경로로 다시 들어온다.
     *
     * <p>0건이 {@code 0000} + 빈 items로 오는지 NODATA 코드로 오는지 <b>실측하지 않았다.</b>
     * 둘 다 같은 결과가 되게 해서 어느 쪽이든 안전하게 만든다 — 정답을 모를 때는 양쪽을
     * 같은 곳으로 보내는 편이 낫다.
     *
     * <p>다른 오류(22 한도 초과, 30/31/32 키 문제, 05 타임아웃)는 그대로 예외로 올린다. 그건
     * 진짜 실패라 재시도돼야 한다.
     */
    private <T> List<T> requireSuccessOrEmpty(String body, Class<T> itemType) {
        try {
            return requireSuccess(body, itemType);
        } catch (TourApiException e) {
            if (isNoData(e)) {
                return List.of();
            }
            throw e;
        }
    }

    /** TourAPI의 NODATA 신호. 코드가 서비스마다 흔들려 메시지도 함께 본다. (테스트 위해 package-private) */
    static boolean isNoData(TourApiException e) {
        if (RESULT_CODE_NO_DATA.equals(e.resultCode())) {
            return true;
        }
        String message = e.getMessage();
        return message != null && message.toUpperCase(java.util.Locale.ROOT).contains("NODATA");
    }

    private <T> List<T> requireSuccess(String body, Class<T> itemType) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (Exception e) {
            gatewayError(body).ifPresent(error -> {
                throw error;
            });
            throw new IllegalStateException(
                    "TourAPI 응답이 JSON이 아님. 원문(앞 500자): " + ExternalApiHttp.abbreviate(body, 500), e);
        }

        String resultCode = TourApiResponseParser.resultCode(root);
        if (!"0000".equals(resultCode)) {
            String resultMsg = root.path("response").path("header").path("resultMsg").asText("");
            throw error(resultCode, resultMsg, body);
        }
        return TourApiResponseParser.extractItems(root, itemType, objectMapper);
    }

    private static Optional<TourApiException> gatewayError(String body) {
        Matcher code = GATEWAY_CODE.matcher(body == null ? "" : body);
        if (!code.find()) {
            return Optional.empty();
        }
        Matcher message = GATEWAY_MESSAGE.matcher(body);
        return Optional.of(error(code.group(1), message.find() ? message.group(1) : "", body));
    }

    private static TourApiException error(String code, String message, String body) {
        String snippet = ExternalApiHttp.abbreviate(body, 500);
        // 정상이 "0000"이라 오류도 "0022"처럼 네 자리로 올 수 있다.
        return BLOCKED_CODES.contains(code.replaceFirst("^0+(?=..)", ""))
                ? new TourApiBlockedException(code, message, snippet)
                : new TourApiException(code, message, snippet);
    }

    private String get(String serviceName, String path, Map<String, String> params) {
        // UriComponentsBuilder의 기본 인코딩은 RFC 3986 기준 '+'를 허용 문자로 보고 그대로 둔다.
        // TourAPI serviceKey에는 '+'가 포함될 수 있는데, 서버가 이를 공백으로 오인해 인증이 깨진다.
        // URLEncoder로 모든 값을 직접 percent-encode해서 이 문제를 피한다 (curl --data-urlencode와 동일 효과).
        Map<String, String> allParams = new LinkedHashMap<>();
        allParams.put("serviceKey", properties.serviceKey());
        allParams.put("MobileOS", properties.mobileOs());
        allParams.put("MobileApp", properties.mobileApp());
        allParams.put("_type", "json");
        allParams.putAll(params);

        String queryString = allParams.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));

        URI uri = URI.create(properties.baseUrl() + "/" + serviceName + path + "?" + queryString);

        try {
            return restClient.get().uri(uri).retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            int status = e.getStatusCode().value();
            if (BLOCKED_STATUSES.contains(status)) {
                throw new TourApiBlockedException(
                        "HTTP " + status, e.getStatusText(), ExternalApiHttp.abbreviate(body, 500));
            }
            // 그 밖의 오류는 원래 예외로 둔다 — 5xx는 일시적일 수 있어 재시도 대상이다.
            throw gatewayError(body)
                    .filter(TourApiBlockedException.class::isInstance)
                    .<RuntimeException>map(error -> error)
                    .orElse(e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
