-- 제주·도서산간 추가 배송비와 반품·교환 배송비(#254). 추가 배송비는 켜야 받고, 주문에는 그때의 추가 배송비를 따로 남긴다.
ALTER TABLE shipping_policy
    ADD COLUMN remote_area_fee_enabled BIT(1) NOT NULL DEFAULT b'0',
    ADD COLUMN jeju_extra_fee BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN island_extra_fee BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN island_zip_ranges VARCHAR(4000) NOT NULL DEFAULT '',
    ADD COLUMN return_shipping_fee BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN exchange_shipping_fee BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN combine_return_shipping BIT(1) NOT NULL DEFAULT b'1',
    ADD CONSTRAINT ck_shipping_policy_jeju_extra_fee CHECK (jeju_extra_fee >= 0),
    ADD CONSTRAINT ck_shipping_policy_island_extra_fee CHECK (island_extra_fee >= 0),
    ADD CONSTRAINT ck_shipping_policy_return_shipping_fee CHECK (return_shipping_fee >= 0),
    ADD CONSTRAINT ck_shipping_policy_exchange_shipping_fee CHECK (exchange_shipping_fee >= 0);

ALTER TABLE orders
    ADD COLUMN remote_area_fee BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_orders_remote_area_fee CHECK (remote_area_fee >= 0);
