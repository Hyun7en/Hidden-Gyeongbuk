package com.hiddengyeongbuk.backend.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;

import com.hiddengyeongbuk.backend.domain.place.FestivalDetail;
import com.hiddengyeongbuk.backend.domain.place.FestivalDetailRepository;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceImage;
import com.hiddengyeongbuk.backend.domain.place.PlaceImageRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslation;
import com.hiddengyeongbuk.backend.domain.place.PlaceTranslationRepository;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.TranslationSource;
import com.hiddengyeongbuk.backend.domain.region.Region;
import com.hiddengyeongbuk.backend.domain.region.RegionRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.BDDMockito;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Merge가 {@code place_image}·{@code festival_detail}을 채우는 부분.
 *
 * <p>두 테이블은 스키마와 조회 코드만 있고 <b>쓰는 코드가 없어 계속 0행</b>이었다. 그 결과 장소
 * 상세의 사진이 목록이 준 한 장뿐이었고, 축제 날짜 겹침(추천 §4.7이 규정한 유일한 계절 반영
 * 근거)이 한 번도 동작한 적이 없다.
 *
 * <p>여기서 지키는 것은 CLAUDE.md가 함정으로 적어 둔 둘이다 — delete 후 같은 트랜잭션 재삽입 시
 * {@code flush()}, 그리고 {@code @MapsId} 연관에 ID를 직접 세팅하지 않기.
 */
class MergeWriterExtrasTest {

    private static final long PLACE_ID = 7L;

    private final PlaceRepository places = Mockito.mock(PlaceRepository.class);
    private final PlaceTranslationRepository translations = Mockito.mock(PlaceTranslationRepository.class);
    private final StagingPlaceRepository staging = Mockito.mock(StagingPlaceRepository.class);
    private final RegionRepository regions = Mockito.mock(RegionRepository.class);
    private final ContentTypeMapping contentTypes = Mockito.mock(ContentTypeMapping.class);
    private final PlaceImageRepository images = Mockito.mock(PlaceImageRepository.class);
    private final FestivalDetailRepository festivals = Mockito.mock(FestivalDetailRepository.class);

    private final MergeWriter writer = new MergeWriter(
            places, translations, staging, regions, contentTypes, new PlaceExtrasWriter(images, festivals));

    /** lclsSystm1을 직접 주면 분류 폴백 경로를 타지 않는다 — 여기서 보려는 건 그게 아니다. */
    private static StagingPlace row(String lclsSystm1, String detailImages, LocalDate start, LocalDate end) {
        StagingPlace s = StagingPlace.builder()
                .lang("ko")
                .sourceContentId("c1")
                .sourceTypeId(15)
                .ldongRegnCd("47")
                .ldongSignguCd("170")
                .title("봉화은어축제")
                .lclsSystm1(lclsSystm1)
                .build();
        s.recordImages(detailImages, LocalDateTime.now());
        s.recordEventPeriod(start, end, LocalDateTime.now());
        return s;
    }

    private void stubCommon() {
        Region region = Region.builder().ldongRegnCd("47").ldongSignguCd("170").build();
        BDDMockito.given(regions.findByLdongRegnCdAndLdongSignguCd("47", "170")).willReturn(Optional.of(region));
        BDDMockito.given(places.save(any(Place.class))).willAnswer(inv -> {
            Place p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", PLACE_ID);
            return p;
        });
        BDDMockito.given(translations.findByPlaceIdAndLang(anyLong(), any())).willReturn(Optional.empty());
        BDDMockito.given(images.findByPlaceIdOrderBySortOrder(PLACE_ID)).willReturn(List.of());
        BDDMockito.given(festivals.findById(PLACE_ID)).willReturn(Optional.empty());
    }

