package com.leafy;

import com.leafy.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 졸업 프로젝트 환경은 SPRING_JPA_HIBERNATE_DDL_AUTO=update 로 뜬다.
 * Flyway 마이그레이션 위에서 Hibernate update 가 FK 를 중복으로 만들어 V2 의 삭제 규칙을 무력화하지 않는지 확인한다.
 */
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=update")
class DdlAutoUpdateCompatibilityTest extends IntegrationTestSupport {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void update_모드에서도_알림_FK는_하나씩이고_모두_SET_NULL이다() {
        var rules = jdbcTemplate.queryForList("""
                select a.attname as col, c.confdeltype as rule from pg_constraint c
                join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
                where c.conrelid = 'notification'::regclass and c.contype = 'f'
                  and a.attname <> 'user_id'
                """);

        assertThat(rules).hasSize(4);
        assertThat(rules).allSatisfy(r -> assertThat(r.get("rule").toString()).isEqualTo("n"));
    }
}
