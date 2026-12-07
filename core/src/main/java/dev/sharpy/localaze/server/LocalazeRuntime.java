package dev.sharpy.localaze.server;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * One release's catalogs, in every language it carries, kept up to date in
 * the background.
 *
 * <p>Built once per service and shared by every thread. It starts on the
 * catalogs the service was built with, makes no request on the start-up or the
 * render path, and checks for updates on a thread of its own every
 * {@code refreshInterval}. Each language's catalog is replaced whole, so a
 * reader sees the old catalog or the new one and never waits.
 *
 * <p>No public method throws. Every failure leaves the service on the text it
 * already had and is reported through {@code onDiagnostic}. See
 * {@code contract/runtime-contract.md} sections 8 and 14.
 */
public final class LocalazeRuntime implements AutoCloseable {

    private final LocalazeRelease release;
    private final LocalazeConfig config;
    private final Diagnostics diagnostics;
    private final LocalazeStorage storage;
    private final boolean caching;
    private final String baseUrlProblem;
    private final Updater updater;
    private final LocalazeLocales locales;
    private final Map<String, AtomicReference<LanguageState>> states;
    private final Map<String, LocalazeFetchStatus> outcomes = new ConcurrentHashMap<>();
    private final Scheduler scheduler;
    private final DoubleSupplier random;
    private final Object checking = new Object();
    private final Object lifecycle = new Object();

    private volatile String latestSeen;
    private volatile LocalazeFetchStatus lastRefresh = LocalazeFetchStatus.IDLE;
    private final AtomicBoolean renderedOutsideRequest = new AtomicBoolean();
    private volatile boolean refreshing;
    private volatile boolean closed;
    private int failures;

    LocalazeRuntime(LocalazeRelease release, LocalazeConfig config, Scheduler scheduler, DoubleSupplier random) {
        this.config = config != null ? config : LocalazeConfig.of("");
        this.diagnostics = new Diagnostics(this.config.onDiagnostic());
        if (release == null) diagnostics.report("No release was given; every message renders as its key");
        this.release = release != null ? release : LocalazeRelease.builder().build();
        this.scheduler = scheduler;
        this.random = random;

        ClassLoader loader = this.release.classLoader() != null
                ? this.release.classLoader()
                : LocalazeRuntime.class.getClassLoader();
        LocalazeStorage assets = LocalazeStorage.classpath(this.config.assetPath(), loader);
        if (this.config.storage() != null) {
            this.storage = this.config.storage();
            this.caching = true;
        } else if (this.config.cacheDirectory() != null) {
            this.storage = LocalazeStorage.cachingIn(assets, this.config.cacheDirectory());
            this.caching = true;
        } else {
            this.storage = assets;
            this.caching = false;
        }

        // Reported once, here, and then no request is made at all.
        this.baseUrlProblem = BaseUrl.problem(this.config.baseUrl());
        if (baseUrlProblem != null) diagnostics.report(baseUrlProblem);

        LocalazeTransport transport = this.config.transport() != null
                ? this.config.transport()
                : new LocalazeHttpTransport(this.config.timeout());
        this.updater = new Updater(this.config, this.release.signature(), diagnostics, transport, storage, caching);

        LocalazeLocales matcher = new LocalazeLocales(this.release.supportedLocales(), this.release.sourceLocale(),
                this.config.aliases(), this.config.onDiagnostic());
        this.locales = matcher.withFallback(defaultLanguage(matcher));

        Map<String, AtomicReference<LanguageState>> loaded = new LinkedHashMap<>();
        CatalogLoader catalogs = new CatalogLoader(this.release, this.config, storage, caching, diagnostics);
        for (String language : this.release.supportedLocales()) {
            loaded.put(language, new AtomicReference<>(catalogs.load(language)));
        }
        this.states = Collections.unmodifiableMap(loaded);
    }

    /**
     * Builds a runtime on the catalogs the service was built with. Makes no
     * request and starts no thread; {@link #start()} does that.
     *
     * @param release what the generated code was built from
     * @param config the configuration; null behaves as a configuration without a key
     * @return the runtime
     */
    public static LocalazeRuntime create(LocalazeRelease release, LocalazeConfig config) {
        return new LocalazeRuntime(release, config, Scheduler.daemon(), () -> ThreadLocalRandom.current().nextDouble());
    }

    /**
     * {@link #create} and {@link #start()} in one call: what generated code's
     * {@code Localaze.create} does.
     *
     * @param release what the generated code was built from
     * @param config the configuration
     * @return the runtime, refreshing in the background
     */
    public static LocalazeRuntime start(LocalazeRelease release, LocalazeConfig config) {
        return create(release, config).start();
    }

