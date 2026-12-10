package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testfitstable.c} (and Rust {@code
 * tests/test_fitstable.rs::testfitstable}), check for check; each assertion names the C check.
 *
 * <p>C passes column data as untyped memory sized in bytes; here it is an array of the column's own
 * type, and C's {@code astColumnSize} is still checked, as the number of bytes C needs. C's byte
 * API takes {@code unsigned char}; Java's KeyMap byte methods take and give an {@code int} from 0
 * to 255, and the column data methods a {@code byte[]} holding the same bits. C asks {@code
 * astGetColumnData} for NaN with the sentinel {@code AST__NANF}; here {@code Float.NaN} is given
 * (docs/rust-c-differences.md, "The null values given to astGetColumnData").
 */
class FitsTableCTest {

    /** The header of the FitsTable once its columns are added (testfitstable.c header1). */
    private static final String[] HEADER1 = {
        "XTENSION= 'BINTABLE'",
        "BITPIX  =                    8",
        "NAXIS   =                    2",
        "NAXIS1  =                   14",
        "NAXIS2  =                    0",
        "PCOUNT  =                    0",
        "GCOUNT  =                    1",
        "TFIELDS =                    3",
        "TFORM1  = '6B      '",
        "TTYPE1  = 'BYTECOL '",
        "TUNIT1  = 'ADU     '",
        "TDIM1   = '(2,3)   '",
        "TFORM2  = '1K      '",
        "TTYPE2  = 'KINTCOL '",
        "TUNIT2  = 'm       '",
        "TFORM3  = '0A      '",
        "TTYPE3  = 'STRINGCOL'",
        "TDIM3   = '(0,3)   '",
    };

    /**
     * The header of the FitsTable once its rows are filled (testfitstable.c header2). Cards 4, 18
     * and 20 depend on the length of the longest string, and are checked separately.
     */
    private static final String[] HEADER2 = {
        "XTENSION= 'BINTABLE'",
        "BITPIX  =                    8",
        "NAXIS   =                    2",
        "NAXIS1  =                   44",
        "NAXIS2  =                    3",
        "PCOUNT  =                    0",
        "GCOUNT  =                    1",
        "TFIELDS =                    3",
        "TFORM1  = '6B      '",
        "TTYPE1  = 'BYTECOL '",
        "TUNIT1  = 'ADU     '",
        "TNULL1  =                  254",
        "TDIM1   = '(2,3)   '",
        "TFORM2  = '1K      '",
        "TTYPE2  = 'KINTCOL '",
        "TUNIT2  = 'm       '",
        "TNULL2  =  9223372036854775807",
        "TFORM3  = '30A     '",
        "TTYPE3  = 'STRINGCOL'",
        "TDIM3   = '(10,3)  '",
    };

    /** Every card of {@code header}, from the first. */
    static List<String> headerCards(FitsChan header) {
        header.clear("Card");
        List<String> cards = new ArrayList<>();
        for (String card = header.findFits("%f", true); card != null; card = header.findFits("%f", true)) {
            cards.add(card);
        }
        return cards;
    }

    /** A FitsChan holding {@code cards}. */
    static FitsChan headerOf(String... cards) {
        FitsChan fc = new FitsChan();
        for (String card : cards) {
            fc.putFits(card, false);
        }
        return fc;
    }

