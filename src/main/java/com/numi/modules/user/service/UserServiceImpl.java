package com.numi.modules.user.service;

import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ErrorCode;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.modules.user.dto.UpdatePreferencesRequest;
import com.numi.modules.user.entity.User;
import com.numi.modules.user.entity.UserPreferences;
import com.numi.modules.user.entity.UserStatus;
import com.numi.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;

    @Override
    @Transactional
    public User register(String email, String passwordHash, String fullName) {
        String normalizedEmail = normalize(email);

        // Comprobación previa para dar un 409 con mensaje útil en el caso normal.
        // No basta por sí sola: entre este SELECT y el INSERT cabe otro registro
        // con el mismo email. De ahí el catch de abajo.
        if (userRepository.existsByEmailIgnoringCase(normalizedEmail)) {
            throw new ConflictException(ErrorCode.EMAIL_ALREADY_EXISTS,
                    "Ya existe una cuenta con ese email");
        }

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordHash)
                .fullName(fullName.trim())
                .status(UserStatus.ACTIVE)
                .build();

        user.attachPreferences(UserPreferences.defaultsFor(user));

        try {
            User saved = userRepository.saveAndFlush(user);
            log.info("Usuario registrado: {}", saved.getId());
            return saved;

        } catch (DataIntegrityViolationException e) {
            // Perdió la carrera contra otro registro simultáneo. El índice único
            // uq_users_email_lower es quien realmente garantiza la unicidad;
            // esto solo traduce su violación al mismo 409 del camino normal.
            log.debug("Registro concurrente con email duplicado: {}", normalizedEmail);
            throw new ConflictException(ErrorCode.EMAIL_ALREADY_EXISTS,
                    "Ya existe una cuenta con ese email");
        }
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmailIgnoringCase(normalize(email));
    }

    @Override
    public User getById(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Usuario", userId));
    }

    @Override
    @Transactional
    public void updatePassword(UUID userId, String newPasswordHash) {
        User user = getById(userId);
        user.setPasswordHash(newPasswordHash);
    }

    @Override
    @Transactional
    public void recordSuccessfulLogin(UUID userId) {
        User user = getById(userId);
        user.setLastLoginAt(Instant.now());
    }

    // ============================================================
    //  Perfil y configuración
    // ============================================================

    @Override
    public User getProfile(UUID userId) {
        return userRepository.findByIdWithPreferences(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Usuario", userId));
    }

    @Override
    @Transactional
    public User updateFullName(UUID userId, String fullName) {
        User user = getProfile(userId);
        user.setFullName(fullName.trim());
        return user;
    }

    @Override
    @Transactional
    public UserPreferences getPreferences(UUID userId) {
        return resolvePreferences(getProfile(userId));
    }

    @Override
    @Transactional
    public UserPreferences updatePreferences(UUID userId, UpdatePreferencesRequest request) {
        UserPreferences prefs = resolvePreferences(getProfile(userId));

        // Asignación campo a campo en vez de un mapeo automático: así queda a la
        // vista qué puede cambiar el cliente. Un mapper aquí haría que cualquier
        // campo nuevo de la entidad quedara editable desde fuera sin que nadie
        // lo decidiera.
        prefs.setCurrency(request.currency());
        prefs.setLocale(request.locale());
        prefs.setTimezone(request.timezone());
        prefs.setWeekStartDay(request.weekStartDay());
        prefs.setMonthStartDay(request.monthStartDay());
        prefs.setTheme(request.theme());

        return prefs;
    }

    /**
     * Toda cuenta creada por {@link #register} tiene preferencias. Esto cubre
     * filas nacidas por otro camino (un INSERT manual, una importación) para que
     * el perfil devuelva los defaults en vez de un 500 por NullPointerException.
     */
    private UserPreferences resolvePreferences(User user) {
        if (user.getPreferences() == null) {
            log.warn("Usuario {} sin preferencias; se crean por defecto", user.getId());
            user.attachPreferences(UserPreferences.defaultsFor(user));
        }
        return user.getPreferences();
    }

    /**
     * Locale.ROOT y no el del sistema: con locale turco, "I".toLowerCase() da
     * "ı" (i sin punto) y el email dejaría de casar con su propio índice.
     */
    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
