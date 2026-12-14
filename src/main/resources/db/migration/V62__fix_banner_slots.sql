-- 배너를 1~3번 칸으로 고정한다(#285). 관리자는 칸별 이미지·대표 문구·상세 문구만 바꾸고,
-- 등록·삭제·순서·노출 변경과 눌렀을 때 이동하는 주소(link_url)는 없앤다. 기존 배너의 문구는 빈 값으로 시작한다.
-- 노출 중인 배너를 정렬 순서대로 앞의 세 개만 1~3번 칸에 두고, 숨긴 배너와 네 번째부터는 지운다.
-- 이미지를 올리지 않은 칸은 행이 없다.
ALTER TABLE banner ADD COLUMN slot INT NULL AFTER updated_at;

-- 창 함수를 쓰는 파생 테이블은 병합되지 않고 먼저 만들어지므로 같은 테이블을 고칠 수 있다.
UPDATE banner b
JOIN (SELECT id, ROW_NUMBER() OVER (ORDER BY sort_order, id) AS slot_no
      FROM banner
      WHERE visible = b'1') ranked ON ranked.id = b.id
SET b.slot = ranked.slot_no
WHERE ranked.slot_no <= 3;

DELETE FROM banner WHERE slot IS NULL;

ALTER TABLE banner
    MODIFY slot INT NOT NULL,
    ADD CONSTRAINT uk_banner_slot UNIQUE (slot),
    ADD CONSTRAINT ck_banner_slot CHECK (slot BETWEEN 1 AND 3),
    ADD COLUMN title VARCHAR(100) NOT NULL DEFAULT '' AFTER image_url,
    ADD COLUMN description VARCHAR(300) NOT NULL DEFAULT '' AFTER title,
    DROP COLUMN sort_order,
    DROP COLUMN visible,
    DROP COLUMN link_url;
