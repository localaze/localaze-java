package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeDiagnostic;
import dev.sharpy.localaze.server.LocalazeLocaleContext;
import dev.sharpy.localaze.server.LocalazeLocales;
import dev.sharpy.localaze.server.LocalazeRuntime;
import dev.sharpy.localaze.server.LocalazeScope;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;

/**
 * One language per request, chosen once, the first time the request renders,
 * and shared by Localaze and Spring MVC. Sources, highest first:
 *
 * <ol>
 *   <li>the service's {@link LocalazeLocaleSource}s, in their order;</li>
 *   <li>the service's own {@code LocaleResolver}, when it has one;</li>
 *   <li>{@code localaze.request.query-parameter}, then {@code localaze.request.cookie}, when named;</li>
 *   <li>{@code Accept-Language};</li>
 *   <li>{@code localaze.default-locale}, else the release's source language.</li>
 * </ol>
 *
 * <p>Every candidate is matched through the aliases and then as a tag, and the
 * first that matches a language the release carries decides, so a later
 * source is never asked needlessly. A language named in code with
 * {@code forLocale} comes before all of these.
 */
final class RequestLanguage implements LocalazeLocaleContext {

    static final String SCOPE = RequestLanguage.class.getName() + ".scope";

    private final ObjectProvider<LocalazeRuntime> runtimes;
    private final ObjectProvider<LocalazeLocaleSource> sourceBeans;
    private final BeanFactory beanFactory;
    private final LocalazeProperties.Request settings;
    private final LocalazeDiagnostic diagnostic;

    private volatile LocalazeRuntime runtime;
    private volatile List<LocalazeLocaleSource> sources;
    private volatile boolean theirsLooked;
    private volatile LocaleResolver theirs;

    RequestLanguage(ObjectProvider<LocalazeRuntime> runtimes, ObjectProvider<LocalazeLocaleSource> sourceBeans,
            BeanFactory beanFactory, LocalazeProperties.Request settings, LocalazeDiagnostic diagnostic) {
        this.runtimes = runtimes;
        this.sourceBeans = sourceBeans;
        this.beanFactory = beanFactory;
        this.settings = settings;
        this.diagnostic = diagnostic;
    }

