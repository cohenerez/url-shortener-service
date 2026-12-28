package com.erez.shortener.user;

import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    public record NewUser(long id, String name, String apiKey) {}

    private final JdbcClient jdbc;
    private final SecureRandom random = new SecureRandom();

    public UserService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The key is returned only here; the database keeps just its hash. */
    public NewUser register(String name) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String apiKey = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long id = jdbc.sql("INSERT INTO users (name, api_key_hash) VALUES (?, ?) RETURNING id")
                .params(name, ApiKeys.hash(apiKey))
                .query(Long.class)
                .single();
        return new NewUser(id, name, apiKey);
    }
}
