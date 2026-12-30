package com.erez.shortener.dto;

import com.erez.shortener.model.ShortUrl;
import java.net.URI;
import java.time.Instant;

public record UrlResponse(
        String shortUrl, String code, String longUrl, Instant createdAt, Instant expiresAt, boolean suspended) {

    public static UrlResponse of(ShortUrl url, URI baseUrl) {
        String base = baseUrl.toString().replaceAll("/+$", "");
        return new UrlResponse(
                base + "/" + url.getCode(), url.getCode(), url.getLongUrl(), url.getCreatedAt(), url.getExpiresAt(),
                url.isSuspended());
    }
}
