package com.leafy.remediation;

import com.leafy.remediation.RemediationDtos.AccountActionRequest;
import com.leafy.remediation.RemediationDtos.AccountResource;
import com.leafy.remediation.RemediationDtos.AccountView;
import com.leafy.remediation.RemediationDtos.FeatureActionRequest;
import com.leafy.remediation.RemediationDtos.FeatureResource;
import com.leafy.remediation.RemediationDtos.FeatureView;
import com.leafy.remediation.RemediationDtos.LastOperation;
import com.leafy.user.domain.Role;
import com.leafy.user.domain.User;
import com.leafy.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;

/**
 * 계정 잠금·해제·세션 회수, 기능 끄기·켜기.
 *
 * <p>모든 변경은 If-Match(현재 version)와 Idempotency-Key 를 요구한다.
 * 같은 키로 같은 조치를 다시 보내면 상태를 바꾸지 않고 현재 상태를 돌려준다.
 * 상태·version·마지막 조치 기록은 한 행에 함께 커밋된다.
 */
@Slf4j
@Service
public class RemediationAdminService {

    public static final String LOCK = "LOCK_ACCOUNT";
    public static final String UNLOCK = "UNLOCK_ACCOUNT";
    public static final String REVOKE = "REVOKE_SESSION";
    public static final String DISABLE = "DISABLE_FEATURE";
    public static final String ENABLE = "ENABLE_FEATURE";

    static final int MAX_LOCK_SECONDS = 86400;
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{16,128}$");

    private final RemediationAccountStateRepository accountStates;
    private final RemediationFeatureStateRepository featureStates;
    private final UserRepository users;
    private final RemediationStateCache cache;
    private final String target;
    private final Clock clock;

