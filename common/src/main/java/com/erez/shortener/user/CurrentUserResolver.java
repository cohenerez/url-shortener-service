package com.erez.shortener.user;

import com.erez.shortener.web.ApiException;
import org.springframework.core.MethodParameter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Any controller method with a {@link User} parameter requires a valid X-API-Key header. */
@Component
public class CurrentUserResolver implements HandlerMethodArgumentResolver {

    private final JdbcClient jdbc;

    public CurrentUserResolver(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == User.class;
    }

    @Override
    public User resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                NativeWebRequest request, WebDataBinderFactory binderFactory) {
        String apiKey = request.getHeader("X-API-Key");
        if (apiKey == null || apiKey.isBlank()) {
            throw ApiException.unauthorized();
        }
        return jdbc.sql("SELECT id, name FROM users WHERE api_key_hash = ?")
                .param(ApiKeys.hash(apiKey))
                .query(User.class)
                .optional()
                .orElseThrow(ApiException::unauthorized);
    }
}
