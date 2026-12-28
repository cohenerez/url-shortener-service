package com.erez.shortener.repository;

import com.erez.shortener.model.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByApiKeyHash(String apiKeyHash);
}
