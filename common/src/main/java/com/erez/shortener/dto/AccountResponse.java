package com.erez.shortener.dto;

import com.erez.shortener.model.User;

/** The email is null for users who registered through the API. */
public record AccountResponse(String name, String email) {

    public static AccountResponse of(User user) {
        return new AccountResponse(user.getName(), user.getEmail());
    }
}
