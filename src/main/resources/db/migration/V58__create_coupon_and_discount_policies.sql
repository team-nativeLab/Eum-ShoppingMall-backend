-- 쿠폰 사용 설정과 쇼핑몰 공통 할인 설정(#283). 둘 다 관리자가 바꾸는 한 행(id = 1)이며, 행이 없으면 서버가 기본값을 쓴다
-- (쿠폰은 모두 허용, 할인은 모두 꺼짐). 지금까지의 동작(쿠폰 한 장·적립금 함께 쓰기, 취소·전체 반품 때 쿠폰 복원)과 같다.
CREATE TABLE coupon_policy (
    id BIGINT NOT NULL,
    allow_product_and_order_coupon BIT(1) NOT NULL DEFAULT b'1',
    allow_coupon_with_points BIT(1) NOT NULL DEFAULT b'1',
    restore_on_cancel BIT(1) NOT NULL DEFAULT b'1',
    restore_on_full_return BIT(1) NOT NULL DEFAULT b'1',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_coupon_policy PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE discount_policy (
    id BIGINT NOT NULL,
    business_discount_enabled BIT(1) NOT NULL DEFAULT b'0',
    business_discount_rate INT NOT NULL DEFAULT 0,
    business_discount_scope VARCHAR(12) NOT NULL DEFAULT 'ALL',
    business_coupon_stacking BIT(1) NOT NULL DEFAULT b'1',
    first_purchase_enabled BIT(1) NOT NULL DEFAULT b'0',
    first_purchase_benefit_type VARCHAR(10) NOT NULL DEFAULT 'RATE',
    first_purchase_benefit_value BIGINT NOT NULL DEFAULT 0,
    first_purchase_max_discount_amount BIGINT NULL,
    first_purchase_minimum_order_amount BIGINT NOT NULL DEFAULT 0,
    first_purchase_coupon_stacking BIT(1) NOT NULL DEFAULT b'1',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_discount_policy PRIMARY KEY (id),
    CONSTRAINT ck_discount_policy_business_rate CHECK (business_discount_rate BETWEEN 0 AND 100),
    CONSTRAINT ck_discount_policy_first_purchase_value CHECK (first_purchase_benefit_value >= 0),
    CONSTRAINT ck_discount_policy_first_purchase_max CHECK (first_purchase_max_discount_amount >= 1),
    CONSTRAINT ck_discount_policy_first_purchase_minimum CHECK (first_purchase_minimum_order_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 사업자 회원 할인을 적용할 카테고리. 카테고리를 지우면 함께 빠진다.
CREATE TABLE discount_policy_category (
    discount_policy_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    CONSTRAINT pk_discount_policy_category PRIMARY KEY (discount_policy_id, category_id),
    CONSTRAINT fk_discount_policy_category_policy FOREIGN KEY (discount_policy_id) REFERENCES discount_policy (id),
    CONSTRAINT fk_discount_policy_category_category FOREIGN KEY (category_id) REFERENCES category (id)
        ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
