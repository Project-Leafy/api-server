package com.leafy;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.util.StreamUtils;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Flyway 도입 전 ddl-auto=update 로 만들어진 기존 DB(졸업 프로젝트 환경 등)를 건드리지 않는지 확인한다.
 * application.yaml 의 spring.flyway 설정과 같은 값으로 Flyway 를 돌린다.
 */
@Testcontainers
class FlywayBaselineTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void 테이블은_있고_이력은_없는_기존_DB는_V1을_건너뛰고_이후_마이그레이션만_적용한다() throws Exception {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        // Hibernate 가 만들어 둔 것과 같은 기존 스키마 + 운영 데이터 한 줄
        String v1 = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V1__baseline.sql").getInputStream(), StandardCharsets.UTF_8);
        jdbc.execute(v1);
        jdbc.update("insert into users (email, nickname, role, onboarding_status, current_plants_count) values ('old@example.com', '기존', 'USER', true, 0)");

        MigrateResult result = Flyway.configure()
                .dataSource(dataSource)
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .load()
                .migrate();

        // V1 은 기준선으로 표시만 하고, 그 뒤 마이그레이션(V2~)만 실행한다.
        assertThat(jdbc.queryForObject("select type from flyway_schema_history where version = '1'", String.class))
                .isEqualTo("BASELINE");
        assertThat(result.migrations).extracting(m -> m.version).doesNotContain("1");
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isEqualTo(1);

        // V2: 알림의 식물·일정·일지·진단 FK 가 ON DELETE SET NULL 로 바뀌었다 (confdeltype 'n')
        assertThat(jdbc.queryForList("""
                select a.attname from pg_constraint c
                join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
                where c.conrelid = 'notification'::regclass and c.contype = 'f' and c.confdeltype = 'n'
                """, String.class))
                .containsExactlyInAnyOrder("plant_id", "related_schedule_id", "related_record_id", "related_diagnosis_id");

        // V3: 일지 사진이 선택 항목이 됐다.
        assertThat(jdbc.queryForObject("""
                select is_nullable from information_schema.columns
                where table_name = 'growth_record' and column_name = 'photo_url'
                """, String.class)).isEqualTo("YES");
    }
}