    /** Called on every render: the current request's scope, made on first use, or null outside a request. */
    @Override
    public LocalazeScope current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) return null;
        return scope(servlet.getRequest(), servlet.getResponse());
    }

    /** The request's language, which Spring MVC's locale resolver returns when it is Localaze's. */
    String language(HttpServletRequest request) {
        LocalazeScope scope = scope(request, currentResponse());
        if (scope != null) return scope.language();
        LocalazeRuntime known = runtime();
        return known != null ? known.defaultLocale() : "und";
    }

    /** {@code LocaleResolver.setLocale}: this request renders in {@code locale}, and so does the next when a cookie is named. */
    void choose(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        LocalazeRuntime known = runtime();
        if (known == null) return;
        String tag = locale == null ? null : locale.toLanguageTag();
        HttpServletResponse target = response != null ? response : currentResponse();
        request.setAttribute(SCOPE, known.newScope(() -> preferred(known, request, target, tag)));
        String cookie = settings.getCookie();
        if (target != null && hasText(cookie)) {
            Cookie chosen = new Cookie(cookie, tag == null ? "" : tag);
            chosen.setPath("/");
            chosen.setAttribute("SameSite", "Lax");
            if (tag == null) chosen.setMaxAge(0);
            target.addCookie(chosen);
        }
    }

    private LocalazeScope scope(HttpServletRequest request, HttpServletResponse response) {
        try {
            if (request.getAttribute(SCOPE) instanceof LocalazeScope scope) return scope;
            LocalazeRuntime known = runtime();
            if (known == null) return null;
            LocalazeScope scope = known.newScope(() -> preferred(known, request, response, null));
            request.setAttribute(SCOPE, scope);
            return scope;
        } catch (IllegalStateException finished) {
            // A request that has completed: whatever renders now is outside it.
            return null;
        }
    }

    private List<String> preferred(LocalazeRuntime known, HttpServletRequest request, HttpServletResponse response,
            String explicit) {
        String chosen = explicit != null ? known.findLocale(explicit) : null;
        if (chosen == null) chosen = choose(known, request);
        String language = chosen != null ? chosen : known.defaultLocale();
        if (settings.isContentLanguage() && response != null && !response.isCommitted()) {
            response.setHeader("Content-Language", language);
            response.addHeader("Vary", "Accept-Language");
        }
        return List.of(language);
    }

    private String choose(LocalazeRuntime known, HttpServletRequest request) {
        for (LocalazeLocaleSource source : sources()) {
            String found = known.findLocale(ask(source, request));
            if (found != null) return found;
        }
        LocaleResolver resolver = theirs();
        if (resolver != null) {
            String found = known.findLocale(theirLocale(resolver, request));
            if (found != null) return found;
        }
        if (hasText(settings.getQueryParameter())) {
            String found = known.findLocale(query(request, settings.getQueryParameter().trim()));
            if (found != null) return found;
        }
        if (hasText(settings.getCookie())) {
            String found = known.findLocale(cookie(request, settings.getCookie().trim()));
            if (found != null) return found;
        }
        for (String tag : LocalazeLocales.acceptLanguage(acceptLanguage(request))) {
            String found = known.findLocale(tag);
            if (found != null) return found;
        }
        return null;
    }

    private String ask(LocalazeLocaleSource source, HttpServletRequest request) {
        try {
            return source.locale(request);
        } catch (Exception failed) {
            diagnostic.report("The language source " + source.getClass().getName()
                    + " failed, so the next source decides this request's language", failed.toString());
            return null;
        }
    }

    private String theirLocale(LocaleResolver resolver, HttpServletRequest request) {
        try {
            Locale locale = resolver.resolveLocale(request);
            return locale == null ? null : locale.toLanguageTag();
        } catch (RuntimeException failed) {
            diagnostic.report("The service's locale resolver failed, so the next source decides this request's language",
                    failed.toString());
            return null;
        }
    }

    private static String query(HttpServletRequest request, String name) {
        String query = request.getQueryString();
        if (query == null) return null;
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            if (name.equals(decode(equals < 0 ? pair : pair.substring(0, equals)))) {
                return equals < 0 ? null : decode(pair.substring(equals + 1));
            }
        }
        return null;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static String cookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }

    private static String acceptLanguage(HttpServletRequest request) {
        Enumeration<String> headers = request.getHeaders("Accept-Language");
        if (headers == null) return null;
        List<String> values = Collections.list(headers);
        return values.isEmpty() ? null : String.join(",", values);
    }

    private static HttpServletResponse currentResponse() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servlet
                ? servlet.getResponse()
                : null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private LocalazeRuntime runtime() {
        LocalazeRuntime known = runtime;
        if (known == null) {
            known = runtimes.getIfAvailable();
            runtime = known;
        }
        return known;
    }

    private List<LocalazeLocaleSource> sources() {
        List<LocalazeLocaleSource> known = sources;
        if (known == null) {
            known = sourceBeans.orderedStream().toList();
            sources = known;
        }
        return known;
    }

    /** The service's own resolver, when Spring MVC's is not Localaze's. */
    private LocaleResolver theirs() {
        if (!theirsLooked) {
            LocaleResolver found = null;
            try {
                if (beanFactory.containsBean(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
                        && beanFactory.getBean(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME) instanceof LocaleResolver resolver
                        && !(resolver instanceof LocalazeLocaleResolver)) {
                    found = resolver;
                }
            } catch (RuntimeException failed) {
                diagnostic.report("The service's locale resolver could not be found", failed.toString());
            }
            theirs = found;
            theirsLooked = true;
        }
        return theirs;
    }
}
