-- 앱 푸시(FCM)를 받을 기기. 기기(앱 설치)마다 한 줄이고, 같은 기기로 다른 계정에 로그인하면 그 계정으로 옮긴다.
-- 270일 동안 다시 등록하지 않은 기기는 지운다(PersonalDataRetentionCleaner). 탈퇴하면 그 회원의 기기를 모두 지운다.
CREATE TABLE push_token (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    member_id BIGINT NOT NULL,
    device_id VARCHAR(100) NOT NULL,
    platform VARCHAR(10) NOT NULL,
    token VARCHAR(500) NOT NULL,
    last_registered_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_push_token PRIMARY KEY (id),
    CONSTRAINT uk_push_token_device UNIQUE (device_id),
    INDEX ix_push_token_member (member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
