package com.leafy.global.security.jwt;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.stream.Collectors;
import com.leafy.global.security.oauth.CustomOAuth2User;
import com.leafy.remediation.RemediationAccountGuard;

@Slf4j
@Component
public class JwtTokenProvider {

    /** 세션 epoch claim. Remediation 의 세션 회수(REVOKE_SESSION)가 이 값을 바꿔 기존 토큰을 무효화한다. */
    public static final String SESSION_EPOCH_CLAIM = "sep";

    private final SecretKey key;
    private final RemediationAccountGuard accountGuard;

    public JwtTokenProvider(@Value("${jwt.secret}") String secretKey, RemediationAccountGuard accountGuard) {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.accountGuard = accountGuard;
    }

    // 유저 정보를 가지고 AccessToken, RefreshToken 을 생성하는 메서드
    public TokenInfo generateToken(Authentication authentication) {
        // 1. Principal에서 이메일 추출
        String email;
        if (authentication.getPrincipal() instanceof CustomOAuth2User customUser) {
            // 소셜 로그인(OAuth2)의 경우, CustomOAuth2User에서 이메일을 추출합니다.
            email = customUser.getEmail();
        } else {
            // 일반 로그인이나 기타 인증 방식의 경우, 기본 getName()을 사용하거나 UserDetails에서 추출합니다.
            email = authentication.getName();
        }

        // 권한 가져오기
        String authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(","));

        // 잠긴 계정이면 여기서 발급을 거부한다. 회수된 계정이면 현재 epoch 로 새 세션을 연다.
        int sessionEpoch = accountGuard.onTokenIssued(email);

        long now = (new Date()).getTime();
        // Access Token 생성
        Date accessTokenExpiresIn = new Date(now + 86400000);
        String accessToken = Jwts.builder()
                .setSubject(email)
                .claim("auth", authorities)
                .claim(SESSION_EPOCH_CLAIM, sessionEpoch)
                .setExpiration(accessTokenExpiresIn)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();

        // Refresh Token 생성
        String refreshToken = Jwts.builder()
                .setExpiration(new Date(now + 86400000))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();

        return TokenInfo.builder()
                .grantType("Bearer")
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .build();
    }

    // JWT 토큰을 복호화하여 토큰에 들어있는 정보를 꺼내는 메서드
    public Authentication getAuthentication(String accessToken) {
        // 토큰 복호화
        Claims claims = parseClaims(accessToken);

        if (claims.get("auth") == null) {
            throw new RuntimeException("권한 정보가 없는 토큰입니다.");
        }

        // 클레임에서 권한 정보 가져오기
        Collection<? extends GrantedAuthority> authorities = Arrays.stream(claims.get("auth").toString().split(","))
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toList());

        // UserDetails 객체를 만들어서 Authentication 리턴
        UserDetails principal = new User(claims.getSubject(), "", authorities);
        return new UsernamePasswordAuthenticationToken(principal, "", authorities);
    }

    // 토큰 정보를 검증하는 메서드
    // JwtAuthenticationFilter에서 호출됩니다.
    public boolean validateToken(String token) {
        try {
            // ⬅️ 수정: Jwts.parser()에 key를 설정하여 복호화를 시도합니다.
            Jwts.parser().setSigningKey(this.key).build().parseClaimsJws(token);
            return true;
        } catch (io.jsonwebtoken.security.SecurityException | MalformedJwtException e) {
            log.info("Invalid JWT Token", e);
        } catch (ExpiredJwtException e) {
            log.info("Expired JWT Token", e);
        } catch (UnsupportedJwtException e) {
            log.info("Unsupported JWT Token", e);
        } catch (IllegalArgumentException e) {
            log.info("JWT claims string is empty.", e);
        }
        return false;
    }

    /** 토큰의 세션 epoch. claim 이 없는 기존 토큰은 0 이다. */
    public int sessionEpoch(String accessToken) {
        Object value = parseClaims(accessToken).get(SESSION_EPOCH_CLAIM);
        return value instanceof Number number ? number.intValue() : 0;
    }

    private Claims parseClaims(String accessToken) {
        try {
            // ⬅️ 수정: Jwts.parser()에 key를 설정하여 파싱합니다.
            return Jwts.parser().setSigningKey(this.key).build().parseClaimsJws(accessToken).getBody();
        } catch (ExpiredJwtException e) {
            return e.getClaims();
        }
    }
}
