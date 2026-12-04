package uk.ac.starlink.ast;

/**
 * The graphical escape sequences of AST text ({@code %^50+}, {@code %+}, {@code %%} and the rest),
 * as far as C's {@code astGetC} uses them: a value read as a string has them removed, since this
 * library, like C by default, does not keep them ({@code astEscapes} is never turned on).
 *
 * <p>Ported from C {@code plot.c} ({@code astFindEscape}, {@code HasEscapes} and {@code
 * astStripEscapes}), with Rust {@code plot/text.rs} and {@code attributes/mod.rs}.
 */
final class Escapes {

    /** The size of C's buffer for text without its escape sequences ({@code AST__PLOT_STRIPESCAPES_BUFF_LEN}). */
    private static final int STRIP_BUFF_LEN = 50;

    private Escapes() {}

    /** C's {@code isspace}. */
    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0b || c == 0x0c || c == '\r';
    }

    /**
     * The number of characters an integer takes at {@code from}, as C's {@code sscanf( "%d%n" )}
     * reads it (white space, a sign and digits), or -1 if there is none.
     */
    private static int scanInt(String s, int from) {
        int i = from;
        while (i < s.length() && isSpace(s.charAt(i))) {
            i++;
        }
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            i++;
        }
        int start = i;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            i++;
        }
        return i == start ? -1 : i - from;
    }

    /** Whether the characters of {@code s} from {@code from} to its end are all C white space. */
    private static boolean onlySpace(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            if (!isSpace(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * C's {@code astFindEscape} applied to the text of {@code text} from {@code from}: if an escape
     * sequence starts there, the number of characters it takes, as a positive number; otherwise
     * the number of characters before the first escape sequence, or to the end of the text if
     * there is none, as a negative number less one ({@code -1 - n}).
     *
     * <p>C reads the digits of an escape sequence with {@code sscanf( "%d%n+" )} and takes any
     * result but zero as a match. The digits must be followed by {@code +}, but {@code sscanf}
     * succeeds when they are not, and C then skips the character after the digits as if it were
     * the {@code +}; where the digits end the text, C's count runs past its end, and here stops at
     * the end, as in the Rust port. When only white space follows the escape character, {@code
     * sscanf} returns {@code EOF}, so C takes the escape character and the next character as an
     * escape sequence, as this method does (the Rust port does not).
     */
    static int findEscape(String text, int from) {
        int n = text.length();
        int perc = -1;
        int b = -1;
        int a = from;
        int p;
        while ((p = text.indexOf('%', a)) >= 0) {
            perc = p;
            a = p + 1;
            char next = a < n ? text.charAt(a) : '\0';
            if (next == '%' || next == '-' || next == '+') {
                b = a + 1;
                break;
            }
            if ("^v><swfcght".indexOf(next) < 0) {
                continue;
            }
            a++;
            if (a < n) {
                if (text.charAt(a) == '+') {
                    b = a + 1;
                    break;
                }
                int ndigit = scanInt(text, a);
                if (ndigit >= 0) {
                    b = Math.min(a + ndigit + 1, n);
                    break;
                }
                if (onlySpace(text, a)) {
                    // sscanf's EOF, with nothing read.
                    b = a + 1;
                    break;
                }
            }
        }
        if (b >= 0 && perc == from) {
            return b - from;
        }
        return -1 - ((b >= 0 ? perc : n) - from);
    }

    /** {@link #findEscape(String, int)} from the start of {@code text}. */
    static int findEscape(String text) {
        return findEscape(text, 0);
    }

    /** C's {@code HasEscapes}: whether {@code text} holds an escape sequence. */
    static boolean hasEscapes(String text) {
        int r = findEscape(text);
        return r >= 0 || -1 - r < text.length();
    }

    /** The number of bytes UTF-8 takes for the code point {@code cp}; an unpaired surrogate is written as one byte. */
    private static int utf8Length(int cp) {
        if (cp < 0x80 || (cp < Character.MIN_SUPPLEMENTARY_CODE_POINT && Character.isSurrogate((char) cp))) {
            return 1;
        } else if (cp < 0x800) {
            return 2;
        } else if (cp < Character.MIN_SUPPLEMENTARY_CODE_POINT) {
            return 3;
        } else {
            return 4;
        }
    }

    /**
     * C's {@code astStripEscapes}: {@code text} without its escape sequences. As C copies the
     * text into a buffer of 50 bytes, stopping when it is full, a text that has an escape sequence
     * is also cut to its first 50 bytes (a C quirk the Rust port mirrors); one that has none is
     * returned whole. Text that is not ASCII, which C predates, is cut before a character whose
     * UTF-8 bytes would not all fit, as in the Rust port. Each character is looked at a bounded
     * number of times, so the time is in proportion to the length of the text, as C's is.
     */
    static String strip(String text) {
        if (!hasEscapes(text)) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        int bytes = 0;
        int a = 0;
        int n = text.length();
        while (a < n && bytes < STRIP_BUFF_LEN) {
            int r = findEscape(text, a);
            if (r >= 0) {
                a += r;
                continue;
            }
            int end = a + (-1 - r);
            boolean full = false;
            int i = a;
            while (i < end) {
                int cp = text.codePointAt(i);
                int len = utf8Length(cp);
                if (bytes + len > STRIP_BUFF_LEN) {
                    full = true;
                    break;
                }
                out.appendCodePoint(cp);
                bytes += len;
                i += Character.charCount(cp);
            }
            if (full) {
                break;
            }
            a = Math.max(end, a + 1);
        }
        return out.toString();
    }
}