    /**
     * Starts checking for updates in the background, the first check one
     * refresh interval from now. Does nothing when refresh is off, the policy is
     * {@code none}, there is no key, the base URL is refused, or the runtime is
     * closed. Calling it again does nothing.
     *
     * @return this runtime
     */
    public LocalazeRuntime start() {
        synchronized (lifecycle) {
            if (closed || refreshing || !config.refresh() || !config.policy().fetches()) return this;
            if (config.apiKey().isBlank()) {
                diagnostics.report("No apiKey is configured, so no update is fetched; the service renders the text it was built with");
                return this;
            }
            if (baseUrlProblem != null) return this;
            refreshing = true;
            scheduler.schedule(this::tick, nextDelay());
        }
        return this;
    }

    private long nextDelay() {
        return RefreshSchedule.delayMillis(config.refreshInterval(), failures, random.getAsDouble());
    }

    /** One background check, then the next one scheduled, whatever happened. */
    private void tick() {
        boolean failed = true;
        try {
            if (closed) return;
            failed = check().outcome() == LocalazeFetchOutcome.FAILED;
        } catch (RuntimeException unexpected) {
            diagnostics.report("The background check for updates failed", unexpected.toString());
        } finally {
            synchronized (lifecycle) {
                if (!closed) {
                    failures = failed ? failures + 1 : 0;
                    scheduler.schedule(this::tick, nextDelay());
                }
            }
        }
    }

    /**
     * Checks for updates now, on the calling thread, and takes what the policy
     * accepts. The background refresh does the same on its own; this is for a
     * service that wants to check at a moment of its choosing.
     *
     * @return the outcome across every language; never null
     */
    public LocalazeFetchStatus refreshNow() {
        try {
            return check();
        } catch (RuntimeException unexpected) {
            String detail = "The check for updates failed: " + unexpected;
            diagnostics.report(detail);
            return LocalazeFetchStatus.failed(detail);
        }
    }

    private LocalazeFetchStatus check() {
        synchronized (checking) {
            if (closed) return LocalazeFetchStatus.failed("the runtime is closed");
            if (!config.policy().fetches()) {
                return recorded(new LocalazeFetchStatus(LocalazeFetchOutcome.REFUSED_BY_POLICY,
                        "policy none makes no request", null));
            }
            if (config.apiKey().isBlank()) {
                String detail = "No apiKey is configured, so no update is fetched";
                diagnostics.report(detail);
                return recorded(LocalazeFetchStatus.failed(detail));
            }
            if (baseUrlProblem != null) return recorded(LocalazeFetchStatus.failed(baseUrlProblem));

            // A pin answers the version question, so /version is not asked.
            String pinned = config.pinnedVersion();
            String target = pinned != null ? pinned : updater.currentVersion();
            if (target == null) {
                String detail = "The published version could not be read";
                diagnostics.report(detail);
                return recorded(LocalazeFetchStatus.failed(detail));
            }
            if (pinned == null) latestSeen = target;

            Map<String, LocalazeFetchStatus> results = new LinkedHashMap<>();
            for (String language : states.keySet()) {
                if (closed) return recorded(LocalazeFetchStatus.failed("the runtime is closed"));
                LocalazeFetchStatus status = checkLanguage(language, target, pinned != null);
                results.put(language, status);
                outcomes.put(language, status);
            }
            return recorded(Outcomes.combine(results, target));
        }
    }

    private LocalazeFetchStatus recorded(LocalazeFetchStatus status) {
        lastRefresh = status;
        if (config.onRefresh() != null) {
            try {
                config.onRefresh().accept(status);
            } catch (RuntimeException failed) {
                diagnostics.report("The refresh listener failed", failed.toString());
            }
        }
        return status;
    }

