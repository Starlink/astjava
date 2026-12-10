package uk.ac.starlink.ast;

import java.nio.charset.StandardCharsets;

/**
 * A two-dimensional table of values: a KeyMap whose entries are the cells of named columns and
 * numbered rows, with named global parameters that describe the table as a whole.
 *
 * <p><b>Columns.</b> A column is added with {@link #addColumn} before any value is stored in it,
 * which fixes the data type, the shape and the unit string of the value in each of its cells. A
 * cell holds a scalar, or an array whose shape is a list of axis lengths; an array is stored and
 * read as a vector of all its elements, in Fortran order. Column names are not case sensitive: a
 * name is converted to upper case, and trailing spaces are ignored, though other spaces are kept.
 * A name may have up to 100 characters.
 *
 * <p><b>Cells.</b> The key of a cell is the column name followed by the row index in parentheses:
 * {@code "FLUX(3)"} is the cell in row 3 of column {@code FLUX}. The first row is row 1. The
 * KeyMap methods that store a value ({@code mapPut0<X>}, {@code mapPut1<X>}, {@code
 * mapPutElem<X>} and {@link #mapPutU}) check a cell key before storing the value: the key must
 * name a cell of a column that has been added ({@code AST__BADKEY} otherwise), the value must have
 * the column's data type, and it must have the column's number of elements ({@code AST__BADTYP}
 * otherwise; {@code mapPutU} does not check the type). Storing a value in a row beyond the last
 * makes that row the last; the rows between hold no values. An element stored with {@code
 * mapPutElem<X>} in a cell that holds no value makes a vector of one element, so is refused unless
 * the column has one element per cell.
 *
 * <p>The KeyMap methods that read a value ({@code mapGet0<X>}, {@code mapGet1<X>} and {@code
 * mapGetElem<X>}) read a cell as any type, as {@link KeyMap} describes. A cell beyond the last row
 * reads as null. A key that is neither a parameter nor a cell of a column reads as null, or raises
 * {@code AST__BADKEY} when the KeyError attribute is set.
 *
 * <p><b>Parameters.</b> A parameter is added with {@link #addParameter} before a value is stored
 * under its name, which is the parameter's key. A parameter has no fixed type or shape, and its
 * value is stored and read as in a KeyMap. Parameter names follow the rules for column names.
 *
 * <p><b>The KeyMap.</b> A Table's keys are never case sensitive: its KeyCase attribute is 0, and
 * setting or clearing it does nothing. The other KeyMap methods, such as {@link #mapRemove} and
 * {@link #mapRename}, work on the entries without the checks made for a cell; removing an entry
 * does not change the number of rows.
 *
 * <p><b>Attributes.</b> All are read-only: {@code Ncolumn}, {@code Nrow} and {@code Nparameter},
 * and the attributes of a column, named with the column in parentheses, such as {@code
 * ColumnType(FLUX)}: {@code ColumnType}, {@code ColumnUnit}, {@code ColumnNdim}, {@code
 * ColumnLength} and {@code ColumnLenC}.
 *
 * <p>Ported from Rust {@code table/mod.rs} and {@code table/serial.rs}, with C's {@code table.c},
 * whose Table overrides KeyMap's put and get methods as this class does.
 */
public class Table extends KeyMap {

    /** The longest column or parameter name, not counting trailing spaces. */
    // C: AST__MXCOLNAMLEN in table.h.
    static final int MXCOLNAMLEN = 100;

    /** The key of a column definition's name (table.c). */
    static final String NAME = "Name";

    /** The key of a column definition's data type code (table.c). */
    static final String TYPE = "Type";

    /** The key of a column definition's shape (table.c). */
    static final String SHAPE = "Shape";

    /** The key of a column definition's unit string (table.c). */
    static final String UNIT = "Unit";

    /** The key of a column definition's number of elements per cell (table.c). */
    static final String LENGTH = "Length";

    /** One KeyMap per column, keyed by column name (C's {@code columns}). */
    private KeyMap columns;

    /** One entry per parameter, keyed by parameter name (C's {@code parameters}). */
    private KeyMap parameters;

    /** The Nrow attribute: the number of rows. */
    private int nrow;

    /** Creates an empty Table, with no columns, parameters or rows (C's {@code astTable}). */
    // The call to KeyMap's setKeyCase is not virtual, so no subclass method sees the Table early.
    @SuppressWarnings("this-escape")
    public Table() {
        columns = definitions();
        parameters = definitions();
        // C's astInitTable calls the parent's SetKeyCase, since a Table's own does nothing.
        super.setKeyCase(false);
    }

    /**
     * Creates an empty Table and applies attribute settings to it.
     *
     * @param options a comma-separated list of attribute settings, as {@link #set} takes
     * @throws AstException if a setting is invalid
     */
    // C's astTable applies the options once the Table is built, as this does.
    @SuppressWarnings({"this-escape", "PMD.ConstructorCallsOverridableMethod"})
    public Table(String options) {
        this();
        set(options);
    }

    /**
     * Constructs a Table from its description, as C's {@code astLoadTable} does: the KeyMap part,
     * then the number of rows and the column and parameter definitions.
     *
     * @throws AstException with status {@code AST__LDERR} if the number of rows is more than a
     *     dump can name, a column name is too long, or a definition is not a KeyMap
     */
    Table(NativeNode node) {
        super(node);
        NativeNode part = node.section("Table");
        String cls = node.className;
        nrow = Math.max(part.readInt("Nrow", 0), 0);
        // A row's cells are named by their row number, so no dump can describe more than
        // MXLOADEL rows. A limit C does not have.
        if (nrow > NativeNode.MXLOADEL) {
            throw NativeNode.tooManyValues("astLoadTable", cls, "The " + cls + " read has " + nrow + " rows");
        }
        columns = loadDefinitions(part, cls, "Columns", "KeyMap of column definitions");
        // A column name makes the key of each of its cells, so it is no longer than a column
        // added to a Table may have.
        for (int icol = 0; icol < columns.mapSize(); icol++) {
            if (KeyMapTable.chrLen(columns.mapKey(icol)) > MXCOLNAMLEN) {
                throw Ast.err(
                        AstException.AST__LDERR,
                        "astLoad(" + cls + "): The name of column " + (icol + 1) + " read for a " + cls
                                + " is too long (it must have no more than " + MXCOLNAMLEN + " characters).");
            }
            checkLoadedShape(columns, icol, cls);
        }
        parameters = loadDefinitions(part, cls, "Params", "KeyMap of parameter definitions");
    }

