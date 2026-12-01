package com.jobtracker.service;

import com.jobtracker.entity.User;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private final SecretKey key;
    private final long expiration;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expiration) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expiration = expiration;
    }

    public String generate(User user) {
        var now = new Date();
        long passwordChangedAt =
                user.getPasswordChangedAt() == null
                        ? 0L
                        : user.getPasswordChangedAt()
                                .atZone(java.time.ZoneId.systemDefault())
                                .toInstant()
                                .toEpochMilli();
        return Jwts.builder()
                .subject(user.getEmail())
                .claim("role", user.getRole().name())
                .claim("passwordChangedAt", passwordChangedAt)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expiration))
                .signWith(key)
                .compact();
    }

    public String extractEmail(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }

    public boolean isValid(String token) {
        try {
            extractEmail(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public boolean isValidForUser(String token, User user) {
        if (!isValid(token)) return false;
        try {
            Long tokenPasswordChangedAt =
                    Jwts.parser()
                            .verifyWith(key)
                            .build()
                            .parseSignedClaims(token)
                            .getPayload()
                            .get("passwordChangedAt", Long.class);
            long currentPasswordChangedAt =
                    user.getPasswordChangedAt() == null
                            ? 0L
                            : user.getPasswordChangedAt()
                                    .atZone(java.time.ZoneId.systemDefault())
                                    .toInstant()
                                    .toEpochMilli();
            return tokenPasswordChangedAt != null
                    && tokenPasswordChangedAt >= currentPasswordChangedAt;
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return false;
        }
    }
}
