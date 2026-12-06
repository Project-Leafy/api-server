package com.leafy.characterization;

import com.fasterxml.jackson.databind.JsonNode;
import com.leafy.support.IntegrationTestSupport;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** 식물 식별·건강 진단. Plant.id 는 MockWebServer 로 대신한다. */
class PlantIdApiTest extends IntegrationTestSupport {

    private static final MockMultipartFile IMAGE =
            new MockMultipartFile("image", "leaf.jpg", "image/jpeg", new byte[]{1, 2, 3});

    private static final String IDENTIFICATION = """
            {"status":"COMPLETED","result":{
              "is_plant":{"probability":0.99,"binary":true,"threshold":0.5},
              "classification":{"suggestions":[
                {"id":"s1","name":"Ficus elastica %s","probability":0.91,
                 "details":{"common_names":["고무나무"],"url":"https://example.com/ficus",
                            "description":{"value":"잎이 두꺼운 관엽식물"}}},
                {"id":"s2","name":"Ficus lyrata","probability":0.05}
              ]}}}
            """;

    private static final String HEALTH = """
            {"status":"COMPLETED","result":{
              "is_plant":{"probability":0.99,"binary":true,"threshold":0.5},
              "is_healthy":{"probability":0.12,"binary":false},
              "disease":{"suggestions":[
                {"id":"d1","name":"잎마름병","probability":0.83,
                 "details":{"treatment":{"prevention":["통풍을 좋게 한다"],"biological":[],"chemical":["살균제"]}}}
              ]}}}
            """;

    private void plantIdReturns(String identification, String health) {
        plantIdRespondsWith(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() == null ? "" : request.getPath();
                if (path.contains("/identification")) return jsonResponse(identification);
                if (path.contains("/health_assessment")) return jsonResponse(health);
                return new MockResponse().setResponseCode(404);
            }
        });
    }

    @Test
    void 사진으로_식별하면_업로드_URL과_후보_목록과_종_ID를_준다() throws Exception {
        String scientific = String.valueOf(System.nanoTime());
        plantIdReturns(IDENTIFICATION.formatted(scientific), HEALTH);
        String token = signUpAndLogin();

        JsonNode body = call(auth(multipart("/api/v1/plants/identify").file(IMAGE)
                .param("lat", "37.5").param("lon", "127.0"), token), 200);

        assertThat(body.toString()).contains(UPLOADED_URL);
        assertThat(body.toString()).contains("Ficus elastica " + scientific);
        assertThat(body.toString()).contains("고무나무");
    }

    @Test
    void 진단하면_기록이_남고_식물이_SICK이_된다() throws Exception {
        plantIdReturns(IDENTIFICATION.formatted("x"), HEALTH);
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");

        JsonNode diagnosis = call(auth(multipart("/api/v1/diagnosis").file(IMAGE)
                .param("myPlantId", String.valueOf(plantId)), token), 200);

        assertThat(diagnosis.toString()).contains("잎마름병");
        assertThat(call(auth(get("/api/v1/my-plants/" + plantId + "/status"), token), 200).asText()).isEqualTo("SICK");
        assertThat(call(auth(get("/api/v1/diagnosis/plants/" + plantId), token), 200)).hasSize(1);
    }

    @Test
    void 진단_기록이_있는_식물도_삭제된다() throws Exception {
        plantIdReturns(IDENTIFICATION.formatted("x"), HEALTH);
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");
        call(auth(multipart("/api/v1/diagnosis").file(IMAGE)
                .param("myPlantId", String.valueOf(plantId)), token), 200);

        call(auth(delete("/api/v1/my-plants/" + plantId), token), 204);

        assertThat(call(auth(get("/api/v1/my-plants"), token), 200)).isEmpty();
    }

    @Test
    void 남의_식물_진단은_403() throws Exception {
        plantIdReturns(IDENTIFICATION.formatted("x"), HEALTH);
        long othersPlant = registerPlant(signUpAndLogin(), "남의 식물");

        call(auth(multipart("/api/v1/diagnosis").file(IMAGE)
                .param("myPlantId", String.valueOf(othersPlant)), signUpAndLogin()), 403);
    }

    @Test
    void 남의_식물_진단_기록은_목록도_상세도_403() throws Exception {
        plantIdReturns(IDENTIFICATION.formatted("x"), HEALTH);
        String owner = signUpAndLogin();
        long plantId = registerPlant(owner, "몬순이");
        JsonNode diagnosis = call(auth(multipart("/api/v1/diagnosis").file(IMAGE)
                .param("myPlantId", String.valueOf(plantId)), owner), 200);
        String me = signUpAndLogin();

        call(auth(get("/api/v1/diagnosis/plants/" + plantId), me), 403);
        call(auth(get("/api/v1/diagnosis/" + diagnosis.get("diagnosis_id").asLong()), me), 403);
        call(auth(get("/api/v1/diagnosis/" + diagnosis.get("diagnosis_id").asLong()), owner), 200);
    }

    @Test
    void 없는_식물_진단은_404() throws Exception {
        call(auth(multipart("/api/v1/diagnosis").file(IMAGE).param("myPlantId", "99999999"), signUpAndLogin()), 404);
    }
}
