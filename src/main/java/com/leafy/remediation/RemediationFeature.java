package com.leafy.remediation;

import java.util.Arrays;
import java.util.Optional;

/**
 * Remediation 이 끌 수 있는 기능과 실제로 막는 요청.
 *
 * <p>목록은 코드에 고정한다. 조치 요청이 임의 경로를 기능으로 지정할 수 없게 하기 위해서다.
 * 조회(GET)는 막지 않고, 외부 API 호출·저장소 쓰기가 일어나는 요청만 막는다.
 */
public enum RemediationFeature {
    /** 사진 업로드 (MinIO 쓰기) */
    UPLOAD("upload", "POST", "/api/images/upload"),
    /** 식물 진단 (사진 업로드 + 외부 AI 호출) */
    DIAGNOSIS("diagnosis", "POST", "/api/v1/diagnosis"),
    /** 식물 식별 (사진 업로드 + Plant.id 호출) */
    PLANT_IDENTIFICATION("plant-identification", "POST", "/api/v1/plants/identify"),
    /** 식물 추천 계산 (외부 API 호출) */
    RECOMMENDATIONS("recommendations", "POST", "/api/v1/recommendations");

    private final String id;
    private final String method;
    private final String path;

    RemediationFeature(String id, String method, String path) {
        this.id = id;
        this.method = method;
        this.path = path;
    }

    public String id() {
        return id;
    }

    public String method() {
        return method;
    }

    public String path() {
        return path;
    }

    public static Optional<RemediationFeature> fromId(String id) {
        return Arrays.stream(values()).filter(f -> f.id.equals(id)).findFirst();
    }
}
