package dev.sharpy.localaze.generator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import dev.sharpy.localaze.server.LocalazeResponse;
import dev.sharpy.localaze.server.LocalazeTransport;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code java -jar localaze-java-generator.jar} as a build runs it, in process: real files, a real server. */
class CommandTest {

    @TempDir
    Path directory;

    private record Run(int status, String stdout, String stderr) {}

    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final List<Map<String, String>> headers = Collections.synchronizedList(new ArrayList<>());

    /** Records every request and answers as the fixture server would. */
    private final LocalazeTransport recording = (url, sent) -> {
        requests.add(url);
        headers.add(sent);
        if (url.contains("/manifest")) return new LocalazeResponse(200, Fixtures.read("manifest.json"), null, null);
        String language = url.substring(url.lastIndexOf('/') + 1, url.indexOf('?'));
        return new LocalazeResponse(200, Fixtures.read("catalogs/" + language + ".json"), null, null);
    };

    private Run generate(String environmentKey, LocalazeTransport transport, String... arguments) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = Main.run(List.of(arguments), environmentKey, transport,
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Run(status, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private Run generate(String... arguments) {
        return generate(null, recording, arguments);
    }

    private String[] outputs(String... more) {
        List<String> all = new ArrayList<>(List.of(
                "--package", "dev.sharpy.localaze.golden",
                "--out", directory.resolve("src/Localaze.java").toString(),
                "--assets", directory.resolve("resources/localaze").toString()));
        all.addAll(List.of(more));
        return all.toArray(String[]::new);
    }

    private String[] offline(String... more) {
        List<String> all = new ArrayList<>(List.of(
                "--manifest", Fixtures.FIXTURES.resolve("manifest.json").toString(),
                "--catalogs", Fixtures.FIXTURES.resolve("catalogs").toString()));
        all.addAll(List.of(outputs(more)));
        return all.toArray(String[]::new);
    }

    private void assertNothingWritten() {
        assertFalse(Files.exists(directory.resolve("src")), "no source");
        assertFalse(Files.exists(directory.resolve("resources")), "no catalogs");
    }

    @Test
    @Conformance("generator.catalogs-written")
    void writesTheGoldenSourceAndEveryCatalogByteForByte() throws IOException {
        Run run = generate(offline());
        assertEquals(0, run.status(), run.stderr());
        assertEquals(Fixtures.read(Fixtures.GOLDEN), Fixtures.read(directory.resolve("src/Localaze.java")));
        for (String language : List.of("az", "ru")) {
            assertArrayEquals(Files.readAllBytes(Fixtures.FIXTURES.resolve("catalogs/" + language + ".json")),
                    Files.readAllBytes(directory.resolve("resources/localaze/" + language + ".json")), language);
        }
        assertTrue(run.stdout().contains("from 1.0.0 (production): 4 keys, 2 languages"), run.stdout());
        assertEquals(List.of(), requests, "offline makes no request");
    }

    @Test
    void anUnchangedFileIsNotRewritten() throws IOException {
        assertEquals(0, generate(offline()).status());
        Path source = directory.resolve("src/Localaze.java");
        Files.setLastModifiedTime(source, java.nio.file.attribute.FileTime.fromMillis(0));
        assertEquals(0, generate(offline()).status());
        assertEquals(0, Files.getLastModifiedTime(source).toMillis());
    }

    @Test
    void aFailureExitsOneNamesEveryProblemAndWritesNothing() throws IOException {
        Path onlyAz = Files.createDirectories(directory.resolve("only-az"));
        Files.copy(Fixtures.FIXTURES.resolve("catalogs/az.json"), onlyAz.resolve("az.json"));
        Run run = generate(outputs("--manifest", Fixtures.FIXTURES.resolve("manifest.json").toString(),
                "--catalogs", onlyAz.toString()));
        assertEquals(1, run.status());
        assertTrue(run.stderr().contains("Generation failed:\n  - No catalog for language \"ru\"."), run.stderr());
        assertNothingWritten();
    }

    @Test
    void usageErrorsExit64() {
        Run unknown = generate("--nonsense");
        assertEquals(Main.USAGE, unknown.status());
        assertTrue(unknown.stderr().contains("Unknown option \"--nonsense\""));

        Run noPackage = generate("--manifest", "m", "--catalogs", "c");
        assertEquals(Main.USAGE, noPackage.status());
        assertTrue(noPackage.stderr().contains("--package is required"));

        Run badPackage = generate(offline("--package", "dev.new.thing"));
        assertEquals(Main.USAGE, badPackage.status(), "new is a reserved word");

        Run half = generate("--manifest", "m", "--package", "p");
        assertEquals(Main.USAGE, half.status());
        assertTrue(half.stderr().contains("--manifest and --catalogs go together."));

        Run noKey = generate(outputs());
        assertEquals(Main.USAGE, noKey.status());
        assertTrue(noKey.stderr().contains("LOCALAZE_KEY or --key is required"));
        assertEquals(List.of(), requests);
    }

    @Test
    void helpExitsZero() {
        Run run = generate("--help");
        assertEquals(0, run.status());
        assertTrue(run.stdout().contains("--allow-gaps"));
    }

    @Test
    @Conformance("generator.http-base-url-refused")
    void plainHttpIsRefusedBeforeAnyRequest() {
        Run run = generate(outputs("--key", "k", "--base-url", "http://example.com"));
        assertEquals(1, run.status());
        assertTrue(run.stderr().contains("http://example.com"), run.stderr());
        assertEquals(List.of(), requests, "no request was made");
        assertNothingWritten();

        Run local = generate(outputs("--key", "k", "--base-url", "http://localhost:8080"));
        assertEquals(0, local.status(), local.stderr());
        assertTrue(requests.get(0).startsWith("http://localhost:8080/api/v1/read/manifest"), requests.toString());
    }

    @Test
    @Conformance("generator.key-from-env")
    void theKeyComesFromTheEnvironmentUnlessTheOptionGivesOne() {
        assertEquals(0, generate("env-key", recording, outputs()).status());
        assertEquals(3, headers.size());
        assertTrue(headers.stream().allMatch(h -> "env-key".equals(h.get("X-Localaze-Key"))), headers.toString());

        headers.clear();
        assertEquals(0, generate("env-key", recording, outputs("--key", "option-key")).status());
        assertTrue(headers.stream().allMatch(h -> "option-key".equals(h.get("X-Localaze-Key"))), headers.toString());

        assertEquals("option", Generator.resolveKey("option", "environment"));
        assertEquals("environment", Generator.resolveKey("", "environment"));
        assertNull(Generator.resolveKey(null, ""));
    }

    @Test
    void anUnreachableServerIsAFailureNotACrash() {
        Run run = generate(null, (url, sent) -> LocalazeResponse.failed("connection refused"),
                outputs("--key", "k", "--base-url", "http://127.0.0.1:9"));
        assertEquals(1, run.status());
        assertTrue(run.stderr().contains("Could not reach http://127.0.0.1:9: connection refused"), run.stderr());

        Run thrown = generate(null, (url, sent) -> {
            throw new IllegalStateException("boom");
        }, outputs("--key", "k"));
        assertEquals(1, thrown.status(), "a transport that throws is a failure, not a crash");
        assertNothingWritten();
    }

    // ---- Online, against a real server and the real transport ----------------------------------

    private int manifestStatus = 200;

    private void serve(IntConsumer block) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            int status;
            String body;
            String path = exchange.getRequestURI().getPath();
            if (!"good-key".equals(exchange.getRequestHeaders().getFirst("X-Localaze-Key"))) {
                status = 401;
                body = "{\"detail\":\"A valid key is required.\"}";
            } else if (path.equals("/api/v1/read/manifest")) {
                status = manifestStatus;
                body = manifestStatus == 200 ? Fixtures.read("manifest.json")
                        : "{\"detail\":\"Release 1.0.0 cannot back generated code.\",\"gaps\":[\"inbox.unread is missing in az\"]}";
            } else {
                status = 200;
                body = Fixtures.read("catalogs/" + path.substring(path.lastIndexOf('/') + 1) + ".json");
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream response = exchange.getResponseBody()) {
                response.write(bytes);
            }
        });
        server.start();
        try {
            block.accept(server.getAddress().getPort());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fetchesTheManifestThenCatalogsPinnedToItsVersion() throws IOException {
        serve(port -> {
            Run run = generate(null, Generator.defaultTransport(),
                    outputs("--key", "good-key", "--base-url", "http://127.0.0.1:" + port + "/"));
            assertEquals(0, run.status(), run.stderr());
            assertEquals(Fixtures.read(Fixtures.GOLDEN), Fixtures.read(directory.resolve("src/Localaze.java")));
            assertEquals(List.of(
                    "/api/v1/read/manifest?strict=true",
                    "/api/v1/read/translations/az?format=resolved&version=1.0.0",
                    "/api/v1/read/translations/ru?format=resolved&version=1.0.0"), requests);
        });
    }

    @Test
    void aPinnedVersionAndAllowGapsReachTheManifestRequest() throws IOException {
        serve(port -> {
            Run run = generate(null, Generator.defaultTransport(), outputs("--key", "good-key",
                    "--base-url", "http://127.0.0.1:" + port, "--version", "1.0.0", "--allow-gaps"));
            assertEquals(0, run.status(), run.stderr());
            assertEquals("/api/v1/read/manifest?version=1.0.0&strict=false", requests.get(0));
        });
    }

    @Test
    void aWrongKeySaysSo() throws IOException {
        serve(port -> {
            Run run = generate(null, Generator.defaultTransport(),
                    outputs("--key", "wrong-key", "--base-url", "http://127.0.0.1:" + port));
            assertEquals(1, run.status());
            assertTrue(run.stderr().contains("/api/v1/read/manifest returned 401: A valid key is required. Check the integration key."),
                    run.stderr());
            assertNothingWritten();
        });
    }

    @Test
    void aRefusedReleasePrintsEveryGapTheServerNamed() throws IOException {
        manifestStatus = 422;
        serve(port -> {
            Run run = generate(null, Generator.defaultTransport(),
                    outputs("--key", "good-key", "--base-url", "http://127.0.0.1:" + port));
            assertEquals(1, run.status());
            assertTrue(run.stderr().contains("returned 422: Release 1.0.0 cannot back generated code."), run.stderr());
            assertTrue(run.stderr().contains("  - inbox.unread is missing in az"), run.stderr());
            assertNothingWritten();
        });
    }

    @Test
    void aCatalogPathOutsideTheAssetsIsRefused() throws IOException {
        Path assets = Files.createDirectories(directory.resolve("assets"));
        assertEquals(assets.toFile().getCanonicalFile().toPath().resolve("az.json"), Generator.catalogFile(assets, "az"));
        assertNull(Generator.catalogFile(assets, "../escaped"));
        assertNull(Generator.catalogFile(assets, "nested/az"));
        assertNull(Generator.catalogFile(assets, "/etc/passwd"));
    }

    @Test
    void packageNames() {
        assertTrue(Generator.isPackageName("com.example.i18n"));
        assertTrue(Generator.isPackageName("a"));
        assertFalse(Generator.isPackageName(null));
        assertFalse(Generator.isPackageName(""));
        assertFalse(Generator.isPackageName("com..example"));
        assertFalse(Generator.isPackageName("com.example."));
        assertFalse(Generator.isPackageName("com.1example"));
        assertFalse(Generator.isPackageName("com.int"));
        assertFalse(Generator.isPackageName("com/example"));
    }
}
