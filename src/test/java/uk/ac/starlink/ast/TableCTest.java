package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testtable.c} (and Rust {@code tests/test_table.rs::testtable}),
 * check for check; each assertion names the C check and its line.
 *
 * <p>C's {@code checkDump} writes the Table with {@code astToString} and reads it back; here a
 * Channel writes and reads it, as the Rust test does. Each C error test expects only that the call
 * fails; the status is checked here too, the one C's {@code table.c} reports there. C's byte API
 * takes {@code unsigned char}; Java's byte methods take and give an {@code int} from 0 to 255.
 */
class TableCTest {

    /** C's {@code checkDump}: the Table read back from its dump has the same rows and entries. */
    static void checkDump(Table table) {
        AstObject read = ChannelText.read(ChannelText.dump(table));
        // testtable.c:76
        Table result = assertInstanceOf(Table.class, read, "Object read from string is not a Table");
        // testtable.c:83-87
        assertEquals(table.getI("NRow"), result.getI("NRow"), "checkDump 0");
        // testtable.c:89-92
        int size = result.mapSize();
        assertEquals(table.mapSize(), size, "checkDump 1");
        for (int i = 1; i <= size; i++) {
            String key = result.mapKey(i - 1);
            int type = result.mapType(key);
            // testtable.c:97-100
            assertEquals(table.mapType(key), type, "checkDump 4");
            if (type == KeyMap.AST__OBJECTTYPE) {
                AstObject[] obj1 = new AstObject[1];
                AstObject[] obj2 = new AstObject[1];
                // testtable.c:104-111
                assertTrue(result.mapGet0A(key, obj1), "checkDump 5");
                assertTrue(table.mapGet0A(key, obj2), "checkDump 6");
                if (obj1[0] != null && obj2[0] != null) {
                    assertEquals(obj2[0].getC("class"), obj1[0].getC("class"), "checkDump 7");
                }
            } else {
                // testtable.c:116-122
                String txt1 = result.mapGet0C(key);
                String txt2 = table.mapGet0C(key);
                assertNotNull(txt1, "checkDump 8");
                assertNotNull(txt2, "checkDump 9");
                assertEquals(txt2, txt1, "checkDump 10");
            }
        }
    }

    /** C's {@code checkpurge}: {@code astPurgeRows} with a parameter value set. */
    static void checkPurge() {
        Table table = new Table(" ");
        table.addColumn("Fred", KeyMap.AST__INTTYPE, new int[0], " ");
        table.addColumn("Tom", KeyMap.AST__INTTYPE, new int[0], " ");
        table.mapPut0I("Fred(2)", 123, " ");
        table.mapPut0I("Fred(4)", 456, " ");
        table.mapPut0I("Tom(1)", -123, " ");
        table.mapPut0I("Tom(2)", -456, " ");
        table.mapPut0I("Tom(6)", 0, " ");
        // A parameter value is in no row, and must not stop the purge.
        table.addParameter("Colour");
        table.mapPut0C("Colour", "Red", " ");
        // testtable.c:156-157
        assertEquals(6, table.getI("NRow"), "purge-1");
        table.mapRemove("Tom(6)");
        // testtable.c:160-161
        assertEquals(6, table.getI("NRow"), "purge-2");
        // testtable.c:163-166 (purge-13: no error)
        table.purgeRows();
        // testtable.c:168-171
        assertEquals(3, table.getI("NRow"), "purge-3");
        // testtable.c:173-176
        assertEquals(-123, table.mapGet0I("Tom(1)"), "purge-4, purge-5");
        // testtable.c:179-182
        assertEquals(-456, table.mapGet0I("Tom(2)"), "purge-6, purge-7");
        // testtable.c:185-186
        assertNull(table.mapGet0I("Fred(1)"), "purge-8");
        // testtable.c:188-191
        assertEquals(123, table.mapGet0I("Fred(2)"), "purge-9, purge-10");
        // testtable.c:194-197
        assertEquals(456, table.mapGet0I("Fred(3)"), "purge-11, purge-12");
        // testtable.c:200-204
        assertEquals("Red", table.mapGet0C("Colour"), "purge-14");
    }

    private static void assertStatus(int status, Runnable call, String check) {
        AstException e = assertThrows(AstException.class, call::run, check);
        assertEquals(status, e.getStatus(), check + ": " + e.getMessage());
    }

