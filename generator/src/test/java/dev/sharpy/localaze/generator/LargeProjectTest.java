package dev.sharpy.localaze.generator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sharpy.localaze.server.LocalazeConfig;
import dev.sharpy.localaze.server.LocalazeRelease;
import dev.sharpy.localaze.server.LocalazeRuntime;
import dev.sharpy.localaze.server.LocalazeStorage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Twenty thousand keys in three languages, generated, compiled and loaded: the
 * evidence that a large project fits a class file's limits. A string constant
 * holds 65,535 bytes, a method 64 KB of bytecode, and a class 65,535
 * constant-pool entries; this passes only if the generator respects all three.
 */
class LargeProjectTest {

    static final int KEYS = 20_000;
    static final List<String> LANGUAGES = List.of("az", "ru", "en");

    @TempDir
    Path directory;

    private static Map<String, Object> message(int index, String language) {
        // Cyrillic for ru, so its constants carry two-byte characters, the way real catalogs do.
        String word = language.equals("ru") ? "Текст" : "Text";
        Map<String, Object> message = new LinkedHashMap<>();
        switch (index % 4) {
            case 0 -> {
                message.put("selectors", List.of());
                message.put("params", List.of());
                message.put("variants", Map.of("*", List.of(Map.of("text", word + " " + index))));
            }
            case 1 -> {
                message.put("selectors", List.of());
                message.put("params", List.of(Fixtures.param("name", "STRING")));
                message.put("variants", Map.of("*", List.of(Map.of("text", word + " "), Map.of("var", "name", "type", "STRING"))));
            }
            case 2 -> {
                message.put("selectors", List.of("count"));
                message.put("params", List.of(Fixtures.param("count", "NUMBER")));
                Map<String, Object> variants = new LinkedHashMap<>();
                variants.put("one", List.of(Map.of("var", "count", "type", "NUMBER"), Map.of("text", " " + word)));
                variants.put("*", List.of(Map.of("var", "count", "type", "NUMBER"), Map.of("text", " " + word + "s")));
                message.put("variants", variants);
            }
            default -> {
                message.put("selectors", List.of());
                message.put("params", List.of(Fixtures.param("when", "DATETIME"), Fixtures.param("who", "STRING")));
                message.put("variants", Map.of("*", List.of(Map.of("var", "who", "type", "STRING"),
                        Map.of("text", " " + word + " "), Map.of("var", "when", "type", "DATETIME"))));
            }
        }
        return message;
    }

    private static Map<String, Object> key(int index) {
        List<Map<String, Object>> params = switch (index % 4) {
            case 0 -> List.of();
            case 1 -> List.of(Fixtures.param("name", "STRING"));
            case 2 -> List.of(Fixtures.param("count", "NUMBER"));
            default -> List.of(Fixtures.param("when", "DATETIME"), Fixtures.param("who", "STRING"));
        };
        return Fixtures.key("feature" + (index / 100) + ".screen_" + index, params, index % 4 == 2);
    }

    @Test
    void twentyThousandKeysInThreeLanguagesCompileAndRender() throws Exception {
        Map<String, Object> manifest = Fixtures.json(Fixtures.read("manifest.json"));
        manifest.put("languages", LANGUAGES);
        Map<String, Object> rules = new LinkedHashMap<>(Fixtures.object(manifest.get("pluralRules")));
        rules.put("en", Map.of("one", "i == 1 && v == 0"));
        manifest.put("pluralRules", rules);
        List<Object> keys = new ArrayList<>();
        for (int i = 0; i < KEYS; i++) keys.add(key(i));
        manifest.put("keys", keys);

        Map<String, String> catalogs = new LinkedHashMap<>();
        for (String language : LANGUAGES) {
            Map<String, Object> messages = new LinkedHashMap<>();
            for (int i = 0; i < KEYS; i++) messages.put("feature" + (i / 100) + ".screen_" + i, message(i, language));
            Map<String, Object> catalog = new LinkedHashMap<>();
            catalog.put("environment", "production");
            catalog.put("version", "1.0.0");
            catalog.put("language", language);
            catalog.put("messages", messages);
            catalogs.put(language, Fixtures.text(catalog));
        }

        Plan.Result planned = Fixtures.plan(manifest, catalogs, false);
        assertEquals(List.of(), planned.problems());
        String source = JavaEmitter.emit(planned.plan(), "large");
        Path file = directory.resolve("src/large/Localaze.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, source, StandardCharsets.UTF_8);
        Path classes = Files.createDirectories(directory.resolve("classes"));

        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int status = javac.run(null, null, errors, "--release", "17", "-Xlint:all", "-Werror", "-proc:none",
                "-encoding", "US-ASCII", "-classpath", System.getProperty("java.class.path"),
                "-d", classes.toString(), file.toString());
        String reported = errors.toString(StandardCharsets.UTF_8);
        assertEquals(0, status, reported.length() > 4000 ? reported.substring(0, 4000) : reported);
        assertTrue(reported.isEmpty(), "no warnings: " + reported);

        try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL()}, getClass().getClassLoader())) {
            Class<?> type = loader.loadClass("large.Localaze");
            LocalazeRelease release = (LocalazeRelease) type.getField("RELEASE").get(null);
            assertEquals(LANGUAGES, release.supportedLocales());
            try (LocalazeRuntime runtime = LocalazeRuntime.create(release,
                    LocalazeConfig.builder("k").storage(LocalazeStorage.none()).refresh(false).build())) {
                Object t = type.getMethod("of", LocalazeRuntime.class).invoke(null, runtime);
                Object ru = type.getMethod("forLocale", String.class).invoke(t, "ru");
                Object en = type.getMethod("forLocale", String.class).invoke(t, "en");
                int last = KEYS - 4;
                assertEquals("Текст " + last,
                        type.getMethod("feature" + (last / 100) + "Screen" + last).invoke(ru));
                int plural = KEYS - 2;
                assertEquals("1 Text", type.getMethod("feature" + (plural / 100) + "Screen" + plural, Number.class).invoke(en, 1));
                assertEquals("3 Texts", type.getMethod("feature" + (plural / 100) + "Screen" + plural, Number.class).invoke(en, 3));
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
