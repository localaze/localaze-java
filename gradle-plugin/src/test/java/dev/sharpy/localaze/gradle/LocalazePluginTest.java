package dev.sharpy.localaze.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The plugin applied to a real sample project and run by a real Gradle, through TestKit. */
class LocalazePluginTest {

    static final Path FIXTURES = Path.of(System.getProperty("localaze.contract"), "fixtures");
    static final String REPOSITORY = System.getProperty("localaze.repository");
    static final String VERSION = System.getProperty("localaze.version");

    @TempDir
    Path project;

    private String group = "group = \"com.example\"";
    private String extension = "";

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private void write(String path, String content) throws IOException {
        Path file = project.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    @BeforeEach
    void sample() throws IOException {
        write("settings.gradle.kts", """
                rootProject.name = "sample"
                buildCache { local { directory = file("build-cache") } }
                """);
        write("src/main/java/com/example/App.java", """
                package com.example;

                import com.example.localaze.Localaze;
                import dev.sharpy.localaze.server.LocalazeConfig;
                import dev.sharpy.localaze.server.LocalazeGenerated;
                import dev.sharpy.localaze.server.LocalazeRuntime;

                public final class App {
                    public static void main(String[] args) {
                        LocalazeConfig config = LocalazeConfig.builder("k").refresh(false)
                                .onDiagnostic((message, error) -> System.out.println("diagnostic=" + message)).build();
                        try (LocalazeRuntime runtime = LocalazeRuntime.create(Localaze.RELEASE, config)) {
                            Localaze t = Localaze.of(runtime);
                            System.out.println(t.forLocale("az").authWelcome("Ayan"));
                            System.out.println("ru-ok=" + t.forLocale("ru_RU").inboxUnread(21)
                                    .equals("\\u0423 \\u0432\\u0430\\u0441 21 \\u0441\\u043e\\u043e\\u0431\\u0449\\u0435\\u043d\\u0438\\u0435"));
                            System.out.println("registrations=" + LocalazeGenerated.find(App.class.getClassLoader()).size());
                        }
                    }
                }
                """);
    }

    private void buildScript() throws IOException {
        write("build.gradle.kts", """
                plugins {
                    application
                    id("com.localaze")
                }
                %s
                repositories { maven { url = uri("%s") } }
                dependencies { implementation("com.localaze:localaze-java:%s") }
                tasks.withType<JavaCompile>().configureEach {
                    options.release.set(17)
                    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
                }
                application { mainClass.set("com.example.App") }
                localaze {
                %s
                }
                """.formatted(group, REPOSITORY.replace("\\", "/"), VERSION, extension));
    }

    private void saveFixtureRelease() throws IOException {
        write("src/main/localaze/manifest.json", read(FIXTURES.resolve("manifest.json")));
        for (String language : List.of("az", "ru")) {
            write("src/main/localaze/catalogs/" + language + ".json", read(FIXTURES.resolve("catalogs/" + language + ".json")));
        }
    }

    private GradleRunner gradle(Map<String, String> environment, String... arguments) throws IOException {
        buildScript();
        List<String> all = new ArrayList<>(List.of(arguments));
        all.add("--stacktrace");
        Map<String, String> env = new HashMap<>(System.getenv());
        env.remove("LOCALAZE_KEY");
        env.putAll(environment);
        return GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath().withArguments(all)
                .withEnvironment(env).forwardOutput();
    }

    private BuildResult build(String... arguments) throws IOException {
        return gradle(Map.of(), arguments).build();
    }

    private BuildResult fail(String... arguments) throws IOException {
        return gradle(Map.of(), arguments).buildAndFail();
    }

    @Test
    void generatesCompilesAndRunsOfflineAndIsUpToDateWithTheConfigurationCache() throws IOException {
        saveFixtureRelease();
        BuildResult first = build("run", "--configuration-cache");
        assertEquals(TaskOutcome.SUCCESS, first.task(":generateLocalaze").getOutcome());
        assertTrue(first.getOutput().contains("Xos geldiniz, Ayan"), first.getOutput());
        assertTrue(first.getOutput().contains("ru-ok=true"), "rendered from the bundled catalog");
        assertTrue(first.getOutput().contains("registrations=1"), "registered for ServiceLoader");
        assertFalse(first.getOutput().contains("diagnostic="), "the bundled catalogs were found");
        assertTrue(Files.isRegularFile(project.resolve("build/generated/sources/localaze/java/main/com/example/localaze/Localaze.java")));
        assertTrue(Files.isRegularFile(project.resolve("build/resources/main/localaze/ru.json")), "packaged with the resources");
        assertFalse(first.getOutput().contains("Localaze: The Localaze plugin is"), "the runtime is the plugin's version");

        BuildResult second = build("run", "--configuration-cache");
        assertTrue(second.getOutput().contains("Reusing configuration cache."), second.getOutput());
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":generateLocalaze").getOutcome());
    }

    @Test
    void isRestoredFromTheBuildCache() throws IOException {
        saveFixtureRelease();
        assertEquals(TaskOutcome.SUCCESS, build("compileJava", "--build-cache").task(":generateLocalaze").getOutcome());
        build("clean");
        assertEquals(TaskOutcome.FROM_CACHE, build("compileJava", "--build-cache").task(":generateLocalaze").getOutcome());
    }

    @Test
    void aChangedReleaseRegenerates() throws IOException {
        saveFixtureRelease();
        build("compileJava");
        write("src/main/localaze/catalogs/az.json", read(FIXTURES.resolve("catalogs/az.json")).replace("Cixis", "Cixmaq"));
        assertEquals(TaskOutcome.SUCCESS, build("compileJava").task(":generateLocalaze").getOutcome());
        assertTrue(read(project.resolve("build/generated/resources/localaze/main/localaze/az.json")).contains("Cixmaq"));
    }

    @Test
    void aMissingTranslationFailsTheBuildNamingIt() throws IOException {
        saveFixtureRelease();
        write("src/main/localaze/catalogs/ru.json", read(FIXTURES.resolve("catalogs/ru.json"))
                .replace("\"auth.sign_out\"", "\"auth.signed_out\""));
        BuildResult result = fail("compileJava");
        assertTrue(result.getOutput().contains("auth.sign_out is missing in ru."), result.getOutput());
    }

    @Test
    void withNothingSavedTheBuildSaysWhatToRun() throws IOException {
        BuildResult result = fail("compileJava");
        assertTrue(result.getOutput().contains("No saved release at "), result.getOutput());
        assertTrue(result.getOutput().contains("gradle localazePull"), result.getOutput());
    }

    @Test
    void withNoGroupThePackageMustBeNamed() throws IOException {
        saveFixtureRelease();
        group = "";
        BuildResult result = fail("compileJava");
        assertTrue(result.getOutput().contains("Set packageName"), result.getOutput());

        extension = "packageName = \"com.example.localaze\"";
        assertEquals(TaskOutcome.SUCCESS, build("compileJava").task(":generateLocalaze").getOutcome());
    }

    // ---- Against a server ---------------------------------------------------------------------------

    private String liveVersion = "1.0.0";

    private HttpServer server() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            int status = 200;
            String body;
            if (!"good-key".equals(exchange.getRequestHeaders().getFirst("X-Localaze-Key"))) {
                status = 401;
                body = "{\"detail\":\"A valid key is required.\"}";
            } else if (path.endsWith("/manifest")) {
                body = read(FIXTURES.resolve("manifest.json")).replace("\"version\": \"1.0.0\"", "\"version\": \"" + liveVersion + "\"");
            } else {
                body = read(FIXTURES.resolve("catalogs/" + path.substring(path.lastIndexOf('/') + 1) + ".json"));
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return server;
    }

    @Test
    void pullSavesTheReleaseAndOutdatedComparesIt() throws IOException {
        HttpServer server = server();
        try {
            extension = "baseUrl = \"http://127.0.0.1:" + server.getAddress().getPort() + "\"";
            Map<String, String> key = Map.of("LOCALAZE_KEY", "good-key");

            BuildResult pulled = gradle(key, "localazePull", "--configuration-cache").build();
            assertTrue(pulled.getOutput().contains("First pull: 1.0.0 (production), 4 keys in az, ru."), pulled.getOutput());
            assertEquals(read(FIXTURES.resolve("manifest.json")), read(project.resolve("src/main/localaze/manifest.json")));
            assertEquals(TaskOutcome.SUCCESS, build("compileJava").task(":generateLocalaze").getOutcome());

            BuildResult current = gradle(key, "localazeOutdated").build();
            assertTrue(current.getOutput().contains("Up to date: the saved release is the live 1.0.0."), current.getOutput());

            liveVersion = "2.0.0";
            BuildResult major = gradle(key, "localazeOutdated").build();
            assertTrue(major.getOutput().contains("is a newer major than the saved 1.0.0"), major.getOutput());

            extension += "\nfailIfOutdated = true";
            BuildResult gated = gradle(key, "localazeOutdated").buildAndFail();
            assertTrue(gated.getOutput().contains("A service built from 1.x refuses every 2.x update"), gated.getOutput());

            BuildResult wrongKey = gradle(Map.of("LOCALAZE_KEY", "wrong-key"), "localazePull").buildAndFail();
            assertTrue(wrongKey.getOutput().contains("returned 401"), wrongKey.getOutput());

            BuildResult noKey = fail("localazePull");
            assertTrue(noKey.getOutput().contains("set the LOCALAZE_KEY environment variable"), noKey.getOutput());

            assertNoFileContains(project, "good-key");
        } finally {
            server.stop(0);
        }
    }

    private static void assertNoFileContains(Path root, String secret) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).filter(f -> !f.toString().contains("/.gradle/")).toList()) {
                byte[] bytes = Files.readAllBytes(file);
                assertFalse(new String(bytes, StandardCharsets.ISO_8859_1).contains(secret), file + " holds the key");
            }
        }
    }
}
