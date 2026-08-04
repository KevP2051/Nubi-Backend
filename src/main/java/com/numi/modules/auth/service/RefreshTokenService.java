package com.numi.modules.auth.service;

import com.numi.modules.auth.entity.RefreshToken;
import com.numi.modules.auth.repository.RefreshTokenRepository;
import com.numi.modules.auth.security.InvalidTokenException;
import com.numi.modules.auth.security.JwtService;
import com.numi.modules.auth.security.SecureTokenGenerator;
import com.numi.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class RefreshTokenService {

    private static final int USER_AGENT_MAX_LENGTH = 255;

    private final RefreshTokenRepository refreshTokenRepository;
    private final SecureTokenGenerator tokenGenerator;
    private final JwtService jwtService;
    private final RefreshTokenRevoker revoker;

    /**
     * @return el token en claro, que no se vuelve a poder obtener: en BD queda
     *         solo su hash.
     */
    public String issue(User user, String userAgent) {
        String rawToken = tokenGenerator.generateToken();

        RefreshToken entity = RefreshToken.builder()
                .user(user)
                .tokenHash(tokenGenerator.hash(rawToken))
                .expiresAt(Instant.now().plus(jwtService.refreshTtl()))
                .userAgent(truncate(userAgent))
                .build();

        refreshTokenRepository.save(entity);
        return rawToken;
    }

    public User validateAndConsume(String rawToken) {
        String hash = tokenGenerator.hash(rawToken);

        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> InvalidTokenException.invalid("El refresh token no es válido"));

        UUID userId = stored.getUser().getId();

        if (stored.isRevoked()) {
            int revoked = revoker.revokeAllForUser(userId);
            log.warn("Reuso de refresh token detectado (usuario {}). Revocadas {} sesiones activas.",
                    userId, revoked);
            throw InvalidTokenException.invalid(
                    "El refresh token ya fue utilizado. Por seguridad se cerraron todas las sesiones.");
        }

        if (stored.isExpired()) {
            throw InvalidTokenException.expired();
        }

        stored.revoke();

        User user = stored.getUser();
        if (!user.isActive()) {
            throw InvalidTokenException.invalid("La cuenta no está activa");
        }
        return user;
    }

    public void revoke(String rawToken) {
        refreshTokenRepository.findByTokenHash(tokenGenerator.hash(rawToken))
                .ifPresent(RefreshToken::revoke);
    }

    public int revokeAllForUser(UUID userId) {
        return revoker.revokeAllForUser(userId);
    }

    private String truncate(String userAgent) {
        if (userAgent == null) {
            return null;
        }
        return userAgent.length() <= USER_AGENT_MAX_LENGTH
                ? userAgent
                : userAgent.substring(0, USER_AGENT_MAX_LENGTH);
    }
}
