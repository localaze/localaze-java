package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FailureTest {

    @Test
    @Conformance("failure.network-unreachable")
    void throwingTransportIsCaught() {
        Harness harness = new Harness();
        harness.transport.thrown = new IllegalStateException("unreachable");
        LocalazeRuntime runtime = harness.runtime();

        LocalazeFetchStatus status = assertDoesNotThrow(runtime::refreshNow);

        assertEquals(LocalazeFetchOutcome.FAILED, status.outcome());
        assertEquals("1.0.0", runtime.version("ru"));
        assertTrue(harness.reported("unreachable"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("failure.timeout")
    void slowServerTimesOut() throws IOException {
        HttpServer server = FetchTest.server();
        server.createContext("/slow", exchange -> {
            sleep(3_000);
            FetchTest.respond(exchange, 200, "{}");
        });
        server.createContext("/trickle", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                for (int i = 0; i < 30; i++) {
                    out.write('a');
                    out.flush();
                    sleep(100);
                }
            } catch (IOException closedEarly) {
                // The client gave up, which is the point.
            }
        });
        try {
            LocalazeHttpTransport transport = new LocalazeHttpTransport(Duration.ofMillis(400));
            for (String path : new String[] {"/slow", "/trickle"}) {
                long started = System.nanoTime();
                LocalazeResponse response = transport.get(FetchTest.url(server, path), Map.of());
                long took = (System.nanoTime() - started) / 1_000_000;
                assertEquals(0, response.status(), path);
                assertTrue(response.error().contains("timed out"), response.error());
                assertTrue(took < 1_500, path + " took " + took + "ms");
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    @Conformance("failure.non-200")
    void statusAppearsInTheDiagnostic() {
        for (int status : new int[] {401, 403, 404, 500}) {
            Harness harness = new Harness();
            harness.transport.live("1.0.1");
            harness.transport.catalogs.put("ru", new LocalazeResponse(status, "{}", null, null));
            harness.transport.catalogs.put("az", new LocalazeResponse(status, "{}", null, null));
            LocalazeRuntime runtime = harness.runtime();

            assertEquals(LocalazeFetchOutcome.FAILED, assertDoesNotThrow(runtime::refreshNow).outcome());
            assertTrue(harness.reported("returned " + status), harness.diagnostics.toString());
            assertEquals("1.0.0", runtime.version("ru"));
        }
    }

    @Test
    @Conformance({"failure.malformed-json", "failure.missing-messages"})
    void unreadablePayloadsKeepContent() {
        for (String payload : List.of("updates/malformed-syntax-ru.txt", "updates/malformed-shape-ru.json")) {
            Harness harness = new Harness();
            harness.transport.release("1.0.1", Fixtures.read(payload));
            LocalazeRuntime runtime = harness.runtime();

            assertDoesNotThrow(runtime::refreshNow);
            assertEquals(LocalazeFetchOutcome.FAILED, runtime.status().languages().get("ru").outcome(), payload);
            assertEquals("1.0.0", runtime.version("ru"), payload);
            assertEquals("Выход", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        }
    }

    @Test
    @Conformance("failure.corrupt-cache-ignored")
    void corruptCacheFallsThroughToBundled() {
        Harness harness = new Harness();
        harness.storage.cache.put(harness.cacheKey("ru"), "{\"version\": \"1.0.1\", \"messa");
        LocalazeRuntime runtime = harness.runtime();

        assertEquals("1.0.0", runtime.version("ru"));
        assertTrue(harness.reported("cached ru catalog is unreadable"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("failure.missing-asset")
    void missingAssetRendersTheCompiledInCopy() {
        Harness harness = new Harness();
        harness.config.storage(null).assetPath("nowhere/at/all");
        LocalazeRuntime runtime = harness.runtime();

        assertEquals("Выход", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
        assertEquals("Cixis", Harness.Messages.of(runtime).forLocale("az").authSignOut());
        assertTrue(harness.reported("No bundled ru catalog"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("failure.unwritable-cache")
    void unwritableCacheStillApplies() {
        Harness harness = new Harness();
        harness.storage.unwritable = true;
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        LocalazeFetchStatus ru = runtime.status().languages().get("ru");
        assertEquals(LocalazeFetchOutcome.APPLIED, ru.outcome());
        assertTrue(ru.detail().contains("not cached"), ru.detail());
        assertEquals("Выйти", Harness.Messages.of(runtime).forLocale("ru").authSignOut());
    }

    @Test
    @Conformance("failure.throwing-diagnostic-caught")
    void throwingDiagnosticIsSwallowed() {
        Harness harness = new Harness();
        harness.config.onDiagnostic((message, error) -> {
            throw new IllegalStateException("broken sink");
        });
        harness.transport.thrown = new IllegalStateException("unreachable");
        LocalazeRuntime runtime = assertDoesNotThrow(harness::runtime);

        assertEquals(LocalazeFetchOutcome.FAILED, assertDoesNotThrow(runtime::refreshNow).outcome());
    }

    @Test
    @Conformance("failure.no-public-api-throws")
    void nothingPublicThrows() {
        RuntimeException boom = new IllegalStateException("boom");
        LocalazeStorage throwing = new LocalazeStorage() {
            @Override
            public String readAsset(String language) {
                throw boom;
            }

            @Override
            public String readCache(String key) {
                throw boom;
            }

            @Override
            public boolean writeCache(String key, String body) {
                throw boom;
            }
        };
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        harness.config.storage(throwing)
                .dateFormatter(instant -> {
                    throw boom;
                })
                .localeContext(() -> {
                    throw boom;
                })
                .aliases(Map.of("X", "nothing"))
                .defaultLocale("nowhere");
        harness.release = LocalazeRelease.builder()
                .supportedLocales(List.of("az", "ru"))
                .sourceLocale("az")
                .generatedFrom("1.0.0")
                .signature(Fixtures.signature())
                .pluralRules((language, value) -> {
                    throw boom;
                })
                .compiledIn(language -> {
                    throw boom;
                })
                .build();

        assertDoesNotThrow(() -> {
            LocalazeRuntime runtime = harness.runtime();
            Harness.Messages messages = Harness.Messages.of(runtime);
            messages.authSignOut();
            messages.billingDue(Instant.EPOCH);
            messages.inboxUnread(3);
            messages.inboxUnread(null);
            messages.authWelcome(null);
            messages.forLocale(null).authSignOut();
            messages.forLocale("").authSignOut();
            runtime.refreshNow();
            runtime.applyPending();
            runtime.matchLocale((String) null);
            runtime.matchLocale((List<String>) null);
            runtime.newScope((java.util.function.Supplier<List<String>>) () -> {
                throw boom;
            }).language();
            runtime.newScope((String) null).language();
            runtime.version(null);
            runtime.version("xx");
            runtime.status();
            runtime.start();
            runtime.close();
            runtime.close();
            runtime.refreshNow();
            messages.authSignOut();
        });
        assertDoesNotThrow(() -> LocalazeRuntime.create(null, null).close());
        assertDoesNotThrow(() -> Harness.Messages.of(LocalazeRuntime.create(null, null)).authSignOut());
    }

    @Test
    @Conformance("failure.last-status-readable")
    void lastStatusIsReadable() {
        Harness harness = new Harness();
        LocalazeRuntime runtime = harness.runtime();
        assertEquals(LocalazeFetchOutcome.NONE, runtime.lastRefresh().outcome());

        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.APPLIED, runtime.lastRefresh().outcome());
        assertEquals("1.0.1", runtime.lastRefresh().version());
        assertNotNull(runtime.status().languages().get("az"));
    }

    static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
