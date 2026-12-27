package uk.ac.starlink.ast.testsupport;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A reader for the constants of a generated {@code cases.rs} file, the C probe tables committed in
 * the Rust repository.
 *
 * <p>It understands the subset of Rust those files use for data: {@code const} items (public,
 * public within a module such as {@code pub(super)}, or not) whose values are integer, float, string, raw string and boolean literals, tuples, arrays and
 * {@code &[...]} slices, {@code Some(x)} and {@code None}, negation, sums and differences of
 * numbers ({@code 5.0 + 1.0e-12}), the {@code f64} constants
 * ({@code f64::NAN}, {@code f32::NAN}, {@code f64::INFINITY}, {@code f64::NEG_INFINITY}, {@code f64::MAX}), AST's bad
 * value ({@code BAD_VALUE}, however qualified, or the name a {@code use ... BAD_VALUE as NAME}
 * item gives it), and names of constants defined earlier in the same
 * file, the variants of an {@code enum} the file declares, the unit variants of an enum it imports
 * (a path such as {@code ErrorCode::Rderr} whose last two names start with capital letters), {@code
 * Ok(x)} and {@code Err(x)}, read as variants named {@code Ok} and {@code Err}, and struct literals
 * such as {@code Row { name: "a", n: 1 }}, and {@code concat!} of string literals, read as the
 * joined string. {@code type} and other {@code use} items,
 * {@code enum} and {@code struct} declarations, attributes and comments are skipped. Anything else throws {@link
 * IllegalArgumentException} naming its line.
 *
 * <p>Values are {@link Double}, {@link Long}, {@link BigInteger} (an unsigned integer too large for
 * a {@code long}), {@link String}, {@link Boolean}, {@link List} (tuples, arrays and slices), {@link
 * Map} (an enum variant: key {@code variant} its name and, unless it is a unit variant, key {@code
 * value} its field, or a list of its fields if it has more than one; a struct literal: one key per
 * field, in order) and null ({@code None}); {@code Some(x)} is read as {@code x}.
 */
public final class RustLiteral {

    private static final Pattern BAD_ALIAS = Pattern.compile("(?s).*\\bBAD_VALUE\\s+as\\s+(\\w+)\\s*");

    /** An import of the name {@code BAD}, which Rust's test modules define as {@code BAD_VALUE}. */
    private static final Pattern BAD_IMPORT = Pattern.compile("(?s).*\\bsuper::(\\{[^}]*)?\\bBAD\\b.*");

    private final String src;
    private int pos;
    private final Map<String, Object> consts = new LinkedHashMap<>();
    private final Map<String, Object> all = new HashMap<>();
    private final Set<String> enums = new HashSet<>();

    private RustLiteral(String src) {
        this.src = src;
    }

    /**
     * Parses the {@code const} items of {@code source}, in order.
     *
     * @throws IllegalArgumentException for any construct outside the subset
     */
    public static Map<String, Object> parse(String source) {
        RustLiteral p = new RustLiteral(source);
        p.file();
        return p.consts;
    }

    private IllegalArgumentException error(String what) {
        int line = 1;
        for (int i = 0; i < pos && i < src.length(); i++) {
            if (src.charAt(i) == '\n') {
                line++;
            }
        }
        int end = src.indexOf('\n', pos);
        String rest = src.substring(Math.min(pos, src.length()), end < 0 ? src.length() : end);
        return new IllegalArgumentException("line " + line + ": " + what + " at \"" + rest + "\"");
    }

    private void file() {
        while (true) {
            skipSpace();
            if (pos >= src.length()) {
                return;
            }
            if (peek() == '#') {
                attribute();
                continue;
            }
            String word = ident();
            if ("pub".equals(word)) {
                skipSpace();
                if (peek() == '(') {
                    skipBalanced();
                    skipSpace();
                }
                word = ident();
            }
            if ("const".equals(word)) {
                constItem();
            } else if ("type".equals(word)) {
                skipItem();
            } else if ("use".equals(word)) {
                useItem();
            } else if ("enum".equals(word)) {
                skipSpace();
                enums.add(ident());
                skipSpace();
                if (peek() != '{') {
                    throw error("expected { after enum name");
                }
                skipBalanced();
            } else if ("struct".equals(word)) {
                skipSpace();
                ident();
                skipSpace();
                if (peek() == '{') {
                    skipBalanced();
                } else {
                    if (peek() == '(') {
                        skipBalanced();
                        skipSpace();
                    }
                    expect(';');
                }
            } else {
                throw error("unsupported item \"" + word + "\"");
            }
        }
    }

