-- 반품·교환 증빙 사진을 비공개로 저장한다(#286). 비공개 파일은 공개 주소(url) 없이 저장 위치(storage_key)만 남기고,
-- 신청한 회원·관리자가 볼 때마다 몇 분만 유효한 임시 주소를 만들어 내려준다.
-- 고객 업로드는 올릴 때 용도(purpose)를 정하고 그 용도에만 붙일 수 있다. 지금까지 올린 파일은 모두 공개 주소라 REVIEW로 둔다.
ALTER TABLE customer_upload
    MODIFY url VARCHAR(500) NULL,
    ADD COLUMN storage_key VARCHAR(200) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER url,
    ADD COLUMN purpose VARCHAR(10) NOT NULL DEFAULT 'REVIEW' AFTER storage_key;

ALTER TABLE order_claim_attachment
    ADD COLUMN storage_key VARCHAR(200) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER url;