    /** One language, independently of the others: a refusal here holds back no other language. */
    private LocalazeFetchStatus checkLanguage(String language, String target, boolean pinned) {
        AtomicReference<LanguageState> state = states.get(language);
        String held = state.get().heldVersion();
        if (target.equals(held)) {
            return new LocalazeFetchStatus(LocalazeFetchOutcome.UP_TO_DATE, "already on " + held, held);
        }
        boolean rollback = false;
        if (!LocalazeVersion.accepts(held, target, config.policy())) {
            rollback = !pinned && Outcomes.followsRollback(held, target, release.generatedFrom(), config.policy());
            if (!rollback) {
                String detail = "The " + language + " catalog stays on " + held + ": "
                        + Outcomes.refusal(held, target, config.policy());
                diagnostics.report(detail);
                return new LocalazeFetchStatus(LocalazeFetchOutcome.REFUSED_BY_POLICY, detail, target);
            }
        }

        Updater.Fetched fetched = updater.fetch(language, target);
        Catalog catalog = fetched.catalog();
        if (catalog == null) return fetched.status();
        state.updateAndGet(current -> config.applyImmediately() ? current.withApplied(catalog) : current.withPending(catalog));
        if (!rollback) return fetched.status();

        String detail = "Followed the environment's rollback: the " + language + " catalog moved from " + held
                + " to " + target;
        diagnostics.report(detail);
        return new LocalazeFetchStatus(LocalazeFetchOutcome.APPLIED, detail, target);
    }

    /**
     * Renders, from the next request on, every update taken while
     * {@code applyImmediately} was off.
     *
     * @return whether any language changed
     */
    public boolean applyPending() {
        boolean any = false;
        for (AtomicReference<LanguageState> state : states.values()) {
            LanguageState before = state.getAndUpdate(s -> s.pending() == null ? s : s.withApplied(s.pending()));
            any |= before.pending() != null;
        }
        return any;
    }

    /**
     * The language to render for someone whose preferences are {@code preferred},
     * most preferred first: a tag, a stored value such as {@code ru_RU}, or one
     * of the configured aliases. Always one this release carries.
     *
     * @param preferred tags in order of preference; null or empty means the default
     * @return a supported language
     */
    public String matchLocale(List<String> preferred) {
        try {
            return locales.choose(preferred);
        } catch (RuntimeException unexpected) {
            diagnostics.report("Matching a language failed; using the default", unexpected.toString());
            return locales.fallback();
        }
    }

    /**
     * @param preferred one tag or stored value
     * @return a supported language
     */
    public String matchLocale(String preferred) {
        return matchLocale(Collections.singletonList(preferred));
    }

    /**
     * The language one value matches, through an alias or by matching, or null
     * when it matches none. For a framework binding that walks its own sources
     * in order and stops at the first that matches, so a later source, such as
     * a database lookup, is never asked needlessly.
     *
     * @param candidate one tag or stored value
     * @return a supported language, or null
     */
    public String findLocale(String candidate) {
        try {
            return locales.matchOrNull(candidate);
        } catch (RuntimeException unexpected) {
            diagnostics.report("Matching a language failed", unexpected.toString());
            return null;
        }
    }

    /**
     * A view for one request, which chooses its language on first use and keeps
     * every catalog it reads, so the response comes from one release.
     *
     * @param preferred asked once, the first time the request renders; null means the default
     * @return the scope
     */
    public LocalazeScope newScope(Supplier<List<String>> preferred) {
        return new LocalazeScope(this, preferred);
    }

    /**
     * @param locale the request's language, matched as {@link #matchLocale(String)} matches
     * @return the scope
     */
    public LocalazeScope newScope(String locale) {
        return newScope(() -> Collections.singletonList(locale));
    }

    /** @return the language when nothing else decides: {@code defaultLocale}, or the source language */
    public String defaultLocale() {
        return locales.fallback();
    }

    /** @return the languages the release carries, in the manifest's order */
    public List<String> supportedLocales() {
        return release.supportedLocales();
    }

    /** @return the release the generated code was built from */
    public String generatedFrom() {
        return release.generatedFrom();
    }

    /**
     * @param language a supported language
     * @return the version rendering in it now, or null for a language the release does not carry
     */
    public String version(String language) {
        AtomicReference<LanguageState> state = language == null ? null : states.get(language);
        return state == null ? null : state.get().version();
    }

    /** @return the outcome of the last check for updates */
    public LocalazeFetchStatus lastRefresh() {
        return lastRefresh;
    }

    /** @return the configuration, its key masked in {@code toString} */
    public LocalazeConfig config() {
        return config;
    }

    /** @return the versions and the last outcomes, for a health or info endpoint */
    public LocalazeStatus status() {
        Map<String, String> serving = new LinkedHashMap<>();
        Map<String, String> pending = new LinkedHashMap<>();
        Map<String, LocalazeFetchStatus> languages = new LinkedHashMap<>();
        states.forEach((language, state) -> {
            LanguageState now = state.get();
            serving.put(language, now.version());
            if (now.pending() != null) pending.put(language, now.pending().version());
            LocalazeFetchStatus outcome = outcomes.get(language);
            if (outcome != null) languages.put(language, outcome);
        });
        return new LocalazeStatus(release.generatedFrom(), Collections.unmodifiableMap(serving),
                Collections.unmodifiableMap(pending), latestSeen, lastRefresh,
                Collections.unmodifiableMap(languages), refreshing);
    }

