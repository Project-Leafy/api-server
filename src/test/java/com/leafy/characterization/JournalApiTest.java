package com.leafy.characterization;

import com.fasterxml.jackson.databind.JsonNode;
import com.leafy.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class JournalApiTest extends IntegrationTestSupport {

    private static final String RECORD = "{\"record_date\":\"2026-12-01\",\"photo_url\":\"/files/journal/1.jpg\","
            + "\"memo\":\"새 잎이 났다\",\"watered\":true,\"fertilized\":false,\"pruned\":false,\"repotted\":false,"
            + "\"water_amount_type\":\"NORMAL\",\"fertilizer_type\":null}";

    private long write(String token, long plantId) throws Exception {
        return call(auth(post("/api/v1/plants/" + plantId + "/journal"), token)
                .contentType(MediaType.APPLICATION_JSON).content(RECORD), 201).get("record_id").asLong();
    }

    @Test
    void 일지를_쓰고_식물별_목록과_피드에서_본다() throws Exception {
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");

        long recordId = write(token, plantId);

        JsonNode list = call(auth(get("/api/v1/plants/" + plantId + "/journal"), token), 200);
        assertThat(list).hasSize(1);
        JsonNode record = list.get(0);
        assertThat(record.get("record_id").asLong()).isEqualTo(recordId);
        assertThat(record.get("plant_id").asLong()).isEqualTo(plantId);
        assertThat(record.get("plant_nickname").asText()).isEqualTo("몬순이");
        assertThat(record.get("record_date").asText()).isEqualTo("2026-12-01");
        assertThat(record.get("photo_url").asText()).isEqualTo("/files/journal/1.jpg");
        assertThat(record.get("memo").asText()).isEqualTo("새 잎이 났다");
        assertThat(record.get("watered").asBoolean()).isTrue();
        assertThat(record.get("water_amount_type").asText()).isEqualTo("NORMAL");

        assertThat(call(auth(get("/api/v1/journal/feed"), token), 200)).hasSize(1);
    }

    @Test
    void 일지_상세_수정_삭제() throws Exception {
        String token = signUpAndLogin();
        long recordId = write(token, registerPlant(token, "몬순이"));

        assertThat(call(auth(get("/api/v1/journal/" + recordId), token), 200).get("memo").asText()).isEqualTo("새 잎이 났다");

        JsonNode updated = call(auth(patch("/api/v1/journal/" + recordId), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"record_date\":\"2026-12-02\",\"memo\":\"수정\",\"watered\":false,\"fertilized\":true,"
                        + "\"pruned\":false,\"repotted\":false}"), 200);
        assertThat(updated.get("memo").asText()).isEqualTo("수정");
        assertThat(updated.get("fertilized").asBoolean()).isTrue();

        call(auth(delete("/api/v1/journal/" + recordId), token), 204);
        assertThat(call(auth(get("/api/v1/journal/feed"), token), 200)).isEmpty();
    }

    @Test
    void 남의_식물_일지_목록은_404() throws Exception {
        long othersPlant = registerPlant(signUpAndLogin(), "남의 식물");

        JsonNode body = call(auth(get("/api/v1/plants/" + othersPlant + "/journal"), signUpAndLogin()), 404);

        assertThat(body.get("message").asText()).isEqualTo("User does not own this plant.");
    }

    @Test
    void 사진_없는_일지도_저장된다() throws Exception {
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");

        // 앱은 사진을 고르지 않으면 photo_url 을 null 로 보낸다.
        JsonNode created = call(auth(post("/api/v1/plants/" + plantId + "/journal"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"record_date\":\"2026-12-01\",\"photo_url\":null,\"memo\":\"사진 없음\",\"watered\":true}"), 201);

        assertThat(created.get("photo_url").isNull()).isTrue();
        assertThat(created.get("memo").asText()).isEqualTo("사진 없음");
    }

    @Test
    void 날짜_없는_일지는_400() throws Exception {
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");

        JsonNode body = call(auth(post("/api/v1/plants/" + plantId + "/journal"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"photo_url\":\"/files/j.jpg\",\"memo\":\"날짜 없음\"}"), 400);

        assertThat(body.get("reason").asText()).isEqualTo("validation_failed");
        assertThat(body.get("message").asText()).contains("record");
    }
}
