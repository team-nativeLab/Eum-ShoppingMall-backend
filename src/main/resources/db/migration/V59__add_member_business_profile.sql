-- 사업자 회원 신청(#283). 신청하지 않은 회원은 모두 NULL이고, 승인(APPROVED)한 회원에게만 사업자 회원 할인을 적용한다.
-- 사업자등록번호는 숫자 10자리로 저장한다. 관리자 회원 목록은 신청 상태로 거른다.
ALTER TABLE member
    ADD COLUMN business_status VARCHAR(10) NULL,
    ADD COLUMN business_registration_number VARCHAR(10) NULL,
    ADD COLUMN business_company_name VARCHAR(100) NULL,
    ADD COLUMN business_representative VARCHAR(50) NULL,
    ADD COLUMN business_requested_at DATETIME(6) NULL,
    ADD COLUMN business_reviewed_at DATETIME(6) NULL,
    ADD COLUMN business_reject_reason VARCHAR(200) NULL;

CREATE INDEX idx_member_business_status ON member (business_status);
