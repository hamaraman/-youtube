package com.example.demo.config;

import com.example.demo.controller.AuthController;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 세션 기반 로그인 사용자를 Spring Security SecurityContext에 반영.
 * JwtFilter(Order 10)가 Authorization 헤더로 context를 채운 경우엔 건너뛰고,
 * 세션에 loginUser가 있으면 그것으로 authentication을 세팅한다.
 *
 * 목적: /api/admin/** 의 hasRole('ADMIN') 인가가 웹(세션) admin 사용자에게도
 * 동일하게 작동하도록 만든다. 기존 AdminChecker 수동 검사는 중복 방어층으로 유지.
 */
@Component
@Order(15)
public class SessionAuthFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // JWT가 이미 SecurityContext를 채웠으면 세션 경로는 건드리지 않는다.
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                Object sessionUser = session.getAttribute("loginUser");
                if (sessionUser instanceof AuthController.SessionUser su) {
                    var authorities = List.of(new SimpleGrantedAuthority(su.getRole()));
                    var auth = new UsernamePasswordAuthenticationToken(su, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
