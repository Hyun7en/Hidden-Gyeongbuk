package com.hiddengyeongbuk.backend.catalog;

import com.hiddengyeongbuk.backend.catalog.course.NoCourseFoundException;
import com.hiddengyeongbuk.backend.catalog.dto.ApiErrorResponse;
import com.hiddengyeongbuk.backend.catalog.dto.ApiErrorResponse.ApiError;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * API 명세서 1장 에러 응답 표준 { "error": { "code", "message" } }을 catalog 컨트롤러 전역에 적용한다.
 * 어떤 실패 경로로 들어와도(깨진 JSON, 필수 파라미터 누락, 예상 못 한 500) 같은 포맷이 나가야
 * 클라이언트가 에러 파싱 분기를 하나만 가질 수 있다.
 *
 * <p>문구는 코드마다 하나이고 {@code messages*.properties}에서 요청 언어로 고른다. 예외의 메시지는 응답에
 * 넣지 않고 로그에만 남긴다.
 */
@RestControllerAdvice(basePackages = "com.hiddengyeongbuk.backend.catalog")
public class CatalogExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(CatalogExceptionHandler.class);

    /** 요청에 담긴 값이 메시지에 섞여 길이를 예측할 수 없다. */
    private static final int MAX_LOGGED_MESSAGE = 300;

    private final MessageSource messages;
    private final LanguageRegistry languages;

    public CatalogExceptionHandler(MessageSource messages, LanguageRegistry languages) {
        this.messages = messages;
        this.languages = languages;
    }

    @ExceptionHandler({PlaceNotFoundException.class, HubNotFoundException.class, RegionNotFoundException.class})
    public ResponseEntity<ApiErrorResponse> handleNotFound(RuntimeException e, HttpServletRequest request) {
        return rejected(HttpStatus.NOT_FOUND, "NOT_FOUND", e, request);
    }

    /**
     * 422 — 요청 자체는 올바른데 결과를 만들 수 없는 경우. 400(요청이 틀림)이나 빈 200(결과 없음)과
     * 구분해야 클라이언트가 "조건을 넓혀 보세요"를 띄울 수 있다.
     */
    @ExceptionHandler(NoCourseFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoCourseFound(NoCourseFoundException e, HttpServletRequest request) {
        return rejected(HttpStatus.UNPROCESSABLE_ENTITY, "NO_COURSE_FOUND", e, request);
    }

    @ExceptionHandler({
        IllegalArgumentException.class,
        MethodArgumentTypeMismatchException.class,
        MethodArgumentNotValidException.class,
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class
    })
    public ResponseEntity<ApiErrorResponse> handleInvalidParam(Exception e, HttpServletRequest request) {
        return rejected(HttpStatus.BAD_REQUEST, "INVALID_PARAM", e, request);
    }

    /** 나머지 전부 — 내부 사정은 로그로만 남기고 클라이언트에는 상세를 흘리지 않는다. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception e, HttpServletRequest request) {
        log.error("catalog API 처리되지 않은 예외", e);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", request);
    }

    private ResponseEntity<ApiErrorResponse> rejected(
            HttpStatus status, String code, Exception e, HttpServletRequest request) {
        // 줄바꿈을 지워 요청에 담긴 값이 로그 한 줄을 벗어나지 못하게 한다.
        String detail = String.valueOf(e.getMessage()).replaceAll("\\s+", " ");
        log.info(
                "{} {} → {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                code,
                detail.substring(0, Math.min(detail.length(), MAX_LOGGED_MESSAGE)));
        return respond(status, code, request);
    }

    private ResponseEntity<ApiErrorResponse> respond(HttpStatus status, String code, HttpServletRequest request) {
        Locale locale = Locale.forLanguageTag(languages.resolve(request.getParameter("lang")));
        String message = messages.getMessage("error." + code, null, locale);
        return ResponseEntity.status(status).body(new ApiErrorResponse(new ApiError(code, message)));
    }
}
