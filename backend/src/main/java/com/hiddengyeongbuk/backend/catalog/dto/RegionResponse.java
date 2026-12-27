package com.hiddengyeongbuk.backend.catalog.dto;

import java.math.BigDecimal;
import org.springframework.lang.Nullable;

/** 지역 목록 항목(API 명세서 §2.2). 소개 글(description)은 목록에 없고 상세에서만 준다. */
public record RegionResponse(
        Long regionId,
        String name,
        /** 국문 이름. 국문 요청이거나 국문이 없으면 null이다. */
        @Nullable String nameLocal,
        Long hubId,
        @Nullable BigDecimal lat,
        @Nullable BigDecimal lng,
        @Nullable String firstImage,
        @Nullable String resolvedLang) {}
