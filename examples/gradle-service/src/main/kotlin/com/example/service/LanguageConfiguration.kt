package com.example.service

import dev.sharpy.localaze.spring.LocalazeLocaleSource
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class LanguageConfiguration {

    // #region source
    @Bean
    fun storedLanguage(users: UserRepository) = LocalazeLocaleSource { request ->
        // X-User stands in for authentication: use the signed-in user's id.
        users.language(request.getHeader("X-User"))
    }
    // #endregion source
}
