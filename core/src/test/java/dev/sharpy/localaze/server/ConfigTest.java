package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConfigTest {

    @Test
    @Conformance({"config.key-only-works", "server.defaults"})
    void keyOnlyTakesTheServerDefaults() {
        LocalazeConfig config = LocalazeConfig.of("demo-key");
        assertEquals("https://localaze.com", config.baseUrl());
        assertEquals(LocalazeUpdatePolicy.MINOR_AND_PATCH, config.policy());
        assertEquals(Duration.ofSeconds(10), config.timeout());
        assertTrue(config.applyImmediately());
        assertEquals(Duration.ofSeconds(60), config.refreshInterval());
        assertNull(config.cacheDirectory());
        assertEquals("localaze", config.assetPath());
        assertEquals("2026-03-01T00:00:00Z", config.dateFormatter().apply(java.time.Instant.parse("2026-03-01T00:00:00Z")));

        try (LocalazeRuntime runtime = LocalazeRuntime.create(Fixtures.release(), config)) {
            assertFalse(runtime.caching(), "nothing is written to storage");
            assertEquals("Cixis", Harness.Messages.of(runtime).authSignOut());
            assertEquals("az", runtime.defaultLocale());
        }
    }

    @Test
    void toStringMasksTheKey() {
        String text = LocalazeConfig.of("secret-key-value").toString();
        assertFalse(text.contains("secret-key-value"), text);
        assertTrue(text.contains("apiKey=***"), text);
    }

    @Test
    @Conformance("config.version-in-use-readable")
    void versionInUseIsReadable() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = harness.runtime();
        assertEquals("1.0.0", runtime.version("ru"));
        assertEquals("1.0.0", runtime.status().serving().get("az"));

        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        runtime.refreshNow();
        assertEquals("1.0.1", runtime.version("ru"));
        assertEquals("1.0.1", runtime.status().serving().get("ru"));
        assertEquals("1.0.1", runtime.status().latestSeen());
    }

    @Test
    @Conformance("config.https-required")
    void cleartextBaseUrlIsRefused() {
        Harness harness = new Harness();
        harness.config.baseUrl("http://example.com");
        LocalazeRuntime runtime = harness.runtime();
        assertTrue(harness.reported("http://example.com"), harness.diagnostics.toString());

        LocalazeFetchStatus status = runtime.refreshNow();
        assertEquals(LocalazeFetchOutcome.FAILED, status.outcome());
        assertTrue(status.detail().contains("http://example.com"));
        assertTrue(harness.transport.requests.isEmpty());
        runtime.start();
        assertEquals(0, harness.scheduler.pending());

        for (String local : List.of("http://localhost:8787", "http://127.0.0.1", "http://[::1]", "http://10.0.2.2:8787",
                "HTTP://LOCALHOST", "https://localaze.com")) {
            assertNull(BaseUrl.problem(local), local);
        }
        for (String refused : List.of("http://example.com", "ftp://localhost", "not a url", "https://", "")) {
            assertTrue(BaseUrl.problem(refused) != null, refused);
        }
    }

    @Test
    void applyImmediatelyOffHoldsUpdatesUntilAsked() {
        Harness harness = new Harness();
        harness.config.applyImmediately(false);
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();
        assertEquals("1.0.0", runtime.version("ru"));
        assertEquals("1.0.1", runtime.status().pending().get("ru"));
        assertEquals(LocalazeFetchOutcome.UP_TO_DATE, runtime.refreshNow().outcome());

        assertTrue(runtime.applyPending());
        assertEquals("1.0.1", runtime.version("ru"));
        assertFalse(runtime.applyPending());
    }

    @Test
    void refreshOffLeavesTheBuiltInText() {
        Harness harness = new Harness();
        harness.config.refresh(false);
        harness.runtime().start();
        assertEquals(0, harness.scheduler.pending());
        assertTrue(harness.transport.requests.isEmpty());
    }

    @Test
    void throttledDiagnosticsReportEachMessageOncePerWindow() {
        java.util.List<String> logged = new java.util.ArrayList<>();
        long[] now = {0};
        LocalazeDiagnostic sink = Throttle.of((m, e) -> logged.add(m), Duration.ofHours(1), () -> now[0]);
        for (int i = 0; i < 100; i++) sink.report("refused 2.0.0", null);
        sink.report("other", null);
        assertEquals(List.of("refused 2.0.0", "other"), logged);

        now[0] += Duration.ofMinutes(59).toNanos();
        sink.report("refused 2.0.0", null);
        assertEquals(2, logged.size());
        now[0] += Duration.ofMinutes(2).toNanos();
        sink.report("refused 2.0.0", null);
        assertEquals(3, logged.size());
    }
}
