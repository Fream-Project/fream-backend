package org.fream.authentication;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

/**
 *
 */
@Slf4j
@Component
public class JwtUtils {

    // secret from FREAM_JWT_SECRET via app.jwt.secret, empty means loaded from or generated into secretFile
    @Value("${app.jwt.secret:}")
    private String configuredSecret;

    @Value("${app.jwt.secret-file:./data/jwt.secret}")
    private Path secretFile;

    private String keyString;

    // Expiration MS from Application Properties
    @Value("${app.jwt_expiration_ms}")
    private long JWT_EXPIRATION_MS;

    /**
     * Helper Method: Resolves the signing secret once at startup
     * Configured secret wins, else a random 512 bit secret is generated on first start and kept so tokens survive restarts
     */
    @PostConstruct
    void initSecret() throws IOException {
        if (configuredSecret != null && !configuredSecret.isBlank()) {
            keyString = configuredSecret;
            return;
        }
        if (Files.isRegularFile(secretFile)) {
            keyString = Files.readString(secretFile, StandardCharsets.UTF_8).strip();
            if (!keyString.isEmpty()) {
                return;
            }
        }
        byte[] random = new byte[64];
        new SecureRandom().nextBytes(random);
        keyString = Base64.getEncoder().encodeToString(random);
        Path parent = secretFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(secretFile, keyString, StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(secretFile, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // non-POSIX filesystem
        }
        log.info("Generated new JWT secret at {}", secretFile.toAbsolutePath());
    }

    /**
     * Helper Method to get SecretKey Object from keyString
     * @return SecretKey Object
     */
    public SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(keyString.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Helper Method: Extract all Claims from Token
     * @param token: Authentication Token
     * @return Claims
     */
    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .json(JwtJson.DESERIALIZER)
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }


    /**
     * Helper Method: Extract UUID from Claims from Token
     * @param token: Authentication Token
     * @return UUID Object
     */
    public UUID extractUserId(String token) {
        // Return UUID Object from Claims
        return UUID.fromString(extractAllClaims(token).getSubject());
    }

    /**
     * Helper Method: Extract Username from Claims from Token
     * @param token: Authentication Token
     * @return Token String
     */
    public String extractUsername(String token) {
        return extractAllClaims(token).get("username", String.class);
    }

    /**
     * Helper Method: Check if token is valid
     * @param token: Authentication Token
     * @return Boolean valid: True/False
     */
    public boolean validateToken(String token) {
        try {
            Jwts.parser()
                    .json(JwtJson.DESERIALIZER)
                    .verifyWith(getSigningKey())
                    .build()
                    .parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * New login token without roles or rights, those are looked up at every request so changes and locks apply at once
     * @param userId: UUID of the user
     * @param username: String shown name at login time
     * @param expiresAt: Long unix millis when the token expires
     * @return String signed token
     */
    public String generateToken(UUID userId, String username, Long expiresAt) {
        return Jwts.builder()
                .json(JwtJson.SERIALIZER)
                .subject(userId.toString())
                .claim("username", username)
                .issuedAt(new Date())
                .expiration(new Date(expiresAt))
                .signWith(getSigningKey())
                .compact();
    }

    /**
     * Helper Method: Calculate Expiration Time for Tokens
     * @return Long Expiration Time Unix Millis
     */
    public long getExpirationTime() {
        return System.currentTimeMillis() + JWT_EXPIRATION_MS;
    }
}