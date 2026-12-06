package com.leafy;

import com.leafy.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 앱 전체가 PostgreSQL 위에서 뜨는지 확인한다.
 * 빈 DB 에 Flyway 가 V1 을 적용하고, Hibernate(ddl-auto=validate)가 엔티티와 테이블이 같다고 판정해야 뜬다.
 */
class LeafyApplicationTests extends IntegrationTestSupport {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 빈_DB에_V1_기준선을_적용하고_엔티티_검증을_통과한다() {
        Boolean v1Applied = jdbcTemplate.queryForObject(
                "select success from flyway_schema_history where version = '1'", Boolean.class);

        assertThat(v1Applied).isTrue();
    }
}
