package com.erez.shortener.repository;

import com.erez.shortener.model.LoginSession;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface SessionRepository extends JpaRepository<LoginSession, String> {


    @Transactional
    @Modifying
    @Query("delete from LoginSession s where s.expiresAt <= :now")
    int deleteExpired(Instant now);
}
