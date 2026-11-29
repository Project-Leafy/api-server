package com.leafy.fault;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * 장애 주입 훅 — 앱 커넥션 풀 누수(AIOps 시나리오 F2-e).
 *
 * <p>{@code fault-injection} 프로필에서만 등록되고, {@code -PwithFault} 빌드에만 들어간다
 * (기본 빌드·운영 이미지에는 클래스 자체가 없다). actuator 엔드포인트라 관리 포트(9090)에만 열린다.
 *
 * <p>start: interval 마다 앱 자신의 풀에서 커넥션을 1개씩 빌리고 반납하지 않는다(코드가 close() 를 잊은 것과 같은 경로).
 * Hikari 가 이미 연 연결을 내주므로 DB 서버에 새 세션이 생기지 않는다. stop 또는 TTL 이 지나면 전부 반납한다.
 *
 * <p>로그를 남기지 않는다. 평가 시나리오가 앱 로그에 스스로 정답을 남기지 않게 하기 위해서다.
 */
@Component
@Profile("fault-injection")
@Endpoint(id = "faultpool")
public class FaultPoolEndpoint implements DisposableBean {

    private final DataSource dataSource;
    private final Object lock = new Object();
    private final List<Connection> held = new ArrayList<>();

    private Thread worker;
    private volatile boolean stopping;
    private volatile String state = "idle";
    private volatile String error = "";
    private volatile int target;
    private volatile int max = -1;
    private volatile long deadline;

    public FaultPoolEndpoint(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** GET /actuator/faultpool */
    @ReadOperation
    public Map<String, Object> status() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("state", state);
        body.put("held", held());
        body.put("target", target);
        body.put("max", max);
        long remaining = "running".equals(state) || "full".equals(state) ? deadline - System.currentTimeMillis() : 0;
        body.put("ttlRemainingMs", Math.max(0, remaining));
        body.put("error", error);
        body.put("pool", pool());
        return body;
    }

    /**
     * POST /actuator/faultpool/start  body {"intervalMs": 20000, "target": 0, "ttlMs": 600000}
     * POST /actuator/faultpool/stop
     */
    @WriteOperation
    public WebEndpointResponse<Map<String, Object>> control(@Selector String action,
            @Nullable Long intervalMs, @Nullable Integer target, @Nullable Long ttlMs) {
        if ("start".equals(action)) {
            return start(intervalMs, target, ttlMs);
        }
        if ("stop".equals(action)) {
            stop();
            return new WebEndpointResponse<>(status(), 200);
        }
        return new WebEndpointResponse<>(Map.of("error", "unknown_action"), 404);
    }

    private WebEndpointResponse<Map<String, Object>> start(Long intervalMs, Integer want, Long ttlMs) {
        if (intervalMs == null || want == null || ttlMs == null || intervalMs < 0 || want < 0 || ttlMs < 1) {
            return new WebEndpointResponse<>(Map.of("error", "invalid_arguments"), 400);
        }
        synchronized (lock) {
            if (worker != null && worker.isAlive()) {
                return new WebEndpointResponse<>(Map.of("error", "busy"), 409);
            }
            int poolMax = poolMax();
            if (poolMax < 1) {
                return new WebEndpointResponse<>(Map.of("error", "pool_unavailable"), 409);
            }
            max = poolMax;
            target = want == 0 ? poolMax : Math.min(want, poolMax);
            stopping = false;
            error = "";
            state = "running";
            deadline = System.currentTimeMillis() + ttlMs;
            long end = deadline;
            Thread t = new Thread(() -> run(intervalMs, end), "fault-pool");
            t.setDaemon(true);
            worker = t;
            t.start();
        }
        return new WebEndpointResponse<>(status(), 200);
    }

    private void run(long intervalMs, long end) {
        try {
            long next = System.currentTimeMillis();
            while (!stopping && System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() >= next && held() < target) {
                    try {
                        Connection c = dataSource.getConnection(); // 풀 connectionTimeout 까지 기다린다
                        synchronized (lock) {
                            if (stopping) {
                                c.close();
                                break;
                            }
                            held.add(c);
                        }
                    } catch (SQLException busy) {
                        // 사용자 요청이 풀을 쓰는 중: 다음 interval 에 다시 시도
                    }
                    next = System.currentTimeMillis() + intervalMs;
                }
                state = held() >= target ? "full" : "running";
                long now = System.currentTimeMillis();
                long wait = held() < target ? next - now : 1000;
                Thread.sleep(Math.max(50, Math.min(1000, Math.min(wait, end - now))));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            error = t.getClass().getSimpleName();
        } finally {
            release();
            state = stopping ? "stopped" : "expired";
        }
    }

    private void stop() {
        Thread t;
        synchronized (lock) {
            stopping = true;
            t = worker;
        }
        if (t != null) {
            t.interrupt();
            try {
                t.join(10000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        release();
        state = "stopped";
    }

    /** 앱 종료 때 잡고 있던 커넥션을 반납한다. */
    @Override
    public void destroy() {
        stop();
    }

    private void release() {
        synchronized (lock) {
            for (Connection c : held) {
                try {
                    c.close(); // Hikari 프록시의 close() = 풀에 반납
                } catch (Throwable ignored) {
                    // 반납 실패는 무시한다(앱을 방해하지 않는다)
                }
            }
            held.clear();
        }
    }

    private int held() {
        synchronized (lock) {
            return held.size();
        }
    }

    private HikariDataSource hikari() {
        try {
            return dataSource.isWrapperFor(HikariDataSource.class) ? dataSource.unwrap(HikariDataSource.class) : null;
        } catch (SQLException e) {
            return null;
        }
    }

    private int poolMax() {
        HikariDataSource h = hikari();
        return h == null ? -1 : h.getMaximumPoolSize();
    }

    private Map<String, Object> pool() {
        Map<String, Object> p = new LinkedHashMap<>();
        HikariDataSource h = hikari();
        HikariPoolMXBean mx = h == null ? null : h.getHikariPoolMXBean();
        if (mx != null) {
            p.put("active", mx.getActiveConnections());
            p.put("idle", mx.getIdleConnections());
            p.put("total", mx.getTotalConnections());
            p.put("waiting", mx.getThreadsAwaitingConnection());
        }
        return p;
    }
}
