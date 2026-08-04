package com.numi.modules.auth.repository;

import com.numi.modules.auth.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

  Optional<PasswordResetToken> findFirstByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(UUID userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("""
      UPDATE PasswordResetToken t
         SET t.usedAt = :now
       WHERE t.user.id = :userId
         AND t.usedAt IS NULL
      """)
  int invalidateAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);

  @Modifying
  @Query("DELETE FROM PasswordResetToken t WHERE t.expiresAt < :before")
  int deleteExpiredBefore(@Param("before") Instant before);
}
