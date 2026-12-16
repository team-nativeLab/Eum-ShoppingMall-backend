-- 앱·웹 알림함(member_notification)과 앱 푸시 수신 설정(notification_setting).
-- 알림함은 90일(NOTIFICATION_RETENTION_DAYS)이 지나면 지운다(PersonalDataRetentionCleaner).
-- 탈퇴하면 그 회원의 알림·설정을 모두 지운다(MemberService.withdraw).
CREATE TABLE member_notification (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    member_id BIGINT NOT NULL,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(100) NOT NULL,
    body VARCHAR(500) NOT NULL,
    link_path VARCHAR(255),
    read_at DATETIME(6),
    CONSTRAINT pk_member_notification PRIMARY KEY (id),
    INDEX ix_member_notification_member (member_id, id),
    INDEX ix_member_notification_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE notification_setting (
    member_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    order_shipping BIT(1) NOT NULL,
    claim BIT(1) NOT NULL,
    inquiry_answer BIT(1) NOT NULL,
    marketing_push BIT(1) NOT NULL,
    CONSTRAINT pk_notification_setting PRIMARY KEY (member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
