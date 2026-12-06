package com.leafy.remediation;

import com.leafy.global.controller.ImageUploadController;
import com.leafy.global.security.SecurityConfig;
import com.leafy.global.security.SecurityLogHandlers;
import com.leafy.global.security.jwt.JwtTokenProvider;
import com.leafy.user.domain.User;
import com.leafy.user.repository.UserRepository;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Remediation 관리 API 와 실제 보안 필터 체인·업로드 handler 만 띄우는 최소 앱 (H2).
 * 외부 API·스케줄러·전체 엔티티를 띄우지 않는다.
 */
/**
 * 전체 앱 통합 테스트의 컴포넌트 스캔에 섞여 들어가지 않도록 전용 프로필에서만 켠다.
 */
@Profile(RemediationTestApp.PROFILE)
@SpringBootConfiguration
@EnableAutoConfiguration
@EnableJpaAuditing
@EntityScan(basePackageClasses = {User.class, RemediationAccountState.class})
@EnableJpaRepositories(basePackageClasses = {UserRepository.class, RemediationAccountStateRepository.class})
@ComponentScan(basePackageClasses = RemediationAdminService.class)
@Import({SecurityConfig.class, SecurityLogHandlers.class, JwtTokenProvider.class, ImageUploadController.class,
        RemediationTestApp.ProbeController.class})
public class RemediationTestApp {

    public static final String PROFILE = "remediation-test-app";

    @Bean
    MutableClock clock() {
        return new MutableClock(Instant.parse("2026-11-30T00:00:00Z"));
    }

    /** 인증이 필요한 일반 API 대역. 토큰이 받아들여지는지 확인한다. */
    @Profile(PROFILE)
    @RestController
    static class ProbeController {
        @GetMapping("/api/v1/probe/me")
        String me(@AuthenticationPrincipal UserDetails user) {
            return user.getUsername();
        }
    }

    public static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        public void set(Instant now) {
            this.now = now;
        }

        public void advanceSeconds(long seconds) {
            this.now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
