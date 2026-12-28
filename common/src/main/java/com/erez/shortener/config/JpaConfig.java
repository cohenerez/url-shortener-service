package com.erez.shortener.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.support.SQLExceptionSubclassTranslator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

@Configuration
public class JpaConfig {

    /**
     * Makes Spring, not Hibernate, classify database errors. Hibernate does not tell duplicate keys
     * from other violations on PostgreSQL, or recognize that the database is shutting down.
     */
    @Bean
    static BeanPostProcessor preciseDatabaseErrors() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof HibernateJpaVendorAdapter adapter) {
                    adapter.getJpaDialect().setJdbcExceptionTranslator(new SQLExceptionSubclassTranslator());
                }
                return bean;
            }
        };
    }
}
