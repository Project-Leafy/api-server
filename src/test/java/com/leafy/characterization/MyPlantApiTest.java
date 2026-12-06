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

class MyPlantApiTest extends IntegrationTestSupport {

    @Test
    void 등록하면_201과_종_정보를_합친_응답() throws Exception {
        String token = signUpAndLogin();
        long speciesId = fixtures.monstera().getSpeciesId();

        JsonNode created = call(auth(post("/api/v1/my-plants"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"species_id\":" + speciesId + ",\"nickname\":\"몬순이\",\"image_url\":\"/files/a.jpg\","
                        + "\"adoption_date\":\"2026-11-01\",\"identification_result\":\"[]\"}"), 201);

        assertThat(created.get("nickname").asText()).isEqualTo("몬순이");
        assertThat(created.get("adoption_date").asText()).isEqualTo("2026-11-01");
        assertThat(created.get("plant_species_name").asText()).isEqualTo("몬스테라");
        assertThat(created.get("optimal_temp").asText()).isEqualTo("18~27");
        assertThat(created.get("management_tip").asText()).isEqualTo("흙이 마르면 물을 주세요");
        assertThat(created.get("toxicity_info").asText()).isEqualTo("반려동물에게 독성이 있습니다");
    }

    @Test
    void 목록은_내_식물만_보인다() throws Exception {
        String mine = signUpAndLogin();
        String other = signUpAndLogin();
        registerPlant(mine, "내 식물");
        registerPlant(other, "남의 식물");

        JsonNode list = call(auth(get("/api/v1/my-plants"), mine), 200);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("nickname").asText()).isEqualTo("내 식물");
    }

    @Test
    void 상세는_plant_id_키를_쓰고_식별_후보를_배열로_준다() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");

        JsonNode detail = call(auth(get("/api/v1/my-plants/" + id), token), 200);

        assertThat(detail.get("plant_id").asLong()).isEqualTo(id);
        assertThat(detail.get("identification_candidates").isArray()).isTrue();
    }

    @Test
    void 없는_식물_상세는_404() throws Exception {
        String token = signUpAndLogin();

        JsonNode body = call(auth(get("/api/v1/my-plants/99999999"), token), 404);

        assertThat(body.get("reason").asText()).isEqualTo("not_found");
    }

    @Test
    void 남의_식물_상세는_403() throws Exception {
        long othersPlant = registerPlant(signUpAndLogin(), "남의 식물");

        JsonNode body = call(auth(get("/api/v1/my-plants/" + othersPlant), signUpAndLogin()), 403);

        assertThat(body.get("reason").asText()).isEqualTo("forbidden");
    }

    @Test
    void 별명과_입양일을_수정한다() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");

        JsonNode updated = call(auth(patch("/api/v1/my-plants/" + id), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"몬몬\",\"adoption_date\":\"2026-10-01\"}"), 200);

        assertThat(updated.get("nickname").asText()).isEqualTo("몬몬");
        assertThat(updated.get("adoption_date").asText()).isEqualTo("2026-10-01");
    }

    @Test
    void 남의_식물_수정은_403_평문() throws Exception {
        long othersPlant = registerPlant(signUpAndLogin(), "남의 식물");

        String body = mockMvc.perform(auth(patch("/api/v1/my-plants/" + othersPlant), signUpAndLogin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"x\"}"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).isEqualTo("수정 권한이 없습니다.");
    }

    @Test
    void 상태는_HEALTHY로_시작하고_WITHERED로_바꿀_수_있다() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");

        assertThat(call(auth(get("/api/v1/my-plants/" + id + "/status"), token), 200).asText()).isEqualTo("HEALTHY");
        call(auth(patch("/api/v1/my-plants/" + id + "/status"), token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"WITHERED\"}"), 200);
        assertThat(call(auth(get("/api/v1/my-plants/" + id + "/status"), token), 200).asText()).isEqualTo("WITHERED");
    }

    @Test
    void SICK으로_직접_바꾸면_400() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");

        JsonNode body = call(auth(patch("/api/v1/my-plants/" + id + "/status"), token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SICK\"}"), 400);

        assertThat(body.get("reason").asText()).isEqualTo("invalid_request");
        assertThat(call(auth(get("/api/v1/my-plants/" + id + "/status"), token), 200).asText()).isEqualTo("HEALTHY");
    }

    @Test
    void 남의_식물_상태_변경과_조회는_403() throws Exception {
        long othersPlant = registerPlant(signUpAndLogin(), "남의 식물");
        String me = signUpAndLogin();

        call(auth(patch("/api/v1/my-plants/" + othersPlant + "/status"), me)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"WITHERED\"}"), 403);
        call(auth(get("/api/v1/my-plants/" + othersPlant + "/status"), me), 403);
    }

    @Test
    void 일정이_없는_식물은_삭제된다() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");

        call(auth(delete("/api/v1/my-plants/" + id), token), 204);

        assertThat(call(auth(get("/api/v1/my-plants"), token), 200)).isEmpty();
    }

    @Test
    void 남의_식물_삭제는_403이고_식물은_남는다() throws Exception {
        String owner = signUpAndLogin();
        long othersPlant = registerPlant(owner, "남의 식물");

        call(auth(delete("/api/v1/my-plants/" + othersPlant), signUpAndLogin()), 403);

        assertThat(call(auth(get("/api/v1/my-plants"), owner), 200)).hasSize(1);
    }

    @Test
    void 일정과_등록_알림이_있는_식물도_삭제되고_알림_기록은_남는다() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");
        call(auth(post("/api/v1/schedules"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plant_id\":" + id + ",\"schedule_type\":\"WATERING\",\"next_due_date\":\"2026-12-10\",\"frequency_days\":7}"), 200);

        call(auth(delete("/api/v1/my-plants/" + id), token), 204);

        assertThat(call(auth(get("/api/v1/my-plants"), token), 200)).isEmpty();
        assertThat(call(auth(get("/api/v1/schedules"), token), 200)).isEmpty();
        JsonNode inbox = call(auth(get("/api/v1/notifications"), token), 200);
        assertThat(inbox).hasSize(1);
        assertThat(inbox.get(0).get("plant_id").isNull()).isTrue();
        assertThat(inbox.get(0).get("message").asText()).contains("몬순이");
    }

    @Test
    void 일지가_있는_식물도_삭제된다() throws Exception {
        String token = signUpAndLogin();
        long id = registerPlant(token, "몬순이");
        call(auth(post("/api/v1/plants/" + id + "/journal"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"record_date\":\"2026-12-01\",\"photo_url\":\"/files/j.jpg\",\"watered\":true,"
                        + "\"fertilized\":false,\"pruned\":false,\"repotted\":false}"), 201);

        call(auth(delete("/api/v1/my-plants/" + id), token), 204);

        assertThat(call(auth(get("/api/v1/journal/feed"), token), 200)).isEmpty();
    }

    @Test
    void 종별_관리_주기() throws Exception {
        String token = signUpAndLogin();
        long speciesId = fixtures.monstera().getSpeciesId();

        JsonNode care = call(auth(get("/api/v1/plant-species/" + speciesId + "/care-info"), token), 200);

        assertThat(care.get("water_cycle").asInt()).isEqualTo(7);
        assertThat(care.get("fertilizer_cycle").asInt()).isEqualTo(14);
        assertThat(care.get("repot_cycle").asInt()).isEqualTo(730);
    }
}
