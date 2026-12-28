package com.erez.shortener.controller;

import com.erez.shortener.dto.DayClicks;
import com.erez.shortener.dto.ReferrerClicks;
import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.User;
import com.erez.shortener.repository.ClickStatsRepository;
import com.erez.shortener.repository.UrlReadRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AnalyticsController {

    public record AnalyticsResponse(
            String code,
            LocalDate from,
            LocalDate to,
            long totalClicks,
            List<DayClicks> clicksByDay,
            List<ReferrerClicks> topReferrers) {}

    private static final int DEFAULT_DAYS = 30;
    private static final Limit TOP_REFERRERS = Limit.of(10);
    private static final LocalDate EARLIEST = LocalDate.of(1970, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(9999, 12, 31);

    private final UrlReadRepository urls;
    private final ClickStatsRepository stats;
    private final Clock clock;

    public AnalyticsController(UrlReadRepository urls, ClickStatsRepository stats, Clock clock) {
        this.urls = urls;
        this.stats = stats;
        this.clock = clock;
    }

    @GetMapping("/api/v1/urls/{code}/analytics")
    public AnalyticsResponse analytics(User user,
                                       @PathVariable String code,
                                       @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now(clock);
        if (end.isBefore(EARLIEST) || end.isAfter(LATEST)) {
            throw ApiException.badRequest("to must be between " + EARLIEST + " and " + LATEST);
        }
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1);
        if (start.isBefore(EARLIEST) || start.isAfter(end)) {
            throw ApiException.badRequest("from must be between " + EARLIEST + " and " + end);
        }
        long urlId = urls.findByCodeAndUserId(code, user.getId()).orElseThrow(ApiException::notFound).getId();
        List<DayClicks> byDay = stats.byDay(urlId, start, end);
        long total = byDay.stream().mapToLong(DayClicks::clicks).sum();
        return new AnalyticsResponse(
                code, start, end, total, byDay, stats.topReferrers(urlId, start, end, TOP_REFERRERS));
    }
}
