-- 가상계좌 환불 계좌(#241). 취소 결과를 알 수 없어 다시 요청할 때만 쓰고, 취소가 끝나거나 되돌려지면 지운다.
-- 계좌번호와 예금주는 주문 ID에 묶어 AES-256-GCM으로 암호화해 저장한다.
CREATE TABLE order_refund_account (
    order_id BIGINT NOT NULL,
    bank_code VARCHAR(10) NOT NULL,
    account_number_cipher VARCHAR(512) NOT NULL,
    holder_name_cipher VARCHAR(512) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_order_refund_account PRIMARY KEY (order_id),
    CONSTRAINT fk_order_refund_account_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
