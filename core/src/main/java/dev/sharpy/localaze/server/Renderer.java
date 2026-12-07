package dev.sharpy.localaze.server;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.function.Function;

/**
 * Turning a resolved message's parts and their arguments into a string: walk
 * the parts, substitute, concatenate. If more than that is needed, the payload
 * is wrong, not this.
 *
 * <p>See {@code contract/runtime-contract.md} section 3.
 */
final class Renderer {

    private Renderer() {}

    private static final DateTimeFormatter ISO_UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    /**
     * ISO-8601, UTC, to the second: {@code 2026-03-01T00:00:00Z}. The default,
     * because it is the one rendering every SDK produces identically.
     */
    static String isoUtc(Instant value) {
        return ISO_UTC.format(value);
    }

    /**
     * @param namesAndValues alternating parameter names and values, as generated
     *     accessors pass them. Scanned rather than put in a map: a message has a
     *     handful of parameters, and a render allocates nothing but its result.
     */
    static String render(List<Catalog.Part> parts, Object[] namesAndValues, Function<Instant, String> dates) {
        StringBuilder out = new StringBuilder();
        for (Catalog.Part part : parts) {
            if (part instanceof Catalog.Text text) {
                out.append(text.value());
            } else if (part instanceof Catalog.Variable variable) {
                out.append(substitute(argument(namesAndValues, variable.name()), dates));
            }
        }
        return out.toString();
    }

    private static Object argument(Object[] namesAndValues, String name) {
        if (namesAndValues == null) return null;
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            if (name.equals(namesAndValues[i])) return namesAndValues[i + 1];
        }
        return null;
    }

    /**
     * A missing argument cannot happen through generated code, which requires
     * every parameter. It renders as nothing rather than throwing.
     */
    private static String substitute(Object value, Function<Instant, String> dates) {
        if (value == null) return "";
        if (value instanceof Instant instant) return dates.apply(instant);
        if (value instanceof Date date) return dates.apply(date.toInstant());
        // An integral double renders without a decimal point, so a count
        // passed as 3.0 reads "3", as it does in every other SDK.
        if (value instanceof Double || value instanceof Float) {
            double d = ((Number) value).doubleValue();
            return Double.isFinite(d) && d == Math.floor(d) && Math.abs(d) < 1e15
                    ? Long.toString((long) d)
                    : Double.toString(d);
        }
        return value.toString();
    }
}
