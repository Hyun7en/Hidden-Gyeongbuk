package com.hiddengyeongbuk.backend.ingest;

import com.hiddengyeongbuk.backend.domain.place.StagingPlace;
import java.util.List;

/** Merge가 staging 그룹에서 값을 고르고, place에 넣기 전에 다듬는 규칙. */
final class StagingValues {

    private StagingValues() {}

    /** 그룹에서 처음으로 값이 있는 행의 값. 앵커가 첫 원소라 앵커에 없을 때만 다른 언어 행에서 온다. */
    static <T> T first(List<StagingPlace> group, java.util.function.Function<StagingPlace, T> getter) {
        return group.stream().map(getter).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /**
     * 화면에 낼 수 있는 형태로 정리한 연락처. <b>소스가 이 칸에 전화번호만 넣지 않는다</b> —
     * 영문 축제는 "• 1330 Travel Hotline: +82-2-1330&lt;br&gt;(Korean, English, Japanese,
     * Chinese)" 같은 안내문을 넣는다(2026-08-19 실측 8건, 111~113자).
     *
     * <p>실측한 원문(봉화은어축제, 112자)은 <b>연락처 두 개</b>였다 — 1330 관광통역안내와
     * 축제사무국 번호를 {@code <br>}로 이어 붙였다. 같은 응답의 일반 항목은 15자
     * ({@code +82-54-683-9282})이니, 긴 값은 전화번호가 아니라 안내 블록이다.
     *
     * <p><b>{@code <br>}은 줄바꿈으로 남긴다.</b> 소스가 "여기서 끊어라"를 이미 알려준
     * 자리이므로 그 구분을 버리지 않는다 — 공백으로 이어 붙이면 103자 한 줄이 되어 읽을 수 없다.
     *
     * <p>원문은 {@code staging_place.tel}에 그대로 남는다(ADR-016 — 수집과 해석의 분리).
     * <b>전화번호를 골라내려 들지는 않는다</b> — 무엇이 번호이고 무엇이 설명인지 판정하는
     * 규칙을 우리가 소유하면 근거도 우리가 대야 한다. 잘라내지도 않는다(컬럼이 255자로 충분하다).
     */
    static String displayableTel(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replaceAll("(?i)<br\\s*/?>", "\n")   // 소스가 끊으라고 한 자리
                .replaceAll("<[^>]*>", " ")                      // 나머지 태그는 지운다
                .replaceAll("[ \\t]+", " ")                       // 줄 안의 공백만 정리
                .replaceAll(" *\n *", "\n")                      // 줄 경계의 공백 제거
                .replaceAll("\n{2,}", "\n")                      // 빈 줄 접기
                .trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * 이미지 URL을 https로 맞춘다. <b>소스가 같은 호스트를 http와 https로 섞어 준다</b> —
     * 2026-08-19 실측으로 place 1,305건 중 685건(52.5%)이 {@code http://tong.visitkorea.or.kr}이고
     * 486건이 같은 호스트의 https였다.
     *
     * <p><b>이걸 그대로 두면 배포에서만 깨진다.</b> 로컬 개발은 http로 뜨니 이미지가 보이지만,
     * 배포는 https라 브라우저가 mixed content로 막아 카드 절반이 빈 이미지가 된다. 개발 중에는
     * 구조적으로 드러나지 않는 종류의 고장이라 수집 단계에서 미리 맞춰 둔다.
     *
     * <p>바꿔도 안전한 근거는 <b>같은 URL이 https에서도 동일하게 응답한다</b>는 것이다(실측:
     * 양쪽 200, {@code Content-Length} 481,259로 바이트까지 동일). 원문은 {@code staging_place}에
     * 그대로 남으므로 판단이 틀렸다면 이 메서드만 되돌리고 Merge를 다시 돌리면 된다.
     *
     * <p>호스트를 가리지 않고 http 전체를 올린다 — 지금 소스가 tong.visitkorea.or.kr 하나뿐이고,
     * 허용 목록을 두면 소스가 호스트를 바꿀 때 조용히 http로 되돌아간다.
     */
    static String httpsImageUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.regionMatches(true, 0, "http://", 0, 7) ? "https://" + trimmed.substring(7) : trimmed;
    }
}
