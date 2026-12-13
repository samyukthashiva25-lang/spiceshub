package com.example.spiceshub.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class TokenServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");

    private TokenService at(Instant instant) {
        return new TokenService(SECRET, Duration.ofHours(168), Duration.ofHours(12), Clock.fixed(instant, ZoneOffset.UTC));
    }

    @Test
    void roundTripsUidAndRole() {
        String token = at(now).issue("abc123", "ADMIN");
        AuthPrincipal p = at(now).verify(token).orElseThrow();
        assertEquals("abc123", p.uid());
        assertTrue(p.isAdmin());
    }

    @Test
    void unknownRolesBecomeVendor() {
        String token = at(now).issue("u1", "superuser");
        assertEquals(AuthPrincipal.ROLE_VENDOR, at(now).verify(token).orElseThrow().role());
    }

    @Test
    void rejectsTamperedToken() {
        String token = at(now).issue("u1", "VENDOR");
        String[] parts = token.split("\\.");
        String forged = parts[0] + ".ADMIN." + parts[2] + "." + parts[3];
        assertTrue(at(now).verify(forged).isEmpty());
    }

    @Test
    void rejectsTokenFromAnotherSecret() {
        String token = new TokenService("ffffffffffffffffffffffffffffffff", Duration.ofHours(1), Duration.ofHours(1),
                Clock.fixed(now, ZoneOffset.UTC)).issue("u1", "VENDOR");
        assertTrue(at(now).verify(token).isEmpty());
    }

    @Test
    void expiresAfterTtl() {
        String admin = at(now).issue("a", "ADMIN");
        assertTrue(at(now.plus(Duration.ofHours(11))).verify(admin).isPresent());
        assertTrue(at(now.plus(Duration.ofHours(12))).verify(admin).isEmpty());
    }

    @Test
    void rejectsGarbage() {
        assertTrue(at(now).verify(null).isEmpty());
        assertTrue(at(now).verify("").isEmpty());
        assertTrue(at(now).verify("a.b.c.d").isEmpty());
        assertTrue(at(now).verify("not-a-token").isEmpty());
    }

    @Test
    void refusesShortSecret() {
        assertThrows(IllegalStateException.class, () -> new TokenService("short", 1, 1));
    }
}
