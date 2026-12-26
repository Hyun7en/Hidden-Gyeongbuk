-- 지역 대표 사진. 지금까지는 PK가 가장 작은 장소의 사진을 빌려 와 "이마트 상주점"처럼 대표성이
-- 없는 사진이 걸렸다. 지역마다 직접 고른 한 장을 여기 둔다.
--
-- 사진은 복사하거나 고치지 않고 원본 주소를 그대로 쓴다. NULL이면 예전처럼 장소 사진을 빌려 온다.
ALTER TABLE region
    ADD COLUMN image_url VARCHAR(500) NULL COMMENT '지역 대표 사진. NULL=장소 사진을 빌려 씀' AFTER lng;

UPDATE region
SET image_url = CONCAT('https://tong.visitkorea.or.kr/cms/resource/', CASE ldong_signgu_cd
    WHEN '170' THEN '93/3422993_image2_1.png' -- 안동 월영교
    WHEN '210' THEN '69/3538869_image2_1.jpg' -- 영주 순흥향교
    WHEN '920' THEN '03/3526103_image2_1.jpg' -- 봉화 축서사
    WHEN '760' THEN '92/4110992_image2_1.jpg' -- 영양 일월산
    WHEN '750' THEN '45/3521945_image2_1.jpg' -- 청송 송소 고택
    WHEN '730' THEN '69/3510169_image2_1.JPG' -- 의성 금성산·비봉산
    WHEN '820' THEN '53/4010053_image2_1.jpg' -- 청도 운문산
    WHEN '230' THEN '88/3542188_image2_1.jpg' -- 영천 임고서원
    WHEN '840' THEN '57/2680857_image2_1.bmp' -- 성주 성밖숲
    WHEN '830' THEN '89/3580689_image2_1.jpg' -- 고령 도암서원
    WHEN '770' THEN '55/2917755_image2_1.jpg' -- 영덕 경정리 퇴적암
    WHEN '930' THEN '24/3500524_image2_1.jpg' -- 울진 월송정
    WHEN '940' THEN '48/3520448_image2_1.jpg' -- 울릉 송곳봉
    WHEN '280' THEN '04/3452704_image2_1.jpg' -- 문경 조령제1관문
    WHEN '250' THEN '09/3031109_image2_1.jpg' -- 상주 경천대
END)
WHERE ldong_regn_cd = '47';
