package com.feurstagram.extension;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON reader and writer for Feurstagram's own documents: exported
 * settings and saved presets. Objects become {@link LinkedHashMap}s (key order
 * kept), arrays {@link ArrayList}s, numbers {@link Long} or {@link Double}.
 *
 * Not org.json: Android's copy is a stub in JVM unit tests, which would leave
 * the export and import code untestable off a device.
 */
final class Json {

    private Json() {}

    /** Thrown for any input that is not well-formed JSON. */
    static final class ParseException extends Exception {
        ParseException(String message, int at) {
            super(message + " at " + at);
        }
    }

    // --- Writing --------------------------------------------------------------

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out, 0, true);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out, int depth, boolean pretty) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String) {
            quote((String) value, out);
        } else if (value instanceof Boolean || value instanceof Long || value instanceof Integer) {
            out.append(value);
        } else if (value instanceof Number) {
            out.append(((Number) value).doubleValue());
        } else if (value instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) value;
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) out.append(',');
                first = false;
                newline(out, depth + 1, pretty);
                quote(String.valueOf(entry.getKey()), out);
                out.append(pretty ? ": " : ":");
                write(entry.getValue(), out, depth + 1, pretty);
            }
            newline(out, depth, pretty);
            out.append('}');
        } else if (value instanceof List) {
            List<?> list = (List<?>) value;
            if (list.isEmpty()) {
                out.append("[]");
                return;
            }
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(',');
                newline(out, depth + 1, pretty);
                write(list.get(i), out, depth + 1, pretty);
            }
            newline(out, depth, pretty);
            out.append(']');
        } else {
            quote(String.valueOf(value), out);
        }
    }

    private static void newline(StringBuilder out, int depth, boolean pretty) {
        if (!pretty) return;
        out.append('\n');
        for (int i = 0; i < depth; i++) out.append("  ");
    }

    private static void quote(String value, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    // --- Reading --------------------------------------------------------------

    static Object parse(String text) throws ParseException {
        if (text == null) throw new ParseException("empty input", 0);
        Reader reader = new Reader(text);
        reader.skipSpace();
        Object value = reader.value();
        reader.skipSpace();
        if (reader.at < text.length()) throw new ParseException("trailing characters", reader.at);
        return value;
    }

    private static final class Reader {
        final String text;
        int at;

        Reader(String text) {
            this.text = text;
        }

        void skipSpace() {
            while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        }

        char peek() throws ParseException {
            if (at >= text.length()) throw new ParseException("unexpected end", at);
            return text.charAt(at);
        }

        void expect(char c) throws ParseException {
            if (peek() != c) throw new ParseException("expected '" + c + "'", at);
            at++;
        }

        Object value() throws ParseException {
            char c = peek();
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == 't') return literal("true", Boolean.TRUE);
            if (c == 'f') return literal("false", Boolean.FALSE);
            if (c == 'n') return literal("null", null);
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            throw new ParseException("unexpected '" + c + "'", at);
        }

        Object literal(String word, Object result) throws ParseException {
            if (!text.startsWith(word, at)) throw new ParseException("expected " + word, at);
            at += word.length();
            return result;
        }

        Map<String, Object> object() throws ParseException {
            Map<String, Object> map = new LinkedHashMap<>();
            expect('{');
            skipSpace();
            if (peek() == '}') {
                at++;
                return map;
            }
            while (true) {
                skipSpace();
                String key = string();
                skipSpace();
                expect(':');
                skipSpace();
                map.put(key, value());
                skipSpace();
                if (peek() == ',') {
                    at++;
                    continue;
                }
                expect('}');
                return map;
            }
        }

        List<Object> array() throws ParseException {
            List<Object> list = new ArrayList<>();
            expect('[');
            skipSpace();
            if (peek() == ']') {
                at++;
                return list;
            }
            while (true) {
                skipSpace();
                list.add(value());
                skipSpace();
                if (peek() == ',') {
                    at++;
                    continue;
                }
                expect(']');
                return list;
            }
        }

        String string() throws ParseException {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (true) {
                char c = peek();
                at++;
                if (c == '"') return out.toString();
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                char escape = peek();
                at++;
                switch (escape) {
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u':
                        if (at + 4 > text.length()) throw new ParseException("bad unicode escape", at);
                        try {
                            out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                        } catch (NumberFormatException e) {
                            throw new ParseException("bad unicode escape", at);
                        }
                        at += 4;
                        break;
                    default: out.append(escape); break;
                }
            }
        }

        Object number() throws ParseException {
            int start = at;
            if (peek() == '-') at++;
            boolean decimal = false;
            while (at < text.length()) {
                char c = text.charAt(at);
                if (c >= '0' && c <= '9') {
                    at++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    decimal = true;
                    at++;
                } else {
                    break;
                }
            }
            String raw = text.substring(start, at);
            try {
                return decimal ? (Object) Double.parseDouble(raw) : (Object) Long.parseLong(raw);
            } catch (NumberFormatException e) {
                throw new ParseException("bad number", start);
            }
        }
    }
}