    private void attribute() {
        expect('#');
        if (peek() == '!') {
            pos++;
        }
        skipSpace();
        if (peek() != '[') {
            throw error("expected [ after #");
        }
        skipBalanced();
    }

    private void constItem() {
        skipSpace();
        String name = ident();
        skipSpace();
        expect(':');
        // The type: everything up to the '=' outside brackets.
        int depth = 0;
        while (true) {
            if (pos >= src.length()) {
                throw error("unterminated const type");
            }
            char c = src.charAt(pos);
            if (c == '[' || c == '(' || c == '<') {
                depth++;
            } else if (c == ']' || c == ')' || c == '>') {
                depth--;
            } else if (c == '=' && depth == 0) {
                break;
            }
            pos++;
        }
        pos++;
        Object value = expr();
        skipSpace();
        expect(';');
        all.put(name, value);
        consts.put(name, value);
    }

    /**
     * An expression: a term, followed by any number of terms each added or subtracted, as in
     * {@code 5.0 + 1.0e-12}, evaluated left to right in the type of the terms as Rust evaluates a
     * constant expression.
     */
    private Object expr() {
        Object value = term();
        while (true) {
            int save = pos;
            skipSpace();
            if (pos >= src.length() || (peek() != '+' && peek() != '-')) {
                pos = save;
                return value;
            }
            char op = peek();
            pos++;
            Object rhs = term();
            value = arithmetic(value, op, rhs);
        }
    }

    private Object arithmetic(Object a, char op, Object b) {
        if (a instanceof Double && b instanceof Double) {
            double x = (Double) a;
            double y = (Double) b;
            return op == '+' ? x + y : x - y;
        }
        if (a instanceof Long && b instanceof Long) {
            long x = (Long) a;
            long y = (Long) b;
            return op == '+' ? x + y : x - y;
        }
        throw error("cannot apply " + op + " to " + a + " and " + b);
    }

    private Object term() {
        skipSpace();
        if (pos >= src.length()) {
            throw error("unexpected end of input");
        }
        char c = peek();
        if (c == '&') {
            pos++;
            return term();
        }
        if (c == '-') {
            pos++;
            return negate(term());
        }
        if (c == '[') {
            pos++;
            return list(']').values;
        }
        if (c == '(') {
            pos++;
            Seq s = list(')');
            return s.values.size() == 1 && !s.trailingComma ? s.values.get(0) : s.values;
        }
        if (c == '"') {
            pos++;
            return string();
        }
        if (c == 'r' && pos + 1 < src.length() && (src.charAt(pos + 1) == '"' || src.charAt(pos + 1) == '#')) {
            pos++;
            return rawString();
        }
        if (Character.isDigit(c)) {
            return number();
        }
        if (Character.isLetter(c) || c == '_') {
            return path();
        }
        throw error("unsupported expression");
    }

    private Object negate(Object v) {
        if (v instanceof Double) {
            return -(Double) v;
        }
        if (v instanceof Long) {
            return -(Long) v;
        }
        throw error("cannot negate " + v);
    }

    /** A comma-separated sequence; {@code trailingComma} distinguishes {@code (x,)} from {@code (x)}. */
    private static final class Seq {
        final List<Object> values = new ArrayList<>();
        boolean trailingComma;
    }

    private Seq list(char close) {
        Seq s = new Seq();
        while (true) {
            skipSpace();
            if (peek() == close) {
                pos++;
                return s;
            }
            s.values.add(expr());
            s.trailingComma = false;
            skipSpace();
            if (peek() == ',') {
                pos++;
                s.trailingComma = true;
            } else if (peek() != close) {
                throw error("expected , or " + close);
            }
        }
    }

