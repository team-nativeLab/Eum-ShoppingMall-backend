-- 실서비스 공개 응답 스냅샷(2026-12-07)에서 확인한 손상 레코드다.
-- Git 저장소에 원본 한글 시드가 없어 추측한 문구로 복원하지 않는다. 고객 노출을 막고 관리자가 다시 입력할 수 있게 표시한다.

-- 공개 스냅샷의 상품 상세 설명은 10001~10024 범위에서 복원할 원문을 찾지 못했다.
-- 설명만 재입력 표시로 바꾸고 고객 응답에서는 숨긴다. 카테고리·SKU·주문 스냅샷은 건드리지 않는다.
UPDATE product
SET description = '[관리자 재입력 필요] 기존 상품 설명이 손상되어 관리자 재입력이 필요합니다.',
    updated_at = CURRENT_TIMESTAMP(6)
WHERE id BETWEEN 10001 AND 10024;

-- 이름이 명시적으로 손상되었거나 비어 있는 상품은 숨긴다.
UPDATE product
SET name = '[관리자 재입력 필요]',
    status = 'HIDDEN',
    updated_at = CURRENT_TIMESTAMP(6)
WHERE id IN (10001, 10013, 10015, 10020, 10024);

-- 제목/본문이 손상된 공지는 숨기고 관리자 목록에서 재입력 필요 상태로 보이게 한다.
UPDATE notice
SET title = '[관리자 재입력 필요]',
    content = '기존 공지 내용이 손상되어 관리자 재입력이 필요합니다.',
    visible = b'0',
    updated_at = CURRENT_TIMESTAMP(6)
WHERE id IN (10001, 10003, 10004, 10005, 10006);

-- 공개 FAQ 8건의 질문·답변이 손상되어 모두 숨긴다.
UPDATE faq
SET category = '[재입력 필요]',
    question = '[관리자 재입력 필요]',
    answer = '기존 FAQ 내용이 손상되어 관리자 재입력이 필요합니다.',
    visible = b'0'
WHERE id BETWEEN 10001 AND 10008;

-- 제목·상세 문구가 손상된 이벤트는 숨기고 상세 필드에 재입력 표시를 남긴다.
UPDATE shop_event
SET title = '[관리자 재입력 필요]',
    subtitle = '[관리자 재입력 필요]',
    eyebrow = '[재입력 필요]',
    hero_title = '[관리자 재입력 필요]',
    hero_description = '기존 이벤트 내용이 손상되어 관리자 재입력이 필요합니다.',
    body = '기존 이벤트 내용이 손상되어 관리자 재입력이 필요합니다.',
    search_keyword = '',
    visible = b'0',
    updated_at = CURRENT_TIMESTAMP(6)
WHERE id IN (10001, 10002, 10003);

UPDATE shop_event_section
SET heading = '[관리자 재입력 필요]',
    body = '기존 이벤트 내용이 손상되어 관리자 재입력이 필요합니다.'
WHERE event_id IN (10001, 10002, 10003);

-- 본문 원문은 저장소나 공개 스냅샷에서 복원되지 않았다. 추측해 고치지 않고, 실제 종류 이름과 숫자 버전만 바로잡는다.
UPDATE legal_document
SET version = '1.0',
    title = CASE document_type
        WHEN 'TERMS' THEN '이용약관'
        WHEN 'PRIVACY' THEN '개인정보 처리방침'
        WHEN 'GUIDE' THEN '이용안내'
        WHEN 'SHIPPING' THEN '배송 안내'
        ELSE title
    END,
    published = b'0',
    updated_at = CURRENT_TIMESTAMP(6)
WHERE version = 'mock-1.0'
  AND document_type IN ('TERMS', 'PRIVACY', 'GUIDE', 'SHIPPING');
