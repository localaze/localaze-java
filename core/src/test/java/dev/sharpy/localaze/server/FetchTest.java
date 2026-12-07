package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FetchTest {

    @Test
    @Conformance("fetch.sends-if-none-match")
    void sendsTheHeldEtag() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        LocalazeRuntime runtime = harness.runtime();
        runtime.refreshNow();
        String etag = harness.transport.catalogs.get("ru").etag();

        harness.transport.release("1.0.2", Fixtures.catalog("updates/patch-1.0.1-ru.json", "1.0.2"));
        runtime.refreshNow();

        FakeTransport.Request last = harness.transport.requests.stream()
                .filter(r -> r.url().contains("/translations/ru")).reduce((a, b) -> b).orElseThrow();
        assertEquals(etag, last.headers().get("If-None-Match"));
    }

    @Test
    @Conformance("fetch.304-keeps-content")
    void notModifiedKeepsContent() {
        Harness harness = new Harness();
        harness.transport.live("1.0.1");
        harness.transport.catalogs.put("ru", new LocalazeResponse(304, null, "\"x\"", null));
        harness.transport.serve("az", Fixtures.catalog("catalogs/az.json", "1.0.1"));
        LocalazeRuntime runtime = harness.runtime();

        LocalazeFetchStatus status = runtime.refreshNow();

        assertEquals(LocalazeFetchOutcome.UP_TO_DATE, runtime.status().languages().get("ru").outcome());
        assertEquals(LocalazeFetchOutcome.APPLIED, status.outcome());
        assertEquals("1.0.0", runtime.version("ru"));
    }

    @Test
    @Conformance("fetch.sends-api-key")
    void sendsTheKeyAndNothingElseIdentifying() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/patch-1.0.1-ru.json"));
        harness.runtime().refreshNow();

        assertFalse(harness.transport.requests.isEmpty());
        for (FakeTransport.Request request : harness.transport.requests) {
            assertEquals("demo-key", request.headers().get("X-Localaze-Key"));
            assertFalse(request.url().contains("project"), request.url());
            assertFalse(request.url().contains("environment"), request.url());
            assertFalse(request.url().contains("demo-key"), request.url());
        }
    }

    @Test
    @Conformance("fetch.version-endpoint-reports-its-status")
    void versionStatusIsReported() {
        Harness harness = new Harness();
        harness.transport.version = new LocalazeResponse(401, "{}", null, null);
        LocalazeFetchStatus status = harness.runtime().refreshNow();

        assertEquals(LocalazeFetchOutcome.FAILED, status.outcome());
        assertTrue(harness.reported("/api/v1/read/version returned 401"), harness.diagnostics.toString());
    }

    @Test
    @Conformance("fetch.pinned-version")
    void pinnedVersionIsWhatIsRequested() {
        Harness harness = new Harness();
        harness.config.pinnedVersion("1.0.1");
        harness.transport.release("9.9.9", Fixtures.read("updates/patch-1.0.1-ru.json"));
        harness.transport.serve("az", Fixtures.catalog("catalogs/az.json", "1.0.1"));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        assertEquals("1.0.1", runtime.version("ru"));
        assertTrue(harness.transport.urls().stream().noneMatch(url -> url.endsWith("/version")));
        assertTrue(harness.transport.urls().stream().allMatch(url -> url.contains("version=1.0.1")));
    }

    @Test
    @Conformance("fetch.nothing-written-before-signature-passes")
    void refusedCatalogIsNeverWritten() {
        Harness harness = new Harness();
        harness.transport.release("1.0.2", Fixtures.read("updates/retyped-1.0.2-ru.json"));
        harness.runtime().refreshNow();

        assertFalse(harness.storage.writes.contains(harness.cacheKey("ru")));
        assertTrue(harness.storage.writes.contains(harness.cacheKey("az")));
    }

    @Test
    @Conformance("fetch.catalog-version-must-match")
    void catalogMustBeTheAcceptedVersion() {
        Harness harness = new Harness();
        harness.transport.release("1.0.1", Fixtures.read("updates/minor-1.1.0-ru.json"));
        LocalazeRuntime runtime = harness.runtime();

        runtime.refreshNow();

        LocalazeFetchStatus ru = runtime.status().languages().get("ru");
        assertEquals(LocalazeFetchOutcome.FAILED, ru.outcome());
        assertTrue(ru.detail().contains("1.1.0") && ru.detail().contains("1.0.1"), ru.detail());
        assertTrue(harness.transport.urls().stream().filter(u -> u.contains("/translations/ru"))
                .allMatch(u -> u.contains("version=1.0.1")));
        assertEquals("1.0.0", runtime.version("ru"));
        assertFalse(harness.storage.writes.contains(harness.cacheKey("ru")));
    }

    @Test
    @Conformance("fetch.cross-origin-redirect-refused")
    void crossOriginRedirectRefused() throws IOException {
        AtomicInteger elsewhere = new AtomicInteger();
        HttpServer other = server();
        other.createContext("/", exchange -> {
            elsewhere.incrementAndGet();
            respond(exchange, 200, "{}");
        });
        HttpServer origin = server();
        String target = "http://127.0.0.1:" + other.getAddress().getPort() + "/stolen";
        origin.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Location", target);
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        try {
            LocalazeResponse response = new LocalazeHttpTransport(Duration.ofSeconds(5))
                    .get(url(origin, "/api/v1/read/version"), Map.of("X-Localaze-Key", "secret"));
            assertEquals(0, response.status());
            assertTrue(response.error().contains("another origin"), response.error());
            assertEquals(0, elsewhere.get());
        } finally {
            origin.stop(0);
            other.stop(0);
        }
    }

    @Test
    void sameOriginRedirectFollowed() throws IOException {
        HttpServer server = server();
        server.createContext("/moved", exchange -> respond(exchange, 200, "{\"version\":\"1.0.0\"}"));
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Location", "/moved");
            exchange.sendResponseHeaders(301, -1);
            exchange.close();
        });
        try {
            LocalazeResponse response = new LocalazeHttpTransport(Duration.ofSeconds(5)).get(url(server, "/start"), Map.of());
            assertEquals(200, response.status());
            assertEquals("{\"version\":\"1.0.0\"}", response.body());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @Conformance("fetch.body-capped")
    void bodyIsCapped() throws IOException {
        byte[] large = new byte[LocalazeHttpTransport.MAX_BODY_BYTES + 1];
        java.util.Arrays.fill(large, (byte) 'a');
        HttpServer server = server();
        server.createContext("/declared", exchange -> {
            exchange.sendResponseHeaders(200, large.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(large);
            } catch (IOException closedEarly) {
                // The client stopped reading, which is the point.
            }
        });
        server.createContext("/chunked", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(large);
            } catch (IOException closedEarly) {
                // The client stopped reading, which is the point.
            }
        });
        try {
            LocalazeHttpTransport transport = new LocalazeHttpTransport(Duration.ofSeconds(10));
            for (String path : new String[] {"/declared", "/chunked"}) {
                LocalazeResponse response = transport.get(url(server, path), Map.of());
                assertEquals(0, response.status(), path);
                assertNotNull(response.error(), path);
                assertTrue(response.error().contains("5 MiB"), response.error());
            }
        } finally {
            server.stop(0);
        }
    }

    static HttpServer server() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        return server;
    }

    static String url(HttpServer server, String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