    @Test
    @SuppressWarnings("checkstyle:MethodLength")
    void testfitstable() {
        // An empty FitsTable has the default header.
        FitsTable table = new FitsTable(null, " ");
        FitsChan header = table.getTableHeader();
        assertEquals(8, header.getNcard(), "error 1");
        assertEquals(2, header.getFitsI("NAXIS").intValue(), "error 2-3");
        assertEquals(0, header.getFitsI("NAXIS1").intValue(), "error 4-5");
        assertEquals(0, header.getFitsI("NAXIS2").intValue(), "error 6-7");

        // A FitsTable cannot hold Objects; C's test checks only that an error is raised.
        AstException e8 = assertThrows(
                AstException.class, () -> table.addColumn("JUNK", KeyMap.AST__OBJECTTYPE, new int[0], "m"), "error 8");
        assertEquals(AstException.AST__NAXIN, e8.getStatus(), "error 8");

        table.addColumn("BYTECOL", KeyMap.AST__BYTETYPE, new int[] {2, 3}, "ADU");
        table.addColumn("KINTCOL", KeyMap.AST__KINTTYPE, new int[0], "m");
        table.addColumn("STRINGCOL", KeyMap.AST__STRINGTYPE, new int[] {3}, " ");

        header = table.getTableHeader();
        List<String> cards = headerCards(header);
        assertEquals(HEADER1.length, cards.size(), "error 9/11");
        for (int i = 0; i < cards.size(); i++) {
            assertTrue(cards.get(i).startsWith(HEADER1[i]), "error 10: " + cards.get(i) + " is not " + HEADER1[i]);
        }

        // A FitsTable created from that header has the same columns.
        FitsTable table2 = new FitsTable(header, " ");
        assertEquals(3, table2.getI("Ncolumn"), "error 11a");
        assertEquals(6, table2.getI("ColumnLength(bytecol)"), "error 11b");
        assertEquals(2, table2.getI("ColumnNdim(bytecol)"), "error 11c");
        assertEquals(KeyMap.AST__BYTETYPE, table2.getI("ColumnType(bytecol)"), "error 11d");
        assertEquals("ADU", table2.getC("ColumnUnit(bytecol)"), "error 11e");
        assertEquals(1, table2.getI("ColumnLength(kintcol)"), "error 11f");
        assertEquals(0, table2.getI("ColumnNdim(kintcol)"), "error 11g");
        assertEquals(KeyMap.AST__KINTTYPE, table2.getI("ColumnType(kintcol)"), "error 11h");
        assertEquals("m", table2.getC("ColumnUnit(kintcol)"), "error 11i");
        assertEquals(3, table2.getI("ColumnLength(StringCol)"), "error 11j");
        assertEquals(1, table2.getI("ColumnNdim(StringCol)"), "error 11k");
        assertEquals(KeyMap.AST__STRINGTYPE, table2.getI("ColumnType(StringCol)"), "error 11l");

        // Fill the rows.
        table.mapPut1B("BYTECOL(1)", new int[] {0, 1, 128, 127, 129, 255}, " ");
        table.mapPut1B("BYTECOL(2)", new int[] {0, 1, 0, 1, 0, 1}, " ");
        table.mapPut0K("KINTCOL(2)", 10, " ");
        table.mapPut0K("KINTCOL(3)", -10, " ");
        table.mapPut1C("STRINGCOL(1)", new String[] {"hello", " ", "goodbye"}, " ");
        table.mapPut1C("STRINGCOL(3)", new String[] {" ", " ", " "}, " ");
        assertEquals(3, table.getI("Nrow"), "error 12");
        assertEquals(3, table.getI("Ncolumn"), "error 13");

        // The string column survives a copy into the other FitsTable.
        long colsz = table.columnSize("stringcol");
        int strLen = table.getI("ColumnLenC(StringCol)");
        assertEquals(3L * 3 * strLen, colsz);
        String[] strings = table.getColumnDataC("StringCol");
        table2.putColumnData("StringCol", strLen, strings);
        String[] strings2 = table2.getColumnDataC("StringCol");
        assertEquals(strings.length, strings2.length, "error 13d");

        // The byte column, with null values in the missing row.
        assertEquals(18, table.columnSize("bytecol"), "error 13e");
        byte[] bytes = table.getColumnDataB("BYTECOL");
        assertEquals(18, bytes.length, "error 13f");
        long bnull = table.columnNull("BYTECOL", false, 0, true).value();
        byte[] expected = {0, 1, (byte) 128, 127, -127, -1, 0, 1, 0, 1, 0, 1};
        for (int i = 0; i < 12; i++) {
            assertEquals(expected[i], bytes[i], "error checkbytes 1");
        }
        for (int i = 12; i < 18; i++) {
            assertEquals((byte) bnull, bytes[i], "error checkbytes 2");
        }
        table2.putColumnData("byteCol", bytes);
        table2.columnNull("BYTECOL", true, bnull, true);
        assertEquals(18, table2.getColumnDataB("BYTECOL").length, "error 13g");

        // The 64-bit integer column.
        assertEquals(24, table.columnSize("kintcol"), "error 13h");
        long[] kints = table.getColumnDataK("KINTCOL");
        assertEquals(3, kints.length, "error 13i");
        long knull = table.columnNull("KINTCOL", false, 0, true).value();
        assertEquals(knull, kints[0], "error checkints 1");
        assertEquals(10, kints[1], "error checkints 2");
        assertEquals(-10, kints[2], "error checkints 3");
        table2.putColumnData("KINTCol", kints);
        assertEquals(3, table2.getColumnDataK("KINTCOL").length, "error 13j");

        // A float column, with the given null value or NaN for the missing row.
        table.addColumn("REALCOL", KeyMap.AST__FLOATTYPE, new int[0], " ");
        table2.addColumn("REALCOL", KeyMap.AST__FLOATTYPE, new int[0], " ");
        table.mapPut0F("REALCOL(1)", -10.0f, " ");
        table.mapPut0F("REALCOL(3)", 10.0f, " ");
        assertEquals(12, table.columnSize("realcol"), "error 13k");
        float[] reals = table.getColumnDataF("REALCOL", -1.0f);
        assertEquals(3, reals.length, "error 13l");
        assertEquals(-10.0f, reals[0], "error checkreals 1");
        assertEquals(-1.0f, reals[1], "error checkreals 2a");
        assertEquals(10.0f, reals[2], "error checkreals 3");
        table2.putColumnData("realCol", reals);
        table2.mapRemove("REALCOL(2)");
        float[] reals2 = table2.getColumnDataF("REALCOL", Float.NaN);
        assertEquals(3, reals2.length, "error 13m");
        assertEquals(-10.0f, reals2[0], "error checkreals2 1");
        assertTrue(Float.isNaN(reals2[1]), "error checkreals2 2b");
        assertEquals(10.0f, reals2[2], "error checkreals2 3");

        table.removeColumn("REALCOL");
        table.mapRemove("BYTECOL(3)");
        table.mapRemove("KINTCOL(3)");
        table.mapRemove("STRINGCOL(3)");
        assertEquals(3, table.getI("Nrow"), "error 14");
        assertEquals(3, table.getI("Ncolumn"), "error 15");

        // The header now describes the rows and their null values.
        int slen = table.getI("ColumnLenC(StringCol)");
        cards = headerCards(table.getTableHeader());
        assertEquals(HEADER2.length, cards.size(), "error 16/18");
        for (int i = 0; i < cards.size(); i++) {
            String want;
            switch (i + 1) {
                case 4:
                    want = String.format("NAXIS1  = %20d", 6 + 8 + 3 * slen);
                    break;
                case 18:
                    want = "TFORM3  = '" + 3 * slen + "A     '";
                    break;
                case 20:
                    want = "TDIM3   = '(" + slen + ",3)   '";
                    break;
                default:
                    want = HEADER2[i];
                    break;
            }
            assertTrue(cards.get(i).startsWith(want), "error 17: " + cards.get(i) + " is not " + want);
        }

        FitsTable.ColumnNull cn = table.columnNull("BYTECOL", false, 0, true);
        assertEquals(254, cn.value(), "error 19");
        assertFalse(cn.wasSet(), "error 20");
        assertTrue(cn.hasNull(), "error 21");

        table.purgeRows();
        assertEquals(2, table.getI("Nrow"), "error 22");
        assertEquals(3, table.getI("Ncolumn"), "error 23");
        assertNull(table.getTableHeader().getFitsI("TNULL1"), "error 24");

        cn = table.columnNull("BYTECOL", true, 11, true);
        assertEquals(11, cn.value(), "error 25");
        assertFalse(cn.wasSet(), "error 26");
        assertFalse(cn.hasNull(), "error 27");
        cn = table.columnNull("BYTECOL", false, 0, true);
        assertEquals(11, cn.value(), "error 28");
        assertTrue(cn.wasSet(), "error 29");
        assertFalse(cn.hasNull(), "error 30");

        table2 = (FitsTable) table.copy();
        assertEquals(2, table2.getNrow());

        // A null value stored in any element of a cell is found.
        table2 = new FitsTable(null, " ");
        table2.addColumn("SCALAR", KeyMap.AST__INTTYPE, new int[0], " ");
        table2.mapPut0I("SCALAR(1)", 5, " ");
        table2.mapPut0I("SCALAR(2)", 7, " ");
        assertTrue(table2.columnNull("SCALAR", true, 7, true).hasNull(), "error 31");
        table2.addColumn("ARRAY", KeyMap.AST__INTTYPE, new int[] {2, 3}, " ");
        table2.mapPut1I("ARRAY(1)", new int[] {1, 2, 3, 4, 5, 9}, " ");
        table2.mapPut1I("ARRAY(2)", new int[] {1, 2, 3, 4, 5, 9}, " ");
        assertTrue(table2.columnNull("ARRAY", true, 9, true).hasNull(), "error 32");

        // The default null value avoids the values in cells that follow an empty cell.
        table2 = new FitsTable(null, " ");
        table2.addColumn("GAP", KeyMap.AST__BYTETYPE, new int[] {2}, " ");
        table2.mapPut1B("GAP(2)", new int[] {0, 255}, " ");
        cn = table2.columnNull("GAP", false, 0, true);
        assertEquals(254, cn.value(), "error 32a");
        assertTrue(cn.hasNull(), "error 32b");

        // When every value allowed by the column type is in use, the default null value is zero if
        // there are no empty cells, and an error otherwise.
        int[] allbytes = new int[256];
        for (int i = 0; i < 256; i++) {
            allbytes[i] = i;
        }
        FitsTable all = new FitsTable(null, " ");
        all.addColumn("ALL", KeyMap.AST__BYTETYPE, new int[] {256}, " ");
        all.mapPut1B("ALL(1)", allbytes, " ");
        cn = all.columnNull("ALL", false, 0, true);
        assertEquals(0, cn.value(), "error 33");
        assertFalse(cn.hasNull(), "error 34");
        all.mapPut1B("ALL(3)", allbytes, " ");
        AstException e35 = assertThrows(AstException.class, () -> all.columnNull("ALL", false, 0, true), "error 35");
        assertEquals(AstException.AST__BADNULL, e35.getStatus(), "error 35");

        // Column definitions read from a FITS header: a unit scale is accepted, a string column with
        // no TDIM holds scalar strings, and TDIM may omit the parentheses.
        FitsChan h36 = headerOf(
                "XTENSION= 'BINTABLE'",
                "TFIELDS =                    3",
                "TFORM1  = '1J      '",
                "TTYPE1  = 'SCALED  '",
                "TSCAL1  =                  1.0",
                "TFORM2  = '10A     '",
                "TTYPE2  = 'NAME    '",
                "TFORM3  = '6J      '",
                "TTYPE3  = 'ARRAY   '",
                "TDIM3   = '2,3     '");
        // error 36: the FitsTable is made without error.
        table2 = new FitsTable(h36, " ");
        assertEquals(0, table2.getI("ColumnNdim(NAME)"), "error 37");
        assertEquals(KeyMap.AST__STRINGTYPE, table2.getI("ColumnType(NAME)"), "error 38");
        assertEquals(2, table2.getI("ColumnNdim(ARRAY)"), "error 39");
        assertEquals(6, table2.getI("ColumnLength(ARRAY)"), "error 40");

        // A non-zero offset is rejected.
        h36.setFits("TZERO1", 5.0, null, false);
        AstException e41 = assertThrows(AstException.class, () -> new FitsTable(h36, " "), "error 41");
        assertEquals(AstException.AST__BDFTS, e41.getStatus(), "error 41");

        // A missing TFORM keyword is reported.
        FitsChan h42 = headerOf("XTENSION= 'BINTABLE'", "TFIELDS =                    1", "TTYPE1  = 'NOFORM  '");
        AstException e42 = assertThrows(AstException.class, () -> new FitsTable(h42, " "), "error 42");
        assertEquals(AstException.AST__NOFTS, e42.getStatus(), "error 42");
    }
}
