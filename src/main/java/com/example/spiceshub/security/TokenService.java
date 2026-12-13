package com.example.spiceshub.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

/**
 * Issues and verifies HMAC-SHA256 signed bearer tokens:
 * base64url(uid) . role . expiryEpochSeconds . base64url(signature)
 */
@Service
public class TokenService {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    private final byte[] secret;
    private final Duration vendorTtl;
    private final Duration adminTtl;
    private final Clock clock;

    @Autowired
    public TokenService(
            @Value("${app.auth.token-secret:}") String configuredSecret,
            @Value("${app.auth.vendor-token-ttl-hours:168}") long vendorTtlHours,
            @Value("${app.auth.admin-token-ttl-hours:12}") long adminTtlHours) {
        this(configuredSecret, Duration.ofHours(vendorTtlHours), Duration.ofHours(adminTtlHours), Clock.systemUTC());
    }

    TokenService(String configuredSecret, Duration vendorTtl, Duration adminTtl, Clock clock) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            this.secret = random;
            log.warn("AUTH_TOKEN_SECRET is not set: using a random secret. All sessions end when the server restarts.");
        } else if (configuredSecret.length() < 32) {
            throw new IllegalStateException("AUTH_TOKEN_SECRET must be at least 32 characters long.");
        } else {
            this.secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        }
        this.vendorTtl = vendorTtl;
        this.adminTtl = adminTtl;
        this.clock = clock;
    }

    public String issue(String uid, String role) {
        String normalizedRole = AuthPrincipal.ROLE_ADMIN.equalsIgnoreCase(role) ? AuthPrincipal.ROLE_ADMIN : AuthPrincipal.ROLE_VENDOR;
        Duration ttl = AuthPrincipal.ROLE_ADMIN.equals(normalizedRole) ? adminTtl : vendorTtl;
        long expiry = clock.instant().plus(ttl).getEpochSecond();
        String payload = B64.encodeToString(uid.getBytes(StandardCharsets.UTF_8)) + "." + normalizedRole + "." + expiry;
        return payload + "." + B64.encodeToString(sign(payload));
    }

    public Optional<AuthPrincipal> verify(String token) {
        if (token == null) return Optional.empty();
        String[] parts = token.split("\\.");
        if (parts.length != 4) return Optional.empty();
        try {
            String payload = parts[0] + "." + parts[1] + "." + parts[2];
            byte[] given = B64D.decode(parts[3]);
            if (!MessageDigest.isEqual(given, sign(payload))) return Optional.empty();

            long expiry = Long.parseLong(parts[2]);
            if (clock.instant().getEpochSecond() >= expiry) return Optional.empty();

            String role = parts[1];
            if (!AuthPrincipal.ROLE_ADMIN.equals(role) && !AuthPrincipal.ROLE_VENDOR.equals(role)) return Optional.empty();

            String uid = new String(B64D.decode(parts[0]), StandardCharsets.UTF_8);
            if (uid.isBlank()) return Optional.empty();
            return Optional.of(new AuthPrincipal(uid, role));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