    @Test
    @SuppressWarnings("checkstyle:MethodLength")
    void testtable() {
        Table table = new Table(" ");

        // testtable.c:237-249: no column called Fred yet.
        assertStatus(AstException.AST__BADKEY, () -> table.mapPut0I("Fred", 123, "com 1"), "Table error 1");
        assertStatus(AstException.AST__BADKEY, () -> table.mapPut0I("Fred(2)", 123, "com 1"), "Table error 2");

        table.addColumn("Fred", KeyMap.AST__FLOATTYPE, new int[] {5, 2}, " ");
        // testtable.c:256-274
        assertEquals(1, table.getI("NColumn"), "Table error 2b");
        assertEquals("FRED", table.columnName(1), "Table error 2c");
        assertEquals(KeyMap.AST__FLOATTYPE, table.getI("ColumnType(Fred)"), "Table error 2d");
        assertArrayEquals(new int[] {5, 2}, table.columnShape("Fred"), "Table error 2e-2g");
        assertEquals(" ", table.getC("ColumnUnit(Fred)"), "Table error 2h");

        // testtable.c:277-290: the wrong type, and a scalar for a column of arrays.
        assertStatus(AstException.AST__BADTYP, () -> table.mapPut0I("Fred(2)", 123, "com 1"), "Table error 3");
        assertStatus(AstException.AST__BADTYP, () -> table.mapPut0F("Fred(2)", 123.0f, "com 1"), "Table error 4");

        // testtable.c:293-298: a column of the same name with a different shape and unit.
        assertStatus(
                AstException.AST__OLDCOL,
                () -> table.addColumn("Fred", KeyMap.AST__FLOATTYPE, new int[0], "pW"),
                "Table error 5");

        table.removeColumn("Fred");
        // testtable.c:302-303
        assertEquals(0, table.getI("NColumn"), "Table error 5b");

        table.addColumn("Fred", KeyMap.AST__FLOATTYPE, new int[0], "pW");
        table.mapPut0F("Fred(1)", -123.0f, "com 1");
        table.mapPut0F("Fred(2)", 123.0f, "com 2");
        // testtable.c:311-318
        assertEquals(123.0f, table.mapGet0F("Fred(2)"), "Table error 6, 7");
        assertEquals("pW", table.getC("ColumnUnit(Fred)"), "Table error 7b");

        // testtable.c:322-328: a Table cannot be stored in itself.
        table.addColumn("Dick", KeyMap.AST__OBJECTTYPE, new int[0], "W/m**2");
        assertStatus(AstException.AST__KYCIR, () -> table.mapPut0A("Dick(1)", table, "com 1"), "Table error 8");

        // testtable.c:330-337
        assertEquals(2, table.getI("NColumn"), "Table error 8b");
        assertEquals("FRED", table.columnName(1), "Table error 8c");
        assertEquals("DICK", table.columnName(2), "Table error 8d");

        table.removeColumn("Dick");
        // testtable.c:341-346
        assertEquals(2, table.getI("NRow"), "Table error 9");
        assertNull(table.mapGet0F("Fred(3)"), "Table error 10");
        // testtable.c:349-360
        assertEquals(123, table.mapGet0I("Fred(2)"), "Table error 11, 12");
        String cval = table.mapGet0C("Fred(2)");
        assertEquals("123", cval, "Table error 13, 15");
        assertEquals(3, cval.length(), "Table error 14");

        // testtable.c:364-373
        table.removeRow(3);
        assertEquals(2, table.getI("NRow"), "Table error 16");
        table.removeRow(2);
        assertEquals(1, table.getI("NRow"), "Table error 17");
        assertNull(table.mapGet0F("Fred(2)"), "Table error 18");

        // testtable.c:376-390: parameters.
        table.addParameter("COLOUR");
        assertTrue(table.hasParameter("COLOUR"), "Table error 18_1");
        table.mapPut0C("COLOUR", "Red", " ");
        cval = table.mapGet0C("COLOUR");
        assertEquals("Red", cval, "Table error 18_3, 18_5");
        assertEquals(3, cval.length(), "Table error 18_4");
        table.removeParameter("COLOUR");
        assertFalse(table.hasParameter("COLOUR"), "Table error 18_2");

        // testtable.c:393
        checkDump(table);

        // testtable.c:396-403
        Table table2 = (Table) table.copy();
        cval = table2.mapGet0C("Fred(1)");
        assertEquals("-123", cval, "Table error 19, 21");
        assertEquals(4, cval.length(), "Table error 20");

        // testtable.c:406-427: a column of 2 x 2 strings.
        table.addColumn("Dick", KeyMap.AST__STRINGTYPE, new int[] {2, 2}, " ");
        table.mapPut1C("Dick(4)", new String[] {"One", "two", "three", "FouR"}, "jjjj");
        String[] text = table.mapGet1C("Dick(4)", 10);
        assertNotNull(text, "Table error 27");
        assertArrayEquals(new String[] {"One", "two", "three", "FouR"}, text, "Table error 22-26");

        // testtable.c:430-438: element 3 (zero-based).
        table.mapPutElemC("Dick(4)", 3, "OHOHOHOH");
        assertEquals("OHOHOHOH", table.mapGetElemC("Dick(4)", 3), "Table error 28, 29");

        // testtable.c:445-446
        assertEquals(8, table.getI("ColumnLenC(Dick)"), "Table error 29b");

        // testtable.c:449-462: a column of 1 x 2 bytes.
        table.addColumn("HeHe", KeyMap.AST__BYTETYPE, new int[] {1, 2}, " ");
        table.mapPut1B("HeHe(2)", new int[] {127, 255}, "jjjj");
        assertArrayEquals(new int[] {127, 255}, table.mapGet1B("HeHe(2)"), "Table error 30-33");

        // testtable.c:465-474: a scalar byte column; -10 is stored as 246.
        table.addColumn("GoGo", KeyMap.AST__BYTETYPE, new int[0], " ");
        table.mapPut0B("GoGo(2)", -10, " ");
        Integer bval = table.mapGet0B("GoGo(2)");
        assertNotNull(bval, "Table error 34");
        assertEquals(-10, (byte) (int) bval, "Table error 33");

        // testtable.c:477
        checkPurge();

        // testtable.c:480-487
        assertTrue(table.hasColumn("GoGo"), "Table error 35");
        assertFalse(table.hasColumn("dodo"), "Table error 36");
        table.removeColumn("GoGo");
        assertFalse(table.hasColumn("GoGo"), "Table error 37");

        // testtable.c:490-502: a column of 2 int64_t values.
        table.addColumn("FredK", KeyMap.AST__KINTTYPE, new int[] {2}, " ");
        table.mapPut1K("FredK(1)", new long[] {1, -1}, " ");
        assertArrayEquals(new long[] {1, -1}, table.mapGet1K("FredK(1)"), "Table error 38-41");
    }
}
