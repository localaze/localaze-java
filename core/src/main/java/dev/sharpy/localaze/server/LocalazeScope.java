package dev.sharpy.localaze.server;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * One request: the language chosen for it, and the catalogs it has read.
 *
 * <p>Every string a request renders in one language comes from one catalog,
 * even when an update is applied while it is in flight, so a response never
 * mixes two releases. The language is resolved once, the first time something
 * renders, so a database lookup behind it runs at most once per request and
 * only when it is needed.
 *
 * <p>See {@code contract/runtime-contract.md} section 14.2.
 */
public final class LocalazeScope {

    private final LocalazeRuntime runtime;
    private final Supplier<List<String>> preferred;
    private final Map<String, LanguageState> read = new ConcurrentHashMap<>();
    private volatile String language;

    LocalazeScope(LocalazeRuntime runtime, Supplier<List<String>> preferred) {
        this.runtime = runtime;
        this.preferred = preferred;
    }

    /** @return the language this request renders in, resolved on first use */
    public String language() {
        String chosen = language;
        if (chosen == null) {
            synchronized (this) {
                chosen = language;
                if (chosen == null) {
                    chosen = runtime.matchLocale(runtime.preferredFrom(preferred));
                    language = chosen;
                }
            }
        }
        return chosen;
    }

    LocalazeRuntime runtime() {
        return runtime;
    }

    LanguageState state(String language) {
        return read.computeIfAbsent(language, runtime::state);
    }
}
