package com.example.demo.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.http.HttpStatus;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableMethodSecurity // @PreAuthorize 활성화
public class SecurityConfig {

    @Value("${allowed.origins:http://localhost:8080,https://mytube.it.com,https://www.mytube.it.com}")
    private String allowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 보안: Spring Security 인가 체인을 도입.
     * 기존 JwtFilter/VideoAccessFilter(@Component + @Order)는 그대로 동작하며,
     * 이 체인은 그 뒤에서 /api/admin/** 를 ADMIN 권한으로 강제한다.
     * 기존 수동 adminChecker isAdmin 검사도 중복 방어층으로 유지되므로
     * 새 엔드포인트 추가 시 한 쪽을 깜빡해도 다른 쪽이 막아준다.
     *
     * CORS는 여기서 한 곳에서 통합 관리(allowedHeaders 축소).
     * CSRF는 API 기반 + JWT(stateless)이므로 비활성화.
     * 세션은 하이브리드 인증(웹 세션 + 모바일 JWT)을 위해 IF_REQUIRED로 둔다.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .authorizeHttpRequests(this::configureAuthorization)
            .exceptionHandling(eh -> eh.authenticationEntryPoint(
                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

        return http.build();
    }

    /**
     * 인가 규칙.
     *  - /api/admin/** : ADMIN 권한 필수 (SecurityFilterChain 차원 강제)
     *  - 정적 리소스(/uploads/**, /*.html, /js/** 등) 및 공개 API: permitAll
     *  - 나머지 /api/** : 기존대로 흘려보내되 컨트롤러 수준 로그인 체크 유지
     */
    private void configureAuthorization(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry authz) {
        authz
            .requestMatchers("/api/admin/**").hasRole("ADMIN")
            .requestMatchers(
                "/uploads/**",
                "/js/**", "/css/**", "/img/**", "/favicon.ico",
                "/", "/index.html", "/login.html", "/signup.html",
                "/forgot-password.html", "/watch.html", "/search.html",
                "/channel.html", "/user.html", "/subscriptions.html",
                "/upload.html", "/edit.html", "/studio.html", "/history.html",
                "/liked.html", "/saved.html", "/playlist.html", "/profile.html",
                "/admin.html"
            ).permitAll()
            .anyRequest().permitAll();
    }

    /**
     * CORS — allowedHeaders("*")를 최소 필요 헤더로 축소.
     * allowedMethods는 명시 목록으로 제한(와일드카드 금지).
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.asList(allowedOrigins.split(",")));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        // Authorization(JWT), Content-Type, AJAX 식별, 워커 인증 토큰만 허용.
        config.setAllowedHeaders(List.of(
            "Authorization",
            "Content-Type",
            "X-Requested-With",
            "X-Worker-Token"
        ));
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
