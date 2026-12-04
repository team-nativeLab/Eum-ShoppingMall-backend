-- 취소·반품·교환 신청(#258). 신청(order_claim)과 신청 품목(order_claim_item), 첨부 파일 정보(order_claim_attachment)를 둔다.
-- 반품 환불은 결제 일부 취소로 하고, 주문 품목에는 반품을 완료한 수량을 남긴다.
-- 교환은 다른 옵션(같은 상품·같은 가격)을 고를 수 있고, 회수 송장과 교환 상품 발송 송장을 남긴다.
CREATE TABLE order_claim (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    order_no VARCHAR(40) NOT NULL,
    member_id BIGINT NOT NULL,
    type VARCHAR(10) NOT NULL,
    status VARCHAR(12) NOT NULL,
    reason VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    return_method VARCHAR(10) NULL,
    return_recipient VARCHAR(50) NULL,
    return_recipient_phone VARCHAR(30) NULL,
    return_zip_code VARCHAR(10) NULL,
    return_address VARCHAR(200) NULL,
    return_address_detail VARCHAR(200) NULL,
    return_courier VARCHAR(50) NULL,
    return_tracking_number VARCHAR(50) NULL,
    exchange_courier VARCHAR(50) NULL,
    exchange_tracking_number VARCHAR(50) NULL,
    admin_memo VARCHAR(2000) NOT NULL DEFAULT '',
    shipping_fee BIGINT NOT NULL DEFAULT 0,
    refund_amount BIGINT NOT NULL DEFAULT 0,
    refund_points BIGINT NOT NULL DEFAULT 0,
    points_share BIGINT NOT NULL DEFAULT 0,
    coupon_discount_share BIGINT NOT NULL DEFAULT 0,
    shipping_fee_refund BIGINT NOT NULL DEFAULT 0,
    restock BIT(1) NULL,
    refund_status VARCHAR(10) NULL,
    refund_idempotency_key VARCHAR(64) NULL,
    refund_balance_before BIGINT NULL,
    refund_requested_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    personal_data_purged_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_order_claim PRIMARY KEY (id),
    CONSTRAINT fk_order_claim_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_order_claim_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT ck_order_claim_shipping_fee CHECK (shipping_fee >= 0),
    CONSTRAINT ck_order_claim_refund_amount CHECK (refund_amount >= 0),
    CONSTRAINT ck_order_claim_refund_points CHECK (refund_points >= 0),
    CONSTRAINT ck_order_claim_points_share CHECK (points_share >= 0),
    CONSTRAINT ck_order_claim_coupon_discount_share CHECK (coupon_discount_share >= 0),
    CONSTRAINT ck_order_claim_shipping_fee_refund CHECK (shipping_fee_refund >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_order_claim_order ON order_claim (order_id, status);
CREATE INDEX idx_order_claim_member ON order_claim (member_id, id);
CREATE INDEX idx_order_claim_refund ON order_claim (refund_status, refund_requested_at);

CREATE TABLE order_claim_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    claim_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    option_name VARCHAR(100) NOT NULL,
    order_price BIGINT NOT NULL,
    quantity INT NOT NULL,
    exchange_sku_id BIGINT NULL,
    exchange_option_name VARCHAR(100) NULL,
    CONSTRAINT pk_order_claim_item PRIMARY KEY (id),
    CONSTRAINT fk_order_claim_item_claim FOREIGN KEY (claim_id) REFERENCES order_claim (id),
    CONSTRAINT fk_order_claim_item_order_item FOREIGN KEY (order_item_id) REFERENCES order_item (id),
    CONSTRAINT ck_order_claim_item_quantity CHECK (quantity >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 파일 자체는 올리지 않고 이름·형식·크기만 남긴다. 웹 화면과 같이 하나에 6,000,000바이트까지다.
CREATE TABLE order_claim_attachment (
    claim_id BIGINT NOT NULL,
    attachment_order INT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    CONSTRAINT pk_order_claim_attachment PRIMARY KEY (claim_id, attachment_order),
    CONSTRAINT fk_order_claim_attachment_claim FOREIGN KEY (claim_id) REFERENCES order_claim (id),
    CONSTRAINT ck_order_claim_attachment_size_bytes CHECK (size_bytes >= 0 AND size_bytes <= 6000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE order_item
    ADD COLUMN returned_quantity INT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_order_item_returned_quantity CHECK (returned_quantity >= 0 AND returned_quantity <= quantity);

-- PG 응답을 받지 못한 반품 환불을 마무리하는 정기 작업(ClaimRefundScheduler)의 잠금
INSERT INTO scheduler_lock (lock_name, lock_until, lock_owner, last_order_id)
VALUES ('reconcileClaimRefunds', DATE_SUB(CURRENT_TIMESTAMP(6), INTERVAL 1 SECOND), NULL, 0);
