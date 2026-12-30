package com.erez.shortener.controller;

import com.erez.shortener.service.ModerationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@ResponseStatus(HttpStatus.NO_CONTENT)
public class AdminWriteController {

    private final ModerationService moderation;

    public AdminWriteController(ModerationService moderation) {
        this.moderation = moderation;
    }

    @PutMapping("/urls/{code}/suspension")
    public void suspend(@PathVariable String code) {
        moderation.suspend(code);
    }

    @DeleteMapping("/urls/{code}/suspension")
    public void restore(@PathVariable String code) {
        moderation.restore(code);
    }

    @DeleteMapping("/urls/{code}/reports")
    public void dismissReports(@PathVariable String code) {
        moderation.dismissReports(code);
    }

    @PutMapping("/blocked-domains/{domain}")
    public void block(@PathVariable String domain) {
        moderation.block(domain);
    }

    @DeleteMapping("/blocked-domains/{domain}")
    public void unblock(@PathVariable String domain) {
        moderation.unblock(domain);
    }
}
