package com.leafy.remediation;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.leafy.global.storage.FileStorageService;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 서비스 키가 없으면 관리 API 가 꺼져 있다(어떤 키로도 열리지 않는다). */
@ActiveProfiles({"dev", RemediationTestApp.PROFILE})
@SpringBootTest(classes = RemediationTestApp.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:remediation_disabled;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false", // H2 최소 앱: V1 은 PostgreSQL 용이다
        "spring.sql.init.mode=never",
        "jwt.secret=dGVzdC1zZWNyZXQta2V5LWZvci1yZW1lZGlhdGlvbi10ZXN0cy0zMmJ5dGVz",
        "app.remediation.api-key=",
        "management.server.port=-1"
})
@AutoConfigureMockMvc
class RemediationApiDisabledTest {

    @Autowired MockMvc mvc;
    @MockitoBean FileStorageService storage;

    @Test
    void emptyKeyDisablesAdminApi() throws Exception {
        mvc.perform(get("/api/admin/remediation/features/upload")).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/remediation/features/upload").header("X-API-Key", "")).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/remediation/features/upload").header("X-API-Key", "anything")).andExpect(status().isNotFound());
    }
}
