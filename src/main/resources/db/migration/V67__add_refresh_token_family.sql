-- 로그인 세션(토큰 계열)을 남겨 로그아웃하면 그 세션에서 재발급된 Refresh 토큰을 모두 폐기한다(#298).
-- 이미 있는 토큰은 하나씩 별도 계열로 본다(지금까지처럼 로그아웃하면 그 토큰만 지워진다).
ALTER TABLE refresh_token ADD COLUMN family_id VARCHAR(36) NULL;
UPDATE refresh_token SET family_id = UUID() WHERE family_id IS NULL;
ALTER TABLE refresh_token MODIFY family_id VARCHAR(36) NOT NULL;
CREATE INDEX ix_refresh_token_family ON refresh_token (family_id);
