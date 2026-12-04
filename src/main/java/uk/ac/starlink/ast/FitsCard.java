package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * A single FITS header card: keyword, typed value and comment, with the flags a FitsChan keeps for
 * it. Parsing follows C's {@code Split} and formatting C's {@code FormatCard} and {@code
 * EncodeValue} (fitschan.c), for the 80-character card format of the FITS standard.
 *
 * <p>Ported from Rust {@code fitschan/card.rs}.
 */
final class FitsCard {

    /** The length of a header card. */
    static final int FITS_CARD_LEN = 80;

    /** The length of the keyword name field, columns 1 to 8. */
    static final int FITS_NAME_LEN = 8;

    /** The column (1-based) in which a comment starts when it fits, C's {@code FITSCOMCOL}. */
    static final int FITS_COM_COL = 32;

    /** The column (0-based) in which right-justified numbers and logical values end. */
    private static final int FITS_RL_COL = 29;

    /** The width of the imaginary part of a complex value, C's {@code FITSIMCOL - FITSRLCOL}. */
    private static final int IMAG_WIDTH = 20;

    /** The column (1-based) in which a quoted string ends at the earliest, C's {@code FITSSTCOL}. */
    private static final int FITS_ST_COL = 20;

    /**
     * The number of decimal digits in {@code INT_MAX}, C's {@code int_dig} in {@code Split}: an
     * integer with this many digits or more is held as a 64-bit integer.
     */
    private static final int INT_DIG = 10;

    /** The kinds of value a card holds. */
    enum Kind {
        /** An integer whose value fits an {@code int}. */
        INT,
        /** An integer held as a {@code long}. */
        KINT,
        /** A floating point value. */
        FLOAT,
        /** A string. */
        STRING,
        /** A logical value. */
        LOGICAL,
        /** A complex floating point value. */
        COMPLEX_FLOAT,
        /** A complex integer value. */
        COMPLEX_INT,
        /** A commentary card (COMMENT, HISTORY, a blank keyword, or no '=' in column 9). */
        COMMENT,
        /** A keyword with no value. */
        UNDEF,
        /** A {@code CONTINUE} card continuing a long string. */
        CONTINUE
    }

    /**
     * The data type of a card's value as the CardType attribute gives it, with C's codes {@code
     * AST__NOTYPE} (-1) to {@code AST__KINT} (9).
     */
    enum CardType {
        /** No current card: the FitsChan is at end-of-file. */
        NO_TYPE(-1),
        /** A commentary card. */
        COMMENT(0),
        /** An integer that fits an {@code int}. */
        INT(1),
        /** A floating value. */
        FLOAT(2),
        /** A string. */
        STRING(3),
        /** A complex floating value. */
        COMPLEXF(4),
        /** A complex integer value. */
        COMPLEXI(5),
        /** A logical value. */
        LOGICAL(6),
        /** A {@code CONTINUE} card. */
        CONTINUE(7),
        /** A keyword with no value. */
        UNDEF(8),
        /** An integer held as a 64-bit integer. */
        KINT(9);

        /** The names a dump gives the types, indexed by code (fitschan.c {@code type_names}). */
        private static final String[] TYPE_NAMES = {
            "comment",
            "integer",
            "floating point",
            "string",
            "complex floating point",
            "complex integer",
            "logical",
            "continuation string",
            "undef",
            "64 bit integer",
        };

        private final int cCode;

        CardType(int cCode) {
            this.cCode = cCode;
        }

        /** C's integer code for the type. */
        int code() {
            return cCode;
        }

        /** The name a dump gives the type, or null for {@link #NO_TYPE}. */
        String dumpName() {
            return cCode < 0 ? null : TYPE_NAMES[cCode];
        }

        /** The type a dump names, ignoring case, as C's {@code FindString} matches it; or null. */
        static CardType fromDumpName(String name) {
            for (int i = 0; i < TYPE_NAMES.length; i++) {
                if (equalsIgnoreAsciiCase(TYPE_NAMES[i], name)) {
                    return values()[i + 1];
                }
            }
            return null;
        }
    }

    /** A typed card value. */
    static final class Value {
        /** The undefined value of a keyword with no value. */
        static final Value UNDEF = new Value(Kind.UNDEF, 0, 0, 0, 0, null, false);

        final Kind kind;

        /** An integer value, or the real part of a complex integer. */
        final long i;

        /** The imaginary part of a complex integer. */
        final long iIm;

        /** A floating value, or the real part of a complex floating value. */
        final double d;

        /** The imaginary part of a complex floating value. */
        final double dIm;

        /** A string, continuation string or commentary text. */
        final String s;

        /** A logical value. */
        final boolean b;

        private Value(Kind kind, long i, long iIm, double d, double dIm, String s, boolean b) {
            this.kind = kind;
            this.i = i;
            this.iIm = iIm;
            this.d = d;
            this.dIm = dIm;
            this.s = s;
            this.b = b;
        }

        static Value ofInt(long v) {
            return new Value(Kind.INT, v, 0, 0, 0, null, false);
        }

        static Value ofKInt(long v) {
            return new Value(Kind.KINT, v, 0, 0, 0, null, false);
        }

        static Value ofFloat(double v) {
            return new Value(Kind.FLOAT, 0, 0, v, 0, null, false);
        }

        static Value ofString(String v) {
            return new Value(Kind.STRING, 0, 0, 0, 0, v, false);
        }

