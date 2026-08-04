package com.example.demo.service;

import com.example.demo.entity.RefreshToken;
import com.example.demo.repository.RefreshTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final int EXPIRY_DAYS = 7; // 7일

    private final RefreshTokenRepository repository;

    public RefreshTokenService(RefreshTokenRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public String createRefreshToken(Long userId) {
        repository.deleteByUserId(userId);
        repository.deleteExpired(LocalDateTime.now());
        return createRefreshTokenInternal(userId);
    }

    private String createRefreshTokenInternal(Long userId) {
        RefreshToken rt = new RefreshToken();
        rt.setUserId(userId);
        rt.setToken(UUID.randomUUID().toString());
        rt.setExpiresAt(LocalDateTime.now().plusDays(EXPIRY_DAYS));
        repository.save(rt);
        return rt.getToken();
    }

    public Long validateRefreshToken(String token) {
        return repository.findByToken(token)
                .filter(t -> t.getExpiresAt().isAfter(LocalDateTime.now()))
                .map(RefreshToken::getUserId)
                .orElse(null);
    }

    /**
     * 보안: 리프레시 토큰 회전(rotate).
     * 기존 토큰을 검증한 뒤 즉시 폐기하고 새 토큰을 발급한다.
     * 한 유저당 활성 토큰은 항상 1개로 유지되며, 토큰 유출 시
     * 정상 사용자의 다음 갱신으로 공격자 토큰도 함께 무효화된다.
     */
    @Transactional
    public String rotateRefreshToken(String oldToken) {
        RefreshToken existing = repository.findByToken(oldToken)
                .filter(t -> t.getExpiresAt().isAfter(LocalDateTime.now()))
                .orElse(null);
        if (existing == null) return null;
        Long userId = existing.getUserId();
        // 기존 토큰 폐기 (deleteByUserId로 동일 유저 잔여 토큰까지 정리)
        repository.delete(existing);
        repository.deleteByUserId(userId);
        repository.deleteExpired(LocalDateTime.now());
        return createRefreshTokenInternal(userId);
    }

    @Transactional
    public void removeRefreshToken(String token) {
        repository.findByToken(token).ifPresent(repository::delete);
    }
}
