package com.example.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** A Localaze server that can misbehave in every way a real one might. */
final class Stub implements AutoCloseable {

    static final Path FIXTURES = Path.of(System.getProperty("localaze.contract"), "fixtures");

    enum Mode { RELEASE, ERROR, UNAUTHORIZED, SLOW, HANG, MALFORMED, OVERSIZED, REDIRECT_AWAY }

    final AtomicInteger requests = new AtomicInteger();
    final CountDownLatch firstRequest = new CountDownLatch(1);
    final List<String> keys = new CopyOnWriteArrayList<>();
    final Map<String, String> catalogs = new ConcurrentHashMap<>();
    volatile Mode mode = Mode.RELEASE;
    volatile String live = "1.0.0";
    private final HttpServer server;

    Stub() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task, "stub");
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", this::handle);
        server.start();
    }

    static String fixture(String path) {
        try {
            return Files.readString(FIXTURES.resolve(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every language at {@code version}: ru from {@code ru}, az the fixture re-versioned. */
    Stub release(String version, String ru) {
        live = version;
        catalogs.put("ru", ru);
        catalogs.put("az", fixture("catalogs/az.json").replace("\"version\": \"1.0.0\"", "\"version\": \"" + version + "\""));
        return this;
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        requests.incrementAndGet();
        firstRequest.countDown();
        String key = exchange.getRequestHeaders().getFirst("X-Localaze-Key");
        if (key != null) keys.add(key);
        String path = exchange.getRequestURI().getPath();
        switch (mode) {
            case ERROR -> send(exchange, 500, "{\"detail\":\"Internal error\"}");
            case UNAUTHORIZED -> send(exchange, 401, "{\"detail\":\"A valid key is required.\"}");
            case SLOW -> {
                pause(5_000);
                send(exchange, 200, "{\"version\":\"1.0.1\"}");
            }
            case HANG -> {
                pause(30_000);
                send(exchange, 200, "{\"version\":\"1.0.1\"}");
            }
            case MALFORMED -> send(exchange, 200, path.endsWith("/version") ? "{\"version\":\"1.0.1\"}" : "{\"version\": \"1.0.1\", \"messages\": {");
            case OVERSIZED -> send(exchange, 200, "{\"version\":\"1.0.1\",\"padding\":\"" + "x".repeat(6 * 1024 * 1024) + "\"}");
            case REDIRECT_AWAY -> {
                exchange.getResponseHeaders().add("Location", "http://localhost:" + server.getAddress().getPort() + path);
                send(exchange, 302, "");
            }
            case RELEASE -> {
                if (path.endsWith("/api/v1/read/version")) {
                    send(exchange, 200, "{\"version\":\"" + live + "\"}");
                } else {
                    String catalog = catalogs.get(path.substring(path.lastIndexOf('/') + 1));
                    send(exchange, catalog == null ? 404 : 200, catalog == null ? "{}" : catalog);
                }
            }
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        } catch (IOException clientGone) {
            // The client timed out or refused the body; that is the point of some modes.
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
