package com.erez.shortener.url;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UrlReadRepository {

    private static final String SELECT = "SELECT " + ShortUrlRow.COLUMNS + " FROM urls ";

    private final JdbcClient jdbc;

    public UrlReadRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ShortUrl> findByCode(String code) {
        return jdbc.sql(SELECT + "WHERE code = ?").param(code).query(ShortUrlRow::map).optional();
    }

    public Optional<ShortUrl> findOwned(String code, long userId) {
        return jdbc.sql(SELECT + "WHERE code = ? AND user_id = ?")
                .params(code, userId)
                .query(ShortUrlRow::map)
                .optional();
    }

    /** Newest first; pass the last id of a page as {@code beforeId} to get the next one. */
    public List<ShortUrl> listOwned(long userId, long beforeId, int limit) {
        return jdbc.sql(SELECT + "WHERE user_id = ? AND id < ? ORDER BY id DESC LIMIT ?")
                .params(userId, beforeId, limit)
                .query(ShortUrlRow::map)
                .list();
    }
}
