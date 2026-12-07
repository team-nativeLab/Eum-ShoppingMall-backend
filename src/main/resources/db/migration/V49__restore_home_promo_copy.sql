-- 홈 프로모션 문구를 홈 API 연결 전 목업 문구로 복원한다.
-- JSON 배열 순서는 고객 홈의 카드 이미지 순서이며, 이미지·톤·이동 경로·ID는 그대로 둔다.
UPDATE site_setting
SET value_json = CAST(JSON_SET(
        CAST(value_json AS JSON),
        '$.promoBanners[0].title', JSON_ARRAY('현장을 위한', '맞춤 안전 솔루션'),
        '$.promoBanners[0].description', CONCAT('공간과 환경에 맞는', CHAR(10), '최적의 솔루션을 제안합니다.'),
        '$.promoBanners[1].title', JSON_ARRAY('작은 변화가', '큰 안전을 만듭니다.'),
        '$.promoBanners[1].description', CONCAT('안전맛집이 제안하는', CHAR(10), '안전 솔루션을 경험해 보십시오.'),
        '$.promoBanners[2].title', JSON_ARRAY('지속 가능한', '안전의 가치'),
        '$.promoBanners[2].description', CONCAT('지금도, 더 안전한 내일을 위해', CHAR(10), '안전맛집이 함께합니다.')
    ) AS CHAR),
    updated_at = CURRENT_TIMESTAMP(6)
WHERE setting_key = 'home-layout'
  AND JSON_TYPE(JSON_EXTRACT(CAST(value_json AS JSON), '$.promoBanners')) = 'ARRAY'
  AND JSON_LENGTH(JSON_EXTRACT(CAST(value_json AS JSON), '$.promoBanners')) >= 3;
