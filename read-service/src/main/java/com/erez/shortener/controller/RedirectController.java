package com.erez.shortener.controller;

import com.erez.shortener.cache.RedirectCache;
import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.repository.UrlReadRepository;
import com.erez.shortener.service.ClickRecorder;
import com.erez.shortener.service.DomainBlacklist;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RedirectController {

    private final RedirectCache cache;
    private final UrlReadRepository urls;
    private final DomainBlacklist blacklist;
    private final ClickRecorder clicks;
    private final Clock clock;

    public RedirectController(RedirectCache cache, UrlReadRepository urls, DomainBlacklist blacklist,
                              ClickRecorder clicks, Clock clock) {
        this.cache = cache;
        this.urls = urls;
        this.blacklist = blacklist;
        this.clicks = clicks;
        this.clock = clock;
    }

    @GetMapping("/{code:[A-Za-z0-9_-]{3,32}}")
    public ResponseEntity<Void> redirect(@PathVariable String code,
                                         @RequestHeader(name = HttpHeaders.REFERER, required = false) String referrer,
                                         HttpServletRequest request) {
        RedirectTarget target = cache.get(code, this::load);
        if (target == RedirectTarget.MISSING) {
            throw ApiException.notFound();
        }
        switch (blacklist.statusOf(target)) {
            case SUSPENDED -> throw ApiException.suspended();
            case BLOCKED -> throw ApiException.blockedWebsite();
            case ACTIVE, PENDING -> { }
        }
        if (target.isExpiredAt(clock.instant())) {
            throw ApiException.gone();
        }
        if ("GET".equals(request.getMethod())) {
            clicks.record(target.urlId(), referrer);
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, target.longUrl())
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private RedirectTarget load(String code) {
        return urls.findByCode(code).map(RedirectTarget::of).orElse(RedirectTarget.MISSING);
    }
}
