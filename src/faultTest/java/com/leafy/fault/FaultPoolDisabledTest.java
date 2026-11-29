package com.leafy.fault;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.ApplicationContext;

/** fault-injection 프로필이 없으면 훅 빈도 엔드포인트도 없다. */
@SpringBootTest(classes = FaultPoolTestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.server.port=0",
                "management.endpoints.web.exposure.include=health,faultpool",
                "spring.datasource.url=jdbc:h2:mem:faultpool-off;DB_CLOSE_DELAY=-1",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.sql.init.mode=never"})
class FaultPoolDisabledTest {

    @LocalManagementPort int managementPort;
    @Autowired TestRestTemplate rest;
    @Autowired ApplicationContext context;

    @Test
    void endpointAbsentWithoutProfile() {
        assertThat(context.getBeanNamesForType(FaultPoolEndpoint.class)).isEmpty();
        assertThat(rest.getForEntity("http://localhost:" + managementPort + "/actuator/faultpool", String.class)
                .getStatusCode().value()).isEqualTo(404);
    }
}
