-- 비회원이 1:1 문의를 조회·취소할 때 쓰는 비밀번호의 BCrypt 해시(#303). 회원 문의와 비밀번호 없이 접수한 문의는 NULL이다.
ALTER TABLE inquiry ADD COLUMN guest_password_hash VARCHAR(100) NULL;
