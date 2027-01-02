-- 마감된 발주를 서버가 직접 보낸다(#314).

-- 주문 품목마다 마지막 전송 상태를 남긴다. 한 품목에 한 줄이라 같은 품목을 동시에 두 번 보내려는 것을 막는다.
-- status: SENDING(보내는 중), SENT(보냄), FAILED(보내지 못함), UNKNOWN(갔는지 알 수 없어 확인 필요)
CREATE TABLE purchase_order_delivery (
    order_item_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    last_attempted_at DATETIME(6) NULL,
    failure_reason VARCHAR(40) NULL,
    delivery_no VARCHAR(40) NULL,
    CONSTRAINT pk_purchase_order_delivery PRIMARY KEY (order_item_id),
    CONSTRAINT fk_purchase_order_delivery_item FOREIGN KEY (order_item_id) REFERENCES order_item (id),
    INDEX ix_purchase_order_delivery_status (status, last_attempted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 모든 발주처를 자동 발주로 처리한다. 되돌릴 수 있게 꺼져 있던 발주처의 ID를 남긴다.
CREATE TABLE supplier_auto_order_backup (
    supplier_id BIGINT NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_supplier_auto_order_backup PRIMARY KEY (supplier_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO supplier_auto_order_backup (supplier_id, changed_at)
SELECT id, NOW(6) FROM supplier WHERE auto_order_enabled = b'0';

UPDATE supplier SET auto_order_enabled = b'1' WHERE auto_order_enabled = b'0';

ALTER TABLE supplier ALTER COLUMN auto_order_enabled SET DEFAULT b'1';
