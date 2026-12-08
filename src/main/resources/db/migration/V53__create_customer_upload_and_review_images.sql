-- 고객 이미지 업로드(1-3). 올린 회원과 붙일 때 쓰는 키(file_key)를 남긴다. 리뷰·신청에 한 번만 붙인다(used_for, used_at).
CREATE TABLE customer_upload (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    file_key VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    member_id BIGINT NOT NULL,
    url VARCHAR(500) NOT NULL,
    content_type VARCHAR(20) NOT NULL,
    size_bytes BIGINT NOT NULL,
    used_for VARCHAR(10),
    used_at DATETIME(6),
    CONSTRAINT pk_customer_upload PRIMARY KEY (id),
    CONSTRAINT uk_customer_upload_file_key UNIQUE (file_key),
    CONSTRAINT fk_customer_upload_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT ck_customer_upload_size_bytes CHECK (size_bytes > 0 AND size_bytes <= 5242880),
    INDEX ix_customer_upload_member_created (member_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 사진 리뷰(1-4)의 사진. 리뷰마다 5장까지이며 붙인 순서(sort_order)대로 보여 준다.
CREATE TABLE product_review_image (
    review_id BIGINT NOT NULL,
    sort_order INT NOT NULL,
    url VARCHAR(500) NOT NULL,
    CONSTRAINT pk_product_review_image PRIMARY KEY (review_id, sort_order),
    CONSTRAINT fk_product_review_image_review FOREIGN KEY (review_id) REFERENCES product_review (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 신청 첨부(1-3)에 붙인 업로드 이미지의 키와 공개 주소. 파일 정보만 보낸 예전 첨부는 둘 다 NULL이다.
ALTER TABLE order_claim_attachment
    ADD COLUMN file_key VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN url VARCHAR(500) NULL;
