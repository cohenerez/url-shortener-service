package com.erez.shortener.gateway.exception;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class UnreachableServiceHandler {

    private static final Logger log = LoggerFactory.getLogger(UnreachableServiceHandler.class);

    @ExceptionHandler(IOException.class)
    ProblemDetail unreachable(IOException e) {
        log.warn("Cannot reach a service: {}", e.toString());
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The service is temporarily unavailable, please retry");
    }
}
