package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A FITS binary table: a {@link Table} holding the data of the table, one cell per row of each
 * column, and a {@link FitsChan} holding the FITS header of the table.
 *
 * <p>Columns, cells, cell keys and parameters are as for a Table. Like a Table, a FitsTable is not
 * suited to very large tables.
 *
 * <p><b>Columns.</b> A column holds one of these data types, written in the header as the data type
 * code of its {@code TFORMn} keyword, and is stored and read in bulk as a Java array of the matching
 * type:
 *
 * <table>
 *   <caption>Column data types</caption>
 *   <tr><th>Data type</th><th>{@code TFORMn} code</th><th>Array</th></tr>
 *   <tr><td>{@code AST__BYTETYPE}</td><td>{@code B}</td><td>{@code byte[]}</td></tr>
 *   <tr><td>{@code AST__SINTTYPE}</td><td>{@code I}</td><td>{@code short[]}</td></tr>
 *   <tr><td>{@code AST__INTTYPE}</td><td>{@code J}</td><td>{@code int[]}</td></tr>
 *   <tr><td>{@code AST__KINTTYPE}</td><td>{@code K}</td><td>{@code long[]}</td></tr>
 *   <tr><td>{@code AST__FLOATTYPE}</td><td>{@code E}</td><td>{@code float[]}</td></tr>
 *   <tr><td>{@code AST__DOUBLETYPE}</td><td>{@code D}</td><td>{@code double[]}</td></tr>
 *   <tr><td>{@code AST__STRINGTYPE}</td><td>{@code A}</td><td>{@code String[]}</td></tr>
 * </table>
 *
 * <p>A FITS {@code B} column holds unsigned bytes, from 0 to 255: in a {@code byte[]} each Java
 * byte's bits are the stored value, so the byte -1 is the value 255, which the KeyMap byte methods
 * such as {@link #mapGet0B} give as an {@code int}.
 *
 * <p>A FitsTable is made for the {@code -TAB} algorithm of FITS-WCS Paper III, and does not cover
 * every feature of a FITS binary table: it has no heap data following the main table, and no
 * columns of complex, logical or bit values, of variable-length arrays, or with scaling or a display
 * format.
 *
 * <p>The {@code putColumnData} methods and the {@code getColumnData<X>} methods store and read a
 * whole column at once: the values of the first row come first, and the elements of the array in
 * each cell are in Fortran order, the first axis varying fastest. An integer column may have a null
 * value, which marks an element as null; see {@link #columnNull}.
 *
 * <p><b>The header.</b> The header holds the cards that describe the table. The cards whose values
 * are set by the FITS standard or by the columns and rows of the table are {@code XTENSION}, {@code
 * BITPIX}, {@code NAXIS}, {@code NAXIS1}, {@code NAXIS2}, {@code PCOUNT}, {@code GCOUNT}, {@code
 * TFIELDS} and {@code THEAP}, and the {@code TFORMn}, {@code TTYPEn}, {@code TUNITn}, {@code TNULLn}
 * and {@code TDIMn} of each column. They are removed from a header stored with {@link
 * #putTableHeader}, and {@link #getTableHeader} writes them, but for {@code THEAP}, from the table as
 * it is. {@link #FitsTable(FitsChan)} creates a FitsTable with the columns a header describes.
 *
 * <p>Ported from Rust {@code fitstable/mod.rs} and {@code fitstable/serial.rs}, with C's {@code
 * fitstable.c}.
 */
public class FitsTable extends Table {

    /** The key of a column definition's null value. */
    // C: NULLKEY in fitstable.c.
    static final String NULLKEY = "Null";

    /** The data type code of a generic pointer, which no Java KeyMap holds. */
    // C: AST__POINTERTYPE in keymap.h.
    private static final int POINTERTYPE = 6;

    /** The keywords whose values are set by the FITS standard or by the contents of the table. */
    // C: the fixed[] array of fitstable.c PurgeHeader.
    private static final String[] FIXED = {
        "XTENSION",
        "BITPIX",
        "NAXIS",
        "NAXIS1",
        "NAXIS2",
        "PCOUNT",
        "GCOUNT",
        "TFIELDS",
        "TFORM%d",
        "TTYPE%d",
        "TNULL%d",
        "THEAP",
        "TDIM%d",
        "TUNIT%d",
    };

    /** The FITS header cards. */
    private FitsChan header;

    /**
     * The null value of an integer column, as {@link #columnNull} gives it, with whether it was set
     * and whether the column holds nulls.
     */
    public static final class ColumnNull {
        private final long nullValue;
        private final boolean setBefore;
        private final boolean nullsFound;

        ColumnNull(long nullValue, boolean setBefore, boolean nullsFound) {
            this.nullValue = nullValue;
            this.setBefore = setBefore;
            this.nullsFound = nullsFound;
        }

        /**
         * Returns the null value in use before the call: the one set by an earlier call if there
         * was one, otherwise the value given to set if there was one, otherwise a default that does
         * not occur in the column; 0 for a column that is not of an integer type.
         *
         * @return the null value
         */
        public long value() {
            return nullValue;
        }

        /**
         * Returns whether {@link #value} was set by an earlier call rather than being a default.
         *
         * @return true if the null value had been set
         */
        public boolean wasSet() {
            return setBefore;
        }

        /**
         * Returns whether the column holds a null element, when the call asked for it to be checked:
         * an element equal to the null value in use after the call, or an element of an empty cell.
         * It is false when the column was not checked.
         *
         * @return true if the column was checked and holds a null element
         */
        public boolean hasNull() {
            return nullsFound;
        }
    }

    /** Creates an empty FitsTable, with no columns and an empty header ({@code astFitsTable}). */
    public FitsTable() {
        header = new FitsChan();
    }

    /**
     * Creates a FitsTable with an empty column for each column of the FITS binary table {@code
     * header} describes, and a header copied from {@code header} ({@code astFitsTable}).
     *
     * <p>Each column has the index in the FitsTable that it has in {@code header}, and takes its
     * name from {@code TTYPEn} ({@code FCOLUMNn} when there is none), its data type and length from
     * {@code TFORMn}, its shape from {@code TDIMn}, its unit from {@code TUNITn} and its null value
     * from {@code TNULLn}. A header with no {@code TFIELDS} keyword describes no columns. The cards
     * the table determines are left out of the copy, as by {@link #putTableHeader}.
     *
     * <p>{@code header} is searched in place, so its current card is moved.
     *
     * @param header the header, or null for an empty FitsTable
     * @throws AstException with status {@code AST__NOFTS} if {@code header} has no {@code TFORMn}
     *     keyword for a column; {@code AST__BDFTS} if a {@code TFORMn} has a negative repeat count or
     *     a data type code other than those of the column data types, if a {@code TDIMn} does not
     *     give as many elements as its {@code TFORMn}, if a length an {@code int} cannot hold is
     *     given, or if a column is scaled, with {@code TSCALn} other than 1 or {@code TZEROn} other
     *     than 0; or the errors of {@link #addColumn} and {@link #columnNull} for a column it cannot
     *     add or a {@code TNULLn} it cannot store
     */
    // C's astInitFitsTable adds the columns through the virtual astAddColumn, as this does.
    @SuppressWarnings({"this-escape", "PMD.ConstructorCallsOverridableMethod"})
    public FitsTable(FitsChan header) {
        this();
        if (header != null) {
            generateColumns(header);
            putTableHeader(header);
        }
    }

    /**
     * Creates a FitsTable as {@link #FitsTable(FitsChan)} does, and applies attribute settings to
     * it.
     *
     * @param header the header, or null for an empty FitsTable
     * @param options a comma-separated list of attribute settings, as {@link #set} takes
     * @throws AstException as {@link #FitsTable(FitsChan)} does, or if a setting is invalid
     */
    // C's astFitsTable applies the options once the FitsTable is built, as this does.
    @SuppressWarnings({"this-escape", "PMD.ConstructorCallsOverridableMethod"})
    public FitsTable(FitsChan header, String options) {
        this(header);
        set(options);
    }

    /**
     * Constructs a FitsTable from its description, as C's {@code astLoadFitsTable} does: the Table
     * part, then the header.
     *
     * @throws AstException with status {@code AST__LDERR} if the header is missing or is not a
     *     FitsChan
     */
    FitsTable(NativeNode node) {
        super(node);
        NativeNode part = node.section("FitsTable");
        header = checkLoaded(
                part.loadObject("Header"), FitsChan.class, true, node.className, "FitsChan holding the headers");
    }

    @Override
    String dumpComment() {
        return "FITS binary table";
    }

    /** Writes the FitsTable's description, as fitstable.c {@code Dump} does, after the Table's. */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Table", "Two-dimensional table of data values");
        node.writeObject("Header", true, false, NativeNode.of(header), "FITS headers");
    }

    /** Copies the header, as fitstable.c {@code Copy} does with astCopy. */
    @Override
    void deepCopy() {
        super.deepCopy();
        header = (FitsChan) header.copy();
    }

    /** fitstable.c {@code Equal}: the Table comparison, then the comparison of the headers. */
    @Override
    boolean equalTo(AstObject that) {
        return that instanceof FitsTable && super.equalTo(that) && header.astEqual(((FitsTable) that).header);
    }

    // ------------------------------------------------------------------
    // Columns
    // ------------------------------------------------------------------

    /**
     * Adds a column, with no values in it, as {@link Table#addColumn} does. A FitsTable cannot hold
     * Objects or undefined values, so a column of either type is refused.
     *
     * @param name the column name, which is converted to upper case and whose trailing spaces are
     *     ignored
     * @param type the data type of the value in every cell: one of the {@code AST__<X>TYPE}
     *     constants of {@link KeyMap} other than {@code AST__BADTYPE}, {@code AST__OBJECTTYPE} and
     *     {@code AST__UNDEFTYPE}
     * @param dims the shape of the array each cell holds, one length per axis; empty or null for a
     *     column of scalars
     * @param unit the unit string of the values, blank for none
     * @throws AstException with status {@code AST__NAXIN} if {@code type} is {@code
     *     AST__OBJECTTYPE} or {@code AST__UNDEFTYPE}, or the errors of {@link Table#addColumn}
     */
    // fitstable.c AddColumn.
    @Override
    public void addColumn(String name, int type, int[] dims, String unit) {
        String text;
        switch (type) {
            case AST__OBJECTTYPE:
                text = "Object pointer";
                break;
            case POINTERTYPE:
                text = "generic pointer";
                break;
            case AST__UNDEFTYPE:
                text = "undefined type";
                break;
            default:
                text = null;
                break;
        }
        if (text != null) {
            String cls = astClass();
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astAddColumn(" + cls + "): Bad data type (" + text + ") supplied for new column " + name + ". The "
                            + cls + " class does not support " + text + " columns.");
        }
        super.addColumn(name, type, dims, unit);
    }

    /**
     * The integer at {@code from} in {@code s} and the index just past it, as {@code sscanf( s,
     * "%d%n", ... )} reads them after optional white space and a sign, or null when there is none
     * or a {@code long} cannot hold it.
     */
    static long[] scanInt(String s, int from) {
        int i = from;
        while (i < s.length() && CScan.isCSpace(s.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            i++;
        }
        int digits = i;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            i++;
        }
        if (i == digits) {
            return null;
        }
        try {
            return new long[] {Long.parseLong(s.substring(start, i)), i};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** {@code a * b}, or the {@code long} nearest it when a {@code long} cannot hold it. */
    // MODERN-JAVA(9): Math.multiplyHigh would find the overflow without an exception.
    private static long saturatingMul(long a, long b) {
        try {
            return Math.multiplyExact(a, b);
        } catch (ArithmeticException e) {
            return (a < 0) == (b < 0) ? Long.MAX_VALUE : Long.MIN_VALUE;
        }
    }

    /** An {@code AST__BDFTS} error for keyword {@code keyword} with the value {@code value}. */
    private static AstException unsupported(String keyword, String value) {
        return Ast.err(
                AstException.AST__BDFTS,
                "astFitsTable: Keyword '" + keyword + "' in supplied FITS binary table header has unsupported value '"
                        + value + "'.");
    }

    /** Adds a column for each column defined in {@code hdr} (fitstable.c {@code GenerateColumns}). */
    @SuppressWarnings("checkstyle:MethodLength")
    private void generateColumns(FitsChan hdr) {
        Integer tfields = hdr.getFitsI("TFIELDS");
        int ncol = tfields == null ? 0 : tfields;
        for (int icol = 1; icol <= ncol; icol++) {
            String keyword = "TFORM" + icol;
            String tform = hdr.getFitsS(keyword);
            if (tform == null) {
                throw Ast.err(
                        AstException.AST__NOFTS,
                        "astFitsTable: Supplied FITS binary table header does not contain the required keyword '"
                                + keyword + "'.");
            }

            // The repeat count and data type code.
            long[] scan = scanInt(tform, 0);
            long repeat = scan == null ? 1 : scan[0];
            int nc = scan == null ? 0 : (int) scan[1];
            if (repeat < 0) {
                throw unsupported(keyword, tform);
            }
            int type;
            switch (nc < tform.length() ? tform.charAt(nc) : '\0') {
                case 'B':
                    type = AST__BYTETYPE;
                    break;
                case 'I':
                    type = AST__SINTTYPE;
                    break;
                case 'J':
                    type = AST__INTTYPE;
                    break;
                case 'K':
                    type = AST__KINTTYPE;
                    break;
                case 'D':
                    type = AST__DOUBLETYPE;
                    break;
                case 'E':
                    type = AST__FLOATTYPE;
                    break;
                case 'A':
                    type = AST__STRINGTYPE;
                    break;
                default:
                    throw unsupported(keyword, tform);
            }

            String name = hdr.getFitsS("TTYPE" + icol);
            if (name == null) {
                name = "FCOLUMN" + icol;
            }
            String unit = hdr.getFitsS("TUNIT" + icol);
            if (unit == null) {
                unit = "";
            }

            // The shape is given by TDIMn, "(i,j,...)", in which a string column's first value is
            // the length of each string. Without it, a column of numbers holds vectors of the
            // repeat count, or scalars, and a string column holds strings of that length.
            String tdim = hdr.getFitsS("TDIM" + icol);
            long nel;
            List<Long> dims = new ArrayList<>();
            if (tdim != null) {
                int ndim = 1;
                for (int i = 0; i < tdim.length(); i++) {
                    if (tdim.charAt(i) == ',') {
                        ndim++;
                    }
                }
                nel = 1;
                int p = tdim.startsWith("(") ? 1 : 0;
                while (dims.size() < ndim) {
                    long[] dim = scanInt(tdim, p);
                    if (dim == null) {
                        break;
                    }
                    // C's int product wraps; a product too large to hold cannot match the repeat
                    // count either way, as in the Rust port.
                    nel = saturatingMul(nel, dim[0]);
                    dims.add(dim[0]);
                    p = (int) dim[1];
                    if (p < tdim.length() && tdim.charAt(p) == ',') {
                        p++;
                    }
                }
                if (type == AST__STRINGTYPE && !dims.isEmpty()) {
                    dims.remove(0);
                }
            } else {
                nel = repeat;
                if (type != AST__STRINGTYPE && repeat != 1) {
                    dims.add(repeat);
                }
            }

            if (repeat != nel) {
                String form = hdr.getFitsS("TFORM" + icol);
                String dim = hdr.getFitsS("TDIM" + icol);
                throw Ast.err(
                        AstException.AST__BDFTS,
                        "astFitsTable: Supplied FITS binary table header contains inconsistent TFORM ("
                                + (form == null ? "" : form) + ") and TDIM (" + (dim == null ? " " : dim)
                                + ") keywords for field " + icol + ".");
            }

            // A Table column length is an int, so a field of more elements (or characters) than an
            // int can count is refused, even when each TDIMn dimension fits in an int.
            if (nel > Integer.MAX_VALUE) {
                throw tdim != null ? unsupported("TDIM" + icol, tdim) : unsupported(keyword, tform);
            }

            checkUnscaled(hdr, "TSCAL" + icol, 1.0);
            checkUnscaled(hdr, "TZERO" + icol, 0.0);

            // A length below one is reported by addColumn; a negative length is passed as zero,
            // which the error message then shows in its place, as in the Rust port. A Table column
            // length is an int, so a length beyond its range is refused here.
            int[] idims = new int[dims.size()];
            for (int i = 0; i < idims.length; i++) {
                long d = Math.max(dims.get(i), 0);
                if (d > Integer.MAX_VALUE) {
                    throw tdim != null ? unsupported("TDIM" + icol, tdim) : unsupported(keyword, tform);
                }
                idims[i] = (int) d;
            }
            addColumn(name, type, idims, unit);

            Long tnull = hdr.getFitsK("TNULL" + icol);
            if (tnull != null) {
                columnNull(name, true, tnull, false);
            }
        }
    }

    /** Refuses a scaled column: one whose {@code keyword} has a value other than {@code unscaled}. */
    private static void checkUnscaled(FitsChan hdr, String keyword, double unscaled) {
        Double v = hdr.getFitsF(keyword);
        if (v != null && v != unscaled) {
            throw Ast.err(
                    AstException.AST__BDFTS,
                    "astFitsTable: Supplied FITS binary table header contains scaled columns which are not"
                            + " supported by AST.");
        }
    }

    /**
     * Gets, and with {@code set} also sets, the null value of an integer column ({@code
     * astColumnNullK}, the 64-bit form of {@code astColumnNull}).
     *
     * <p>An element of an integer column is null when it equals the column's null value, or when it
     * is in a cell in which no value has been stored. The null value is written to the header as the
     * column's {@code TNULLn} keyword, and is the value the {@code getColumnData<X>} methods give for
     * the elements of an empty cell. Only an integer column ({@code AST__BYTETYPE}, {@code
     * AST__SINTTYPE}, {@code AST__INTTYPE} or {@code AST__KINTTYPE}) has a null value; for any other
     * column this does nothing, and gives a value of 0 that was not set and no nulls.
     *
     * <p>With {@code set}, the null value becomes {@code newval}, replacing any set before. The value
     * returned is the null value in use before the call: the one set by an earlier call if there was
     * one, otherwise {@code newval} if {@code set}, otherwise a default that does not occur in the
     * column. When every value the column's type can hold occurs in the column, the default is 0 if
     * the column has no empty cells, and an error if it has; a header written then has no {@code
     * TNULLn} keyword for the column.
     *
     * <p>With {@code checkNulls}, the result says whether the column holds any null element.
     * Without it, the column is not searched for one.
     *
     * @param column the column name, which is not case sensitive
     * @param set whether to set the null value to {@code newval}
     * @param newval the new null value, used only with {@code set}
     * @param checkNulls whether to find out if the column holds a null element
     * @return the null value, whether it was set and whether the column holds nulls
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, or {@code
     *     AST__BADNULL} if {@code newval} is outside the range of the column's type, when the null
     *     value is unchanged, or if a default is needed, every value the column's type can hold
     *     occurs in the column, and the column has an empty cell
     */
    // C's public astColumnNullK (fitstable.c ColumnNullK), the 64-bit form of the deprecated int
    // astColumnNull, as Rust's column_null is.
    @SuppressWarnings("checkstyle:CyclomaticComplexity")
    public ColumnNull columnNull(String column, boolean set, long newval, boolean checkNulls) {
        long imin;
        long imax;
        switch (getColumnType(column)) {
            case AST__BYTETYPE:
                imin = 0;
                imax = 255;
                break;
            case AST__SINTTYPE:
                imin = Short.MIN_VALUE;
                imax = Short.MAX_VALUE;
                break;
            case AST__INTTYPE:
                imin = Integer.MIN_VALUE;
                imax = Integer.MAX_VALUE;
                break;
            case AST__KINTTYPE:
                imin = Long.MIN_VALUE;
                imax = Long.MAX_VALUE;
                break;
            default:
                imin = 0;
                imax = 0;
                break;
        }
        if (imax <= imin) {
            return new ColumnNull(0, false, false);
        }
        KeyMap col = columnDef(column);
        if (col == null) {
            return new ColumnNull(0, false, false);
        }

        // The null value already set, and the one in use on exit.
        Long old = col.mapGet0K(NULLKEY);
        if (set) {
            if (newval < imin || newval > imax) {
                throw Ast.err(
                        AstException.AST__BADNULL,
                        "astColumnNull(" + astClass() + "): Supplied null value (" + newval
                                + ") is outside the range of integers that can be stored in column '" + column + "'.");
            }
            col.mapPut0K(NULLKEY, newval, null);
        }
        boolean wasSet = old != null;
        long result = wasSet ? old : 0;
        long nullValue;
        boolean gotResult;
        if (set) {
            if (!wasSet) {
                result = newval;
            }
            nullValue = newval;
            gotResult = true;
        } else {
            nullValue = result;
            gotResult = wasSet;
        }
        if (gotResult && !checkNulls) {
            return new ColumnNull(result, wasSet, false);
        }

        // Look for the null value, or for a default: the highest or the lowest allowed value,
        // moving both inwards and starting again whenever both are found.
        int nel = getColumnLength(column);
        boolean nullFound = false;
        long nullHi = imax;
        long nullLo = imin;
        boolean foundHi = false;
        boolean foundLo = false;
        int nrow = getNrow();
        int irow = 1;
        while (irow <= nrow) {
            boolean restart = false;
            long[] cell = mapGet1K(cellKey(column, irow));
            if (cell == null) {
                nullFound = true;
            } else {
                int n = Math.min(nel, cell.length);
                if (gotResult) {
                    for (int i = 0; i < n && !nullFound; i++) {
                        nullFound = cell[i] == nullValue;
                    }
                } else if (nullLo <= nullHi) {
                    for (int i = 0; i < n; i++) {
                        if (cell[i] == nullLo) {
                            foundLo = true;
                        } else if (cell[i] == nullHi) {
                            foundHi = true;
                        }
                        // When every allowed value has been tried, both flags are left set so that
                        // no default is chosen.
                        if (foundLo && foundHi) {
                            nullHi--;
                            nullLo++;
                            if (nullLo <= nullHi) {
                                restart = true;
                                foundLo = false;
                                foundHi = false;
                            }
                        }
                    }
                }
            }
            if (gotResult && nullFound) {
                break;
            }
            irow = restart ? 1 : irow + 1;
        }

        if (!gotResult) {
            if (!foundHi) {
                result = nullHi;
            } else if (!foundLo) {
                result = nullLo;
            } else if (nullFound) {
                throw Ast.err(
                        AstException.AST__BADNULL,
                        "astColumnNull(" + astClass() + "): Cannot find an unused value to use as the null value in"
                                + " column '" + column + "'.");
            }
        }
        return new ColumnNull(result, wasSet, checkNulls && nullFound);
    }

    /**
     * The size in bytes of one element of {@code column}, of type {@code type}, as the C type that
     * holds it, or an internal error naming {@code method} for a type a FitsTable cannot hold.
     */
    private int columnElemSize(String column, int type, String method) {
        switch (type) {
            case AST__STRINGTYPE:
                return getColumnLenC(column);
            case AST__INTTYPE:
            case AST__FLOATTYPE:
                return 4;
            case AST__KINTTYPE:
            case AST__DOUBLETYPE:
                return 8;
            case AST__SINTTYPE:
                return 2;
            case AST__BYTETYPE:
                return 1;
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        method + "(" + astClass() + "): Unsupported column type " + type
                                + " (internal AST programming error).");
        }
    }

    /**
     * Returns the number of bytes needed to hold every value in a column ({@code astColumnSize}).
     * Each element counts as 1 byte in an {@code AST__BYTETYPE} column, 2 in an {@code
     * AST__SINTTYPE} column, 4 in an {@code AST__INTTYPE} or {@code AST__FLOATTYPE} column, 8 in an
     * {@code AST__KINTTYPE} or {@code AST__DOUBLETYPE} column, and the length of the longest string
     * ({@link #getColumnLenC}) in an {@code AST__STRINGTYPE} column, as in the FITS binary table.
     *
     * @param column the column name, which is not case sensitive
     * @return the number of bytes
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, or {@code
     *     AST__INTER} if the column holds a type a FitsTable cannot hold
     */
    public long columnSize(String column) {
        int type = getColumnType(column);
        long nb = columnElemSize(column, type, "astColumnSize");
        return nb * getColumnLength(column) * getNrow();
    }

    // ------------------------------------------------------------------
    // Whole columns
    // ------------------------------------------------------------------

    /**
     * The number of rows a {@code getColumnData<X>} method reads from {@code column}, which must
     * hold values of type {@code want}: the number of rows, or {@code maxRows} if that is fewer.
     */
    private int getRows(String column, int want, int maxRows) {
        if (maxRows < 0) {
            throw new IllegalArgumentException("The row limit (" + maxRows + ") is negative.");
        }
        int type = getColumnType(column);
        columnElemSize(column, type, "astGetColumnData");
        if (type != want) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    "astGetColumnData(" + astClass() + "): Values of type " + typeName(want)
                            + " were requested but column '" + column + "' has type " + typeName(type) + ".");
        }
        return Math.min(getNrow(), maxRows);
    }

    /**
     * The null value of integer column {@code column}, for the elements of an empty cell, as {@link
     * #columnNull} finds it.
     */
    private long intNull(String column) {
        return columnNull(column, false, 0, false).value();
    }

    /**
     * Returns the values of an {@code AST__DOUBLETYPE} column, row by row ({@code
     * astGetColumnData}). The elements of an array in each cell are in Fortran order. The elements
     * of an empty cell are {@code dnull}; a {@code dnull} that is neither infinite nor NaN also
     * replaces any infinite or NaN value stored in the column.
     *
     * @param column the column name, which is not case sensitive
     * @param dnull the value for an element of an empty cell
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, {@code
     *     AST__BADTYP} if it does not hold values of this type, or {@code AST__INTER} if it holds a
     *     type a FitsTable cannot hold
     */
    // The C documentation says fnull and dnull are given for empty cells; C's GetColumnData also
    // replaces non-finite values with them, as here.
    public double[] getColumnDataD(String column, double dnull) {
        return getColumnDataD(column, dnull, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__DOUBLETYPE} column, as {@link #getColumnDataD(String,
     * double)} does, from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param dnull the value for an element of an empty cell
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataD(String, double)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    // C limits the rows by the size of the caller's array, for which maxRows stands.
    public double[] getColumnDataD(String column, double dnull, int maxRows) {
        int nrow = getRows(column, AST__DOUBLETYPE, maxRows);
        int nel = getColumnLength(column);
        double[] out = new double[Math.multiplyExact(nel, nrow)];
        boolean replace = Double.isFinite(dnull);
        for (int irow = 1; irow <= nrow; irow++) {
            double[] cell = mapGet1D(cellKey(column, irow));
            int base = (irow - 1) * nel;
            for (int i = 0; i < nel; i++) {
                double v = cell == null ? dnull : i < cell.length ? cell[i] : 0;
                out[base + i] = replace && !Double.isFinite(v) ? dnull : v;
            }
        }
        return out;
    }

    /**
     * Returns the values of an {@code AST__FLOATTYPE} column, row by row ({@code
     * astGetColumnData}). The elements of an array in each cell are in Fortran order. The elements
     * of an empty cell are {@code fnull}; an {@code fnull} that is neither infinite nor NaN also
     * replaces any infinite or NaN value stored in the column.
     *
     * @param column the column name, which is not case sensitive
     * @param fnull the value for an element of an empty cell
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, {@code
     *     AST__BADTYP} if it does not hold values of this type, or {@code AST__INTER} if it holds a
     *     type a FitsTable cannot hold
     */
    public float[] getColumnDataF(String column, float fnull) {
        return getColumnDataF(column, fnull, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__FLOATTYPE} column, as {@link #getColumnDataF(String,
     * float)} does, from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param fnull the value for an element of an empty cell
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataF(String, float)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    public float[] getColumnDataF(String column, float fnull, int maxRows) {
        int nrow = getRows(column, AST__FLOATTYPE, maxRows);
        int nel = getColumnLength(column);
        float[] out = new float[Math.multiplyExact(nel, nrow)];
        boolean replace = Float.isFinite(fnull);
        for (int irow = 1; irow <= nrow; irow++) {
            float[] cell = mapGet1F(cellKey(column, irow));
            int base = (irow - 1) * nel;
            for (int i = 0; i < nel; i++) {
                float v = cell == null ? fnull : i < cell.length ? cell[i] : 0;
                out[base + i] = replace && !Float.isFinite(v) ? fnull : v;
            }
        }
        return out;
    }

    /**
     * Returns the values of an {@code AST__KINTTYPE} column, row by row ({@code astGetColumnData}).
     * The elements of an array in each cell are in Fortran order. The elements of an empty cell are
     * the column's null value ({@link #columnNull}).
     *
     * @param column the column name, which is not case sensitive
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, {@code
     *     AST__BADTYP} if it does not hold values of this type, {@code AST__INTER} if it holds a
     *     type a FitsTable cannot hold, or {@code AST__BADNULL} if it has an empty cell and every
     *     value its type can hold occurs in it, so that it has no null value
     */
    public long[] getColumnDataK(String column) {
        return getColumnDataK(column, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__KINTTYPE} column, as {@link #getColumnDataK(String)}
     * does, from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataK(String)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    public long[] getColumnDataK(String column, int maxRows) {
        int nrow = getRows(column, AST__KINTTYPE, maxRows);
        int nel = getColumnLength(column);
        long[] out = new long[Math.multiplyExact(nel, nrow)];
        Long nullValue = null;
        for (int irow = 1; irow <= nrow; irow++) {
            long[] cell = mapGet1K(cellKey(column, irow));
            int base = (irow - 1) * nel;
            if (cell == null) {
                if (nullValue == null) {
                    nullValue = intNull(column);
                }
                Arrays.fill(out, base, base + nel, nullValue);
            } else {
                System.arraycopy(cell, 0, out, base, Math.min(nel, cell.length));
            }
        }
        return out;
    }

    /**
     * Returns the values of an {@code AST__INTTYPE} column, row by row ({@code astGetColumnData}).
     * The elements of an array in each cell are in Fortran order. The elements of an empty cell are
     * the column's null value ({@link #columnNull}).
     *
     * @param column the column name, which is not case sensitive
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException as {@link #getColumnDataK(String)} does
     */
    public int[] getColumnDataI(String column) {
        return getColumnDataI(column, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__INTTYPE} column, as {@link #getColumnDataI(String)} does,
     * from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataK(String)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    public int[] getColumnDataI(String column, int maxRows) {
        int nrow = getRows(column, AST__INTTYPE, maxRows);
        int nel = getColumnLength(column);
        int[] out = new int[Math.multiplyExact(nel, nrow)];
        Long nullValue = null;
        for (int irow = 1; irow <= nrow; irow++) {
            int[] cell = mapGet1I(cellKey(column, irow));
            int base = (irow - 1) * nel;
            if (cell == null) {
                if (nullValue == null) {
                    nullValue = intNull(column);
                }
                // The null value is converted to the column type as C assigns it, keeping the
                // low-order bits.
                Arrays.fill(out, base, base + nel, (int) (long) nullValue);
            } else {
                System.arraycopy(cell, 0, out, base, Math.min(nel, cell.length));
            }
        }
        return out;
    }

    /**
     * Returns the values of an {@code AST__SINTTYPE} column, row by row ({@code astGetColumnData}).
     * The elements of an array in each cell are in Fortran order. The elements of an empty cell are
     * the column's null value ({@link #columnNull}).
     *
     * @param column the column name, which is not case sensitive
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException as {@link #getColumnDataK(String)} does
     */
    public short[] getColumnDataS(String column) {
        return getColumnDataS(column, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__SINTTYPE} column, as {@link #getColumnDataS(String)}
     * does, from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataK(String)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    public short[] getColumnDataS(String column, int maxRows) {
        int nrow = getRows(column, AST__SINTTYPE, maxRows);
        int nel = getColumnLength(column);
        short[] out = new short[Math.multiplyExact(nel, nrow)];
        Long nullValue = null;
        for (int irow = 1; irow <= nrow; irow++) {
            short[] cell = mapGet1S(cellKey(column, irow));
            int base = (irow - 1) * nel;
            if (cell == null) {
                if (nullValue == null) {
                    nullValue = intNull(column);
                }
                Arrays.fill(out, base, base + nel, (short) (long) nullValue);
            } else {
                System.arraycopy(cell, 0, out, base, Math.min(nel, cell.length));
            }
        }
        return out;
    }

    /**
     * Returns the values of an {@code AST__BYTETYPE} column, row by row ({@code astGetColumnData}).
     * Each byte's bits are the unsigned value stored, from 0 to 255. The elements of an array in each
     * cell are in Fortran order. The elements of an empty cell are the column's null value ({@link
     * #columnNull}).
     *
     * @param column the column name, which is not case sensitive
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException as {@link #getColumnDataK(String)} does
     */
    public byte[] getColumnDataB(String column) {
        return getColumnDataB(column, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__BYTETYPE} column, as {@link #getColumnDataB(String)}
     * does, from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataK(String)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    public byte[] getColumnDataB(String column, int maxRows) {
        int nrow = getRows(column, AST__BYTETYPE, maxRows);
        int nel = getColumnLength(column);
        byte[] out = new byte[Math.multiplyExact(nel, nrow)];
        Long nullValue = null;
        for (int irow = 1; irow <= nrow; irow++) {
            int[] cell = mapGet1B(cellKey(column, irow));
            int base = (irow - 1) * nel;
            if (cell == null) {
                if (nullValue == null) {
                    nullValue = intNull(column);
                }
                Arrays.fill(out, base, base + nel, (byte) (long) nullValue);
            } else {
                for (int i = 0; i < Math.min(nel, cell.length); i++) {
                    out[base + i] = (byte) cell[i];
                }
            }
        }
        return out;
    }

    /**
     * Returns the values of an {@code AST__STRINGTYPE} column, row by row ({@code
     * astGetColumnData}). The elements of an array in each cell are in Fortran order. An element of
     * an empty cell is an empty string.
     *
     * <p>C gives each string as a fixed-length string of {@link #getColumnLenC} characters, the
     * length of the longest string in the column, padded with nulls; here each string is given
     * without the padding.
     *
     * @param column the column name, which is not case sensitive
     * @return the values, {@link #getColumnLength} for each row
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, {@code
     *     AST__BADTYP} if it does not hold values of this type, or {@code AST__INTER} if it holds a
     *     type a FitsTable cannot hold
     */
    // The C documentation says strings are returned null terminated; C's GetColumnData copies them
    // without the terminator.
    public String[] getColumnDataC(String column) {
        return getColumnDataC(column, Integer.MAX_VALUE);
    }

    /**
     * Returns the values of an {@code AST__STRINGTYPE} column, as {@link #getColumnDataC(String)}
     * does, from at most {@code maxRows} rows.
     *
     * @param column the column name, which is not case sensitive
     * @param maxRows the most rows to read
     * @return the values, {@link #getColumnLength} for each row read
     * @throws AstException as {@link #getColumnDataC(String)} does
     * @throws IllegalArgumentException if {@code maxRows} is negative
     */
    public String[] getColumnDataC(String column, int maxRows) {
        int nrow = getRows(column, AST__STRINGTYPE, maxRows);
        int nb = getColumnLenC(column);
        int nel = getColumnLength(column);
        String[] out = new String[Math.multiplyExact(nel, nrow)];
        for (int irow = 1; irow <= nrow; irow++) {
            String[] cell = mapGet1C(cellKey(column, irow));
            int base = (irow - 1) * nel;
            for (int i = 0; i < nel; i++) {
                // Each string cut to nb characters, as astMapGet1C cuts it to its buffer.
                String s = cell == null || i >= cell.length ? "" : cell[i];
                out[base + i] = s.length() > nb ? s.substring(0, nb) : s;
            }
        }
        return out;
    }

    /**
     * The checks of {@code putColumnData} of {@code nelem} values of type {@code type}, each of
     * {@code len} characters for strings, into {@code column}: the number of rows they fill.
     */
    private int putRows(String column, int type, long nelem, int len) {
        int coltype = getColumnType(column);
        int nb;
        if (coltype == AST__STRINGTYPE) {
            nb = type == AST__STRINGTYPE ? len : 0;
        } else {
            nb = columnElemSize(column, coltype, "astPutColumnData");
        }
        // C's astPutColumnData takes the data as untyped memory and so cannot check its type.
        if (type != coltype) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    "astPutColumnData(" + astClass() + "): The supplied data have type " + typeName(type)
                            + " but column '" + column + "' has type " + typeName(coltype) + ".");
        }
        long nbv = (long) nb * getColumnLength(column);
        long size = nelem * nb;
        long nrow = nbv == 0 ? 0 : size / nbv;
        if (nrow * nbv != size) {
            throw Ast.err(
                    AstException.AST__BADSIZ,
                    "astPutColumnData(" + astClass() + "): The supplied array size (" + size
                            + " bytes) is not an exact multiple of the size of one column value (" + nbv + " bytes).");
        }
        return (int) nrow;
    }

    /** Removes the values of {@code column} in the rows after row {@code nrow}. */
    private void removeAfter(String column, int nrow) {
        int last = getNrow();
        for (int irow = nrow + 1; irow <= last; irow++) {
            mapRemove(cellKey(column, irow));
        }
    }

    /**
     * Stores the values of an {@code AST__DOUBLETYPE} column, one cell per row from the first row,
     * and removes the values in the rows that follow, leaving their cells empty ({@code
     * astPutColumnData}). Each cell takes {@link #getColumnLength} elements, in Fortran order.
     * Storing more rows than the table has adds rows. A cell whose elements are all infinite or NaN
     * is not stored, and keeps any value it held.
     *
     * @param column the column name, which is not case sensitive
     * @param data the values, a whole number of cells
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, {@code
     *     AST__BADTYP} if it does not hold values of this type, {@code AST__BADSIZ} if {@code data}
     *     does not hold a whole number of cells, the message giving the sizes in bytes as {@link
     *     #columnSize} counts them, or {@code AST__INTER} if the column holds a type a FitsTable
     *     cannot hold; the table is not changed
     */
    // The skipping of non-finite cells follows fitstable.c PutColumnData; its prologue does not
    // mention it.
    public void putColumnData(String column, double[] data) {
        int nrow = putRows(column, AST__DOUBLETYPE, data.length, 0);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            double[] cell = Arrays.copyOfRange(data, (irow - 1) * nel, irow * nel);
            for (double v : cell) {
                if (Double.isFinite(v)) {
                    mapPut1D(cellKey(column, irow), cell, null);
                    break;
                }
            }
        }
        removeAfter(column, nrow);
    }

    /**
     * Stores the values of an {@code AST__FLOATTYPE} column, as {@link #putColumnData(String,
     * double[])} stores those of a double column.
     *
     * @param column the column name, which is not case sensitive
     * @param data the values, a whole number of cells
     * @throws AstException as {@link #putColumnData(String, double[])} does
     */
    public void putColumnData(String column, float[] data) {
        int nrow = putRows(column, AST__FLOATTYPE, data.length, 0);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            float[] cell = Arrays.copyOfRange(data, (irow - 1) * nel, irow * nel);
            for (float v : cell) {
                if (Float.isFinite(v)) {
                    mapPut1F(cellKey(column, irow), cell, null);
                    break;
                }
            }
        }
        removeAfter(column, nrow);
    }

    /**
     * Stores the values of an {@code AST__KINTTYPE} column, one cell per row from the first row,
     * and removes the values in the rows that follow, leaving their cells empty ({@code
     * astPutColumnData}). Each cell takes {@link #getColumnLength} elements, in Fortran order.
     * Storing more rows than the table has adds rows.
     *
     * @param column the column name, which is not case sensitive
     * @param data the values, a whole number of cells
     * @throws AstException as {@link #putColumnData(String, double[])} does
     */
    public void putColumnData(String column, long[] data) {
        int nrow = putRows(column, AST__KINTTYPE, data.length, 0);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            mapPut1K(cellKey(column, irow), Arrays.copyOfRange(data, (irow - 1) * nel, irow * nel), null);
        }
        removeAfter(column, nrow);
    }

    /**
     * Stores the values of an {@code AST__INTTYPE} column, as {@link #putColumnData(String,
     * long[])} stores those of a 64-bit integer column.
     *
     * @param column the column name, which is not case sensitive
     * @param data the values, a whole number of cells
     * @throws AstException as {@link #putColumnData(String, double[])} does
     */
    public void putColumnData(String column, int[] data) {
        int nrow = putRows(column, AST__INTTYPE, data.length, 0);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            mapPut1I(cellKey(column, irow), Arrays.copyOfRange(data, (irow - 1) * nel, irow * nel), null);
        }
        removeAfter(column, nrow);
    }

    /**
     * Stores the values of an {@code AST__SINTTYPE} column, as {@link #putColumnData(String,
     * long[])} stores those of a 64-bit integer column.
     *
     * @param column the column name, which is not case sensitive
     * @param data the values, a whole number of cells
     * @throws AstException as {@link #putColumnData(String, double[])} does
     */
    public void putColumnData(String column, short[] data) {
        int nrow = putRows(column, AST__SINTTYPE, data.length, 0);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            mapPut1S(cellKey(column, irow), Arrays.copyOfRange(data, (irow - 1) * nel, irow * nel), null);
        }
        removeAfter(column, nrow);
    }

    /**
     * Stores the values of an {@code AST__BYTETYPE} column, as {@link #putColumnData(String,
     * long[])} stores those of a 64-bit integer column. Each byte's bits are the unsigned value
     * stored, so the byte -1 stores 255.
     *
     * @param column the column name, which is not case sensitive
     * @param data the values, a whole number of cells
     * @throws AstException as {@link #putColumnData(String, double[])} does
     */
    public void putColumnData(String column, byte[] data) {
        int nrow = putRows(column, AST__BYTETYPE, data.length, 0);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            int[] cell = new int[nel];
            for (int i = 0; i < nel; i++) {
                cell[i] = data[(irow - 1) * nel + i] & 0xff;
            }
            mapPut1B(cellKey(column, irow), cell, null);
        }
        removeAfter(column, nrow);
    }

    /**
     * Stores the values of an {@code AST__STRINGTYPE} column, as {@link #putColumnData(String,
     * long[])} stores those of a 64-bit integer column. Each value is a fixed-length string of
     * {@code len} characters, as a FITS binary table holds it: only its first {@code len} characters
     * are stored, up to the first null character. {@code len} need not be the length of the strings
     * already in the column; the sizes in bytes of an {@code AST__BADSIZ} error count {@code len}
     * bytes for each string.
     *
     * @param column the column name, which is not case sensitive
     * @param len the length of each fixed-length string, the FITS field width in characters: for an
     *     {@code A} column, the first {@code TDIMn} dimension, or without {@code TDIMn} the repeat
     *     count of its {@code TFORMn} keyword; not {@link #getColumnLenC}, which is the length of the
     *     longest string already stored and is 0 for an empty column
     * @param data the values, a whole number of cells; a null element is an empty string
     * @throws AstException as {@link #putColumnData(String, double[])} does
     * @throws IllegalArgumentException if {@code len} is negative, or is 0 when {@code data} is not
     *     empty
     */
    // C's astPutColumnData is given the size of its buffer in bytes, which is 0 for strings of
    // length 0, so it cannot be given strings of length 0 to store; a Java array of them would
    // clear the column, so it is refused.
    public void putColumnData(String column, int len, String[] data) {
        if (len < 0) {
            throw new IllegalArgumentException("The string length (" + len + ") is negative.");
        }
        if (len == 0 && data.length > 0) {
            throw new IllegalArgumentException("The string length is 0 but " + data.length + " strings were supplied.");
        }
        int nrow = putRows(column, AST__STRINGTYPE, data.length, len);
        int nel = getColumnLength(column);
        for (int irow = 1; irow <= nrow; irow++) {
            String[] cell = new String[nel];
            for (int i = 0; i < nel; i++) {
                String s = data[(irow - 1) * nel + i];
                s = s == null ? "" : s.substring(0, Math.min(len, s.length()));
                int end = s.indexOf('\0');
                cell[i] = end < 0 ? s : s.substring(0, end);
            }
            mapPut1C(cellKey(column, irow), cell, null);
        }
        removeAfter(column, nrow);
    }

    // ------------------------------------------------------------------
    // The header
    // ------------------------------------------------------------------

    /**
     * Returns a copy of the FITS header, with the cards that describe the table written from the
     * table as it is, and its first card current ({@code astGetTableHeader}).
     *
     * <p>The cards written are {@code XTENSION}, {@code BITPIX}, {@code NAXIS}, {@code NAXIS1},
     * {@code NAXIS2}, {@code PCOUNT}, {@code GCOUNT} and {@code TFIELDS}, and for each column {@code
     * TFORMn}, {@code TTYPEn}, {@code TUNITn} (when the unit is not blank), {@code TNULLn} (for an
     * integer column whose null value has been set or which holds nulls; see {@link #columnNull})
     * and {@code TDIMn} (for a column of arrays). The FitsTable's own header is updated too, where a
     * dump sees it. Changing the copy does not change the FitsTable; store a changed header with
     * {@link #putTableHeader}.
     *
     * @return the header
     * @throws AstException with status {@code AST__BADNULL} if an integer column has an empty cell
     *     and no value its type can hold is unused, as for {@link #columnNull}, or {@code AST__INTER}
     *     if a column holds a type a FitsTable cannot hold
     */
    public FitsChan getTableHeader() {
        updateHeader("astGetTableHeader");
        header.clear("Card");
        return (FitsChan) header.copy();
    }

    /**
     * The FitsTable's own header, not a copy, as C's {@code table->header}, in which a FITS-WCS
     * write stores the table version ({@code EXTVER}).
     */
    FitsChan ownHeader() {
        return header;
    }

    /**
     * Replaces the FITS header with a copy of {@code header}, less the cards set by the FITS
     * standard or by the columns and rows of the table ({@code astPutTableHeader}). The cards removed
     * are {@code XTENSION}, {@code BITPIX}, {@code NAXIS}, {@code NAXIS1}, {@code NAXIS2}, {@code
     * PCOUNT}, {@code GCOUNT}, {@code TFIELDS} and {@code THEAP}, and every {@code TFORMn}, {@code
     * TTYPEn}, {@code TNULLn}, {@code TDIMn} and {@code TUNITn}; {@link #getTableHeader} writes them
     * from the table. The copy keeps the attributes of {@code header}.
     *
     * @param header the header
     */
    // The C documentation's list of the cards removed leaves out TUNIT%d, which PurgeHeader removes.
    @SuppressWarnings("checkstyle:HiddenField")
    public void putTableHeader(FitsChan header) {
        this.header = (FitsChan) header.copy();
        purgeHeader();
    }

    /** Removes the cards set by the FITS standard or by the table (fitstable.c {@code PurgeHeader}). */
    private void purgeHeader() {
        for (String keyword : FIXED) {
            header.clear("Card");
            while (header.findFits(keyword, false) != null) {
                header.delFits();
            }
        }
    }

    /**
     * Writes the cards set by the FITS standard or by the contents of the table, naming {@code
     * method} in errors (fitstable.c {@code UpdateHeader}).
     */
    private void updateHeader(String method) {
        purgeHeader();
        header.clear("Card");
        header.setFits("XTENSION", "BINTABLE", null, false);
        header.setFits("BITPIX", 8, null, false);
        header.setFits("NAXIS", 2, null, false);
        header.setFits("PCOUNT", 0, null, false);
        header.setFits("GCOUNT", 1, null, false);
        int ncol = getNcolumn();
        header.setFits("TFIELDS", ncol, null, false);

        long rowsize = 0;
        for (int icol = 1; icol <= ncol; icol++) {
            String name = columnName(icol);
            long nel = getColumnLength(name);
            int type = getColumnType(name);
            String unit = getColumnUnit(name);
            int[] dims = columnShape(name);

            int slen = 0;
            char code;
            int size;
            switch (type) {
                case AST__BYTETYPE:
                    code = 'B';
                    size = 1;
                    break;
                case AST__SINTTYPE:
                    code = 'I';
                    size = 2;
                    break;
                case AST__INTTYPE:
                    code = 'J';
                    size = 4;
                    break;
                case AST__KINTTYPE:
                    code = 'K';
                    size = 8;
                    break;
                case AST__DOUBLETYPE:
                    code = 'D';
                    size = 8;
                    break;
                case AST__FLOATTYPE:
                    code = 'E';
                    size = 4;
                    break;
                case AST__STRINGTYPE:
                    // The repeat count of a string column counts characters.
                    slen = getColumnLenC(name);
                    nel *= slen;
                    code = 'A';
                    size = 1;
                    break;
                default:
                    throw Ast.err(
                            AstException.AST__INTER,
                            method + "(" + astClass() + "): Illegal type " + type + " for column '" + name + "' in a "
                                    + astClass() + " (internal AST programming error).");
            }
            rowsize += nel * size;

            header.setFits("TFORM" + icol, nel + String.valueOf(code), null, false);
            header.setFits("TTYPE" + icol, name, null, false);
            if (KeyMapTable.chrLen(unit) > 0) {
                header.setFits("TUNIT" + icol, unit, null, false);
            }

            // A null value is written only when it has been set, or when the column holds nulls.
            if (type == AST__BYTETYPE || type == AST__SINTTYPE || type == AST__INTTYPE || type == AST__KINTTYPE) {
                ColumnNull cn = columnNull(name, false, 0, true);
                if (cn.wasSet() || cn.hasNull()) {
                    header.setFitsK("TNULL" + icol, cn.value(), null, false);
                }
            }

            // For strings, the first dimension is the length of each string.
            if (dims.length > 0) {
                StringBuilder tdim = new StringBuilder("(");
                if (type == AST__STRINGTYPE) {
                    tdim.append(slen).append(',');
                }
                for (int idim = 0; idim < dims.length; idim++) {
                    if (idim > 0) {
                        tdim.append(',');
                    }
                    tdim.append(dims[idim]);
                }
                header.setFits("TDIM" + icol, tdim.append(')').toString(), null, false);
            }
        }

        // The NAXISn cards follow NAXIS, from the fourth card. C's row size is an int.
        header.setCard(4);
        header.setFits("NAXIS1", (int) rowsize, null, false);
        header.setFits("NAXIS2", getNrow(), null, false);
    }
}
