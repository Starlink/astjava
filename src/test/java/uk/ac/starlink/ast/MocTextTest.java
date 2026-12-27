package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The string, JSON and FITS forms of a Moc against C: translations of Rust {@code
 * tests/test_region_moc_text_oracle.rs} ({@code oracle/region_moc_text.json}, from {@code
 * tools/oracle_fixtures/region_moc_text_probe.c}) and of those tests of {@code tests/test_moc.rs},
 * from C's {@code testmoc.c}, that use these forms.
 */
class MocTextTest {

    private static final JsonNode DATA = ProbeData.load("region_moc_text");

    private static Moc low() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 2, 37);
        moc.addCell(Moc.AST__OR, 1, 3);
        moc.addCell(Moc.AST__OR, 2, 100);
        moc.addCell(Moc.AST__XOR, 1, 25);
        moc.addCell(Moc.AST__OR, 0, 7);
        return moc;
    }

    private static Moc high() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 15, 1234567890L);
        moc.addCell(Moc.AST__OR, 10, 5);
        moc.addCell(Moc.AST__OR, 3, 700);
        return moc;
    }

    private static Moc ordered(int maxorder) {
        Moc moc = new Moc();
        moc.setMaxOrder(maxorder);
        return moc;
    }

    /** {@code moc} once {@code text} has been combined with it. */
    private static Moc with(Moc moc, int cmode, boolean negate, int maxorder, String text) {
        moc.addMocString(cmode, negate, maxorder, text);
        return moc;
    }

    private static Moc read(String text) {
        return with(new Moc(), Moc.AST__OR, false, -1, text);
    }

    private static long[] longData(Moc moc) {
        Object data = moc.getMocData();
        if (data instanceof int[]) {
            return Arrays.stream((int[]) data).asLongStream().toArray();
        }
        return (long[]) data;
    }

    private static void assertStatus(int status, Executable call) {
        assertEquals(status, assertThrows(AstException.class, call).getStatus());
    }

    /** Each Moc of the capture, built as the probe builds it, in its order. */
    private static Map<String, Moc> built() {
        Map<String, Moc> out = new LinkedHashMap<>();
        out.put("low", low());
        out.put("high", high());
        out.put("string", read("3/1-5,9 4/100-103 5/"));
        out.put("string_degraded", with(new Moc(), Moc.AST__OR, false, 4, "2/3 6/1000-1010,2000"));
        out.put("json", read("{\"1\":[1,2,4], \"3\":[ 100 , 101 ],\"5\":[]}"));
        out.put("json_empty", with(ordered(3), Moc.AST__OR, false, -1, "{}"));
        out.put("json_spaced", read(" {\n \"2\" : [ 7 ,8 ],\n\t\"4\":[1]\n}\n"));
        out.put("negated", with(ordered(3), Moc.AST__OR, true, -1, "2/5-10"));
        out.put("and", with(low(), Moc.AST__AND, false, -1, "1/0-20"));
        out.put("xor", with(low(), Moc.AST__XOR, false, -1, "1/0-20 2/150"));
        out.put("whitespace", read("  1/3\t\n2/40-45, 47"));
        out.put("maxorder_set", with(ordered(2), Moc.AST__OR, false, 5, "4/1000 1/7"));
        out.put("low_text", read("{\"0\":[7],\"1\":[3,25],\"2\":[37,100]}"));

        int[] idata = (int[]) low().getMocData();
        long[] kdata = (long[]) high().getMocData();
        Moc moc = new Moc();
        moc.addMocData(Moc.AST__OR, false, -1, idata);
        out.put("data_4", moc);
        moc = new Moc();
        moc.addMocData(Moc.AST__OR, false, -1, kdata);
        out.put("data_8", moc);
        moc = new Moc();
        moc.addMocData(Moc.AST__OR, false, 2, kdata);
        out.put("data_degraded", moc);
        moc = low();
        moc.addMocData(Moc.AST__XOR, true, -1, idata);
        out.put("data_negated_xor", moc);
        moc = low();
        moc.addMocData(Moc.AST__AND, false, -1, new int[0]);
        out.put("data_and_empty", moc);
        return out;
    }

    @Test
    void textAndDataFormsMatchC() {
        Map<String, Moc> got = built();
        assertEquals(DATA.get("CASES").size(), got.size());
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            Moc moc = got.get(name);
            assertEquals(c.get(1).intValue(), moc.getMaxOrder(), name + ": MaxOrder");
            assertEquals(c.get(2).intValue(), moc.getMocLength(), name + ": MocLength");
            assertEquals(c.get(3).textValue(), moc.getMocString(false), name + ": string form");
            assertEquals(c.get(4).textValue(), moc.getMocString(true), name + ": JSON form");
            assertEquals(c.get(5).intValue(), moc.getMocType(), name + ": MocType");
            assertEquals(c.get(5).intValue() == 4, moc.getMocData() instanceof int[], name + ": type of data");
            long[] want = new long[c.get(6).size()];
            for (int i = 0; i < want.length; i++) {
                want[i] = c.get(6).get(i).longValue();
            }
            assertArrayEquals(want, longData(moc), name + ": data");
        }
    }

    @Test
    void readingReportsJson() {
        Moc moc = new Moc();
        assertTrue(moc.addMocString(Moc.AST__OR, false, -1, " {\"1\":[2]}"));
        assertFalse(moc.addMocString(Moc.AST__OR, false, -1, "1/3"));
    }

    @Test
    void emptyFormsMatchC() {
        String[] got = {
            new Moc().getMocString(false),
            new Moc().getMocString(true),
            ordered(4).getMocString(false),
            ordered(4).getMocString(true)
        };
        for (int i = 0; i < got.length; i++) {
            assertEquals(DATA.get("EMPTY").get(i).textValue(), got[i]);
        }
    }

    /** Checks the pieces and status of a write of {@link #high} with a buffer of 16 characters. */
    private static void assertPieces(JsonNode want, boolean json) {
        List<String> pieces = new ArrayList<>();
        int status = 0;
        try {
            MocText.write(high(), json, 16, pieces::add, "astGetMocString");
        } catch (AstException e) {
            status = e.getStatus();
        }
        assertEquals(want.get(1).intValue(), status);
        // After an error C passes on what remains, which its sinks ignore.
        int count = want.get(0).size() - (status == 0 ? 0 : 1);
        assertEquals(count, pieces.size());
        for (int i = 0; i < count; i++) {
            assertEquals(want.get(0).get(i).textValue(), pieces.get(i));
        }
    }

    @Test
    void piecesMatchC() {
        assertPieces(DATA.get("PIECES_STRING"), false);
        assertPieces(DATA.get("PIECES_JSON"), true);
    }

    @Test
    void aBufferTooSmallForAValueIsAnError() {
        AstException e =
                assertThrows(AstException.class, () -> MocText.write(high(), false, 3, piece -> {}, "astGetMocString"));
        assertEquals(DATA.get("SMALL_BUFFER").intValue(), e.getStatus());
        assertTrue(
                e.getMessage().contains("astGetMocString(Moc): Supplied buffer length (3) is too small."),
                e.getMessage());
    }

    /** The headers are C's but for MOCTOOL, which names this library's version of AST. */
    @Test
    void headersMatchC() {
        Moc[] mocs = {low(), high()};
        JsonNode[] wants = {DATA.get("HEADER_LOW"), DATA.get("HEADER_HIGH")};
        for (int i = 0; i < mocs.length; i++) {
            FitsChan header = mocs[i].getMocHeader();
            List<String> got = new ArrayList<>();
            for (Iterator<?> it = header.iterator(); it.hasNext(); ) {
                got.add((String) it.next());
            }
            assertEquals(wants[i].size(), got.size());
            for (int j = 0; j < got.size(); j++) {
                String want = wants[i].get(j).textValue();
                assertEquals(want.replace("'ast 9.6.0'", "'ast 9.5.0'"), got.get(j));
            }
        }
    }

    @Test
    void malformedTextIsReportedAndLeavesTheMoc() {
        for (JsonNode c : DATA.get("BAD_TEXT")) {
            String text = c.get(0).textValue();
            Moc moc = low();
            int status = 0;
            try {
                moc.addMocString(Moc.AST__OR, false, -1, text);
            } catch (AstException e) {
                status = e.getStatus();
            }
            assertEquals(c.get(1).intValue(), status, "'" + text + "'");
            assertTrue(moc.equalTo(low()), "'" + text + "' changed the Moc");
            assertStatusOfNew(c.get(1).intValue(), text);
        }
    }

    /** Malformed text also leaves MaxOrder unset. */
    private static void assertStatusOfNew(int status, String text) {
        if (status != 0) {
            Moc moc = new Moc();
            assertStatus(status, () -> moc.addMocString(Moc.AST__OR, false, 7, text));
            assertEquals(-1, moc.getMaxOrder(), "'" + text + "' set MaxOrder");
        }
    }

    @Test
    void malformedDataIsReportedAndLeavesTheMoc() {
        Moc moc = ordered(5);
        assertStatus(
                DATA.get("BAD_DATA_4").intValue(), () -> moc.addMocData(Moc.AST__OR, false, -1, new int[] {20, 0}));
        assertStatus(
                DATA.get("BAD_DATA_8").intValue(), () -> moc.addMocData(Moc.AST__OR, false, -1, new long[] {20, -5}));
        assertEquals(DATA.get("BAD_DATA_LENGTH").intValue(), moc.getMocLength());
    }

    // ------------------------------------------------------------------
    // testmoc.c
    // ------------------------------------------------------------------

    @Test
    void stringRoundTrip() {
        String text = "1/1-2 4 2/12-14 21 23 25 8/";
        Moc moc = read(text);
        assertEquals(text, moc.getMocString(false));
        assertEquals(8, moc.getMaxOrder());
        // Commas are read as spaces are.
        assertTrue(moc.equalTo(read(" 1/1,2,4   2/12-14, 21,23,25 8/ ")));
    }

    @Test
    void jsonRoundTrip() {
        Moc moc = new Moc();
        assertTrue(moc.addMocString(Moc.AST__OR, false, -1, "{\"1\":[1,2,4], \"2\":[12,13,14,21,23,25],\"8\":[]}"));
        assertEquals("{\"1\":[1,2,4],\"2\":[12,13,14,21,23,25],\"8\":[]}", moc.getMocString(true));
    }

    @Test
    void normalisationAtEachMaxOrder() {
        String[] want = {
            "0/",
            "1/",
            "2/",
            "3/",
            "4/1",
            "4/1 5/1-2",
            "4/1 5/1-2 6/",
            "4/1 5/1-2 7/",
            "4/1 5/1-2 8/",
            "4/1 5/1-2 9/",
            "4/1 5/1-2 10/"
        };
        for (int i = 0; i < want.length; i++) {
            Moc moc = with(new Moc(), Moc.AST__OR, false, i, "4/0-1");
            moc.addMocString(Moc.AST__AND, true, -1, "5/0,3");
            assertEquals(want[i], moc.getMocString(false), "maxorder " + i);
        }
    }

    // ------------------------------------------------------------------
    // Other properties
    // ------------------------------------------------------------------

    /** How the text is divided makes no difference. */
    @Test
    void textMayComeInPieces() {
        for (String text :
                new String[] {"3/1-5,9 4/100-103 5/", " {\n \"2\" : [ 7 ,8 ],\n\t\"4\":[1]\n}\n", "2/3 6/1000-1010,2000"
                }) {
            Moc whole = read(text);
            for (int size = 1; size < 5; size++) {
                Moc moc = new Moc();
                int[] at = {0};
                int step = size;
                MocText.read(
                        moc,
                        -1,
                        () -> {
                            int from = at[0];
                            at[0] = Math.min(from + step, text.length());
                            return from == text.length() ? null : text.substring(from, at[0]);
                        },
                        "astAddMocString");
                moc.mocNorm(false, Moc.AST__OR, 0);
                assertTrue(moc.equalTo(whole), text + " in pieces of " + size);
            }
        }
    }

    @Test
    void theTextEndsAtItsFirstNull() {
        assertTrue(read("3/1-5\u00007/x").equalTo(read("3/1-5")));
    }

    @Test
    void dataOfEitherSizeRoundTrips() {
        Moc moc = new Moc();
        moc.addMocData(Moc.AST__OR, false, -1, (int[]) low().getMocData());
        assertTrue(moc.equalTo(low()));
        moc = new Moc();
        moc.addMocData(Moc.AST__OR, false, -1, (long[]) high().getMocData());
        assertTrue(moc.equalTo(high()));
    }

    @Test
    void whatIsReturnedIsACopy() {
        Moc moc = low();
        ((int[]) moc.getMocData())[0] = 99;
        assertTrue(moc.equalTo(low()));
        assertEquals(low().getMocString(false), moc.getMocString(false));
        moc = high();
        ((long[]) moc.getMocData())[0] = 99;
        assertEquals(high().getMocString(false), moc.getMocString(false));
    }

    @Test
    void combiningNothing() {
        Moc moc = low();
        moc.addMocData(Moc.AST__OR, false, -1, new long[0]);
        assertFalse(moc.addMocString(Moc.AST__XOR, false, -1, ""));
        assertTrue(moc.equalTo(low()));
        moc.addMocData(Moc.AST__AND, false, -1, new long[0]);
        assertEquals(0, moc.getMocLength());
        assertEquals(2, moc.getMaxOrder());
        moc = low();
        assertEquals(6, moc.getMocLength());
        moc.addMocString(Moc.AST__AND, false, -1, "");
        assertEquals(0, moc.getMocLength());
    }

    /** The cells the Moc works out are not kept when text or data changes it. */
    @Test
    void theBoundaryFollowsTheText() {
        Moc moc = read("3/25");
        assertEquals(4, moc.regMesh()[0].length);
        moc.addMocString(Moc.AST__OR, false, -1, "3/600");
        assertEquals(8, moc.regMesh()[0].length);
        moc.addMocString(Moc.AST__AND, false, -1, "");
        assertEquals(AstObject.AST__BAD, moc.regMesh()[0][0]);
    }

    /** {@code test_moc.rs}: a range of very many cells is held as a range. */
    @Test
    void aLargeRangeIsReadAsARange() {
        Moc moc = read("27/0-216172782113783807");
        assertEquals("0/0-11 27/", moc.getMocString(false));
        assertStatus(AstException.AST__INMOC, () -> read("27/0-216172782113783808"));
    }

    @Test
    void argumentsOutOfRangeAreRefused() {
        Moc moc = low();
        assertStatus(AstException.AST__INVAR, () -> moc.addMocString(Moc.AST__OR, false, 28, "1/3"));
        assertStatus(AstException.AST__INVAR, () -> moc.addMocData(Moc.AST__OR, false, 28, new int[] {4}));
        assertStatus(AstException.AST__BDPAR, () -> moc.addMocString(0, false, -1, "1/3"));
        assertStatus(AstException.AST__BDPAR, () -> moc.addMocData(4, false, -1, new int[] {4}));
        assertThrows(NullPointerException.class, () -> moc.addMocString(Moc.AST__OR, false, -1, null));
        assertThrows(NullPointerException.class, () -> moc.addMocData(Moc.AST__OR, false, -1, (int[]) null));
        assertThrows(NullPointerException.class, () -> moc.addMocData(Moc.AST__OR, false, -1, (long[]) null));
        assertTrue(moc.equalTo(low()));
    }

    /** C checks the cells of each order in turn, from the lowest, and those of one order as they come (moc.c). */
    @Test
    void theFirstBadCellOfTheLowestOrderIsNamed() {
        for (String text : new String[] {"2/9999 1/99 98", "{\"2\":[9999],\"1\":[99,98]}"}) {
            AstException e = assertThrows(AstException.class, () -> read(text));
            assertEquals(AstException.AST__INMOC, e.getStatus());
            assertTrue(e.getMessage().contains("Invalid NPIX value (99) for order 1"), e.getMessage());
        }
    }

    /** What C's reproducer {@code moc_and_empty} prints: one range in all is kept, though the intersection is empty. */
    @Test
    void anIntersectionWithNothingIsAsInC() {
        assertEquals("3/20", intersection("", "3/20"));
        assertEquals("3/", intersection("", "3/20 22"));
        assertEquals("3/", intersection("3/7", "3/9 11"));
        assertEquals("3/20", intersection("3/7", "3/9 11", "3/20"));
        assertEquals("3/7", intersection("3/7", "3/"));
        assertEquals("3/", intersection("3/7 9", "3/"));
        assertEquals("0/1-11 1/1-3 2/1-3 3/1-3", without(0));
        assertEquals("3/", without(7));
    }

    private static String intersection(String first, String... others) {
        Moc moc = new Moc();
        moc.setMaxOrder(3);
        if (!first.isEmpty()) {
            moc.addMocString(Moc.AST__OR, false, -1, first);
        }
        for (String other : others) {
            moc.addMocString(Moc.AST__AND, false, -1, other);
        }
        return moc.getMocString(false);
    }

    /** An empty Moc from which a cell at order 3 has been removed. */
    private static String without(long npix) {
        Moc moc = new Moc();
        moc.setMaxOrder(3);
        moc.addCell(Moc.AST__AND, 3, npix);
        return moc.getMocString(false);
    }
}
