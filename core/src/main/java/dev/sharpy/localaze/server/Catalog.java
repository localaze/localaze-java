package dev.sharpy.localaze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One language's messages, and the release they came from.
 *
 * <p>A catalog file and a read-API response body have the same shape, so a
 * bundled asset and a fetched payload go through this one parser. No MF2 is
 * parsed here or anywhere in this package: catalogs arrive resolved into
 * variants and parts.
 *
 * <p>See {@code contract/runtime-contract.md} section 2.
 */
record Catalog(String version, Map<String, Message> messages) {

    static final Catalog EMPTY = new Catalog("0.0.0", Map.of());

    boolean isEmpty() {
        return messages.isEmpty();
    }

    /**
     * Parses a catalog, or returns null: malformed JSON, a body that is not an
     * object, and a missing {@code messages} object all read as nothing, and
     * the caller keeps what it had. An unknown field is ignored, so a newer
     * server cannot break this runtime.
     */
    static Catalog parse(String body) {
        if (!(Json.parse(body) instanceof Map<?, ?> decoded)) return null;
        if (!(decoded.get("messages") instanceof Map<?, ?> raw)) return null;

        Map<String, Message> messages = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            Message message = Message.parse(entry.getValue());
            if (message != null) messages.put(String.valueOf(entry.getKey()), message);
        }
        String version = decoded.get("version") instanceof String v ? v : "0.0.0";
        return new Catalog(version, Collections.unmodifiableMap(messages));
    }

    /** The three parameter types. Deliberately small, and not widened per platform. */
    enum ParamType {
        STRING,
        NUMBER,
        DATETIME;

        /** An unknown type reads as a string, so a newer server cannot break this runtime. */
        static ParamType parse(Object wire) {
            for (ParamType type : values()) {
                if (type.name().equals(wire)) return type;
            }
            return STRING;
        }

        String label() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    record Param(String name, ParamType type) {}

    /** Literal text, or a reference to a parameter. Never both. */
    sealed interface Part permits Text, Variable {}

    record Text(String value) implements Part {}

    record Variable(String name, ParamType type) implements Part {}

    /** A message resolved into variants of parts. A simple message has only {@code *}. */
    record Message(List<String> selectors, List<Param> params, Map<String, List<Part>> variants) {

        boolean selects() {
            return !selectors.isEmpty();
        }

        /**
         * The parts for {@code category}, falling back to the catch-all. The
         * platform refuses to save a selection without {@code *}, which is what
         * makes this fallback safe rather than optimistic.
         */
        List<Part> partsFor(String category) {
            if (category != null) {
                List<Part> parts = variants.get(category);
                if (parts != null) return parts;
            }
            return variants.get("*");
        }

        static Message parse(Object raw) {
            if (!(raw instanceof Map<?, ?> object)) return null;
            if (!(object.get("variants") instanceof Map<?, ?> rawVariants)) return null;

            Map<String, List<Part>> variants = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : rawVariants.entrySet()) {
                if (!(entry.getValue() instanceof List<?> rawParts)) continue;
                List<Part> parts = new ArrayList<>();
                for (Object rawPart : rawParts) {
                    if (!(rawPart instanceof Map<?, ?> part)) continue;
                    if (part.get("text") instanceof String text) {
                        parts.add(new Text(text));
                    } else if (part.get("var") instanceof String name) {
                        parts.add(new Variable(name, ParamType.parse(part.get("type"))));
                    }
                    // A part with neither is malformed and dropped here, so the
                    // rest of the message still renders.
                }
                variants.put(String.valueOf(entry.getKey()), List.copyOf(parts));
            }
            if (variants.isEmpty()) return null;

            List<String> selectors = new ArrayList<>();
            if (object.get("selectors") instanceof List<?> list) {
                for (Object selector : list) {
                    if (selector instanceof String s) selectors.add(s);
                }
            }
            List<Param> params = new ArrayList<>();
            if (object.get("params") instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry instanceof Map<?, ?> param && param.get("name") instanceof String name) {
                        params.add(new Param(name, ParamType.parse(param.get("type"))));
                    }
                }
            }
            return new Message(List.copyOf(selectors), List.copyOf(params), Collections.unmodifiableMap(variants));
        }
    }
}
