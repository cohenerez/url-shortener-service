package com.erez.shortener.controller;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.dto.UrlResponse;
import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.ShortUrl;
import com.erez.shortener.model.User;
import com.erez.shortener.repository.UrlReadRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/urls")
public class UrlReadController {

    public record UrlPage(List<UrlResponse> items, Long nextBefore) {}

    private final UrlReadRepository urls;
    private final URI baseUrl;

    public UrlReadController(UrlReadRepository urls, ShortenerProperties properties) {
        this.urls = urls;
        this.baseUrl = properties.baseUrl();
    }

    @GetMapping
    public UrlPage list(User user,
                        @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before,
                        @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        List<ShortUrl> page = urls.findByUserIdAndIdLessThanOrderByIdDesc(user.getId(), before, Limit.of(limit));
        Long nextBefore = page.size() == limit ? page.getLast().getId() : null;
        return new UrlPage(page.stream().map(url -> UrlResponse.of(url, baseUrl)).toList(), nextBefore);
    }

    @GetMapping("/{code}")
    public UrlResponse get(User user, @PathVariable String code) {
        return urls.findByCodeAndUserId(code, user.getId())
                .map(url -> UrlResponse.of(url, baseUrl))
                .orElseThrow(ApiException::notFound);
    }
}
