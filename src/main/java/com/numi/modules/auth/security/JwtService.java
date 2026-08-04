package com.numi.modules.auth.security;

import com.numi.common.security.AuthenticatedUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
@Slf4j
public class JwtService {

    private static final String CLAIM_EMAIL = "email";

    private static final int MIN_KEY_BYTES = 64;

    private final JwtProperties properties;
    private final SecretKey signingKey;
    private final JwtParser parser;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        this.signingKey = buildKey(properties.secret());

        this.parser = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(properties.issuer())
                .build();
    }

    private static SecretKey buildKey(String base64Secret) {
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(base64Secret);
        } catch (DecodingException e) {
            throw new IllegalStateException(
                    "numi.jwt.secret no es Base64 válido. Genera uno con: openssl rand -base64 64", e);
        }
        if (keyBytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    "numi.jwt.secret decodifica a %d bytes; HS512 necesita al menos %d. Genera uno con: openssl rand -base64 64"
                            .formatted(keyBytes.length, MIN_KEY_BYTES));
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateAccessToken(UUID userId, String email) {
        Instant now = Instant.now();
        Instant expiry = now.plus(properties.accessTtl());

        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(userId.toString())
                .claim(CLAIM_EMAIL, email)
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey, Jwts.SIG.HS512)
                .compact();
    }

    public AuthenticatedUser parseAccessToken(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();

            UUID userId = UUID.fromString(claims.getSubject());
            String email = claims.get(CLAIM_EMAIL, String.class);

            return new AuthenticatedUser(userId, email);

        } catch (ExpiredJwtException e) {
            throw InvalidTokenException.expired();

        } catch (SignatureException e) {
            log.warn("Token con firma inválida");
            throw InvalidTokenException.invalid("La firma del token no es válida");

        } catch (IllegalArgumentException e) {
            throw InvalidTokenException.invalid("El token no identifica a un usuario válido");

        } catch (JwtException e) {
            throw InvalidTokenException.invalid("El token no es válido");
        }
    }

    public java.time.Duration accessTtl() {
        return properties.accessTtl();
    }

    public java.time.Duration refreshTtl() {
        return properties.refreshTtl();
    }
}
