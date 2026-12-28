package com.erez.shortener.url;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.web.ApiException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class LongUrlValidator {

    static final int MAX_LENGTH = 2048;

    /** Characters that browsers accept as they are, but that {@link URI} requires to be encoded. */
    private static final Pattern NEEDS_ENCODING = Pattern.compile("[ \"<>\\\\^`{|}]");

    private final String ownHost;

    public LongUrlValidator(ShortenerProperties properties) {
        this.ownHost = properties.baseUrl().getHost();
    }

    /** Checks the URL and returns it in ASCII form, which is safe to put in a Location header. */
    public String validate(String longUrl) {
        URI uri;
        try {
            uri = new URI(NEEDS_ENCODING.matcher(longUrl.strip())
                    .replaceAll(match -> "%%%02X".formatted((int) match.group().charAt(0))));
        } catch (URISyntaxException e) {
            throw ApiException.badRequest("longUrl is not a valid URL");
        }
        // Only web links: javascript:, data: and file: URLs would make the redirect an attack vector.
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
            throw ApiException.badRequest("longUrl must start with http:// or https://");
        }
        if (uri.getHost() == null) {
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
