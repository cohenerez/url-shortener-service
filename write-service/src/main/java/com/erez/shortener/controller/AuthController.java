package com.erez.shortener.controller;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.dto.AccountResponse;
import com.erez.shortener.model.User;
import com.erez.shortener.security.AuthenticationInterceptor;
import com.erez.shortener.service.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public record SignUpRequest(
            @NotBlank
            @Size(max = 100)
            @Pattern(regexp = "\\P{Cntrl}*", message = "must not contain control characters")
            String name,
            @NotBlank
            @Email
            @Size(max = 254)
            @Pattern(regexp = "\\P{Cntrl}*", message = "must not contain control characters")
            String email,
            @NotNull
            @Size(min = 8, message = "must have at least 8 characters")
            String password) {}

    public record LogInRequest(
            @NotBlank
            @Pattern(regexp = "\\P{Cntrl}*", message = "must not contain control characters")
            String email,
            @NotNull String password) {}

    private final AccountService accounts;
    private final boolean https;

    public AuthController(AccountService accounts, ShortenerProperties properties) {
        this.accounts = accounts;
        this.https = "https".equalsIgnoreCase(properties.baseUrl().getScheme());
    }

    @PostMapping("/signup")
    public ResponseEntity<AccountResponse> signUp(@Valid @RequestBody SignUpRequest request) {
        return loggedIn(HttpStatus.CREATED, accounts.signUp(request.name(), request.email(), request.password()));
    }

    @PostMapping("/login")
    public ResponseEntity<AccountResponse> logIn(@Valid @RequestBody LogInRequest request) {
        return loggedIn(HttpStatus.OK, accounts.logIn(request.email(), request.password()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logOut(
            @CookieValue(name = AuthenticationInterceptor.SESSION_COOKIE, required = false) String token) {
        if (token != null) {
            accounts.endSession(token);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .build();
    }

    private ResponseEntity<AccountResponse> loggedIn(HttpStatus status, User user) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(accounts.startSession(user), AccountService.SESSION_LENGTH))
                .body(AccountResponse.of(user));
    }

    /** HttpOnly keeps scripts from reading it; SameSite keeps other sites from using it. */
    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(AuthenticationInterceptor.SESSION_COOKIE, value)
                .httpOnly(true)
                .secure(https)
                .sameSite("Strict")
                .path("/api")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
