-- 장바구니 담기(POST /api/v1/cart/items)의 선택 Idempotency-Key 기록(3-6). 회원·키마다 하나이며 24시간 보관한다.
CREATE TABLE cart_item_idempotency (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    idempotency_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_cart_item_idempotency PRIMARY KEY (id),
    CONSTRAINT uk_cart_item_idempotency_scope_key UNIQUE (member_id, idempotency_key),
    CONSTRAINT fk_cart_item_idempotency_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_cart_item_idempotency_created_at ON cart_item_idempotency (created_at, id);
