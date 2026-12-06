-- V3: 성장 일지 사진을 선택 항목으로 바꾼다.
-- 앱 화면은 메모만 필수이고 사진이 없으면 photo_url 을 null 로 보낸다(목록은 기본 이미지를 보여 준다).
-- 그런데 컬럼이 NOT NULL 이라 사진 없는 일지는 저장되지 못하고 500 이 났다.
ALTER TABLE growth_record ALTER COLUMN photo_url DROP NOT NULL;
