package com.numi.common.security;

import java.util.UUID;

public record AuthenticatedUser(UUID id, String email) {
}
