package com.leafy.global.security.jwt;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import com.leafy.remediation.RemediationAccountGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.GenericFilterBean;

import java.io.IOException;

@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends GenericFilterBean {

    /** 액세스 로그가 읽어가는 인증 주체 요청 속성 키. */
    public static final String PRINCIPAL_ATTRIBUTE = "leafy.principal";

    private final JwtTokenProvider jwtTokenProvider;
    private final RemediationAccountGuard accountGuard;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        // 1. Request Header 에서 JWT 토큰 추출
        String token = resolveToken((HttpServletRequest) request);

        // 2. validateToken 으로 토큰 유효성 검사
        if (token != null && jwtTokenProvider.validateToken(token)) {
            // 토큰이 유효할 경우 토큰에서 Authentication 객체를 가지고 와서 SecurityContext 에 저장
            Authentication authentication = jwtTokenProvider.getAuthentication(token);

            // Remediation 이 잠근 계정·회수한 세션의 토큰은 인증하지 않는다(보호 경로는 401).
            String rejected = accountGuard.rejectReason(authentication.getName(), jwtTokenProvider.sessionEpoch(token));
            if (rejected != null) {
                HttpServletRequest http = (HttpServletRequest) request;
                log.warn("[BLOCKED] {} {} 토큰 거부 (reason={})", http.getMethod(), http.getRequestURI(), rejected);
                chain.doFilter(request, response);
                return;
            }
            SecurityContextHolder.getContext().setAuthentication(authentication);

            // 액세스 로그가 인증 주체를 남길 수 있도록 요청 속성에 보관한다.
            // 로그는 필터 체인 가장 바깥에서 찍히는데, 그 시점엔 Security가 이미
            // SecurityContextHolder 를 비운 뒤라 여기서 넘겨줘야 한다.
            request.setAttribute(PRINCIPAL_ATTRIBUTE, authentication.getName());
        }
        chain.doFilter(request, response);
    }

    // Request Header 에서 토큰 정보 추출
    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
