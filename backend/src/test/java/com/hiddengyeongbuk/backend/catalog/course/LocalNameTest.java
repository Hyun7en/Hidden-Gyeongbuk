package com.hiddengyeongbuk.backend.catalog.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.hiddengyeongbuk.backend.catalog.Difficulty;
import com.hiddengyeongbuk.backend.catalog.PlaceQueryService;
import com.hiddengyeongbuk.backend.catalog.RegionQueryService;
import com.hiddengyeongbuk.backend.catalog.TranslationLookup;
import com.hiddengyeongbuk.backend.catalog.course.dto.CourseResponse;
import com.hiddengyeongbuk.backend.catalog.dto.RegionResponse;
import com.hiddengyeongbuk.backend.domain.hub.Hub;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslation;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import com.hiddengyeongbuk.backend.domain.region.Region;
import com.hiddengyeongbuk.backend.domain.region.RegionTranslation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * 국문 이름({@code titleLocal}, {@code nameLocal})의 규칙. 국문 요청이거나 국문 행이 없으면 null이다.
 *
 * <p>H2에서 돌린다. Flyway(MySQL 전용 DDL)는 끄고 엔티티로 스키마를 만든다.
 */
@DataJpaTest
@Import({
    PlaceQueryService.class,
    RegionQueryService.class,
    TranslationLookup.class,
    CourseRecommendationService.class,
    CourseAssembler.class,
    CourseScorer.class,
    CoursePlanningRules.class
})
@EnableConfigurationProperties(CourseProperties.class)
@TestPropertySource(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
class LocalNameTest {

    private static final LocalDate START = LocalDate.of(2027, 4, 10);

    @Autowired
    private EntityManager em;

    @Autowired
    private PlaceQueryService placeQueryService;

    @Autowired
    private RegionQueryService regionQueryService;

    @Autowired
    private CourseRecommendationService courseRecommendationService;

    private Hub hub;
    private Region region;
    private Region englishOnlyRegion;
    private Place place;
    private Place englishOnlyPlace;

    @BeforeEach
    void seed() {
        hub = Hub.builder().code("LN_HUB").lat(decimal(36.5)).lng(decimal(128.5)).build();
        em.persist(hub);
        region = region("910", "Andong", "안동");
        englishOnlyRegion = region("920", "Yeongju", null);
        place = place(PlaceType.HS, 36.51, "Buseoksa", "부석사");
        englishOnlyPlace = place(PlaceType.HS, 36.52, "Only English", null);
        place(PlaceType.AC, 36.53, "Garam Choyeonjae", "가람초연재");
        em.flush();
        em.clear();
    }

    @Test
    void 영문_요청에는_장소의_국문_이름을_함께_준다() {
        var list = placeQueryService.search(null, Set.of(), "Buseoksa", "en", 0, 20).content();
        assertThat(list).singleElement().satisfies(p -> {
            assertThat(p.title()).isEqualTo("Buseoksa");
            assertThat(p.titleLocal()).isEqualTo("부석사");
            assertThat(p.regionId()).isEqualTo(region.getId());
        });
        assertThat(placeQueryService.getDetail(place.getId(), "en").titleLocal()).isEqualTo("부석사");
        assertThat(placeQueryService.nearby(36.5, 128.5, 10, Set.of(), "en"))
                .extracting(n -> n.place().titleLocal())
                .containsExactly("부석사", null, "가람초연재");
    }

    @Test
    void 국문_요청이거나_국문이_없으면_장소의_국문_이름은_null이다() {
        assertThat(placeQueryService.getDetail(place.getId(), "ko")).satisfies(p -> {
            assertThat(p.title()).isEqualTo("부석사");
            assertThat(p.titleLocal()).isNull();
        });
        assertThat(placeQueryService.search(null, Set.of(), null, "ko", 0, 20).content())
                .allSatisfy(p -> assertThat(p.titleLocal()).isNull());
        assertThat(placeQueryService.getDetail(englishOnlyPlace.getId(), "en").titleLocal())
                .isNull();
    }

    @Test
    void 지역도_같은_규칙을_따른다() {
        assertThat(regionQueryService.list(null, "en"))
                .extracting(RegionResponse::name, RegionResponse::nameLocal)
                .containsExactly(
                        tuple("Andong", "안동"),
                        tuple("Yeongju", null));
        assertThat(regionQueryService.list(null, "ko")).allSatisfy(r -> assertThat(r.nameLocal())
                .isNull());
        assertThat(regionQueryService.getDetail(region.getId(), "en").nameLocal()).isEqualTo("안동");
        assertThat(regionQueryService.getDetail(region.getId(), "ko").nameLocal()).isNull();
        assertThat(regionQueryService.getDetail(englishOnlyRegion.getId(), "en").nameLocal())
                .isNull();
    }

    @Test
    void 추천_결과의_장소와_숙소도_같은_규칙을_따른다() {
        var day = recommend("en");
        assertThat(day.places())
                .extracting(p -> p.title() + "/" + p.titleLocal())
                .containsExactlyInAnyOrder("Buseoksa/부석사", "Only English/null");
        assertThat(day.lodging().titleLocal()).isEqualTo("가람초연재");

        var koreanDay = recommend("ko");
        assertThat(koreanDay.places()).allSatisfy(p -> assertThat(p.titleLocal()).isNull());
        assertThat(koreanDay.lodging().titleLocal()).isNull();
    }

    private CourseResponse.DayResponse recommend(String lang) {
        return courseRecommendationService
                .recommend(
                        hub.getId(), List.of(), START, START.plusDays(1), Set.of(), Difficulty.NORMAL, lang)
                .courses()
                .get(0)
                .days()
                .get(0);
    }

    private Region region(String signguCd, String en, String ko) {
        Region r = Region.builder().ldongRegnCd("47").ldongSignguCd(signguCd).hub(hub).build();
        em.persist(r);
        em.persist(RegionTranslation.builder().regionId(r.getId()).lang("en").name(en).build());
        if (ko != null) {
            em.persist(RegionTranslation.builder().regionId(r.getId()).lang("ko").name(ko).build());
        }
        return r;
    }

    private Place place(PlaceType type, double lat, String en, String ko) {
        Place p = Place.builder()
                .region(region)
                .placeType(type)
                .lat(decimal(lat))
                .lng(decimal(128.5))
                .build();
        em.persist(p);
        translation(p, "en", en);
        if (ko != null) {
            translation(p, "ko", ko);
        }
        return p;
    }

    private void translation(Place p, String lang, String title) {
        em.persist(PlaceTranslation.builder()
                .placeId(p.getId())
                .lang(lang)
                .title(title)
                .source(TranslationSource.OFFICIAL)
                .build());
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value);
    }
}
