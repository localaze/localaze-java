package dev.sharpy.localaze.generator;

import dev.sharpy.localaze.server.GeneratorSupport;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The contract's fixture project, and enough JSON to rebuild a fixture after changing it. */
public final class Fixtures {

    private Fixtures() {}

    public static final Path CONTRACT = Path.of(System.getProperty("localaze.contract"));
    public static final Path FIXTURES = CONTRACT.resolve("fixtures");
    public static final Path GOLDEN = Path.of(System.getProperty("localaze.golden"));

    public static String read(String path) {
        return read(FIXTURES.resolve(path));
    }

    public static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The fixture catalogs, as served. */
    public static Map<String, String> catalogs() {
        Map<String, String> catalogs = new LinkedHashMap<>();
        catalogs.put("az", read("catalogs/az.json"));
        catalogs.put("ru", read("catalogs/ru.json"));
        return catalogs;
    }

    /** A mutable copy of a JSON object. */
    public static Map<String, Object> json(String text) {
        return object(copy(GeneratorSupport.parseJson(text)));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Object value) {
        return (List<Object>) value;
    }

    private static Object copy(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put((String) k, copy(v)));
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            list.forEach(v -> out.add(copy(v)));
            return out;
        }
        return value;
    }

    /** JSON text for {@code value}. */
    public static String text(Object value) {
        if (value == null) return "null";
        if (value instanceof String string) return string(string);
        if (value instanceof Double number && number == Math.rint(number) && !number.isInfinite()) {
            return Long.toString(number.longValue());
        }
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof Map<?, ?> map) {
            return map.entrySet().stream()
                    .map(e -> text(e.getKey()) + ":" + text(e.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
        }
        if (value instanceof List<?> list) {
            return list.stream().map(Fixtures::text).collect(Collectors.joining(",", "[", "]"));
        }
        throw new IllegalArgumentException("Cannot write " + value);
    }

    /** A JSON string holding every character as itself, escaping only what JSON requires. */
    private static String string(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }

    /** The fixture manifest with {@code entry} appended to its keys. */
    public static Map<String, Object> withKey(Map<String, Object> entry) {
        Map<String, Object> manifest = json(read("manifest.json"));
        List<Object> keys = new ArrayList<>(list(manifest.get("keys")));
        keys.add(entry);
        manifest.put("keys", keys);
        return manifest;
    }

    /** A fixture catalog with {@code key} set to {@code message}. */
    public static String catalog(String language, String key, Object message) {
        Map<String, Object> catalog = json(read("catalogs/" + language + ".json"));
        object(catalog.get("messages")).put(key, message);
        return text(catalog);
    }

    /** Both fixture catalogs with {@code key} set to {@code message}. */
    public static Map<String, String> bothWith(String key, Object message) {
        return Map.of("az", catalog("az", key, message), "ru", catalog("ru", key, message));
    }

    /** The ru fixture catalog without {@code key}. */
    public static String ruWithout(String key) {
        Map<String, Object> ru = json(read("catalogs/ru.json"));
        object(ru.get("messages")).remove(key);
        return text(ru);
    }

    /** A message with no parameters and one variant. */
    public static Map<String, Object> simple(String text) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("selectors", List.of());
        message.put("params", List.of());
        message.put("variants", Map.of("*", List.of(Map.of("text", text))));
        return message;
    }

    /** A manifest key entry. */
    public static Map<String, Object> key(String key, List<Map<String, Object>> params, boolean selects) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("key", key);
        entry.put("params", params);
        entry.put("selects", selects);
        return entry;
    }

    public static Map<String, Object> param(String name, String type) {
        Map<String, Object> param = new LinkedHashMap<>();
        param.put("name", name);
        param.put("type", type);
        return param;
    }

    public static Plan.Result plan(Map<String, Object> manifest, Map<String, String> catalogs, boolean allowGaps) {
        return Plan.plan(text(manifest), catalogs, allowGaps);
    }

    public static Plan.Result plan() {
        return Plan.plan(read("manifest.json"), catalogs(), false);
    }
}
