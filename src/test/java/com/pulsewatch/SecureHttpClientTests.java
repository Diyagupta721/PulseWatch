
package com.pulsewatch;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.hc.client5.http.classic.methods.HttpGet;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

class SecureHttpClientTests {

    // Existing tests

    @Test
    void rejectsLoopbackAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("127.0.0.1");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void rejectsPrivateAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("192.168.1.10");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void rejectsCloudMetadataAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("169.254.169.254");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void acceptsPublicAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("8.8.8.8");

        assertDoesNotThrow(
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void blocksHttpConnectionToLocalhost() {
        assertThrows(
                IOException.class,
                () -> {
                    try (var client = SecureHttpClient.create()) {
                        client.execute(
                                new HttpGet("http://127.0.0.1:8080"),
                                response -> response.getCode()
                        );
                    }
                }
        );
    }

    @Test
    void blocksHttpConnectionToPrivateNetwork() {
        assertThrows(
                IOException.class,
                () -> {
                    try (var client = SecureHttpClient.create()) {
                        client.execute(
                                new HttpGet("http://192.168.1.1:8080"),
                                response -> response.getCode()
                        );
                    }
                }
        );
    }

    @Test
    void blocksHttpConnectionToCloudMetadata() {
        assertThrows(
                IOException.class,
                () -> {
                    try (var client = SecureHttpClient.create()) {
                        client.execute(
                                new HttpGet("http://169.254.169.254"),
                                response -> response.getCode()
                        );
                    }
                }
        );
    }

    // Additional IPv6 security tests

    @Test
    void rejectsIpv6Loopback() throws Exception {
        InetAddress address =
                InetAddress.getByName("::1");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void rejectsIpv6UniqueLocalAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("fd00::1234");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void rejectsIpv6LinkLocalAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("fe80::1");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    // Additional IPv4 security tests

    @Test
    void rejectsCarrierGradeNatAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("100.64.0.1");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void rejectsBenchmarkNetworkAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("198.18.0.1");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    @Test
    void rejectsDocumentationNetworkAddress() throws Exception {
        InetAddress address =
                InetAddress.getByName("203.0.113.10");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.validatePublicAddress(address)
        );
    }

    // URL validation tests

    @Test
    void rejectsUrlWithCredentials() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.check(
                        "https://user:password@127.0.0.1")
        );
    }

    @Test
    void rejectsUnsupportedScheme() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.check(
                        "file:///etc/passwd")
        );
    }

    @Test
    void rejectsInvalidPort() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.check(
                        "https://127.0.0.1:99999")
        );
    }

    // Verify the reason for rejecting a private destination

    @Test
    void privateAddressIsRejectedByDnsResolver() {
        try (var client = SecureHttpClient.create()) {

            IOException exception = assertThrows(
                    IOException.class,
                    () -> client.execute(
                            new HttpGet("http://127.0.0.1:8080"),
                            response -> response.getCode()
                    )
            );

            assertTrue(
                    exception.getMessage() != null &&
                            exception.getMessage().contains(
                                    "Unsafe DNS address"),
                    "Expected rejection from the secure DNS resolver"
            );

        } catch (IOException e) {
            fail("Unable to close HTTP client: " + e.getMessage());
        }
    }

    @Test
    void rejectsRedirectToLoopbackAddress() {
        URI original = URI.create(
                "https://example.com/start");

        URI redirected = original.resolve(
                "http://127.0.0.1:8080/admin");

        assertEquals(
                "http://127.0.0.1:8080/admin",
                redirected.toString()
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.check(redirected.toString())
        );
    }

    @Test
    void rejectsRedirectToCloudMetadataAddress() {
        URI original = URI.create(
                "https://example.com/start");

        URI redirected = original.resolve(
                "http://169.254.169.254/latest/meta-data/");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.check(redirected.toString())
        );
    }

    @Test
    void rejectsRedirectToIpv6Loopback() {
        URI original = URI.create(
                "https://example.com/start");

        URI redirected = original.resolve(
                "http://[::1]:8080/private");

        assertThrows(
                IllegalArgumentException.class,
                () -> UrlGuard.check(redirected.toString())
        );
    }


    @Test
    void sslWarningTriggeredAt14Days() {
        assertTrue(CheckService.shouldSendSslWarning(14, false));
    }

    @Test
    void sslWarningTriggeredAt10Days() {
        assertTrue(CheckService.shouldSendSslWarning(10, false));
    }

    @Test
    void sslWarningNotTriggeredAt67Days() {
        assertFalse(CheckService.shouldSendSslWarning(67, false));
    }

    @Test
    void sslWarningNotRepeatedWhenAlreadyAlerted() {
        assertFalse(CheckService.shouldSendSslWarning(10, true));
    }

    @Test
    void sslWarningTriggeredForExpiredCertificate() {
        assertTrue(CheckService.shouldSendSslWarning(0, false));
    }


}
