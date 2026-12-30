package com.erez.shortener.service;

import com.erez.shortener.cache.RedirectCache;
import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.RedirectTarget;
import com.erez.shortener.model.ShortUrl;
import com.erez.shortener.repository.UrlWriteRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

@Service
public class UrlWriteService {

    private static final Logger log = LoggerFactory.getLogger(UrlWriteService.class);
    private static final int MAX_ATTEMPTS = 3;
    private static final Instant LATEST_EXPIRY = Instant.parse("9999-12-31T00:00:00Z");
    // Google requires careful wording and this notice.
    private static final String DANGEROUS_WEBSITE = "This website may be dangerous, so it cannot be shortened. "
            + "Advisory provided by Google: https://developers.google.com/safe-browsing/v4/advisory";

    private final UrlWriteRepository urls;
    private final CounterService counter;
    private final LongUrlValidator validator;
    private final DomainBlacklist blacklist;
    private final SafeBrowsing safeBrowsing;
    private final RedirectCache cache;

    public UrlWriteService(UrlWriteRepository urls, CounterService counter, LongUrlValidator validator,
                           DomainBlacklist blacklist, SafeBrowsing safeBrowsing, RedirectCache cache) {
        this.urls = urls;
        this.counter = counter;
        this.validator = validator;
        this.blacklist = blacklist;
        this.safeBrowsing = safeBrowsing;
        this.cache = cache;
    }

    public ShortUrl create(long userId, String longUrl, String alias, Instant expiresAt) {
        checkExpiry(expiresAt);
        String target = checkWebsite(longUrl);
        ShortUrl created = alias == null
                ? insertWithGeneratedCode(userId, target, expiresAt)
                : insertWithAlias(userId, target, alias, expiresAt);
        cache.put(created.getCode(), RedirectTarget.of(created));
        return created;
    }

    public ShortUrl update(long userId, String code, String longUrl, Instant expiresAt) {
        checkExpiry(expiresAt);
        ShortUrl updated = notSuspended(urls.updateOwned(code, userId, checkWebsite(longUrl), expiresAt));
        cache.put(updated.getCode(), RedirectTarget.of(updated));
        return updated;
    }

    public void delete(long userId, String code) {
        ShortUrl deleted = notSuspended(urls.deleteOwned(code, userId));
        cache.putDeleted(code, RedirectTarget.of(deleted));
        try {
            urls.deleteStatistics(List.of(deleted.getId()));
        } catch (DataAccessException | TransactionException e) {
            log.warn("Could not delete the statistics of URL {}: {}", deleted.getId(), e.getMessage());
        }
    }

    private String checkWebsite(String longUrl) {
        String target = validator.validate(longUrl);
        if (blacklist.blocks(target)) {
            throw ApiException.badRequest("Links to this website are not allowed");
        }
        if (safeBrowsing.isDangerous(target)) {
            throw ApiException.badRequest(DANGEROUS_WEBSITE);
        }
        return target;
    }

    private static ShortUrl notSuspended(Optional<ShortUrl> url) {
        ShortUrl found = url.orElseThrow(ApiException::notFound);
        if (found.isSuspended()) {
            throw ApiException.suspended();
        }
        return found;
    }

    private ShortUrl insertWithAlias(long userId, String longUrl, String alias, Instant expiresAt) {
        if (!ShortCodes.isValidAlias(alias)) {
            throw ApiException.badRequest("customAlias must be 3-32 letters, digits, '-' or '_', "
                    + "must not start with '0', and must not be a reserved word");
        }
        if (urls.existsByCode(alias)) {
            throw ApiException.aliasTaken(alias);
        }
        return urls.insert(new ShortUrl(alias, longUrl, userId, null, expiresAt))
                .orElseThrow(() -> ApiException.aliasTaken(alias));
    }

    private ShortUrl insertWithGeneratedCode(long userId, String longUrl, Instant expiresAt) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            long value = nextCounterValue();
            Optional<ShortUrl> created =
                    urls.insert(new ShortUrl(ShortCodes.fromCounter(value), longUrl, userId, value, expiresAt));
            if (created.isPresent()) {
                return created.get();
            }
            log.error("Counter value {} was already used; Redis has lost increments", value);
            counter.reportReusedValue();
        }
        throw ApiException.codeGenerationUnavailable();
    }

    private long nextCounterValue() {
        for (int attempt = 1; ; attempt++) {
            try {
                return counter.next();
            } catch (DataAccessException e) {
                if (attempt == MAX_ATTEMPTS) {
                    log.error("Cannot reserve counter values", e);
                    throw ApiException.codeGenerationUnavailable();
                }
            }
        }
    }

    private static void checkExpiry(Instant expiresAt) {
        if (expiresAt != null && expiresAt.isAfter(LATEST_EXPIRY)) {
            throw ApiException.badRequest("expiresAt must be before the year 10000");
        }
    }
}
