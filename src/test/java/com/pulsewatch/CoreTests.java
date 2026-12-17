package com.pulsewatch;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class CoreTests {
    private final Jwt jwt = new Jwt("0123456789abcdef0123456789abcdef");

    @Test
    void jwtRoundTrip() {
        assertEquals(42L, jwt.verify(jwt.sign(42L)));
    }

    @Test
    void jwtRejectsTamperedAndGarbageTokens() {
        String t = jwt.sign(7L);
        assertNull(jwt.verify(t + "x"));
        assertNull(jwt.verify("not-a-token"));
        assertNull(new Jwt("another-secret-another-secret-12345").verify(t));
    }

    @Test
    void passwordsHashAndVerify() {
        String h = Passwords.hash("secret123");
        assertTrue(Passwords.matches("secret123", h));
        assertFalse(Passwords.matches("wrong", h));
        assertNotEquals(h, Passwords.hash("secret123"));
    }

    @Test
    void urlGuardBlocksUnsafeAddresses() {
        assertThrows(IllegalArgumentException.class, () -> UrlGuard.check("http://127.0.0.1/admin"));
        assertThrows(IllegalArgumentException.class, () -> UrlGuard.check("http://localhost:8080"));
        assertThrows(IllegalArgumentException.class, () -> UrlGuard.check("http://192.168.1.1"));
        assertThrows(IllegalArgumentException.class, () -> UrlGuard.check("http://169.254.169.254/latest/meta-data"));
        assertThrows(IllegalArgumentException.class, () -> UrlGuard.check("ftp://example.com"));
        assertThrows(IllegalArgumentException.class, () -> UrlGuard.check("not a url"));
    }

    @Test
    void jwtWithoutConfiguredSecretStillWorksAndShortSecretIsRejected() {
        Jwt random = new Jwt("");
        assertEquals(5L, random.verify(random.sign(5L)));
        assertThrows(IllegalStateException.class, () -> new Jwt("short"));
    }

    @Test
    void expectedStatusMustMatchExactly() {
        assertTrue(CheckService.statusOk(200, null));
        assertTrue(CheckService.statusOk(204, 204));
        assertFalse(CheckService.statusOk(204, 200));
        assertFalse(CheckService.statusOk(500, null));
    }

    @Test
    void urlGuardAllowsPublicAddresses() {
        assertDoesNotThrow(() -> UrlGuard.check("http://8.8.8.8"));
    }
}
