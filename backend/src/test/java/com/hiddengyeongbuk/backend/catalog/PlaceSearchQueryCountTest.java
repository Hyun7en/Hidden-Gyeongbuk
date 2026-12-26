package com.hiddengyeongbuk.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.hiddengyeongbuk.backend.domain.hub.Hub;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslation;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import com.hiddengyeongbuk.backend.domain.region.Region;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * 장소 목록 조회가 페이지에 담기는 장소 수와 무관하게 SQL 3개(페이지·전체 개수·번역)로 끝나는지.
 *
 * <p>번역을 장소별로 조회하면 페이지 크기만큼 쿼리가 늘어난다(N+1). {@link TranslationLookup#forPlaces}가
 * 페이지의 장소 id로 IN 쿼리 한 번에 가져오는 것이 이 숫자를 지킨다.
 *
 * <p>H2에서 돌린다 — Flyway(MySQL 전용 DDL)는 끄고 엔티티로 스키마를 만든다. 세는 것은 SQL 개수라
 * DB 종류와 무관하다. 결과가 한 페이지에 다 들어가면 Spring Data가 개수 쿼리를 생략해 2개가 되므로,
 * 여기서는 항상 페이지가 꽉 차도록(전체 45곳) 데이터를 넣는다.
 */
@DataJpaTest
@Import({PlaceQueryService.class, TranslationLookup.class})
@TestPropertySource(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.generate_statistics=true"
})
class PlaceSearchQueryCountTest {

    private static final int TOTAL_PLACES = 45;

    @Autowired
    private EntityManager em;

    @Autowired
    private PlaceQueryService placeQueryService;

    @BeforeEach
    void seed() {
        Hub hub = Hub.builder().code("QC_HUB").lat(BigDecimal.ONE).lng(BigDecimal.ONE).build();
        em.persist(hub);
        Region[] regions = new Region[3];
        for (int r = 0; r < regions.length; r++) {
            regions[r] = Region.builder().ldongRegnCd("47").ldongSignguCd("9" + r + "0").hub(hub).build();
            em.persist(regions[r]);
        }
        for (int i = 0; i < TOTAL_PLACES; i++) {
            Place place = Place.builder().region(regions[i % regions.length]).placeType(PlaceType.HS).build();
            em.persist(place);
            for (String lang : new String[] {"ko", "en"}) {
                em.persist(PlaceTranslation.builder()
                        .placeId(place.getId())
                        .lang(lang)
                        .title("qc-" + lang + "-" + i)
                        .source(TranslationSource.OFFICIAL)
                        .build());
            }
        }
        em.flush();
        em.clear();
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 20, 40})
    void 목록_조회는_페이지_크기와_무관하게_SQL_3개다(int pageSize) {
        Statistics stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        var page = placeQueryService.search(null, Set.of(), null, "en", 0, pageSize);

        assertThat(page.content()).hasSize(pageSize);
        assertThat(page.content()).allSatisfy(p -> {
            assertThat(p.title()).startsWith("qc-en-");
            assertThat(p.titleLocal()).isEqualTo(p.title().replace("-en-", "-ko-"));
            assertThat(p.regionId()).isNotNull();
        });
        assertThat(stats.getPrepareStatementCount()).isEqualTo(3);
    }
}
