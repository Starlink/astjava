package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * FitsTable checks beyond C's {@code testfitstable.c}: Rust's {@code
 * tdim_dimensions_too_large_to_multiply_do_not_match_tform} ({@code tests/test_fitstable.rs}), and
 * the column data arrays a Java caller such as a reader of FITS files with nom-tam-fits gives and
 * takes: their types and sizes, unsigned bytes and arrays in Fortran order.
 */
class FitsTableTest {

    /** TDIM dimensions whose product overflows give the error for a TDIM that does not match TFORM. */
    @Test
    void tdimDimensionsTooLargeToMultiplyDoNotMatchTform() {
        FitsChan header = FitsTableCTest.headerOf(
                "XTENSION= 'BINTABLE'",
                "TFIELDS =                    1",
                "TFORM1  = '6D      '",
                "TTYPE1  = 'HUGE    '",
                "TDIM1   = '(2000000000,2000000000,2000000000)'");
        AstException e = assertThrows(AstException.class, () -> new FitsTable(header));
        assertEquals(AstException.AST__BDFTS, e.getStatus(), e.getMsgText());
        assertTrue(e.getMsgText().contains("inconsistent"), e.getMsgText());
    }

    /**
     * Dimensions that each fit in an {@code int} but whose product, matching TFORM, does not are
     * refused, naming TDIM.
     */
    @Test
    void aProductOfDimensionsBeyondTheIntRangeIsRefused() {
        FitsChan header = FitsTableCTest.headerOf(
                "XTENSION= 'BINTABLE'",
                "TFIELDS =                    1",
                "TFORM1  = '4294967296D'",
                "TTYPE1  = 'HUGE    '",
                "TDIM1   = '(65536,65536)'");
        AstException e = assertThrows(AstException.class, () -> new FitsTable(header));
        assertEquals(AstException.AST__BDFTS, e.getStatus(), e.getMsgText());
        assertEquals(
                "astFitsTable: Keyword 'TDIM1' in supplied FITS binary table header has unsupported value"
                        + " '(65536,65536)'.",
                e.getMsgText());
    }

    /** A dimension an {@code int} cannot hold, though it matches TFORM, is refused. */
    @Test
    void aDimensionBeyondTheIntRangeIsRefused() {
        FitsChan header = FitsTableCTest.headerOf(
                "XTENSION= 'BINTABLE'",
                "TFIELDS =                    1",
                "TFORM1  = '3000000000D'",
                "TTYPE1  = 'HUGE    '");
        AstException e = assertThrows(AstException.class, () -> new FitsTable(header));
        assertEquals(AstException.AST__BDFTS, e.getStatus(), e.getMsgText());
        assertEquals(
                "astFitsTable: Keyword 'TFORM1' in supplied FITS binary table header has unsupported value"
                        + " '3000000000D'.",
                e.getMsgText());
    }

    @Test
    void aColumnArrayOfTheWrongTypeIsRefused() {
        FitsTable t = new FitsTable();
        t.addColumn("C", KeyMap.AST__DOUBLETYPE, new int[0], "");
        AstException e = assertThrows(AstException.class, () -> t.putColumnData("C", new float[] {1f}));
        assertEquals(AstException.AST__BADTYP, e.getStatus());
        assertEquals(0, t.getNrow());
        AstException e2 = assertThrows(AstException.class, () -> t.putColumnData("C", 1, new String[] {"a"}));
        assertEquals(AstException.AST__BADTYP, e2.getStatus());
        AstException e3 = assertThrows(AstException.class, () -> t.getColumnDataF("C", 0f));
        assertEquals(AstException.AST__BADTYP, e3.getStatus());
        assertEquals(0, t.getNrow());
    }

    @Test
    void aColumnArrayOfPartCellsIsRefusedWithBothSizes() {
        FitsTable t = new FitsTable();
        t.addColumn("C", KeyMap.AST__DOUBLETYPE, new int[] {3}, "");
        AstException e = assertThrows(AstException.class, () -> t.putColumnData("C", new double[4]));
        assertEquals(AstException.AST__BADSIZ, e.getStatus());
        // C's fitstable.c PutColumnData message, with 4 doubles of 8 bytes and cells of 3 of them.
        assertEquals(
                "astPutColumnData(FitsTable): The supplied array size (32 bytes) is not an exact multiple"
                        + " of the size of one column value (24 bytes).",
                e.getMsgText());
        assertEquals(0, t.getNrow());
    }

