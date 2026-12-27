-- 영덕과 상주의 대표 사진(V9)이 원본 목록에서 빠져, 지금 목록에 있는 그 지역의 다른 사진으로 바꾼다.
UPDATE region
SET image_url = CONCAT('https://tong.visitkorea.or.kr/cms/resource/', CASE ldong_signgu_cd
    WHEN '770' THEN '24/3507124_image2_1.jpg' -- 영덕 대소산봉수대
    WHEN '250' THEN '33/3407833_image2_1.png' -- 상주 경천섬
END)
WHERE ldong_regn_cd = '47'
  AND ldong_signgu_cd IN ('770', '250');
