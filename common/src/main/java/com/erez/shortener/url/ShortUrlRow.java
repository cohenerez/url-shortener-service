package com.erez.shortener.url;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

/** Reads a {@link ShortUrl} from any query that returns {@link #COLUMNS}. */
public final class ShortUrlRow {

    public static final String COLUMNS = "id, code, long_url, created_at, expires_at";

    private ShortUrlRow() {}

    public static ShortUrl map(ResultSet rs, int row) throws SQLException {
        OffsetDateTime expiresAt = rs.getObject("expires_at", OffsetDateTime.class);
        return new ShortUrl(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("long_url"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                expiresAt == null ? null : expiresAt.toInstant());
    }
}
