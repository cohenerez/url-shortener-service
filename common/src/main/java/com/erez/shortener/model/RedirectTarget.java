package com.erez.shortener.model;

import java.time.Instant;

public record RedirectTarget(long urlId, long version, String longUrl, Instant expiresAt, ModerationStatus status) {

    public static final RedirectTarget MISSING = new RedirectTarget(-1, -1, "", null, null);

    public static RedirectTarget of(ShortUrl url) {
        return new RedirectTarget(
                url.getId(), url.getVersion(), url.getLongUrl(), url.getExpiresAt(), url.getStatus());
    }

    public boolean isExpiredAt(Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
