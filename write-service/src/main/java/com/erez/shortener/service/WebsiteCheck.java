package com.erez.shortener.service;

import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.ModerationStatus;
import org.springframework.stereotype.Service;

/** The same rules for new, changed and restored links. */
@Service
public class WebsiteCheck {

    // Google requires careful wording and this notice.
    private static final String DANGEROUS_WEBSITE = "This website may be dangerous, so links to it are not allowed. "
            + "Advisory provided by Google: https://developers.google.com/safe-browsing/v4/advisory";

    private final DomainBlacklist blacklist;
    private final SafeBrowsing safeBrowsing;

    public WebsiteCheck(DomainBlacklist blacklist, SafeBrowsing safeBrowsing) {
        this.blacklist = blacklist;
        this.safeBrowsing = safeBrowsing;
    }

    /** Refuses bad websites, and returns the status for a link to any other. */
    public ModerationStatus check(String longUrl) {
        if (blacklist.blocks(longUrl)) {
            throw ApiException.badRequest("Links to this website are not allowed");
        }
        return switch (safeBrowsing.check(longUrl)) {
            case ALLOWED -> ModerationStatus.ACTIVE;
            case NO_ANSWER -> ModerationStatus.PENDING;
            case DANGEROUS -> throw ApiException.badRequest(DANGEROUS_WEBSITE);
        };
    }
}
