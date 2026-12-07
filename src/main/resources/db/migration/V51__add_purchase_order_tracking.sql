-- 발주 관리(1-1). 발주처마다 발주 수집 마감 기한(1~14일, 기본 2일)과 자동 발주 대상 표시 여부를 두고,
-- 주문 품목마다 발주를 보낸 시각을 남긴다. 기존 발주처는 기본값(2일, 표시 안 함)이 된다.
ALTER TABLE supplier
    ADD COLUMN order_deadline_days INT NOT NULL DEFAULT 2,
    ADD COLUMN auto_order_enabled BIT(1) NOT NULL DEFAULT b'0',
    ADD CONSTRAINT ck_supplier_order_deadline_days CHECK (order_deadline_days BETWEEN 1 AND 14);

-- 발주를 보낸 시각. 보내기 전이면 NULL이다. 아직 보내지 않은 품목만 조건부로 갱신해 같은 품목을 두 번 보내지 않는다.
ALTER TABLE order_item ADD COLUMN purchase_sent_at DATETIME(6) NULL;
