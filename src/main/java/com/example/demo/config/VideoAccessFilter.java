package com.example.demo.config;

import com.example.demo.controller.AuthController;
import com.example.demo.entity.Video;
import com.example.demo.repository.VideoRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;

@Component
@Order(20)
public class VideoAccessFilter extends OncePerRequestFilter {

    private final VideoRepository videoRepository;

    public VideoAccessFilter(VideoRepository videoRepository) {
        this.videoRepository = videoRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();

        if (!path.startsWith("/uploads/videos/")) {
            filterChain.doFilter(request, response);
            return;
        }

        // 비공개 영상의 시청 파일(원본·1080/720/480/360 해상도 변환본) 접근 통제.
        // videoUrl·videoUrl1080·720·480·360 중 하나라도 이 path 를 가진 비공개 영상이 있으면
        // 권한 검사. 공개 영상은 쿼리에서 제외되므로 히트 시에만 검사한다.
        List<Video> privateVideos = videoRepository.findPrivateByAnyVideoUrl(Set.of(path));
        if (!privateVideos.isEmpty()) {
            Long loginUserId = getLoginUserId(request);
            // 이 path 를 가진 비공개 영상 중 하나라도 내 게 아니면 거부.
            // (같은 path 를 가진 서로 다른 비공개 영상은 존재할 수 없으나, 안전하게 anyMatch 사용)
            boolean ownsAll = privateVideos.stream()
                    .allMatch(v -> v.getOwnerId().equals(loginUserId));
            if (!ownsAll) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"비공개 영상입니다.\"}");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private Long getLoginUserId(HttpServletRequest request) {
        Object jwtUser = request.getAttribute("jwtLoginUser");
        if (jwtUser instanceof AuthController.SessionUser su) return su.getId();

        HttpSession session = request.getSession(false);
        if (session != null) {
            Object sessionUser = session.getAttribute("loginUser");
            if (sessionUser instanceof AuthController.SessionUser su) return su.getId();
        }
        return null;
    }
}
