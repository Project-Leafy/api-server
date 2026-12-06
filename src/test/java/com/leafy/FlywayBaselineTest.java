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
    void 테이블은_있고_이력은_없는_기존_DB는_V1을_실행하지_않고_기준선으로_표시만_한다() throws Exception {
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

        assertThat(result.migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("select type from flyway_schema_history where version = '1'", String.class))
                .isEqualTo("BASELINE");
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isEqualTo(1);
    }
}
