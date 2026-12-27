-- 영덕과 상주의 대표 사진(V9)이 원본 목록에서 빠져, 지금 목록에 있는 같은 곳의 사진으로 바꾼다.
UPDATE region
SET image_url = CONCAT('https://tong.visitkorea.or.kr/cms/resource/', CASE ldong_signgu_cd
    WHEN '770' THEN '96/4270696_image2_1.jpg' -- 영덕 경정리 백악기 퇴적암
    WHEN '250' THEN '10/4167710_image2_1.jpg' -- 상주 경천대
END)
WHERE ldong_regn_cd = '47'
  AND ldong_signgu_cd IN ('770', '250');
