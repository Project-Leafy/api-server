package com.leafy.remediation;

import com.leafy.user.domain.User;
import com.leafy.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 요청마다 DB 를 보지 않도록 조치 상태를 메모리에 둔다.
 *
 * <p>원본은 DB 다. 기동 때 전부 읽고, 이후에는 조치가 커밋된 뒤에만 갱신한다.
 * 백엔드가 인스턴스 하나라는 전제다(여러 개로 늘리면 다른 인스턴스의 캐시는 갱신되지 않는다).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemediationStateCache {

    /** 인증 필터가 보는 계정 상태. 키는 JWT subject(이메일). */
    public record AccountSnapshot(Long userId, Instant lockedUntil, int sessionEpoch, boolean sessionsRevoked) {
        boolean locked(Instant now) {
            return lockedUntil != null && now.isBefore(lockedUntil);
        }
    }

    private final RemediationAccountStateRepository accountStates;
    private final RemediationFeatureStateRepository featureStates;
    private final UserRepository users;

    private final Map<String, AccountSnapshot> accounts = new ConcurrentHashMap<>();
    private final Set<String> disabledFeatures = ConcurrentHashMap.newKeySet();

    @EventListener(ApplicationReadyEvent.class)
    public void load() {
        List<RemediationAccountState> states = accountStates.findAll();
        Map<Long, String> emails = users.findAllById(states.stream().map(RemediationAccountState::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getUserId, User::getEmail));
        accounts.clear();
        for (RemediationAccountState s : states) {
            String email = emails.get(s.getUserId());
            if (email != null) {
                accounts.put(email, snapshot(s));
            }
        }
        disabledFeatures.clear();
        featureStates.findAll().stream().filter(f -> !f.isEnabled())
                .map(RemediationFeatureState::getFeatureId).forEach(disabledFeatures::add);
        log.info("[REMEDIATION] 조치 상태 적재 accounts={} disabled_features={}", accounts.size(), disabledFeatures);
    }

    public AccountSnapshot account(String email) {
        return email == null ? null : accounts.get(email);
    }

    public boolean featureDisabled(String featureId) {
        return disabledFeatures.contains(featureId);
    }

    void putAccount(String email, RemediationAccountState state) {
        AccountSnapshot snapshot = snapshot(state);
        afterCommit(() -> accounts.put(email, snapshot));
    }

    void putFeature(RemediationFeatureState state) {
        String id = state.getFeatureId();
        boolean enabled = state.isEnabled();
        afterCommit(() -> {
            if (enabled) {
                disabledFeatures.remove(id);
            } else {
                disabledFeatures.add(id);
            }
        });
    }

    private static AccountSnapshot snapshot(RemediationAccountState s) {
        return new AccountSnapshot(s.getUserId(), s.getLockedUntil(), s.getSessionEpoch(), s.isSessionsRevoked());
    }

    /** 롤백된 변경이 캐시에 남지 않도록 커밋 뒤에 반영한다. */
    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
