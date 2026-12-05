-- 휴대폰 본인인증(#239). 회원의 휴대폰 번호를 본인인증으로 확인한 시각과, 한 번 쓴 본인인증 기록.
ALTER TABLE member ADD COLUMN phone_verified_at DATETIME(6) NULL;

CREATE TABLE identity_verification_use (
    id BIGINT NOT NULL AUTO_INCREMENT,
    verification_id VARCHAR(100) COLLATE utf8mb4_0900_bin NOT NULL,
    purpose VARCHAR(30) NOT NULL,
    used_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_identity_verification_use PRIMARY KEY (id),
    CONSTRAINT uk_identity_verification_use_verification_id UNIQUE (verification_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
