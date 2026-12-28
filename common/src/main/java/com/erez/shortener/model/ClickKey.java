package com.erez.shortener.model;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;

/** What clicks are counted by; the primary key of {@link ClickStats}. */
@Embeddable
public record ClickKey(long urlId, LocalDate day, String referrer) implements Serializable {}
