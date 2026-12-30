package com.erez.shortener.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "urls")
public class ShortUrl {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 2048)
    private String longUrl;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @Column(updatable = false)
    private Long counterValue;

    @Generated
    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ModerationStatus status;

    private Instant suspendedAt;

    @Version
    private long version;

    protected ShortUrl() {} // For JPA.

    public ShortUrl(String code, String longUrl, Long userId, Long counterValue, Instant expiresAt,
                    ModerationStatus status) {
        this.code = code;
        this.longUrl = longUrl;
        this.userId = userId;
        this.counterValue = counterValue;
        this.expiresAt = expiresAt;
        this.status = status;
    }

    public void change(String longUrl, Instant expiresAt, ModerationStatus status) {
        this.longUrl = longUrl;
        this.expiresAt = expiresAt;
        allow(status);
    }

    public void suspend(Instant now) {
        if (!isSuspended()) {
            status = ModerationStatus.SUSPENDED;
            suspendedAt = now;
        }
    }

    /** ACTIVE or PENDING, as the website check says. */
    public void allow(ModerationStatus status) {
        this.status = status;
        suspendedAt = null;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public ModerationStatus getStatus() {
        return status;
    }

    public boolean isSuspended() {
        return status == ModerationStatus.SUSPENDED;
    }

    public long getVersion() {
        return version;
    }
}
