package dev.sharpy.localaze.spring;

import jakarta.servlet.http.HttpServletRequest;

/**
 * One of the service's own places a person's language is kept, such as a
 * column in its user table. Declare it as a bean; several are asked in their
 * {@link org.springframework.core.annotation.Order @Order}.
 *
 * <pre>{@code
 * @Bean
 * LocalazeLocaleSource storedLanguage(UserRepository users) {
 *     return request -> request.getUserPrincipal() == null ? null
 *             : users.languageOf(request.getUserPrincipal().getName());
 * }
 * }</pre>
 *
 * <p>The value may be spelt the service's own way, such as {@code AZE} or
 * {@code ru_RU}: it is matched through {@code localaze.aliases} and then as a
 * language tag. A value nothing matches, or null, lets the next source decide.
 * A source that throws is reported and skipped, so a database outage costs the
 * preference and not the response.
 *
 * <p>Each source is asked at most once per request, and only when something in
 * that request renders text, so a lookup costs nothing on a request that
 * renders none.
 */
@FunctionalInterface
public interface LocalazeLocaleSource {

    /**
     * @param request the request being served
     * @return a language or a stored value naming one, or null to let the next source decide
     */
    String locale(HttpServletRequest request);
}
