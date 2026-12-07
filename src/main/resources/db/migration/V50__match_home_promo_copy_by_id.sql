-- V49의 순서별 갱신을 카드 ID 기준으로 보정한다. 항목이 재정렬되어도 ID에 맞는 문구만 바꾼다.
UPDATE site_setting
SET value_json = CAST(JSON_SET(
        CAST(value_json AS JSON),
        REPLACE(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-1', NULL, '$.promoBanners[*].id')), '.id', '.title'),
        JSON_ARRAY('현장을 위한', '맞춤 안전 솔루션'),
        REPLACE(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-1', NULL, '$.promoBanners[*].id')), '.id', '.description'),
        CONCAT('공간과 환경에 맞는', CHAR(10), '최적의 솔루션을 제안합니다.'),
        REPLACE(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-2', NULL, '$.promoBanners[*].id')), '.id', '.title'),
        JSON_ARRAY('작은 변화가', '큰 안전을 만듭니다.'),
        REPLACE(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-2', NULL, '$.promoBanners[*].id')), '.id', '.description'),
        CONCAT('안전맛집이 제안하는', CHAR(10), '안전 솔루션을 경험해 보십시오.'),
        REPLACE(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-3', NULL, '$.promoBanners[*].id')), '.id', '.title'),
        JSON_ARRAY('지속 가능한', '안전의 가치'),
        REPLACE(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-3', NULL, '$.promoBanners[*].id')), '.id', '.description'),
        CONCAT('지금도, 더 안전한 내일을 위해', CHAR(10), '안전맛집이 함께합니다.')
    ) AS CHAR),
    updated_at = CURRENT_TIMESTAMP(6)
WHERE setting_key = 'home-layout'
  AND JSON_TYPE(JSON_EXTRACT(CAST(value_json AS JSON), '$.promoBanners')) = 'ARRAY'
  AND JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-1', NULL, '$.promoBanners[*].id') IS NOT NULL
  AND JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-2', NULL, '$.promoBanners[*].id') IS NOT NULL
  AND JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-3', NULL, '$.promoBanners[*].id') IS NOT NULL;
