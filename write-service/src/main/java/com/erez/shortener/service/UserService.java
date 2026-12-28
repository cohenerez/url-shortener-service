package com.erez.shortener.service;

import com.erez.shortener.model.User;
import com.erez.shortener.repository.UserRepository;
import com.erez.shortener.security.SecretTokens;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    public record NewUser(long id, String name, String apiKey) {}

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    public NewUser register(String name) {
        String apiKey = SecretTokens.create();
        long id = users.save(new User(name, SecretTokens.hash(apiKey))).getId();
        return new NewUser(id, name, apiKey);
    }
}
