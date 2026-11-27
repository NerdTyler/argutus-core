package com.argutus.core.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The export/import file format for blueprints: one JSON object,
 * {@code {format:1, id, name, author, authorUuid, type, sharing, note,
 * blocks:[...], points:{...}, checksum}}.
 *
 * The checksum in the file is the authorship seal: on import it is
 * recomputed from the file's own fields and compared. Any edit to the
 * design - or to the author fields - breaks the seal and the import
 * is rejected. Hand-rolled (no JSON library on the compile classpath);
 * the parser accepts ordinary JSON objects/arrays/strings/numbers.
 */
public final class BlueprintJson {

    public static final int FORMAT = 1;

    private BlueprintJson() {
    }

    /** A parsed import file: the blueprint plus the checksum it carried. */
    public record Parsed(Blueprint blueprint, String storedChecksum) {
        /** True when the file's contents still match its authorship seal. */
        public boolean sealIntact() {
            return BlueprintMath.verify(blueprint, storedChecksum);
        }
    }

    // ------------------------------------------------------------ writing

    public static String toJson(Blueprint blueprint) {
        StringBuilder out = new StringBuilder();
        out.append("{\n");
        field(out, "format", String.valueOf(FORMAT), true);
        field(out, "id", quote(blueprint.id()), false);
        field(out, "name", quote(blueprint.name()), false);
        field(out, "author", quote(blueprint.authorName()), false);
        field(out, "authorUuid", quote(blueprint.authorUuid()), false);
        field(out, "type", quote(blueprint.buildingType()), false);
        field(out, "sharing", quote(blueprint.sharing().name()), false);
        if (blueprint.note() != null) field(out, "note", quote(blueprint.note()), false);
        out.append(",\n  \"blocks\": [");
        List<String> blocks = blueprint.blockMap();
        for (int i = 0; i < blocks.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(quote(blocks.get(i)));
        }
        out.append("],\n  \"points\": {");
        boolean first = true;
        for (Map.Entry<String, String> point : blueprint.functionalPoints().entrySet()) {
            if (!first) out.append(", ");
            first = false;
            out.append(quote(point.getKey())).append(": ").append(quote(point.getValue()));
        }
        out.append("},\n  \"checksum\": ").append(quote(blueprint.checksum()));
        out.append("\n}\n");
        return out.toString();
    }

    private static void field(StringBuilder out, String key, String rawValue, boolean first) {
        if (!first) out.append(',');
        out.append("\n  ").append(quote(key)).append(": ").append(rawValue);
    }

    static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    // ------------------------------------------------------------ reading

    /**
     * Parses an export file. Throws IllegalArgumentException on malformed
     * JSON or missing required fields; a broken authorship seal is NOT an
     * exception - check {@link Parsed#sealIntact()}.
     */
    public static Parsed parse(String json) {
        Object root = new Parser(json).parseValue();
        if (!(root instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("blueprint file is not a JSON object");
        }
        Object format = map.get("format");
        if (format instanceof Number number && number.intValue() != FORMAT) {
            throw new IllegalArgumentException("unsupported blueprint format: " + number.intValue());
        }
        String id = requiredString(map, "id");
        String name = requiredString(map, "name");
        String author = requiredString(map, "author");
        String authorUuid = stringOr(map, "authorUuid", "");
        String type = stringOr(map, "type", "GENERIC");
        Sharing sharing = Sharing.parse(stringOr(map, "sharing", "PRIVATE"));
        String note = stringOr(map, "note", null);
        List<String> blocks = new ArrayList<>();
        if (map.get("blocks") instanceof List<?> list) {
            for (Object entry : list) if (entry instanceof String s) blocks.add(s);
        }
        Map<String, String> points = new LinkedHashMap<>();
        if (map.get("points") instanceof Map<?, ?> pointMap) {
            for (Map.Entry<?, ?> entry : pointMap.entrySet()) {
                if (entry.getKey() instanceof String k && entry.getValue() instanceof String v) {
                    points.put(k, v);
                }
            }
        }
        String checksum = stringOr(map, "checksum", "");
        Blueprint blueprint = new Blueprint(id, name, author, authorUuid, type,
                blocks, points, sharing == null ? Sharing.PRIVATE : sharing, note);
        return new Parsed(blueprint, checksum);
    }

    private static String requiredString(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof String s) || s.isBlank()) {
            throw new IllegalArgumentException("blueprint file is missing '" + key + "'");
        }
        return s;
    }

    private static String stringOr(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value instanceof String s ? s : fallback;
    }

    // ------------------------------------------------------------ mini parser

    /** A small recursive-descent JSON parser (objects, arrays, strings, numbers, literals). */
    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text == null ? "" : text;
        }

        Object parseValue() {
            skipWhitespace();
            if (pos >= text.length()) throw new IllegalArgumentException("unexpected end of JSON");
            char c = text.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't', 'f' -> parseLiteral();
                case 'n' -> parseNull();
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                map.put(key, parseValue());
                skipWhitespace();
                if (peek('}')) {
                    pos++;
                    return map;
                }
                expect(',');
            }
        }

        private List<Object> parseArray() {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    pos++;
                    return list;
                }
                expect(',');
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return out.toString();
                if (c == '\\' && pos < text.length()) {
                    char escape = text.charAt(pos++);
                    switch (escape) {
                        case 'n' -> out.append('\n');
                        case 'r' -> out.append('\r');
                        case 't' -> out.append('\t');
                        case 'b' -> out.append('\b');
                        case 'f' -> out.append('\f');
                        case '/' -> out.append('/');
                        case '\\' -> out.append('\\');
                        case '"' -> out.append('"');
                        case 'u' -> {
                            if (pos + 4 > text.length()) {
                                throw new IllegalArgumentException("bad \\u escape");
                            }
                            out.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("bad escape: \\" + escape);
                    }
                } else {
                    out.append(c);
                }
            }
            throw new IllegalArgumentException("unterminated string");
        }

        private Boolean parseLiteral() {
            if (text.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (text.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException("bad literal at " + pos);
        }

        private Object parseNull() {
            if (text.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            throw new IllegalArgumentException("bad literal at " + pos);
        }

        private Number parseNumber() {
            int start = pos;
            while (pos < text.length() && "-+0123456789.eE".indexOf(text.charAt(pos)) >= 0) pos++;
            if (start == pos) throw new IllegalArgumentException("bad value at " + pos);
            String number = text.substring(start, pos);
            try {
                return Long.parseLong(number);
            } catch (NumberFormatException e) {
                return Double.parseDouble(number);
            }
        }

        private void skipWhitespace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
        }

        private boolean peek(char c) {
            return pos < text.length() && text.charAt(pos) == c;
        }

        private void expect(char c) {
            if (!peek(c)) throw new IllegalArgumentException("expected '" + c + "' at " + pos);
            pos++;
        }
    }
}
