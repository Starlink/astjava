package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Table tests other than the translation of C's {@code testtable.c} ({@link TableCTest}): the Rust
 * port's own tests of {@code table/mod.rs} (its unit test of the cell-key scan and the example of
 * its documentation), and the parts of C's Table that the Rust port has no counterpart for, since
 * a Rust Table holds its KeyMap rather than being one: the attribute names, the KeyMap methods
 * through a KeyMap reference, {@code astEqual} and {@code astCopy}.
 */
class TableTest {

    private static int status(Runnable call) {
        return assertThrows(AstException.class, call::run).getStatus();
    }

    private static String message(Runnable call) {
        return assertThrows(AstException.class, call::run).getMsgText();
    }

    private static Table fredTable() {
        Table t = new Table();
        t.addColumn("Fred", KeyMap.AST__INTTYPE, new int[0], "");
        return t;
    }

    /**
     * Rust {@code table::tests::cell_keys_parse_as_c_scans_them}: the cell keys table.c {@code
     * ParseKey} reads with {@code "%*[^(]%n(%d) %n"}, seen through whether a put to them is taken.
     */
    @Test
    void cellKeysParseAsCScansThem() {
        Table t = fredTable();
        for (String key : new String[] {"Fred(2)", "Fred (2)", "Fred( 3)", "Fred(3) ", "Fred(+4)"}) {
            t.mapPut0I(key, 1, null);
        }
        assertEquals(4, t.getNrow());
        for (String key : new String[] {"Fred(-1)", "Fred( 3 )", "Fred(2x)", "Fred()", "(2)", "Fred(2)(3)", "Fred"}) {
            assertEquals(AstException.AST__BADKEY, status(() -> t.mapPut0I(key, 1, null)), key);
        }
        // A row index beyond the range of an int is refused rather than wrapped.
        assertEquals(AstException.AST__BADKEY, status(() -> t.mapPut0I("Fred(4294967297)", 1, null)));
        assertEquals(4, t.getNrow());
    }

    /** The example of the Rust {@code Table} documentation. */
    @Test
    void documentationExample() {
        Table table = new Table();
        table.addColumn("Flux", KeyMap.AST__DOUBLETYPE, new int[0], "Jy");
        table.addColumn("Pos", KeyMap.AST__DOUBLETYPE, new int[] {2}, "deg");
        table.mapPut0D("FLUX(1)", 1.5, null);
        table.mapPut1D("pos(3)", new double[] {10.0, 20.0}, null);
        assertEquals(2, table.getNcolumn());
        assertEquals(3, table.getNrow());
        assertEquals("POS", table.columnName(2));
        assertEquals("1.5", table.mapGet0C("Flux(1)"));
        assertNull(table.mapGet1D("POS(2)"));
        // A value of the wrong type or the wrong length is refused.
        assertEquals(AstException.AST__BADTYP, status(() -> table.mapPut0I("FLUX(2)", 1, null)));
        assertEquals(AstException.AST__BADTYP, status(() -> table.mapPut1D("POS(2)", new double[] {1.0}, null)));
        table.addParameter("Epoch");
        table.mapPut0C("EPOCH", "J2000", null);
        assertEquals(1, table.getNparameter());
        assertEquals("J2000", table.mapGet0C("Epoch"));
    }

    /**
     * The messages of a put of the wrong type name the C type of the put as table.c's macros do
     * ({@code #Xtype}), and the column's type as {@code TypeString} does; the texts are those the
     * C library at the pin gives for these calls.
     */
    @Test
    void aPutOfTheWrongTypeNamesItsCType() {
        Table t = new Table();
        t.addColumn("I", KeyMap.AST__INTTYPE, new int[0], "");
        assertEquals(
                "astMapPut0B(Table): Failed to store a unsigned char value for cell \"I(1)\": column I holds"
                        + " int values.",
                message(() -> t.mapPut0B("I(1)", 3, null)));
        assertEquals(
                "astMapPut1C(Table): Failed to store const char *const values for cell \"I(1)\": column I"
                        + " holds int values.",
                message(() -> t.mapPut1C("I(1)", new String[] {"a"}, null)));
        assertEquals(
                "astMapPutElemC(Table): Failed to store a const char * value in cell \"I(1)\": column I holds"
                        + " int values.",
                message(() -> t.mapPutElemC("I(1)", 0, "a")));
        assertEquals(
                "astMapPut1B(Table): Failed to store const unsigned char values for cell \"I(1)\": column I"
                        + " holds int values.",
                message(() -> t.mapPut1B("I(1)", new int[] {1}, null)));
    }