    private Object path() {
        StringBuilder sb = new StringBuilder(ident());
        while (src.startsWith("::", pos)) {
            pos += 2;
            sb.append("::").append(ident());
        }
        String p = sb.toString();
        if ("concat".equals(p) && pos < src.length() && peek() == '!') {
            pos++;
            return concat();
        }
        String last = p.substring(p.lastIndexOf(':') + 1);
        int sep = p.indexOf("::");
        if (sep > 0 && enums.contains(p.substring(0, sep))) {
            return variant(last);
        }
        int save = pos;
        skipSpace();
        if (peek() == '{' && Character.isUpperCase(p.charAt(0))) {
            pos++;
            return struct();
        }
        pos = save;
        switch (p) {
            case "true":
                return true;
            case "false":
                return false;
            case "None":
                return null;
            case "Ok":
            case "Err":
                return variant(p);
            case "Some":
                skipSpace();
                expect('(');
                Object v = expr();
                skipSpace();
                // rustfmt puts a comma after an argument it writes on its own line.
                if (peek() == ',') {
                    pos++;
                    skipSpace();
                }
                expect(')');
                return v;
            case "f64::NAN":
            case "f32::NAN":
                return Double.NaN;
            case "f64::INFINITY":
                return Double.POSITIVE_INFINITY;
            case "f64::NEG_INFINITY":
                return Double.NEGATIVE_INFINITY;
            case "f64::MAX":
                return Double.MAX_VALUE;
            default:
                if ("BAD_VALUE".equals(last) && !all.containsKey(p)) {
                    return CValues.BAD;
                }
                if (all.containsKey(p)) {
                    return all.get(p);
                }
                if (isImportedVariant(p)) {
                    return variant(last);
                }
                throw error("unknown name \"" + p + "\"");
        }
    }

    /** The arguments of {@code concat!(...)}, after the {@code !}: string literals, joined. */
    private String concat() {
        skipSpace();
        expect('(');
        StringBuilder sb = new StringBuilder();
        for (Object part : list(')').values) {
            if (!(part instanceof String)) {
                throw error("concat! of a value that is not a string literal");
            }
            sb.append((String) part);
        }
        return sb.toString();
    }

    /**
     * Whether {@code p} names a variant of an enum the file imports rather than declares: a path
     * whose last two names start with capital letters, as in {@code ErrorCode::Rderr}.
     */
    private static boolean isImportedVariant(String p) {
        int sep = p.lastIndexOf("::");
        if (sep <= 0) {
            return false;
        }
        int start = p.lastIndexOf("::", sep - 1);
        String type = p.substring(start < 0 ? 0 : start + 2, sep);
        return Character.isUpperCase(type.charAt(0)) && Character.isUpperCase(p.charAt(sep + 2));
    }

    /** The fields of a struct literal, after its opening brace, as a map in field order. */
    private Map<String, Object> struct() {
        Map<String, Object> fields = new LinkedHashMap<>();
        while (true) {
            skipSpace();
            if (peek() == '}') {
                pos++;
                return fields;
            }
            String field = ident();
            skipSpace();
            expect(':');
            fields.put(field, expr());
            skipSpace();
            if (peek() == ',') {
                pos++;
            } else if (peek() != '}') {
                throw error("expected , or }");
            }
        }
    }

