package com.erez.shortener.repository;

import com.erez.shortener.model.ModerationStatus;
import com.erez.shortener.model.ShortUrl;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
@Repository
public interface UrlWriteRepository extends JpaRepository<ShortUrl, Long> {

    boolean existsByCode(String code);

    Optional<ShortUrl> findByCode(String code);


    default Optional<ShortUrl> insert(ShortUrl url) {
        try {
            return Optional.of(saveAndFlush(url));
        } catch (DuplicateKeyException e) {
            return Optional.empty();
        }
    }

    /** A suspended URL is returned as it is. */
    @Transactional
    default Optional<ShortUrl> updateOwned(String code, long userId, String longUrl, Instant expiresAt,
                                          ModerationStatus status) {
        Optional<ShortUrl> url = findByCodeAndUserId(code, userId);
        url.filter(found -> !found.isSuspended()).ifPresent(found -> found.change(longUrl, expiresAt, status));
        return url;
    }

    /** A suspended URL is returned, but not deleted. */
    @Transactional
    default Optional<ShortUrl> deleteOwned(String code, long userId) {
        Optional<ShortUrl> url = findByCodeAndUserId(code, userId);
        url.filter(found -> !found.isSuspended()).ifPresent(this::delete);
        return url;
    }

    @Transactional
    default Optional<ShortUrl> suspend(String code, Instant now) {
        Optional<ShortUrl> url = findAndLockByCode(code);
        url.ifPresent(found -> found.suspend(now));
        return url;
    }

    @Transactional
    default Optional<ShortUrl> restore(String code, ModerationStatus status) {
        Optional<ShortUrl> url = findAndLockByCode(code);
        url.filter(ShortUrl::isSuspended).ifPresent(found -> found.allow(status));
        return url;
    }

    /** In random order, so that a URL for which Google always fails does not hold up the others. */
    @Query("select u from ShortUrl u where u.status = PENDING order by random()")
    List<ShortUrl> findPending(Limit limit);

    /** Returns the ids of the deleted URLs. */
    @Transactional
    default List<Long> deleteExpiredBefore(Instant cutoff, int limit) {
        List<Long> ids = findByExpiresAtBeforeOrderByExpiresAt(cutoff, Limit.of(limit)).stream()
                .map(ShortUrl::getId)
                .toList();
        if (!ids.isEmpty()) {
            deleteAllByIdInBatch(ids);
        }
        return ids;
    }

    @Transactional
    @Modifying
    @Query("delete from ClickStats s where s.id.urlId in :urlIds")
    void deleteStatistics(List<Long> urlIds);

    @Query("select coalesce(max(u.counterValue), 0L) from ShortUrl u where u.counterValue is not null")
    long maxCounterValue();

    /** Locks the row, so that a simultaneous change or delete waits instead of failing. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ShortUrl> findByCodeAndUserId(String code, long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from ShortUrl u where u.code = :code")
    Optional<ShortUrl> findAndLockByCode(String code);

    /**
     * The timeout of -2 is Hibernate's SKIP LOCKED: several instances can run the cleanup at once
     * without blocking each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    List<ShortUrl> findByExpiresAtBeforeOrderByExpiresAt(Instant cutoff, Limit limit);
}
