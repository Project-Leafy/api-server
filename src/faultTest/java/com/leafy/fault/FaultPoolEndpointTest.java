package com.leafy.fault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.function.Predicate;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = FaultPoolTestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.server.port=0",
                "spring.datasource.url=jdbc:h2:mem:faultpool;DB_CLOSE_DELAY=-1",
                "spring.datasource.hikari.maximum-pool-size=3",
                "spring.datasource.hikari.connection-timeout=250",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.sql.init.mode=never"})
@ActiveProfiles("fault-injection")
class FaultPoolEndpointTest {

    @LocalManagementPort int managementPort;
    @LocalServerPort int serverPort;
    @Autowired TestRestTemplate rest;
    @Autowired DataSource dataSource;

    private String mgmt(String path) {
        return "http://localhost:" + managementPort + "/actuator/faultpool" + path;
    }

    private ResponseEntity<Map> post(String path, String json) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        return rest.postForEntity(mgmt(path), new HttpEntity<>(json, h), Map.class);
    }

    private Map<?, ?> status() {
        return rest.getForObject(mgmt(""), Map.class);
    }

    private Map<?, ?> waitFor(Predicate<Map<?, ?>> cond) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        Map<?, ?> s = status();
        while (!cond.test(s) && System.currentTimeMillis() < end) {
            Thread.sleep(100);
            s = status();
        }
        return s;
    }

    @AfterEach
    void stop() {
        post("/stop", "{}");
    }

    @Test
    void idleBeforeStart() {
        Map<?, ?> s = status();
        assertThat(s.get("state")).isIn("idle", "stopped");
        assertThat(s.get("held")).isEqualTo(0);
    }

    @Test
    void startDrainsPoolThenStopReturnsConnections() throws Exception {
        ResponseEntity<Map> r = post("/start", "{\"intervalMs\":0,\"target\":0,\"ttlMs\":60000}");
        assertThat(r.getStatusCode().value()).isEqualTo(200);

        Map<?, ?> s = waitFor(m -> "full".equals(m.get("state")));
        assertThat(s.get("held")).isEqualTo(3);
        assertThat(s.get("target")).isEqualTo(3);
        assertThat(s.get("max")).isEqualTo(3);
        // 앱의 다른 요청은 풀을 기다리다 타임아웃된다(누수와 같은 증상)
        assertThatThrownBy(dataSource::getConnection).isInstanceOf(SQLException.class);

        assertThat(post("/stop", "{}").getStatusCode().value()).isEqualTo(200);
        assertThat(status().get("held")).isEqualTo(0);
        assertThat(status().get("state")).isEqualTo("stopped");
        try (Connection c = dataSource.getConnection()) {
            assertThat(c.isValid(1)).isTrue();
        }
    }

    @Test
    void secondStartWhileRunningIsRejected() {
        assertThat(post("/start", "{\"intervalMs\":1000,\"target\":1,\"ttlMs\":60000}").getStatusCode().value())
                .isEqualTo(200);
        ResponseEntity<Map> again = post("/start", "{\"intervalMs\":1000,\"target\":1,\"ttlMs\":60000}");
        assertThat(again.getStatusCode().value()).isEqualTo(409);
        assertThat(again.getBody()).containsEntry("error", "busy");
    }

    @Test
    void ttlReturnsConnectionsByItself() throws Exception {
        post("/start", "{\"intervalMs\":0,\"target\":2,\"ttlMs\":1500}");
        Map<?, ?> s = waitFor(m -> "expired".equals(m.get("state")));
        assertThat(s.get("state")).isEqualTo("expired");
        assertThat(s.get("held")).isEqualTo(0);
    }

    @Test
    void invalidArgumentsAndUnknownAction() {
        assertThat(post("/start", "{\"intervalMs\":-1,\"target\":0,\"ttlMs\":1000}").getStatusCode().value())
                .isEqualTo(400);
        assertThat(post("/start", "{\"intervalMs\":0,\"target\":0}").getStatusCode().value()).isEqualTo(400);
        assertThat(post("/explode", "{}").getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void notExposedOnApplicationPort() {
        ResponseEntity<String> r = rest.getForEntity(
                "http://localhost:" + serverPort + "/actuator/faultpool", String.class);
        assertThat(r.getStatusCode().value()).isEqualTo(404);
    }
}
