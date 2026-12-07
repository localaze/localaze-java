package dev.sharpy.localaze.spring;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import org.springframework.web.servlet.LocaleResolver;

/**
 * Spring MVC's locale resolver when the service has none of its own: the
 * language Localaze chose for the request, so {@code LocaleContextHolder},
 * validation messages, {@code MessageSource} and templates agree with it.
 *
 * <p>{@link #setLocale} makes the rest of the request render in the language
 * given, as {@code LocaleChangeInterceptor} expects, and also writes it to
 * {@code localaze.request.cookie} when one is named, so later requests keep it.
 */
public final class LocalazeLocaleResolver implements LocaleResolver {

    private final RequestLanguage language;

    LocalazeLocaleResolver(RequestLanguage language) {
        this.language = language;
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        return Locale.forLanguageTag(language.language(request));
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        language.choose(request, response, locale);
    }
}
