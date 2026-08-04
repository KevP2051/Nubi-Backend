package com.numi.modules.user.service;

import com.numi.modules.user.dto.UpdatePreferencesRequest;
import com.numi.modules.user.entity.User;
import com.numi.modules.user.entity.UserPreferences;

import java.util.Optional;
import java.util.UUID;

public interface UserService {

    /**
     * Crea el usuario con sus preferencias por defecto.
     *
     * @param passwordHash ya hasheado — este módulo no conoce el PasswordEncoder,
     *                     que vive en auth junto al resto de la configuración de
     *                     seguridad.
     * @throws com.numi.common.exception.ConflictException si el email ya existe
     */
    User register(String email, String passwordHash, String fullName);

    Optional<User> findByEmail(String email);

    /**
     * @throws com.numi.common.exception.ResourceNotFoundException si no existe
     */
    User getById(UUID userId);

    void updatePassword(UUID userId, String newPasswordHash);

    void recordSuccessfulLogin(UUID userId);

    /**
     * Usuario con sus preferencias ya cargadas, para GET /users/me.
     *
     * @throws com.numi.common.exception.ResourceNotFoundException si no existe
     */
    User getProfile(UUID userId);

    User updateFullName(UUID userId, String fullName);

    UserPreferences getPreferences(UUID userId);

    UserPreferences updatePreferences(UUID userId, UpdatePreferencesRequest request);
}
