package dev.sharpy.localaze.server;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything a service can change, all of it optional except the key.
 *
 * <p>The defaults are a server's (see {@code contract/runtime-contract.md}
 * section 14.3): updates apply between requests, nothing is cached on disk,
 * and the service checks for updates every minute.
 */
public final class LocalazeConfig {

    /** {@code https://localaze.com}. A self-hosted installation sets its own. */
    public static final String DEFAULT_BASE_URL = "https://localaze.com";

    private final String apiKey;
    private final String baseUrl;
    private final LocalazeUpdatePolicy policy;
    private final Duration timeout;
    private final boolean applyImmediately;
    private final Function<Instant, String> dateFormatter;
    private final LocalazeDiagnostic onDiagnostic;
    private final LocalazeTransport transport;
    private final LocalazeStorage storage;
    private final String assetPath;
    private final Path cacheDirectory;
    private final Duration refreshInterval;
    private final boolean refresh;
    private final String pinnedVersion;
    private final Map<String, String> aliases;
    private final String defaultLocale;
    private final LocalazeLocaleContext localeContext;
    private final Consumer<LocalazeFetchStatus> onRefresh;

    private LocalazeConfig(Builder b) {
        this.apiKey = b.apiKey == null ? "" : b.apiKey;
        this.baseUrl = b.baseUrl;
        this.policy = b.policy;
        this.timeout = b.timeout;
        this.applyImmediately = b.applyImmediately;
        this.dateFormatter = b.dateFormatter;
        this.onDiagnostic = b.onDiagnostic;
        this.transport = b.transport;
        this.storage = b.storage;
        this.assetPath = b.assetPath;
        this.cacheDirectory = b.cacheDirectory;
        this.refreshInterval = b.refreshInterval;
        this.refresh = b.refresh;
        this.pinnedVersion = b.pinnedVersion;
        this.aliases = Map.copyOf(b.aliases);
        this.defaultLocale = b.defaultLocale;
        this.localeContext = b.localeContext;
        this.onRefresh = b.onRefresh;
    }

    /**
     * @param apiKey the integration key. It carries the project and the environment, so neither is
     *     configured separately and a staging service cannot read production. Blank leaves refresh off:
     *     the service renders the text it was built with.
     * @return a builder with every other option at its default
     */
    public static Builder builder(String apiKey) {
        return new Builder(apiKey);
    }

    /** @return a configuration with only a key, which behaves sensibly */
    public static LocalazeConfig of(String apiKey) {
        return builder(apiKey).build();
    }

    /** Builds a {@link LocalazeConfig}. Null arguments leave an option at its default. */
    public static final class Builder {
        private final String apiKey;
        private String baseUrl = DEFAULT_BASE_URL;
        private LocalazeUpdatePolicy policy = LocalazeUpdatePolicy.MINOR_AND_PATCH;
        private Duration timeout = Duration.ofSeconds(10);
        private boolean applyImmediately = true;
        private Function<Instant, String> dateFormatter = Renderer::isoUtc;
        private LocalazeDiagnostic onDiagnostic;
        private LocalazeTransport transport;
        private LocalazeStorage storage;
        private String assetPath = "localaze";
        private Path cacheDirectory;
        private Duration refreshInterval = Duration.ofSeconds(60);
        private boolean refresh = true;
        private String pinnedVersion;
        private final Map<String, String> aliases = new LinkedHashMap<>();
        private String defaultLocale;
        private LocalazeLocaleContext localeContext;
        private Consumer<LocalazeFetchStatus> onRefresh;

        private Builder(String apiKey) {
            this.apiKey = apiKey;
        }

        /** @param baseUrl the server; {@code https}, or {@code http} to a local host only @return this */
        public Builder baseUrl(String baseUrl) {
            if (baseUrl != null) this.baseUrl = baseUrl;
            return this;
        }

        /** @param policy which updates to take; minor and patch by default @return this */
        public Builder policy(LocalazeUpdatePolicy policy) {
            if (policy != null) this.policy = policy;
            return this;
        }

        /** @param timeout for each request, the whole request included; 10 seconds by default @return this */
        public Builder timeout(Duration timeout) {
            if (timeout != null && !timeout.isNegative() && !timeout.isZero()) this.timeout = timeout;
            return this;
        }

        /**
         * @param applyImmediately whether a taken update renders from the next request (the server
         *     default) or waits for {@link LocalazeRuntime#applyPending()} or a restart
         * @return this
         */
        public Builder applyImmediately(boolean applyImmediately) {
            this.applyImmediately = applyImmediately;
            return this;
        }

        /** @param dateFormatter how a date renders; ISO-8601 in UTC by default @return this */
        public Builder dateFormatter(Function<Instant, String> dateFormatter) {
            if (dateFormatter != null) this.dateFormatter = dateFormatter;
            return this;
        }

        /** @param onDiagnostic told about every failure the runtime declines to throw @return this */
        public Builder onDiagnostic(LocalazeDiagnostic onDiagnostic) {
            this.onDiagnostic = onDiagnostic;
            return this;
        }

        /** @param transport how requests are made; the JDK's HTTP client by default @return this */
        public Builder transport(LocalazeTransport transport) {
            this.transport = transport;
            return this;
        }

