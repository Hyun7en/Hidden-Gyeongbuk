package com.hiddengyeongbuk.backend.ingest;

import com.hiddengyeongbuk.backend.domain.place.FestivalDetail;
import com.hiddengyeongbuk.backend.domain.place.FestivalDetailRepository;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceImage;
import com.hiddengyeongbuk.backend.domain.place.PlaceImageRepository;
import com.hiddengyeongbuk.backend.domain.place.PlaceType;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * place에 딸린 사진과 축제 기간을 쓴다. 트랜잭션을 따로 열지 않고 {@link MergeWriter#write}의
 * 트랜잭션에 참여한다 — 그룹 하나가 통째로 커밋되거나 통째로 되돌아가야 한다.
 */
@Component
class PlaceExtrasWriter {

    private final PlaceImageRepository placeImageRepository;
    private final FestivalDetailRepository festivalDetailRepository;

    PlaceExtrasWriter(PlaceImageRepository placeImageRepository, FestivalDetailRepository festivalDetailRepository) {
        this.placeImageRepository = placeImageRepository;
        this.festivalDetailRepository = festivalDetailRepository;
    }

    /**
     * 추가 사진을 {@code place_image}로 정규화한다. 소스가 준 순서를 그대로 {@code sort_order}에 넣는다 —
     * 무엇이 대표 사진인지 판정할 근거가 우리에게 없으므로 순서를 재정의하지 않는다.
     *
     * <p><b>매번 지우고 다시 넣는다.</b> 목록이 줄었을 때(소스가 사진을 내렸을 때) 남은 행을
     * 지울 다른 경로가 없기 때문이다. 무료 로컬 연산이라 아낄 이유도 없다.
     *
     * <p><b>delete 직후 flush()가 필수다.</b> 안 하면 Hibernate가 insert를 먼저 내보내
     * {@code UNIQUE(place_id, image_url)} 위반이 난다 — 같은 URL이 그대로 다시 들어오는 것이
     * 정상 경로라 반드시 걸린다. (구 태그 재부여에서 이미 겪은 함정이다.)
     *
     * <p>URL은 {@link StagingValues#httpsImageUrl}로 https에 맞춘다 — first_image와 같은 이유다.
     *
     * <p><b>한 언어만 쓰지 않고 그룹 전체를 합친다.</b> 좌표·전화번호 같은 단일 값은 "앵커에
     * 없으면 다른 언어에서 가져온다"(결측 보완)로 충분하지만, 사진은 <b>목록</b>이라 같은 규칙을
     * 쓰면 한쪽을 통째로 버리게 된다. 국문·영문은 contentId가 다른 별개 레코드라 사진 목록도
     * 다르다 — 2026-08-20 실측: 두 언어 다 사진이 있는 82곳 중 <b>49곳(60%)이 개수부터 달랐다.</b>
     *
     * <p>중복은 URL 문자열로 거른다. 같은 사진이 다른 경로로 오면 못 거르지만, 그건 비슷한 장이
     * 둘 보이는 정도라 사진을 통째로 잃는 것보다 가볍다.
     */
    void applyImages(Place place, List<StagingPlace> group) {
        // 언어별 목록을 합친다. 앵커(기준 언어)가 앞이라 국문 사진이 먼저 오고 다른 언어의
        // 추가분이 뒤에 붙는다.
        List<String> urls = group.stream()
                .map(StagingPlace::getDetailImages)
                .filter(raw -> raw != null && !raw.isBlank())
                .flatMap(raw -> java.util.Arrays.stream(raw.split("\n")))
                .map(StagingValues::httpsImageUrl)
                .filter(url -> url != null && !url.isBlank())
                .distinct()
                .toList();

        List<PlaceImage> existing = placeImageRepository.findByPlaceIdOrderBySortOrder(place.getId());
        if (existing.isEmpty() && urls.isEmpty()) {
            return;
        }
        placeImageRepository.deleteAll(existing);
        placeImageRepository.flush();

        int order = 0;
        for (String url : urls) {
            placeImageRepository.save(PlaceImage.builder()
                    .place(place)
                    .imageUrl(url)
                    .sortOrder(order++)
                    .build());
        }
    }

    /**
     * 축제 개최 기간을 {@code festival_detail}로 옮긴다. 추천의 <b>유일한 계절 반영 근거</b>다
     * (추천 알고리즘 §4.7) — 여행 기간에 안 열리는 축제를 후보에서 빼고, 겹치면 사전점수에 가산한다.
     *
     * <p><b>날짜가 없으면 행을 만들지 않는다.</b> 결측을 "안 열린다"로 읽으면 수집된 콘텐츠를
     * 근거 없이 잃고, "열린다"로 읽으면 닫힌 축제를 일정에 넣는다. 모르는 것은 판단하지 않는
     * 쪽이 맞고, 행이 없으면 추천이 일반 장소처럼 다룬다(ADR-021).
     *
     * <p>축제가 아니게 됐거나 날짜가 사라지면 기존 행을 지운다 — 안 지우면 낡은 기간이 남는다.
     *
     * <p><b>{@code @MapsId}라 ID를 직접 세팅하지 않는다.</b> 연관 엔티티만 넣으면 자동으로
     * 채워지며, 직접 넣으면 merge가 update를 시도하다 낙관적 락 예외가 난다(CLAUDE.md 함정).
     */
    void applyFestivalPeriod(Place place, List<StagingPlace> group) {
        boolean festival = place.getPlaceType() == PlaceType.EV;
        LocalDate start = festival ? StagingValues.first(group, StagingPlace::getEventStartDate) : null;
        LocalDate end = festival ? StagingValues.first(group, StagingPlace::getEventEndDate) : null;

        Optional<FestivalDetail> existing = festivalDetailRepository.findById(place.getId());
        if (start == null || end == null) {
            existing.ifPresent(festivalDetailRepository::delete);
            return;
        }

        FestivalDetail detail = existing.orElseGet(
                () -> FestivalDetail.builder().place(place).build());
        detail.setStartDate(start);
        detail.setEndDate(end);
        festivalDetailRepository.save(detail);
    }
}
