-- 처음 띄울 때 만든 기본 카테고리는 아이콘 이름 없이 저장돼 홈에서 모두 같은 기본 아이콘으로 보였다(#309).
-- 아이콘이 비어 있는 기본 카테고리만 slug로 찾아 채운다. 이미 정한 아이콘과 다른 카테고리는 바꾸지 않는다.
UPDATE category
SET icon_key = CASE slug
        WHEN 'head-protection' THEN 'hard-hat'
        WHEN 'eye-protection' THEN 'glasses'
        WHEN 'hand-protection' THEN 'hand'
        WHEN 'respiratory-protection' THEN 'wind'
        WHEN 'foot-protection' THEN 'footprints'
        WHEN 'hearing-protection' THEN 'ear'
    END
WHERE icon_key IS NULL
  AND slug IN ('head-protection', 'eye-protection', 'hand-protection', 'respiratory-protection',
               'foot-protection', 'hearing-protection');
