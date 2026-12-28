package com.erez.shortener.security;

import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.User;
import com.erez.shortener.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.util.WebUtils;

/**
 * Any controller method with a {@link User} parameter requires a login: an X-API-Key header, or the
 * session cookie that the site uses.
 */
@Component
public class CurrentUserResolver implements HandlerMethodArgumentResolver {

    public static final String SESSION_COOKIE = "session";

    private final UserRepository users;
    private final Clock clock;

    public CurrentUserResolver(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == User.class;
    }

    @Override
    public User resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                NativeWebRequest request, WebDataBinderFactory binderFactory) {
        String apiKey = request.getHeader("X-API-Key");
        if (apiKey != null) {
            return users.findByApiKeyHash(SecretTokens.hash(apiKey)).orElseThrow(ApiException::unauthorized);
        }
        Cookie session = WebUtils.getCookie(request.getNativeRequest(HttpServletRequest.class), SESSION_COOKIE);
        if (session == null) {
            throw ApiException.unauthorized();
        }
        return users.findBySession(SecretTokens.hash(session.getValue()), clock.instant())
                .orElseThrow(ApiException::unauthorized);
    }
}