    @Test
    void stringsOfLengthZeroAreRefused() {
        FitsTable t = new FitsTable();
        t.addColumn("S", KeyMap.AST__STRINGTYPE, new int[0], "");
        t.putColumnData("S", 3, new String[] {"abc", "de"});
        assertThrows(IllegalArgumentException.class, () -> t.putColumnData("S", 0, new String[] {"x"}));
        assertThrows(IllegalArgumentException.class, () -> t.putColumnData("S", -1, new String[] {"x"}));
        // The column is not changed.
        assertArrayEquals(new String[] {"abc", "de"}, t.getColumnDataC("S"));
        // No strings, of length 0, empty the column as C's buffer of 0 bytes does.
        t.putColumnData("S", 0, new String[0]);
        assertEquals(0, t.mapSize());
    }

    @Test
    void aByteColumnHoldsUnsignedValues() {
        FitsTable t = new FitsTable();
        t.addColumn("B", KeyMap.AST__BYTETYPE, new int[0], "");
        t.putColumnData("B", new byte[] {(byte) -1, 0, 127});
        assertArrayEquals(new byte[] {(byte) -1, 0, 127}, t.getColumnDataB("B"));
        assertEquals(255, t.mapGet0B("B(1)").intValue());
    }

    @Test
    void arrayCellsAreInFortranOrder() {
        FitsTable t = new FitsTable();
        t.addColumn("A", KeyMap.AST__DOUBLETYPE, new int[] {2, 3, 4}, "");
        double[] data = new double[48]; // two rows of 24 elements
        for (int i = 0; i < data.length; i++) {
            data[i] = i;
        }
        t.putColumnData("A", data);
        assertArrayEquals(data, t.getColumnDataD("A", AstObject.AST__BAD));
        assertArrayEquals(Arrays.copyOfRange(data, 24, 48), t.mapGet1D("A(2)"));
        // The TDIM card of the header is C's (UpdateHeader writes "(%d" then ",%d" per axis).
        FitsChan header = t.getTableHeader();
        assertEquals("(2,3,4)", header.getFitsS("TDIM1"));
        assertEquals("24D", header.getFitsS("TFORM1"));
    }

    /** The row limit of the getters, C's limit by the size of the caller's array. */
    @Test
    void theGettersStopAtTheRowLimit() {
        FitsTable t = new FitsTable();
        t.addColumn("I", KeyMap.AST__INTTYPE, new int[] {2}, "");
        t.putColumnData("I", new int[] {1, 2, 3, 4, 5, 6});
        assertArrayEquals(new int[] {1, 2, 3, 4}, t.getColumnDataI("I", 2));
        assertArrayEquals(new int[0], t.getColumnDataI("I", 0));
        assertArrayEquals(new int[] {1, 2, 3, 4, 5, 6}, t.getColumnDataI("I", 10));
        assertThrows(IllegalArgumentException.class, () -> t.getColumnDataI("I", -1));
    }

    /** A FitsTable read back from its dump has the same cells and header cards. */
    @Test
    void aFitsTableSurvivesADump() {
        FitsTable t = new FitsTable();
        t.addColumn("S", KeyMap.AST__SINTTYPE, new int[0], "m");
        t.putColumnData("S", new short[] {1, -2, 3});
        FitsChan extra = new FitsChan();
        extra.setFits("EXTNAME", "WCS-TAB", null, false);
        t.putTableHeader(extra);
        FitsTable read = (FitsTable) ChannelText.read(ChannelText.dump(t));
        assertArrayEquals(new short[] {1, -2, 3}, read.getColumnDataS("S"));
        assertEquals("WCS-TAB", read.getTableHeader().getFitsS("EXTNAME"));
        assertEquals(FitsTableCTest.headerCards(t.getTableHeader()), FitsTableCTest.headerCards(read.getTableHeader()));
    }

    /** A copy holds its own header and cells. */
    @Test
    void aCopyIsIndependent() {
        FitsTable t = new FitsTable();
        t.addColumn("K", KeyMap.AST__KINTTYPE, new int[0], "");
        t.putColumnData("K", new long[] {7});
        FitsTable copy = (FitsTable) t.copy();
        copy.putColumnData("K", new long[] {8, 9});
        FitsChan h = new FitsChan();
        h.setFits("EXTNAME", "OTHER", null, false);
        copy.putTableHeader(h);
        assertArrayEquals(new long[] {7}, t.getColumnDataK("K"));
        assertNull(t.getTableHeader().getFitsS("EXTNAME"));
    }
}
