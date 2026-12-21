package io.docflow.api.infrastructure.security;

import io.docflow.api.config.StartupSecretsValidator;
import io.docflow.api.infrastructure.config.JwtProperties;
import jakarta.annotation.PostConstruct;
import io.docflow.api.core.admin.entity.AdminUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class JwtService {

    static final String TOKEN_VERSION_CLAIM = "ver";

    private final JwtProperties jwtProperties;

    /** Fails startup with a clear message instead of a 500 on the first admin login. */
    @PostConstruct
    void checkSecret() {
        StartupSecretsValidator.validateJwtSecret(jwtProperties.getSecret());
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtProperties.getSecret());
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(AdminUser admin) {
        return Jwts.builder()
                .subject(admin.getUserName())
                .claim(TOKEN_VERSION_CLAIM, admin.getTokenVersion())
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + jwtProperties.getExpirationMs()))
                .signWith(getSignInKey())
                .compact();
    }

    /**
     * Verifies the signature and expiry and returns the claims.
     *
     * @throws io.jsonwebtoken.ExpiredJwtException   if the token has expired
     * @throws io.jsonwebtoken.MalformedJwtException if it is not a JWT
     * @throws io.jsonwebtoken.security.SignatureException if it was signed with another key
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(getSignInKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /** The token version in the claims, or null for tokens issued before versions existed. */
    public static Integer tokenVersionOf(Claims claims) {
        return claims.get(TOKEN_VERSION_CLAIM, Integer.class);
    }
}
