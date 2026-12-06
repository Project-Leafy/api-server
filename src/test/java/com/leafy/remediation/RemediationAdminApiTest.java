package com.leafy.remediation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leafy.auth.exception.AuthException;
import com.leafy.global.security.jwt.JwtTokenProvider;
import com.leafy.global.storage.FileStorageService;
import com.leafy.user.domain.Role;
import com.leafy.user.domain.User;
import com.leafy.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 관리 API 를 실제 Spring Security 필터 체인·JPA(H2)·업로드 handler 로 검사한다.
 * 응답 JSON 의 경로·타입은 graduation-project 의 Controller 계약(app_api.py readback)과 같아야 한다.
 */
@ActiveProfiles({"dev", RemediationTestApp.PROFILE})
@SpringBootTest(classes = RemediationTestApp.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:remediation;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false", // H2 최소 앱: V1 은 PostgreSQL 용이다
        "spring.sql.init.mode=never",
        "jwt.secret=dGVzdC1zZWNyZXQta2V5LWZvci1yZW1lZGlhdGlvbi10ZXN0cy0zMmJ5dGVz",
        "app.remediation.api-key=test-remediation-key",
        "app.remediation.target=leafy-backend",
        "management.server.port=-1"
})
@AutoConfigureMockMvc
class RemediationAdminApiTest {

    static final String KEY = "test-remediation-key";
    static final String BASE = "/api/admin/remediation";
    static final String IDEM_A = "a".repeat(64);
    static final String IDEM_B = "b".repeat(64);
    static final String IDEM_C = "c".repeat(64);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RemediationAccountStateRepository accountStates;
    @Autowired RemediationFeatureStateRepository featureStates;
    @Autowired RemediationStateCache cache;
    @Autowired JwtTokenProvider tokens;
    @Autowired RemediationTestApp.MutableClock clock;
    @MockitoBean FileStorageService storage;

    User user;
    User admin;

    @BeforeEach
    void setUp() {
        accountStates.deleteAll();
        featureStates.deleteAll();
        users.deleteAll();
        cache.load();
        clock.set(Instant.parse("2026-11-30T00:00:00Z"));
        user = users.save(User.builder().email("user@leafy.test").nickname("u").oauthProvider("local").role(Role.USER).build());
        admin = users.save(User.builder().email("admin@leafy.test").nickname("a").oauthProvider("local").role(Role.ADMIN).build());
    }

    // ------------------------------------------------------------ 인증

