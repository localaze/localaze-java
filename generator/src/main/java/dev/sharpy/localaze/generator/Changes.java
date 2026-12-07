package dev.sharpy.localaze.generator;

import dev.sharpy.localaze.server.GeneratorSupport;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * What changed between two releases, classified as the platform classifies a
 * release (LZ-62): the worst change decides, and every change is named, so a
 * reviewer sees why a pull is a major before merging it.
 *
 * <table>
 *   <caption>The classification</caption>
 *   <tr><th>Bump</th><th>Caused by</th></tr>
 *   <tr><td>major</td><td>A key removed. A parameter added, removed, renamed or retyped. A message gaining or
 *       losing selection. A language removed.</td></tr>
 *   <tr><td>minor</td><td>A key added. A language added.</td></tr>
 *   <tr><td>patch</td><td>The text of an existing message changed, in any language, or a translation of it was
 *       added or removed. Each is named apart: reworded, translated, untranslated.</td></tr>
 * </table>
 */
public final class Changes {

    private Changes() {}

    /** How much a change breaks, from nothing to call sites that no longer compile. */
    public enum Bump {
        /** Nothing changed. */
        NONE,
        /** Wording only. */
        PATCH,
        /** Purely additive. */
        MINOR,
        /** Existing call sites stop working. */
        MAJOR;

        @Override
        public String toString() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * One change.
     *
     * @param bump what it does to a consumer
     * @param description what changed, naming the key or language
     */
    public record Change(Bump bump, String description) {}

    /**
     * Every change, worst first.
     *
     * @param bump the worst of them, which is the release's classification
     * @param changes each change, majors first, then in manifest order
     */
    public record Classification(Bump bump, List<Change> changes) {

        /** Copies, so the record cannot change under a caller. */
        public Classification {
            changes = List.copyOf(changes);
        }

        /**
         * One line for a build log, such as
         * {@code 1.4.0 -> 2.0.0 major: inbox.count removed; auth.welcome gained title (STRING)}.
         *
         * @param from the release before
         * @param to the release after
         * @param limit how many changes to name before counting the rest
         * @return the line
         */
        public String summary(String from, String to, int limit) {
            StringBuilder line = new StringBuilder(from).append(" -> ").append(to).append(' ').append(bump);
            if (changes.isEmpty()) return line.append(": no changes").toString();
            line.append(": ");
            for (int i = 0; i < Math.min(limit, changes.size()); i++) {
                if (i > 0) line.append("; ");
                line.append(changes.get(i).description());
            }
            if (changes.size() > limit) line.append("; and ").append(changes.size() - limit).append(" more");
            return line.toString();
        }
    }

    private record Shape(Map<String, String> params, boolean selects) {}

    /**
     * Classifies {@code after} against {@code before}.
     *
     * @param before the previous manifest's JSON
     * @param beforeCatalogs the previous catalogs, by language
     * @param after the new manifest's JSON
     * @param afterCatalogs the new catalogs, by language
     * @return every change, and the worst
     */
    public static Classification between(String before, Map<String, String> beforeCatalogs, String after,
            Map<String, String> afterCatalogs) {
        Map<?, ?> old = object(before);
        Map<?, ?> now = object(after);
        List<Change> changes = new ArrayList<>();

        List<String> oldLanguages = strings(old.get("languages"));
        List<String> newLanguages = strings(now.get("languages"));
        for (String language : oldLanguages) {
            if (!newLanguages.contains(language)) changes.add(new Change(Bump.MAJOR, "language " + language + " removed"));
        }
        for (String language : newLanguages) {
            if (!oldLanguages.contains(language)) changes.add(new Change(Bump.MINOR, "language " + language + " added"));
        }

        Map<String, Shape> oldKeys = keys(old.get("keys"));
        Map<String, Shape> newKeys = keys(now.get("keys"));
        for (String key : oldKeys.keySet()) {
            if (!newKeys.containsKey(key)) changes.add(new Change(Bump.MAJOR, key + " removed"));
        }
        for (Map.Entry<String, Shape> entry : newKeys.entrySet()) {
            String key = entry.getKey();
            Shape was = oldKeys.get(key);
            if (was == null) {
                changes.add(new Change(Bump.MINOR, key + " added"));
                continue;
            }
            Shape is = entry.getValue();
            for (Map.Entry<String, String> param : is.params().entrySet()) {
                String type = was.params().get(param.getKey());
                if (type == null) {
                    changes.add(new Change(Bump.MAJOR, key + " gained " + param.getKey() + " (" + param.getValue() + ")"));
                } else if (!type.equals(param.getValue())) {
                    changes.add(new Change(Bump.MAJOR, key + ": " + param.getKey() + " is now " + param.getValue()
                            + ", was " + type));
                }
            }
            for (String param : was.params().keySet()) {
                if (!is.params().containsKey(param)) changes.add(new Change(Bump.MAJOR, key + " lost " + param));
            }
            if (was.selects() != is.selects()) {
                changes.add(new Change(Bump.MAJOR, key + (is.selects() ? " now selects" : " no longer selects")));
            }
            List<String> translated = new ArrayList<>();
            List<String> reworded = new ArrayList<>();
            List<String> untranslated = new ArrayList<>();
            for (String language : newLanguages) {
                if (!oldLanguages.contains(language)) continue;
                Object oldMessage = message(beforeCatalogs.get(language), key);
                Object newMessage = message(afterCatalogs.get(language), key);
                if (Objects.equals(oldMessage, newMessage)) continue;
                if (oldMessage == null) translated.add(language);
                else if (newMessage == null) untranslated.add(language);
                else reworded.add(language);
            }
            if (!translated.isEmpty()) changes.add(new Change(Bump.PATCH, key + " translated (" + String.join(", ", translated) + ")"));
            if (!reworded.isEmpty()) changes.add(new Change(Bump.PATCH, key + " reworded (" + String.join(", ", reworded) + ")"));
            if (!untranslated.isEmpty()) {
                changes.add(new Change(Bump.PATCH, key + " untranslated (" + String.join(", ", untranslated) + ")"));
            }
        }

        // Stable: majors first, and manifest order within each bump.
        changes.sort(Comparator.comparing(Change::bump).reversed());
        Bump worst = changes.isEmpty() ? Bump.NONE : changes.get(0).bump();
        return new Classification(worst, changes);
    }

    private static Map<?, ?> object(String json) {
        return json != null && GeneratorSupport.parseJson(json) instanceof Map<?, ?> map ? map : Map.of();
    }

    private static List<String> strings(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) if (item instanceof String s) out.add(s);
        }
        return out;
    }

    private static Map<String, Shape> keys(Object value) {
        Map<String, Shape> keys = new LinkedHashMap<>();
        if (!(value instanceof List<?> entries)) return keys;
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> object) || !(object.get("key") instanceof String key)) continue;
            Map<String, String> params = new TreeMap<>();
            if (object.get("params") instanceof List<?> list) {
                for (Object param : list) {
                    if (param instanceof Map<?, ?> p && p.get("name") instanceof String name
                            && p.get("type") instanceof String type) {
                        params.put(name, type);
                    }
                }
            }
            keys.put(key, new Shape(params, Boolean.TRUE.equals(object.get("selects"))));
        }
        return keys;
    }

    private static Object message(String catalog, String key) {
        Map<?, ?> parsed = object(catalog);
        return parsed.get("messages") instanceof Map<?, ?> messages ? messages.get(key) : null;
    }
}