    /**
     * {@code mapPut1A} on a Table checks the cell as the other {@code mapPut1<X>} methods do; C's
     * public {@code astMapPut1A} skips the check (docs/c-library-bugs.md).
     */
    @Test
    void aVectorOfObjectsIsCheckedAsACell() {
        Table t = fredTable();
        AstObject[] objs = {new UnitMap(1), new UnitMap(1), new UnitMap(1)};
        assertEquals(
                "astMapPut1A(Table): Failed to store AstObject *const values for cell \"Fred(2)\": column FRED"
                        + " holds int values.",
                message(() -> t.mapPut1A("Fred(2)", objs, null)));
        assertEquals(0, t.getNrow());
        assertFalse(t.mapHasKey("Fred(2)"));
    }

    /**
     * The Object getters check the key as the other getters do; C's public astMapGet0A, astMapGet1A and
     * astMapGetElemA do not (docs/c-library-bugs/table_get_a_bypass.c, whose astMapGet0I lines give C's checks).
     */
    @Test
    void theObjectGettersCheckTheKey() {
        Table t = new Table();
        t.set("KeyError=1");
        t.addColumn("Obj", KeyMap.AST__OBJECTTYPE, new int[0], " ");
        t.mapPut0A("Obj(1)", new UnitMap(1), null);
        AstException e = assertThrows(AstException.class, () -> t.mapGet0A("Nocol(1)"));
        assertEquals(AstException.AST__BADKEY, e.getStatus());
        assertEquals(
                "astMapGet0A(Table): Failed to store a value for cell \"Nocol(1)\": the table does not contain a"
                        + " column called 'NOCOL'.",
                e.getMsgText());
        e = assertThrows(AstException.class, () -> t.mapGet1A("Obj"));
        assertEquals(AstException.AST__BADKEY, e.getStatus());
        assertEquals(
                "astMapGet1A(Table): Failed to store a value for cell \"Obj\": the cell name is invalid.",
                e.getMsgText());
        assertNull(t.mapGetElemA("Obj(5)", 0));
    }

    /** A shape whose number of elements an {@code int} cannot hold is refused; C's product wraps. */
    @Test
    void aColumnTooLargeToCountIsRefused() {
        Table t = new Table();
        AstException e = assertThrows(
                AstException.class, () -> t.addColumn("BIG", KeyMap.AST__BYTETYPE, new int[] {65536, 65536}, ""));
        assertEquals(AstException.AST__DIMIN, e.getStatus(), e.getMsgText());
        assertEquals(0, t.getNcolumn());
        t.addColumn("MOST", KeyMap.AST__BYTETYPE, new int[] {Integer.MAX_VALUE, 1}, "");
        assertEquals(Integer.MAX_VALUE, t.getColumnLength("MOST"));
    }

    /** A null unit is blank; C's AddColumn crashes on a NULL unit. */
    @Test
    void aNullUnitIsBlank() {
        Table t = new Table();
        t.addColumn("U", KeyMap.AST__INTTYPE, null, null);
        assertEquals("", t.getColumnUnit("U"));
        // The same column with a blank unit is the same column.
        t.addColumn("U", KeyMap.AST__INTTYPE, new int[0], "");
        assertEquals(1, t.getNcolumn());
    }

    /** A Table used through a KeyMap reference makes the checks of a Table, as C's vtab does. */
    @Test
    void theKeyMapMethodsOfATableCheckCells() {
        Table t = fredTable();
        KeyMap km = t;
        assertEquals(AstException.AST__BADKEY, status(() -> km.mapPut0I("Tom(1)", 1, null)));
        assertEquals(AstException.AST__BADTYP, status(() -> km.mapPut0D("Fred(1)", 1.0, null)));
        km.mapPut0I("Fred(2)", 7, null);
        assertEquals(2, t.getNrow());
        assertEquals(7, km.mapGet0I("FRED(2)"));
        assertNull(km.mapGet0I("Tom(1)"));
        // mapGet1C with a length reads through the Table's check too.
        assertNull(km.mapGet1C("Fred(3)", 10));
        assertArrayEquals(new String[] {"7"}, km.mapGet1C("Fred(2)", 10));
    }

    /** An element put in an empty cell makes a vector of one element, refused for longer cells. */
    @Test
    void anElementOfAnEmptyCellIsAVectorOfOne() {
        Table t = new Table();
        t.addColumn("A", KeyMap.AST__INTTYPE, new int[] {2}, "");
        t.addColumn("B", KeyMap.AST__INTTYPE, new int[0], "");
        assertEquals(AstException.AST__BADTYP, status(() -> t.mapPutElemI("A(1)", 0, 5)));
        // As in C, the row count is raised before the put of the vector is refused.
        assertEquals(1, t.getNrow());
        t.mapPutElemI("B(1)", 0, 5);
        assertArrayEquals(new int[] {5}, t.mapGet1I("B(1)"));
        t.mapPut1I("A(2)", new int[] {1, 2}, null);
        t.mapPutElemI("A(2)", 1, 9);
        assertArrayEquals(new int[] {1, 9}, t.mapGet1I("A(2)"));
    }

