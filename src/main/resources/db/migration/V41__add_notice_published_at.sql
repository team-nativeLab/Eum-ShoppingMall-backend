-- 공지 예약 게시(#231). 비어 있으면 등록하자마자 게시한 공지다(이미 있는 공지 포함).
ALTER TABLE notice ADD COLUMN published_at DATETIME(6) NULL;
