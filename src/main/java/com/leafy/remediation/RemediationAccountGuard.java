package com.leafy.remediation;

import com.leafy.auth.exception.AuthException;
import com.leafy.remediation.RemediationStateCache.AccountSnapshot;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * JWT 발급·검증 때 Remediation 의 계정 조치를 적용한다. 메모리 캐시만 읽는다.
 *
 * <ul>
 *   <li>잠긴 계정: 토큰 발급 거부, 기존 토큰도 잠금이 끝날 때까지 거부</li>
 *   <li>세션 회수: 토큰의 sep claim 이 현재 epoch 와 다르면 거부 (sep 없는 기존 토큰은 0)</li>
 * </ul>
 */
@Component
public class RemediationAccountGuard {

    public static final String LOCKED = "account_locked";
    public static final String REVOKED = "session_revoked";

    private final RemediationStateCache cache;
    private final RemediationAdminService service;
    private final Clock clock;

    public RemediationAccountGuard(RemediationStateCache cache, RemediationAdminService service,
                                   ObjectProvider<Clock> clock) {
        this.cache = cache;
        this.service = service;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    /** 새 토큰에 넣을 epoch. 잠긴 계정이면 발급하지 않는다. */
    public int onTokenIssued(String email) {
        AccountSnapshot snapshot = cache.account(email);
        if (snapshot == null) {
            return 0;
        }
        if (snapshot.locked(clock.instant())) {
            throw AuthException.accountLocked();
        }
        if (snapshot.sessionsRevoked()) {
            service.markSessionReissued(snapshot.userId(), email);
        }
        return snapshot.sessionEpoch();
    }

    /** 거부 사유. 통과면 null. */
    public String rejectReason(String email, int tokenEpoch) {
        AccountSnapshot snapshot = cache.account(email);
        if (snapshot == null) {
            return null;
        }
        if (snapshot.locked(clock.instant())) {
            return LOCKED;
        }
        return tokenEpoch == snapshot.sessionEpoch() ? null : REVOKED;
    }
}
