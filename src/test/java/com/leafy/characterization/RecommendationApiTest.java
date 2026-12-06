package com.leafy.characterization;

import com.fasterxml.jackson.databind.JsonNode;
import com.leafy.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class RecommendationApiTest extends IntegrationTestSupport {

    private JsonNode recommend(String token, boolean hasPet) throws Exception {
        return call(auth(post("/api/v1/recommendations"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"preferred_light\":\"MEDIUM\",\"preferred_water\":\"NORMAL\",\"user_skill\":\"EASY\","
                        + "\"growth_speed\":\"NORMAL\",\"has_pet\":" + hasPet + "}"), 200);
    }

    @Test
    void 번들_식물_데이터에서_최대_10개를_추천한다() throws Exception {
        JsonNode result = recommend(signUpAndLogin(), false);

        assertThat(result.size()).isBetween(1, 10);
        JsonNode first = result.get(0);
        assertThat(first.has("species_id")).isTrue();
        assertThat(first.has("korean_name")).isTrue();
        assertThat(first.has("scientific_name")).isTrue();
        assertThat(first.get("tags").isArray()).isTrue();
    }

    @Test
    void 같은_설문이면_같은_결과() throws Exception {
        String token = signUpAndLogin();

        assertThat(recommend(token, true)).isEqualTo(recommend(token, true));
    }
}
