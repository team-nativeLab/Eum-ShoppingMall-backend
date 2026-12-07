-- 리뷰 신고(1-2). 회원 한 명이 리뷰 하나를 한 번만 신고한다(uk_product_review_report_review_reporter).
-- 작성자가 리뷰를 지워도 신고 기록과 신고 당시 내용(review_content)은 남기려고 review_id에는 외래 키를 두지 않는다.
CREATE TABLE product_review_report (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    review_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    reporter_id BIGINT NOT NULL,
    review_author_id BIGINT NOT NULL,
    review_content TEXT NOT NULL,
    reason VARCHAR(20) NOT NULL,
    detail VARCHAR(500),
    status VARCHAR(10) NOT NULL,
    admin_memo VARCHAR(2000),
    handled_at DATETIME(6),
    handled_by BIGINT,
    CONSTRAINT pk_product_review_report PRIMARY KEY (id),
    CONSTRAINT uk_product_review_report_review_reporter UNIQUE (review_id, reporter_id),
    CONSTRAINT fk_product_review_report_product FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT fk_product_review_report_reporter FOREIGN KEY (reporter_id) REFERENCES member (id),
    INDEX ix_product_review_report_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
