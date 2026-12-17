-- 1:1 문의 접수 재전송 키(#299). 같은 키로 다시 보내면 처음 접수 건을 돌려주고, 동시에 들어와도 한 건만 남는다.
ALTER TABLE inquiry ADD COLUMN idempotency_key VARCHAR(128) NULL;
CREATE UNIQUE INDEX uk_inquiry_idempotency_key ON inquiry (idempotency_key);
-- 키 없이 같은 내용을 1분 안에 다시 보냈는지 찾을 때 쓴다.
CREATE INDEX ix_inquiry_created_at ON inquiry (created_at);
