package com.erez.shortener.service;

import com.erez.shortener.model.User;
import com.erez.shortener.repository.UserRepository;
import com.erez.shortener.security.ApiKeys;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    public record NewUser(long id, String name, String apiKey) {}

    private final UserRepository users;
    private final SecureRandom random = new SecureRandom();

    public UserService(UserRepository users) {
        this.users = users;
    }

    public NewUser register(String name) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String apiKey = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long id = users.save(new User(name, ApiKeys.hash(apiKey))).getId();
        return new NewUser(id, name, apiKey);
    }
}
