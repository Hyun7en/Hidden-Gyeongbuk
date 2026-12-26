package com.hiddengyeongbuk.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.hiddengyeongbuk.backend.catalog.dto.RegionResponse;
import com.hiddengyeongbuk.backend.domain.hub.Hub;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.region.Region;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/** 지역 사진: 고른 사진이 목록과 상세에서 같은 첫 장이고, 없으면 장소 사진을 빌린다. H2에서 돌린다. */
@DataJpaTest
@Import(RegionQueryService.class)
@TestPropertySource(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
class RegionImageTest {

    private static final String CHOSEN = "https://example.test/chosen.jpg";

    @Autowired
    private EntityManager em;

    @Autowired
    private RegionQueryService service;

    private Hub hub;

    @BeforeEach
    void seed() {
        hub = Hub.builder().code("RI_HUB").lat(BigDecimal.ONE).lng(BigDecimal.ONE).build();
        em.persist(hub);
    }

    @Test
    void 고른_사진이_목록과_상세의_첫_장이고_두_번_나오지_않는다() {
        Long id = region("901", CHOSEN, "a.jpg", CHOSEN, "b.jpg", "c.jpg");

        assertThat(service.list(null, "ko")).extracting(RegionResponse::firstImage).containsExactly(CHOSEN);
        assertThat(service.getDetail(id, "ko").images()).containsExactly(CHOSEN, "a.jpg", "b.jpg");
    }

    @Test
    void 고른_사진이_없는_지역은_첫_장소의_사진을_빌린다() {
        region("901", CHOSEN, "a.jpg");
        Long id = region("902", null, null, "", "x.jpg", "y.jpg");
        region("903", null);

        assertThat(service.list(null, "ko"))
                .extracting(RegionResponse::firstImage)
                .containsExactly(CHOSEN, "x.jpg", null);
        assertThat(service.getDetail(id, "ko").images()).containsExactly("x.jpg", "y.jpg");
    }

    private Long region(String code, String imageUrl, String... placeImages) {
        Region region = Region.builder()
                .ldongRegnCd("47")
                .ldongSignguCd(code)
                .hub(hub)
                .imageUrl(imageUrl)
                .build();
        em.persist(region);
        for (String image : placeImages) {
            em.persist(Place.builder().region(region).placeType(PlaceType.HS).firstImage(image).build());
        }
        em.flush();
        return region.getId();
    }
}