    @Test
    void 기계_번역이던_행을_원본으로_모두_바꾼다() {
        stubCommon();
        LocalDateTime before = LocalDateTime.of(2026, 1, 1, 0, 0);
        PlaceTranslation translated = PlaceTranslation.builder()
                .placeId(PLACE_ID)
                .lang("ko")
                .title("번역 제목")
                .overview("번역 설명")
                .addr("번역 주소")
                .source(TranslationSource.TRANSLATE)
                .generatedAt(before)
                .titleLocalizedAt(before)
                .build();
        BDDMockito.given(translations.findByPlaceIdAndLang(PLACE_ID, "ko")).willReturn(Optional.of(translated));
        LocalDateTime modifiedAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        StagingPlace original = StagingPlace.builder()
                .lang("ko")
                .sourceContentId("c1")
                .sourceTypeId(15)
                .ldongRegnCd("47")
                .ldongSignguCd("170")
                .title("원본 제목")
                .overview("원본 설명")
                .addr("원본 주소")
                .lclsSystm1("EV")
                .sourceModifiedAt(modifiedAt)
                .build();

        writer.write(List.of(original));

        assertThat(translated.getTitle()).isEqualTo("원본 제목");
        assertThat(translated.getOverview()).isEqualTo("원본 설명");
        assertThat(translated.getAddr()).isEqualTo("원본 주소");
        assertThat(translated.getSource()).isEqualTo(TranslationSource.OFFICIAL);
        assertThat(translated.getSrcContentId()).isEqualTo("c1");
        assertThat(translated.getSrcModifiedAt()).isEqualTo(modifiedAt);
        assertThat(translated.getGeneratedAt()).isAfter(before);
        assertThat(translated.getTitleLocalizedAt()).isEqualTo(before);
    }

