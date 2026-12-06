package com.leafy.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leafy.global.storage.FileStorageService;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 리팩토링 전 동작을 고정하는 통합 테스트의 공통 기반.
 *
 * <ul>
 *   <li>운영과 같은 dev 프로필 + PostgreSQL 16 컨테이너 위에서 앱 전체를 띄운다.</li>
 *   <li>요청은 실제 보안 필터 체인을 거친다. 토큰은 회원가입·로그인 API 로 받는다.</li>
 *   <li>외부 의존은 대역으로 바꾼다: 파일 저장소(MinIO)는 Mockito, Plant.id 는 MockWebServer.</li>
 * </ul>
 * 모든 하위 클래스가 같은 설정을 쓰므로 Spring 컨텍스트는 한 번만 뜬다.
 */
@SpringBootTest(properties = {
        "app.storage.restore-plant-images=false",
        "app.storage.manage-bucket=false",
        // 테스트 전용 서명 키 (base64, 256bit 이상). 운영 키와 무관하다.
        "jwt.secret=bGVhZnktaW50ZWdyYXRpb24tdGVzdC1vbmx5LWp3dC1zaWduaW5nLWtleS0wMTIzNDU2Nzg5",
        "OPEN_WEATHER_API_KEY=test",
})
@AutoConfigureMockMvc
@Import({PostgresTestContainer.class, Fixtures.class})
public abstract class IntegrationTestSupport {

    public static final String UPLOADED_URL = "/files/test/uploaded.jpg";

    private static final MockWebServer PLANT_ID = new MockWebServer();
    private static final AtomicReference<Dispatcher> PLANT_ID_DISPATCHER = new AtomicReference<>();

    static {
        PLANT_ID.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                Dispatcher current = PLANT_ID_DISPATCHER.get();
                return current != null ? current.dispatch(request) : new MockResponse().setResponseCode(503);
            }
        });
        try {
            PLANT_ID.start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void externalApis(DynamicPropertyRegistry registry) {
        registry.add("plant.id.base-url", () -> PLANT_ID.url("/api/v3").toString());
        registry.add("plant.id.api-key", () -> "test-key");
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected Fixtures fixtures;

    @MockitoBean
    protected FileStorageService fileStorageService;

    @BeforeEach
    void stubStorage() throws IOException {
        when(fileStorageService.upload(any(), anyString())).thenReturn(UPLOADED_URL);
        PLANT_ID_DISPATCHER.set(null);
    }

    @AfterAll
    static void noop() {
        // MockWebServer 는 JVM 종료 때 함께 닫힌다. 컨텍스트 캐시와 수명을 맞추기 위해 여기서 닫지 않는다.
    }

    /** Plant.id 대역이 돌려줄 응답을 정한다. 경로(/identification, /health_assessment 등)별로 분기할 수 있다. */
    protected void plantIdRespondsWith(Dispatcher dispatcher) {
        PLANT_ID_DISPATCHER.set(dispatcher);
    }

    protected static MockResponse jsonResponse(String body) {
        return new MockResponse().setHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE).setBody(body);
    }

    /** 새 사용자를 가입시키고 로그인해 받은 access token 을 돌려준다. 테스트끼리 겹치지 않도록 아이디는 무작위다. */
    protected String signUpAndLogin() throws Exception {
        String loginId = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = "password123";
        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "login_id", loginId,
                                "password", password,
                                "email", loginId + "@example.com",
                                "nickname", "테스터"))))
                .andExpect(status().isCreated());
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("login_id", loginId, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return readTree(body).get("access_token").asText();
    }

    protected static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header("Authorization", "Bearer " + token);
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    protected JsonNode readTree(String body) throws Exception {
        return objectMapper.readTree(body);
    }

    /** 요청을 보내고 상태 코드를 확인한 뒤 응답 본문을 JSON 으로 돌려준다. */
    protected JsonNode call(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return body.isEmpty() ? objectMapper.nullNode() : readTree(body);
    }

    /** 내 식물을 하나 등록하고 my_plant_id 를 돌려준다. */
    protected long registerPlant(String token, String nickname) throws Exception {
        long speciesId = fixtures.monstera().getSpeciesId();
        JsonNode created = call(auth(post("/api/v1/my-plants"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "species_id", speciesId,
                        "nickname", nickname,
                        "image_url", "/files/plants/a.jpg",
                        "adoption_date", "2026-11-01",
                        "identification_result", "[]"))), 201);
        return created.get("my_plant_id").asLong();
    }
}
