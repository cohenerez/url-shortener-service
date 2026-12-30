package com.erez.shortener.config;

import com.erez.shortener.security.AuthenticationInterceptor;
import com.erez.shortener.security.CurrentUserResolver;
import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CommonConfig implements WebMvcConfigurer {

    private final CurrentUserResolver currentUserResolver;
    private final AuthenticationInterceptor authenticationInterceptor;

    public CommonConfig(CurrentUserResolver currentUserResolver,
                        AuthenticationInterceptor authenticationInterceptor) {
        this.currentUserResolver = currentUserResolver;
        this.authenticationInterceptor = authenticationInterceptor;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(currentUserResolver);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authenticationInterceptor).addPathPatterns("/api/**");
    }

    @Bean
    static Clock clock() {
        return Clock.systemUTC();
    }
}
