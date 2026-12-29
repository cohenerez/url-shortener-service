package com.erez.shortener.gateway.config;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.PathContainer.PathSegment;
import org.springframework.http.server.PathContainer.Separator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Refuses paths such as //api/v1/auth/login. The services ignore the extra slash but the routes do not,
 * so such a request would get around the rate limit for logins.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class EmptyPathSegmentFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (hasEmptySegment(exchange.getRequest().getPath())) {
            exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    private static boolean hasEmptySegment(PathContainer path) {
        boolean afterSeparator = false;
        for (PathContainer.Element element : path.elements()) {
            boolean separator = element instanceof Separator;
            if (separator && afterSeparator
                    || element instanceof PathSegment segment && segment.valueToMatch().isEmpty()) {
                return true;
            }
            afterSeparator = separator;
        }
        return false;
    }
}
