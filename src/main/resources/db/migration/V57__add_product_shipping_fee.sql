-- 상품별 배송비(#283). 기본값 DEFAULT는 지금처럼 쇼핑몰 배송비 정책(shipping_policy)을 따른다.
-- FIXED(고정)·CONDITIONAL_FREE(조건부 무료)만 배송비를 쓰고, 조건부 무료만 무료 기준 금액을 쓴다.
ALTER TABLE product
    ADD COLUMN shipping_fee_type VARCHAR(20) NOT NULL DEFAULT 'DEFAULT',
    ADD COLUMN shipping_fee BIGINT NULL,
    ADD COLUMN free_shipping_threshold BIGINT NULL,
    ADD CONSTRAINT ck_product_shipping_fee CHECK (shipping_fee >= 0),
    ADD CONSTRAINT ck_product_free_shipping_threshold CHECK (free_shipping_threshold >= 1);
