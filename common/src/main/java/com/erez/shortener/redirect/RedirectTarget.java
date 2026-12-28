package com.erez.shortener.redirect;

import com.erez.shortener.url.ShortUrl;
import java.time.Instant;

/** The part of a short URL that a redirect needs. */
public record RedirectTarget(long urlId, String longUrl, Instant expiresAt) {

    /** Stands for a code that is known not to exist. */
    public static final RedirectTarget MISSING = new RedirectTarget(-1, "", null);

    public static RedirectTarget of(ShortUrl url) {
        return new RedirectTarget(url.id(), url.longUrl(), url.expiresAt());
    }

    public boolean isExpiredAt(Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
