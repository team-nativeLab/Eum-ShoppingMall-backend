-- 쿠폰 종류와 적용 대상(#283). 지금까지 만든 쿠폰은 모든 상품·모든 회원의 주문 쿠폰이다.
ALTER TABLE coupon
    ADD COLUMN coupon_type VARCHAR(10) NOT NULL DEFAULT 'ORDER',
    ADD COLUMN target_type VARCHAR(12) NOT NULL DEFAULT 'ALL',
    ADD COLUMN member_target VARCHAR(10) NOT NULL DEFAULT 'ALL';

-- 쿠폰을 쓸 수 있는 상품·카테고리. 상품·카테고리를 지우면 함께 빠진다.
CREATE TABLE coupon_product (
    coupon_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    CONSTRAINT pk_coupon_product PRIMARY KEY (coupon_id, product_id),
    CONSTRAINT fk_coupon_product_coupon FOREIGN KEY (coupon_id) REFERENCES coupon (id),
    CONSTRAINT fk_coupon_product_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE coupon_category (
    coupon_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    CONSTRAINT pk_coupon_category PRIMARY KEY (coupon_id, category_id),
    CONSTRAINT fk_coupon_category_coupon FOREIGN KEY (coupon_id) REFERENCES coupon (id),
    CONSTRAINT fk_coupon_category_category FOREIGN KEY (category_id) REFERENCES category (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
