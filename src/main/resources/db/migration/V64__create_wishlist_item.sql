-- 찜(관심 상품). 회원·상품마다 한 줄이다. 숨김·삭제된 상품의 찜은 지우지 않고 목록에서만 뺀다.
-- 탈퇴하면 그 회원의 찜을 모두 지운다(MemberService.withdraw).
CREATE TABLE wishlist_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    member_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    CONSTRAINT pk_wishlist_item PRIMARY KEY (id),
    CONSTRAINT uk_wishlist_member_product UNIQUE (member_id, product_id),
    INDEX ix_wishlist_product (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
