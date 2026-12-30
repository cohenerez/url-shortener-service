package com.erez.shortener.service;

import com.erez.shortener.cache.RedirectCache;
import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.AbuseReport;
import com.erez.shortener.model.BlockedDomain;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.model.ShortUrl;
import com.erez.shortener.repository.AbuseReportRepository;
import com.erez.shortener.repository.BlockedDomainRepository;
import com.erez.shortener.repository.UrlWriteRepository;
import java.net.IDN;
import java.time.Clock;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class ModerationService {

    /** Enough to judge a link, and nobody can fill the database with reports. */
    static final int MAX_REPORTS_PER_URL = 50;

    private static final int MAX_DOMAIN_LENGTH = 253;
    private static final Pattern DOMAIN = Pattern.compile("([a-z0-9-]{1,63}\\.)+[a-z0-9-]{1,63}");

    private final UrlWriteRepository urls;
    private final AbuseReportRepository reports;
    private final BlockedDomainRepository blockedDomains;
    private final DomainBlacklist blacklist;
    private final RedirectCache cache;
    private final Clock clock;

    public ModerationService(UrlWriteRepository urls, AbuseReportRepository reports,
                             BlockedDomainRepository blockedDomains, DomainBlacklist blacklist,
                             RedirectCache cache, Clock clock) {
        this.urls = urls;
        this.reports = reports;
        this.blockedDomains = blockedDomains;
        this.blacklist = blacklist;
        this.cache = cache;
        this.clock = clock;
    }

    public void report(String code, AbuseReport.Reason reason, String details) {
        ShortUrl url = urls.findByCode(code).orElseThrow(ApiException::notFound);
        if (!url.isSuspended() && reports.countByUrlId(url.getId()) < MAX_REPORTS_PER_URL) {
            reports.save(new AbuseReport(url.getId(), reason, details));
        }
    }

    public void dismissReports(String code) {
        reports.deleteByUrlId(urls.findByCode(code).orElseThrow(ApiException::notFound).getId());
    }

    public void suspend(String code) {
        ShortUrl suspended = applyAtOnce(urls.suspend(code, clock.instant()));
        reports.deleteByUrlId(suspended.getId());
    }

    public void restore(String code) {
        applyAtOnce(urls.restore(code));
    }

    public void block(String domain) {
        blockedDomains.save(new BlockedDomain(validate(domain)));
        blacklist.refresh();
    }

    public void unblock(String domain) {
        blockedDomains.deleteById(validate(domain));
        blacklist.refresh();
    }

    /** Trying again is safe: a second attempt only repeats the cache update. */
    private ShortUrl applyAtOnce(Optional<ShortUrl> change) {
        ShortUrl url = change.orElseThrow(ApiException::notFound);
        if (!cache.put(url.getCode(), RedirectTarget.of(url))) {
            throw ApiException.cacheUnavailable();
        }
        return url;
    }

    private static String validate(String domain) {
        try {
            String name = DomainBlacklist.normalize(IDN.toASCII(domain.strip()));
            if (name.length() <= MAX_DOMAIN_LENGTH && DOMAIN.matcher(name).matches()) {
                return name;
            }
        } catch (IllegalArgumentException e) {
            // Not a domain name either.
        }
        throw ApiException.badRequest("Enter a website such as example.com");
    }
}
