package com.erez.shortener.repository;

import com.erez.shortener.model.ShortUrl;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UrlReadRepository extends JpaRepository<ShortUrl, Long> {

    Optional<ShortUrl> findByCode(String code);

    Optional<ShortUrl> findByCodeAndUserId(String code, long userId);

    List<ShortUrl> findByUserIdAndIdLessThanOrderByIdDesc(long userId, long beforeId, Limit limit);

    List<ShortUrl> findBySuspendedAtNotNullOrderBySuspendedAtDesc(Limit limit);
}
