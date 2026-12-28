package com.erez.shortener.repository;

import com.erez.shortener.dto.DayClicks;
import com.erez.shortener.dto.ReferrerClicks;
import com.erez.shortener.model.ClickKey;
import com.erez.shortener.model.ClickStats;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface ClickStatsRepository extends JpaRepository<ClickStats, ClickKey> {

    @Transactional
    default void add(List<Map.Entry<ClickKey, Long>> batch) {
        addAll(batch.stream().map(entry -> entry.getKey().urlId()).toArray(Long[]::new),
                batch.stream().map(entry -> entry.getKey().day()).toArray(LocalDate[]::new),
                batch.stream().map(entry -> entry.getKey().referrer()).toArray(String[]::new),
                batch.stream().map(Map.Entry::getValue).toArray(Long[]::new));
    }


    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO click_stats (url_id, day, referrer, clicks)
            SELECT click.url_id, click.day, click.referrer, click.clicks
            FROM unnest(cast(:urlIds AS bigint[]), cast(:days AS date[]),
                        cast(:referrers AS varchar[]), cast(:clicks AS bigint[]))
                 AS click (url_id, day, referrer, clicks)
            JOIN urls ON urls.id = click.url_id
            ORDER BY click.url_id, click.day, click.referrer
            ON CONFLICT (url_id, day, referrer)
            DO UPDATE SET clicks = click_stats.clicks + excluded.clicks
            """)
    void addAll(Long[] urlIds, LocalDate[] days, String[] referrers, Long[] clicks);

    @Query("""
            select new com.erez.shortener.dto.DayClicks(s.id.day, sum(s.clicks))
            from ClickStats s
            where s.id.urlId = :urlId and s.id.day between :from and :to
            group by s.id.day
            order by s.id.day
            """)
    List<DayClicks> byDay(long urlId, LocalDate from, LocalDate to);

    @Query("""
            select new com.erez.shortener.dto.ReferrerClicks(s.id.referrer, sum(s.clicks))
            from ClickStats s
            where s.id.urlId = :urlId and s.id.day between :from and :to
            group by s.id.referrer
            order by sum(s.clicks) desc, s.id.referrer
            """)
    List<ReferrerClicks> topReferrers(long urlId, LocalDate from, LocalDate to, Limit limit);
}
