package com.example.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.app.localaze.Localaze;
import dev.sharpy.localaze.spring.LocalazeLocaleResolver;
import dev.sharpy.localaze.spring.LocalazeLocaleSource;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

/** LZ-117: one language per request, from one chain, shared with Spring MVC. */
@ExtendWith(OutputCaptureExtension.class)
class LanguageTest {

    /** The service's own source: a stored preference, spelt the service's way. */
    @Configuration(proxyBeanMethods = false)
    static class StoredLanguage {

        static final AtomicInteger asked = new AtomicInteger();
        static final Map<String, String> stored = Map.of("aze-user", "AZE", "ru-user", "ru_RU", "de-user", "de");

        @Bean
        LocalazeLocaleSource storedLanguage() {
            return request -> {
                asked.incrementAndGet();
                String user = request.getHeader("X-User");
                if ("boom".equals(user)) throw new IllegalStateException("the user database is down");
                return user == null ? null : stored.get(user);
            };
        }
    }

    /** A service that already chose Spring's locale its own way. */
    @Configuration(proxyBeanMethods = false)
    static class OwnResolver {

        @Bean
        LocaleResolver localeResolver() {
            return new FixedLocaleResolver(Locale.forLanguageTag("ru"));
        }
    }

    @BeforeEach
    void reset() {
        StoredLanguage.asked.set(0);
    }

    private static Running start(String... properties) {
        return Running.start(List.of(SampleApp.class, StoredLanguage.class), List.of(), properties);
    }

    @Test
    void acceptLanguageDecidesWhenNothingElseDoesAndSpringAgrees() {
        try (Running app = start()) {
            assertInstanceOf(LocalazeLocaleResolver.class, app.context.getBean("localeResolver"));
            assertEquals("ru Выход", app.get("/locale", "Accept-Language", "ru-RU,ru;q=0.9"));
            assertEquals("ru Выход", app.get("/locale", "Accept-Language", "de-DE, ru;q=0.5"));
            assertEquals("az Cixis", app.get("/locale", "Accept-Language", "de-DE"), "the source language by default");
            assertEquals("az Cixis", app.get("/locale"));
        }
        try (Running app = start("localaze.default-locale=ru")) {
            assertEquals("ru Выход", app.get("/locale", "Accept-Language", "de-DE"));
        }
    }

    @Test
    void theServicesOwnSourceComesFirstThroughItsAliases() {
        try (Running app = start("localaze.aliases.AZE=az")) {
            assertEquals("az Cixis", app.get("/locale", "X-User", "aze-user", "Accept-Language", "ru"));
            assertEquals("ru Выход", app.get("/locale", "X-User", "ru-user", "Accept-Language", "az"));
        }
    }

    @Test
    void aSourceWithNothingOrNoMatchLetsTheNextDecide() {
        try (Running app = start()) {
            assertEquals("ru Выход", app.get("/locale", "X-User", "de-user", "Accept-Language", "ru"));
            assertEquals("ru Выход", app.get("/locale", "X-User", "nobody", "Accept-Language", "ru"));
        }
    }

    @Test
    void aSourceThatThrowsCostsThePreferenceNotTheResponse(CapturedOutput output) {
        try (Running app = start()) {
            assertEquals("ru Выход", app.get("/locale", "X-User", "boom", "Accept-Language", "ru"));
            assertEquals("ru Выход", app.get("/locale", "X-User", "boom", "Accept-Language", "ru"));
        }
        String reported = "failed, so the next source decides this request's language";
        assertEquals(1, output.getAll().split(reported, -1).length - 1, output.getAll());
        assertTrue(output.getAll().contains("the user database is down"));
    }

    @Test
    void aSourceIsAskedOncePerRequestAndOnlyWhenTextRenders() {
        try (Running app = start()) {
            assertEquals("ok", app.get("/plain", "X-User", "ru-user"));
            assertEquals(0, StoredLanguage.asked.get(), "nothing rendered, so nothing was looked up");
            assertEquals("Выход / У вас 2 сообщения", app.get("/twice", "X-User", "ru-user"));
            assertEquals(1, StoredLanguage.asked.get());
        }
    }

