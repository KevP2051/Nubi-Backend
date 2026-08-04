package com.numi.modules.auth.service;

import com.numi.common.event.UserRegisteredEvent;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ErrorCode;
import com.numi.common.ratelimit.RateLimitProperties;
import com.numi.common.ratelimit.RateLimitService;
import com.numi.modules.auth.dto.AuthResponse;
import com.numi.modules.auth.dto.ChangePasswordRequest;
import com.numi.modules.auth.dto.LoginRequest;
import com.numi.modules.auth.dto.RegisterRequest;
import com.numi.modules.auth.security.JwtService;
import com.numi.modules.user.entity.User;
import com.numi.modules.user.service.UserService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class AuthService {

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final ApplicationEventPublisher eventPublisher;
    private final RateLimitService rateLimitService;
    private final RateLimitProperties rateLimitProperties;

    private String dummyHash;

    @PostConstruct
    void initDummyHash() {

        this.dummyHash = passwordEncoder.encode("numi-timing-equalizer");
    }

    public AuthResponse register(RegisterRequest request, String userAgent) {
        String passwordHash = passwordEncoder.encode(request.password());

        User user = userService.register(request.email(), passwordHash, request.fullName());

        eventPublisher.publishEvent(new UserRegisteredEvent(user.getId(), user.getEmail(), user.getFullName()));

        return issueTokens(user, userAgent);
    }

    public AuthResponse login(LoginRequest request, String userAgent) {

        rateLimitService.requireAllowed(
                "rl:email:login:" + request.email().trim().toLowerCase(java.util.Locale.ROOT),
                rateLimitProperties.login());

        User user = userService.findByEmail(request.email()).orElse(null);

        if (user == null) {

            passwordEncoder.matches(request.password(), dummyHash);
            throw new InvalidCredentialsException();
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        if (!user.isActive()) {
            throw new BusinessRuleException(ErrorCode.ACCESS_DENIED, "La cuenta no está activa");
        }

        userService.recordSuccessfulLogin(user.getId());
        return issueTokens(user, userAgent);
    }

    public AuthResponse refresh(String rawRefreshToken, String userAgent) {
        User user = refreshTokenService.validateAndConsume(rawRefreshToken);
        return issueTokens(user, userAgent);
    }

    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    public AuthResponse changePassword(UUID userId, ChangePasswordRequest request, String userAgent) {
        User user = userService.getById(userId);

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("La contraseña actual no es correcta");
        }

        userService.updatePassword(userId, passwordEncoder.encode(request.newPassword()));
        refreshTokenService.revokeAllForUser(userId);

        log.info("Contraseña cambiada para el usuario {}", userId);
        return issueTokens(user, userAgent);
    }

    private AuthResponse issueTokens(User user, String userAgent) {
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail());
        String refreshToken = refreshTokenService.issue(user, userAgent);
        return AuthResponse.of(accessToken, refreshToken, jwtService.accessTtl().toSeconds());
    }
}
