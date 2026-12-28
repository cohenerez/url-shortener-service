package com.erez.shortener.analytics;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ClickStatsRepository {

    public record DayClicks(LocalDate day, long clicks) {}

    public record ReferrerClicks(String referrer, long clicks) {}

    private final JdbcTemplate jdbcTemplate;
    private final JdbcClient jdbc;

    public ClickStatsRepository(JdbcTemplate jdbcTemplate, JdbcClient jdbc) {
        this.jdbcTemplate = jdbcTemplate;
        this.jdbc = jdbc;
    }

    /** All or nothing, so a failed batch can be retried without counting clicks twice. */
    @Transactional
    public void add(List<Map.Entry<ClickRecorder.Key, Long>> batch) {
        // The SELECT skips URLs that were deleted since the click.
        jdbcTemplate.batchUpdate("""
                INSERT INTO click_stats (url_id, day, referrer, clicks)
                SELECT id, ?, ?, ? FROM urls WHERE id = ?
                ON CONFLICT (url_id, day, referrer)
                DO UPDATE SET clicks = click_stats.clicks + excluded.clicks
                """, batch, batch.size(), (statement, entry) -> {
            statement.setDate(1, Date.valueOf(entry.getKey().day()));
            statement.setString(2, entry.getKey().referrer());
            statement.setLong(3, entry.getValue());
            statement.setLong(4, entry.getKey().urlId());
        });
    }

    public List<DayClicks> byDay(long urlId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                        SELECT day, sum(clicks)::bigint AS clicks FROM click_stats
                        WHERE url_id = ? AND day BETWEEN ? AND ? GROUP BY day ORDER BY day
                        """)
                .params(urlId, from, to)
                .query(DayClicks.class)
                .list();
    }

    public List<ReferrerClicks> topReferrers(long urlId, LocalDate from, LocalDate to, int limit) {
        return jdbc.sql("""
                        SELECT referrer, sum(clicks)::bigint AS clicks FROM click_stats
                        WHERE url_id = ? AND day BETWEEN ? AND ?
                        GROUP BY referrer ORDER BY clicks DESC, referrer LIMIT ?
                        """)
                .params(urlId, from, to, limit)
                .query(ReferrerClicks.class)
                .list();
    }
}
