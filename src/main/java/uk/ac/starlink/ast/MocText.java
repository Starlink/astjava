package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;

/**
 * The string and JSON forms of a {@link Moc} that the MOC recommendation describes, such as {@code
 * 1/3 2/5-7 9} and {@code {"1":[3],"2":[5,6,7,9]}}: a HEALPix order, and the indices of the cells at
 * that order, for each order in turn. An order at the end with no cells gives the MaxOrder of the
 * Moc.
 */
// Ported from C moc.c (astAddMocText and astGetMocText), with Rust regions/moc.rs.
final class MocText {

    /** The largest value that can have another decimal digit appended without overflowing a {@code long}. */
    private static final long MAX_VALUE = (Long.MAX_VALUE - 9) / 10;

    /**
     * What text is read from.
     *
     * @param <E> what it may throw
     */
    @FunctionalInterface
    interface Source<E extends Exception> {
        /** The next piece of text, or null if there is no more. */
        String next() throws E;
    }

    /**
     * What text is written to.
     *
     * @param <E> what it may throw
     */
    @FunctionalInterface
    interface Sink<E extends Exception> {
        /** Takes the next piece of text. */
        void put(String text) throws E;
    }

    private MocText() {}

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /**
     * Adds the cells of a MOC in either form to the ranges of {@code moc}, which the caller then
     * combines with those there were ({@link Moc#mocNorm}). The first character that is not white
     * space shows which form it is. If MaxOrder is not set, it is set to {@code maxorder} or, if that
     * is negative, to the highest order in the text; cells at a higher order are degraded to it. The
     * Moc does not change if the text cannot be read.
     *
     * @param source gives the text in pieces of any length, and then null; a piece ends at a null
     *     character if it has one
     * @param method the method to name in an error
     * @return whether the text was JSON
     * @throws AstException with status {@code AST__INMOC} if the text is not a MOC, or {@code
     *     AST__INVAR} if {@code maxorder} is too high
     */
    static <E extends Exception> boolean read(Moc moc, int maxorder, Source<E> source, String method) throws E {
        Moc.checkMaxOrder(method, maxorder);
        Reader reader = new Reader(method);
        for (String text = source.next(); text != null; text = source.next()) {
            reader.accept(text);
        }
        reader.end();
        int order = reader.mocOrder(moc, maxorder);
        for (long[] cell : reader.cells) {
            moc.addRange(order, (int) cell[0], cell[1], cell[2]);
        }
        return reader.json;
    }

    /** What a {@link Reader} expects next. */
    private enum State {
        /** The first character, which shows which form the text has. */
        START,
        /** In JSON, the quote before an order. */
        JSON_ORDER,
        /** The rest of an order. */
        JSON_ORDER_DIGITS,
        /** The colon after an order. */
        JSON_COLON,
        /** The bracket before a list of cells. */
        JSON_LIST,
        /** The first digit of a cell. */
        JSON_CELL,
        /** The rest of a cell. */
        JSON_CELL_DIGITS,
        /** What follows a cell and a space. */
        JSON_CELL_END,
        /** What follows a list of cells. */
        JSON_LIST_END,
        /** Nothing but white space. */
        JSON_END,
        /** In the string form, the first digit of a value. */
        STRING_VALUE,
        /** The rest of a value, and what follows it, which shows what the value was. */
        STRING_DIGITS
    }

    /** Reads the text a character at a time. */
    private static final class Reader {
        private final String method;

        /** The cells read, each range of them an order and the first and last index. */
        final List<long[]> cells = new ArrayList<>();

        boolean json;
        private State state = State.START;

        /** The order being read or whose cells are being read, or -1. */
        private int order = -1;

        /** The highest order read, or -1. */
        private int highest = -1;

        /** The value being read. */
        private long value;

        /** Whether the value is the last of a range, and the first of the range. */
        private boolean isRange;

        private long rangeStart;

        /** Whether no cell has been read in this list of a JSON MOC. */
        private boolean isFirst;

        /** The piece of text being read, and the character in it, for an error to quote. */
        private String text = "";

        private int at;

        Reader(String method) {
            this.method = method;
        }

        void accept(String piece) {
            text = piece;
            for (at = 0; at < piece.length() && piece.charAt(at) != 0; at++) {
                char c = piece.charAt(at);
                if (state == State.START) {
                    start(c);
                } else if (json) {
                    acceptJson(c);
                } else {
                    acceptString(c);
                }
            }
        }

        private void start(char c) {
            if (c == '{') {
                json = true;
                state = State.JSON_ORDER;
            } else if (isDigit(c)) {
                state = State.STRING_VALUE;
                acceptString(c);
            } else if (!isSpace(c)) {
                throw error(
                        "Invalid textual MOC supplied: '" + quote(at, 30) + "...'",
                        "Cannot determine the serialisation from the first character.");
            }
        }