    /**
     * Refuses the shape read for column {@code icol} (zero-based) of {@code columns} if
     * {@link #addColumn} could not have made it: an axis length below 1, lengths whose product an
     * {@code int} cannot hold, or a stored length other than that product (1 for a column of
     * scalars, which has no shape). Limits C does not have: C's {@code GetColumnLength} multiplies
     * the lengths in an {@code int}, which overflows (a C bug, docs/c-library-bugs.md), and C uses
     * a stored length as it is.
     */
    private static void checkLoadedShape(KeyMap columns, int icol, String cls) {
        AstObject obj = columns.mapType(columns.mapKey(icol)) == AST__OBJECTTYPE
                ? columns.mapGet0A(columns.mapKey(icol))
                : null;
        if (!(obj instanceof KeyMap)) {
            return;
        }
        KeyMap col = (KeyMap) obj;
        int[] dims = col.mapHasKey(SHAPE) ? col.mapGet1I(SHAPE) : null;
        long nel = 1;
        String what = null;
        if (dims != null) {
            for (int d : dims) {
                if (d < 1) {
                    what = "has an axis of length " + d;
                    break;
                }
                nel *= d;
                if (nel > Integer.MAX_VALUE) {
                    what = "has more elements than a column can hold";
                    break;
                }
            }
        }
        if (what == null && col.mapHasKey(LENGTH)) {
            Integer len = col.mapGet0I(LENGTH);
            if (len == null || len != nel) {
                what = "has a length (" + len + ") that its shape does not give (" + nel + ")";
            }
        }
        if (what != null) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoad(" + cls + "): Column " + (icol + 1) + " read for a " + cls + " " + what + ".");
        }
    }

    /**
     * The KeyMap of definitions item {@code key} of a Table's description holds, which must be a
     * KeyMap if it is there; an empty KeyMap when it is not, as the Rust port has (C leaves no
     * KeyMap at all).
     */
    private static KeyMap loadDefinitions(NativeNode part, String cls, String key, String item) {
        KeyMap km = checkLoaded(part.loadObject(key), KeyMap.class, false, cls, item);
        return km == null ? new KeyMap() : km;
    }

    /** A KeyMap of column or parameter definitions: keys not case sensitive, oldest first. */
    private static KeyMap definitions() {
        KeyMap km = new KeyMap();
        km.setKeyCase(false);
        km.setSortBy(KeyMapSort.AGE_DOWN);
        return km;
    }

    @Override
    String dumpComment() {
        return "Two-dimensional table of data values";
    }

    /** Writes the Table's description, as table.c {@code Dump} does, after the KeyMap's. */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("KeyMap", "Map of key/value pairs");
        node.writeInt("Nrow", true, true, nrow, "Number of rows in table");
        node.writeObject("Columns", true, false, NativeNode.of(columns), "KeyMap holding column definitions");
        node.writeObject("Params", true, false, NativeNode.of(parameters), "KeyMap holding parameter definitions");
    }

    /** Copies the column and parameter definitions, as table.c {@code Copy} does with astCopy. */
    @Override
    void deepCopy() {
        super.deepCopy();
        columns = (KeyMap) columns.copy();
        parameters = (KeyMap) parameters.copy();
    }

    /**
     * table.c {@code Equal}: the KeyMap comparison, then the comparison of the column definitions,
     * whose result C discards by assigning that of the parameter definitions over it. No KeyMap
     * compares content, so two Tables are equal whatever their cells, columns and parameters.
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof Table) || !super.equalTo(that)) {
            return false;
        }
        return parameters.astEqual(((Table) that).parameters);
    }

    // ------------------------------------------------------------------
    // Columns
    // ------------------------------------------------------------------

    /**
     * Adds a column, with no values in it ({@code astAddColumn}). Adding a column that already
     * exists with the same type, unit and shape does nothing.
     *
     * @param name the column name, which is converted to upper case and whose trailing spaces are
     *     ignored
     * @param type the data type of the value in every cell: one of the {@code AST__<X>TYPE}
     *     constants of {@link KeyMap} other than {@code AST__BADTYPE}
     * @param dims the shape of the array each cell holds, one length per axis; empty or null for a
     *     column of scalars
     * @param unit the unit string of the values, blank or null for none
     * @throws AstException with status {@code AST__BADKEY} if {@code name} is blank or has more than
     *     100 characters, {@code AST__NAXIN} if {@code type} is not a data type, {@code AST__DIMIN}
     *     if a length in {@code dims} is less than 1 or the lengths give more elements than an
     *     {@code int} can count, or {@code AST__OLDCOL} if a column called {@code name} already exists
     *     with a different type, unit or shape
     */
    public void addColumn(String name, int type, int[] dims, String unit) {
        int[] shape = dims == null ? new int[0] : dims;
        // C's AddColumn stores a NULL unit with astMapPut0C, which crashes; a null unit is taken
        // as blank, as the C documentation asks for a column without units.
        String colunit = unit == null ? "" : unit;
        String cls = astClass();
        int namlen = KeyMapTable.chrLen(name);
        if (namlen == 0) {
            throw Ast.err(AstException.AST__BADKEY, "astAddColumn(" + cls + "): Illegal blank column name supplied.");
        }
        if (namlen > MXCOLNAMLEN) {
            throw Ast.err(
                    AstException.AST__BADKEY,
                    "astAddColumn(" + cls + "): Column name '" + name + "' is too long (must be no more than "
                            + MXCOLNAMLEN + " characters).");
        }
        // C accepts AST__POINTERTYPE too; a Java Table has no pointer values, and the Rust port
        // refuses it.
        if (typeString(type) == null) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astAddColumn(" + cls + "): Bad data type supplied (" + type + ") for new column " + name + ".");
        }
        for (int idim = 0; idim < shape.length; idim++) {
            if (shape[idim] < 1) {
                throw Ast.err(
                        AstException.AST__DIMIN,
                        "astAddColumn(" + cls + "): Length of axis " + (idim + 1) + " (" + shape[idim]
                                + ") for new column " + name + " is invalid.");
            }
        }
        // C's GetColumnLength multiplies the lengths in an int, whose overflow is undefined (a C
        // bug, docs/c-library-bugs.md); a shape whose length an int cannot hold is refused here.
        long nel = 1;
        for (int d : shape) {
            nel *= d;
            if (nel > Integer.MAX_VALUE) {
                throw Ast.err(
                        AstException.AST__DIMIN,
                        "astAddColumn(" + cls + "): The axis lengths for new column " + name
                                + " give more elements than a column can hold.");
            }
        }
        KeyMap col = columnDef(name);
        if (col != null) {
            checkSameColumn(col, name, type, shape, colunit);
            return;
        }
        col = new KeyMap();
        col.mapPut0C(NAME, name, null);
        col.mapPut0I(TYPE, type, null);
        if (shape.length > 0) {
            col.mapPut1I(SHAPE, shape, null);
        }
        col.mapPut0C(UNIT, colunit, null);
        columns.mapPut0A(name, col, null);
    }

    /** table.c {@code AddColumn}'s checks of a column that already exists. */
    private void checkSameColumn(KeyMap col, String name, int type, int[] shape, String unit) {
        String cls = astClass();
        Integer oldtype = col.mapGet0I(TYPE);
        int old = oldtype == null ? 0 : oldtype;
        if (old != type) {
            String oldName = typeString(old);
            throw Ast.err(
                    AstException.AST__OLDCOL,
                    "astAddColumn(" + cls + "): A column called " + name
                            + " already exists in the table with a different data type ("
                            + (oldName == null ? "bad type" : oldName) + ").");
        }
        String oldunit = col.mapGet0C(UNIT);
        if (oldunit == null) {
            oldunit = "";
        }
        if (!oldunit.equals(unit)) {
            throw Ast.err(
                    AstException.AST__OLDCOL,
                    "astAddColumn(" + cls + "): A column called " + name
                            + " already exists in the table with a different unit string ('" + oldunit + "').");
        }
        int oldndim = col.mapLength(SHAPE);
        if (oldndim != shape.length) {
            throw Ast.err(
                    AstException.AST__OLDCOL,
                    "astAddColumn(" + cls + "): A column called " + name
                            + " already exists in the table with a different number of axes (" + oldndim + ").");
        }
        if (shape.length > 0) {
            int[] olddims = col.mapGet1I(SHAPE);
            for (int idim = 0; idim < shape.length; idim++) {
                if (olddims == null || shape[idim] != olddims[idim]) {
                    throw Ast.err(
                            AstException.AST__OLDCOL,
                            "astAddColumn(" + cls + "): A column called " + name
                                    + " already exists in the table with a different shape.");
                }
            }
        }
    }

    /**
     * Removes a column and every value in it ({@code astRemoveColumn}). Removing a column that does
     * not exist does nothing, and the number of rows does not change.
     *
     * @param name the column name, which is not case sensitive and whose trailing spaces are
     *     ignored
     * @throws AstException with status {@code AST__BADKEY} if {@code name} is blank, or {@code
     *     AST__BIGKEY} if it has more than 200 characters
     */
    // The C documentation says the case of the name is significant; the column definitions and
    // the cells are held in KeyMaps whose KeyCase is 0, so it is not.
    public void removeColumn(String name) {
        if (KeyMapTable.chrLen(name) == 0) {
            throw Ast.err(
                    AstException.AST__BADKEY,
                    "astRemoveColumn(" + astClass() + "): Illegal blank column name supplied.");
        }
        if (columns.mapHasKey(name)) {
            columns.mapRemove(name);
            for (int irow = 1; irow <= nrow; irow++) {
                mapRemove(cellKey(name, irow));
            }
        }
    }

    /**
     * Returns the number of columns (the Ncolumn attribute).
     *
     * @return the number of columns
     */
    public int getNcolumn() {
        return columns.mapSize();
    }

    /**
     * Returns the name of a column, in upper case ({@code astColumnName}). Columns are numbered
     * from 1, in the order they were added.
     *
     * @param index the index of the column, from 1 to {@link #getNcolumn}
     * @return the column name
     * @throws AstException with status {@code AST__MPIND} if there is no column {@code index}
     */
    // The C edition of the astColumnName documentation gives a loop from zero to one less than
    // Ncolumn; the index is one-based.
    public String columnName(int index) {
        if (index < 1 || index > columns.mapSize()) {
            throw Ast.err(
                    AstException.AST__MPIND,
                    "astColumnName(" + astClass() + "): Cannot find column " + index
                            + " (zero-based) of the Table - invalid index.");
        }
        return columns.mapKey(index - 1);
    }

    /**
     * Returns whether the Table has a column ({@code astHasColumn}).
     *
     * @param column the column name, which is not case sensitive and whose trailing spaces are
     *     ignored
     * @return true if the Table has a column called {@code column}
     * @throws AstException with status {@code AST__BIGKEY} if {@code column} has more than 200
     *     characters
     */
    public boolean hasColumn(String column) {
        return columns.mapHasKey(column);
    }

    /**
     * The Table's own column definitions, as C's protected {@code astColumnProps} gives them: one
     * KeyMap per column, under the column name, holding the column's {@code Name}, {@code Type},
     * {@code Unit}, {@code Shape} (for a column of arrays) and, once {@link #getColumnLength} has
     * been asked for, {@code Length}.
     */
    KeyMap columnProps() {
        return columns;
    }

    /**
     * The definition of {@code column}, or null if there is none. An entry that is not a KeyMap
     * defines no column, as in the Rust port.
     */
    KeyMap columnDef(String column) {
        if (columns.mapType(column) != AST__OBJECTTYPE) {
            return null;
        }
        AstObject obj = columns.mapGet0A(column);
        return obj instanceof KeyMap ? (KeyMap) obj : null;
    }

    /** The definition of {@code column}, raising {@code AST__BADCOL} naming {@code method} if none. */
    private KeyMap requireColumn(String column, String method) {
        KeyMap col = columnDef(column);
        if (col == null) {
            throw Ast.err(
                    AstException.AST__BADCOL,
                    method + "(" + astClass() + "): No column named '" + column + "' exists in the table.");
        }
        return col;
    }

    /**
     * Returns the data type of the values in a column (the ColumnType attribute), as given to
     * {@link #addColumn}.
     *
     * @param column the column name, which is not case sensitive
     * @return one of the {@code AST__<X>TYPE} constants of {@link KeyMap}
     * @throws AstException with status {@code AST__BADCOL} if there is no such column
     */
    public int getColumnType(String column) {
        Integer type = requireColumn(column, "astGetColumnType").mapGet0I(TYPE);
        return type == null ? AST__BADTYPE : type;
    }

    /**
     * Returns the unit string of the values in a column (the ColumnUnit attribute), as given to
     * {@link #addColumn}.
     *
     * @param column the column name, which is not case sensitive
     * @return the unit string
     * @throws AstException with status {@code AST__BADCOL} if there is no such column
     */
    public String getColumnUnit(String column) {
        String unit = requireColumn(column, "astGetColumnUnit").mapGet0C(UNIT);
        return unit == null ? "" : unit;
    }

    /**
     * Returns the number of axes of the value in each cell of a column (the ColumnNdim attribute):
     * 0 for a column of scalars, 1 for a column of vectors, 2 for a column of images, and so on.
     *
     * @param column the column name, which is not case sensitive
     * @return the number of axes
     * @throws AstException with status {@code AST__BADCOL} if there is no such column
     */
    public int getColumnNdim(String column) {
        return requireColumn(column, "astGetColumnNdim").mapLength(SHAPE);
    }

    /**
     * Returns the number of elements in the value in each cell of a column (the ColumnLength
     * attribute): 1 for a column of scalars, and otherwise the product of the lengths of the
     * column's axes.
     *
     * @param column the column name, which is not case sensitive
     * @return the number of elements
     * @throws AstException with status {@code AST__BADCOL} if there is no such column
     */
    // Like C's astGetColumnLength, this stores the value in the column's definition the first
    // time it is asked for, where a dump sees it.
    public int getColumnLength(String column) {
        KeyMap col = requireColumn(column, "astGetColumnLength");
        Integer len = col.mapGet0I(LENGTH);
        if (len != null) {
            return len;
        }
        int result = 1;
        int[] dims = col.mapGet1I(SHAPE);
        if (dims != null) {
            for (int d : dims) {
                result *= d;
            }
        }
        col.mapPut0I(LENGTH, result, null);
        return result;
    }

    /**
     * Returns the shape of the value in each cell of a column: the length of each axis, as given
     * to {@link #addColumn} ({@code astColumnShape}). The shape of a column of scalars, and of a
     * column that does not exist, is empty.
     *
     * @param column the column name, which is not case sensitive
     * @return the length of each axis
     */
    // C's astColumnShape also pads the shape with ones to the length of the caller's array.
    public int[] columnShape(String column) {
        KeyMap col = columnDef(column);
        int[] dims = col == null ? null : col.mapGet1I(SHAPE);
        return dims == null ? new int[0] : dims;
    }

    /**
     * Returns the length of the longest value in a column, in any row, formatted as a string (the
     * ColumnLenC attribute). For a column of arrays it is the length of the longest element; it is
     * 0 for a column with no values.
     *
     * @param column the column name, which is not case sensitive
     * @return the length in characters
     * @throws AstException with status {@code AST__BADCOL} if there is no such column, or {@code
     *     AST__BIGKEY} if {@code column} has more than 200 characters
     */
    public int getColumnLenC(String column) {
        if (!columns.mapHasKey(column)) {
            throw Ast.err(
                    AstException.AST__BADCOL,
                    "astGetColumnLenC(" + astClass() + "): No column named '" + column + "' exists in the table.");
        }
        int result = 0;
        for (int irow = 1; irow <= nrow; irow++) {
            result = Math.max(result, mapLenC(cellKey(column, irow)));
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Parameters
    // ------------------------------------------------------------------

    /**
     * Adds a global parameter, with no value ({@code astAddParameter}). A value is then stored and
     * read with the KeyMap methods, using the name as the key. Adding a parameter that already
     * exists does nothing.
     *
     * @param name the parameter name, which is converted to upper case and whose trailing spaces
     *     are ignored
     * @throws AstException with status {@code AST__BADKEY} if {@code name} is blank or has more than
     *     100 characters
     */
    public void addParameter(String name) {
        int namlen = KeyMapTable.chrLen(name);
        if (namlen == 0) {
            throw Ast.err(
                    AstException.AST__BADKEY,
                    "astAddParameter(" + astClass() + "): Illegal blank parameter name supplied.");
        }
        if (namlen > MXCOLNAMLEN) {
            throw Ast.err(
                    AstException.AST__BADKEY,
                    "astAddParameter(" + astClass() + "): Parameter name '" + name
                            + "' is too long (must be no more than " + MXCOLNAMLEN + " characters).");
        }
        if (!parameters.mapHasKey(name)) {
            // The value is arbitrary and unused.
            parameters.mapPut0I(name, 1, null);
        }
    }

    /**
     * Removes a global parameter and its value ({@code astRemoveParameter}). Removing a parameter
     * that does not exist does nothing.
     *
     * @param name the parameter name, which is not case sensitive and whose trailing spaces are
     *     ignored
     * @throws AstException with status {@code AST__BADKEY} if {@code name} is blank, or {@code
     *     AST__BIGKEY} if it has more than 200 characters
     */
    // The C documentation says the case of the name is significant; it is not, as for a column.
    public void removeParameter(String name) {
        if (KeyMapTable.chrLen(name) == 0) {
            throw Ast.err(
                    AstException.AST__BADKEY,
                    "astRemoveParameter(" + astClass() + "): Illegal blank parameter name supplied.");
        }
        if (parameters.mapHasKey(name)) {
            parameters.mapRemove(name);
            mapRemove(name);
        }
    }

    /**
     * Returns the number of global parameters (the Nparameter attribute).
     *
     * @return the number of parameters
     */
    public int getNparameter() {
        return parameters.mapSize();
    }

    /**
     * Returns the name of a global parameter, in upper case ({@code astParameterName}). Parameters
     * are numbered from 1, in the order they were added.
     *
     * @param index the index of the parameter, from 1 to {@link #getNparameter}
     * @return the parameter name
     * @throws AstException with status {@code AST__MPIND} if there is no parameter {@code index}
     */
    // The C edition of the astParameterName documentation gives a loop from zero to one less
    // than Nparameter; the index is one-based.
    public String parameterName(int index) {
        if (index < 1 || index > parameters.mapSize()) {
            throw Ast.err(
                    AstException.AST__MPIND,
                    "astParameterName(" + astClass() + "): Cannot find parameter " + index
                            + " (zero-based) of the Table - invalid index.");
        }
        return parameters.mapKey(index - 1);
    }

    /**
     * Returns whether the Table has a global parameter ({@code astHasParameter}).
     *
     * @param parameter the parameter name, which is not case sensitive and whose trailing spaces
     *     are ignored
     * @return true if the Table has a parameter called {@code parameter}
     * @throws AstException with status {@code AST__BIGKEY} if {@code parameter} has more than 200
     *     characters
     */
    public boolean hasParameter(String parameter) {
        return parameters.mapHasKey(parameter);
    }

    /** The Table's own parameter definitions, as C's protected {@code astParameterProps} gives them. */
    KeyMap parameterProps() {
        return parameters;
    }

    // ------------------------------------------------------------------
    // Rows
    // ------------------------------------------------------------------

    /**
     * Returns the number of rows (the Nrow attribute): the highest row index any value has been
     * stored in, the first row being row 1. {@link #removeRow} on the last row lowers it by one,
     * and {@link #purgeRows} lowers it to the number of rows left; removing values in any other
     * way does not change it.
     *
     * @return the number of rows
     */
    public int getNrow() {
        return nrow;
    }

    /** C's protected {@code astSetNrow}. */
    void setNrow(int value) {
        nrow = value;
    }

    /**
     * Removes every value in a row ({@code astRemoveRow}). The rows that follow keep their
     * indices, so the row is left empty; {@link #purgeRows} removes empty rows. When it is the last
     * row, the number of rows is lowered by one. An index of 0 or more than the number of rows
     * does nothing.
     *
     * @param index the index of the row, the first being 1
     */
    public void removeRow(int index) {
        if (index > 0 && index <= nrow) {
            for (int icol = 0; icol < columns.mapSize(); icol++) {
                mapRemove(columns.mapKey(icol) + "(" + index + ")");
            }
            if (index == nrow) {
                nrow = index - 1;
            }
        }
    }

    /**
     * Removes every empty row, renumbering the rows that follow each one so that the rows left
     * are numbered from 1 without gaps ({@code astPurgeRows}). A row is empty when no cell in it
     * has an entry; a cell stored with {@link #mapPutU} keeps its row. When the Table has columns,
     * the number of rows becomes the number of rows left.
     *
     * @throws AstException with status {@code AST__INTER} if the Table holds a key that is neither
     *     a parameter nor the key of a cell within the Table, such as one given by {@link
     *     #mapRename}
     */
    public void purgeRows() {
        int[] nval = new int[nrow];
        boolean reset = true;
        for (String key = mapIterate(reset); key != null; key = mapIterate(reset)) {
            reset = false;
            // The value of a global parameter is not in any row.
            if (hasParameter(key)) {
                continue;
            }
            int op = key.indexOf('(');
            Long iold = op < 0 ? null : leadingInt(key, op + 1);
            // C counts a row index below 1 before the start of its array; it is refused here as an
            // illegal key (docs/c-library-bugs.md, "PurgeRows counts a value of row 0").
            if (iold == null || iold > nrow || iold < 1) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "astPurgeRows(" + astClass() + "): Illegal key '" + key + "' found in a " + astClass()
                                + " (internal programming error).");
            }
            nval[(int) (long) iold - 1]++;
        }
        int ncol = getNcolumn();
        int inew = nrow;
        for (int icol = 1; icol <= ncol; icol++) {
            String col = columnName(icol);
            inew = 0;
            int iold = 0;
            for (; iold < nrow; iold++) {
                // A row index that changes renames the cell.
                if (nval[iold] > 0 && iold != inew++) {
                    mapRename(col + "(" + (iold + 1) + ")", col + "(" + inew + ")");
                }
            }
            // When every row is in use, no other column needs renaming.
            if (iold == inew) {
                break;
            }
        }
        nrow = inew;
    }

    // ------------------------------------------------------------------
    // Cell keys
    // ------------------------------------------------------------------

    /** A cell's column name, in upper case, and row index. */
    private static final class Cell {
        final String column;
        final int row;

        Cell(String column, int row) {
            this.column = column;
            this.row = row;
        }
    }

    /** A cell key's name, as given, and row index, before they are checked. */
    private static final class SplitKey {
        final String name;
        final long row;

        SplitKey(String name, long row) {
            this.name = name;
            this.row = row;
        }
    }

    /**
     * {@code s} without its trailing white space and non-printing characters, as C's {@code
     * "%.*s"} with {@code astChrLen} cuts it.
     */
    private static String chrTrim(String s) {
        int n = s.length();
        while (n > 0 && (s.charAt(n - 1) < 0x21 || s.charAt(n - 1) > 0x7e)) {
            n--;
        }
        return s.substring(0, n);
    }

    /** The key of the cell in row {@code irow} of {@code column} (table.c {@code "%.*s(%d)"}). */
    static String cellKey(String column, int irow) {
        return chrTrim(column) + "(" + irow + ")";
    }

    /** {@code s} with its ASCII letters in upper case, as C's {@code astChrCase} makes them. */
    private static String upper(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            b.append(CScan.toUpper(s.charAt(i)));
        }
        return b.toString();
    }

    /**
     * The end of the optionally signed integer that starts at {@code from} after any white space,
     * as {@code %d} reads it, or -1 if there is none; the integer starts at {@code out[0]}.
     */
    private static int intEnd(String s, int from, int[] out) {
        int i = from;
        while (i < s.length() && CScan.isCSpace(s.charAt(i))) {
            i++;
        }
        out[0] = i;
        if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            i++;
        }
        int digits = i;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            i++;
        }
        return i == digits ? -1 : i;
    }

    /**
     * The value of {@code s.substring(from, to)}, an optionally signed integer, or null if a
     * {@code long} cannot hold it. C's {@code %d} overflows silently; an index that does not fit
     * is treated as invalid, as the Rust port treats one that does not fit an {@code i64}.
     */
    private static Long parseIndex(String s, int from, int to) {
        try {
            return Long.parseLong(s.substring(from, to));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The integer {@code sscanf(s + from, "%d")} reads, or null if there is none. */
    private static Long leadingInt(String s, int from) {
        int[] start = new int[1];
        int end = intEnd(s, from, start);
        return end < 0 ? null : parseIndex(s, start[0], end);
    }

    /**
     * The column name and row index of {@code key}, as table.c {@code ParseKey} reads them with
     * {@code "%*[^(]%n(%d) %n"}: a name of at least one character other than {@code (}, then
     * {@code (}, an optionally signed integer after optional white space, {@code )}, and optional
     * white space. The name keeps any spaces before the {@code (}. Null if the key is not such a
     * name.
     */
    private static SplitKey splitCellKey(String key) {
        int open = key.indexOf('(');
        if (open <= 0) {
            return null;
        }
        int[] start = new int[1];
        int end = intEnd(key, open + 1, start);
        if (end < 0 || end >= key.length() || key.charAt(end) != ')') {
            return null;
        }
        for (int j = end + 1; j < key.length(); j++) {
            if (!CScan.isCSpace(key.charAt(j))) {
                return null;
            }
        }
        Long irow = parseIndex(key, start[0], end);
        return irow == null ? null : new SplitKey(key.substring(0, open), irow);
    }

    /**
     * table.c {@code ParseKey}: the column and row of {@code key}, a cell of a column of the Table,
     * or null. With {@code report}, a key that is not such a cell raises {@code AST__BADKEY}
     * naming {@code method}.
     */
    private Cell parseKey(String key, boolean report, String method) {
        SplitKey split = splitCellKey(key);
        String what;
        if (split == null) {
            what = "the cell name is invalid.";
        } else {
            String name = split.name;
            long irow = split.row;
            if (name.getBytes(StandardCharsets.UTF_8).length > MXCOLNAMLEN) {
                what = "column name is too long.";
            } else if (irow < 1) {
                what = "row index " + irow + " is invalid.";
            } else if (irow > Integer.MAX_VALUE) {
                // C reads the index into an int; one beyond its range is treated as invalid.
                what = "the cell name is invalid.";
            } else {
                String colname = upper(name);
                if (columns.mapHasKey(colname)) {
                    return new Cell(colname, (int) irow);
                }
                what = "the table does not contain a column called '" + colname + "'.";
            }
        }
        if (report) {
            throw Ast.err(
                    AstException.AST__BADKEY,
                    method + "(" + astClass() + "): Failed to store a value for cell \"" + key + "\": " + what);
        }
        return null;
    }

    /** The name C's {@code TypeString} gives a column data type, or null if it is not one. */
    private static String typeString(int type) {
        switch (type) {
            case AST__INTTYPE:
                return "int";
            case AST__BYTETYPE:
                return "byte";
            case AST__DOUBLETYPE:
                return "double";
            case AST__STRINGTYPE:
                return "string";
            case AST__OBJECTTYPE:
                return "Object";
            case AST__FLOATTYPE:
                return "float";
            case AST__SINTTYPE:
                return "short int";
            case AST__KINTTYPE:
                return "int64_t";
            case AST__UNDEFTYPE:
                return "undefined";
            default:
                return null;
        }
    }

    /** {@link #typeString}, or "bad type" for a code that is not a data type. */
    private static String typeName(int type) {
        String s = typeString(type);
        return s == null ? "bad type" : s;
    }

    /**
     * The C type table.c's {@code MAKE_MAPPUT0} and {@code MAKE_MAPPUTELEM} macros name, as {@code
     * #Xtype}, in the {@code AST__BADTYP} message of a put of a value of {@code type}; table.c's
     * {@code MAKE_MAPPUT1} names the {@code const} form ({@link #cVectorType}).
     */
    private static String cScalarType(int type) {
        switch (type) {
            case AST__INTTYPE:
                return "int";
            case AST__DOUBLETYPE:
                return "double";
            case AST__FLOATTYPE:
                return "float";
            case AST__STRINGTYPE:
                return "const char *";
            case AST__OBJECTTYPE:
                return "AstObject *";
            case AST__SINTTYPE:
                return "short int";
            case AST__BYTETYPE:
                return "unsigned char";
            case AST__KINTTYPE:
                return "int64_t";
            default:
                throw Ast.err(AstException.AST__INTER, "Table: unexpected data type " + type + " of a put.");
        }
    }

    /** The C type table.c's {@code MAKE_MAPPUT1} macro names, as {@code #Xtype}, for {@code type}. */
    private static String cVectorType(int type) {
        switch (type) {
            case AST__STRINGTYPE:
                return "const char *const";
            case AST__OBJECTTYPE:
                return "AstObject *const";
            default:
                return "const " + cScalarType(type);
        }
    }

    /** Makes row {@code irow} the last if it is beyond the last (C's {@code astSetNrow}). */
    private void extendRows(Cell cell) {
        if (cell != null && cell.row > nrow) {
            nrow = cell.row;
        }
    }

    /**
     * The checks of table.c {@code MapPut0<X>} of a scalar of {@code type} stored under {@code
     * key}: the cell, or null for a parameter.
     */
    private Cell checkPut0(String key, int type, String method) {
        if (hasParameter(key)) {
            return null;
        }
        Cell cell = parseKey(key, true, method);
        int coltype = getColumnType(cell.column);
        if (coltype != type) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    method + "(" + astClass() + "): Failed to store a " + cScalarType(type) + " value for cell \"" + key
                            + "\": column " + cell.column + " holds " + typeName(coltype) + " values.");
        }
        if (getColumnNdim(cell.column) > 0) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    method + "(" + astClass() + "): Failed to store a scalar value for cell \"" + key + "\": column "
                            + cell.column + " holds vector  values.");
        }
        return cell;
    }

    /**
     * The checks of table.c {@code MapPut1<X>} of {@code size} values of {@code type} stored under
     * {@code key}: the cell, or null for a parameter.
     */
    private Cell checkPut1(String key, int type, int size, String method) {
        if (hasParameter(key)) {
            return null;
        }
        Cell cell = parseKey(key, true, method);
        int coltype = getColumnType(cell.column);
        if (coltype != type) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    method + "(" + astClass() + "): Failed to store " + cVectorType(type) + " values for cell \"" + key
                            + "\": column " + cell.column + " holds " + typeName(coltype) + " values.");
        }
        int len = getColumnLength(cell.column);
        if (len != size) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    method + "(" + astClass() + "): Failed to store a vector value for cell \"" + key + "\": column "
                            + cell.column + " needs " + len + " values per cell but " + size + " were supplied.");
        }
        return cell;
    }

    /**
     * The checks of table.c {@code MapPutElem<X>} of element {@code elem} of {@code type} stored
     * under {@code key}: the cell, or null for a parameter.
     */
    private Cell checkPutElem(String key, int type, int elem, String method) {
        if (hasParameter(key)) {
            return null;
        }
        Cell cell = parseKey(key, true, method);
        int coltype = getColumnType(cell.column);
        if (coltype != type) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    method + "(" + astClass() + "): Failed to store a " + cScalarType(type) + " value in cell \"" + key
                            + "\": column " + cell.column + " holds " + typeName(coltype) + " values.");
        }
        int len = getColumnLength(cell.column);
        if (len <= elem) {
            throw Ast.err(
                    AstException.AST__BADTYP,
                    method + "(" + astClass() + "): Failed to store a value for element " + elem
                            + " (zero-based) of cell \"" + key + "\": column " + cell.column + " has only " + len
                            + " values per cell.");
        }
        return cell;
    }

    /**
     * Whether an element stored in cell {@code cell} makes a new vector: the cell has no entry, or
     * one with no value. KeyMap's {@code MapPutElem<X>} then stores the element through {@code
     * astMapPut1<X>}, which for a Table is the Table's own and so checks the column length
     * (keymap.c {@code MapPutElem<X>}).
     */
    private boolean newVector(Cell cell, String key) {
        if (cell == null) {
            return false;
        }
        int type = mapType(key);
        return type == AST__BADTYPE || type == AST__UNDEFTYPE;
    }

    /**
     * Whether a read of {@code key} goes to the KeyMap: a parameter, or a cell within the Table
     * (table.c {@code MapGet0<X>}, which reports a key that is neither only when KeyError is
     * set).
     */
    private boolean gettable(String key, String method) {
        if (hasParameter(key)) {
            return true;
        }
        Cell cell = parseKey(key, getKeyError(), method);
        return cell != null && cell.row <= nrow;
    }

    // ------------------------------------------------------------------
    // KeyMap puts
    // ------------------------------------------------------------------

    @Override
    public void mapPut0D(String key, double value, String comment) {
        extendRows(checkPut0(key, AST__DOUBLETYPE, "astMapPut0D"));
        super.mapPut0D(key, value, comment);
    }

    @Override
    public void mapPut0I(String key, int value, String comment) {
        extendRows(checkPut0(key, AST__INTTYPE, "astMapPut0I"));
        super.mapPut0I(key, value, comment);
    }

    @Override
    public void mapPut0C(String key, String value, String comment) {
        extendRows(checkPut0(key, AST__STRINGTYPE, "astMapPut0C"));
        super.mapPut0C(key, value, comment);
    }

    @Override
    public void mapPut0A(String key, AstObject value, String comment) {
        extendRows(checkPut0(key, AST__OBJECTTYPE, "astMapPut0A"));
        super.mapPut0A(key, value, comment);
    }

    @Override
    public void mapPut0S(String key, short value, String comment) {
        extendRows(checkPut0(key, AST__SINTTYPE, "astMapPut0S"));
        super.mapPut0S(key, value, comment);
    }

    @Override
    public void mapPut0K(String key, long value, String comment) {
        extendRows(checkPut0(key, AST__KINTTYPE, "astMapPut0K"));
        super.mapPut0K(key, value, comment);
    }

    @Override
    public void mapPut0B(String key, int value, String comment) {
        extendRows(checkPut0(key, AST__BYTETYPE, "astMapPut0B"));
        super.mapPut0B(key, value, comment);
    }

    @Override
    public void mapPut0F(String key, float value, String comment) {
        extendRows(checkPut0(key, AST__FLOATTYPE, "astMapPut0F"));
        super.mapPut0F(key, value, comment);
    }

    /**
     * Stores a key with no value, in a cell or a parameter ({@code astMapPutU}); the column's type
     * is not checked.
     *
     * @param key the key
     * @param comment a comment for the entry, or null
     * @throws AstException with status {@code AST__BADKEY} if {@code key} is neither a parameter
     *     nor a cell of a column, or as {@link KeyMap#mapPutU} does
     */
    @Override
    public void mapPutU(String key, String comment) {
        if (!hasParameter(key)) {
            extendRows(parseKey(key, true, "astMapPutU"));
        }
        super.mapPutU(key, comment);
    }

    @Override
    public void mapPut1D(String key, double[] value, String comment) {
        extendRows(checkPut1(key, AST__DOUBLETYPE, value.length, "astMapPut1D"));
        super.mapPut1D(key, value, comment);
    }

    @Override
    public void mapPut1I(String key, int[] value, String comment) {
        extendRows(checkPut1(key, AST__INTTYPE, value.length, "astMapPut1I"));
        super.mapPut1I(key, value, comment);
    }

    @Override
    public void mapPut1C(String key, String[] value, String comment) {
        extendRows(checkPut1(key, AST__STRINGTYPE, value.length, "astMapPut1C"));
        super.mapPut1C(key, value, comment);
    }

    @Override
    public void mapPut1A(String key, AstObject[] value, String comment) {
        extendRows(checkPut1(key, AST__OBJECTTYPE, value.length, "astMapPut1A"));
        super.mapPut1A(key, value, comment);
    }

    @Override
    public void mapPut1S(String key, short[] value, String comment) {
        extendRows(checkPut1(key, AST__SINTTYPE, value.length, "astMapPut1S"));
        super.mapPut1S(key, value, comment);
    }

    @Override
    public void mapPut1K(String key, long[] value, String comment) {
        extendRows(checkPut1(key, AST__KINTTYPE, value.length, "astMapPut1K"));
        super.mapPut1K(key, value, comment);
    }

    @Override
    public void mapPut1B(String key, int[] value, String comment) {
        extendRows(checkPut1(key, AST__BYTETYPE, value.length, "astMapPut1B"));
        super.mapPut1B(key, value, comment);
    }

    @Override
    public void mapPut1F(String key, float[] value, String comment) {
        extendRows(checkPut1(key, AST__FLOATTYPE, value.length, "astMapPut1F"));
        super.mapPut1F(key, value, comment);
    }

    @Override
    public void mapPutElemI(String key, int elem, int value) {
        Cell cell = checkPutElem(key, AST__INTTYPE, elem, "astMapPutElemI");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1I(key, new int[] {value}, null);
        } else {
            super.mapPutElemI(key, elem, value);
        }
    }

    @Override
    public void mapPutElemS(String key, int elem, short value) {
        Cell cell = checkPutElem(key, AST__SINTTYPE, elem, "astMapPutElemS");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1S(key, new short[] {value}, null);
        } else {
            super.mapPutElemS(key, elem, value);
        }
    }

    @Override
    public void mapPutElemK(String key, int elem, long value) {
        Cell cell = checkPutElem(key, AST__KINTTYPE, elem, "astMapPutElemK");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1K(key, new long[] {value}, null);
        } else {
            super.mapPutElemK(key, elem, value);
        }
    }

    @Override
    public void mapPutElemB(String key, int elem, int value) {
        Cell cell = checkPutElem(key, AST__BYTETYPE, elem, "astMapPutElemB");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1B(key, new int[] {value}, null);
        } else {
            super.mapPutElemB(key, elem, value);
        }
    }

    @Override
    public void mapPutElemF(String key, int elem, float value) {
        Cell cell = checkPutElem(key, AST__FLOATTYPE, elem, "astMapPutElemF");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1F(key, new float[] {value}, null);
        } else {
            super.mapPutElemF(key, elem, value);
        }
    }

    @Override
    public void mapPutElemD(String key, int elem, double value) {
        Cell cell = checkPutElem(key, AST__DOUBLETYPE, elem, "astMapPutElemD");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1D(key, new double[] {value}, null);
        } else {
            super.mapPutElemD(key, elem, value);
        }
    }

    @Override
    public void mapPutElemC(String key, int elem, String value) {
        Cell cell = checkPutElem(key, AST__STRINGTYPE, elem, "astMapPutElemC");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1C(key, new String[] {value}, null);
        } else {
            super.mapPutElemC(key, elem, value);
        }
    }

    @Override
    public void mapPutElemA(String key, int elem, AstObject value) {
        Cell cell = checkPutElem(key, AST__OBJECTTYPE, elem, "astMapPutElemA");
        extendRows(cell);
        if (newVector(cell, key)) {
            mapPut1A(key, new AstObject[] {value}, null);
        } else {
            super.mapPutElemA(key, elem, value);
        }
    }

    // ------------------------------------------------------------------
    // KeyMap gets
    // ------------------------------------------------------------------

    @Override
    public Double mapGet0D(String key) {
        return gettable(key, "astMapGet0D") ? super.mapGet0D(key) : null;
    }

    @Override
    public Integer mapGet0I(String key) {
        return gettable(key, "astMapGet0I") ? super.mapGet0I(key) : null;
    }

    @Override
    public String mapGet0C(String key) {
        return gettable(key, "astMapGet0C") ? super.mapGet0C(key) : null;
    }

    @Override
    public AstObject mapGet0A(String key) {
        return gettable(key, "astMapGet0A") ? super.mapGet0A(key) : null;
    }

    @Override
    boolean mapGet0A(String key, AstObject[] out) {
        return gettable(key, "astMapGet0A") && super.mapGet0A(key, out);
    }

    @Override
    public Short mapGet0S(String key) {
        return gettable(key, "astMapGet0S") ? super.mapGet0S(key) : null;
    }

    @Override
    public Long mapGet0K(String key) {
        return gettable(key, "astMapGet0K") ? super.mapGet0K(key) : null;
    }

    @Override
    public Integer mapGet0B(String key) {
        return gettable(key, "astMapGet0B") ? super.mapGet0B(key) : null;
    }

    @Override
    public Float mapGet0F(String key) {
        return gettable(key, "astMapGet0F") ? super.mapGet0F(key) : null;
    }

    @Override
    public double[] mapGet1D(String key) {
        return gettable(key, "astMapGet1D") ? super.mapGet1D(key) : null;
    }

    @Override
    public int[] mapGet1I(String key) {
        return gettable(key, "astMapGet1I") ? super.mapGet1I(key) : null;
    }

    /** The KeyMap's {@code mapGet1C(String, int)} reads through this. */
    @Override
    String[] mapGet1C(String key) {
        return gettable(key, "astMapGet1C") ? super.mapGet1C(key) : null;
    }

    @Override
    public AstObject[] mapGet1A(String key) {
        return gettable(key, "astMapGet1A") ? super.mapGet1A(key) : null;
    }

    @Override
    public short[] mapGet1S(String key) {
        return gettable(key, "astMapGet1S") ? super.mapGet1S(key) : null;
    }

    @Override
    public long[] mapGet1K(String key) {
        return gettable(key, "astMapGet1K") ? super.mapGet1K(key) : null;
    }

    @Override
    public int[] mapGet1B(String key) {
        return gettable(key, "astMapGet1B") ? super.mapGet1B(key) : null;
    }

    @Override
    public float[] mapGet1F(String key) {
        return gettable(key, "astMapGet1F") ? super.mapGet1F(key) : null;
    }

    @Override
    public Integer mapGetElemI(String key, int elem) {
        return gettable(key, "astMapGetElemI") ? super.mapGetElemI(key, elem) : null;
    }

    @Override
    public Short mapGetElemS(String key, int elem) {
        return gettable(key, "astMapGetElemS") ? super.mapGetElemS(key, elem) : null;
    }

    @Override
    public Long mapGetElemK(String key, int elem) {
        return gettable(key, "astMapGetElemK") ? super.mapGetElemK(key, elem) : null;
    }

    @Override
    public Integer mapGetElemB(String key, int elem) {
        return gettable(key, "astMapGetElemB") ? super.mapGetElemB(key, elem) : null;
    }

    @Override
    public Float mapGetElemF(String key, int elem) {
        return gettable(key, "astMapGetElemF") ? super.mapGetElemF(key, elem) : null;
    }

    @Override
    public Double mapGetElemD(String key, int elem) {
        return gettable(key, "astMapGetElemD") ? super.mapGetElemD(key, elem) : null;
    }

    @Override
    public String mapGetElemC(String key, int elem) {
        return gettable(key, "astMapGetElemC") ? super.mapGetElemC(key, elem) : null;
    }

    @Override
    public AstObject mapGetElemA(String key, int elem) {
        return gettable(key, "astMapGetElemA") ? super.mapGetElemA(key, elem) : null;
    }

    @Override
    boolean mapGetElemA(String key, int elem, AstObject[] out) {
        return gettable(key, "astMapGetElemA") && super.mapGetElemA(key, elem, out);
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /** Does nothing: a Table's keys are never case sensitive (table.c {@code SetKeyCase}). */
    @Override
    void setKeyCase(boolean value) {
        // KeyCase cannot be changed.
    }

    /** Does nothing: a Table's keys are never case sensitive (table.c {@code ClearKeyCase}). */
    @Override
    void clearKeyCase() {
        // KeyCase cannot be changed.
    }

    /** Whether {@code attrib} is one of the Table's attributes that is not a column's. */
    private static boolean isTableAttribute(String attrib) {
        return "ncolumn".equals(attrib) || "nrow".equals(attrib) || "nparameter".equals(attrib);
    }

    /**
     * The column named by {@code attrib} if it is {@code prefix(column)}, as table.c {@code
     * GetAttrib} reads it with {@code "<prefix>(%100[^()])%n"}: a column name of 1 to 100
     * characters holding no parentheses, ending the string; null otherwise.
     */
    private static String columnOf(String attrib, String prefix) {
        if (!attrib.startsWith(prefix + "(") || !attrib.endsWith(")")) {
            return null;
        }
        String column = attrib.substring(prefix.length() + 1, attrib.length() - 1);
        if (column.isEmpty()
                || column.indexOf('(') >= 0
                || column.indexOf(')') >= 0
                || column.getBytes(StandardCharsets.UTF_8).length > MXCOLNAMLEN) {
            return null;
        }
        return column;
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "ncolumn":
                return Integer.toString(getNcolumn());
            case "nrow":
                return Integer.toString(getNrow());
            case "nparameter":
                return Integer.toString(getNparameter());
            default:
                break;
        }
        String column = columnOf(attrib, "columnndim");
        if (column != null) {
            return Integer.toString(getColumnNdim(column));
        }
        column = columnOf(attrib, "columnlenc");
        if (column != null) {
            return Integer.toString(getColumnLenC(column));
        }
        column = columnOf(attrib, "columntype");
        if (column != null) {
            return Integer.toString(getColumnType(column));
        }
        column = columnOf(attrib, "columnlength");
        if (column != null) {
            return Integer.toString(getColumnLength(column));
        }
        column = columnOf(attrib, "columnunit");
        if (column != null) {
            return getColumnUnit(column);
        }
        return super.getAttrib(attrib);
    }

    /**
     * table.c {@code SetAttrib}: a setting of Ncolumn, Nparameter or Nrow is refused as read-only.
     * C's patterns for the column attributes cannot match, so a setting of one is an unknown
     * attribute, as the Rust port's {@code c-library-quirks.md} records.
     */
    @Override
    void setAttrib(String attrib, String value) {
        if (isTableAttribute(attrib) && value.indexOf('\n') < 0) {
            throw readOnlySetting(attrib + "=" + value);
        }
        super.setAttrib(attrib, value);
    }

    /**
     * table.c {@code TestAttrib}: Ncolumn, Nparameter and Nrow are never set. C's patterns for the
     * column attributes cannot match, so testing one is an error.
     */
    @Override
    boolean testAttrib(String attrib) {
        return !isTableAttribute(attrib) && super.testAttrib(attrib);
    }

    /**
     * table.c {@code ClearAttrib}: clearing Ncolumn, Nparameter or Nrow is refused as read-only.
     * C's patterns for the column attributes cannot match, so clearing one is an unknown
     * attribute.
     */
    @Override
    void clearAttrib(String attrib) {
        if (isTableAttribute(attrib)) {
            throw Ast.err(
                    AstException.AST__NOWRT,
                    "astClear: Invalid attempt to clear the \"" + attrib + "\" value for a " + astClass()
                            + ".\nThis is a read-only attribute.");
        }
        super.clearAttrib(attrib);
    }
}
