package com.example.app;

import com.example.app.localaze.Localaze;
import dev.sharpy.localaze.server.LocalazeConfig;
import dev.sharpy.localaze.server.LocalazeFetchOutcome;
import dev.sharpy.localaze.server.LocalazeRuntime;
import dev.sharpy.localaze.spring.LocalazeConfigCustomizer;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Code the README quotes that the examples do not show. ReadmeSnippetsTest runs each. */
final class ReadmeSnippets {

    private ReadmeSnippets() {
    }

    /** Where a service sends an alert; stands in for the service's own. */
    interface Alerts {
        void raise(String message);
    }

    static List<String> why(Localaze localaze) {
        // #region why
        Localaze ru = localaze.forLocale("ru");
        return List.of(
                ru.authSignOut(),           // "Выход"
                ru.authWelcome("Аян"),      // "Добро пожаловать, Аян"
                ru.inboxUnread(1),          // "У вас 1 сообщение"
                ru.inboxUnread(11));        // "У вас 11 сообщений"
        // Neither of these compiles:
        // ru.inboxUnread()             a plural needs its count
        // ru.inboxUnread("eleven")     the count is a number
        // #endregion why
    }

    @Configuration(proxyBeanMethods = false)
    static class Customizer {

        // #region customizer
        @Bean
        LocalazeConfigCustomizer alertWhenAReleaseNoLongerFits(Alerts alerts) {
            // Called besides the starter's own metric and logger, never instead of them.
            return config -> config.onRefresh(status -> {
                if (status.outcome() == LocalazeFetchOutcome.REFUSED_BY_SIGNATURE) {
                    alerts.raise("Localaze " + status.version() + " does not fit this build: " + status.detail());
                }
            });
        }
        // #endregion customizer
    }

    static String withoutSpring(String key, String baseUrl) {
        // #region plain
        LocalazeConfig config = LocalazeConfig.builder(key)    // from the environment, never the source
                .baseUrl(baseUrl)
                .onDiagnostic((message, error) -> System.err.println("Localaze: " + message + " " + error))
                .build();
        try (LocalazeRuntime runtime = LocalazeRuntime.start(Localaze.RELEASE, config)) {
            Localaze localaze = Localaze.of(runtime);
            return localaze.forLocale("az").authSignOut();     // "Cixis"
        }
        // #endregion plain
    }
}
