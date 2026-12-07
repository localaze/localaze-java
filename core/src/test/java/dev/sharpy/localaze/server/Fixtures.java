package dev.sharpy.localaze.server;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The contract's fixture project, and the release generated code would build
 * from it. The plural rules are written here exactly as the generator emits
 * them for Java: the manifest's conditions, unchanged, over double operands.
 */
final class Fixtures {

    private Fixtures() {}

    static final Path CONTRACT = Path.of(System.getProperty("localaze.contract", "../contract"));

    static Path path(String fixture) {
        return CONTRACT.resolve("fixtures").resolve(fixture);
    }

    static String read(String fixture) {
        try {
            return Files.readString(path(fixture), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object value) {
        return (List<Object>) value;
    }

    /** A fixture catalog with its version replaced and {@code edit} applied to its messages. */
    static String catalog(String fixture, String version, Consumer<Map<String, Object>> edit) {
        Map<String, Object> catalog = object(read(fixture));
        catalog.put("version", version);
        edit.accept(map(catalog.get("messages")));
        return TestJson.write(catalog);
    }

    static String catalog(String fixture, String version) {
        return catalog(fixture, version, messages -> {});
    }

    /** Replaces the text of a message whose only variant is one text part. */
    static void text(Map<String, Object> messages, String key, String text) {
        Map<String, Object> variants = map(map(messages.get(key)).get("variants"));
        variants.put("*", List.of(new LinkedHashMap<>(Map.of("text", text))));
    }

    static String plural(String language, double value) {
        if (!Double.isFinite(value) || Math.abs(value) >= 1e15) return null;
        double n = Math.abs(value);
        double i = Math.floor(n);
        double v = n == i ? 0 : 1;
        switch (language) {
            case "az":
                if (n == 1) return "one";
                return null;
            case "ru":
                if ((v == 0 && ((i % 10) >= 2 && (i % 10) <= 4) && !(((i % 100) >= 12 && (i % 100) <= 14)))) return "few";
                if (((v == 0 && (i % 10) == 0) || (v == 0 && ((i % 10) >= 5 && (i % 10) <= 9))
                        || (v == 0 && ((i % 100) >= 11 && (i % 100) <= 14)))) return "many";
                if ((v == 0 && (i % 10) == 1 && !((i % 100) == 11))) return "one";
                return null;
            default:
                return null;
        }
    }

    static LocalazeSignature signature(String... extraKeys) {
        LocalazeSignature.Builder builder = LocalazeSignature.builder();
        for (Object entry : list(object(read("manifest.json")).get("keys"))) {
            Map<String, Object> key = map(entry);
            List<String> params = new ArrayList<>();
            for (Object param : list(key.get("params"))) {
                params.add((String) map(param).get("name"));
                params.add((String) map(param).get("type"));
            }
            builder.key((String) key.get("key"), params.toArray(String[]::new));
        }
        for (String extra : extraKeys) builder.key(extra);
        return builder.build();
    }

    static LocalazeRelease release(String... extraKeys) {
        Map<String, Object> manifest = object(read("manifest.json"));
        return LocalazeRelease.builder()
                .supportedLocales(List.of("az", "ru"))
                .sourceLocale((String) manifest.get("sourceLanguage"))
                .generatedFrom((String) manifest.get("version"))
                .contentHash((String) manifest.get("contentHash"))
                .signature(signature(extraKeys))
                .pluralRules(Fixtures::plural)
                .compiledIn(language -> read("catalogs/" + language + ".json"))
                .build();
    }
}
