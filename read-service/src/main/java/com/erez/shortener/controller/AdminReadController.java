package com.erez.shortener.controller;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.dto.UrlResponse;
import com.erez.shortener.model.AbuseReport;
import com.erez.shortener.model.BlockedDomain;
import com.erez.shortener.repository.AbuseReportRepository;
import com.erez.shortener.repository.BlockedDomainRepository;
import com.erez.shortener.repository.UrlReadRepository;
import com.erez.shortener.service.DomainBlacklist;
import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReadController {

    public record ReportedUrl(UrlResponse url, List<Report> reports) {}

    public record Report(AbuseReport.Reason reason, String details, Instant createdAt) {}

    private static final Limit MAX_REPORTS = Limit.of(500);
    private static final Limit MAX_URLS = Limit.of(200);

    private final UrlReadRepository urls;
    private final AbuseReportRepository reports;
    private final BlockedDomainRepository blockedDomains;
    private final DomainBlacklist blacklist;
    private final URI baseUrl;

    public AdminReadController(UrlReadRepository urls, AbuseReportRepository reports,
                               BlockedDomainRepository blockedDomains, DomainBlacklist blacklist,
                               ShortenerProperties properties) {
        this.urls = urls;
        this.reports = reports;
        this.blockedDomains = blockedDomains;
        this.blacklist = blacklist;
        this.baseUrl = properties.baseUrl();
    }

    /** Most reported first. Links to blocked websites are left out: they no longer work. */
    @GetMapping("/reports")
    public List<ReportedUrl> reports() {
        blacklist.refresh();
        Map<Long, List<Report>> byUrl = reports.findByOrderByIdDesc(MAX_REPORTS).stream()
                .collect(Collectors.groupingBy(AbuseReport::getUrlId, Collectors.mapping(
                        report -> new Report(report.getReason(), report.getDetails(), report.getCreatedAt()),
                        Collectors.toList())));
        return urls.findAllById(byUrl.keySet()).stream()
                .filter(url -> !blacklist.blocks(url.getLongUrl()))
                .map(url -> new ReportedUrl(UrlResponse.of(url, baseUrl), byUrl.get(url.getId())))
                .sorted(Comparator.comparingInt((ReportedUrl reported) -> reported.reports().size()).reversed())
                .toList();
    }

    @GetMapping("/suspended-urls")
    public List<UrlResponse> suspendedUrls() {
        return urls.findBySuspendedAtNotNullOrderBySuspendedAtDesc(MAX_URLS).stream()
                .map(url -> UrlResponse.of(url, baseUrl))
                .toList();
    }

    @GetMapping("/blocked-domains")
    public List<String> blockedDomains() {
        return blockedDomains.findAll(Sort.by("domain")).stream().map(BlockedDomain::getDomain).toList();
    }
}
