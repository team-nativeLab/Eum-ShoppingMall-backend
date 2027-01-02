-- 관리자 화면이 쓰는 값(#313). 모두 비어 있어도 되는 칸이거나 기본값이 있어, 이전 서버로 되돌려도 그대로 동작한다.

-- 옵션(SKU) 이미지. 업로드 API가 돌려준 주소. 없으면 NULL
ALTER TABLE product_sku ADD COLUMN image_url VARCHAR(500) NULL;

-- 팝업 표시 방식. IMAGE_ONLY(사진만), IMAGE_WITH_TEXT(글 포함).
-- 사진이 있고 제목·본문이 모두 빈 팝업만 IMAGE_ONLY이고, 사진 없는 팝업을 포함한 나머지는 IMAGE_WITH_TEXT다.
ALTER TABLE popup ADD COLUMN display_mode VARCHAR(20) NOT NULL DEFAULT 'IMAGE_WITH_TEXT';

UPDATE popup
SET display_mode = 'IMAGE_ONLY'
WHERE TRIM(COALESCE(image_url, '')) <> ''
  AND TRIM(title) = ''
  AND TRIM(body) = '';

-- 발주처 주소를 나눠 저장한다. 기존 address는 그대로 두고, 값을 짐작해 나누지 않는다.
ALTER TABLE supplier
    ADD COLUMN postal_code VARCHAR(10) NULL,
    ADD COLUMN address1 VARCHAR(200) NULL,
    ADD COLUMN address2 VARCHAR(200) NULL;
