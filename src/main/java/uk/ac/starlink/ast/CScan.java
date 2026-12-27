package uk.ac.starlink.ast;

import java.math.BigInteger;

/**
 * The parts of C's {@code strtod} and {@code sscanf} that AST uses to read numbers from strings.
 *
 * <p>{@link #strtod} is ported from Rust {@code frames/axis_format.rs} ({@code c_strtod}). It
 * reads as C's {@code strtod} does, and as {@code sscanf("%lf")} does on macOS: the longest prefix
 * that is a decimal or hexadecimal floating constant, an infinity or a NaN. The C standard instead
 * makes a {@code %lf} input item the longest prefix of a possible number, so a library following
 * it fails on "1e+x" or "0x", where this reads "1" or "0".
 */
final class CScan {

    private CScan() {}

    /** A number read from a string, and the index just after it. */
    static final class Num {
        final double value;
        final int end;

        Num(double value, int end) {
            this.value = value;
            this.end = end;
        }
    }

    /** Whether {@code c} is a C {@code isspace} character in the C locale. */
    static boolean isCSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000b' || c == '\f' || c == '\r';
    }

    /** C's {@code tolower} in the C locale: ASCII letters only. */
    static char toLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    /** {@code s} with its ASCII letters in lower case, as C's {@code tolower} in the C locale makes them. */
    static String toLower(String s) {
        StringBuilder b = null;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c >= 'A' && c <= 'Z') {
                if (b == null) {
                    b = new StringBuilder(s);
                }
                b.setCharAt(k, toLower(c));
            }
        }
        return b == null ? s : b.toString();
    }

    /** C's {@code toupper} in the C locale: ASCII letters only. */
    static char toUpper(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - ('a' - 'A')) : c;
    }

    /** {@code s} with each letter {@link #toUpper(char) in capitals}. */
    static String toUpper(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            sb.append(toUpper(s.charAt(i)));
        }
        return sb.toString();
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAsciiAlnum(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isHexDigit(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /**
     * Whether {@code s} holds the lower-case ASCII {@code word} at {@code at}, ignoring the case of
     * ASCII letters only, as {@code strtod} does in the C locale.
     */
    private static boolean startsWithIgnoreCase(String s, int at, String word) {
        if (at + word.length() > s.length()) {
            return false;
        }
        for (int k = 0; k < word.length(); k++) {
            if (toLower(s.charAt(at + k)) != word.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    private static int digits(String s, int from) {
        int k = from;
        while (k < s.length() && isDigit(s.charAt(k))) {
            k++;
        }
        return k - from;
    }

    /**
     * The decimal number in {@code s} from {@code from} to {@code to}: an optional sign, digits with
     * an optional point and at least one digit, then an optional exponent ({@code e} or {@code E},
     * an optional sign and at least one digit), correctly rounded, as {@code strtod} rounds it.
     *
     * <p>The leading zeros of the digits are dropped, and the exponent changed to match, before
     * the number is given to {@link Double#parseDouble} as one digit, a point, the rest and the
     * exponent. Java 8's parse (its {@code FloatingDecimal.readJavaFormatString}) replaces an
     * exponent larger than the number of digits allows with that limit without allowing for the
     * leading zeros after the point, which it has already taken from the exponent, so that a point,
     * a million zeros and {@code 15e+1000004} is infinite there, where it is 1500; later Java
     * allows for them, unless the exponent is beyond a tenth of {@code Integer.MAX_VALUE}. With
     * no leading zeros the limit is exact on every Java: a number past it is infinite or zero
     * either way. The exponent is accumulated in a {@code long}, stopping at {@code 2^50}, beyond
     * which every number overflows or underflows whatever its digits, so it cannot overflow.
     * Each character is looked at once.
     *
     * @throws NumberFormatException if the text is not such a number
     */
    static double parseDecimal(String s, int from, int to) {
        return Double.parseDouble(decimalText(s, from, to));
    }

    /**
     * The decimal number in {@code s} from {@code from} to {@code to}, as {@link #parseDecimal}
     * reads it, written for Java's parse with its leading zeros dropped and its exponent changed to
     * match: a sign if it is negative, then one digit, a point, the rest and the exponent, or
     * {@code 0} for zero. {@link Double#parseDouble} and {@link Float#parseFloat} share the Java 8
     * reader {@link #parseDecimal} describes, so each is given this text.
     *
     * @throws NumberFormatException if the text is not such a number
     */
    static String decimalText(String s, int from, int to) {
        int i = from;
        boolean neg = false;
        if (i < to && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            neg = s.charAt(i) == '-';
            i++;
        }
        StringBuilder sig = new StringBuilder();
        long fraction = 0;
        long ndigit = 0;
        boolean point = false;
        for (; i < to; i++) {
            char c = s.charAt(i);
            if (c == '.' && !point) {
                point = true;
            } else if (isDigit(c)) {
                ndigit++;
                if (point) {
                    fraction++;
                }
                if (sig.length() > 0 || c != '0') {
                    sig.append(c);
                }
            } else {
                break;
            }
        }
        long exp = 0;
        if (i < to && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            i++;
            boolean negExp = false;
            if (i < to && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                negExp = s.charAt(i) == '-';
                i++;
            }
            int start = i;
            for (; i < to && isDigit(s.charAt(i)); i++) {
                exp = Math.min(exp * 10 + (s.charAt(i) - '0'), 1L << 50);
            }
            if (i == start) {
                throw new NumberFormatException("no digits in the exponent of \"" + s.substring(from, to) + "\"");
            }
            exp = negExp ? -exp : exp;
        }
        if (ndigit == 0 || i != to) {
            throw new NumberFormatException("not a decimal number: \"" + s.substring(from, to) + "\"");
        }
        if (sig.length() == 0) {
            return neg ? "-0" : "0";
        }
        long x = exp - fraction + sig.length() - 1;
        StringBuilder text = new StringBuilder(sig.length() + 25);
        if (neg) {
            text.append('-');
        }
        text.append(sig.charAt(0));
        if (sig.length() > 1) {
            text.append('.').append(sig, 1, sig.length());
        }
        return text.append('e').append(x).toString();
    }

    /**
     * C's {@code strtod} on {@code s} from index {@code from}, without skipping leading white
     * space.
     *
     * @return the value and the index after it, or null if no prefix is a number
     */
    static Num strtod(String s, int from) {
        int i = from;
        boolean neg = false;
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            neg = s.charAt(i) == '-';
            i++;
        }
        if (startsWithIgnoreCase(s, i, "infinity")) {
            return new Num(neg ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY, i + 8);
        }
        if (startsWithIgnoreCase(s, i, "inf")) {
            return new Num(neg ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY, i + 3);
        }
        if (startsWithIgnoreCase(s, i, "nan")) {
            // "nan" may be followed by a parenthesised sequence of letters, digits and
            // underscores, taken only when it is closed.
            int end = i + 3;
            if (end < s.length() && s.charAt(end) == '(') {
                int k = end + 1;
                while (k < s.length() && (isAsciiAlnum(s.charAt(k)) || s.charAt(k) == '_')) {
                    k++;
                }
                if (k < s.length() && s.charAt(k) == ')') {
                    end = k + 1;
                }
            }
            return new Num(Double.NaN, end);
        }
        if (i + 1 < s.length() && s.charAt(i) == '0' && (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X')) {
            Num hex = hexFloat(s, i + 2);
            if (hex != null) {
                return new Num(neg ? -hex.value : hex.value, hex.end);
            }
            // "0x" with no hexadecimal digits is the number 0.
            return new Num(neg ? -0.0 : 0.0, i + 1);
        }

        // Decimal: digits with an optional point, at least one digit, then an optional exponent
        // with at least one digit.
        int j = i + digits(s, i);
        int ndig = j - i;
        if (j < s.length() && s.charAt(j) == '.') {
            int frac = digits(s, j + 1);
            ndig += frac;
            j += 1 + frac;
        }
        if (ndig == 0) {
            return null;
        }
        if (j < s.length() && (s.charAt(j) == 'e' || s.charAt(j) == 'E')) {
            int k = j + 1;
            if (k < s.length() && (s.charAt(k) == '+' || s.charAt(k) == '-')) {
                k++;
            }
            int exp = digits(s, k);
            if (exp > 0) {
                j = k + exp;
            }
        }
        // Correctly rounded, as strtod is, on every Java (parseDecimal).
        double v = parseDecimal(s, i, j);
        return new Num(neg ? -v : v, j);
    }

    /**
     * The hexadecimal floating constant starting at {@code from}, just after "0x": hexadecimal
     * digits with an optional point, at least one digit, then an optional binary exponent with at
     * least one decimal digit. Rounded to nearest, ties to even, as strtod rounds; Java's parsing of
     * a hexadecimal floating literal rounds the same way.
     */
    private static Num hexFloat(String s, int from) {
        int k = from;
        while (k < s.length() && isHexDigit(s.charAt(k))) {
            k++;
        }
        String intPart = s.substring(from, k);
        String fracPart = "";
        int j = k;
        if (j < s.length() && s.charAt(j) == '.') {
            int f = j + 1;
            while (f < s.length() && isHexDigit(s.charAt(f))) {
                f++;
            }
            fracPart = s.substring(j + 1, f);
            j = f;
        }
        if (intPart.isEmpty() && fracPart.isEmpty()) {
            return null;
        }
        long exp2 = 0;
        if (j < s.length() && (s.charAt(j) == 'p' || s.charAt(j) == 'P')) {
            int e = j + 1;
            boolean negExp = false;
            if (e < s.length() && (s.charAt(e) == '+' || s.charAt(e) == '-')) {
                negExp = s.charAt(e) == '-';
                e++;
            }
            int n = digits(s, e);
            if (n > 0) {
                for (int d = e; d < e + n; d++) {
                    // Any exponent this large already overflows or underflows.
                    exp2 = Math.min(exp2 * 10 + (s.charAt(d) - '0'), 1L << 40);
                }
                exp2 = negExp ? -exp2 : exp2;
                j = e + n;
            }
        }
        String lit = "0x" + (intPart.isEmpty() ? "0" : intPart) + "." + fracPart + "p" + exp2;
        return new Num(Double.parseDouble(lit), j);
    }

    private static int skipSpace(String s, int i) {
        while (i < s.length() && isCSpace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    /** Whether a value holds a character that is not white space, as C's {@code "%*s"} needs. */
    static boolean hasWord(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!isCSpace(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * C's {@code sscanf( value, " %lg %n%*s %n" )} reading all of the value: a number, then one
     * word after white space. Gives the number and the index of the word, or null.
     */
    static double[] numberThenWord(String value) {
        int n = value.length();
        Num num = strtod(value, skipSpace(value, 0));
        if (num == null) {
            return null;
        }
        int off = skipSpace(value, num.end);
        int i = off;
        while (i < n && !isCSpace(value.charAt(i))) {
            i++;
        }
        if (i == off) {
            return null;
        }
        return skipSpace(value, i) == n ? new double[] {num.value, off} : null;
    }

    /**
     * {@code sscanf(s, " %lf %n")} consuming the whole string: the value, or null if the string is
     * not one number with optional surrounding white space.
     */
    static Double scanDouble(String s) {
        Num n = strtod(s, skipSpace(s, 0));
        return n != null && skipSpace(s, n.end) == s.length() ? n.value : null;
    }

    /** {@code sscanf(s, " %f %n")} consuming the whole string, or null. */
    static Float scanFloat(String s) {
        int start = skipSpace(s, 0);
        Num n = strtod(s, start);
        if (n == null || skipSpace(s, n.end) != s.length()) {
            return null;
        }
        // strtof rounds the decimal directly to float; rounding through double could differ in
        // the last bit.
        String tok = s.substring(start, n.end);
        boolean decimal = Double.isFinite(n.value) && !toLower(tok).contains("x");
        return decimal ? Float.parseFloat(decimalText(tok, 0, tok.length())) : (float) n.value;
    }

    /**
     * The value of the decimal digits {@code s[from, end)}, after an optional sign at {@code from},
     * or null if a {@code long} cannot hold it. Leading zeros are skipped before the digits are
     * converted, so the time taken is proportional to the length of the text.
     */
    static Long exactLong(String s, int from, int end) {
        int i = from;
        boolean neg = false;
        if (i < end && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            neg = s.charAt(i) == '-';
            i++;
        }
        while (i < end - 1 && s.charAt(i) == '0') {
            i++;
        }
        // Twenty significant digits are at least 10^19, beyond the range of a long.
        if (end - i > 19) {
            return null;
        }
        BigInteger v = new BigInteger((neg ? "-" : "") + s.substring(i, end));
        return v.bitLength() > 63 ? null : v.longValue();
    }

    /**
     * The start and end of the optionally signed integer that {@code sscanf(s, " %ld %n")} reads
     * when it consumes the whole string, or null if it does not.
     */
    private static int[] longSpan(String s) {
        int i = skipSpace(s, 0);
        int start = i;
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            i++;
        }
        int n = digits(s, i);
        if (n == 0 || skipSpace(s, i + n) != s.length()) {
            return null;
        }
        return new int[] {start, i + n};
    }

    /**
     * {@code sscanf(s, " %ld %n")} consuming the whole string, or null. Out of range values
     * saturate, as {@code strtol} does.
     */
    static Long scanLong(String s) {
        int[] span = longSpan(s);
        if (span == null) {
            return null;
        }
        Long v = exactLong(s, span[0], span[1]);
        if (v != null) {
            return v;
        }
        return s.charAt(span[0]) == '-' ? Long.MIN_VALUE : Long.MAX_VALUE;
    }

    /**
     * {@code sscanf(s, " %ld %n")} consuming the whole string, with a value a {@code long} holds
     * exactly: the value, or null if the string is not such a number or the number is out of range.
     */
    static Long scanExactLong(String s) {
        int[] span = longSpan(s);
        return span == null ? null : exactLong(s, span[0], span[1]);
    }

    /**
     * {@code sscanf(s, " %d %n")} consuming the whole string, or null. A value outside the
     * {@code int} range is read as {@code strtol} reads it and then narrowed to {@code int}.
     */
    static Integer scanInt(String s) {
        Long v = scanLong(s);
        return v == null ? null : (int) (long) v;
    }

    /**
     * The integer that {@code sscanf}'s {@code %d} reads at {@code from} in {@code s}, after optional
     * white space and a sign, and the index just past it, or null if there is none. A value outside
     * the {@code int} range is read as {@code strtol} reads it and then narrowed to {@code int}.
     */
    static int[] scanIntAt(String s, int from) {
        int start = skipSpace(s, from);
        boolean signed = start < s.length() && (s.charAt(start) == '-' || s.charAt(start) == '+');
        int first = signed ? start + 1 : start;
        int n = digits(s, first);
        if (n == 0) {
            return null;
        }
        Long v = exactLong(s, start, first + n);
        if (v == null) {
            v = s.charAt(start) == '-' ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return new int[] {(int) (long) v, first + n};
    }

    /**
     * The number {@code s} holds, ignoring white space around it, or {@code AST__BAD} if it is not a
     * number. It is read as {@code sscanf} reads a {@code %lg} field, so an infinity, a NaN and a
     * hexadecimal constant are numbers.
     */
    // C: memory.c astChr2Double. Its second scan, " %d. %n", runs whatever the first gave, so an
    // integer that a point ends has the value of an int.
    static double chr2Double(String s) {
        int end = s.length();
        while (end > 0 && isCSpace(s.charAt(end - 1))) {
            end--;
        }
        if (end > 1 && s.charAt(end - 1) == '.' && !isCSpace(s.charAt(end - 2))) {
            Integer whole = scanInt(s.substring(0, end - 1));
            if (whole != null) {
                return whole;
            }
        }
        Double value = scanDouble(s);
        return value == null ? AstObject.AST__BAD : value;
    }
}
