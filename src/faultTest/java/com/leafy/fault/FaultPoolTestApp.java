package com.leafy.fault;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** 훅만 띄우는 최소 앱. 앱 본체 설정·빈은 올리지 않는다(관리 포트 분리·프로필 조건만 검증). */
@SpringBootConfiguration
@EnableAutoConfiguration
@Import(FaultPoolEndpoint.class)
class FaultPoolTestApp {

    /** 앱 SecurityConfig 처럼 /actuator/** 를 열고 CSRF 를 끈다. */
    @Bean
    SecurityFilterChain testSecurity(HttpSecurity http) throws Exception {
        return http.csrf(c -> c.disable()).authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
    }
}
