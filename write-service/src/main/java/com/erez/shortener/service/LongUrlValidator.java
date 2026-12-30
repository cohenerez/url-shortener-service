package com.erez.shortener.service;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.exception.ApiException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

@Service
public class LongUrlValidator {

    static final int MAX_LENGTH = 2048;

    private static final Pattern NEEDS_ENCODING = Pattern.compile("[ \"<>\\\\^`{|}]");

    /** Other ways to write an IP address, such as 192.0.2.01. They would get around the blocked websites. */
    private static final Pattern DISGUISED_IP =
            Pattern.compile("(?i)\\d+|0x[0-9a-f]*|(\\d+\\.){0,3}0\\d+(\\.\\d+){0,3}|\\[[0:]+:ffff:.*");

    private final String ownHost;

    public LongUrlValidator(ShortenerProperties properties) {
        this.ownHost = properties.baseUrl().getHost();
    }

    public String validate(String longUrl) {
        URI uri;
        try {
            uri = new URI(NEEDS_ENCODING.matcher(longUrl.strip())
                    .replaceAll(match -> "%%%02X".formatted((int) match.group().charAt(0))));
        } catch (URISyntaxException e) {
            throw ApiException.badRequest("longUrl is not a valid URL");
        }
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
            throw ApiException.badRequest("longUrl must start with http:// or https://");
        }
        if (uri.getHost() == null || DISGUISED_IP.matcher(uri.getHost()).matches()) {
            throw ApiException.badRequest("longUrl must contain a valid host");
        }
        if (uri.getHost().equalsIgnoreCase(ownHost)) {
            throw ApiException.badRequest("longUrl must not point back to this service");
        }
        String ascii = uri.toASCIIString();
        if (ascii.length() > MAX_LENGTH) {
            throw ApiException.badRequest("longUrl must be at most " + MAX_LENGTH + " characters");
        }
        return ascii;
    }
}