    @Test
    void serviceKeyIsRequiredAndUserJwtIsNotAccepted() throws Exception {
        String path = BASE + "/accounts/" + user.getUserId();
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("X-API-Key", "wrong")).andExpect(status().isUnauthorized());
        // ADMIN 사용자 JWT 로도 들어올 수 없다.
        mvc.perform(get(path).header("Authorization", "Bearer " + token(admin))).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("X-API-Key", KEY)).andExpect(status().isOk());
        // 서비스 키는 일반 API 에 쓸 수 없다.
        mvc.perform(get("/api/v1/probe/me").header("X-API-Key", KEY)).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------ 계정 readback 계약

    @Test
    void accountReadbackMatchesControllerContract() throws Exception {
        JsonNode body = read(adminGet(BASE + "/accounts/" + user.getUserId()));
        assertThat(body.get("target").asText()).isEqualTo("leafy-backend");
        assertThat(body.at("/resource/id").isTextual()).isTrue();
        assertThat(body.at("/resource/id").asText()).isEqualTo(user.getUserId().toString());
        assertThat(body.at("/resource/role").asText()).isEqualTo("USER");
        assertThat(body.get("version").isTextual()).isTrue();
        assertThat(body.get("version").asText()).isEqualTo("0");
        assertThat(body.get("locked").isBoolean()).isTrue();
        assertThat(body.get("locked").asBoolean()).isFalse();
        assertThat(body.get("sessions_revoked").asBoolean()).isFalse();
        assertThat(body.get("lock_expires_at").isNull()).isTrue();
        assertThat(body.get("last_operation").isNull()).isTrue();
        assertContractShape(body, "account_initial");

        mvc.perform(get(BASE + "/accounts/999999").header("X-API-Key", KEY)).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/accounts/abc").header("X-API-Key", KEY)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ LOCK / UNLOCK

    @Test
    void lockIsBoundedEnforcedAndExpires() throws Exception {
        String userToken = token(user);
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + userToken)).andExpect(status().isOk());

        JsonNode locked = read(accountAction("lock", user, "0", IDEM_A, 600));
        assertThat(locked.get("locked").asBoolean()).isTrue();
        assertThat(locked.get("version").asText()).isEqualTo("1");
        assertThat(locked.at("/last_operation/action").asText()).isEqualTo("LOCK_ACCOUNT");
        assertThat(locked.at("/last_operation/idempotency_key").asText()).isEqualTo(IDEM_A);
        Instant expiry = Instant.parse(locked.get("lock_expires_at").asText());
        assertThat(expiry).isEqualTo(Instant.parse("2026-11-30T00:10:00Z"));
        assertContractShape(locked, "account_locked");

        // 기존 토큰 거부, 새 토큰 발급 거부
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + userToken)).andExpect(status().isUnauthorized());
        assertThatThrownBy(() -> token(user)).isInstanceOf(AuthException.class)
                .extracting("reason").isEqualTo("account_locked");

        // 같은 키·같은 조치 재전송은 상태를 바꾸지 않는다. 같은 키로 다른 조치는 거부.
        JsonNode replay = read(accountAction("lock", user, "0", IDEM_A, 600));
        assertThat(replay.get("version").asText()).isEqualTo("1");
        mvc.perform(accountAction("unlock", user, "1", IDEM_A, null)).andExpect(status().isConflict());

        // 서버가 만료를 강제한다(Controller 가 꺼져 있어도 풀린다).
        clock.advanceSeconds(601);
        JsonNode expired = read(adminGet(BASE + "/accounts/" + user.getUserId()));
        assertThat(expired.get("locked").asBoolean()).isFalse();
        assertThat(expired.get("lock_expires_at").isNull()).isTrue();
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + userToken)).andExpect(status().isOk());
    }

    @Test
    void unlockRestoresAccess() throws Exception {
        read(accountAction("lock", user, "0", IDEM_A, 3600));
        JsonNode unlocked = read(accountAction("unlock", user, "1", IDEM_B, null));
        assertThat(unlocked.get("locked").asBoolean()).isFalse();
        assertThat(unlocked.get("version").asText()).isEqualTo("2");
        assertThat(unlocked.at("/last_operation/action").asText()).isEqualTo("UNLOCK_ACCOUNT");
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + token(user))).andExpect(status().isOk());
    }

    @Test
    void mutationPreconditionsAreEnforced() throws Exception {
        String path = BASE + "/accounts/" + user.getUserId() + "/lock";
        Map<String, Object> body = accountBody(user, 600);
        mvc.perform(post(path).header("X-API-Key", KEY).header("Idempotency-Key", IDEM_A)
                .contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(post(path).header("X-API-Key", KEY).header("If-Match", "0")
                .contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
        mvc.perform(accountAction("lock", user, "7", IDEM_A, 600)).andExpect(status().isPreconditionFailed());
        mvc.perform(accountAction("lock", user, "0", IDEM_A, 0)).andExpect(status().isBadRequest());
        mvc.perform(accountAction("lock", user, "0", IDEM_A, 86401)).andExpect(status().isBadRequest());
        mvc.perform(accountAction("lock", user, "0", IDEM_A, null)).andExpect(status().isBadRequest());

        Map<String, Object> wrongTarget = accountBody(user, 600);
        wrongTarget.put("target", "leafy-frontend");
        mvc.perform(post(path).header("X-API-Key", KEY).header("If-Match", "0").header("Idempotency-Key", IDEM_A)
                .contentType("application/json").content(json.writeValueAsString(wrongTarget)))
                .andExpect(status().isBadRequest());
        Map<String, Object> wrongAccount = accountBody(user, 600);
        wrongAccount.put("account_id", admin.getUserId().toString());
        mvc.perform(post(path).header("X-API-Key", KEY).header("If-Match", "0").header("Idempotency-Key", IDEM_A)
                .contentType("application/json").content(json.writeValueAsString(wrongAccount)))
                .andExpect(status().isBadRequest());

        // 아무 거부도 상태를 바꾸지 않았다.
        assertThat(read(adminGet(BASE + "/accounts/" + user.getUserId())).get("version").asText()).isEqualTo("0");
    }

    @Test
    void adminAccountsAreProtected() throws Exception {
        JsonNode view = read(adminGet(BASE + "/accounts/" + admin.getUserId()));
        assertThat(view.at("/resource/role").asText()).isEqualTo("ADMIN");
        mvc.perform(accountAction("lock", admin, "0", IDEM_A, 600)).andExpect(status().isForbidden());
        mvc.perform(accountAction("revoke-sessions", admin, "0", IDEM_A, null)).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------ REVOKE_SESSION

    @Test
    void revokeRejectsOldTokensAndResetsOnNewLogin() throws Exception {
        String oldToken = token(user);

        JsonNode revoked = read(accountAction("revoke-sessions", user, "0", IDEM_A, null));
        assertThat(revoked.get("sessions_revoked").asBoolean()).isTrue();
        assertThat(revoked.get("version").asText()).isEqualTo("1");
        assertThat(revoked.at("/last_operation/action").asText()).isEqualTo("REVOKE_SESSION");
        assertContractShape(revoked, "account_revoked");
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + oldToken)).andExpect(status().isUnauthorized());

        // 새 로그인: 새 epoch 토큰은 통과, 회수 표시는 내려가 다음 사건에서 다시 회수할 수 있다.
        String newToken = token(user);
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + newToken)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + oldToken)).andExpect(status().isUnauthorized());
        JsonNode reissued = read(adminGet(BASE + "/accounts/" + user.getUserId()));
        assertThat(reissued.get("sessions_revoked").asBoolean()).isFalse();
        assertThat(reissued.get("version").asText()).isEqualTo("2");

        read(accountAction("revoke-sessions", user, "2", IDEM_B, null));
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + newToken)).andExpect(status().isUnauthorized());
    }

    @Test
    void stateSurvivesRestart() throws Exception {
        String oldToken = token(user);
        read(accountAction("revoke-sessions", user, "0", IDEM_A, null));
        read(accountAction("lock", user, "1", IDEM_B, 600));
        read(featureAction("disable", "upload", "0", IDEM_C));

        cache.load(); // 재기동 때와 같은 적재 경로
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + oldToken)).andExpect(status().isUnauthorized());
        assertThatThrownBy(() -> token(user)).isInstanceOf(AuthException.class);
        assertThat(cache.featureDisabled("upload")).isTrue();
    }

    // ------------------------------------------------------------ 기능

    @Test
    void disableFeatureBlocksRealUploadHandler() throws Exception {
        when(storage.upload(any(org.springframework.web.multipart.MultipartFile.class), anyString())).thenReturn("/files/journal/x.png");
        String userToken = token(user);
        MockMultipartFile file = new MockMultipartFile("file", "x.png", "image/png", new byte[]{1, 2, 3});

        mvc.perform(multipart("/api/images/upload").file(file).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        JsonNode before = read(adminGet(BASE + "/features/upload"));
        assertThat(before.get("target").asText()).isEqualTo("leafy-backend");
        assertThat(before.at("/resource/id").asText()).isEqualTo("upload");
        assertThat(before.get("enabled").asBoolean()).isTrue();
        assertThat(before.get("version").asText()).isEqualTo("0");
        assertContractShape(before, "feature_enabled");

        JsonNode disabled = read(featureAction("disable", "upload", "0", IDEM_A));
        assertThat(disabled.get("enabled").asBoolean()).isFalse();
        assertThat(disabled.get("version").asText()).isEqualTo("1");
        assertThat(disabled.at("/last_operation/action").asText()).isEqualTo("DISABLE_FEATURE");
        assertThat(disabled.at("/last_operation/idempotency_key").asText()).isEqualTo(IDEM_A);
        assertContractShape(disabled, "feature_disabled");

        mvc.perform(multipart("/api/images/upload").file(file).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isServiceUnavailable());
        // 다른 기능·일반 API 는 그대로다.
        mvc.perform(get("/api/v1/probe/me").header("Authorization", "Bearer " + userToken)).andExpect(status().isOk());

        JsonNode enabled = read(featureAction("enable", "upload", "1", IDEM_B));
        assertThat(enabled.get("enabled").asBoolean()).isTrue();
        mvc.perform(multipart("/api/images/upload").file(file).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        mvc.perform(get(BASE + "/features/unknown").header("X-API-Key", KEY)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ 도우미

    private String token(User u) {
        return tokens.generateToken(new UsernamePasswordAuthenticationToken(u.getEmail(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + u.getRole().name())))).getAccessToken();
    }

    private Map<String, Object> accountBody(User u, Integer duration) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("target", "leafy-backend");
        body.put("account_id", u.getUserId().toString());
        if (duration != null) {
            body.put("duration_seconds", duration);
        }
        body.put("reason", "approved_remediation");
        return body;
    }

    private MockHttpServletRequestBuilder accountAction(String op, User u, String version, String key, Integer duration)
            throws Exception {
        return post(BASE + "/accounts/" + u.getUserId() + "/" + op)
                .header("X-API-Key", KEY).header("If-Match", version).header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsString(accountBody(u, duration)));
    }

    private MockHttpServletRequestBuilder featureAction(String op, String feature, String version, String key)
            throws Exception {
        Map<String, Object> body = Map.of("target", "leafy-backend", "feature_id", feature, "reason", "approved_remediation");
        return post(BASE + "/features/" + feature + "/" + op)
                .header("X-API-Key", KEY).header("If-Match", version).header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsString(body));
    }

    /**
     * 응답이 계약 표본(src/test/resources/remediation-contract)과 같은 키·JSON 타입인지 확인한다.
     * 같은 표본으로 graduation-project 가 실제 Controller 실행기를 돌린다.
     */
    private void assertContractShape(JsonNode actual, String name) throws Exception {
        try (var in = getClass().getResourceAsStream("/remediation-contract/" + name + ".json")) {
            assertShape(name, json.readTree(in), actual);
        }
    }

    private static void assertShape(String path, JsonNode expected, JsonNode actual) {
        assertThat(actual.getNodeType()).as(path).isEqualTo(expected.getNodeType());
        if (expected.isObject()) {
            List<String> expectedKeys = new java.util.ArrayList<>();
            expected.fieldNames().forEachRemaining(expectedKeys::add);
            List<String> actualKeys = new java.util.ArrayList<>();
            actual.fieldNames().forEachRemaining(actualKeys::add);
            assertThat(actualKeys).as(path).containsExactlyInAnyOrderElementsOf(expectedKeys);
            expectedKeys.forEach(k -> assertShape(path + "." + k, expected.get(k), actual.get(k)));
        }
    }

    private MockHttpServletRequestBuilder adminGet(String path) {
        return get(path).header("X-API-Key", KEY);
    }

    private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
        ResultActions result = mvc.perform(request).andExpect(status().isOk());
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
