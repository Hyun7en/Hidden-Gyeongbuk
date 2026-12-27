package com.hiddengyeongbuk.backend.catalog.dto;

import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import org.springframework.lang.Nullable;

/**
 * 목록 항목(API 명세서 §6 PlaceSummary). title·addr은 요청 언어로 해석된 값이다.
 * placeType은 언어 중립 대분류 코드이며, 표시 라벨은 {@code GET /api/meta/options}가 준다(§2.3).
 * tags는 폐기됐다 — 분류축이 placeType 하나로 합쳐졌다(ADR-024).
 */
public record PlaceSummaryResponse(
        Long placeId,
        @Schema(implementation = PlaceType.class) String placeType,
        Long regionId,
        @Nullable String title,
        /** 국문 이름. 국문 요청이거나 국문이 없으면 null이다. */
        @Nullable String titleLocal,
        @Nullable String addr,
        @Nullable BigDecimal lat,
        @Nullable BigDecimal lng,
        @Nullable String firstImage) {}
