package com.hiddengyeongbuk.backend.catalog.course.dto;

import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.lang.Nullable;

// shareUrl 필드는 두지 않는다 — 공유 링크는 프론트가 자기 라우팅 기준으로 조립한다.
// 백엔드가 프론트 경로를 알게 하면 라우트가 바뀔 때마다 어긋난다(실제로 어긋났었음, FR-C-06).
public record CourseResponse(
        int rank,
        double score,
        Breakdown breakdown,
        Long hubId,
        double totalDistanceKm,
        int regionCount,
        List<DayResponse> days) {

    /** 체류 적합도(stay)는 없다 — 점수에서 빠져 제약으로 갔다(ADR-021). */
    public record Breakdown(double interest, double access, double dispersion, double completeness) {}

    public record DayResponse(int day, List<CoursePlaceResponse> places, @Nullable LodgingResponse lodging) {}

    /** titleLocal은 국문 이름이다. 국문 요청이거나 국문이 없으면 null이다. */
    public record CoursePlaceResponse(
            int order,
            Long placeId,
            @Schema(implementation = PlaceType.class) String placeType,
            @Nullable String title,
            @Nullable String titleLocal,
            @Nullable BigDecimal lat,
            @Nullable BigDecimal lng) {}

    public record LodgingResponse(Long placeId, @Nullable String title, @Nullable String titleLocal) {}
}
