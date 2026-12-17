
package com.pulsewatch;

import java.net.InetAddress;
import java.net.URI;

public final class UrlGuard {

    private UrlGuard() { }

    /**
     * Throws IllegalArgumentException unless the URL is
     * a public HTTP(S) address.
     */
    public static void check(String url) {
        resolvePublicAddresses(url);
    }

    /**
     * Validates a URL and returns its approved public IP addresses.
     *
     * The returned addresses can be supplied to an HTTP client's
     * DNS resolver to avoid a separate DNS lookup.
     */
    public static InetAddress[] resolvePublicAddresses(String url) {
        try {
            if (url == null || url.length() > 900) {
                throw new IllegalArgumentException("Invalid address");
            }

            URI u = new URI(url);
            String scheme = u.getScheme();

            if (u.getHost() == null ||
                    !("http".equalsIgnoreCase(scheme) ||
                            "https".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("Not an http(s) address");
            }

            if (u.getRawUserInfo() != null ||
                    u.getRawFragment() != null) {
                throw new IllegalArgumentException(
                        "URL credentials and fragments are not allowed");
            }

            String authority = u.getRawAuthority();

            if (authority == null) {
                throw new IllegalArgumentException("Invalid address");
            }

            // Validate an explicitly specified port.
            String portPart;

            if (authority.startsWith("[")) {
                int end = authority.indexOf(']');

                if (end < 0) {
                    throw new IllegalArgumentException("Invalid address");
                }

                portPart = authority.substring(end + 1);
            } else {
                int colon = authority.lastIndexOf(':');
                portPart = colon >= 0
                        ? authority.substring(colon)
                        : "";
            }

            if (!portPart.isEmpty()) {
                if (!portPart.startsWith(":") ||
                        !portPart.substring(1).matches("[0-9]{1,5}") ||
                        u.getPort() < 1 ||
                        u.getPort() > 65535) {
                    throw new IllegalArgumentException("Invalid port");
                }
            }

            InetAddress[] addresses =
                    InetAddress.getAllByName(u.getHost());

            if (addresses.length == 0) {
                throw new IllegalArgumentException(
                        "No IP addresses found");
            }

            for (InetAddress address : addresses) {
                validatePublicAddress(address);
            }

            return addresses.clone();

        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid address", e);
        }
    }

    /**
     * Validates a resolved IP address without performing
     * another DNS lookup.
     */
    public static void validatePublicAddress(InetAddress address) {

        if (address == null) {
            throw new IllegalArgumentException("Invalid address");
        }

        byte[] b = address.getAddress();

        boolean cgnat = b.length == 4 &&
                (b[0] & 0xff) == 100 &&
                (b[1] & 0xc0) == 64;

        boolean ula = b.length == 16 &&
                (b[0] & 0xfe) == 0xfc;

        boolean reservedV4 = false;

        if (b.length == 4) {
            int first = b[0] & 0xff;
            int second = b[1] & 0xff;

            reservedV4 =
                    first == 0 ||
                            first == 10 ||
                            first == 127 ||
                            first >= 224 ||
                            (first == 169 && second == 254) ||
                            (first == 172 && second >= 16 && second <= 31) ||
                            (first == 192 && second == 168) ||
                            (first == 192 && second == 0) ||
                            (first == 192 && second == 88) ||
                            (first == 198 &&
                                    (second == 18 || second == 19)) ||
                            (first == 198 && second == 51) ||
                            (first == 203 && second == 0);
        }

        if (address.isLoopbackAddress() ||
                address.isSiteLocalAddress() ||
                address.isAnyLocalAddress() ||
                address.isLinkLocalAddress() ||
                address.isMulticastAddress() ||
                cgnat ||
                ula ||
                reservedV4) {
            throw new IllegalArgumentException(
                    "Private or reserved address");
        }
    }
}
