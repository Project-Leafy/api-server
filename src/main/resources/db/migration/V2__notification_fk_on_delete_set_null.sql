-- V2: 알림이 가리키는 식물·일정·일지·진단이 지워지면 알림의 참조만 비운다 (ON DELETE SET NULL).
--
-- 버그: 일정을 만들면 '일정 등록' 알림이 그 일정을 FK 로 참조한다. 그래서 일정이 있는 식물이나
-- 일정 자체를 지우면 FK 위반(500)으로 삭제가 막혔다. 식물·일지·진단을 참조하는 알림도 같은 문제였다.
--
-- 알림함 기록은 남긴다. 메시지 본문에 식물 별명이 들어 있고, API 는 식물이 없으면 plant_id 를 null 로 준다.
--
-- 제약 이름은 Hibernate 가 만드는 이름을 그대로 쓴다. ddl-auto=update 로 도는 환경에서
-- Hibernate 가 같은 FK 를 이름만 다르게 한 번 더 만드는 일을 막기 위해서다.
-- 기존 DB 의 제약 이름이 달라도 동작하도록, 지울 때는 이름이 아니라 컬럼으로 찾는다.

DO $$
DECLARE
    fk record;
BEGIN
    FOR fk IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
        WHERE c.contype = 'f'
          AND c.conrelid = 'notification'::regclass
          AND a.attname IN ('plant_id', 'related_schedule_id', 'related_record_id', 'related_diagnosis_id')
    LOOP
        EXECUTE format('ALTER TABLE notification DROP CONSTRAINT %I', fk.conname);
    END LOOP;
END $$;

ALTER TABLE notification
    ADD CONSTRAINT fkbytf0d6jcs17uun01lhawl01c
        FOREIGN KEY (plant_id) REFERENCES my_plant ON DELETE SET NULL,
    ADD CONSTRAINT fkrmx8ragejrmc36i1se8tvofws
        FOREIGN KEY (related_schedule_id) REFERENCES schedule ON DELETE SET NULL,
    ADD CONSTRAINT fk98ksrqmfd2r8f39xkuu14omjv
        FOREIGN KEY (related_record_id) REFERENCES growth_record ON DELETE SET NULL,
    ADD CONSTRAINT fk6edopb3d5r4arq55265lybvhc
        FOREIGN KEY (related_diagnosis_id) REFERENCES diagnosis_history ON DELETE SET NULL;
