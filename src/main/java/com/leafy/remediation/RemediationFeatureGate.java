package com.leafy.remediation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Remediation 이 끈 기능의 요청을 실제 handler 앞에서 503 으로 막는다. 메모리 캐시만 읽는다.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class RemediationFeatureGate implements WebMvcConfigurer {

    private final RemediationStateCache cache;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        for (RemediationFeature feature : RemediationFeature.values()) {
            registry.addInterceptor(new Gate(cache, feature)).addPathPatterns(feature.path());
        }
    }

    @RequiredArgsConstructor
    static class Gate implements HandlerInterceptor {
        private final RemediationStateCache cache;
        private final RemediationFeature feature;

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws Exception {
            if (!feature.method().equals(request.getMethod()) || !cache.featureDisabled(feature.id())) {
                return true;
            }
            log.warn("[BLOCKED] {} {} 기능 중지 (status=503, reason=feature_disabled, feature={})",
                    request.getMethod(), request.getRequestURI(), feature.id());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"status\":503,\"reason\":\"feature_disabled\",\"feature\":\""
                    + feature.id() + "\"}");
            return false;
        }
    }
}
