package com.erez.shortener.dto;

import com.erez.shortener.model.User;

public record AccountResponse(String name, String email, boolean admin) {

    public static AccountResponse of(User user) {
        return new AccountResponse(user.getName(), user.getEmail(), user.isAdmin());
    }
}