    /**
     * The quirks of table.c's attribute handling the Rust port records ({@code c-library-quirks.md},
     * "Table's read-only column attributes are not recognized"): Nrow, Ncolumn and Nparameter are
     * read-only, but the column attributes are unknown to set, clear and test.
     */
    @Test
    void readOnlyAttributes() {
        Table t = fredTable();
        assertEquals(AstException.AST__NOWRT, status(() -> t.set("Nrow=3")));
        assertEquals(AstException.AST__NOWRT, status(() -> t.set("Ncolumn=3")));
        assertEquals(AstException.AST__NOWRT, status(() -> t.clear("Nparameter")));
        assertFalse(t.test("Nrow"));
        assertEquals(AstException.AST__BADAT, status(() -> t.set("ColumnType(Fred)=2")));
        assertEquals(AstException.AST__BADAT, status(() -> t.clear("ColumnUnit(Fred)")));
        assertEquals(AstException.AST__BADAT, status(() -> t.test("ColumnLength(Fred)")));
        assertEquals(1, t.getI("ColumnLength(fred)"));
        assertEquals(0, t.getI("ColumnNdim(FRED)"));
        assertEquals(AstException.AST__BADAT, status(() -> t.getC("ColumnType()")));
    }

    /** KeyCase is always 0, and setting or clearing it does nothing (table.c {@code SetKeyCase}). */
    @Test
    void keyCaseCannotBeChanged() {
        Table t = fredTable();
        t.set("KeyCase=1");
        assertEquals(0, t.getI("KeyCase"));
        t.clear("KeyCase");
        assertEquals(0, t.getI("KeyCase"));
        assertTrue(t.test("KeyCase"));
    }

    /**
     * Rust's {@code c-library-quirks.md}, "Table's Equal compares only class names": two Tables are
     * equal whatever they hold, and a Table is not equal to a KeyMap.
     */
    @Test
    void equalComparesOnlyClasses() {
        Table a = fredTable();
        a.mapPut0I("Fred(1)", 1, null);
        Table b = new Table();
        b.addParameter("P");
        assertTrue(a.astEqual(b));
        assertFalse(a.astEqual(new KeyMap()));
    }

    /** A copy holds copies of the definitions, as C's {@code astCopy} of the column KeyMaps. */
    @Test
    void aCopyIsIndependent() {
        Table a = fredTable();
        a.mapPut0I("Fred(1)", 1, null);
        Table b = (Table) a.copy();
        b.addColumn("Tom", KeyMap.AST__INTTYPE, new int[0], "");
        b.addParameter("P");
        b.mapPut0I("Fred(2)", 2, null);
        assertEquals(1, a.getNcolumn());
        assertEquals(0, a.getNparameter());
        assertEquals(1, a.getNrow());
        assertEquals(2, b.getNrow());
        assertEquals(1, b.getColumnLength("Fred"));
        assertNull(a.columnDef("Fred").mapGet0I(Table.LENGTH));
    }

    /**
     * A key renamed to row 0 is refused by a purge, where C counts it before the start of its
     * array ({@code docs/c-library-bugs.md}, "PurgeRows counts a value of row 0").
     */
    @Test
    void aPurgeRefusesARowBelowTheFirst() {
        Table t = fredTable();
        t.mapPut0I("Fred(1)", 1, null);
        t.mapPut0I("Fred(2)", 2, null);
        t.mapRename("Fred(1)", "Fred(0)");
        assertEquals(AstException.AST__INTER, status(t::purgeRows));
        assertEquals(2, t.getNrow());
    }

    /** A Table read from its dump is a Table, with the checks of one. */
    @Test
    void aTableReadBackChecksCells() {
        Table a = fredTable();
        a.mapPut0I("Fred(1)", 1, null);
        Table b = assertInstanceOf(Table.class, ChannelText.read(ChannelText.dump(a)));
        assertEquals(AstException.AST__BADTYP, status(() -> b.mapPut0D("Fred(2)", 1.0, null)));
        assertEquals(AstException.AST__BADKEY, status(() -> b.mapPut0I("Tom(2)", 1, null)));
        assertEquals(0, b.getI("KeyCase"));
    }
}
