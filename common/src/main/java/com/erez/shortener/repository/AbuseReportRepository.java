package com.erez.shortener.repository;

import com.erez.shortener.model.AbuseReport;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface AbuseReportRepository extends JpaRepository<AbuseReport, Long> {

    long countByUrlId(long urlId);

    List<AbuseReport> findByOrderByIdDesc(Limit limit);

    @Transactional
    @Modifying
    @Query("delete from AbuseReport r where r.urlId = :urlId")
    void deleteByUrlId(long urlId);
}
