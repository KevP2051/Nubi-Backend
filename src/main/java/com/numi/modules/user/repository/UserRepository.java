package com.numi.modules.user.repository;

import com.numi.modules.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * lower() explícito, y no el derivado {@code findByEmailIgnoreCase}, por dos
     * razones:
     * <ol>
     *   <li>El único índice sobre email es {@code uq_users_email_lower}, que es
     *       funcional sobre {@code lower(email)}. Un {@code WHERE email = ?} no
     *       tiene índice que usar y degenera en seq scan.</li>
     *   <li>El derivado IgnoreCase de Spring Data genera {@code upper(email) = upper(?)},
     *       que tampoco casa con un índice construido sobre lower().</li>
     * </ol>
     * Escrito así, Postgres resuelve por índice.
     */
    @Query("SELECT u FROM User u WHERE lower(u.email) = lower(:email)")
    Optional<User> findByEmailIgnoringCase(@Param("email") String email);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE lower(u.email) = lower(:email)")
    boolean existsByEmailIgnoringCase(@Param("email") String email);

    /**
     * Trae el usuario con sus preferencias en una sola consulta.
     * <p>
     * User.preferences es LAZY porque el login no las necesita; el perfil sí.
     * Sin este fetch join serían dos consultas por cada GET /users/me.
     * <p>
     * LEFT y no INNER: un usuario sin fila de preferencias debe devolverse igual
     * (el servicio se las crea), no desaparecer del resultado.
     */
    @Query("SELECT u FROM User u LEFT JOIN FETCH u.preferences WHERE u.id = :id")
    Optional<User> findByIdWithPreferences(@Param("id") UUID id);
}
