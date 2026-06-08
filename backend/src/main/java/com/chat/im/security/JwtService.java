package com.chat.im.security;

import com.chat.im.common.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.security.Key;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final AppProperties appProperties;

    public JwtService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public String generateToken(Long userId, String username, String role) {
        Instant now = Instant.now();
        return Jwts.builder()
            .claims(Map.of("uid", userId, "role", role))
            .subject(username)
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plus(appProperties.jwt().expireHours(), ChronoUnit.HOURS)))
            .signWith(signingKey())
            .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser()
            .verifyWith((javax.crypto.SecretKey) signingKey())
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }

    private Key signingKey() {
        byte[] bytes = Decoders.BASE64.decode(java.util.Base64.getEncoder()
            .encodeToString(appProperties.jwt().secret().getBytes()));
        return Keys.hmacShaKeyFor(bytes);
    }
}