        private void acceptJson(char c) {
            switch (state) {
                case JSON_ORDER:
                    if (c == '"') {
                        order = 0;
                        state = State.JSON_ORDER_DIGITS;
                    } else if (c == '}' && order < 0) {
                        state = State.JSON_END;
                    } else {
                        expectSpace(c, "Expected double quote");
                    }
                    break;
                case JSON_ORDER_DIGITS:
                    if (isDigit(c)) {
                        order = (int) digit(c) + 10 * order;
                        checkOrder("JSON", order);
                    } else if (c == '"') {
                        state = State.JSON_COLON;
                    } else {
                        throw invalid("Expected double quote or digit at '" + quote(at, 15) + "'.");
                    }
                    break;
                case JSON_COLON:
                    if (c == ':') {
                        state = State.JSON_LIST;
                    } else {
                        expectSpace(c, "Expected colon");
                    }
                    break;
                case JSON_LIST:
                    if (c == '[') {
                        isFirst = true;
                        state = State.JSON_CELL;
                    } else {
                        expectSpace(c, "Expected opening square bracket");
                    }
                    break;
                case JSON_CELL:
                    if (isDigit(c)) {
                        value = digit(c);
                        state = State.JSON_CELL_DIGITS;
                    } else if (isFirst && c == ']') {
                        highest = Math.max(highest, order);
                        state = State.JSON_LIST_END;
                    } else {
                        expectSpace(c, "Expected digit");
                    }
                    break;
                case JSON_CELL_DIGITS:
                    isFirst = false;
                    if (isDigit(c)) {
                        appendDigit(c);
                    } else {
                        cellEnd(c, "Expected digit, comma or closing square bracket");
                        addCells(value, value);
                    }
                    break;
                case JSON_CELL_END:
                    cellEnd(c, "Expected comma or closing square bracket");
                    break;
                case JSON_LIST_END:
                    if (c == ',') {
                        state = State.JSON_ORDER;
                    } else if (c == '}') {
                        state = State.JSON_END;
                    } else {
                        expectSpace(c, "Expected comma or closing curly brace");
                    }
                    break;
                case JSON_END:
                    expectSpace(c, "Illegal non-blank characters following final closing curly brace");
                    break;
                default:
                    throw badState();
            }
        }

        private void cellEnd(char c, String expected) {
            if (c == ',') {
                state = State.JSON_CELL;
            } else if (c == ']') {
                state = State.JSON_LIST_END;
            } else {
                expectSpace(c, expected);
                state = State.JSON_CELL_END;
            }
        }

        private void acceptString(char c) {
            switch (state) {
                case STRING_VALUE:
                    if (isDigit(c)) {
                        value = digit(c);
                        state = State.STRING_DIGITS;
                    } else {
                        expectSpace(c, "Expected digit");
                    }
                    break;
                case STRING_DIGITS:
                    if (isDigit(c)) {
                        appendDigit(c);
                    } else if (isSpace(c) || c == ',') {
                        addValue();
                        state = State.STRING_VALUE;
                    } else if (c == '/') {
                        checkOrder("string", value);
                        order = (int) value;
                        highest = Math.max(highest, order);
                        state = State.STRING_VALUE;
                    } else if (c == '-') {
                        isRange = true;
                        rangeStart = value;
                        state = State.STRING_VALUE;
                    } else {
                        throw invalid("Illegal character at '" + quote(at, 15) + "'.");
                    }
                    break;
                default:
                    throw badState();
            }
        }

        /** Checks what the text ended with, and that there are such cells. */
        void end() {
            text = "";
            at = 0;
            if (state == State.START) {
                throw Ast.err(AstException.AST__INMOC, method + "(Moc): Blank MOC text supplied.");
            } else if (json) {
                if (state != State.JSON_END) {
                    throw invalid("No closing curly brace found.");
                }
            } else if (state == State.STRING_DIGITS) {
                addValue();
            }
            // As in C, the error is about the first bad cell of the lowest order that has one.
            long[] bad = null;
            for (long[] cell : cells) {
                // A range does not end before it starts, so only its last cell needs checking.
                if (cell[2] > MocCells.maxNpix((int) cell[0]) && (bad == null || cell[0] < bad[0])) {
                    bad = cell;
                }
            }
            if (bad != null) {
                throw Ast.err(
                        AstException.AST__INMOC,
                        method + "(Moc): Invalid NPIX value (" + bad[2] + ") for order " + bad[0]
                                + " in the supplied MOC - there are " + (MocCells.maxNpix((int) bad[0]) + 1)
                                + " cells at that order.");
            }
        }

        /** The MaxOrder of the Moc, which is set if it was not. */
        int mocOrder(Moc moc, int maxorder) {
            if (moc.getMaxOrder() < 0) {
                if (maxorder < 0 && highest < 0) {
                    throw error("Failed to read string MOC.", "No order value found.");
                }
                moc.storeMaxOrder(maxorder < 0 ? highest : maxorder);
            }
            return moc.getMaxOrder();
        }

        /** Adds a cell of the string form, or the range that ends with it. */
        private void addValue() {
            if (order < 0) {
                throw invalid("No order value found at start of string.");
            }
            long first = isRange ? rangeStart : value;
            if (value < first) {
                throw invalid("Range start (" + first + ") is after range end (" + value + ").");
            }
            isRange = false;
            addCells(first, value);
        }

