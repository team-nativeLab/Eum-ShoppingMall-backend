-- 주문 할인 내역과 주문 상품마다 나눈 할인·적립금(#283).
-- orders.discount_amount는 할인 합계(쿠폰 + 사업자 회원 + 첫 구매)로 남고, 반품 환불은 주문 상품의 몫으로 계산한다.
ALTER TABLE orders
    ADD COLUMN coupon_discount_amount BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN business_discount_amount BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN first_purchase_discount_amount BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_orders_coupon_discount_amount CHECK (coupon_discount_amount >= 0),
    ADD CONSTRAINT ck_orders_business_discount_amount CHECK (business_discount_amount >= 0),
    ADD CONSTRAINT ck_orders_first_purchase_discount_amount CHECK (first_purchase_discount_amount >= 0);

ALTER TABLE order_item
    ADD COLUMN discount_amount BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN points_amount BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN member_coupon_id BIGINT NULL,
    ADD CONSTRAINT ck_order_item_discount_amount CHECK (discount_amount >= 0),
    ADD CONSTRAINT ck_order_item_points_amount CHECK (points_amount >= 0);

-- 지금까지의 할인은 모두 주문 쿠폰 할인이다.
UPDATE orders SET coupon_discount_amount = discount_amount WHERE discount_amount > 0;

-- 지금까지의 쿠폰 할인을 주문 상품 금액 비율로 나눈다. 주문 상품 ID 순 누적 몫(원 미만 버림)의 차이라 합계가 주문의 할인과 같다.
UPDATE order_item oi
JOIN (
    SELECT x.id,
           CAST(x.total_share AS DECIMAL(38, 0)) * x.cum DIV x.weight_sum
               - CAST(x.total_share AS DECIMAL(38, 0)) * (x.cum - x.weight) DIV x.weight_sum AS share
    FROM (
        SELECT i.id,
               o.discount_amount AS total_share,
               i.order_price * i.quantity AS weight,
               SUM(i.order_price * i.quantity) OVER (PARTITION BY i.order_id ORDER BY i.id) AS cum,
               SUM(i.order_price * i.quantity) OVER (PARTITION BY i.order_id) AS weight_sum
        FROM order_item i
        JOIN orders o ON o.id = i.order_id
        WHERE o.discount_amount > 0
    ) x
    WHERE x.weight_sum > 0
) s ON s.id = oi.id
SET oi.discount_amount = s.share;

-- 적립금은 할인 뒤 남은 금액 비율로 나눈다(주문 상품마다 할인 + 적립금이 그 상품 금액을 넘지 않는다).
UPDATE order_item oi
JOIN (
    SELECT x.id,
           CAST(x.total_share AS DECIMAL(38, 0)) * x.cum DIV x.weight_sum
               - CAST(x.total_share AS DECIMAL(38, 0)) * (x.cum - x.weight) DIV x.weight_sum AS share
    FROM (
        SELECT i.id,
               o.points_used AS total_share,
               i.order_price * i.quantity - i.discount_amount AS weight,
               SUM(i.order_price * i.quantity - i.discount_amount) OVER (PARTITION BY i.order_id ORDER BY i.id) AS cum,
               SUM(i.order_price * i.quantity - i.discount_amount) OVER (PARTITION BY i.order_id) AS weight_sum
        FROM order_item i
        JOIN orders o ON o.id = i.order_id
        WHERE o.points_used > 0
    ) x
    WHERE x.weight_sum > 0
) s ON s.id = oi.id
SET oi.points_amount = s.share;
