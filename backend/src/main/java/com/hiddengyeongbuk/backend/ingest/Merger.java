package com.hiddengyeongbuk.backend.ingest;

import com.hiddengyeongbuk.backend.domain.place.PlaceRepository;
import com.hiddengyeongbuk.backend.domain.place.ResolutionStatus;
import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import com.hiddengyeongbuk.backend.domain.place.StagingPlaceRepository;
import com.hiddengyeongbuk.backend.domain.sync.SyncPhase;
import com.hiddengyeongbuk.backend.domain.sync.SyncStatus;
import com.hiddengyeongbuk.backend.support.PlaceDataChangedEvent;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * 수집 3단계 — MATCHED 판정된 staging 그룹을 언어 중립 {@code place} 1건 +
 * 언어별 {@code place_translation} 행으로 병합한다(ADR-016, 외부 API 연동 설계서 §2.6.4).
 *
 * <p><b>외부 API를 호출하지 않는다</b> — 자유롭게 재실행할 수 있다.
 *
 * <p>쓰기는 {@link MergeWriter}(별도 빈)가 그룹 단위로 독립 커밋한다. 전체를 트랜잭션 하나로
 * 묶으면 중간의 DB 오류 하나가 rollback-only를 걸어 전량을 날린다.
 */
@Service
public class Merger {

    private static final Logger log = LoggerFactory.getLogger(Merger.class);
    private static final String TARGET = "MATCHED 전체";

    private final StagingPlaceRepository stagingPlaceRepository;
    private final PlaceRepository placeRepository;
    private final IdentityGrouper grouper;
    private final MergeWriter mergeWriter;
    private final StalePlaceSweeper stalePlaceSweeper;
    private final SyncLogger syncLogger;
    private final ApplicationEventPublisher eventPublisher;

    public Merger(
            StagingPlaceRepository stagingPlaceRepository,
            PlaceRepository placeRepository,
            IdentityGrouper grouper,
            MergeWriter mergeWriter,
            StalePlaceSweeper stalePlaceSweeper,
            SyncLogger syncLogger,
            ApplicationEventPublisher eventPublisher) {
        this.stagingPlaceRepository = stagingPlaceRepository;
        this.placeRepository = placeRepository;
        this.grouper = grouper;
        this.mergeWriter = mergeWriter;
        this.stalePlaceSweeper = stalePlaceSweeper;
        this.syncLogger = syncLogger;
        this.eventPublisher = eventPublisher;
    }

    /**
     * @param places 새로 만든 place 수. 이미 있던 그룹은 place를 재사용하므로 여기 세지 않는다
     * @param staleTranslationsRemoved 살아남은 place에서 지운 근거 없는 공식 번역 행 수.
     *     <b>place 수와 따로 센다</b> — 소스가 한 언어만 내린 경우 place는 남고 그 언어 행만
     *     사라지는데, 합쳐 세면 "아무것도 안 지웠다"로 보인다(2026-08-19 실제로 81건이
     *     지워졌는데 로그에는 stalePlacesRemoved=0만 찍혔다)
     * @param stalePlacesRemoved 근거를 잃어 지운 place 수. 재판정으로 그룹 구성이 바뀌면
     *     승자 아닌 place가 남는데, 그게 목록에 중복으로 뜨므로 정리한다(StalePlaceSweeper)
     * @param status data_sync_log에 남긴 것과 같은 판정
     */
    public record Result(
            int places,
            int translations,
            int failed,
            int quarantined,
            int stalePlacesRemoved,
            int staleTranslationsRemoved,
            SyncStatus status) {

        String breakdown() {
            return "places=%d, translations=%d, quarantined=%d, failed=%d, "
                            .formatted(places, translations, quarantined, failed)
                    + "stalePlacesRemoved=%d, staleTranslationsRemoved=%d"
                            .formatted(stalePlacesRemoved, staleTranslationsRemoved);
        }
    }

    public Result merge() {
        return merge(TARGET);
    }

