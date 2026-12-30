package com.erez.shortener.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erez.shortener.model.User;
import com.erez.shortener.repository.UserRepository;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;

class AuthenticationInterceptorTest {

    private final UserRepository users = mock();
    private final AuthenticationInterceptor interceptor = new AuthenticationInterceptor(users, Clock.systemUTC());

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theNextRequestOnTheSameThreadDoesNotInheritTheLogin() {
        User admin = mock();
        when(admin.isAdmin()).thenReturn(true);
        when(users.findByApiKeyHash(any())).thenReturn(Optional.of(admin));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-API-Key", "admin-key");

        interceptor.preHandle(request, null, null);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isSameAs(admin);
        interceptor.preHandle(new MockHttpServletRequest(), null, null);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        interceptor.preHandle(request, null, null);
        interceptor.afterCompletion(request, null, null, null);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