    /** An enum variant named {@code name}, with its fields if any follow. */
    private Map<String, Object> variant(String name) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("variant", name);
        skipSpace();
        if (pos < src.length() && peek() == '(') {
            pos++;
            List<Object> fields = list(')').values;
            v.put("value", fields.size() == 1 ? fields.get(0) : fields);
        }
        return v;
    }

    private Object number() {
        if (peek() == '0' && pos + 1 < src.length() && src.charAt(pos + 1) == 'x') {
            return hexNumber();
        }
        int start = pos;
        while (pos < src.length() && (Character.isDigit(peek()) || peek() == '_')) {
            pos++;
        }
        boolean isFloat = false;
        if (pos < src.length()
                && peek() == '.'
                && !(pos + 1 < src.length()
                        && (src.charAt(pos + 1) == '.' || Character.isLetter(src.charAt(pos + 1))))) {
            isFloat = true;
            pos++;
            while (pos < src.length() && (Character.isDigit(peek()) || peek() == '_')) {
                pos++;
            }
        }
        if (pos < src.length() && (peek() == 'e' || peek() == 'E')) {
            isFloat = true;
            pos++;
            if (peek() == '+' || peek() == '-') {
                pos++;
            }
            while (pos < src.length() && (Character.isDigit(peek()) || peek() == '_')) {
                pos++;
            }
        }
        String text = src.substring(start, pos).replace("_", "");
        if (pos < src.length() && (Character.isLetter(peek()) || peek() == '_')) {
            throw error("unsupported number suffix");
        }
        try {
            if (isFloat) {
                return Double.parseDouble(text);
            }
            BigInteger big = new BigInteger(text);
            return big.bitLength() < Long.SIZE ? (Object) big.longValue() : (Object) big;
        } catch (NumberFormatException e) {
            IllegalArgumentException err = error("bad number \"" + text + "\"");
            err.initCause(e);
            throw err;
        }
    }

    /** A hexadecimal integer such as {@code 0x3930ee3d0ff6ff8a}, which has no type suffix. */
    private Object hexNumber() {
        pos += 2;
        int start = pos;
        while (pos < src.length() && (Character.digit(peek(), 16) >= 0 || peek() == '_')) {
            pos++;
        }
        String text = src.substring(start, pos).replace("_", "");
        if (text.isEmpty() || (pos < src.length() && (Character.isLetter(peek()) || peek() == '_'))) {
            throw error("unsupported hexadecimal literal");
        }
        BigInteger big = new BigInteger(text, 16);
        return big.bitLength() < Long.SIZE ? (Object) big.longValue() : (Object) big;
    }

    private String string() {
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= src.length()) {
                throw error("unterminated string");
            }
            char c = src.charAt(pos++);
            if (c == '"') {
                return sb.toString();
            }
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            char e = src.charAt(pos++);
            switch (e) {
                case 'n':
                    sb.append('\n');
                    break;
                case 'r':
                    sb.append('\r');
                    break;
                case 't':
                    sb.append('\t');
                    break;
                case '0':
                    sb.append('\0');
                    break;
                case '\\':
                case '"':
                case '\'':
                    sb.append(e);
                    break;
                case 'x':
                    sb.append((char) Integer.parseInt(src.substring(pos, pos + 2), 16));
                    pos += 2;
                    break;
                case 'u': {
                    expect('{');
                    int close = src.indexOf('}', pos);
                    sb.appendCodePoint(
                            Integer.parseInt(src.substring(pos, close).replace("_", ""), 16));
                    pos = close + 1;
                    break;
                }
                case '\n':
                    while (pos < src.length() && Character.isWhitespace(peek())) {
                        pos++;
                    }
                    break;
                default:
                    throw error("unsupported string escape \\" + e);
            }
        }
    }

    private String rawString() {
        int hashes = 0;
        while (peek() == '#') {
            hashes++;
            pos++;
        }
        expect('"');
        StringBuilder close = new StringBuilder("\"");
        for (int i = 0; i < hashes; i++) {
            close.append('#');
        }
        int end = src.indexOf(close.toString(), pos);
        if (end < 0) {
            throw error("unterminated raw string");
        }
        String s = src.substring(pos, end);
        pos = end + close.length();
        return s;
    }

    private String ident() {
        int start = pos;
        while (pos < src.length() && (Character.isLetterOrDigit(peek()) || peek() == '_')) {
            pos++;
        }
        if (pos == start) {
            throw error("expected a name");
        }
        return src.substring(start, pos);
    }

    private char peek() {
        return pos < src.length() ? src.charAt(pos) : '\0';
    }

    private void expect(char c) {
        if (peek() != c) {
            throw error("expected " + c);
        }
        pos++;
    }

    /** Skips a bracketed group starting at the current '[' or '(', strings included. */
    private void skipBalanced() {
        int depth = 0;
        do {
            char c = src.charAt(pos);
            if (c == '"') {
                pos++;
                string();
                continue;
            }
            if (c == '[' || c == '(' || c == '{') {
                depth++;
            } else if (c == ']' || c == ')' || c == '}') {
                depth--;
            }
            pos++;
        } while (depth > 0 && pos < src.length());
    }

    /** A {@code use} item: skipped, except that {@code BAD_VALUE as NAME} makes NAME, and {@code super::BAD} makes BAD, the bad value. */
    private void useItem() {
        int start = pos;
        skipItem();
        Matcher m = BAD_ALIAS.matcher(src.substring(start, pos - 1));
        if (m.matches()) {
            all.put(m.group(1), CValues.BAD);
        } else if (BAD_IMPORT.matcher(src.substring(start, pos - 1)).matches()) {
            all.put("BAD", CValues.BAD);
        }
    }

    /** Skips past the ';' ending an item, ignoring any inside brackets, as in {@code [f64; 2]}. */
    private void skipItem() {
        int depth = 0;
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == '"') {
                pos++;
                string();
                continue;
            }
            pos++;
            if (c == '[' || c == '(' || c == '{') {
                depth++;
            } else if (c == ']' || c == ')' || c == '}') {
                depth--;
            } else if (c == ';' && depth == 0) {
                return;
            }
        }
        throw error("unterminated item");
    }

    private void skipSpace() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (Character.isWhitespace(c)) {
                pos++;
            } else if (src.startsWith("//", pos)) {
                int nl = src.indexOf('\n', pos);
                pos = nl < 0 ? src.length() : nl + 1;
            } else if (src.startsWith("/*", pos)) {
                int end = src.indexOf("*/", pos + 2);
                if (end < 0) {
                    throw error("unterminated comment");
                }
                pos = end + 2;
            } else {
                return;
            }
        }
    }
}
