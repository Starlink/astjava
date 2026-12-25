package uk.ac.starlink.ast;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * The graphical escape sequences of AST text ({@code %^50+}, {@code %+}, {@code %%} and the rest),
 * as far as C's {@code astGetC} and {@code uk.ac.starlink.ast.grf.GrfEscape} use them: a value read
 * as a string has them removed unless the program has switched them on ({@code astEscapes}).
 *
 * <p>This class is public only so that {@code GrfEscape}, in another package, can reach it; it is
 * support for {@code GrfEscape}, which is the class to use.
 *
 * <p>Ported from C {@code plot.c} ({@code astFindEscape}, {@code HasEscapes}, {@code
 * astStripEscapes} and {@code astEscapes}), with Rust {@code plot/text.rs} and {@code
 * attributes/mod.rs}.
 */
public final class Escapes {

    /**
     * The escape types of C's {@code grf.h}, as {@link #findEscape(String, int, int[])} returns
     * them.
     */
    static final int ESPER = 1;

    static final int ESSUP = 2;
    static final int ESSUB = 3;
    static final int ESGAP = 4;
    static final int ESBAC = 5;
    static final int ESSIZ = 6;
    static final int ESWID = 7;
    static final int ESFON = 8;
    static final int ESCOL = 9;
    static final int ESSTY = 10;
    static final int ESPOP = 11;
    static final int ESPSH = 12;
    static final int ESH = 13;
    static final int ESG = 14;

    /**
     * Whether escape sequences are kept in values read as strings. C holds this per thread; the
     * program has one, since an application may set it on one thread and draw on another.
     */
    private static final AtomicBoolean KEEP = new AtomicBoolean();

    /** On each thread, how many {@link #beginKeep} calls are open. */
    private static final ThreadLocal<int[]> KEEP_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    /** On each thread, how many {@link #beginRaw} calls are open. */
    private static final ThreadLocal<int[]> RAW_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    /** The size of C's buffer for text without its escape sequences ({@code AST__PLOT_STRIPESCAPES_BUFF_LEN}). */
    private static final int STRIP_BUFF_LEN = 50;

    /**
     * The delimiter before the exponent of a log Format and the delimiters ending a SkyAxis field
     * when escape sequences are kept (C's {@code exdel}, {@code hrdel}, {@code mndel}, {@code
     * scdel}, {@code dgdel}, {@code amdel} and {@code asdel}, whose defaults these are).
     */
    static final String EXDEL = "10%-%^50+%s70+";

