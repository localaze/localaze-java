package dev.sharpy.localaze.generator;

import dev.sharpy.localaze.server.GeneratorSupport;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything the generator decides before it writes a line of Java.
 *
 * <p>The checks of {@code contract/generator-contract.md} section 4 all live
 * here, so the emitter receives a plan already known to compile. Nothing here
 * touches the network or the filesystem.
 */
public final class Plan {

    private Plan() {}

    /** One parameter: the catalog's name, the identifier the accessor declares, and its type. */
    public record Param(String name, String identifier, String type) {}

    /** One key, ready to become an accessor. */
    public record Key(String key, String accessor, List<Param> params, String selector, String preview) {}

    /** One language's plural resolver: categories in name order, each with its condition. */
    public record Plural(String language, List<Map.Entry<String, String>> categories) {
        boolean uses(String operand) {
            Pattern word = Pattern.compile("\\b" + operand + "\\b");
            return categories.stream().anyMatch(c -> word.matcher(c.getValue()).find());
        }
    }

    /** A plan the emitter turns into source without further checks. */
    public record Generation(
            String environment,
            String version,
            String contentHash,
            String sourceLanguage,
            List<String> languages,
            List<Key> keys,
            List<Plural> plurals,
            Map<String, String> catalogs) {}

    /** A plan, or every reason there is none, and warnings that are not fatal. */
    public record Result(Generation plan, List<String> problems, List<String> warnings) {}

    /**
     * Members of the generated type, and members a base type has on at least
     * one platform. Reserved on every platform alike, so a key set that
     * generates for Java generates everywhere.
     */
    static final Set<String> RESERVED = Set.of("runtime", "forLocale", "supportedLocales", "sourceLocale",
            "generatedFrom", "contentHash", "hashCode", "toString", "equals", "runtimeType", "noSuchMethod");

    /** The platform's own pattern for a language tag. A language becomes a file name. */
    public static final Pattern LANGUAGE = Pattern.compile("^[a-z]{2}(-[A-Za-z0-9]{2,8})*$");

