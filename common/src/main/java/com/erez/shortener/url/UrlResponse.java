package com.erez.shortener.url;

import java.net.URI;
import java.time.Instant;

/** How both services show a short URL to its owner. */
public record UrlResponse(String shortUrl, String code, String longUrl, Instant createdAt, Instant expiresAt) {

    public static UrlResponse of(ShortUrl url, URI baseUrl) {
        String base = baseUrl.toString().replaceAll("/+$", "");
        return new UrlResponse(base + "/" + url.code(), url.code(), url.longUrl(), url.createdAt(), url.expiresAt());
    }
}
