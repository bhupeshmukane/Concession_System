package com.railway.concessionsystem.security;

import com.railway.concessionsystem.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Central JWT issuing / parsing / validation component.
 *
 * Access tokens carry:
 *  - sub   -> stable identity of the user (staff email OR student id)
 *  - role  -> ROLE_STUDENT / ROLE_STAFF / ROLE_ADMIN
 *  - type  -> "access" (reserved: "refresh" for future refresh-token endpoint)
 *  - iat / exp -> standard JWT claims
 *
 * The signing secret is resolved from the JWT_SECRET environment variable
 * (see application.properties: jwt.secret=${JWT_SECRET:...dev-only-fallback...}).
 */
@Component
public class JwtUtil {

    private final JwtProperties jwtProperties;
    private final Key signingKey;

    public JwtUtil(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;

        String secret = jwtProperties.getSecret();
        if (secret == null || secret.trim().length() < 32) {
            throw new IllegalStateException(
                "jwt.secret is missing or too short (>=32 chars required). " +
                "Set the JWT_SECRET environment variable before starting the application.");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public long getExpirationMillis() {
        return jwtProperties.getExpiration();
    }

    // ==========================================================
    // TOKEN GENERATION
    // ==========================================================

    public String generateAccessToken(String subject, String role, Map<String, Object> extraClaims) {
        Map<String, Object> claims = new HashMap<>();
        if (extraClaims != null) {
            claims.putAll(extraClaims);
        }
        claims.put("role", role);
        claims.put("type", "access");
        return buildToken(claims, subject, jwtProperties.getExpiration());
    }

    public String generateAccessToken(String subject, String role) {
        return generateAccessToken(subject, role, null);
    }

    /**
     * Architecture prepared for a future POST /api/auth/refresh endpoint.
     * Refresh tokens are longer-lived and only carry identity + type, never
     * role/permission claims, so a leaked refresh token cannot be replayed
     * as an access token (the filter only accepts type=access).
     */
    public String generateRefreshToken(String subject) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("type", "refresh");
        long refreshExpiryMs = jwtProperties.getExpiration() * 7; // 7x access token life
        return buildToken(claims, subject, refreshExpiryMs);
    }

    private String buildToken(Map<String, Object> claims, String subject, long expiryMs) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expiryMs);

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(subject)
                .setIssuedAt(now)
                .setExpiration(expiry)
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();
    }

    // ==========================================================
    // TOKEN PARSING
    // ==========================================================

    public String extractSubject(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractRole(String token) {
        return extractAllClaims(token).get("role", String.class);
    }

    public String extractTokenType(String token) {
        return extractAllClaims(token).get("type", String.class);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public <T> T extractClaim(String token, Function<Claims, T> resolver) {
        Claims claims = extractAllClaims(token);
        return resolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(signingKey)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    // ==========================================================
    // VALIDATION
    // ==========================================================

    /**
     * Returns true only for a structurally valid, correctly signed,
     * non-expired ACCESS token. Never throws - callers just get false
     * for anything malformed/expired/tampered/wrong-type.
     */
    public boolean isValidAccessToken(String token) {
        try {
            Claims claims = extractAllClaims(token);
            String type = claims.get("type", String.class);
            return "access".equals(type) && !isTokenExpired(claims);
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    public boolean isValidRefreshToken(String token) {
        try {
            Claims claims = extractAllClaims(token);
            String type = claims.get("type", String.class);
            return "refresh".equals(type) && !isTokenExpired(claims);
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    private boolean isTokenExpired(Claims claims) {
        return claims.getExpiration().before(new Date());
    }
}