        private void addCells(long first, long last) {
            highest = Math.max(highest, order);
            cells.add(new long[] {order, first, last});
        }

        private void appendDigit(char c) {
            if (value > MAX_VALUE) {
                throw invalid("Value too large at '" + quote(at, 15) + "'.");
            }
            value = digit(c) + 10 * value;
        }

        private void checkOrder(String form, long read) {
            if (read > MocCells.MAX_ORDER) {
                // The last word is spelled as C spells it.
                throw error(
                        "Error reading " + form + " MOC: '" + quote(0, 30) + "...'",
                        "Invalid MOC order " + read + " encountrered.");
            }
        }

        private void expectSpace(char c, String expected) {
            if (!isSpace(c)) {
                throw invalid(expected + " at '" + quote(at, 15) + "'.");
            }
        }

        private AstException invalid(String detail) {
            return error("Invalid " + (json ? "JSON" : "string") + " MOC supplied: '" + quote(0, 30) + "...'", detail);
        }

        private AstException error(String message, String detail) {
            return Ast.err(AstException.AST__INMOC, method + "(Moc): " + message + "\n" + detail);
        }

        private AstException badState() {
            return Ast.err(
                    AstException.AST__INTER,
                    method + "(Moc): Invalid state (" + state + ") (internal AST programming error).");
        }

        /** At most {@code n} characters of the text from {@code from}, stopping at a null. */
        private String quote(int from, int n) {
            int end = Math.min(text.length(), from + n);
            int nul = text.indexOf('\0', from);
            return text.substring(from, nul >= 0 && nul < end ? nul : end);
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private static long digit(char c) {
            return (long) c - '0';
        }

        /** C's {@code isspace} in the "C" locale. */
        private static boolean isSpace(char c) {
            return c == ' ' || (c >= '\t' && c <= '\r');
        }
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    /**
     * Writes a Moc in either form.
     *
     * @param json whether to write JSON
     * @param buflen the greatest length of a piece of text; each piece but the last ends after a
     *     space or comma, so that no value is divided
     * @param sink receives the pieces
     * @param method the method to name in an error
     * @throws AstException with status {@code AST__SMBUF} if a value does not fit in a piece, the
     *     pieces before it having been written
     */
    static <E extends Exception> void write(Moc moc, boolean json, int buflen, Sink<E> sink, String method) throws E {
        long[] norm = moc.norm(method);
        Writer<E> writer = new Writer<>(buflen, sink, method);
        int order = -1;
        long start = 0;
        long previous = 0;
        for (long nuniq : norm) {
            int newOrder = MocCells.nuniqOrder(nuniq);
            long npix = MocCells.nuniqNpix(nuniq);
            if (json) {
                writer.write(newOrder == order ? "," + npix : orderStart(order < 0, true, newOrder) + npix);
            } else if (newOrder != order || npix > previous + 1) {
                if (start < previous) {
                    writer.write("-" + previous);
                }
                writer.write(newOrder == order ? " " + npix : orderStart(order < 0, false, newOrder) + npix);
                start = npix;
            }
            order = newOrder;
            previous = npix;
        }
        if (json && order >= 0) {
            writer.write("]");
        } else if (start < previous) {
            writer.write("-" + previous);
        }
        int maxorder = moc.getMaxOrder();
        if (order < maxorder) {
            // The list of cells before this one, if any, is closed already.
            if (json) {
                writer.write((order < 0 ? "{\"" : ",\"") + maxorder + "\":[]");
            } else {
                writer.write(orderStart(order < 0, false, maxorder));
            }
        }
        if (json) {
            writer.write(order < 0 && maxorder < 0 ? "{}" : "}");
        }
        writer.end();
    }

    /** What comes before the first cell at an order. */
    private static String orderStart(boolean first, boolean json, int order) {
        if (json) {
            return (first ? "{\"" : "],\"") + order + "\":[";
        }
        return (first ? "" : " ") + order + "/";
    }

    /** Divides text into pieces. */
    private static final class Writer<E extends Exception> {
        /** The text not yet given to the sink. */
        private String pending = "";

        private final int buflen;
        private final Sink<E> sink;
        private final String method;

        Writer(int buflen, Sink<E> sink, String method) {
            this.buflen = buflen;
            this.sink = sink;
            this.method = method;
        }

        void write(String token) throws E {
            pending += token;
            if (pending.length() > buflen) {
                int end = Math.max(pending.lastIndexOf(' ', buflen - 1), pending.lastIndexOf(',', buflen - 1)) + 1;
                if (end > 0) {
                    sink.put(pending.substring(0, end));
                    pending = pending.substring(end);
                }
                if (pending.length() > buflen) {
                    throw Ast.err(
                            AstException.AST__SMBUF,
                            method + "(Moc): Supplied buffer length (" + buflen + ") is too small.");
                }
            }
        }

        void end() throws E {
            if (!pending.isEmpty()) {
                sink.put(pending);
            }
        }
    }
}
