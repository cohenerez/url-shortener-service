package com.erez.shortener.url;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns counter values into short codes, and defines which codes users may pick.
 *
 * <p>Generated codes are {@code 0} followed by six base62 characters. Aliases may not start with
 * {@code 0}, so the two can never collide.
 */
public final class ShortCodes {

    static final char GENERATED_PREFIX = '0';
    static final int DIGITS = 6;
    /** 62^6, about 56.8 billion codes. */
    static final long CAPACITY = 56_800_235_584L;

    /**
     * Multiplying modulo CAPACITY by a number coprime to it is a one-to-one mapping, so uniqueness is
     * kept while consecutive URLs get dissimilar codes. This hides the ordering from casual visitors;
     * it is not cryptography. Changing this value would make new codes collide with existing ones.
     */
    static final long MULTIPLIER = 100_000_007L;

    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final Pattern ALIAS = Pattern.compile("[A-Za-z1-9_-][A-Za-z0-9_-]{2,31}");
    private static final Set<String> RESERVED = Set.of("api", "actuator", "error", "admin", "login", "health", "static");

    private ShortCodes() {}

    public static String fromCounter(long value) {
        if (value < 0 || value >= CAPACITY) {
            throw new IllegalStateException("Short code space exhausted at counter value " + value);
        }
        // Cannot overflow: CAPACITY * MULTIPLIER is below 2^63.
        long remaining = value * MULTIPLIER % CAPACITY;
        char[] code = new char[DIGITS + 1];
        code[0] = GENERATED_PREFIX;
        for (int i = DIGITS; i > 0; i--) {
            code[i] = ALPHABET.charAt((int) (remaining % 62));
            remaining /= 62;
        }
        return new String(code);
    }

    public static boolean isValidAlias(String alias) {
        return ALIAS.matcher(alias).matches() && !RESERVED.contains(alias.toLowerCase(Locale.ROOT));
    }
}
