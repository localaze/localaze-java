package dev.sharpy.localaze.server;

import java.util.List;
import java.util.Map;

/**
 * What a language renders from at start-up: the compiled-in copy, the bundled
 * asset, and a cached catalog when there is a cache. No request is made.
 *
 * <p>See {@code contract/runtime-contract.md} section 7.
 */
final class CatalogLoader {

    private final LocalazeRelease release;
    private final LocalazeConfig config;
    private final LocalazeStorage storage;
    private final boolean caching;
    private final Diagnostics diagnostics;

    CatalogLoader(LocalazeRelease release, LocalazeConfig config, LocalazeStorage storage, boolean caching,
            Diagnostics diagnostics) {
        this.release = release;
        this.config = config;
        this.storage = storage;
        this.caching = caching;
        this.diagnostics = diagnostics;
    }

    LanguageState load(String language) {
        Catalog compiledIn = compiledIn(language);
        Catalog bundled = bundled(language);
        String floor = bundled != null ? bundled.version() : compiledIn.version();
        Catalog cached = caching ? cached(language, floor) : null;
        return new LanguageState(null, cached, bundled, compiledIn, null);
    }

    /** The floor. Unreadable only if the generated file was edited by hand. */
    private Catalog compiledIn(String language) {
        Catalog catalog = null;
        try {
            catalog = Catalog.parse(release.compiledIn(language));
        } catch (RuntimeException failed) {
            diagnostics.report("Reading the compiled-in " + language + " catalog failed", failed.toString());
        }
        if (catalog != null) return catalog;
        diagnostics.report("The compiled-in " + language + " catalog is unreadable; regenerate the code");
        return new Catalog(release.generatedFrom(), Map.of());
    }

    private Catalog bundled(String language) {
        String text = read(() -> storage.readAsset(language), "bundled", language);
        if (text == null) {
            if (storage != LocalazeStorage.none()) {
                diagnostics.report("No bundled " + language + " catalog was found; it renders from the compiled-in copy");
            }
            return null;
        }
        Catalog catalog = Catalog.parse(text);
        if (catalog == null) {
            diagnostics.report("The bundled " + language + " catalog is unreadable; it renders from the compiled-in copy");
        }
        return catalog;
    }

    /**
     * A cached catalog, unless it is unreadable, older than what shipped with
     * the service, or no longer fits the generated code. A service upgrade ships
     * newer catalogs and may promise keys an old cache lacks.
     */
    private Catalog cached(String language, String floor) {
        String key = CacheKey.of(config.baseUrl(), config.apiKey(), language);
        String text = read(() -> storage.readCache(key), "cached", language);
        if (text == null) return null;
        Catalog catalog = Catalog.parse(text);
        if (catalog == null) {
            diagnostics.report("The cached " + language + " catalog is unreadable; ignored");
            return null;
        }
        LocalazeVersion minimum = LocalazeVersion.parse(floor);
        LocalazeVersion version = LocalazeVersion.parse(catalog.version());
        if (minimum != null && (version == null || version.compareTo(minimum) < 0)) {
            diagnostics.report("The cached " + language + " catalog " + catalog.version()
                    + " is older than the " + floor + " the service shipped with; ignored");
            return null;
        }
        List<String> problems = release.signature().incompatibilities(catalog);
        if (!problems.isEmpty()) {
            diagnostics.report("The cached " + language + " catalog " + catalog.version()
                    + " no longer fits the generated code: " + String.join(", ", problems) + "; ignored");
            return null;
        }
        return catalog;
    }

    private String read(java.util.function.Supplier<String> reader, String what, String language) {
        try {
            return reader.get();
        } catch (RuntimeException failed) {
            // A storage is told not to throw. One supplied by a service might.
            diagnostics.report("Reading the " + what + " " + language + " catalog failed", failed.toString());
            return null;
        }
    }
}
