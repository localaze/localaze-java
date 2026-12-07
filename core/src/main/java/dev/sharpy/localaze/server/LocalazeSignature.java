package dev.sharpy.localaze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * What the generated code promised its call sites: every key, with its
 * parameters' names <em>and types</em>. A fetched catalog is applied only when
 * it still keeps every promise.
 *
 * <p>Built by generated code, never fetched. See
 * {@code contract/runtime-contract.md} section 4.
 */
public final class LocalazeSignature {

    private final Map<String, List<Catalog.Param>> keys;

    private LocalazeSignature(Map<String, List<Catalog.Param>> keys) {
        this.keys = Collections.unmodifiableMap(keys);
    }

    /** For generated code, which adds keys in batches so no method grows past the JVM's limit. */
    public static Builder builder() {
        return new Builder();
    }

    /** Collects keys for a {@link LocalazeSignature}. */
    public static final class Builder {
        private final Map<String, List<Catalog.Param>> keys = new LinkedHashMap<>();

        private Builder() {}

        /**
         * Adds {@code key} with its parameters as name and type pairs:
         * {@code key("cart.items", "count", "NUMBER")}.
         *
         * @param key the message key
         * @param namesAndTypes alternating parameter names and types
         * @return this builder
         */
        public Builder key(String key, String... namesAndTypes) {
            List<Catalog.Param> params = new ArrayList<>();
            for (int i = 0; i + 1 < namesAndTypes.length; i += 2) {
                params.add(new Catalog.Param(namesAndTypes[i], Catalog.ParamType.parse(namesAndTypes[i + 1])));
            }
            keys.put(key, List.copyOf(params));
            return this;
        }

        /** @return the signature */
        public LocalazeSignature build() {
            return new LocalazeSignature(new LinkedHashMap<>(keys));
        }
    }

    /** The number of keys the generated code promised. */
    public int size() {
        return keys.size();
    }

    /**
     * Why {@code catalog} cannot be applied; empty when it can.
     *
     * <ul>
     *   <li>A <b>missing key</b> is incompatible: generated code has an accessor and nothing to render.
     *   <li>A parameter whose <b>name or type</b> differs is incompatible. Checking names alone misses
     *       {@code {$count}} becoming {@code {$count :number}}, the likelier edit in practice.
     *   <li>An <b>added key</b>, or an <b>extra parameter</b> on a known key, is fine. The signature is a
     *       floor, not an equality.
     * </ul>
     */
    List<String> incompatibilities(Catalog catalog) {
        List<String> problems = new ArrayList<>();
        // Sorted, so the message is the same on every run.
        for (String key : new TreeSet<>(keys.keySet())) {
            Catalog.Message message = catalog.messages().get(key);
            if (message == null) {
                problems.add(key + " is missing");
                continue;
            }
            Map<String, Catalog.ParamType> declared = new HashMap<>();
            for (Catalog.Param param : message.params()) declared.put(param.name(), param.type());
            for (Catalog.Param param : keys.get(key)) {
                Catalog.ParamType actual = declared.get(param.name());
                if (actual == null) {
                    problems.add(key + " no longer takes \"" + param.name() + "\"");
                } else if (actual != param.type()) {
                    problems.add(key + "." + param.name() + " is now " + actual.label()
                            + ", generated as " + param.type().label());
                }
            }
        }
        return problems;
    }
}