    /** @param target data_sync_log에 남길 이름. 매일 수집은 {@link SyncLogger#DAILY_TARGET}을 넘긴다 */
    public Result merge(String target) {
        LocalDateTime startedAt = LocalDateTime.now();
        try {
            return mergeMatched(target, startedAt);
        } catch (RuntimeException e) {
            syncLogger.record(SyncPhase.MERGE, null, target, startedAt, SyncStatus.FAIL, 0, null, e.getMessage());
            throw e;
        }
    }

    private Result mergeMatched(String target, LocalDateTime startedAt) {
        List<StagingPlace> matched = stagingPlaceRepository.findByResolutionStatus(ResolutionStatus.MATCHED);
        if (matched.isEmpty()) {
            return new Result(0, 0, 0, 0, 0, 0, SyncStatus.SUCCESS);
        }

        long placesBefore = placeRepository.count();

        // Resolver와 같은 결정적 판정을 다시 돌려 그룹을 복원한다 — 판정 결과를 담을 컬럼이
        // resolved_place_id 하나뿐이고 그건 place가 생긴 뒤에야 채울 수 있기 때문이다.
        IdentityGrouper.Grouping grouping = grouper.group(matched);

        int places = 0;
        int translations = 0;
        int failed = 0;
        int quarantined = 0;
        for (List<StagingPlace> group : grouping.groups()) {
            // 그룹 하나의 실패가 나머지를 막지 않도록 격리한다. 실패한 그룹은 resolved_place_id가
            // 안 채워지므로 다음 Merge에서 자동 재시도된다.
            try {
                MergeWriter.Written written = mergeWriter.write(group);
                places += written.placeCreated() ? 1 : 0;
                translations += written.translations();
                quarantined += written.quarantined() ? 1 : 0;
            } catch (RuntimeException e) {
                failed++;
                log.warn("그룹 병합 실패 (앵커 staging id={})", group.get(0).getId(), e);
            }
        }

        // 병합이 끝난 뒤에 쓸어낸다 — 승자 place가 확정되기 전에 지우면 살아 있어야 할 것을 지운다.
        StalePlaceSweeper.Result swept = stalePlaceSweeper.sweep();

        Result result = new Result(
                places, translations, failed, quarantined, swept.deletedPlaces(), swept.deletedTranslations(),
                SyncStatus.of(grouping.groups().size() - failed, failed + (swept.heldPlaces() > 0 ? 1 : 0)));
        log.info(
                "Merge 완료: places={}, translations={}, failed={}, quarantined={}, "
                        + "stalePlacesRemoved={}, staleTranslationsRemoved={}",
                places, translations, failed, quarantined,
                swept.deletedPlaces(), swept.deletedTranslations());
        // quarantined는 실패가 아니라 정상 판정 결과다(lclsSystm1 결측 보류, ADR-024 결과 ⑦).
        // 그래서 내역에만 넣고 실패로 세지 않는다 — 세면 정상 실행이 PARTIAL로 기록된다.
        syncLogger.record(
                SyncPhase.MERGE,
                null,
                target,
                startedAt,
                result.status(),
                grouping.groups().size(),
                result.breakdown()
                        + ", placesBefore=%d, placesAfter=%d".formatted(placesBefore, placeRepository.count()),
                failMessage(failed, swept.heldPlaces()));

        // 조회 캐시가 stale로 남지 않도록 알린다. ingest는 catalog를 직접 참조하지 않으므로
        // 이벤트로만 통신한다.
        if (places > 0 || translations > 0 || swept.deletedPlaces() > 0) {
            eventPublisher.publishEvent(new PlaceDataChangedEvent(this));
        }
        return result;
    }

    private static String failMessage(int failed, int heldPlaces) {
        List<String> reasons = new ArrayList<>();
        if (failed > 0) {
            reasons.add(failed + "건 병합 실패");
        }
        if (heldPlaces > 0) {
            reasons.add("지울 place " + heldPlaces + "건이 전체의 " + StalePlaceSweeper.MAX_DELETE_PERCENT
                    + "%를 넘어 정리하지 않음");
        }
        return reasons.isEmpty() ? null : String.join(", ", reasons);
    }
}
