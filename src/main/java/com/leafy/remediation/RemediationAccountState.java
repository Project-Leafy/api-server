package com.leafy.remediation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Remediation 이 계정에 건 조치 상태. 조치를 한 번도 받지 않은 계정은 행이 없다(버전 0).
 *
 * <p>version 은 상태가 바뀔 때마다 1씩 올린다. Controller 는 이 값을 If-Match 로 보내고,
 * 조치 뒤 값이 바뀌었는지로 실제 변경을 확인한다. JPA @Version 은 첫 저장 값이 0 이라 쓰지 않는다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "remediation_account_state")
public class RemediationAccountState {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false)
    private long version;

    /** 이 시각 전까지 잠김. null 이면 잠금 없음. 만료는 요청 시점 비교로 서버가 강제한다. */
    private Instant lockedUntil;

    /** JWT 의 sep claim 과 같아야 유효하다. 세션 회수 때 1 올린다. */
    @Column(nullable = false)
    private int sessionEpoch;

    /** 회수 뒤 새 토큰이 아직 발급되지 않았으면 true. 새 로그인 때 false 로 돌아간다. */
    @Column(nullable = false)
    private boolean sessionsRevoked;

    @Column(length = 32)
    private String lastAction;

    @Column(length = 128)
    private String lastIdempotencyKey;

    private Instant lastOperationAt;

    RemediationAccountState(Long userId) {
        this.userId = userId;
    }

    boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    void lock(Instant until) {
        this.lockedUntil = until;
    }

    void unlock() {
        this.lockedUntil = null;
    }

    void revokeSessions() {
        this.sessionEpoch++;
        this.sessionsRevoked = true;
    }

    void markReissued() {
        this.sessionsRevoked = false;
        this.version++;
    }

    void record(String action, String idempotencyKey, Instant at) {
        this.lastAction = action;
        this.lastIdempotencyKey = idempotencyKey;
        this.lastOperationAt = at;
        this.version++;
    }
}
