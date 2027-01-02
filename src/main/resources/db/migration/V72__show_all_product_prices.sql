-- 금액을 숨긴 상품을 모두 보이게 한다(#313). 삭제·비공개 상품도 함께 바꿔, 나중에 다시 팔 때도 금액이 보인다.
-- 되돌릴 수 있게 바꾼 상품의 ID를 남긴다.
CREATE TABLE product_price_visibility_backup (
    product_id BIGINT NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_product_price_visibility_backup PRIMARY KEY (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO product_price_visibility_backup (product_id, changed_at)
SELECT id, NOW(6) FROM product WHERE price_visible = b'0';

UPDATE product SET price_visible = b'1' WHERE price_visible = b'0';
