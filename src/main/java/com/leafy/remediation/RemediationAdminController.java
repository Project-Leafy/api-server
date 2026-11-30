package com.leafy.remediation;

import com.leafy.remediation.RemediationDtos.AccountActionRequest;
import com.leafy.remediation.RemediationDtos.AccountView;
import com.leafy.remediation.RemediationDtos.FeatureActionRequest;
import com.leafy.remediation.RemediationDtos.FeatureView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remediation Controller 전용 관리 API. 서비스 API 키(RemediationApiKeyFilter)로만 들어온다.
 * 경로·필드는 graduation-project docs/remote/APP_API_EXECUTOR_CONTRACT.md 의 Leafy 계약이다.
 */
@Slf4j
@RestController
@RequestMapping(RemediationAdminController.PREFIX)
@RequiredArgsConstructor
public class RemediationAdminController {

    public static final String PREFIX = "/api/admin/remediation";

    private final RemediationAdminService service;

    @GetMapping("/accounts/{id}")
    public AccountView account(@PathVariable String id) {
        return service.account(id);
    }

    @PostMapping("/accounts/{id}/lock")
    public AccountView lock(@PathVariable String id, @RequestBody AccountActionRequest body,
                            @RequestHeader(value = "If-Match", required = false) String ifMatch,
                            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.applyAccount(RemediationAdminService.LOCK, id, body, ifMatch, key);
    }

    @PostMapping("/accounts/{id}/unlock")
    public AccountView unlock(@PathVariable String id, @RequestBody AccountActionRequest body,
                              @RequestHeader(value = "If-Match", required = false) String ifMatch,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.applyAccount(RemediationAdminService.UNLOCK, id, body, ifMatch, key);
    }

    @PostMapping("/accounts/{id}/revoke-sessions")
    public AccountView revoke(@PathVariable String id, @RequestBody AccountActionRequest body,
                              @RequestHeader(value = "If-Match", required = false) String ifMatch,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.applyAccount(RemediationAdminService.REVOKE, id, body, ifMatch, key);
    }

    @GetMapping("/features/{id}")
    public FeatureView feature(@PathVariable String id) {
        return service.feature(id);
    }

    @PostMapping("/features/{id}/disable")
    public FeatureView disable(@PathVariable String id, @RequestBody FeatureActionRequest body,
                               @RequestHeader(value = "If-Match", required = false) String ifMatch,
                               @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.applyFeature(RemediationAdminService.DISABLE, id, body, ifMatch, key);
    }

    @PostMapping("/features/{id}/enable")
    public FeatureView enable(@PathVariable String id, @RequestBody FeatureActionRequest body,
                              @RequestHeader(value = "If-Match", required = false) String ifMatch,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.applyFeature(RemediationAdminService.ENABLE, id, body, ifMatch, key);
    }

    @ExceptionHandler(RemediationException.class)
    public ResponseEntity<Map<String, Object>> rejected(RemediationException e) {
        log.warn("[REMEDIATION] 조치 거부 status={} reason={}", e.getStatus().value(), e.getReason());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", e.getStatus().value());
        body.put("reason", e.getReason());
        return ResponseEntity.status(e.getStatus()).body(body);
    }
}
