package com.erez.shortener.security;

import com.erez.shortener.model.User;
import com.erez.shortener.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.WebUtils;

/** Tells Spring Security who sent a request, and with which role. Asks the database again for every request. */
@Component
public class AuthenticationInterceptor implements HandlerInterceptor {

    public static final String SESSION_COOKIE = "session";

    private final UserRepository users;
    private final Clock clock;

    public AuthenticationInterceptor(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        findUser(request).ifPresent(user -> context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, authorities(user))));
        SecurityContextHolder.setContext(context);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception exception) {
        SecurityContextHolder.clearContext();
    }

    private Optional<User> findUser(HttpServletRequest request) {
        String apiKey = request.getHeader("X-API-Key");
        if (apiKey != null) {
            return users.findByApiKeyHash(SecretTokens.hash(apiKey));
        }
        Cookie session = WebUtils.getCookie(request, SESSION_COOKIE);
        return session == null
                ? Optional.empty()
                : users.findBySession(SecretTokens.hash(session.getValue()), clock.instant());
    }

    private static List<GrantedAuthority> authorities(User user) {
        return user.isAdmin() ? AuthorityUtils.createAuthorityList("ROLE_ADMIN") : AuthorityUtils.NO_AUTHORITIES;
    }
}
