package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_outline_oracle.rs}: {@link Polygon#downsize} and
 * Polygon's {@code outline<X>} methods against C's {@code astDownsize} and {@code astOutline<X>}
 * ({@code oracle/region_outline.json}, from {@code tools/oracle_fixtures/region_outline_probe.c}).
 */
class RegionOutlineOracleTest {

    private static final JsonNode DATA = ProbeData.load("region_outline");

    private static final int NX = DATA.get("DIMS").get(0).intValue();

    private static final int NY = DATA.get("DIMS").get(1).intValue();

    private static final float[] ARRAY = RegionConvexOracleTest.floats(DATA.get("ARRAY"));

    private static final int[] LBND = {1, 1};

    private static final int[] UBND = {NX, NY};

    private static final int[] BLOB = {3, 3};

    private static Polygon polygon(Frame frame, String vertices) {
        JsonNode v = DATA.get(vertices);
        return new Polygon(
                frame, 36, RegionDiscOracleTest.doubles(v.get(0)), RegionDiscOracleTest.doubles(v.get(1)), null);
    }

    private static Polygon downsized(String name) {
        Polygon plane = polygon(new Frame(2), "STAR");
        switch (name) {
            case "err":
                return plane.downsize(0.5, 0);
            case "maxvert":
                return plane.downsize(0.0, 8);
            case "both":
                return plane.downsize(0.1, 6);
            case "copy":
                return plane.downsize(0.0, 0);
            case "sky":
                SkyFrame icrs = new SkyFrame();
                icrs.setSystem("ICRS");
                return polygon(icrs, "SKY").downsize(1e-2, 0);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    @Test
    void downsizeMatchesTheCLibrary() {
        int run = 0;
        for (JsonNode c : DATA.get("DOWNSIZE")) {
            String name = c.get(0).textValue();
            assertEquals(c.get(1).textValue(), ChannelText.dump(downsized(name)), name);
            run++;
        }
        assertEquals(5, run);
    }

    @Test
    void downsizeLeavesThePolygonAsItWas() {
        Polygon plane = polygon(new Frame(2), "STAR");
        String dump = ChannelText.dump(plane);
        assertEquals(8, plane.downsize(0.0, 8).getRegionPoints()[0].length);
        Polygon copy = plane.downsize(0.0, 0);
        copy.set("System=Cartesian");
        copy.negate();
        assertEquals(dump, ChannelText.dump(plane));
    }

    private static Polygon outline(float value, int oper, double maxerr, int maxvert, int... inside) {
        return Polygon.outlineF(value, oper, ARRAY, LBND, UBND, maxerr, maxvert, inside, false);
    }

    private static Polygon outlined(String name) {
        switch (name) {
            case "eq1":
                return outline(1f, Polygon.AST__EQ, 0.0, 0, BLOB);
            case "eq1_hole_row":
                return outline(1f, Polygon.AST__EQ, 0.0, 0, 2, 4);
            case "eq1_err":
                return outline(1f, Polygon.AST__EQ, 0.3, 0, BLOB);
            case "eq1_maxvert":
                return outline(1f, Polygon.AST__EQ, 0.0, 6, BLOB);
            case "eq1_starpix":
                int[] lbnd2 = {-2, 5};
                int[] ubnd2 = {-2 + NX - 1, 5 + NY - 1};
                return Polygon.outlineF(1f, Polygon.AST__EQ, ARRAY, lbnd2, ubnd2, 0.0, 0, new int[] {0, 7}, true);
            case "eq2":
                return outline(2f, Polygon.AST__EQ, 0.0, 0, 10, 4);
            case "eq2_search":
                return outline(2f, Polygon.AST__EQ, 0.0, 0, 100, 100);
            case "ge1":
                return outline(1f, Polygon.AST__GE, 0.0, 0, BLOB);
            case "gt1":
                return outline(1f, Polygon.AST__GT, 0.0, 0, 100, 100);
            case "le1":
                return outline(1f, Polygon.AST__LE, 0.0, 0, BLOB);
            case "lt1":
                return outline(1f, Polygon.AST__LT, 0.0, 0, 100, 100);
            case "ne0":
                return outline(0f, Polygon.AST__NE, 0.0, 0, BLOB);
            case "int_ge2":
                int[] ints = RegionConvexOracleTest.ints(ARRAY);
                return Polygon.outlineI(2, Polygon.AST__GE, ints, LBND, UBND, 0.0, 0, new int[] {10, 4}, false);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    @Test
    void outlineMatchesTheCLibrary() {
        int run = 0;
        for (JsonNode c : DATA.get("OUTLINE")) {
            String name = c.get(0).textValue();
            assertEquals(c.get(1).textValue(), ChannelText.dump(outlined(name)), name);
            run++;
        }
        assertEquals(13, run);
    }

    @Test
    @SuppressWarnings("PMD.AvoidArrayLoops") // The loop converts each element to another type.
    void eachTypeGivesTheSamePolygon() {
        int n = ARRAY.length;
        byte[] b = new byte[n];
        short[] s = new short[n];
        long[] l = new long[n];
        double[] d = new double[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) ARRAY[i];
            s[i] = (short) ARRAY[i];
            l[i] = (long) ARRAY[i];
            d[i] = ARRAY[i];
        }
        int[] ints = RegionConvexOracleTest.ints(ARRAY);
        int eq = Polygon.AST__EQ;
        String want = ChannelText.dump(outlined("eq1_err"));
        Polygon[] all = {
            Polygon.outlineB((byte) 1, eq, b, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outlineS((short) 1, eq, s, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outlineI(1, eq, ints, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outlineL(1L, eq, l, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outlineD(1.0, eq, d, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outline((byte) 1, eq, b, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outline((short) 1, eq, s, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outline(1, eq, ints, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outline(1L, eq, l, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outline(1f, eq, ARRAY, LBND, UBND, 0.3, 0, BLOB, false),
            Polygon.outline(1.0, eq, d, LBND, UBND, 0.3, 0, BLOB, false),
        };
        for (Polygon p : all) {
            assertEquals(want, ChannelText.dump(p));
        }
        assertThrows(
                IllegalArgumentException.class, () -> Polygon.outline(1, eq, ARRAY, LBND, UBND, 0.3, 0, BLOB, false));
    }

    private static AstException assertStatus(String status, Executable call) {
        AstException e = assertThrows(AstException.class, call);
        assertEquals(status, e.getStatusName());
        return e;
    }

    @Test
    void outlineReportsNoSelectedPixelAsCDoes() {
        AstException e = assertStatus("AST__NONIN", () -> outline(9f, Polygon.AST__EQ, 0.0, 0, BLOB));
        assertEquals("astOutlineF: Could not find a pixel value equal to 9 in the supplied array.", e.getMsgText());
    }

    @Test
    void outlineRejectsWhatItCannotUse() {
        int eq = Polygon.AST__EQ;
        AstException e = assertStatus("AST__OPRIN", () -> outline(1f, 1, 0.0, 0, BLOB));
        assertEquals("astOutlineF: Invalid operation code (1) supplied (programming error).", e.getMsgText());
        float[] a = new float[5];
        assertStatus("AST__DIMIN", () -> Polygon.outlineF(1f, eq, a, LBND, new int[] {3, 2}, 0.0, 0, BLOB, false));
        assertStatus("AST__DIMIN", () -> Polygon.outlineF(1f, eq, a, LBND, new int[] {5, 0}, 0.0, 0, BLOB, false));
        assertStatus(
                "AST__DIMIN",
                () -> Polygon.outlineF(1f, eq, a, new int[2], new int[] {Integer.MAX_VALUE, 1}, 0.0, 0, BLOB, false));
        assertStatus("AST__DIMIN", () -> outline(1f, eq, 0.0, 0, 3));
    }

    /** A single selected pixel, the smallest outline there is, with and without smoothing. */
    @Test
    void theOutlineOfOnePixelIsItsCorners() {
        for (double maxerr : new double[] {0.0, 0.1}) {
            Polygon p = Polygon.outlineF(1f, Polygon.AST__EQ, new float[] {1f}, LBND, LBND, maxerr, 0, LBND, false);
            assertEquals(4, p.getRegionPoints()[0].length);
        }
    }

    /**
     * A Polygon whose boundary crosses itself, for which C uses the index of a vertex it never set
     * ({@code docs/c-library-bugs.md}): the vertices kept are still ones of the Polygon.
     */
    @Test
    void downsizeKeepsVerticesOfACrossedPolygon() {
        double[] x = {13.0, 23.0, 26.0, 15.0, 16.0};
        double[] y = {9.0, 18.0, 15.0, 1.0, 10.0};
        double[][] got =
                new Polygon(new Frame(2), 5, x, y, null).downsize(0.0, 4).getRegionPoints();
        assertEquals(4, got[0].length);
        for (int i = 0; i < 4; i++) {
            boolean found = false;
            for (int j = 0; j < 5; j++) {
                found |= got[0][i] == x[j] && got[1][i] == y[j];
            }
            assertTrue(found, "vertex " + i);
        }
    }

    /** The greatest {@code maxvert} means no limit and takes no more memory than the Polygon needs, as in C. */
    @Test
    void aVeryLargeMaxvertIsNoLimit() {
        double[] x = {0.0, 1.0, 2.0, 2.0, 2.0, 1.0, 0.0, 0.0};
        double[] y = {0.0, 0.0, 0.0, 1.0, 2.0, 2.0, 2.0, 1.0};
        double[][] kept = new Polygon(new Frame(2), 8, x, y, null)
                .downsize(0.1, Integer.MAX_VALUE)
                .getRegionPoints();
        assertArrayEquals(new double[] {0.0, 2.0, 2.0, 0.0}, kept[0]);
        assertArrayEquals(new double[] {0.0, 0.0, 2.0, 2.0}, kept[1]);
    }

    /** A NaN {@code maxerr} is not "zero or less", so C reduces the Polygon and stops at its first three vertices. */
    @Test
    void aNanMaxerrKeepsThreeVertices() {
        double[] x = {0.0, 1.0, 2.0, 2.0, 2.0, 1.0, 0.0, 0.0};
        double[] y = {0.0, 0.0, 0.0, 1.0, 2.0, 2.0, 2.0, 1.0};
        for (int maxvert : new int[] {0, 4, 100}) {
            double[][] kept = new Polygon(new Frame(2), 8, x, y, null)
                    .downsize(Double.NaN, maxvert)
                    .getRegionPoints();
            assertArrayEquals(new double[] {0.0, 2.0, 2.0}, kept[0], "maxvert " + maxvert);
            assertArrayEquals(new double[] {0.0, 0.0, 2.0}, kept[1], "maxvert " + maxvert);
        }
    }
}