        /** @param storage bundled catalogs and the cache; replaces assetPath and cacheDirectory @return this */
        public Builder storage(LocalazeStorage storage) {
            this.storage = storage;
            return this;
        }

        /** @param assetPath the classpath folder of the bundled catalogs; {@code localaze} by default @return this */
        public Builder assetPath(String assetPath) {
            if (assetPath != null) this.assetPath = assetPath;
            return this;
        }

        /** @param cacheDirectory where fetched catalogs are cached; none by default @return this */
        public Builder cacheDirectory(Path cacheDirectory) {
            this.cacheDirectory = cacheDirectory;
            return this;
        }

        /** @param refreshInterval how often to check for updates; 60 seconds by default @return this */
        public Builder refreshInterval(Duration refreshInterval) {
            if (refreshInterval != null && !refreshInterval.isNegative() && !refreshInterval.isZero()) {
                this.refreshInterval = refreshInterval;
            }
            return this;
        }

        /** @param refresh false to never check for updates, leaving the built-in text @return this */
        public Builder refresh(boolean refresh) {
            this.refresh = refresh;
            return this;
        }

        /** @param pinnedVersion a release to stay on, which cannot move underneath the service @return this */
        public Builder pinnedVersion(String pinnedVersion) {
            this.pinnedVersion = pinnedVersion == null || pinnedVersion.isBlank() ? null : pinnedVersion.trim();
            return this;
        }

        /**
         * @param aliases the service's own codes for languages, such as {@code AZE} for {@code az}
         * @return this
         */
        public Builder aliases(Map<String, String> aliases) {
            if (aliases != null) {
                aliases.forEach((name, language) -> {
                    if (name != null && language != null) this.aliases.put(name, language);
                });
            }
            return this;
        }

        /** @param defaultLocale the language when nothing else decides; the source language by default @return this */
        public Builder defaultLocale(String defaultLocale) {
            this.defaultLocale = defaultLocale;
            return this;
        }

        /** @param localeContext how the current request is found; none outside a framework @return this */
        public Builder localeContext(LocalazeLocaleContext localeContext) {
            this.localeContext = localeContext;
            return this;
        }

        /**
         * @param onRefresh told the outcome of every check for updates, for metrics. It runs on the
         *     refresh thread and must be quick; one that throws is caught and reported
         * @return this
         */
        public Builder onRefresh(Consumer<LocalazeFetchStatus> onRefresh) {
            this.onRefresh = onRefresh;
            return this;
        }

        /** @return the configuration */
        public LocalazeConfig build() {
            return new LocalazeConfig(this);
        }
    }

    /** @return the integration key, empty when none was given */
    public String apiKey() {
        return apiKey;
    }

    /** @return the server */
    public String baseUrl() {
        return baseUrl;
    }

    /** @return the update policy */
    public LocalazeUpdatePolicy policy() {
        return policy;
    }

    /** @return the timeout of each request */
    public Duration timeout() {
        return timeout;
    }

    /** @return whether taken updates render from the next request */
    public boolean applyImmediately() {
        return applyImmediately;
    }

    /** @return how a date renders */
    public Function<Instant, String> dateFormatter() {
        return dateFormatter;
    }

    /** @return the diagnostic callback, or null */
    public LocalazeDiagnostic onDiagnostic() {
        return onDiagnostic;
    }

    /** @return the refresh listener, or null */
    public Consumer<LocalazeFetchStatus> onRefresh() {
        return onRefresh;
    }

    /** @return the configured transport, or null for the default */
    public LocalazeTransport transport() {
        return transport;
    }

    /** @return the configured storage, or null for the default */
    public LocalazeStorage storage() {
        return storage;
    }

    /** @return the classpath folder of the bundled catalogs */
    public String assetPath() {
        return assetPath;
    }

    /** @return the cache directory, or null */
    public Path cacheDirectory() {
        return cacheDirectory;
    }

    /** @return how often to check for updates */
    public Duration refreshInterval() {
        return refreshInterval;
    }

    /** @return whether to check for updates at all */
    public boolean refresh() {
        return refresh;
    }

    /** @return the pinned release, or null */
    public String pinnedVersion() {
        return pinnedVersion;
    }

    /** @return the service's codes for languages */
    public Map<String, String> aliases() {
        return aliases;
    }

    /** @return the default language, or null for the source language */
    public String defaultLocale() {
        return defaultLocale;
    }

    /** @return how the current request is found, or null */
    public LocalazeLocaleContext localeContext() {
        return localeContext;
    }

    /**
     * Everything but the key, which is masked. A configuration reaches logs
     * through string concatenation nobody thinks twice about.
     */
    @Override
    public String toString() {
        return "LocalazeConfig(apiKey=" + (apiKey.isEmpty() ? "<none>" : "***") + ", baseUrl=" + baseUrl
                + ", policy=" + policy + ", timeout=" + timeout + ", applyImmediately=" + applyImmediately
                + ", refresh=" + refresh + ", refreshInterval=" + refreshInterval + ", pinnedVersion="
                + Objects.toString(pinnedVersion, "<none>") + ", assetPath=" + assetPath + ", cacheDirectory="
                + Objects.toString(cacheDirectory, "<none>") + ")";
    }
}
