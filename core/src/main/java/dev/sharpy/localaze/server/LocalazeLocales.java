package dev.sharpy.localaze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Choosing which of a release's languages to render for a person.
 *
 * <p>Each preferred tag, in order, is matched exactly, then by its language
 * alone ({@code ru-RU} takes {@code ru}), then by another region of that
 * language ({@code pt} takes {@code pt-BR}). The first to find a language wins;
 * with none, the fallback. Aliases map a service's own codes, such as
 * {@code AZE}, to languages first. The result is always a language the release
 * carries, and nothing here throws.
 *
 * <p>See {@code contract/runtime-contract.md} section 13.
 */
public final class LocalazeLocales {

    /** Only this many {@code Accept-Language} entries are read, so a hostile header costs nothing. */
    static final int MAX_HEADER_ENTRIES = 32;

    private static final Pattern TAG = Pattern.compile("[A-Za-z]{1,8}([-_][A-Za-z0-9]{1,8})*");
    private static final Pattern WEIGHT = Pattern.compile("0(\\.[0-9]{0,3})?|1(\\.0{0,3})?");

    private final List<String> supported;
    private final String fallback;
    private final Map<String, String> byTag = new HashMap<>();
    private final Map<String, String> aliases = new HashMap<>();

    private LocalazeLocales(LocalazeLocales from, String fallback) {
        this.supported = from.supported;
        this.fallback = fallback;
        this.byTag.putAll(from.byTag);
        this.aliases.putAll(from.aliases);
    }

    /**
     * @param supported the languages the release carries, in the manifest's order
     * @param fallback the language when nothing matches
     * @param aliases the service's own codes for languages; may be empty
     * @param onDiagnostic told once about each alias that matches nothing the release carries
     */
    public LocalazeLocales(
            List<String> supported, String fallback, Map<String, String> aliases, LocalazeDiagnostic onDiagnostic) {
        this.supported = supported == null ? List.of() : supported.stream().filter(Objects::nonNull).toList();
        this.fallback = fallback;
        for (String tag : this.supported) byTag.putIfAbsent(normalise(tag), tag);
        Diagnostics diagnostics = new Diagnostics(onDiagnostic);
        for (Map.Entry<String, String> alias : (aliases == null ? Map.<String, String>of() : aliases).entrySet()) {
            String target = alias.getValue() == null ? null : find(alias.getValue());
            if (target == null) {
                diagnostics.report("The locale alias \"" + alias.getKey() + "\" names \"" + alias.getValue()
                        + "\", which matches no language this release carries (" + String.join(", ", supported)
                        + "); it is ignored");
            } else {
                this.aliases.put(normalise(alias.getKey()), target);
            }
        }
    }

    /** @return the language when nothing matches */
    public String fallback() {
        return fallback;
    }

    /** @return the languages the release carries */
    public List<String> supported() {
        return supported;
    }

    /**
     * @param preferred tags, most preferred first; nulls and malformed tags match nothing
     * @return a language the release carries
     */
    public String choose(List<String> preferred) {
        if (preferred == null) return fallback;
        for (Object tag : preferred) {
            String found = tag instanceof String text ? matchOrNull(text) : null;
            if (found != null) return found;
        }
        return fallback;
    }

    /** The language one value matches, through an alias or by matching; null when none. */
    String matchOrNull(String preferred) {
        if (preferred == null) return null;
        String aliased = aliases.get(normalise(preferred));
        return aliased != null ? aliased : find(preferred);
    }

    /** The same languages and aliases, with another fallback, and nothing reported again. */
    LocalazeLocales withFallback(String fallback) {
        return new LocalazeLocales(this, fallback);
    }

    /**
     * @param preferred one tag, or a value a service stored, such as {@code ru_RU} or {@code AZE}
     * @return a language the release carries
     */
    public String choose(String preferred) {
        return choose(Collections.singletonList(preferred));
    }

    /** Exact, then language, then sibling; null when none matches. */
    private String find(String tag) {
        String normalised = normalise(tag);
        String exact = byTag.get(normalised);
        if (exact != null) return exact;
        String language = language(normalised);
        String base = byTag.get(language);
        if (base != null) return base;
        for (String candidate : supported) {
            if (language(normalise(candidate)).equals(language)) return candidate;
        }
        return null;
    }

    private static String normalise(String tag) {
        return tag.trim().replace('_', '-').toLowerCase(Locale.ROOT);
    }

    private static String language(String normalised) {
        int dash = normalised.indexOf('-');
        return dash < 0 ? normalised : normalised.substring(0, dash);
    }

    /**
     * Preferred tags from an {@code Accept-Language} header, by weight, highest
     * first, ties in the order sent. Entries with weight 0, the wildcard and
     * malformed entries are dropped; only the first 32 non-empty entries are
     * read.
     *
     * @param header the header's value, or null
     * @return the tags, possibly empty
     */
    public static List<String> acceptLanguage(String header) {
        if (header == null || header.isEmpty()) return List.of();
        record Entry(String tag, double weight, int order) {}
        List<Entry> entries = new ArrayList<>();
        int read = 0;
        for (String raw : header.split(",", -1)) {
            if (raw.isBlank()) continue;
            if (read++ >= MAX_HEADER_ENTRIES) break;
            String[] parts = raw.split(";", -1);
            String tag = parts[0].trim();
            double weight = 1;
            if (parts.length > 2) continue;
            if (parts.length == 2) {
                String parameter = parts[1].trim();
                if (parameter.length() < 2 || Character.toLowerCase(parameter.charAt(0)) != 'q' || parameter.charAt(1) != '=') {
                    continue;
                }
                String value = parameter.substring(2);
                if (!WEIGHT.matcher(value).matches()) continue;
                weight = Double.parseDouble(value);
            }
            if (tag.equals("*") || weight == 0 || !TAG.matcher(tag).matches()) continue;
            entries.add(new Entry(tag, weight, entries.size()));
        }
        entries.sort((a, b) -> a.weight != b.weight ? Double.compare(b.weight, a.weight) : Integer.compare(a.order, b.order));
        List<String> tags = new ArrayList<>(entries.size());
        for (Entry entry : entries) tags.add(entry.tag);
        return tags;
    }

    /** @return the aliases in use, by normalised name, after those that match nothing were dropped */
    Map<String, String> aliases() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(aliases));
    }
}
