-- 쿠폰과 적립금(#256). 쿠폰은 관리자가 만든 쿠폰(coupon)과 회원이 받은 쿠폰(member_coupon)으로 나눈다.
-- 적립금은 회원 잔액(member.point_balance)과 증감 내역(point_history)을 함께 남긴다.
CREATE TABLE coupon (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    code VARCHAR(50) COLLATE utf8mb4_0900_bin NOT NULL,
    benefit_type VARCHAR(10) NOT NULL,
    benefit_value BIGINT NOT NULL,
    max_discount_amount BIGINT NULL,
    minimum_order_amount BIGINT NOT NULL,
    issue_method VARCHAR(10) NOT NULL,
    issue_limit INT NULL,
    validity_mode VARCHAR(12) NOT NULL,
    validity_days INT NULL,
    starts_at DATE NOT NULL,
    ends_at DATE NOT NULL,
    paused BIT(1) NOT NULL DEFAULT b'0',
    notice VARCHAR(1000) NOT NULL DEFAULT '',
    issued_count INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_coupon PRIMARY KEY (id),
    CONSTRAINT uk_coupon_code UNIQUE (code),
    CONSTRAINT ck_coupon_benefit_value CHECK (benefit_value > 0),
    CONSTRAINT ck_coupon_max_discount_amount CHECK (max_discount_amount >= 0),
    CONSTRAINT ck_coupon_minimum_order_amount CHECK (minimum_order_amount >= 0),
    CONSTRAINT ck_coupon_issue_limit CHECK (issue_limit >= 1),
    CONSTRAINT ck_coupon_validity_days CHECK (validity_days >= 1),
    CONSTRAINT ck_coupon_issued_count CHECK (issued_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE member_coupon (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    coupon_id BIGINT NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    used_at DATETIME(6) NULL,
    used_order_id BIGINT NULL,
    CONSTRAINT pk_member_coupon PRIMARY KEY (id),
    CONSTRAINT uk_member_coupon_member_coupon UNIQUE (member_id, coupon_id),
    CONSTRAINT fk_member_coupon_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT fk_member_coupon_coupon FOREIGN KEY (coupon_id) REFERENCES coupon (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_member_coupon_used_order ON member_coupon (used_order_id);

CREATE TABLE point_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    amount BIGINT NOT NULL,
    description VARCHAR(100) NOT NULL,
    reason VARCHAR(200) NOT NULL,
    order_id BIGINT NULL,
    admin_id BIGINT NULL,
    expires_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_point_history PRIMARY KEY (id),
    CONSTRAINT fk_point_history_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_point_history_member ON point_history (member_id, id);

ALTER TABLE member
    ADD COLUMN point_balance BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_member_point_balance CHECK (point_balance >= 0);

ALTER TABLE orders
    ADD COLUMN points_used BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN member_coupon_id BIGINT NULL,
    ADD CONSTRAINT ck_orders_points_used CHECK (points_used >= 0);
