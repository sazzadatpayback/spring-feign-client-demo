package com.lynas.feignclientdemo;

import feign.Logger;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.support.BasicAuthenticationInterceptor;

@Configuration
public class FeignClientConfiguration {

    /*@Bean
    public BasicAuthenticationInterceptor basicAuthenticationInterceptor() {
        return new BasicAuthenticationInterceptor("user", "password");
    }*/

    @Bean
    public RequestInterceptor customTokenRequestInterceptor() {
        return template -> {
            template.header("Authorization", "Basic dXNlcjpwYXNzd29yZA==");
        };
    }

    @Bean
    Logger.Level feignLoggerLevel() {
        return Logger.Level.FULL;
    }
}
