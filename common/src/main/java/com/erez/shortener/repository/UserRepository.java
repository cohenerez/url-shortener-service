package com.erez.shortener.repository;

import com.erez.shortener.model.User;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByApiKeyHash(String apiKeyHash);

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("""
            select u from User u, LoginSession s
            where s.userId = u.id and s.tokenHash = :tokenHash and s.expiresAt > :now
            """)
    Optional<User> findBySession(String tokenHash, Instant now);
}
