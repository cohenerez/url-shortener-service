package com.erez.shortener.model;

import java.time.Instant;

public record RedirectTarget(long urlId, long version, String longUrl, Instant expiresAt, boolean suspended) {

    public static final RedirectTarget MISSING = new RedirectTarget(-1, -1, "", null, false);

    public static RedirectTarget of(ShortUrl url) {
        return new RedirectTarget(
                url.getId(), url.getVersion(), url.getLongUrl(), url.getExpiresAt(), url.isSuspended());
    }

    public boolean isExpiredAt(Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