    @Test
    void aQueryParameterAndACookieCountOnlyWhenNamed() {
        try (Running app = start()) {
            assertEquals("az Cixis", app.get("/locale?lang=ru", "Cookie", "lang=ru"));
        }
        try (Running app = start("localaze.request.query-parameter=lang", "localaze.request.cookie=lang")) {
            assertEquals("ru Выход", app.get("/locale?lang=ru"));
            assertEquals("ru Выход", app.get("/locale", "Cookie", "lang=ru"));
            assertEquals("az Cixis", app.get("/locale?lang=az", "Cookie", "lang=ru", "Accept-Language", "ru"),
                    "the query before the cookie, both before Accept-Language");
            assertEquals("ru Выход", app.get("/locale?lang=az", "X-User", "ru-user"), "the service's source first");
        }
    }

    @Test
    void aServiceWithItsOwnResolverKeepsIt() {
        try (Running app = Running.start(List.of(SampleApp.class, StoredLanguage.class, OwnResolver.class), List.of(),
                "localaze.aliases.AZE=az")) {
            assertInstanceOf(FixedLocaleResolver.class, app.context.getBean("localeResolver"));
            assertEquals("ru Выход", app.get("/locale", "Accept-Language", "az"),
                    "its locale is a candidate before Accept-Language");
            assertEquals("ru Cixis", app.get("/locale", "X-User", "aze-user"),
                    "Spring keeps its resolver; the service's Localaze source still comes first");
        }
        try (Running app = start("spring.web.locale=ru", "spring.web.locale-resolver=fixed")) {
            assertFalse(app.context.getBean("localeResolver") instanceof LocalazeLocaleResolver);
            assertEquals("ru Выход", app.get("/locale", "Accept-Language", "az"));
        }
    }

    @Test
    void outsideARequestTheDefaultRendersAndJobsMatchAsRequestsDo(CapturedOutput output) {
        try (Running app = start("localaze.aliases.AZE=az", "localaze.aliases.RUS=ru")) {
            Localaze localaze = app.context.getBean(Localaze.class);
            assertEquals("Cixis", localaze.authSignOut());
            assertEquals("Cixis", localaze.authSignOut());
            assertEquals("Выход", localaze.forLocale("RUS").authSignOut());
            assertEquals("Выход", localaze.forLocale("ru_RU").authSignOut());
            assertEquals("Cixis", localaze.forLocale("AZE").authSignOut());
            assertEquals("az Cixis", app.get("/locale", "X-User", "aze-user", "Accept-Language", "ru"),
                    "a request with the same stored value renders the same language");
        }
        String said = "Text rendered outside a request";
        assertEquals(1, output.getAll().split(said, -1).length - 1, output.getAll());
        assertTrue(output.getAll().contains("forLocale"));
    }

    @Test
    void contentLanguageAndVaryAreOffUnlessAskedFor() {
        try (Running app = start()) {
            HttpResponse<String> response = app.call("/sign-out", "Accept-Language", "ru");
            assertEquals("Выход", response.body());
            assertTrue(response.headers().firstValue("Content-Language").isEmpty());
            assertFalse(response.headers().allValues("Vary").toString().contains("Accept-Language"));
        }
        try (Running app = start("localaze.request.content-language=true")) {
            HttpResponse<String> response = app.call("/sign-out", "Accept-Language", "ru");
            assertEquals("ru", response.headers().firstValue("Content-Language").orElse(null));
            assertTrue(response.headers().allValues("Vary").toString().contains("Accept-Language"));
            assertNull(app.call("/plain").headers().firstValue("Content-Language").orElse(null),
                    "a response that renders nothing is not marked");
        }
    }
}
