package com.numi.modules.auth.service;

import com.numi.common.ratelimit.RateLimitProperties;
import com.numi.common.ratelimit.RateLimitService;
import com.numi.infrastructure.mail.EmailDeliveryException;
import com.numi.infrastructure.mail.EmailSender;
import com.numi.modules.auth.entity.PasswordResetToken;
import com.numi.modules.auth.repository.PasswordResetTokenRepository;
import com.numi.modules.auth.security.InvalidTokenException;
import com.numi.modules.auth.security.SecureTokenGenerator;
import com.numi.modules.user.entity.User;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class PasswordResetService {

    private static final Duration CODE_VALIDITY = Duration.ofMinutes(10);

   
    private static final String GENERIC_FAILURE = "El código no es válido o ya caducó";

    private final PasswordResetTokenRepository resetTokenRepository;
    private final UserService userService;
    private final SecureTokenGenerator tokenGenerator;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final EmailSender emailSender;
    private final RateLimitService rateLimitService;
    private final RateLimitProperties rateLimitProperties;

    
    public void requestReset(String email) {
        rateLimitService.requireAllowed(
                "rl:email:pwreset:" + normalize(email),
                rateLimitProperties.passwordReset());

        Optional<User> maybeUser = userService.findByEmail(email);

        if (maybeUser.isEmpty()) {
            log.debug("Solicitud de reset para email no registrado; se responde igual que si existiera");
            return;
        }

        User user = maybeUser.get();

        resetTokenRepository.invalidateAllForUser(user.getId(), Instant.now());

        String rawCode = tokenGenerator.generateNumericCode();

        resetTokenRepository.save(PasswordResetToken.builder()
                .user(user)
                .codeHash(passwordEncoder.encode(rawCode))
                .expiresAt(Instant.now().plus(CODE_VALIDITY))
                .build());

        try {
            emailSender.sendPasswordResetEmail(user.getEmail(), user.getFullName(), rawCode, CODE_VALIDITY);
        } catch (EmailDeliveryException e) {
            log.error("Fallo al enviar el email de recuperación al usuario {}: {}", user.getId(), e.getMessage());
            return;
        }

        log.info("Código de recuperación emitido para el usuario {}", user.getId());
    }

   
    @Transactional(noRollbackFor = InvalidTokenException.class)
    public void resetPassword(String email, String code, String newPassword) {
        User user = userService.findByEmail(email)
                .orElseThrow(() -> InvalidTokenException.invalid(GENERIC_FAILURE));

        PasswordResetToken stored = resetTokenRepository
                .findFirstByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> InvalidTokenException.invalid(GENERIC_FAILURE));

        if (stored.isExpired()) {
            throw InvalidTokenException.invalid(GENERIC_FAILURE);
        }

        if (!stored.hasAttemptsLeft()) {
            stored.markUsed();
            log.warn("Código de recuperación agotado por intentos para el usuario {}", user.getId());
            throw InvalidTokenException.invalid(GENERIC_FAILURE);
        }

        if (!passwordEncoder.matches(code, stored.getCodeHash())) {
            stored.registerFailedAttempt();
            if (!stored.hasAttemptsLeft()) {
                stored.markUsed();
            }
            log.warn("Código de recuperación incorrecto para el usuario {} (intento {}/{})",
                    user.getId(), stored.getAttempts(), PasswordResetToken.MAX_ATTEMPTS);
            throw InvalidTokenException.invalid(GENERIC_FAILURE);
        }

        UUID userId = user.getId();

        stored.markUsed();
        userService.updatePassword(userId, passwordEncoder.encode(newPassword));

        refreshTokenService.revokeAllForUser(userId);

        log.info("Contraseña restablecida para el usuario {}", userId);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
