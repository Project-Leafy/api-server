package com.leafy.global.security;

import com.leafy.global.security.jwt.JwtAuthenticationFilter;
import com.leafy.global.security.jwt.JwtTokenProvider;
import com.leafy.global.security.oauth.CustomOAuth2UserService;
import com.leafy.global.security.oauth.OAuth2AuthenticationSuccessHandler;
import com.leafy.remediation.RemediationAccountGuard;
import com.leafy.remediation.RemediationApiKeyFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

// CORS 설정을 위한 import 추가
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.util.List;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value; // @Value import 추가

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtTokenProvider jwtTokenProvider;
    private final RemediationAccountGuard remediationAccountGuard;
    // 카카오 로그인용 빈. kakao 프로필(app.kakao.enabled=true)에서만 만들어진다.
    private final ObjectProvider<CustomOAuth2UserService> customOAuth2UserService; // Role을 부여하는 서비스
    private final ObjectProvider<OAuth2AuthenticationSuccessHandler> oAuth2AuthenticationSuccessHandler; // JWT 토큰 발행 핸들러

    // 401/403 거부를 로그로 남기기 위한 핸들러 (SecurityLogHandlers)
    private final AuthenticationEntryPoint loggingAuthenticationEntryPoint;
    private final AccessDeniedHandler loggingAccessDeniedHandler;


    @Value("${app.cors-allowed-origins}")
    private List<String> corsAllowedOrigins;

    // Remediation Controller 전용 서비스 키. 비어 있으면 /api/admin/remediation/** 가 꺼진다.
    @Value("${app.remediation.api-key:}")
    private String remediationApiKey;

    /**
     * Spring Security 필터 체인을 구성합니다.
     *
     * @param http HttpSecurity 객체
     * @return SecurityFilterChain 객체
     * @throws Exception 예외
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // CSRF 보호를 비활성화합니다. (JWT 사용 시)
                .csrf(csrf -> csrf.disable())

                // CORS 설정 추가 -> 프론트엔드랑 연결되도록
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))

                // API 서버는 폼 로그인을 사용하지 않으므로 명시적으로 비활성화
                .formLogin(form -> form.disable())

                // H2 Console을 위한 Frame 허용 설정
                .headers(headers -> headers.frameOptions(frameOptions -> frameOptions.sameOrigin()))

                // 세션을 사용하지 않으므로 STATELESS로 설정합니다.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // 요청에 대한 인가를 설정합니다.
                .authorizeHttpRequests(auth -> auth
                        // Remediation 관리 API 는 서비스 키 주체만. 사용자 JWT(ADMIN 포함)는 들어올 수 없다.
                        .requestMatchers("/api/admin/remediation/**").hasAuthority(RemediationApiKeyFilter.ROLE)
                        // (예시) 향후 관리자 페이지 경로를 여기에 추가할 수 있습니다.
                        // .requestMatchers("/api/admin/**").hasRole("ADMIN")

                        // 다음 경로들은 인증 없이 허용합니다.
                        .requestMatchers(
                                // 로컬 인증 (로그인 전에 호출되는 API)
                                "/api/v1/auth/signup",
                                "/api/v1/auth/login",
                                "/api/v1/auth/find-id",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/check-login-id",
                                "/login/kakao", // 카카오 로그인 시작 경로 (kakao 프로필에서만 동작)
                                //"/login/oauth2/code/kakao/callback",  // 사용하지 않음 (주석 처리)
                                "/token/**", // 토큰 관련 경로 (예: 리프레시)
                                "/swagger-ui.html", // Swagger UI
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/api-docs/**",
                                "/h2-console/**", //개발용 메모리
                                "/actuator/**", // 모니터링 엔드포인트 (내부망 전용 포트로 분리됨)
                                "/error", // 에러 디스패치. 막아두면 404가 401로 둔갑해 로그가 왜곡된다
                                "http://localhost:8080", //Swagger UI 테스트를 위해 로컬 서버 허용
                                "/home" // ✨ SuccessHandler가 리다이렉트하는 최종 경로
                                // [수정됨] /oauth/callback 제거 (더 이상 백엔드가 호출받지 않음)
                        ).permitAll()
                        // 그 외의 모든 요청은 인증이 필요합니다.
                        .anyRequest().authenticated()
                )
                // 거부(401/403) 시 로그를 남기는 핸들러를 연결합니다.
                // 기본 동작은 로그 없이 상태코드만 반환하여, 차단 사실이 로그에 남지 않습니다.
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(loggingAuthenticationEntryPoint)
                        .accessDeniedHandler(loggingAccessDeniedHandler)
                )

                // JWT 인증 필터를 UsernamePasswordAuthenticationFilter 앞에 추가합니다.
                .addFilterBefore(new JwtAuthenticationFilter(jwtTokenProvider, remediationAccountGuard), UsernamePasswordAuthenticationFilter.class)
                // JWT 필터 뒤에서 관리 API 경로의 인증을 서비스 키로 다시 정한다.
                .addFilterAfter(new RemediationApiKeyFilter(remediationApiKey), JwtAuthenticationFilter.class);

        // 카카오 로그인은 비활성화 상태로 남겨둔다. kakao 프로필을 켰을 때만 구성한다.
        CustomOAuth2UserService oauthUserService = customOAuth2UserService.getIfAvailable();
        OAuth2AuthenticationSuccessHandler oauthSuccessHandler = oAuth2AuthenticationSuccessHandler.getIfAvailable();
        if (oauthUserService != null && oauthSuccessHandler != null) {
            http.oauth2Login(oauth2 -> oauth2
                    // 커스텀 OAuth2 사용자 서비스를 사용합니다. (Role 부여)
                    .userInfoEndpoint(userInfo -> userInfo.userService(oauthUserService))
                    // 인증 성공 핸들러를 설정합니다. (JWT 발행 및 리다이렉트)
                    .successHandler(oauthSuccessHandler)
            );
        }

        return http.build();
    }
    // (추가) CORS 설정 Bean
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(corsAllowedOrigins); // 설정 파일에서 로드된 Origins 사용
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("*")); // 모든 헤더 허용
        configuration.setAllowCredentials(true); // 자격 증명(쿠키, 인증 헤더) 허용

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration); // 모든 경로에 대해 위 설정 적용
        return source;
    }
}


