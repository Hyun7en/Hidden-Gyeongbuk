package com.hiddengyeongbuk.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.ResolutionStatus;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.ingest.IdentityGrouper;
import com.hiddengyeongbuk.backend.ingest.MergeWriter;
import com.hiddengyeongbuk.backend.ingest.Merger;
import com.hiddengyeongbuk.backend.ingest.StalePlaceSweeper;
import com.hiddengyeongbuk.backend.ingest.SyncLogger;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * 병합이 끝나면 조회·추천 캐시가 비는지. ingest와 catalog는 이벤트로만 이어져 있어, 한쪽만 보는
 * 테스트로는 연결이 끊겨도 드러나지 않는다. 캐시 설정과 무효화 리스너는 운영에서 쓰는 것 그대로다.
 */
class MergeCacheEvictionTest {

    @Test
    void 병합이_끝나면_조회와_추천_캐시가_비워진다() {
        try (var context = new AnnotationConfigApplicationContext(CacheConfig.class, CacheEvictionListener.class)) {
            CacheManager caches = context.getBean(CacheManager.class);
            caches.getCache("placeSearch").put("key", "before");
            caches.getCache("courseRecommend").put("key", "before");

            StagingPlaceRepository staging = mock(StagingPlaceRepository.class);
            given(staging.findByResolutionStatus(ResolutionStatus.MATCHED))
                    .willReturn(List.of(StagingPlace.builder().lang("ko").sourceContentId("1").build()));
            MergeWriter writer = mock(MergeWriter.class);
            given(writer.write(anyList())).willReturn(new MergeWriter.Written(false, 1, false));
            StalePlaceSweeper sweeper = mock(StalePlaceSweeper.class);
            given(sweeper.sweep()).willReturn(new StalePlaceSweeper.Result(0, 0, 0, 0));

            new Merger(
                            staging,
                            mock(PlaceRepository.class),
                            new IdentityGrouper(),
                            writer,
                            sweeper,
                            mock(SyncLogger.class),
                            context)
                    .merge();

            assertThat(caches.getCache("placeSearch").get("key")).isNull();
            assertThat(caches.getCache("courseRecommend").get("key")).isNull();
        }
    }
}
