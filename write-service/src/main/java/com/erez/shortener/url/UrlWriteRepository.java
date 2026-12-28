package com.erez.shortener.url;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UrlWriteRepository {

    private final JdbcClient jdbc;

    public UrlWriteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns empty if the code is taken. The unique index decides, so concurrent inserts are safe. */
    public Optional<ShortUrl> insert(String code, String longUrl, long userId, Long counterValue, Instant expiresAt) {
        return jdbc.sql("""
                        INSERT INTO urls (code, long_url, user_id, counter_value, expires_at)
                        VALUES (:code, :longUrl, :userId, :counterValue, :expiresAt)
                        ON CONFLICT (code) DO NOTHING
                        RETURNING\s""" + ShortUrlRow.COLUMNS)
                .param("code", code)
                .param("longUrl", longUrl)
                .param("userId", userId)
                .param("counterValue", counterValue, Types.BIGINT)
                .param("expiresAt", timestamp(expiresAt), Types.TIMESTAMP_WITH_TIMEZONE)
                .query(ShortUrlRow::map)
                .optional();
    }

    public Optional<ShortUrl> updateOwned(String code, long userId, String longUrl, Instant expiresAt) {
        return jdbc.sql("""
                        UPDATE urls SET long_url = :longUrl, expires_at = :expiresAt
                        WHERE code = :code AND user_id = :userId
                        RETURNING\s""" + ShortUrlRow.COLUMNS)
                .param("longUrl", longUrl)
                .param("expiresAt", timestamp(expiresAt), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("code", code)
                .param("userId", userId)
                .query(ShortUrlRow::map)
                .optional();
    }

    /** Returns the id of the deleted URL. */
    public Optional<Long> deleteOwned(String code, long userId) {
        return jdbc.sql("DELETE FROM urls WHERE code = ? AND user_id = ? RETURNING id")
                .params(code, userId)
                .query(Long.class)
                .optional();
    }

    /**
     * Returns the ids of the deleted URLs. SKIP LOCKED lets several instances run the cleanup at once
     * without blocking each other.
     */
    public List<Long> deleteExpiredBefore(Instant cutoff, int limit) {
        return jdbc.sql("""
                        DELETE FROM urls WHERE id IN (
                            SELECT id FROM urls WHERE expires_at < ? ORDER BY expires_at LIMIT ?
                            FOR UPDATE SKIP LOCKED)
                        RETURNING id
                        """)
                .params(timestamp(cutoff), limit)
                .query(Long.class)
                .list();
    }

    public void deleteStatistics(List<Long> urlIds) {
        jdbc.sql("DELETE FROM click_stats WHERE url_id IN (:urlIds)").param("urlIds", urlIds).update();
    }

    public long maxCounterValue() {
        return jdbc.sql("SELECT coalesce(max(counter_value), 0) FROM urls WHERE counter_value IS NOT NULL")
                .query(Long.class)
                .single();
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
