package dev.sharpy.localaze.server;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * What generated code renders through. Not for services to call: the
 * generated {@code Localaze} class wraps one of these, and its typed accessors
 * are the API. A key passed here as a string is exactly what code generation
 * exists to prevent.
 *
 * <p>The generated class composes this rather than extending it, so no method
 * here can collide with an accessor a key would generate.
 */
public final class LocalazeMessages {

    private final LocalazeRuntime runtime;
    private final String language;
    private final ConcurrentHashMap<String, Object> fixed;

    private LocalazeMessages(LocalazeRuntime runtime, String language, ConcurrentHashMap<String, Object> fixed) {
        this.runtime = runtime;
        this.language = language;
        this.fixed = fixed;
    }

    /**
     * Messages that render in the current request's language, or the default
     * language outside a request.
     *
     * @param runtime the runtime
     * @return the messages
     */
    public static LocalazeMessages of(LocalazeRuntime runtime) {
        return new LocalazeMessages(runtime, null, new ConcurrentHashMap<>());
    }

    /** @return the runtime, for its update machinery and status */
    public LocalazeRuntime runtime() {
        return runtime;
    }

    /** @return the language these messages render in now */
    public String language() {
        if (language != null) return language;
        LocalazeScope scope = runtime.currentScope();
        return scope != null ? scope.language() : runtime.defaultLocale();
    }

    /**
     * The generated type fixed to one language and sharing this runtime. Built
     * once per language, so a call costs a lookup.
     *
     * @param locale a tag, a stored value or an alias, matched as the runtime matches
     * @param wrap the generated type's constructor
     * @param <T> the generated type
     * @return messages that always render in the matched language
     */
    @SuppressWarnings("unchecked")
    public <T> T forLocale(String locale, Function<LocalazeMessages, T> wrap) {
        String matched = runtime.matchLocale(locale);
        return (T) fixed.computeIfAbsent(matched, chosen -> wrap.apply(new LocalazeMessages(runtime, chosen, fixed)));
    }

    /**
     * @param key the message key
     * @param namesAndValues alternating parameter names and values
     * @return the text; the key itself only if the generated code and its catalogs disagree
     */
    public String render(String key, Object... namesAndValues) {
        return render(key, null, namesAndValues);
    }

    /**
     * @param key the message key
     * @param selector the plural selector's value
     * @param namesAndValues alternating parameter names and values
     * @return the text
     */
    public String select(String key, Number selector, Object... namesAndValues) {
        return render(key, selector, namesAndValues);
    }

    private String render(String key, Number selector, Object[] namesAndValues) {
        try {
            LocalazeScope scope = runtime.currentScope();
            if (language == null && scope == null) runtime.renderedOutsideRequest();
            String chosen = language != null ? language : scope != null ? scope.language() : runtime.defaultLocale();
            LanguageState state = scope != null ? scope.state(chosen) : runtime.state(chosen);
            return runtime.render(state, chosen, key, namesAndValues, selector);
        } catch (RuntimeException failed) {
            runtime.report("Rendering \"" + key + "\" failed", failed.toString());
            return key;
        }
    }

    @Override
    public String toString() {
        return "LocalazeMessages(" + (language != null ? language : "per request") + ")";
    }
}
