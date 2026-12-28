package com.erez.shortener.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A failure with an HTTP status, rendered as an RFC 9457 problem response. */
public class ApiException extends ResponseStatusException {

    private ApiException(HttpStatus status, String reason) {
        super(status, reason);
    }

    public static ApiException badRequest(String reason) {
        return new ApiException(HttpStatus.BAD_REQUEST, reason);
    }

    public static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Missing or invalid X-API-Key header");
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Short URL not found");
    }

    public static ApiException gone() {
        return new ApiException(HttpStatus.GONE, "Short URL has expired");
    }

    public static ApiException aliasTaken(String alias) {
        return new ApiException(HttpStatus.CONFLICT, "Alias '" + alias + "' is already in use");
    }

    public static ApiException codeGenerationUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Cannot generate a short code right now, please retry");
    }
}