    static final String HRDEL = "%-%^50+%s70+h%+";
    static final String MNDEL = "%-%^50+%s70+m%+";
    static final String SCDEL = "%-%^50+%s70+s%+";
    static final String DGDEL = "%-%^53+%s60+o%+";
    static final String AMDEL = "%-%^20+%s85+'%+";
    static final String ASDEL = "%-%^20+%s85+\"%+";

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
        return findEscape(text, from, null);
    }

    /** The escape type {@code c} introduces, or 0 if it introduces none. */
    private static int typeOf(char c) {
        switch (c) {
            case '%':
                return ESPER;
            case '^':
                return ESSUP;
            case 'v':
                return ESSUB;
            case '>':
                return ESGAP;
            case '<':
                return ESBAC;
            case 's':
                return ESSIZ;
            case 'w':
                return ESWID;
            case 'f':
                return ESFON;
            case 'c':
                return ESCOL;
            case 'g':
                return ESG;
            case 'h':
                return ESH;
            case 't':
                return ESSTY;
            case '-':
                return ESPSH;
            case '+':
                return ESPOP;
            default:
                return 0;
        }
    }

    /**
     * The value of the integer {@code sscanf( "%d" )} reads at {@code from} (white space, a sign
     * and digits), as C's {@code int}: a value out of range is clamped, as glibc does, where C
     * leaves it undefined.
     */
    private static int scanIntValue(String s, int from) {
        int i = from;
        while (i < s.length() && isSpace(s.charAt(i))) {
            i++;
        }
        boolean negative = i < s.length() && s.charAt(i) == '-';
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            i++;
        }
        long v = 0;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            v = Math.min(v * 10 + (s.charAt(i) - '0'), 1L << 32);
            i++;
        }
        long signed = negative ? -v : v;
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, signed));
    }

    /**
     * {@link #findEscape(String, int)} that also gives C's escape type and value: when the text at
     * {@code from} starts with an escape sequence, {@code typeAndValue} (if not null) receives its
     * type (one of {@code GRF__ESPER} to {@code GRF__ESG} of {@code grf.h}, 1 to 14) and its
     * value, which is -1 for a sequence that resets the attribute (such as {@code %s+}), 0 for one
     * with no value, and otherwise the number in the sequence. As in C, the type and value are not
     * defined when no escape sequence starts the text, and here are left as they were set by the
     * last sequence looked at, from 1 and 0.
     *
     * @param typeAndValue null, or an array of at least two elements to receive the type and value
     */
    public static int findEscape(String text, int from, int[] typeAndValue) {
        int n = text.length();
        int perc = -1;
        int b = -1;
        int a = from;
        int type = ESPER;
        int value = 0;
        int p;
        while ((p = text.indexOf('%', a)) >= 0) {
            perc = p;
            a = p + 1;
            char next = a < n ? text.charAt(a) : '\0';
            int t = typeOf(next);
            if (t == 0) {
                continue;
            }
            type = t;
            if (next == '%' || next == '-' || next == '+') {
                b = a + 1;
                break;
            }
            a++;
            if (a < n) {
                if (text.charAt(a) == '+') {
                    value = -1;
                    b = a + 1;
                    break;
                }
                int ndigit = scanInt(text, a);
                if (ndigit >= 0) {
                    value = scanIntValue(text, a);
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
        if (typeAndValue != null) {
            typeAndValue[0] = type;
            typeAndValue[1] = value;
        }
        if (b >= 0 && perc == from) {
            return b - from;
        }
        return -1 - ((b >= 0 ? perc : n) - from);
    }

    /**
     * Removes the graphical escape sequences from a text, unless {@link #setEscapes} has switched
     * them on, when the text is returned as it is. A text that holds an escape sequence is also cut
     * to its first 50 characters, as C cuts it.
     *
     * @param text the text
     * @return the text without its escape sequences
     */
    public static String stripEscapes(String text) {
        return KEEP.get() ? text : strip(text);
    }

    /**
     * The value of a string attribute as C's {@code astGetC} gives it, which jniast's typed getters
     * return: the escape sequences removed unless {@link #getEscapes} is on.
     *
     * @param value the stored value
     * @return the value to give the caller
     */
    static String visible(String value) {
        return KEEP.get() || RAW_DEPTH.get()[0] > 0 ? value : strip(value);
    }

    /**
     * Makes {@link #visible} give values as stored on this thread until the matching {@link
     * #endRaw}, for code that describes an Object, such as the text dump, rather than reports a
     * value to a caller.
     */
    static void beginRaw() {
        RAW_DEPTH.get()[0]++;
    }

    /** The result of {@code getter} with {@link #visible} giving values as stored. */
    static String raw(Supplier<String> getter) {
        beginRaw();
        try {
            return getter.get();
        } finally {
            endRaw();
        }
    }

    /**
     * Turns escape sequences on for the current thread until the matching {@link #endKeep}, as C's
     * {@code astEscapes( 1 )} does while a grid draws: values read as strings keep their escape
     * sequences, and formats that produce escape sequences do so.
     */
    static void beginKeep() {
        KEEP_DEPTH.get()[0]++;
        beginRaw();
    }

    /** Ends one {@link #beginKeep}. */
    static void endKeep() {
        endRaw();
        KEEP_DEPTH.get()[0]--;
    }

    /** C's {@code astEscapes( -1 )}: whether escape sequences are on, for the program or for this thread. */
    static boolean keeping() {
        return KEEP.get() || KEEP_DEPTH.get()[0] > 0;
    }

    /** Ends one {@link #beginRaw}. */
    static void endRaw() {
        RAW_DEPTH.get()[0]--;
    }

    /**
     * Sets whether escape sequences are kept in values read as strings, as C's {@code astEscapes}.
     *
     * @param keep whether to keep them
     * @return the previous setting
     */
    public static boolean setEscapes(boolean keep) {
        return KEEP.getAndSet(keep);
    }

    /** Whether escape sequences are kept in values read as strings. */
    public static boolean getEscapes() {
        return KEEP.get();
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
