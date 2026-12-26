package com.hiddengyeongbuk.backend.catalog;

import com.hiddengyeongbuk.backend.catalog.dto.RegionDetailResponse;
import com.hiddengyeongbuk.backend.catalog.dto.RegionResponse;
import com.hiddengyeongbuk.backend.domain.place.Place;
import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.region.Region;
import com.hiddengyeongbuk.backend.domain.region.RegionRepository;
import com.hiddengyeongbuk.backend.domain.region.RegionTranslation;
import com.hiddengyeongbuk.backend.domain.region.RegionTranslationRepository;
import com.hiddengyeongbuk.backend.support.LanguageRegistry;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 지역 조회(API 명세서 §2.2). {@code @Cacheable}이 프록시 기반이라 컨트롤러와 분리했다.
 */
@Service
@Transactional(readOnly = true)
public class RegionQueryService {

    /** 지역 상세에 싣는 이미지 개수. */
    private static final int REGION_IMAGE_LIMIT = 3;

    private final RegionRepository regionRepository;
    private final RegionTranslationRepository regionTranslationRepository;
    private final PlaceRepository placeRepository;

    public RegionQueryService(
            RegionRepository regionRepository,
            RegionTranslationRepository regionTranslationRepository,
            PlaceRepository placeRepository) {
        this.regionRepository = regionRepository;
        this.regionTranslationRepository = regionTranslationRepository;
        this.placeRepository = placeRepository;
    }

    /**
     * 인구감소지역 목록. {@code active=true}인 지역만 반환한다 — 지정이 해제된 지역은
     * 데이터를 지우지 않고 플래그만 내리므로, 여기서 걸러야 한다(NFR-06).
     *
     * <p>{@code hubId}를 받으면 그 거점 소속 지역을 상단에 우선 정렬한다(ADR-019). 제외가
     * 아니라 정렬인 이유는, 거점을 골라도 다른 지역을 못 보게 막을 이유가 없어서다.
     */
    @Cacheable("regions")
    public List<RegionResponse> list(Long hubId, String lang) {
        Map<Long, RegionTranslation> requested = byRegionId(lang);
        Map<Long, RegionTranslation> base =
                LanguageRegistry.BASE.equals(lang) ? requested : byRegionId(LanguageRegistry.BASE);

        List<Region> regions = regionRepository.findByActiveTrue();
        Map<Long, String> images = representativeImages(regions);

        return regions.stream()
                .sorted(hubPriority(hubId))
                .map(region -> toResponse(
                        region,
                        requested.get(region.getId()),
                        base.get(region.getId()),
                        images.get(region.getId())))
                .toList();
    }

    /**
     * 지역별 대표 이미지 — 직접 고른 사진({@link Region#getImageUrl()})을 쓰고, 없는 지역만 그 지역
     * 장소의 이미지를 하나 빌려온다(API 명세서 §2.2).
     *
     * <p>빌려올 때는 <b>PK가 가장 작은 장소</b>를 고른다 — 이 응답이 캐시되므로 호출마다 다른
     * 사진이 나오지 않게 결정적이어야 한다. 지역마다 따로 조회하면 N+1이라 한 번에 읽어 접는다.
     */
    private Map<Long, String> representativeImages(List<Region> regions) {
        Map<Long, String> images = regions.stream()
                .filter(r -> r.getImageUrl() != null)
                .collect(Collectors.toMap(Region::getId, Region::getImageUrl));
        List<Long> missing =
                regions.stream().map(Region::getId).filter(id -> !images.containsKey(id)).toList();
        if (!missing.isEmpty()) {
            placeRepository.findByRegionIdIn(missing).stream()
                    .filter(p -> p.getFirstImage() != null && !p.getFirstImage().isBlank())
                    .sorted(Comparator.comparing(Place::getId))
                    .forEach(p -> images.putIfAbsent(p.getRegion().getId(), p.getFirstImage()));
        }
        return images;
    }

    /**
     * 지역 상세(API 명세서 §2.5). 소개 글은 요청 언어 → 기준 언어 순으로 폴백한다.
     *
     * <p>{@code images}의 첫 장은 목록과 같은 대표 사진이고, 나머지는 그 지역 장소의 이미지다.
     * 대표 사진도 어느 장소의 이미지라 겹칠 수 있어 중복을 뺀다.
     */
    @Cacheable("regionDetail")
    public RegionDetailResponse getDetail(Long regionId, String lang) {
        Region region = regionRepository
                .findById(regionId)
                .filter(Region::isActive)
                .orElseThrow(() -> new RegionNotFoundException(regionId));

        RegionTranslation requested =
                regionTranslationRepository.findByRegionIdAndLang(regionId, lang).orElse(null);
        RegionTranslation base = LanguageRegistry.BASE.equals(lang)
                ? requested
                : regionTranslationRepository
                        .findByRegionIdAndLang(regionId, LanguageRegistry.BASE)
                        .orElse(null);
        RegionTranslation chosen = requested != null ? requested : base;

        Stream<String> placeImages = placeRepository.findByRegionIdIn(List.of(regionId)).stream()
                .sorted(Comparator.comparing(Place::getId))
                .map(Place::getFirstImage);
        List<String> images = Stream.concat(Stream.ofNullable(region.getImageUrl()), placeImages)
                .filter(url -> url != null && !url.isBlank())
                .distinct()
                .limit(REGION_IMAGE_LIMIT)
                .toList();

        return new RegionDetailResponse(
                region.getId(),
                chosen != null ? chosen.getName() : null,
                nameLocal(requested, base),
                region.getHub().getId(),
                region.getLat(),
                region.getLng(),
                chosen != null ? chosen.getDescription() : null,
                images,
                chosen != null ? chosen.getLang() : null);
    }

    /** 거점 소속을 앞으로, 그 안에서는 PK 순으로 — 정렬이 결정적이어야 캐시 결과가 안정적이다. */
    private static Comparator<Region> hubPriority(Long hubId) {
        if (hubId == null) {
            return Comparator.comparing(Region::getId);
        }
        return Comparator.comparing((Region r) -> !hubId.equals(r.getHub().getId()))
                .thenComparing(Region::getId);
    }

    private Map<Long, RegionTranslation> byRegionId(String lang) {
        return regionTranslationRepository.findByLang(lang).stream()
                .collect(Collectors.toMap(RegionTranslation::getRegionId, Function.identity(), (a, b) -> a));
    }

    /** 국문 이름. 국문 요청이면 두 행이 같은 객체이고, 이때와 국문 행이 없을 때는 null이다. */
    private static String nameLocal(RegionTranslation requested, RegionTranslation base) {
        return base != null && base != requested ? base.getName() : null;
    }

    private static RegionResponse toResponse(
            Region region, RegionTranslation requested, RegionTranslation base, String firstImage) {
        RegionTranslation chosen = requested != null ? requested : base;
        return new RegionResponse(
                region.getId(),
                chosen != null ? chosen.getName() : null,
                nameLocal(requested, base),
                region.getHub().getId(),
                region.getLat(),
                region.getLng(),
                firstImage,
                chosen != null ? chosen.getLang() : null);
    }
}
