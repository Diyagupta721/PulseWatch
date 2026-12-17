
package com.pulsewatch;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.impl.DefaultSchemePortResolver;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.impl.routing.DefaultRoutePlanner;

public final class SecureHttpClient {

    private SecureHttpClient() {
    }

    /**
     * Creates an HTTP client that rejects DNS results
     * containing private or reserved IP addresses.
     *
     * The caller must still validate each URL with
     * UrlGuard.check() before sending a request.
     */
    public static CloseableHttpClient create() {

        DnsResolver safeDnsResolver = new DnsResolver() {

            @Override
            public InetAddress[] resolve(String host)
                    throws UnknownHostException {

                InetAddress[] addresses =
                        InetAddress.getAllByName(host);

                if (addresses.length == 0) {
                    throw new UnknownHostException(
                            "No addresses found for " + host);
                }

                for (InetAddress address : addresses) {
                    try {
                        UrlGuard.validatePublicAddress(address);

                    } catch (IllegalArgumentException e) {

                        UnknownHostException blocked =
                                new UnknownHostException(
                                        "Unsafe DNS address for " + host);

                        blocked.initCause(e);
                        throw blocked;
                    }
                }

                return addresses.clone();
            }

            /**
             * Returns the original hostname without
             * performing an additional DNS lookup.
             */
            @Override
            public String resolveCanonicalHostname(String host)
                    throws UnknownHostException {

                return host;
            }
        };

        var connectionManager =
                PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(safeDnsResolver)
                        .build();

        return HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setRoutePlanner(
                        new DefaultRoutePlanner(
                                DefaultSchemePortResolver.INSTANCE))
                .disableRedirectHandling()
                .build();
    }
}
