package com.example.app;

/**
 * Just enough JSON reading to check an endpoint whatever order its members
 * come in: Boot 3's Jackson 2 and Boot 4's Jackson 3 order them differently,
 * and the tests run on both without a JSON library of their own.
 */
final class Json {

    private Json() {}

    /** The raw text of {@code key}'s value in the object {@code json}, at its top level. */
    static String member(String json, String key) {
        int[] span = span(json, key);
        if (span == null) throw new AssertionError("no " + key + " in " + json);
        return json.substring(span[0], span[1]);
    }

    /** {@code json} without the member {@code key}. */
    static String without(String json, String key) {
        int[] span = span(json, key);
        return span == null ? json : json.substring(0, span[2]) + json.substring(span[1]);
    }

    /** Where {@code key}'s value starts and ends, and where its name starts. */
    private static int[] span(String json, String key) {
        int depth = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                int end = endOfString(json, i);
                if (depth == 1 && json.startsWith("\"" + key + "\"", i) && end == i + key.length() + 1
                        && json.charAt(end + 1) == ':') {
                    int start = end + 2;
                    return new int[] {start, endOfValue(json, start), i};
                }
                i = end;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
            }
        }
        return null;
    }

    private static int endOfString(String json, int quote) {
        for (int i = quote + 1; i < json.length(); i++) {
            if (json.charAt(i) == '\\') i++;
            else if (json.charAt(i) == '"') return i;
        }
        return json.length() - 1;
    }

    private static int endOfValue(String json, int start) {
        int depth = 0;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                i = endOfString(json, i);
                if (depth == 0) return i + 1;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                if (depth == 0) return i;
                if (--depth == 0) return i + 1;
            } else if (c == ',' && depth == 0) {
                return i;
            }
        }
        return json.length();
    }
}
