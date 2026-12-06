package com.leafy.characterization;

import com.fasterxml.jackson.databind.JsonNode;
import com.leafy.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class AuthAndUserApiTest extends IntegrationTestSupport {

    @Test
    void 토큰_없이_보호된_API를_부르면_401_JSON() throws Exception {
        JsonNode body = call(get("/api/v1/my-plants"), 401);

        assertThat(body.get("status").asInt()).isEqualTo(401);
        assertThat(body.get("reason").asText()).isEqualTo("unauthenticated");
    }

    @Test
    void 가입_후_로그인하면_내_정보를_snake_case로_돌려준다() throws Exception {
        String token = signUpAndLogin();

        JsonNode me = call(auth(get("/api/v1/users/me"), token), 200);

        assertThat(me.get("nickname").asText()).isEqualTo("테스터");
        assertThat(me.get("current_plants_count").asInt()).isZero();
        assertThat(me.get("onboarding_status").asBoolean()).isFalse();
        assertThat(me.get("role").asText()).isEqualTo("GUEST");
        assertThat(me.has("created_at")).isTrue();
        assertThat(me.has("user_id")).isTrue();
    }

    @Test
    void 위치_갱신은_JSON이_아닌_문자열을_돌려준다() throws Exception {
        String token = signUpAndLogin();

        String body = mockMvc.perform(auth(put("/api/v1/users/location?lat=37.5&lon=127.0"), token))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).isEqualTo("위치 정보가 업데이트되었습니다.");
    }
}
