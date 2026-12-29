package com.erez.shortener.gateway.ratelimit;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

/** Tells clients apart by their network address. */
@Component
class ClientAddress {

    private final RemoteAddressResolver resolver;

    ClientAddress(@Value("${gateway.trusted-proxies}") int trustedProxies) {
        this.resolver = trustedProxies == 0
                ? new RemoteAddressResolver() {}
                : XForwardedRemoteAddressResolver.maxTrustedIndex(trustedProxies);
    }

    String of(ServerWebExchange exchange) {
        InetSocketAddress socket = resolver.resolve(exchange);
        InetAddress address = socket == null ? null : socket.getAddress();
        if (address == null) {
            return "unknown";
        }
        // One IPv6 customer usually has a whole /64 network, so its addresses count as one client.
        return address instanceof Inet6Address
                ? HexFormat.of().formatHex(address.getAddress(), 0, 8)
                : address.getHostAddress();
    }
}
