package com.hiddengyeongbuk.backend.catalog.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.hiddengyeongbuk.backend.catalog.Difficulty;
import com.hiddengyeongbuk.backend.catalog.TranslationLookup;
import com.hiddengyeongbuk.backend.domain.hub.Hub;
import com.hiddengyeongbuk.backend.domain.hub.HubRepository;
import com.hiddengyeongbuk.backend.domain.place.FestivalDetail;
import com.hiddengyeongbuk.backend.domain.place.FestivalDetailRepository;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.region.Region;
import com.hiddengyeongbuk.backend.domain.region.RegionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 추천 응답의 {@code festivalDuringTrip} — 여행 날짜와 겹치는 축제가 추천 범위 안에 있는지. */
class FestivalDuringTripTest {

    private static final LocalDate START = LocalDate.of(2027, 1, 24);
    private static final LocalDate END = LocalDate.of(2027, 1, 25);

    private final Region region = Region.builder().id(3L).build();

    private Place place(long id, PlaceType type) {
        return Place.builder()
                .id(id)
                .region(region)
                .placeType(type)
                .lat(BigDecimal.valueOf(36.58))
                .lng(BigDecimal.valueOf(128.68))
                .build();
    }

    private boolean festivalDuringTrip(LocalDate festivalStart, LocalDate festivalEnd, Set<PlaceType> interests) {
        HubRepository hubs = mock(HubRepository.class);
        given(hubs.findById(1L))
                .willReturn(Optional.of(Hub.builder()
                        .id(1L)
                        .lat(BigDecimal.valueOf(36.575))
                        .lng(BigDecimal.valueOf(128.6747))
                        .build()));
        RegionRepository regions = mock(RegionRepository.class);
        given(regions.findAllById(List.of(3L))).willReturn(List.of(region));
        PlaceRepository places = mock(PlaceRepository.class);
        given(places.findByRegionIdIn(anyList()))
                .willReturn(List.of(place(1, PlaceType.HS), place(2, PlaceType.AC), place(9, PlaceType.EV)));
        FestivalDetailRepository festivals = mock(FestivalDetailRepository.class);
        given(festivals.findByPlaceIdIn(anyCollection()))
                .willReturn(List.of(FestivalDetail.builder()
                        .placeId(9L)
                        .startDate(festivalStart)
                        .endDate(festivalEnd)
                        .build()));
        TranslationLookup translations = mock(TranslationLookup.class);
        given(translations.forPlaces(any(), any())).willReturn(Map.of());

        return new CourseRecommendationService(
                        hubs,
                        regions,
                        places,
                        festivals,
                        new CourseAssembler(CourseTestConfig.RULES, CourseTestConfig.PROPERTIES),
                        new CourseScorer(CourseTestConfig.PROPERTIES, CourseTestConfig.RULES),
                        CourseTestConfig.RULES,
                        translations)
                .recommend(1L, List.of(3L), START, END, interests, Difficulty.NORMAL, "ko")
                .festivalDuringTrip();
    }

    @Test
    void 하루라도_겹치는_축제가_있으면_true다() {
        assertThat(festivalDuringTrip(LocalDate.of(2027, 1, 22), START, Set.of())).isTrue();
    }

    @Test
    void 겹치는_축제가_없으면_false다() {
        assertThat(festivalDuringTrip(LocalDate.of(2027, 1, 22), START.minusDays(1), Set.of())).isFalse();
    }

    @Test
    void 날짜를_모르는_축제는_세지_않는다() {
        assertThat(festivalDuringTrip(null, null, Set.of())).isFalse();
    }

    @Test
    void 관심사로_축제를_고르지_않아도_있으면_true다() {
        // 안내 문구가 "이 지역에는 없습니다"라서, 코스에 안 넣은 축제라도 있으면 없다고 하면 안 된다.
        assertThat(festivalDuringTrip(START, END, Set.of(PlaceType.HS))).isTrue();
    }
}