    /**
     * Stops the background refresh. A check in flight is interrupted, and this
     * waits at most the request timeout for it. Rendering still works afterwards,
     * from the catalogs held.
     */
    @Override
    public void close() {
        synchronized (lifecycle) {
            if (closed) return;
            closed = true;
            refreshing = false;
        }
        diagnostics.silence();
        scheduler.shutdown(config.timeout());
    }

    // ---- For LocalazeMessages and LocalazeScope -------------------------------------------------

    LanguageState state(String language) {
        AtomicReference<LanguageState> state = states.get(language);
        if (state == null) state = states.get(locales.fallback());
        return state == null ? null : state.get();
    }

    /** The current request's scope, or null outside a request or when the context fails. */
    LocalazeScope currentScope() {
        LocalazeLocaleContext context = config.localeContext();
        if (context == null) return null;
        try {
            LocalazeScope scope = context.current();
            return scope != null && scope.runtime() == this ? scope : null;
        } catch (RuntimeException failed) {
            diagnostics.report("Finding the current request failed; rendering in the default language", failed.toString());
            return null;
        }
    }

    List<String> preferredFrom(Supplier<List<String>> preferred) {
        if (preferred == null) return List.of();
        try {
            List<String> tags = preferred.get();
            return tags == null ? List.of() : tags;
        } catch (RuntimeException failed) {
            diagnostics.report("Choosing the request's language failed; rendering in the default language", failed.toString());
            return List.of();
        }
    }

    String render(LanguageState state, String language, String key, Object[] namesAndValues, Number selector) {
        try {
            Catalog.Message message = state == null ? null : state.lookup(key);
            if (message == null) {
                diagnostics.report("No message for \"" + key + "\" in " + language);
                return key;
            }
            String category = message.selects() && selector != null ? plural(language, selector.doubleValue()) : null;
            List<Catalog.Part> parts = message.partsFor(category);
            if (parts == null) {
                diagnostics.report("\"" + key + "\" has no variants in " + language);
                return key;
            }
            return Renderer.render(parts, namesAndValues, this::formatDate);
        } catch (RuntimeException failed) {
            diagnostics.report("Rendering \"" + key + "\" in " + language + " failed", failed.toString());
            return key;
        }
    }

    /**
     * Text rendered with no request and no language named, under a framework
     * binding that supplies requests. Said once: a job rendering every user's
     * email in the default language is a bug worth hearing about.
     */
    void renderedOutsideRequest() {
        if (config.localeContext() != null && renderedOutsideRequest.compareAndSet(false, true)) {
            diagnostics.report("Text rendered outside a request, in the default language " + defaultLocale()
                    + ". Outside a request, such as in a scheduled job, name the language with forLocale, "
                    + "for example forLocale(user.getLanguage()).");
        }
    }

    void report(String message, String error) {
        diagnostics.report(message, error);
    }

    boolean caching() {
        return caching;
    }

    private String plural(String language, double value) {
        try {
            return release.pluralRules().category(language, value);
        } catch (RuntimeException failed) {
            diagnostics.report("The " + language + " plural rules failed for " + value, failed.toString());
            return null;
        }
    }

    private String formatDate(Instant value) {
        try {
            String formatted = config.dateFormatter().apply(value);
            return formatted != null ? formatted : Renderer.isoUtc(value);
        } catch (RuntimeException failed) {
            diagnostics.report("The dateFormatter failed; rendering ISO-8601", failed.toString());
            return Renderer.isoUtc(value);
        }
    }

    private String defaultLanguage(LocalazeLocales matcher) {
        String configured = config.defaultLocale();
        if (configured == null || configured.isBlank()) return release.sourceLocale();
        String matched = matcher.matchOrNull(configured);
        if (matched != null) return matched;
        diagnostics.report("defaultLocale \"" + configured + "\" matches no language this release carries ("
                + String.join(", ", release.supportedLocales()) + "); using " + release.sourceLocale());
        return release.sourceLocale();
    }

    @Override
    public String toString() {
        return "LocalazeRuntime(generatedFrom=" + release.generatedFrom() + ", languages=" + release.supportedLocales()
                + ", refreshing=" + refreshing + ", closed=" + closed + ")";
    }
}
