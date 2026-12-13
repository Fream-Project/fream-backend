package org.fream.authentication;

import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.KeyPair;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the token check of JwtUtils without a Spring context
 */
class JwtUtilsTest {

    /**
     * A compressed JWE is refused before its payload is decrypted or inflated.
     * Covers CVE-2026-142242 (unbounded JWE decompression in JJWT up to 0.13.0): the parser only knows a signing key,
     * so it finds no decryption key and never reaches the decompression.
     */
    @Test
    void aCompressedJweIsRefusedBeforeDecompression() throws Exception {
        JwtUtils jwt = jwtUtils();
        KeyPair attacker = Jwts.SIG.RS256.keyPair().build();
        String bomb = Jwts.builder()
                .json(JwtJson.SERIALIZER)
                .claim("fill", "0".repeat(20_000_000))
                .compressWith(Jwts.ZIP.DEF)
                .encryptWith(attacker.getPublic(), Jwts.KEY.RSA_OAEP_256, Jwts.ENC.A256GCM)
                .compact();

        assertFalse(jwt.validateToken(bomb));
    }

    /**
     * A token signed by the server itself stays valid
     */
    @Test
    void aSignedTokenIsAccepted() throws Exception {
        JwtUtils jwt = jwtUtils();
        String token = Jwts.builder()
                .json(JwtJson.SERIALIZER)
                .subject(UUID.randomUUID().toString())
                .signWith(jwt.getSigningKey())
                .compact();

        assertTrue(jwt.validateToken(token));
    }

    /**
     * Helper Method: JwtUtils with a fixed secret
     * @return JwtUtils ready to check tokens
     */
    private static JwtUtils jwtUtils() throws Exception {
        JwtUtils jwt = new JwtUtils();
        ReflectionTestUtils.setField(jwt, "configuredSecret", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        jwt.initSecret();
        return jwt;
    }
}
