package com.erez.shortener.redirect;

import com.erez.shortener.analytics.ClickRecorder;
import com.erez.shortener.url.UrlReadRepository;
import com.erez.shortener.web.ApiException;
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
    private final ClickRecorder clicks;
    private final Clock clock;

    public RedirectController(RedirectCache cache, UrlReadRepository urls, ClickRecorder clicks, Clock clock) {
        this.cache = cache;
        this.urls = urls;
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
        if (target.isExpiredAt(clock.instant())) {
            throw ApiException.gone();
        }
        // Spring also routes HEAD here; link checkers use it, and those are not clicks.
        if ("GET".equals(request.getMethod())) {
            clicks.record(target.urlId(), referrer);
        }
        // 302 and no-store: every visit comes through us, so edits apply at once and clicks are counted.
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, target.longUrl())
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private RedirectTarget load(String code) {
        return urls.findByCode(code).map(RedirectTarget::of).orElse(RedirectTarget.MISSING);
    }
}
