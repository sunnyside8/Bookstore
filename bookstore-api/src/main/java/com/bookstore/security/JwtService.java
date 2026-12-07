package com.bookstore.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class JwtService {

    /** Claim holding the user's {@code tokenVersion} at the time the token was issued. */
    public static final String TOKEN_VERSION_CLAIM = "tv";

    private final JwtProperties properties;
    private final Clock clock;

    private SecretKey key;

    /** Decodes the signing key once at startup; fails fast if the secret is not valid Base64 or too short. */
    @PostConstruct
    void initKey() {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(properties.secret()));
    }

    /** @param tokenVersion the user's current {@code tokenVersion}; the token is valid only while it stays the same */
    public String generateToken(AppUserDetails user, int tokenVersion) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(user.id().toHexString())
                .claim("email", user.email())
                .claim("role", user.role().name())
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.expiration())))
                .signWith(key)
                .compact();
    }

    public long expiresInSeconds() {
        return properties.expiration().toSeconds();
    }

    /** @return the verified claims, or empty if the token is malformed, tampered with or expired */
    public Optional<Claims> parse(String token) {
        try {
            return Optional.of(Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
