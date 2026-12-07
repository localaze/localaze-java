package dev.sharpy.localaze.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A minimal JSON reader for the catalog and version payloads.
 *
 * <p>Not a general-purpose parser, and it must not grow into one. It exists so
 * the runtime has no dependency: a JSON library here would be one every service
 * carries, and Spring Boot 3 and 4 ship different Jackson majors, so any choice
 * would conflict with somebody's.
 *
 * <p>Objects become {@link LinkedHashMap}s in source order, arrays
 * {@link ArrayList}s, numbers {@link Double}s. Anything malformed, or nested
 * deeper than {@value #MAX_DEPTH}, reads as {@code null}: the caller keeps what
 * it had, and a hostile payload cannot exhaust the stack.
 */
final class Json {

    static final int MAX_DEPTH = 64;

    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    /** The value, or null when {@code text} is not one complete JSON value. */
    static Object parse(String text) {
        if (text == null) return null;
        try {
            Json reader = new Json(text);
            Object value = reader.value(0);
            reader.whitespace();
            return reader.at == text.length() ? value : null;
        } catch (Malformed | RuntimeException e) {
            return null;
        }
    }

    /** One top-level string field of an object, or null. */
    static String stringField(String text, String field) {
        return parse(text) instanceof Map<?, ?> map && map.get(field) instanceof String value ? value : null;
    }

    private static final class Malformed extends Exception {
        private static final long serialVersionUID = 1L;

        Malformed() {
            super(null, null, false, false);
        }
    }

    private Object value(int depth) throws Malformed {
        if (depth > MAX_DEPTH) throw new Malformed();
        whitespace();
        if (at >= text.length()) throw new Malformed();
        char c = text.charAt(at);
        switch (c) {
            case '{':
                return object(depth);
            case '[':
                return array(depth);
            case '"':
                return string();
            case 't':
                literal("true");
                return Boolean.TRUE;
            case 'f':
                literal("false");
                return Boolean.FALSE;
            case 'n':
                literal("null");
                return null;
            default:
                return number();
        }
    }

    private Map<String, Object> object(int depth) throws Malformed {
        at++;
        Map<String, Object> map = new LinkedHashMap<>();
        whitespace();
        if (peek() == '}') {
            at++;
            return map;
        }
        while (true) {
            whitespace();
            if (peek() != '"') throw new Malformed();
            String key = string();
            whitespace();
            expect(':');
            map.put(key, value(depth + 1));
            whitespace();
            char next = take();
            if (next == '}') return map;
            if (next != ',') throw new Malformed();
        }
    }

    private List<Object> array(int depth) throws Malformed {
        at++;
        List<Object> list = new ArrayList<>();
        whitespace();
        if (peek() == ']') {
            at++;
            return list;
        }
        while (true) {
            list.add(value(depth + 1));
            whitespace();
            char next = take();
            if (next == ']') return list;
            if (next != ',') throw new Malformed();
        }
    }

    private String string() throws Malformed {
        expect('"');
        StringBuilder out = new StringBuilder();
        while (true) {
            char c = take();
            if (c == '"') return out.toString();
            if (c < 0x20) throw new Malformed();
            if (c != '\\') {
                out.append(c);
                continue;
            }
            char escape = take();
            switch (escape) {
                case '"', '\\', '/' -> out.append(escape);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (at + 4 > text.length()) throw new Malformed();
                    int code = 0;
                    for (int i = 0; i < 4; i++) {
                        int digit = Character.digit(text.charAt(at++), 16);
                        if (digit < 0) throw new Malformed();
                        code = code * 16 + digit;
                    }
                    out.append((char) code);
                }
                default -> throw new Malformed();
            }
        }
    }

    private Double number() throws Malformed {
        int start = at;
        if (peek() == '-') at++;
        if (peek() == '0') {
            at++;
        } else if (digits() == 0) {
            throw new Malformed();
        }
        if (peek() == '.') {
            at++;
            if (digits() == 0) throw new Malformed();
        }
        if (peek() == 'e' || peek() == 'E') {
            at++;
            if (peek() == '+' || peek() == '-') at++;
            if (digits() == 0) throw new Malformed();
        }
        return Double.valueOf(text.substring(start, at));
    }

    private int digits() {
        int start = at;
        while (at < text.length() && text.charAt(at) >= '0' && text.charAt(at) <= '9') at++;
        return at - start;
    }

    private void literal(String word) throws Malformed {
        if (!text.startsWith(word, at)) throw new Malformed();
        at += word.length();
    }

    private void whitespace() {
        while (at < text.length()) {
            char c = text.charAt(at);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return;
            at++;
        }
    }

    private char peek() {
        return at < text.length() ? text.charAt(at) : '\0';
    }

    private char take() throws Malformed {
        if (at >= text.length()) throw new Malformed();
        return text.charAt(at++);
    }

    private void expect(char c) throws Malformed {
        if (take() != c) throw new Malformed();
    }
}
