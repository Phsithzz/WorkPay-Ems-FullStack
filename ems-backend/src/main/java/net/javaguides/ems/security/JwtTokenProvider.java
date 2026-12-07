package net.javaguides.ems.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.security.Key;
import java.util.Date;
import java.util.stream.Collectors;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    // No built-in default: a key published in the source would let anyone sign tokens.
    @Value("${jwt.secret:}")
    private String jwtSecret;

    private Key signingKey;

    // Short-lived Access Token: 15 minutes (900,000 ms) in accordance with bank-grade security standards
    @Value("${jwt.expiration-ms:900000}")
    private long jwtExpirationDate;

    public long getExpirationMs() {
        return jwtExpirationDate;
    }

    /** Fails startup unless jwt.secret (env JWT_SECRET) is base64 of at least 32 bytes. */
    @PostConstruct
    void initSigningKey() {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalStateException("jwt.secret is not set: set JWT_SECRET to base64 of at least 32 random bytes");
        }
        byte[] bytes = Decoders.BASE64.decode(jwtSecret.trim());
        if (bytes.length < 32) {
            throw new IllegalStateException("jwt.secret must decode to at least 32 bytes (HS256), got " + bytes.length);
        }
        signingKey = Keys.hmacShaKeyFor(bytes);
    }

    private Key key() {
        return signingKey;
    }

    // Generate Token from Authentication
    public String generateToken(Authentication authentication, String name) {
        String username = authentication.getName();
        Date currentDate = new Date();
        Date expireDate = new Date(currentDate.getTime() + jwtExpirationDate);

        String roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(","));

        return Jwts.builder()
                .subject(username)
                .claim("name", name)
                .claim("role", roles)
                .issuedAt(currentDate)
                .expiration(expireDate)
                .signWith(key())
                .compact();
    }

    // Generate Token directly for an email and role
    public String generateToken(String email, String name, String role) {
        Date currentDate = new Date();
        Date expireDate = new Date(currentDate.getTime() + jwtExpirationDate);

        return Jwts.builder()
                .subject(email)
                .claim("name", name)
                .claim("role", role)
                .issuedAt(currentDate)
                .expiration(expireDate)
                .signWith(key())
                .compact();
    }

    // Get username from JWT
    public String getUsername(String token) {
        Claims claims = Jwts.parser()
                .verifyWith((SecretKey) key())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.getSubject();
    }

    // Validate JWT
    public boolean validateToken(String token) {
        try {
            Jwts.parser()
                    .verifyWith((SecretKey) key())
                    .build()
                    .parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.error("Invalid JWT token: {}", e.getMessage());
        }
        return false;
    }
}
