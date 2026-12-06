-- Successful admin point adjustments are replayable for seven days, scoped by actor and operation.
CREATE TABLE admin_point_idempotency (
    id BIGINT NOT NULL AUTO_INCREMENT,
    admin_id BIGINT NOT NULL,
    idempotency_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    point_history_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_admin_point_idempotency PRIMARY KEY (id),
    CONSTRAINT uk_admin_point_idempotency_scope_key UNIQUE (admin_id, idempotency_key),
    CONSTRAINT fk_admin_point_idempotency_admin FOREIGN KEY (admin_id) REFERENCES member (id),
    CONSTRAINT fk_admin_point_idempotency_history FOREIGN KEY (point_history_id) REFERENCES point_history (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_admin_point_idempotency_created_at ON admin_point_idempotency (created_at, id);
