package com.example.service;

import dev.sharpy.localaze.spring.LocalazeLocaleSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class LanguageConfiguration {

    // #region source
    @Bean
    LocalazeLocaleSource storedLanguage(UserRepository users) {
        // X-User stands in for authentication: use the signed-in user's id.
        return request -> users.language(request.getHeader("X-User"));
    }
    // #endregion source
}