    public RemediationAdminService(RemediationAccountStateRepository accountStates,
                                   RemediationFeatureStateRepository featureStates,
                                   UserRepository users,
                                   RemediationStateCache cache,
                                   @Value("${app.remediation.target:leafy-backend}") String target,
                                   ObjectProvider<Clock> clock) {
        this.accountStates = accountStates;
        this.featureStates = featureStates;
        this.users = users;
        this.cache = cache;
        this.target = target;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    // ---------------------------------------------------------------- 계정

    @Transactional(readOnly = true)
    public AccountView account(String accountId) {
        User user = user(accountId);
        return view(user, accountStates.findById(user.getUserId()).orElse(null));
    }

    @Transactional
    public AccountView applyAccount(String action, String accountId, AccountActionRequest body,
                                    String ifMatch, String idempotencyKey) {
        checkHeaders(ifMatch, idempotencyKey);
        if (body == null || !target.equals(body.target()) || !accountId.equals(body.accountId())) {
            throw new RemediationException(HttpStatus.BAD_REQUEST, "target_or_resource_mismatch");
        }
        checkReason(body.reason());
        Integer duration = body.durationSeconds();
        if (LOCK.equals(action) && (duration == null || duration < 1 || duration > MAX_LOCK_SECONDS)) {
            throw new RemediationException(HttpStatus.BAD_REQUEST, "invalid_lock_duration");
        }
        if (!LOCK.equals(action) && duration != null) {
            throw new RemediationException(HttpStatus.BAD_REQUEST, "unexpected_lock_duration");
        }
        User user = user(accountId);
        RemediationAccountState state = accountStates.findForUpdate(user.getUserId()).orElse(null);
        if (replay(state == null ? null : state.getLastIdempotencyKey(),
                state == null ? null : state.getLastAction(), action, idempotencyKey)) {
            return view(user, state);
        }
        checkVersion(state == null ? 0 : state.getVersion(), ifMatch);
        if (user.getRole() == Role.ADMIN) {
            throw new RemediationException(HttpStatus.FORBIDDEN, "protected_account");
        }
        if (state == null) {
            state = new RemediationAccountState(user.getUserId());
        }
        Instant now = clock.instant();
        switch (action) {
            case LOCK -> state.lock(now.plusSeconds(duration).truncatedTo(ChronoUnit.SECONDS));
            case UNLOCK -> state.unlock();
            case REVOKE -> state.revokeSessions();
            default -> throw new IllegalArgumentException(action);
        }
        state.record(action, idempotencyKey, now);
        accountStates.save(state);
        cache.putAccount(user.getEmail(), state);
        log.warn("[REMEDIATION] {} userId={} version={} reason={}", action, user.getUserId(), state.getVersion(),
                sanitize(body.reason()));
        return view(user, state);
    }

    /** 회수된 계정에 새 토큰이 발급되면 다시 회수할 수 있도록 표시를 내린다. */
    @Transactional
    public void markSessionReissued(Long userId, String email) {
        accountStates.findForUpdate(userId).filter(RemediationAccountState::isSessionsRevoked).ifPresent(state -> {
            state.markReissued();
            accountStates.save(state);
            cache.putAccount(email, state);
        });
    }

    // ---------------------------------------------------------------- 기능

    @Transactional(readOnly = true)
    public FeatureView feature(String featureId) {
        RemediationFeature feature = feature0(featureId);
        return view(feature, featureStates.findById(feature.id()).orElse(null));
    }

    @Transactional
    public FeatureView applyFeature(String action, String featureId, FeatureActionRequest body,
                                    String ifMatch, String idempotencyKey) {
        checkHeaders(ifMatch, idempotencyKey);
        if (body == null || !target.equals(body.target()) || !featureId.equals(body.featureId())) {
            throw new RemediationException(HttpStatus.BAD_REQUEST, "target_or_resource_mismatch");
        }
        checkReason(body.reason());
        RemediationFeature feature = feature0(featureId);
        RemediationFeatureState state = featureStates.findForUpdate(feature.id()).orElse(null);
        if (replay(state == null ? null : state.getLastIdempotencyKey(),
                state == null ? null : state.getLastAction(), action, idempotencyKey)) {
            return view(feature, state);
        }
        checkVersion(state == null ? 0 : state.getVersion(), ifMatch);
        if (state == null) {
            state = new RemediationFeatureState(feature.id());
        }
        switch (action) {
            case DISABLE -> state.setEnabled(false);
            case ENABLE -> state.setEnabled(true);
            default -> throw new IllegalArgumentException(action);
        }
        state.record(action, idempotencyKey, clock.instant());
        featureStates.save(state);
        cache.putFeature(state);
        log.warn("[REMEDIATION] {} feature={} version={} reason={}", action, feature.id(), state.getVersion(),
                sanitize(body.reason()));
        return view(feature, state);
    }

    // ---------------------------------------------------------------- 공통

    private User user(String accountId) {
        long id;
        try {
            id = Long.parseLong(accountId);
        } catch (NumberFormatException e) {
            throw new RemediationException(HttpStatus.NOT_FOUND, "account_not_found");
        }
        return users.findById(id).orElseThrow(() -> new RemediationException(HttpStatus.NOT_FOUND, "account_not_found"));
    }

    private static RemediationFeature feature0(String featureId) {
        return RemediationFeature.fromId(featureId)
                .orElseThrow(() -> new RemediationException(HttpStatus.NOT_FOUND, "feature_not_found"));
    }

    private static void checkHeaders(String ifMatch, String idempotencyKey) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new RemediationException(HttpStatus.PRECONDITION_REQUIRED, "if_match_required");
        }
        if (idempotencyKey == null || !KEY.matcher(idempotencyKey).matches()) {
            throw new RemediationException(HttpStatus.BAD_REQUEST, "idempotency_key_required");
        }
    }

    private static void checkReason(String reason) {
        if (reason != null && (reason.length() > 256 || reason.indexOf('\n') >= 0 || reason.indexOf('\r') >= 0)) {
            throw new RemediationException(HttpStatus.BAD_REQUEST, "invalid_reason");
        }
    }

    /** 같은 키·같은 조치면 재전송이다. 같은 키로 다른 조치를 보내면 거부한다. */
    private static boolean replay(String lastKey, String lastAction, String action, String key) {
        if (lastKey == null || !lastKey.equals(key)) {
            return false;
        }
        if (!action.equals(lastAction)) {
            throw new RemediationException(HttpStatus.CONFLICT, "idempotency_key_reused");
        }
        return true;
    }

    private static void checkVersion(long current, String ifMatch) {
        String value = ifMatch.trim();
        if (value.startsWith("W/")) {
            value = value.substring(2);
        }
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1);
        }
        if (!Long.toString(current).equals(value)) {
            throw new RemediationException(HttpStatus.PRECONDITION_FAILED, "version_mismatch");
        }
    }

    private AccountView view(User user, RemediationAccountState state) {
        Instant now = clock.instant();
        boolean locked = state != null && state.isLocked(now);
        return new AccountView(target,
                new AccountResource(Long.toString(user.getUserId()), user.getRole().name()),
                Long.toString(state == null ? 0 : state.getVersion()),
                locked,
                locked ? state.getLockedUntil().toString() : null,
                state != null && state.isSessionsRevoked(),
                state == null || state.getLastAction() == null ? null
                        : new LastOperation(state.getLastAction(), state.getLastIdempotencyKey(),
                        state.getLastOperationAt().toString()));
    }

    private FeatureView view(RemediationFeature feature, RemediationFeatureState state) {
        return new FeatureView(target, new FeatureResource(feature.id()),
                Long.toString(state == null ? 0 : state.getVersion()),
                state == null || state.isEnabled(),
                state == null || state.getLastAction() == null ? null
                        : new LastOperation(state.getLastAction(), state.getLastIdempotencyKey(),
                        state.getLastOperationAt().toString()));
    }

    private static String sanitize(String reason) {
        return reason == null ? "" : reason.replaceAll("[^\\p{L}\\p{N} _.:/-]", "_");
    }
}
