package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResolutionTest {

    @Test
    @Conformance("resolution.applied-over-cached-over-bundled")
    void levelsInOrder() {
        Harness harness = new Harness();
        harness.storage.assets.put("ru", Fixtures.catalog("catalogs/ru.json", "1.0.0",
                m -> Fixtures.text(m, "auth.sign_out", "bundled")));
        harness.storage.cache.put(harness.cacheKey("ru"), Fixtures.catalog("catalogs/ru.json", "1.0.1",
                m -> Fixtures.text(m, "auth.sign_out", "cached")));
        harness.transport.release("1.0.2", Fixtures.catalog("catalogs/ru.json", "1.0.2",
                m -> Fixtures.text(m, "auth.sign_out", "applied")));
        LocalazeRuntime runtime = harness.runtime();
        Harness.Messages ru = Harness.Messages.of(runtime).forLocale("ru");

        assertEquals("cached", ru.authSignOut());
        runtime.refreshNow();
        assertEquals("applied", ru.authSignOut());

        harness.storage.cache.clear();
        assertEquals("bundled", Harness.Messages.of(harness.runtime()).forLocale("ru").authSignOut());
        harness.storage.assets.clear();
        assertEquals("Выход", Harness.Messages.of(harness.runtime()).forLocale("ru").authSignOut());
    }

    @Test
    @Conformance("resolution.per-key-fallback")
    void partialCatalogDegradesKeyByKey() {
        Harness harness = new Harness();
        harness.storage.assets.put("ru", Fixtures.read("bundled/partial-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        LanguageState ru = runtime.state("ru");
        assertNull(ru.bundled().messages().get("billing.due"));
        assertNotNull(ru.bundled().messages().get("auth.sign_out"));
        assertEquals("Оплата до 2026-03-01T00:00:00Z",
                Harness.Messages.of(runtime).forLocale("ru").billingDue(java.time.Instant.parse("2026-03-01T00:00:00Z")));
    }

    @Test
    @Conformance("resolution.cache-survives-launch")
    void persistedCatalogUsedOnTheNextStart(@TempDir Path cache) {
        Harness first = new Harness();
        first.config.storage(null).cacheDirectory(cache);
        first.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime before = first.runtime();
        before.refreshNow();
        before.close();
        assertTrue(Files.exists(cache.resolve(first.cacheKey("ru") + ".json")));

        Harness second = new Harness();
        second.config.storage(null).cacheDirectory(cache);
        LocalazeRuntime after = second.runtime();
        assertEquals("1.0.1", after.version("ru"));
        assertEquals("Выйти", Harness.Messages.of(after).forLocale("ru").authSignOut());
        assertTrue(second.transport.requests.isEmpty());
    }

    @Test
    @Conformance("resolution.no-cache-directory-is-session-only")
    void withoutCacheDirectoryAnUpdateLastsTheSession() {
        Harness first = new Harness();
        first.config.storage(null);
        first.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = first.runtime();
        assertFalse(runtime.caching());

        LocalazeFetchStatus status = runtime.refreshNow();
        assertEquals(LocalazeFetchOutcome.APPLIED, status.outcome());
        assertNull(status.detail());
        assertEquals("Выйти", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        assertFalse(first.reported("cache"), first.diagnostics.toString());

        Harness second = new Harness();
        second.config.storage(null);
        assertEquals("Выход", Harness.Messages.of(second.runtime()).forLocale("ru").authSignOut());
    }

    @Test
    @Conformance("resolution.offline-first-launch")
    void firstLaunchRendersEverythingWithoutARequest() {
        Harness harness = new Harness();
        harness.transport.thrown = new IllegalStateException("offline");
        Harness.Messages messages = Harness.Messages.of(harness.runtime());
        for (Object entry : RenderingTest.rows()) {
            var row = Fixtures.map(entry);
            assertEquals(row.get("expect"), messages.forLocale((String) row.get("locale"))
                    .render((String) row.get("key"), Fixtures.map(row.get("args"))));
        }
        assertTrue(harness.transport.requests.isEmpty());
    }

    @Test
    @Conformance("resolution.cache-namespaced")
    void cacheBelongsToOneConfiguration() {
        assertEquals("85935ec9ad72b055", CacheKey.namespace("https://localaze.com", "demo-key"));
        assertEquals("85935ec9ad72b055", CacheKey.namespace("https://localaze.com//", "demo-key"));

        Harness harness = new Harness();
        String patch = Fixtures.read("updates/patch-1.0.1-ru.json");
        harness.storage.cache.put(CacheKey.of("https://localaze.com", "other-key", "ru"), patch);
        harness.storage.cache.put(CacheKey.of("https://staging.example", "demo-key", "ru"), patch);
        harness.storage.cache.put("ru", patch);
        assertEquals("1.0.0", harness.runtime().version("ru"));

        harness.storage.cache.put("85935ec9ad72b055-ru", patch);
        assertEquals("1.0.1", harness.runtime().version("ru"));
    }

    @Test
    @Conformance("resolution.bundled-newer-than-cache")
    void olderCacheIsIgnored() {
        Harness harness = new Harness();
        harness.storage.cache.put(harness.cacheKey("ru"), Fixtures.read("updates/patch-1.0.1-ru.json"));
        harness.storage.assets.put("ru", Fixtures.catalog("catalogs/ru.json", "1.1.0",
                m -> Fixtures.text(m, "auth.sign_out", "bundled 1.1.0")));
        LocalazeRuntime runtime = harness.runtime();

        assertEquals("1.1.0", runtime.version("ru"));
        assertEquals("bundled 1.1.0", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        assertTrue(harness.reported("older than the 1.1.0"), harness.diagnostics.toString());
    }
}
