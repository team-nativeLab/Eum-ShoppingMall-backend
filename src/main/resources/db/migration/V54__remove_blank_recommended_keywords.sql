-- 추천 검색어(2-3)에서 빈 문자열·공백뿐인 검색어를 지운다. 남은 검색어의 순서는 그대로다. 빈 값이 없으면 바꾸지 않는다.
-- API는 빈 검색어를 저장하지 않지만(@NotBlank), API를 거치지 않고 넣은 값("")이 남아 있을 수 있다.
-- UPDATE 안에서 같은 행의 JSON_TABLE을 읽으면 MySQL 8.4가 빈 문서로 평가하는 경우가 있어, 결과를 세션 변수로 먼저 계산한다.
SET SESSION group_concat_max_len = 1000000;

SET @blank_keywords = (
    SELECT COUNT(*)
    FROM site_setting s,
         JSON_TABLE(CAST(s.value_json AS JSON), '$.keywords[*]' COLUMNS (keyword VARCHAR(100) PATH '$')) k
    WHERE s.setting_key = 'recommended-keywords' AND JSON_VALID(s.value_json)
      AND (k.keyword IS NULL OR TRIM(k.keyword) = ''));

-- JSON_QUOTE가 따옴표·역슬래시를 이스케이프하므로 이어 붙인 결과도 올바른 JSON이다.
SET @kept_keywords = (
    SELECT CONCAT('{"keywords":[', COALESCE(GROUP_CONCAT(JSON_QUOTE(k.keyword) ORDER BY k.ord SEPARATOR ','), ''), ']}')
    FROM site_setting s,
         JSON_TABLE(CAST(s.value_json AS JSON), '$.keywords[*]'
                    COLUMNS (ord FOR ORDINALITY, keyword VARCHAR(100) PATH '$')) k
    WHERE s.setting_key = 'recommended-keywords' AND JSON_VALID(s.value_json)
      AND TRIM(k.keyword) <> '');

UPDATE site_setting
SET value_json = @kept_keywords,
    updated_at = TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))
WHERE setting_key = 'recommended-keywords' AND @blank_keywords > 0 AND JSON_VALID(@kept_keywords);

-- 같은 연결을 앱이 이어서 쓸 수 있으므로 세션 변수를 비운다.
SET @blank_keywords = NULL, @kept_keywords = NULL;
