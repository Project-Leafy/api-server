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

class ScheduleAndNotificationApiTest extends IntegrationTestSupport {

    private void addWatering(String token, long plantId) throws Exception {
        JsonNode body = call(auth(post("/api/v1/schedules"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plant_id\":" + plantId + ",\"schedule_type\":\"WATERING\","
                        + "\"next_due_date\":\"2026-12-10\",\"frequency_days\":7}"), 200);
        assertThat(body.get("message").asText()).isEqualTo("일정이 성공적으로 추가되었습니다.");
    }

    @Test
    void 일정_목록은_다른_API와_달리_camelCase다() throws Exception {
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");
        addWatering(token, plantId);

        JsonNode schedule = call(auth(get("/api/v1/schedules"), token), 200).get(0);

        assertThat(schedule.get("plantId").asLong()).isEqualTo(plantId);
        assertThat(schedule.get("plantNickname").asText()).isEqualTo("몬순이");
        assertThat(schedule.get("scheduleType").asText()).isEqualTo("WATERING");
        assertThat(schedule.get("nextDueDate").asText()).isEqualTo("2026-12-10");
        assertThat(schedule.get("frequencyDays").asInt()).isEqualTo(7);
        assertThat(schedule.has("scheduleId")).isTrue();
    }

    @Test
    void 일정은_내_것만_보인다() throws Exception {
        String token = signUpAndLogin();
        addWatering(token, registerPlant(token, "몬순이"));

        assertThat(call(auth(get("/api/v1/schedules"), token), 200)).hasSize(1);
        assertThat(call(auth(get("/api/v1/schedules"), signUpAndLogin()), 200)).isEmpty();
    }

    @Test
    void 일정을_삭제해도_등록_알림_기록은_남는다() throws Exception {
        String token = signUpAndLogin();
        addWatering(token, registerPlant(token, "몬순이"));
        long scheduleId = call(auth(get("/api/v1/schedules"), token), 200).get(0).get("scheduleId").asLong();

        call(auth(delete("/api/v1/schedules/" + scheduleId), token), 204);

        assertThat(call(auth(get("/api/v1/schedules"), token), 200)).isEmpty();
        assertThat(call(auth(get("/api/v1/notifications"), token), 200)).hasSize(1);
    }

    @Test
    void 남의_식물에_일정을_만들거나_남의_일정을_지우면_403() throws Exception {
        String owner = signUpAndLogin();
        long plantId = registerPlant(owner, "몬순이");
        addWatering(owner, plantId);
        long scheduleId = call(auth(get("/api/v1/schedules"), owner), 200).get(0).get("scheduleId").asLong();
        String me = signUpAndLogin();

        call(auth(post("/api/v1/schedules"), me)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plant_id\":" + plantId + ",\"schedule_type\":\"REPOTTING\","
                        + "\"next_due_date\":\"2026-12-10\",\"frequency_days\":365}"), 403);
        call(auth(delete("/api/v1/schedules/" + scheduleId), me), 403);
        call(auth(delete("/api/v1/schedules/99999999"), me), 404);
    }

    @Test
    void 초기_일정_설정() throws Exception {
        String token = signUpAndLogin();
        long plantId = registerPlant(token, "몬순이");

        JsonNode body = call(auth(post("/api/v1/schedules/initial-setup"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"plant_id\":" + plantId + ",\"schedule_type\":\"FERTILIZING\",\"mode\":\"AUTO\"}]"), 200);

        assertThat(body.get("message").asText()).isEqualTo("초기 관리 일정이 성공적으로 설정되었습니다.");
    }

    @Test
    void 일정을_등록하면_앱_알림함에_등록_알림이_쌓인다() throws Exception {
        String token = signUpAndLogin();
        addWatering(token, registerPlant(token, "몬순이"));

        JsonNode list = call(auth(get("/api/v1/notifications"), token), 200);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("notification_type").asText()).isEqualTo("SCHEDULE_CREATED");
        assertThat(list.get(0).get("is_read").asBoolean()).isFalse();
        assertThat(list.get(0).get("plant_nickname").asText()).isEqualTo("몬순이");
        assertThat(call(auth(get("/api/v1/notifications/unread-count"), token), 200).get("count").asLong()).isEqualTo(1);

        call(auth(patch("/api/v1/notifications/read-all"), token), 204);
        assertThat(call(auth(get("/api/v1/notifications/unread-count"), token), 200).get("count").asLong()).isZero();
    }
}