        static Value ofContinue(String v) {
            return new Value(Kind.CONTINUE, 0, 0, 0, 0, v, false);
        }

        static Value ofComment(String v) {
            return new Value(Kind.COMMENT, 0, 0, 0, 0, v, false);
        }

        static Value ofLogical(boolean v) {
            return new Value(Kind.LOGICAL, 0, 0, 0, 0, null, v);
        }

        static Value ofComplexFloat(double re, double im) {
            return new Value(Kind.COMPLEX_FLOAT, 0, 0, re, im, null, false);
        }

        static Value ofComplexInt(long re, long im) {
            return new Value(Kind.COMPLEX_INT, re, im, 0, 0, null, false);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Value)) {
                return false;
            }
            Value v = (Value) o;
            return kind == v.kind
                    && i == v.i
                    && iIm == v.iIm
                    && Double.doubleToLongBits(d) == Double.doubleToLongBits(v.d)
                    && Double.doubleToLongBits(dIm) == Double.doubleToLongBits(v.dIm)
                    && Objects.equals(s, v.s)
                    && b == v.b;
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, i, iIm, d, dIm, s, b);
        }

        @Override
        public String toString() {
            return kind + "(" + i + "," + iIm + "," + d + "," + dIm + "," + s + "," + b + ")";
        }
    }

    /**
     * How a read has used a card, C's {@code USED} and {@code PROVISIONALLY_USED} flags: a card
     * consumed by a read is treated as no longer existing, but stays in the list to position cards
     * written later.
     */
    enum Consumption {
        /** Not consumed. */
        FREE,
        /** Used by the read in progress. */
        PROVISIONAL,
        /** Consumed by a completed read. */
        USED
    }

    /** A card's flags, C's bit mask (fitschan.c): consumption, protection and the "new" marks. */
    static final class Flags {
        /** How a read has used the card. */
        Consumption consumption = Consumption.FREE;

        /** Set by {@code astRetainFits}: the card is never consumed. */
        boolean retained;

        /** Added during the current write, C's {@code NEW1}. */
        boolean newWrite;

        /** Added during the current axis-description pass of a write, C's {@code NEW2}. */
        boolean newVersion;

        /**
         * A translation a read made of the header's cards: the card is in C's FitsChan of
         * translations ({@code SpecTrans}'s {@code ret}), not in the header.
         */
        boolean translation;

        Flags copy() {
            Flags f = new Flags();
            f.consumption = consumption;
            f.retained = retained;
            f.newWrite = newWrite;
            f.newVersion = newVersion;
            f.translation = translation;
            return f;
        }

        /** The flags as C's bit mask: USED 1, PROVISIONALLY_USED 2, NEW1 4, NEW2 8, PROTECTED 16. */
        long cBits() {
            long bits;
            switch (consumption) {
                case FREE:
                    bits = 0;
                    break;
                case USED:
                    bits = 1;
                    break;
                case PROVISIONAL:
                    bits = 2;
                    break;
                default:
                    throw Ast.err(AstException.AST__INTER, "FitsCard: unexpected consumption " + consumption);
            }
            return bits | (newWrite ? 4 : 0) | (newVersion ? 8 : 0) | (retained ? 16 : 0);
        }

        /** The flags C's bit mask holds; a card both used and provisionally used is used. */
        static Flags fromCBits(long bits) {
            Flags f = new Flags();
            if ((bits & 1) != 0) {
                f.consumption = Consumption.USED;
            } else if ((bits & 2) != 0) {
                f.consumption = Consumption.PROVISIONAL;
            } else {
                f.consumption = Consumption.FREE;
            }
            f.newWrite = (bits & 4) != 0;
            f.newVersion = (bits & 8) != 0;
            f.retained = (bits & 16) != 0;
            return f;
        }
    }

    /** A card and whether its value was one whose type could not be determined. */
    static final class Split {
        final FitsCard card;

        /** Whether C's {@code Split} reports a {@code badkeyvalue} warning for the card. */
        final boolean badValue;

        Split(FitsCard card, boolean badValue) {
            this.card = card;
            this.badValue = badValue;
        }
    }

    /** The keyword: at most 8 characters, upper case, without trailing spaces; empty if blank. */
    String keyword;

    /** The value. */
    Value value;

    /** The comment after the value, or null if there is none. */
    String comment;

    /** The flags. */
    Flags flags = new Flags();

    FitsCard(String keyword, Value value, String comment) {
        this.keyword = keyword;
        this.value = value;
        this.comment = comment;
    }

    /** A copy of the card, with its own flags. */
    FitsCard copy() {
        FitsCard c = new FitsCard(keyword, value, comment);
        c.flags = flags.copy();
        return c;
    }

    // MODERN-JAVA(21): a switch expression over a sealed Value hierarchy.
    /** The card's data type, as the CardType attribute gives it for the current card. */
    CardType cardType() {
        switch (value.kind) {
            case INT:
                return CardType.INT;
            case KINT:
                return CardType.KINT;
            case FLOAT:
                return CardType.FLOAT;
            case STRING:
                return CardType.STRING;
            case LOGICAL:
                return CardType.LOGICAL;
            case COMPLEX_FLOAT:
                return CardType.COMPLEXF;
            case COMPLEX_INT:
                return CardType.COMPLEXI;
            case COMMENT:
                return CardType.COMMENT;
            case UNDEF:
                return CardType.UNDEF;
            case CONTINUE:
                return CardType.CONTINUE;
            default:
                throw Ast.err(AstException.AST__INTER, "FitsCard: unexpected value kind " + value.kind);
        }
    }

    /** The keyword as C's {@code CardName} gives it: 8 spaces for a blank keyword. */
    String cName() {
        return keyword.isEmpty() ? "        " : keyword;
    }

    /**
     * The comment as C's {@code CardComm} gives it: for a commentary card the text from column 9,
     * leading and trailing blanks included, as C's {@code NewCard} keeps them; otherwise the
     * comment after the value. Null when there is none.
     */
    String cComment() {
        if (value.kind == Kind.COMMENT) {
            return isBlank(value.s) ? null : value.s;
        }
        return comment == null || comment.isEmpty() ? null : comment;
    }

    /** Whether a completed read has consumed the card, so it is excluded from output. */
    boolean isConsumed() {
        return flags.consumption == Consumption.USED;
    }

    // ------------------------------------------------------------------
    // Parsing
    // ------------------------------------------------------------------

    /** Whether {@code c} may appear in a keyword name: a letter, digit, '-' or '_' (C's {@code isFits}). */
    private static boolean isFitsNameChar(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
    }

    /** Whether {@code c} is a printing ASCII character other than a space. */
    private static boolean isGraphic(char c) {
        return c > ' ' && c < 127;
    }

    // ------------------------------------------------------------------
    // The characters a card made by a FitsChan may hold
    // ------------------------------------------------------------------

    /**
     * Whether {@code c} has Unicode's White_Space property, which includes every character C's
     * {@code isspace} accepts.
     */
    static boolean isUnicodeWhiteSpace(char c) {
        return (c >= '\t' && c <= '\r')
                || c == ' '
                || c == '\u0085'
                || c == '\u00a0'
                || c == '\u1680'
                || (c >= '\u2000' && c <= '\u200a')
                || c == '\u2028'
                || c == '\u2029'
                || c == '\u202f'
                || c == '\u205f'
                || c == '\u3000';
    }

    /** {@code s} without the Unicode white space at either end. */
    static String trimUnicode(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && isUnicodeWhiteSpace(s.charAt(a))) {
            a++;
        }
        while (b > a && isUnicodeWhiteSpace(s.charAt(b - 1))) {
            b--;
        }
        return s.substring(a, b);
    }

    /**
     * The comment a card with a value keeps for {@code comment}: without white space at either
     * end, as C's {@code NewCard} keeps it without blanks, or null if nothing is left.
     */
    static String cardComment(String comment) {
        if (comment == null) {
            return null;
        }
        String t = trimUnicode(comment);
        return t.isEmpty() ? null : t;
    }

    /**
     * The index of the first character of {@code text} a FITS header may not hold, one that is not
     * printable ASCII (FITS Standard 4.0, section 4.1.1), or -1 if there is none.
     */
    private static int illegalChar(String text) {
        for (int k = 0; k < text.length(); k++) {
            char c = text.charAt(k);
            if (c < ' ' || c > '~') {
                return k;
            }
        }
        return -1;
    }

    /**
     * The error for {@code text}, given to or made by {@code method}, which holds the character at
     * {@code k}: the text and the character are shown as the Rust port shows them, with control
     * characters escaped.
     */
    private static AstException illegalCharError(String method, String what, String text, int k) {
        int cp = text.codePointAt(k);
        StringBuilder ch = new StringBuilder("'");
        escape(ch, cp, true);
        ch.append('\'');
        StringBuilder shown = new StringBuilder();
        text.codePoints().forEach(c -> escape(shown, c, false));
        return Ast.err(
                AstException.AST__BDFTS,
                method + "(FitsChan): " + what + " \"" + shown + "\" holds " + ch + " (U+"
                        + String.format(Locale.ROOT, "%04X", cp)
                        + "), but a FITS header may hold only printable ASCII characters.");
    }

    /**
     * Appends {@code cp} as Rust shows it in a string by {@code str::escape_debug} or, with {@code
     * inChar}, as a character by its Debug form: a backslash before a backslash, before a single
     * quote, and, in a string, before a double quote; the usual escapes for a tab, new line,
     * carriage return and NUL; and for any other control character a backslash, {@code u} and its
     * code in hexadecimal in braces. Rust also escapes in that way the characters outside ASCII
     * that its own tables take not to be printable, such as U+00A0, U+00AD and U+200B, and the
     * combining marks; those are appended as they are.
     */
    private static void escape(StringBuilder b, int cp, boolean inChar) {
        if (cp == '\t') {
            b.append("\\t");
        } else if (cp == '\n') {
            b.append("\\n");
        } else if (cp == '\r') {
            b.append("\\r");
        } else if (cp == 0) {
            b.append("\\0");
        } else if (cp == '\\' || cp == '\'' || (!inChar && cp == '"')) {
            b.append('\\').appendCodePoint(cp);
        } else if (Character.getType(cp) == Character.CONTROL) {
            b.append("\\u{").append(Integer.toHexString(cp)).append('}');
        } else {
            b.appendCodePoint(cp);
        }
    }

    /**
     * Checks that the card text {@code card} given to {@code method}, a setter's keyword name,
     * holds only printable ASCII characters once it is cut as C cuts a card: at a NUL, and before
     * the control characters that end it, such as a carriage return. A card read from a header is
     * stored whatever it holds, as in C; one a FitsChan makes is refused, as the Rust port refuses
     * it.
     *
     * @throws AstException with status {@code AST__BDFTS} if it holds any other character
     */
    static void checkCardText(String card, String method) {
        int nul = card.indexOf('\0');
        String c = nul < 0 ? card : card.substring(0, nul);
        int n = c.length();
        while (n > 0 && c.charAt(n - 1) < 128 && Character.isISOControl(c.charAt(n - 1))) {
            n--;
        }
        c = c.substring(0, n);
        int k = illegalChar(c);
        if (k >= 0) {
            throw illegalCharError(method, "The FITS header card", c, k);
        }
    }

    /**
     * Checks that a value or comment given to {@code method} for a card holds only printable ASCII
     * characters.
     *
     * @throws AstException with status {@code AST__BDFTS} if it holds any other character
     */
    static void checkCardField(String field, String method) {
        int k = illegalChar(field);
        if (k >= 0) {
            throw illegalCharError(method, "The text", field, k);
        }
    }

    /**
     * Checks that this card, made by {@code method}, holds only printable ASCII characters in its
     * keyword, its text value and its comment.
     *
     * @throws AstException with status {@code AST__BDFTS} if it holds any other character
     */
    void checkCharacters(String method) {
        boolean text = value.kind == Kind.STRING || value.kind == Kind.CONTINUE || value.kind == Kind.COMMENT;
        for (String field : new String[] {keyword, text ? value.s : "", comment == null ? "" : comment}) {
            int k = illegalChar(field);
            if (k >= 0) {
                throw illegalCharError(method, "The " + keyword + " card would hold the text", field, k);
            }
        }
    }

    /**
     * {@code s} with its ASCII lower-case letters made upper-case and every other character left
     * as it is, as C's {@code toupper} in the C locale changes them.
     */
    static String upperAscii(String s) {
        StringBuilder b = null;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c >= 'a' && c <= 'z') {
                if (b == null) {
                    b = new StringBuilder(s);
                }
                b.setCharAt(k, (char) (c - 'a' + 'A'));
            }
        }
        return b == null ? s : b.toString();
    }

    /** C's {@code tolower} in the C locale: an ASCII upper-case letter made lower-case. */
    static char lowerAscii(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c - 'A' + 'a') : c;
    }

    /**
     * Whether {@code a} and {@code b} are equal ignoring the case of ASCII letters only; false if
     * either is null.
     */
    static boolean equalsIgnoreAsciiCase(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) {
            return false;
        }
        for (int k = 0; k < a.length(); k++) {
            if (lowerAscii(a.charAt(k)) != lowerAscii(b.charAt(k))) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code s} is empty or all white space. */
    static boolean isBlank(String s) {
        for (int k = 0; k < s.length(); k++) {
            if (!CScan.isCSpace(s.charAt(k))) {
                return false;
            }
        }
        return true;
    }

    /** {@code s} without trailing white space. */
    static String trimEnd(String s) {
        int n = s.length();
        while (n > 0 && CScan.isCSpace(s.charAt(n - 1))) {
            n--;
        }
        return s.substring(0, n);
    }

    /** {@code s} without leading or trailing white space. */
    static String trim(String s) {
        int a = 0;
        while (a < s.length() && CScan.isCSpace(s.charAt(a))) {
            a++;
        }
        return trimEnd(s.substring(a));
    }

    /** C's {@code ChrLen}: the length of {@code s} without trailing blanks and non-printing characters. */
    static int chrLen(String s) {
        int n = s.length();
        while (n > 0 && !isGraphic(s.charAt(n - 1))) {
            n--;
        }
        return n;
    }

    /**
     * Validates the keyword name of a card, giving the text of the {@code badkeyname} warning C's
     * {@code CheckFitsName} gives for an illegal character, or null for a legal or blank name. The
     * name is the one C's {@code Split} checks: the first 8 columns, in their own case, of the card
     * without the non-printing characters that end it, then without the white space that ends
     * them. A column is a byte of the card's UTF-8 form; a character that spans column 8 is kept
     * whole, as C keeps its first byte. An '=' is an error in C, not a warning, so it gives null
     * here; so does a space, for which C's chain has no branch (fitschan.c:6072-6095).
     */
    static String checkFitsName(String input) {
        String card = prepare(input).card;
        int b = 0;
        int i = 0;
        while (i < card.length() && b < FITS_NAME_LEN) {
            int cp = card.codePointAt(i);
            b += utf8Length(cp);
            i += Character.charCount(cp);
        }
        String trimmed = trimEnd(card.substring(0, i));
        if (trimmed.isEmpty()) {
            return null;
        }
        // A character outside the Basic Multilingual Plane is named whole, not by its first char.
        int k = 0;
        while (k < trimmed.length()) {
            int c = trimmed.codePointAt(k);
            if (c >= Character.MIN_SUPPLEMENTARY_CODE_POINT || !isFitsNameChar((char) c)) {
                if (c == '=') {
                    return null;
                }
                if (c < ' ') {
                    return "The FITS keyword name ('" + trimmed
                            + "') contains an illegal non-printing character (ascii value " + c + ").";
                }
                if (c > ' ') {
                    return "The FITS keyword name ('" + trimmed + "') contains an illegal character ('"
                            + new String(Character.toChars(c)) + "').";
                }
                return null;
            }
            k += Character.charCount(c);
        }
        return null;
    }

    /**
     * Breaks warning text into lines of about 60 characters at word boundaries, as C's {@code
     * Warn} (fitschan.c:35129-35223) does; each line is the value of one {@code ASTWARN} card.
     */
    static List<String> wrapWarningText(String text) {
        List<String> lines = new ArrayList<>();
        int b = text.length();
        int a = 0;
        while (a < b) {
            int c = a + 60;
            if (c >= b) {
                c = b - 1;
            } else {
                while (c > a && !isAsciiWhitespace(text.charAt(c))) {
                    c--;
                }
            }
            lines.add(text.substring(a, c + 1));
            a = c + 1;
        }
        return lines;
    }

    /** White space as Rust's {@code is_ascii_whitespace}: C's {@code isspace} without the vertical tab. */
    private static boolean isAsciiWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    /** The text of the {@code badkeyvalue} warning C's {@code Split} gives for {@code card}. */
    static String badValueWarning(String card) {
        int nul = card.indexOf('\0');
        String c = nul < 0 ? card : card.substring(0, nul);
        if (c.length() > FITS_CARD_LEN) {
            c = c.substring(0, FITS_CARD_LEN);
        }
        return "The keyword value is illegal in '" + c + "'";
    }

    /**
     * Parses a card. A card longer than 80 characters is cut at 80, non-printing characters that
     * end it are ignored, and it is padded with spaces to 80 columns, a column being a byte of its
     * UTF-8 form. A value whose type cannot be determined gives a commentary card holding just the
     * keyword, as a FitsChan stores it.
     *
     * @throws AstException with status {@code AST__BDFTS} if the keyword name holds an '='
     */
    static FitsCard parse(String card) {
        return split(card).card;
    }

    /** A card as {@link #split} reads it: its text, and the number of characters given. */
    private static final class Prepared {
        final String card;
        final int nc;

        Prepared(String card, int nc) {
            this.card = card;
            this.nc = nc;
        }
    }

    /**
     * A card as C's {@code Split} reads it: cut at a NUL, as C's string ends there, and at 80
     * characters (Unicode code points, as the Rust port counts them), without the non-printing
     * characters that end it, and padded with spaces to 80 columns. A column is a byte of the
     * card's UTF-8 form, as it is in C and in the Rust port, so a card holding a character outside
     * ASCII has fewer characters of padding.
     */
    private static Prepared prepare(String input) {
        int nul = input.indexOf('\0');
        String whole = nul < 0 ? input : input.substring(0, nul);
        String truncated = whole.codePointCount(0, whole.length()) > FITS_CARD_LEN
                ? whole.substring(0, whole.offsetByCodePoints(0, FITS_CARD_LEN))
                : whole;
        int nc = truncated.length();
        while (nc > 0 && !isGraphic(truncated.charAt(nc - 1)) && truncated.charAt(nc - 1) != ' ') {
            nc--;
        }
        StringBuilder sb = new StringBuilder(FITS_CARD_LEN).append(truncated, 0, nc);
        for (int b = utf8Length(truncated, 0, nc); b < FITS_CARD_LEN; b++) {
            sb.append(' ');
        }
        return new Prepared(sb.toString(), nc);
    }

    /** The number of bytes characters {@code from} to {@code to} of {@code s} take in UTF-8. */
    static int utf8Length(String s, int from, int to) {
        int n = 0;
        int i = from;
        while (i < to) {
            int cp = s.codePointAt(i);
            n += utf8Length(cp);
            i += Character.charCount(cp);
        }
        return n;
    }

    /** The number of bytes code point {@code cp} takes in UTF-8. */
    private static int utf8Length(int cp) {
        if (cp < 0x80) {
            return 1;
        } else if (cp < 0x800) {
            return 2;
        } else if (cp < 0x10000) {
            return 3;
        }
        return 4;
    }

    /**
     * The end of the keyword name of {@code card}, a card {@link #prepare} has made: the index of
     * the first character that does not lie wholly within its first 8 UTF-8 bytes, as the Rust port
     * moves the end of the name back to the start of a character that spans column 8.
     */
    private static int nameEnd(String card) {
        int b = 0;
        int i = 0;
        while (i < card.length()) {
            int cp = card.codePointAt(i);
            int n = utf8Length(cp);
            if (b + n > FITS_NAME_LEN) {
                break;
            }
            b += n;
            i += Character.charCount(cp);
        }
        return i;
    }

    /**
     * The keyword name the setter a value card is handed to reads from it, in its own case: C's
     * {@code SetFits<X>} gives the name {@link #split} takes ({@link #rawKeyword}) to {@code Split}
     * again, which drops the non-printing characters that end it and then the white space. C's
     * {@code isprint} takes the ASCII control characters and each byte of a character outside
     * ASCII to be non-printing, so each of those is dropped.
     */
    static String setterName(String card) {
        String name = rawKeyword(card);
        int n = name.length();
        while (n > 0 && (name.charAt(n - 1) < ' ' || name.charAt(n - 1) > '~')) {
            n--;
        }
        return trimEnd(name.substring(0, n));
    }

    /**
     * The keyword name of {@code card} in its own case, without trailing white space: the
     * characters {@link #split} takes for it.
     */
    static String rawKeyword(String card) {
        String prepared = prepare(card).card;
        return trimEnd(prepared.substring(0, nameEnd(prepared)));
    }

    /**
     * C's {@code Split}: the card {@link #parse} gives, and whether its value was one whose type
     * could not be determined.
     *
     * @throws AstException with status {@code AST__BDFTS} if the keyword name holds an '=' before
     *     any other illegal character
     */
    static Split split(String input) {
        return split(input, "astPutFits");
    }

    /**
     * {@link #split}, naming {@code method} in the error for an '=' in the keyword name, as C's
     * {@code CheckFitsName} names the method that called it.
     */
    static Split split(String input, String method) {
        Prepared prep = prepare(input);
        String card = prep.card;
        int nc = prep.nc;
        int ncBytes = utf8Length(card, 0, nc);

        // The keyword name is the first 8 columns, which are bytes of the card's UTF-8 form, as C
        // reads them; a character that spans column 8 is left to the text after the name.
        int nameEnd = nameEnd(card);
        int nameEndBytes = utf8Length(card, 0, nameEnd);
        // Column 9, if a character starts there.
        char col9 = nameEndBytes == FITS_NAME_LEN ? card.charAt(nameEnd) : '\0';
        String rawName = trimEnd(card.substring(0, nameEnd));
        String keyword = upperAscii(rawName);
        boolean blankName = keyword.isEmpty();
        // C's CheckFitsName stops at the first character that is not legal, and only an '=' is an
        // error.
        for (int k = 0; k < rawName.length(); k++) {
            char c = rawName.charAt(k);
            if (!isFitsNameChar(c)) {
                if (c == '=') {
                    throw Ast.err(
                            AstException.AST__BDFTS,
                            method + "(FitsChan): An equals sign ('=') was found before column 9 within a FITS"
                                    + " keyword name or header card.");
                }
                break;
            }
        }

        // A CONTINUE card's name is 8 ASCII characters, so its columns are its characters.
        boolean isContinue = "CONTINUE".equals(keyword)
                && ncBytes > FITS_NAME_LEN + 3
                && card.charAt(FITS_NAME_LEN) == ' '
                && card.charAt(FITS_NAME_LEN + 2) == '\'';
        boolean commentary =
                !isContinue && (blankName || "COMMENT".equals(keyword) || "HISTORY".equals(keyword) || col9 != '=');
        if (commentary) {
            // C copies the characters given after column 8, not the padding.
            String text = ncBytes > nameEndBytes ? card.substring(nameEnd, nc) : "";
            return new Split(new FitsCard(blankName ? "" : keyword, Value.ofComment(text), null), false);
        }

        // The value starts after the '=' in column 9, or, for a CONTINUE card, in column 11.
        int valueStart = isContinue ? FITS_NAME_LEN + 2 : nameEnd + 1;
        String valueArea = card.substring(valueStart);
        int pos = 0;
        while (pos < valueArea.length() && isAsciiWhitespace(valueArea.charAt(pos))) {
            pos++;
        }
        if (pos < valueArea.length() && valueArea.charAt(pos) == '\'') {
            // The string, and any comment after it, end at character nc, not at the padding.
            String area = card.substring(valueStart, Math.max(nc, valueStart + pos + 1));
            return new Split(parseStringValue(keyword, area, pos, isContinue), false);
        }

        // Other values end at the first '/', which starts the comment.
        int slash = valueArea.indexOf('/');
        String valStr = slash < 0 ? valueArea : valueArea.substring(0, slash);
        String commentStr = slash < 0 ? null : valueArea.substring(slash + 1);
        Value value = splitValue(valStr);
        if (value == null) {
            // C stores a value it cannot type as a commentary card holding just the keyword.
            return new Split(new FitsCard(keyword, Value.ofComment(""), null), true);
        }
        return new Split(new FitsCard(keyword, value, trimComment(commentStr)), false);
    }

    /** Parses a string value starting with the quote at {@code quotePos} of {@code area}. */
    private static FitsCard parseStringValue(String keyword, String area, int quotePos, boolean isContinue) {
        StringBuilder result = new StringBuilder();
        int k = quotePos + 1;
        boolean lastWasQuote = false;
        while (k < area.length()) {
            char ch = area.charAt(k);
            if (ch == '\'') {
                if (lastWasQuote) {
                    // Two adjacent quotes are one literal quote.
                    result.append('\'');
                    lastWasQuote = false;
                } else {
                    lastWasQuote = true;
                }
            } else {
                if (lastWasQuote) {
                    break;
                }
                result.append(ch);
            }
            k++;
        }
        // The value is kept as written, trailing spaces included, as C's Split stores it.
        String remainder = k < area.length() ? area.substring(k) : "";
        String com = null;
        int slash = remainder.indexOf('/');
        if (slash >= 0) {
            com = trimComment(remainder.substring(slash + 1));
        }
        String s = result.toString();
        return new FitsCard(keyword, isContinue ? Value.ofContinue(s) : Value.ofString(s), com);
    }

    /** The comment without surrounding white space, or null if blank or absent. */
    private static String trimComment(String c) {
        if (c == null) {
            return null;
        }
        String t = trim(c);
        return t.isEmpty() ? null : t;
    }

    /**
     * C's {@code Split} on the value of a card that is not a string: the value, or null when its
     * type cannot be determined.
     *
     * <p>Any case-insensitive abbreviation of YES, NO, TRUE or FALSE is a logical. A value with no
     * '.', 'E' or 'D' (either case) is read as two integers, then as one, as {@code sscanf} reads
     * {@code %d} and {@code %PRId64}; any other as two floating values, then one, as {@code %lf}
     * reads them, and failing that the same again with each 'D' replaced by 'e'. Each reading must
     * use every character but trailing blanks.
     */
    private static Value splitValue(String v) {
        int start = 0;
        while (start < v.length() && CScan.isCSpace(v.charAt(start))) {
            start++;
        }
        int ff = fullForm(new String[] {"YES", "NO", "TRUE", "FALSE"}, v.substring(start));
        if (ff == 0 || ff == 2) {
            return Value.ofLogical(true);
        } else if (ff == 1 || ff == 3) {
            return Value.ofLogical(false);
        }
        if (chrLen(v) == 0) {
            return Value.UNDEF;
        }
        boolean floating = false;
        for (int k = 0; k < v.length(); k++) {
            char c = v.charAt(k);
            if (c == '.' || c == 'E' || c == 'e' || c == 'D' || c == 'd') {
                floating = true;
                break;
            }
        }
        if (!floating) {
            long[] ri = FitsCardValue.scanAllInts(v, 2);
            if (ri != null) {
                // %d narrows each part to an int.
                int re = (int) ri[0];
                int im = (int) ri[1];
                return Value.ofComplexInt(re, im);
            }
            long[] one = FitsCardValue.scanAllInts(v, 1);
            if (one == null) {
                return null;
            }
            long k = one[0];
            int ndig = 0;
            for (int j = 0; j < v.length(); j++) {
                char c = v.charAt(j);
                if (c >= '0' && c <= '9') {
                    ndig++;
                }
            }
            // C keeps an int only when the value fits one and has fewer digits than INT_MAX.
            return k == (int) k && ndig < INT_DIG ? Value.ofInt(k) : Value.ofKInt(k);
        }
        Value f = floats(v);
        return f != null ? f : floats(v.replace('d', 'e').replace('D', 'e'));
    }

    private static Value floats(String v) {
        double[] ri = FitsCardValue.scanAllDoubles(v, 2);
        if (ri != null) {
            return Value.ofComplexFloat(ri[0], ri[1]);
        }
        double[] one = FitsCardValue.scanAllDoubles(v, 1);
        return one == null ? null : Value.ofFloat(one[0]);
    }

    /**
     * C's {@code FullForm} allowing abbreviations: the index of the option in {@code list} of
     * which {@code test}, ignoring trailing blanks and case, is an abbreviation, or -1 if there is
     * no such option or more than one.
     */
    private static int fullForm(String[] list, String test) {
        String t = test.substring(0, chrLen(test));
        int found = -1;
        for (int k = 0; k < list.length; k++) {
            String o = list[k];
            if (t.length() <= o.length() && equalsIgnoreAsciiCase(o.substring(0, t.length()), t)) {
                if (found >= 0) {
                    return -1;
                }
                found = k;
            }
        }
        return found;
    }

    // ------------------------------------------------------------------
    // Formatting
    // ------------------------------------------------------------------

    /**
     * The card as an 80-character header string, with 15 significant digits for a floating value.
     *
     * @throws AstException with status {@code AST__BDFTS} as {@link #formatWithDigitsAndRounding}
     */
    String format() {
        return formatWithDigitsAndRounding(15, 10, "astFindFits");
    }

    /**
     * The card with {@code digits} significant digits for a floating value and the default
     * FitsRounding, 10.
     *
     * @throws AstException with status {@code AST__BDFTS} as {@link #formatWithDigitsAndRounding}
     */
    String formatWithDigits(int digits) {
        return formatWithDigitsAndRounding(digits, 10, "astFindFits");
    }

    /**
     * C's {@code FormatCard}: the card as an 80-character header string, a floating value formatted
     * with the FitsDigits {@code digits} and the FitsRounding {@code fitsrnd}.
     *
     * @param method the method a failure names, as C's {@code EncodeValue} names its caller's
     * @throws AstException with status {@code AST__BDFTS} if a string value cannot fit in the card,
     *     or a floating value cannot be encoded in it
     */
    // MODERN-JAVA(21): a switch expression over a sealed Value hierarchy.
    String formatWithDigitsAndRounding(int digits, int fitsrnd, String method) {
        StringBuilder buf = new StringBuilder(FITS_CARD_LEN);
        buf.append(keyword);
        while (columns(buf) < FITS_NAME_LEN) {
            buf.append(' ');
        }
        int width = FITS_RL_COL + 1 - (FITS_NAME_LEN + 2);
        switch (value.kind) {
            case COMMENT:
                appendWithin(buf, value.s);
                break;
            case CONTINUE:
                buf.append("  ");
                formatStringValue(buf, value.s, method);
                appendComment(buf, comment);
                break;
            case UNDEF:
                buf.append("= ");
                appendComment(buf, comment);
                break;
            case INT:
            case KINT:
                buf.append("= ");
                padLeft(buf, Long.toString(value.i), width);
                appendComment(buf, comment);
                break;
            case FLOAT: {
                buf.append("= ");
                String text = FitsFormat.encodeFloat(value.d, digits, fitsrnd);
                if (text == null) {
                    throw Ast.err(
                            AstException.AST__BDFTS,
                            method + "(FitsChan): Cannot encode floating point value "
                                    + CFormat.format("%g", value.d)
                                    + " into a FITS header card for keyword '" + keyword + "'.");
                }
                buf.append(text);
                appendComment(buf, comment);
                break;
            }
            case LOGICAL:
                buf.append("= ");
                padLeft(buf, value.b ? "T" : "F", width);
                appendComment(buf, comment);
                break;
            case STRING:
                buf.append("= ");
                formatStringValue(buf, value.s, method);
                appendComment(buf, comment);
                break;
            case COMPLEX_FLOAT: {
                buf.append("= ");
                int room = FITS_CARD_LEN - (FITS_NAME_LEN + 3);
                String real = FitsFormat.encodeFloatIn(
                        value.d, digits, FitsFormat.VALUE_WIDTH, FitsFormat.VALUE_MAXWIDTH, fitsrnd);
                if (real == null || real.length() > room) {
                    throw cannotEncodeComplex("real", method);
                }
                String imag = FitsFormat.encodeFloatIn(
                        value.dIm, digits, IMAG_WIDTH, FitsFormat.VALUE_MAXWIDTH - 1 - real.length(), fitsrnd);
                if (imag == null) {
                    throw cannotEncodeComplex("imaginary", method);
                }
                buf.append(real).append(imag);
                appendComment(buf, comment);
                break;
            }
            case COMPLEX_INT:
                buf.append("= ");
                padLeft(buf, Long.toString(value.i), width);
                // C's %*d with width FITSIMCOL - FITSRLCOL + 1 (fitschan.c EncodeValue).
                padLeft(buf, Long.toString(value.iIm), 21);
                appendComment(buf, comment);
                break;
            default:
                throw Ast.err(AstException.AST__INTER, "FitsCard: unexpected value kind " + value.kind);
        }
        for (int cols = columns(buf); cols < FITS_CARD_LEN; cols++) {
            buf.append(' ');
        }
        buf.setLength(prefixWithin(buf, FITS_CARD_LEN));
        return buf.toString();
    }

    private AstException cannotEncodeComplex(String part, String method) {
        return Ast.err(
                AstException.AST__BDFTS,
                method + "(FitsChan): Cannot encode " + part + " part of a complex floating point value ["
                        + CFormat.format("%g", value.d)
                        + "," + CFormat.format("%g", value.dIm) + "] into a FITS header card for keyword '" + keyword
                        + "'.");
    }

    /**
     * The number of columns {@code s} takes in a card: the bytes of its UTF-8 form, as C and the
     * Rust port count them.
     */
    private static int columns(CharSequence s) {
        return utf8Length(s.toString(), 0, s.length());
    }

    /** The length of the longest prefix of {@code s}, in whole characters, within {@code max} columns. */
    private static int prefixWithin(CharSequence s, int max) {
        String t = s.toString();
        int b = 0;
        int i = 0;
        while (i < t.length()) {
            int cp = t.codePointAt(i);
            int n = utf8Length(cp);
            if (b + n > max) {
                break;
            }
            b += n;
            i += Character.charCount(cp);
        }
        return i;
    }

    /** Appends as much of {@code text}, in whole characters, as fits within the 80 columns of a card. */
    private static void appendWithin(StringBuilder buf, String text) {
        int room = FITS_CARD_LEN - columns(buf);
        if (room > 0) {
            buf.append(text, 0, prefixWithin(text, room));
        }
    }

    private static void padLeft(StringBuilder buf, String text, int width) {
        for (int k = text.length(); k < width; k++) {
            buf.append(' ');
        }
        buf.append(text);
    }

    /**
     * C's {@code EncodeValue} for a string value starting in column 11: the string in quotes, each
     * quote doubled, padded to end in column 20 at least. Characters that will not fit in the card
     * are dropped if they are blanks.
     *
     * @throws AstException with status {@code AST__BDFTS} if any other character will not fit
     */
    private void formatStringValue(StringBuilder buf, String s, String method) {
        int room = FITS_CARD_LEN - (FITS_NAME_LEN + 3);
        buf.append('\'');
        int len = 1;
        String rest = "";
        // Each character takes as many columns as its UTF-8 form has bytes.
        int k = 0;
        while (k < s.length()) {
            int cp = s.codePointAt(k);
            int n = utf8Length(cp);
            boolean quote = cp == '\'';
            if (len + n + (quote ? 1 : 0) > room) {
                rest = s.substring(k);
                break;
            }
            buf.appendCodePoint(cp);
            len += n;
            if (quote) {
                buf.append('\'');
                len++;
            }
            k += Character.charCount(cp);
        }
        while (len < FITS_ST_COL - (FITS_NAME_LEN + 3)) {
            buf.append(' ');
            len++;
        }
        buf.append('\'');
        if (!isBlank(rest)) {
            throw Ast.err(
                    AstException.AST__BDFTS,
                    method + "(FitsChan): Cannot encode string '" + s + "' into a FITS header card for keyword '"
                            + keyword + "'.");
        }
    }

    /**
     * C's {@code FormatCard} for the comment after a value: "/ " and the comment, starting in
     * column 32 if it fits there, otherwise far enough left to end in column 80 though never closer
     * than one blank after the value, and cut at column 80.
     */
    private static void appendComment(StringBuilder buf, String com) {
        if (com == null || com.isEmpty()) {
            return;
        }
        int used = columns(buf);
        int comstart = Math.max(
                Math.min(Math.max(FITS_CARD_LEN + 3 - utf8Length(com, 0, chrLen(com)), 0), FITS_COM_COL), used + 2);
        for (; used < comstart - 1; used++) {
            buf.append(' ');
        }
        // Characters are added while the card has room for any, so the last may end beyond it, as
        // in the Rust port; the card is cut to its 80 columns when it is complete.
        String text = "/ " + com;
        int k = 0;
        while (k < text.length() && used < FITS_CARD_LEN) {
            int cp = text.codePointAt(k);
            buf.appendCodePoint(cp);
            used += utf8Length(cp);
            k += Character.charCount(cp);
        }
    }
}
