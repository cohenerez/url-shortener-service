package com.erez.shortener.model;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;

@Embeddable
public record ClickKey(long urlId, LocalDate day, String referrer) implements Serializable {}
