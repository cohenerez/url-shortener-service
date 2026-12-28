package com.erez.shortener.controller;

import com.erez.shortener.dto.AccountResponse;
import com.erez.shortener.model.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccountReadController {

    @GetMapping("/api/v1/account")
    public AccountResponse account(User user) {
        return AccountResponse.of(user);
    }
}
