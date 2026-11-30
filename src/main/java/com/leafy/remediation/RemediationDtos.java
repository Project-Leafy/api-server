package com.leafy.remediation;

/**
 * Remediation 관리 API 의 요청·응답.
 *
 * <p>JSON 필드명은 전역 SNAKE_CASE 를 따른다. 필드 이름·타입은 Controller 계약
 * (graduation-project aiops/remediation/executor/app_api.py) 의 readback 경로와 맞춘다.
 * resource.id 와 version 은 문자열이다(Controller 가 타입까지 비교한다).
 */
public final class RemediationDtos {

    private RemediationDtos() {
    }

    public record AccountActionRequest(String target, String accountId, Integer durationSeconds, String reason) {
    }

    public record FeatureActionRequest(String target, String featureId, String reason) {
    }

    public record AccountResource(String id, String role) {
    }

    public record FeatureResource(String id) {
    }

    public record LastOperation(String action, String idempotencyKey, String at) {
    }

    public record AccountView(String target, AccountResource resource, String version, boolean locked,
                              String lockExpiresAt, boolean sessionsRevoked, LastOperation lastOperation) {
    }

    public record FeatureView(String target, FeatureResource resource, String version, boolean enabled,
                              LastOperation lastOperation) {
    }
}