    @Test
    void 사진을_소스가_준_순서대로_담고_https로_올린다() {
        stubCommon();
        writer.write(List.of(row("EV", "http://a/1.jpg\nhttps://a/2.jpg", null, null)));

        ArgumentCaptor<PlaceImage> captor = ArgumentCaptor.forClass(PlaceImage.class);
        BDDMockito.then(images).should(Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(PlaceImage::getImageUrl, PlaceImage::getSortOrder)
                .containsExactly(
                        org.assertj.core.api.Assertions.tuple("https://a/1.jpg", 0),
                        org.assertj.core.api.Assertions.tuple("https://a/2.jpg", 1));
    }

    @Test
    void 기존_사진을_지운_뒤_반드시_flush하고_다시_넣는다() {
        // 같은 URL이 그대로 다시 들어오는 것이 정상 경로라, flush 없이는 Hibernate가 insert를
        // 먼저 내보내 UNIQUE(place_id, image_url) 위반이 난다(CLAUDE.md 함정).
        stubCommon();
        PlaceImage old = PlaceImage.builder().imageUrl("https://a/1.jpg").sortOrder(0).build();
        BDDMockito.given(images.findByPlaceIdOrderBySortOrder(PLACE_ID)).willReturn(List.of(old));

        writer.write(List.of(row("EV", "https://a/1.jpg", null, null)));

        InOrder order = Mockito.inOrder(images);
        order.verify(images).deleteAll(List.of(old));
        order.verify(images).flush();
        order.verify(images).save(any(PlaceImage.class));
    }

    @Test
    void 사진이_없으면_지우지도_넣지도_않는다() {
        stubCommon();
        writer.write(List.of(row("EV", null, null, null)));

        BDDMockito.then(images).should(Mockito.never()).deleteAll(any());
        BDDMockito.then(images).should(Mockito.never()).save(any());
    }

    @Test
    void 축제_기간을_담을_때_ID를_직접_세팅하지_않는다() {
        // @MapsId라 연관 엔티티만 넣으면 자동으로 채워진다. 직접 넣으면 merge가 update를
        // 시도하다 낙관적 락 예외가 난다(CLAUDE.md 함정).
        stubCommon();
        writer.write(List.of(row("EV", null, LocalDate.of(2026, 9, 25), LocalDate.of(2026, 9, 27))));

        ArgumentCaptor<FestivalDetail> captor = ArgumentCaptor.forClass(FestivalDetail.class);
        BDDMockito.then(festivals).should().save(captor.capture());
        assertThat(captor.getValue().getStartDate()).isEqualTo(LocalDate.of(2026, 9, 25));
        assertThat(captor.getValue().getEndDate()).isEqualTo(LocalDate.of(2026, 9, 27));
        assertThat(captor.getValue().getPlace()).isNotNull();
        assertThat(captor.getValue().getPlaceId()).isNull();
    }

    @Test
    void 날짜가_없는_축제는_행을_만들지_않는다() {
        // 결측을 "안 열린다"로 읽으면 콘텐츠를 근거 없이 잃고, "열린다"로 읽으면 닫힌 축제를
        // 일정에 넣는다. 행이 없으면 추천이 일반 장소처럼 다룬다(ADR-021).
        stubCommon();
        writer.write(List.of(row("EV", null, null, null)));

        BDDMockito.then(festivals).should(Mockito.never()).save(any());
    }

    @Test
    void 축제가_아니면_기존_기간_행을_지운다() {
        // 분류가 바뀌었는데 안 지우면 낡은 기간이 남아 추천이 그걸 근거로 판단한다.
        stubCommon();
        FestivalDetail stale = FestivalDetail.builder().startDate(LocalDate.now()).build();
        BDDMockito.given(festivals.findById(PLACE_ID)).willReturn(Optional.of(stale));

        writer.write(List.of(row("NA", null, LocalDate.now(), LocalDate.now())));

        BDDMockito.then(festivals).should().delete(stale);
        BDDMockito.then(festivals).should(Mockito.never()).save(any());
    }

    @Test
    void 언어별_사진을_합치고_중복은_거른다() {
        // 국문·영문은 contentId가 다른 별개 레코드라 사진 목록도 다르다 —
        // 2026-08-20 실측: 두 언어 다 사진이 있는 82곳 중 49곳(60%)이 개수부터 달랐다.
        // 한쪽만 쓰면 그만큼 버린다.
        stubCommon();
        StagingPlace ko = row("EV", "https://a/1.jpg\nhttps://a/2.jpg", null, null);
        StagingPlace en = row("EV", "https://a/2.jpg\nhttps://a/3.jpg", null, null);
        ReflectionTestUtils.setField(en, "lang", "en");
        ReflectionTestUtils.setField(en, "sourceContentId", "c2");

        writer.write(List.of(ko, en));

        ArgumentCaptor<PlaceImage> captor = ArgumentCaptor.forClass(PlaceImage.class);
        BDDMockito.then(images).should(Mockito.times(3)).save(captor.capture());
        // 앵커(국문)가 앞, 영문 추가분이 뒤. 겹치는 2.jpg는 한 번만.
        assertThat(captor.getAllValues())
                .extracting(PlaceImage::getImageUrl)
                .containsExactly("https://a/1.jpg", "https://a/2.jpg", "https://a/3.jpg");
    }

    @Test
    void 국문에_사진이_없어도_영문_사진을_쓴다() {
        // 영문에만 있는 장소(실측 7곳)와, 국문 사진만 비어 있는 경우 둘 다 이 경로다.
        stubCommon();
        StagingPlace ko = row("EV", null, null, null);
        StagingPlace en = row("EV", "https://a/only-en.jpg", null, null);
        ReflectionTestUtils.setField(en, "lang", "en");
        ReflectionTestUtils.setField(en, "sourceContentId", "c2");

        writer.write(List.of(ko, en));

        ArgumentCaptor<PlaceImage> captor = ArgumentCaptor.forClass(PlaceImage.class);
        BDDMockito.then(images).should().save(captor.capture());
        assertThat(captor.getValue().getImageUrl()).isEqualTo("https://a/only-en.jpg");
    }

    @Test
    void 장소_사진_축제기간_번역_staging_순서로_저장한다() {
        stubCommon();
        writer.write(List.of(
                row("EV", "https://a/1.jpg", LocalDate.of(2026, 9, 25), LocalDate.of(2026, 9, 27))));

        InOrder order = Mockito.inOrder(places, images, festivals, translations, staging);
        order.verify(places).save(any(Place.class));
        order.verify(images).save(any(PlaceImage.class));
        order.verify(festivals).save(any(FestivalDetail.class));
        order.verify(translations).save(any(PlaceTranslation.class));
        order.verify(staging).saveAll(any());
    }
}
