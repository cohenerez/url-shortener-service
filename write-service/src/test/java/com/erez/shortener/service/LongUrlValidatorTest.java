package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erez.shortener.config.ShortenerProperties;
import com.erez.shortener.exception.ApiException;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LongUrlValidatorTest {

    private final LongUrlValidator validator =
            new LongUrlValidator(new ShortenerProperties(URI.create("https://sho.rt"), null, null));

    @ParameterizedTest
    @CsvSource(delimiter = ' ', value = {
            "https://example.com https://example.com",
            "HTTP://example.com:8080/a?b=c#d HTTP://example.com:8080/a?b=c#d",
            "https://example.com/a%20b https://example.com/a%20b",
            "https://example.com/css?family=Open+Sans|Roboto https://example.com/css?family=Open+Sans%7CRoboto",
            "https://example.com/?q={x} https://example.com/?q=%7Bx%7D",
            "https://example.com/café https://example.com/caf%C3%A9",
            "http://192.168.0.1/ http://192.168.0.1/",
            "https://007.0x0.example/ https://007.0x0.example/",
            "http://[::1]/ http://[::1]/"
    })
    void acceptsWebUrls(String input, String stored) {
        assertThat(validator.validate(input)).isEqualTo(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not a url", "example.com", "https://", "https:///path", "https://exa mple.com",
            "javascript:alert(1)", "data:text/html,hi", "file:///etc/passwd", "ftp://example.com",
            "https://sho.rt/abc", "http://SHO.RT:80/abc",
            "http://192.0.2.01/", "http://3221225985/", "http://0xC0000201/",
            "http://[::ffff:192.0.2.1]/", "http://[0:0:0:0:0:FFFF:c000:201]/",
            "https://example.com/\r\nSet-Cookie: a=b", "https://example.com/\0"
    })
    void rejectsEverythingElse(String input) {
        assertThatThrownBy(() -> validator.validate(input)).isInstanceOf(ApiException.class);
    }

    @Test
    void limitsTheEncodedLength() {
        String base = "https://example.com/";
        String longest = base + "a".repeat(LongUrlValidator.MAX_LENGTH - base.length());
        assertThat(validator.validate(longest)).isEqualTo(longest);
        assertThatThrownBy(() -> validator.validate(longest + "a")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> validator.validate(base + "é".repeat(1000))).isInstanceOf(ApiException.class);
    }
}
