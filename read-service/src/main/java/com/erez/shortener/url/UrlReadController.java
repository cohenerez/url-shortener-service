package com.erez.shortener.url;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.user.User;
import com.erez.shortener.web.ApiException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/urls")
public class UrlReadController {

    /** {@code nextBefore} is the value to pass as {@code before} for the next page, or null at the end. */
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
        List<ShortUrl> page = urls.listOwned(user.id(), before, limit);
        Long nextBefore = page.size() == limit ? page.getLast().id() : null;
        return new UrlPage(page.stream().map(url -> UrlResponse.of(url, baseUrl)).toList(), nextBefore);
    }

    @GetMapping("/{code}")
    public UrlResponse get(User user, @PathVariable String code) {
        return urls.findOwned(code, user.id())
                .map(url -> UrlResponse.of(url, baseUrl))
                .orElseThrow(ApiException::notFound);
    }
}
