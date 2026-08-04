package com.example.demo.config;

import com.example.demo.controller.AuthController;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Component
@Order(10)
public class JwtFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtFilter.class);

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;

    public JwtFilter(JwtUtil jwtUtil, UserRepository userRepository) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            if (jwtUtil.isValid(token)) {
                Claims claims = jwtUtil.parseToken(token);
                Long userId;
                try {
                    userId = Long.parseLong(claims.getSubject());
                } catch (NumberFormatException e) {
                    filterChain.doFilter(request, response);
                    return;
                }

                // 보안: JWT 클레임의 role/channelName/profileImage는 토큰 발급 시점의 스냅샷이라
                // 최대 1시간(액세스 토큰 수명)동안 갱신되지 않는다. 관리자가 유저를 강등해도
                // 기존 JWT로 옛 ADMIN 권한이 유지되는 것을 막기 위해, 매요청 DB에서 최신값을
                // 로드한다. 사용자가 삭제·정지돼도 즉시 401로 떨어뜨린다.
                Optional<User> optUser = userRepository.findById(userId);
                if (optUser.isPresent()) {
                    User user = optUser.get();
                    AuthController.SessionUser sessionUser = new AuthController.SessionUser(
                            user.getId(),
                            user.getUsername(),
                            user.getNickname(),
                            user.getEmail(),
                            user.getChannelName(),
                            user.getProfileImage(),
                            user.getRole()
                    );
                    request.setAttribute("jwtLoginUser", sessionUser);
                    // Spring Security 권한 체인에도 동일 사용자 등록 — @PreAuthorize 작동용.
                    // ROLE_ 접두사는 hasRole() 평가 시 자동 붙으므로 권한명은 ADMIN 그대로.
                    var authorities = List.of(new SimpleGrantedAuthority(sessionUser.getRole()));
                    var auth = new UsernamePasswordAuthenticationToken(sessionUser, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                } else {
                    // 토큰은 유효하나 계정이 사라진 경우 — 인증 정보를 설정하지 않고 다음으로 넘긴다.
                    log.debug("유효한 JWT지만 사용자를 찾을 수 없음 userId={}", userId);
                }
            }
        }

        filterChain.doFilter(request, response);
    }
}
