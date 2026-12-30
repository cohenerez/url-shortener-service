package com.erez.shortener.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ApiException extends ResponseStatusException {

    private ApiException(HttpStatus status, String reason) {
        super(status, reason);
    }

    public static ApiException badRequest(String reason) {
        return new ApiException(HttpStatus.BAD_REQUEST, reason);
    }

    public static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Log in, or send a valid X-API-Key header");
    }

    public static ApiException wrongLogin() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
    }

    public static ApiException wrongCurrentPassword() {
        return new ApiException(HttpStatus.FORBIDDEN, "Enter your current password to change your email");
    }

    public static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "This email already has an account");
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Short URL not found");
    }

    public static ApiException gone() {
        return new ApiException(HttpStatus.GONE, "Short URL has expired");
    }

    public static ApiException suspended() {
        return new ApiException(HttpStatus.FORBIDDEN, "This link was suspended because it may be harmful");
    }

    public static ApiException blockedWebsite() {
        return new ApiException(HttpStatus.FORBIDDEN, "This link leads to a blocked website");
    }

    public static ApiException adminsOnly() {
        return new ApiException(HttpStatus.FORBIDDEN, "Only administrators can do this");
    }

    public static ApiException aliasTaken(String alias) {
        return new ApiException(HttpStatus.CONFLICT, "Alias '" + alias + "' is already in use");
    }

    public static ApiException cacheUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "Saved, but some visitors may not see the change yet. Please try again in a moment");
    }

    public static ApiException codeGenerationUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Cannot generate a short code right now, please retry");
    }
}
