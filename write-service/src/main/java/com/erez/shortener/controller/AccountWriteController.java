package com.erez.shortener.controller;

import com.erez.shortener.dto.AccountResponse;
import com.erez.shortener.model.User;
import com.erez.shortener.service.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccountWriteController {

    /** currentPassword is needed only when the email changes. */
    public record UpdateRequest(
            @NotBlank
            @Size(max = 100)
            @Pattern(regexp = "\\P{Cntrl}*", message = "must not contain control characters")
            String name,
            @NotBlank
            @Email
            @Size(max = 254)
            @Pattern(regexp = "\\P{Cntrl}*", message = "must not contain control characters")
            String email,
            String currentPassword) {}

    private final AccountService accounts;

    public AccountWriteController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PutMapping("/api/v1/account")
    public AccountResponse update(User user, @Valid @RequestBody UpdateRequest request) {
        return AccountResponse.of(
                accounts.updateProfile(user, request.name(), request.email(), request.currentPassword()));
    }
}
