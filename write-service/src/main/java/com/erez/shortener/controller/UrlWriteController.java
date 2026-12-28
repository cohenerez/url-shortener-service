package com.erez.shortener.controller;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.dto.UrlResponse;
import com.erez.shortener.model.ShortUrl;
import com.erez.shortener.model.User;
import com.erez.shortener.service.UrlWriteService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/urls")
public class UrlWriteController {

    public record CreateRequest(@NotBlank String longUrl, String customAlias, @Future Instant expiresAt) {}

    /** Replaces both fields: leaving out expiresAt removes the expiration. */
    public record UpdateRequest(@NotBlank String longUrl, @Future Instant expiresAt) {}

    private final UrlWriteService urls;
    private final URI baseUrl;

    public UrlWriteController(UrlWriteService urls, ShortenerProperties properties) {
        this.urls = urls;
        this.baseUrl = properties.baseUrl();
    }

    @PostMapping
    public ResponseEntity<UrlResponse> create(User user, @Valid @RequestBody CreateRequest request) {
        ShortUrl created = urls.create(user.getId(), request.longUrl(), request.customAlias(), request.expiresAt());
        return ResponseEntity.created(URI.create("/api/v1/urls/" + created.getCode()))
                .body(UrlResponse.of(created, baseUrl));
    }

    @PutMapping("/{code}")
    public UrlResponse update(User user, @PathVariable String code, @Valid @RequestBody UpdateRequest request) {
        return UrlResponse.of(urls.update(user.getId(), code, request.longUrl(), request.expiresAt()), baseUrl);
    }

    @DeleteMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(User user, @PathVariable String code) {
        urls.delete(user.getId(), code);
    }
}
