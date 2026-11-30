package com.leafy.remediation;

import com.leafy.global.security.jwt.JwtAuthenticationFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * /api/admin/remediation/** 의 서비스 인증. X-API-Key 가 REMEDIATION_API_KEY 와 같아야 한다.
 *
 * <ul>
 *   <li>키 미설정: 관리 API 자체가 꺼진다(404).</li>
 *   <li>키 불일치·누락: 401. 사용자 JWT(ADMIN 포함)로는 들어올 수 없다.</li>
 * </ul>
 * 이 경로가 아닌 요청에는 아무것도 하지 않는다.
 */
@Slf4j
public class RemediationApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";
    public static final String ROLE = "ROLE_REMEDIATION";
    static final String PRINCIPAL = "remediation-controller";

    private final byte[] expectedDigest;

    public RemediationApiKeyFilter(String apiKey) {
        this.expectedDigest = apiKey == null || apiKey.isBlank() ? null : sha256(apiKey.trim());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.equals(RemediationAdminController.PREFIX) || uri.startsWith(RemediationAdminController.PREFIX + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (expectedDigest == null) {
            write(response, HttpServletResponse.SC_NOT_FOUND, "not_found");
            return;
        }
        String presented = request.getHeader(HEADER);
        if (presented == null || !MessageDigest.isEqual(expectedDigest, sha256(presented))) {
            log.warn("[BLOCKED] {} {} 관리 API 인증 실패 (status=401, reason=invalid_remediation_api_key)",
                    request.getMethod(), request.getRequestURI());
            SecurityContextHolder.clearContext();
            write(response, HttpServletResponse.SC_UNAUTHORIZED, "unauthenticated");
            return;
        }
        // 사용자 JWT 가 같이 왔더라도 이 경로에서는 서비스 주체로만 인증한다.
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                PRINCIPAL, null, List.of(new SimpleGrantedAuthority(ROLE))));
        request.setAttribute(JwtAuthenticationFilter.PRINCIPAL_ATTRIBUTE, PRINCIPAL);
        chain.doFilter(request, response);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(HttpServletResponse response, int status, String reason) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"status\":" + status + ",\"reason\":\"" + reason + "\"}");
    }
}
