package com.erez.shortener.url;

import java.time.Instant;

public record ShortUrl(long id, String code, String longUrl, Instant createdAt, Instant expiresAt) {}
