package com.erez.shortener.gateway.exception;

import io.netty.handler.timeout.ReadTimeoutException;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.support.ServiceUnavailableException;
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
        return unavailable();
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    ProblemDetail circuitBreakerIsOpen() {
        return unavailable();
    }

    @ExceptionHandler(ReadTimeoutException.class)
    ProblemDetail tooSlow() {
        log.warn("A service did not answer in time");
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.GATEWAY_TIMEOUT, "The service took too long to answer, please retry");
    }

    private static ProblemDetail unavailable() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The service is temporarily unavailable, please retry");
    }
}