    private static final Set<String> TYPES = Set.of("STRING", "NUMBER", "DATETIME");
    private static final Set<String> OPERANDS = Set.of("n", "i", "v");
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z][A-Za-z0-9]*$");
    private static final Pattern RULE = Pattern.compile("^[niv0-9\\s()%=!<>&|]*$");
    private static final Pattern CATEGORY = Pattern.compile("^[a-z]+$");
    private static final Pattern WORD = Pattern.compile("[A-Za-z_]+");
    private static final int PREVIEW_LENGTH = 80;

    /** {@code auth.sign_out} becomes {@code authSignOut}. The same rule names parameters. */
    public static String lowerCamel(String raw) {
        StringBuilder out = new StringBuilder();
        for (String segment : raw.split("[._-]")) {
            if (segment.isEmpty()) continue;
            String head = segment.substring(0, 1);
            out.append(out.length() == 0 ? head.toLowerCase(java.util.Locale.ROOT) : head.toUpperCase(java.util.Locale.ROOT));
            out.append(segment.substring(1));
        }
        return out.toString();
    }

    private record ManifestKey(String key, List<Map.Entry<String, String>> params, boolean selects) {}

    /**
     * Plans generation from a manifest and one catalog per language, each the
     * raw text the server returned or a build saved.
     *
     * @param manifest the manifest's JSON
     * @param catalogs each language's catalog JSON
     * @param allowGaps whether a missing translation is a warning rather than a problem
     * @return the plan, or every problem
     */
    public static Result plan(String manifest, Map<String, String> catalogs, boolean allowGaps) {
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        Map<?, ?> parsed = decode(manifest, "The manifest", problems);
        if (parsed == null) return new Result(null, problems, warnings);

        String version = string(parsed, "version", problems);
        String sourceLanguage = string(parsed, "sourceLanguage", problems);
        List<String> languages = strings(parsed.get("languages"), "languages", problems);
        List<ManifestKey> keys = manifestKeys(parsed.get("keys"), problems);
        Map<String, List<Map.Entry<String, String>>> rules = pluralRules(parsed.get("pluralRules"), problems);
        if (!problems.isEmpty()) return new Result(null, problems, warnings);

        for (String language : languages) {
            if (!LANGUAGE.matcher(language).matches()) {
                problems.add("Language \"" + language + "\" does not match " + LANGUAGE.pattern()
                        + ", the platform's pattern for a language tag such as az or pt-BR. "
                        + "It would be written as a file name, so nothing is generated.");
            }
        }
        // Generated code falls back to the source language's compiled-in catalog.
        if (!languages.contains(sourceLanguage)) {
            problems.add("The source language \"" + sourceLanguage + "\" is not one of the manifest's languages.");
        }
        if (!problems.isEmpty()) return new Result(null, problems, warnings);

        Map<String, Map<?, ?>> messages = new LinkedHashMap<>();
        for (String language : languages) {
            String raw = catalogs.get(language);
            if (raw == null) {
                problems.add("No catalog for language \"" + language + "\".");
                continue;
            }
            Map<?, ?> catalog = decode(raw, "The \"" + language + "\" catalog", problems);
            if (catalog == null) continue;
            if (!version.equals(catalog.get("version"))) {
                problems.add("The \"" + language + "\" catalog is version " + catalog.get("version")
                        + ", but the manifest is " + version + ".");
            }
            if (!(catalog.get("messages") instanceof Map<?, ?> body)) {
                problems.add("The \"" + language + "\" catalog has no \"messages\".");
                continue;
            }
            messages.put(language, body);
        }

        for (ManifestKey key : keys) {
            for (Map.Entry<String, Map<?, ?>> language : messages.entrySet()) {
                if (!language.getValue().containsKey(key.key())) {
                    String gap = key.key() + " is missing in " + language.getKey() + ".";
                    if (allowGaps) warnings.add(gap);
                    else problems.add(gap);
                }
            }
        }

        List<Key> planned = planKeys(keys, sourceLanguage, languages, messages, problems);
        List<Plural> plurals = planPlurals(languages, rules, problems);
        if (!problems.isEmpty()) return new Result(null, problems, warnings);

        Map<String, String> carried = new LinkedHashMap<>();
        for (String language : languages) carried.put(language, catalogs.get(language));
        String environment = parsed.get("environment") instanceof String e ? e : "unknown";
        String hash = parsed.get("contentHash") instanceof String h ? h : "";
        return new Result(new Generation(environment, version, hash, sourceLanguage, List.copyOf(languages),
                List.copyOf(planned), List.copyOf(plurals), carried), problems, warnings);
    }

    private static List<Key> planKeys(List<ManifestKey> keys, String sourceLanguage, List<String> languages,
            Map<String, Map<?, ?>> messages, List<String> problems) {
        List<Key> planned = new ArrayList<>();
        Map<String, String> owners = new HashMap<>();
        for (ManifestKey key : keys) {
            String accessor = lowerCamel(key.key());
            if (!IDENTIFIER.matcher(accessor).matches()) {
                problems.add("Key \"" + key.key() + "\" gives no valid accessor name (\"" + accessor + "\"). "
                        + "Use ASCII letters and digits, starting with a letter.");
            } else if (RESERVED.contains(accessor)) {
                problems.add("Key \"" + key.key() + "\" would generate \"" + accessor + "\", which is reserved.");
            } else if (owners.containsKey(accessor)) {
                problems.add("Keys \"" + owners.get(accessor) + "\" and \"" + key.key()
                        + "\" both generate the accessor \"" + accessor + "\".");
            } else {
                owners.put(accessor, key.key());
            }

            List<Param> params = new ArrayList<>();
            Map<String, String> seen = new HashMap<>();
            for (Map.Entry<String, String> param : key.params()) {
                String identifier = lowerCamel(param.getKey());
                if (!IDENTIFIER.matcher(identifier).matches()) {
                    problems.add("Parameter \"" + param.getKey() + "\" of \"" + key.key()
                            + "\" gives no valid identifier (\"" + identifier + "\").");
                } else if (seen.containsKey(identifier)) {
                    problems.add("Parameters \"" + seen.get(identifier) + "\" and \"" + param.getKey() + "\" of \""
                            + key.key() + "\" both generate \"" + identifier + "\".");
                } else {
                    seen.put(identifier, param.getKey());
                }
                params.add(new Param(param.getKey(), identifier, param.getValue()));
            }

            Map<?, ?> reference = reference(key.key(), sourceLanguage, languages, messages);
            String selector = key.selects() ? selector(key, reference, problems) : null;
            planned.add(new Key(key.key(), accessor, List.copyOf(params), selector, preview(reference)));
        }
        return planned;
    }

    /** The source language's message, or the first language that has the key. */
    private static Map<?, ?> reference(String key, String sourceLanguage, List<String> languages,
            Map<String, Map<?, ?>> messages) {
        List<String> order = new ArrayList<>();
        order.add(sourceLanguage);
        order.addAll(languages);
        for (String language : order) {
            Map<?, ?> body = messages.get(language);
            if (body != null && body.get(key) instanceof Map<?, ?> message) return message;
        }
        return null;
    }

    private static String selector(ManifestKey key, Map<?, ?> reference, List<String> problems) {
        String name = null;
        if (reference != null && reference.get("selectors") instanceof List<?> selectors && !selectors.isEmpty()
                && selectors.get(0) instanceof String first) {
            name = first;
        }
        if (name == null) {
            problems.add("\"" + key.key() + "\" selects, but no catalog names its selector.");
            return null;
        }
        String type = null;
        for (Map.Entry<String, String> param : key.params()) {
            if (param.getKey().equals(name)) type = param.getValue();
        }
        if (type == null) {
            problems.add("\"" + key.key() + "\" selects on $" + name + ", which the manifest does not declare.");
            return null;
        }
        if (!type.equals("NUMBER")) {
            problems.add("\"" + key.key() + "\" selects on $" + name + ", a " + type
                    + ". Only NUMBER selection runs on device.");
            return null;
        }
        return name;
    }

    /** The {@code *} variant as text, variables as {@code {$name}}, on one line. */
    private static String preview(Map<?, ?> message) {
        if (message == null || !(message.get("variants") instanceof Map<?, ?> variants)
                || !(variants.get("*") instanceof List<?> parts)) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (Object part : parts) {
            if (!(part instanceof Map<?, ?> object)) continue;
            if (object.get("text") instanceof String text) out.append(text);
            else if (object.get("var") instanceof String variable) out.append("{$").append(variable).append('}');
        }
        String line = out.toString().replaceAll("[\\r\\n\\t]+", " ");
        if (line.length() <= PREVIEW_LENGTH) return line;
        // Never cut a surrogate pair in half: a lone surrogate is not text.
        int end = PREVIEW_LENGTH;
        if (Character.isHighSurrogate(line.charAt(end - 1))) end -= 1;
        return line.substring(0, end) + "…";
    }

    private static List<Plural> planPlurals(List<String> languages, Map<String, List<Map.Entry<String, String>>> rules,
            List<String> problems) {
        List<Plural> plurals = new ArrayList<>();
        for (String language : languages) {
            List<Map.Entry<String, String>> categories = rules.getOrDefault(language, List.of());
            for (Map.Entry<String, String> category : categories) {
                if (!CATEGORY.matcher(category.getKey()).matches()) {
                    problems.add("The \"" + language + "\" plural rules name an unrecognised category \""
                            + category.getKey() + "\".");
                }
                Set<String> unknown = new TreeSet<>();
                Matcher words = WORD.matcher(category.getValue());
                while (words.find()) {
                    if (!OPERANDS.contains(words.group())) unknown.add(words.group());
                }
                if (!unknown.isEmpty()) {
                    problems.add("The \"" + language + "\" rule for \"" + category.getKey() + "\" uses "
                            + String.join(", ", unknown) + ". Only n, i and v are supported.");
                } else if (!RULE.matcher(category.getValue()).matches()) {
                    problems.add("The \"" + language + "\" rule for \"" + category.getKey()
                            + "\" is not a recognised condition: " + category.getValue());
                }
            }
            plurals.add(new Plural(language, categories));
        }
        return plurals;
    }

    // ---- Parsing --------------------------------------------------------------------------------

    private static Map<?, ?> decode(String raw, String what, List<String> problems) {
        Object decoded = GeneratorSupport.parseJson(raw);
        if (decoded instanceof Map<?, ?> map) return map;
        problems.add(decoded == null ? what + " is not valid JSON." : what + " is not a JSON object.");
        return null;
    }

    private static String string(Map<?, ?> json, String field, List<String> problems) {
        if (json.get(field) instanceof String value && !value.isEmpty()) return value;
        problems.add("The manifest has no \"" + field + "\".");
        return "";
    }

    private static List<String> strings(Object value, String field, List<String> problems) {
        if (value instanceof List<?> list && !list.isEmpty() && list.stream().allMatch(v -> v instanceof String)) {
            return list.stream().map(String.class::cast).toList();
        }
        problems.add("The manifest has no \"" + field + "\".");
        return List.of();
    }

    private static List<ManifestKey> manifestKeys(Object value, List<String> problems) {
        if (!(value instanceof List<?> entries)) {
            problems.add("The manifest has no \"keys\".");
            return List.of();
        }
        List<ManifestKey> keys = new ArrayList<>();
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> object) || !(object.get("key") instanceof String key)
                    || !(object.get("params") instanceof List<?> rawParams)) {
                problems.add("The manifest has a key entry it cannot read: " + entry);
                continue;
            }
            List<Map.Entry<String, String>> params = new ArrayList<>();
            for (Object param : rawParams) {
                if (param instanceof Map<?, ?> p && p.get("name") instanceof String name
                        && p.get("type") instanceof String type && TYPES.contains(type)) {
                    params.add(Map.entry(name, type));
                } else {
                    problems.add("\"" + key + "\" declares a parameter it cannot read: " + param);
                }
            }
            keys.add(new ManifestKey(key, params, Boolean.TRUE.equals(object.get("selects"))));
        }
        return keys;
    }

    private static Map<String, List<Map.Entry<String, String>>> pluralRules(Object value, List<String> problems) {
        if (value == null) return Map.of();
        if (!(value instanceof Map<?, ?> languages)) {
            problems.add("The manifest's \"pluralRules\" is not an object.");
            return Map.of();
        }
        Map<String, List<Map.Entry<String, String>>> rules = new LinkedHashMap<>();
        for (Map.Entry<?, ?> language : languages.entrySet()) {
            if (!(language.getKey() instanceof String name) || !(language.getValue() instanceof Map<?, ?> categories)) {
                problems.add("The manifest has plural rules it cannot read for \"" + language.getKey() + "\".");
                continue;
            }
            // Name order, per generator-contract.md section 7, so every platform agrees.
            List<Map.Entry<String, String>> sorted = new ArrayList<>();
            for (Map.Entry<?, ?> category : categories.entrySet()) {
                if (category.getKey() instanceof String c && category.getValue() instanceof String condition) {
                    sorted.add(Map.entry(c, condition));
                }
            }
            sorted.sort(Map.Entry.comparingByKey());
            rules.put(name, List.copyOf(sorted));
        }
        return rules;
    }
}
