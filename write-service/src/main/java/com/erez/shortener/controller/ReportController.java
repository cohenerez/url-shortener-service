package com.erez.shortener.controller;

import com.erez.shortener.model.AbuseReport;
import com.erez.shortener.service.ModerationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Open to everyone, without a login. */
@RestController
public class ReportController {

    public record ReportRequest(
            @NotNull
            @Pattern(regexp = "[A-Za-z0-9_-]{3,32}", message = "must be the ending of a short link")
            String code,
            @NotNull AbuseReport.Reason reason,
            @Size(max = 500)
            @Pattern(regexp = "[\\P{Cntrl}\\s]*", message = "must not contain control characters")
            String details) {}

    private final ModerationService moderation;

    public ReportController(ModerationService moderation) {
        this.moderation = moderation;
    }

    @PostMapping("/api/v1/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@Valid @RequestBody ReportRequest request) {
        moderation.report(request.code(), request.reason(), request.details());
    }
}
