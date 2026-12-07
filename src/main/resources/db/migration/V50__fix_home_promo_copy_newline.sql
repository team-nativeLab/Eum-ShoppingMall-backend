-- 홈 프로모션 세 카드의 제목·설명을 카드 ID로 찾아 다시 넣는다.
-- V49는 설명의 줄바꿈을 CHAR(10)으로 붙였다. CHAR()는 binary 문자열을 돌려주므로 설명이 글자가 아닌 "base64:type15:..." 값으로 저장된다.
-- 여기서는 CHAR(10 USING utf8mb4)로 줄을 잇는다. V49는 카드 위치로 문구를 넣었으므로 카드 순서가 다르면 다른 카드에 들어간다. 그래서 ID로 찾는다.
-- 없는 ID는 건너뛴다. 제목·설명 말고는(카드 ID, 이미지, 톤, 이동 경로, 카드 순서, 다른 홈 편성 값) 바꾸지 않는다.
-- 저장 시각은 앱과 같이 한국 시간으로 적는다(DB 세션 시간대와 상관없이).
SET @promo_updated_at = TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6));

-- 설계도 이미지 카드
SET @promo_card = (SELECT SUBSTRING_INDEX(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-1', NULL,
        '$.promoBanners[*].id')), '.id', 1) FROM site_setting WHERE setting_key = 'home-layout');
UPDATE site_setting
SET value_json = JSON_SET(CAST(value_json AS JSON),
        CONCAT(@promo_card, '.title'), JSON_ARRAY('현장을 위한', '맞춤 안전 솔루션'),
        CONCAT(@promo_card, '.description'), CONCAT_WS(CHAR(10 USING utf8mb4), '공간과 환경에 맞는', '최적의 솔루션을 제안합니다.')),
    updated_at = @promo_updated_at
WHERE setting_key = 'home-layout' AND @promo_card IS NOT NULL;

-- 콘크리트 공간 이미지 카드
SET @promo_card = (SELECT SUBSTRING_INDEX(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-2', NULL,
        '$.promoBanners[*].id')), '.id', 1) FROM site_setting WHERE setting_key = 'home-layout');
UPDATE site_setting
SET value_json = JSON_SET(CAST(value_json AS JSON),
        CONCAT(@promo_card, '.title'), JSON_ARRAY('작은 변화가', '큰 안전을 만듭니다.'),
        CONCAT(@promo_card, '.description'), CONCAT_WS(CHAR(10 USING utf8mb4), '안전맛집이 제안하는', '안전 솔루션을 경험해 보십시오.')),
    updated_at = @promo_updated_at
WHERE setting_key = 'home-layout' AND @promo_card IS NOT NULL;

-- 숲 이미지 카드
SET @promo_card = (SELECT SUBSTRING_INDEX(JSON_UNQUOTE(JSON_SEARCH(CAST(value_json AS JSON), 'one', 'mock-promo-3', NULL,
        '$.promoBanners[*].id')), '.id', 1) FROM site_setting WHERE setting_key = 'home-layout');
UPDATE site_setting
SET value_json = JSON_SET(CAST(value_json AS JSON),
        CONCAT(@promo_card, '.title'), JSON_ARRAY('지속 가능한', '안전의 가치'),
        CONCAT(@promo_card, '.description'), CONCAT_WS(CHAR(10 USING utf8mb4), '지금도, 더 안전한 내일을 위해', '안전맛집이 함께합니다.')),
    updated_at = @promo_updated_at
WHERE setting_key = 'home-layout' AND @promo_card IS NOT NULL;

-- 같은 연결을 앱이 이어서 쓸 수 있으므로 세션 변수를 비운다.
SET @promo_card = NULL, @promo_updated_at = NULL;
