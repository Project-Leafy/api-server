package com.leafy.remediation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Remediation 이 끈 기능. 행이 없으면 켜져 있다(버전 0). */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "remediation_feature_state")
public class RemediationFeatureState {

    @Id
    @Column(name = "feature_id", length = 64)
    private String featureId;

    @Column(nullable = false)
    private long version;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(length = 32)
    private String lastAction;

    @Column(length = 128)
    private String lastIdempotencyKey;

    private Instant lastOperationAt;

    RemediationFeatureState(String featureId) {
        this.featureId = featureId;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    void record(String action, String idempotencyKey, Instant at) {
        this.lastAction = action;
        this.lastIdempotencyKey = idempotencyKey;
        this.lastOperationAt = at;
        this.version++;
    }
}
