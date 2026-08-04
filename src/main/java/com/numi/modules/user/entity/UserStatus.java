package com.numi.modules.user.entity;

/**
 * Reflejado en el CHECK ck_users_status de la migración V2.
 * Añadir una constante aquí exige una migración que amplíe el CHECK.
 */
public enum UserStatus {

    ACTIVE,

    INACTIVE,

    PENDING_VERIFICATION
}
