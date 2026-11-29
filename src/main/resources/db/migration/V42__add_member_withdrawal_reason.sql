-- 회원 탈퇴 사유(#234). 화면의 선택지 문구와 기타 상세. 탈퇴할 때만 채운다.
ALTER TABLE member ADD COLUMN withdrawal_reason VARCHAR(50) NULL;
ALTER TABLE member ADD COLUMN withdrawal_reason_detail VARCHAR(500) NULL;
