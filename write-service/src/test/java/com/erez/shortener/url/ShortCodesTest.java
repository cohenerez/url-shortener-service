package com.erez.shortener.url;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShortCodesTest {

    @Test
    void mappingIsOneToOne() {
        assertThat(BigInteger.valueOf(62).pow(ShortCodes.DIGITS).longValueExact()).isEqualTo(ShortCodes.CAPACITY);
        assertThat(BigInteger.valueOf(ShortCodes.MULTIPLIER).gcd(BigInteger.valueOf(ShortCodes.CAPACITY)))
                .isEqualTo(BigInteger.ONE);
        // Throws if the largest product would overflow a long.
        Math.multiplyExact(ShortCodes.CAPACITY - 1, ShortCodes.MULTIPLIER);
    }

    @Test
    void codesAreDistinctAndWellFormed() {
        Set<String> codes = new HashSet<>();
        for (long value = 0; value < 200_000; value++) {
            codes.add(ShortCodes.fromCounter(value));
            codes.add(ShortCodes.fromCounter(ShortCodes.CAPACITY - 1 - value));
        }
        assertThat(codes).hasSize(400_000).allMatch(code -> code.matches("0[0-9A-Za-z]{6}"));
    }

    @Test
    void refusesValuesBeyondCapacity() {
        assertThatThrownBy(() -> ShortCodes.fromCounter(ShortCodes.CAPACITY)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aliasesCannotLookLikeGeneratedCodes() {
        assertThat(ShortCodes.isValidAlias(ShortCodes.fromCounter(42))).isFalse();
        assertThat(ShortCodes.isValidAlias("my-link_1")).isTrue();
        assertThat(ShortCodes.isValidAlias("ab")).isFalse();
        assertThat(ShortCodes.isValidAlias("a".repeat(33))).isFalse();
        assertThat(ShortCodes.isValidAlias("Api")).isFalse();
    }
}
