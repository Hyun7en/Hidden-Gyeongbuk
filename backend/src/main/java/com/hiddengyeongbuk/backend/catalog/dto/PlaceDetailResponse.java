package com.hiddengyeongbuk.backend.catalog.dto;

import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * 장소 상세(API 명세서 §3.2). contentId는 응답에서 제거됐다 — place에 외부 식별자가
 * 더 이상 없고(ERD v0.7), 있더라도 클라이언트에 노출할 이유가 없다.
 */
public record PlaceDetailResponse(
        Long placeId,
        @Schema(implementation = PlaceType.class) String placeType,
        Long regionId,
        @Nullable String title,
        /** 국문 이름. 국문 요청이거나 국문이 없으면 null이다. */
        @Nullable String titleLocal,
        @Nullable String addr,
        /**
         * 현지 표기 주소(한국어). 요청 언어와 무관하게 항상 내려간다 — 택시 기사·현지인에게
         * 보여주는 용도라, 번역된 주소만으로는 실제 이동이 불가능하다(User Persona §4-1).
         */
        @Nullable String addrLocal,
        @Nullable String tel,
        @Nullable BigDecimal lat,
        @Nullable BigDecimal lng,
        @Nullable String overview,
        @Nullable String firstImage,
        List<String> images,
        /** 실제 표시에 사용된 언어. 요청 언어와 다르면 폴백이 일어난 것이다. */
        @Nullable String resolvedLang,
        /** OFFICIAL(해당 언어 서비스 공식) / TRANSLATE(기계 번역) / null(해당 행 없음). */
        @Schema(implementation = TranslationSource.class) @Nullable String translationSource,
        @Nullable FestivalResponse festival) {

    public record FestivalResponse(LocalDate startDate, LocalDate endDate) {}
}
