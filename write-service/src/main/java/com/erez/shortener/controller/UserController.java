package com.erez.shortener.controller;

import com.erez.shortener.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    public record RegisterRequest(
            @NotBlank
            @Size(max = 100)
            @Pattern(regexp = "\\P{Cntrl}*", message = "must not contain control characters")
            String name) {}

    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserService.NewUser register(@Valid @RequestBody RegisterRequest request) {
        return users.register(request.name());
    }
}
