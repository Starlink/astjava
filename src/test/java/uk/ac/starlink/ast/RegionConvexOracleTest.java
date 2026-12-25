package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_convex_oracle.rs}: Polygon's {@code convex<X>}
 * methods against C's {@code astConvex<X>} ({@code oracle/region_convex.json}, from {@code
 * tools/oracle_fixtures/region_convex_probe.c}); and how each type of pixel is compared, which
 * follows from C comparing each in its own type.
 */
class RegionConvexOracleTest {

    private static final JsonNode DATA = ProbeData.load("region_convex");

    private static final int NX = DATA.get("DIMS").get(0).intValue();

    private static final int NY = DATA.get("DIMS").get(1).intValue();

    static float[] floats(JsonNode n) {
        float[] out = new float[n.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) n.get(i).doubleValue();
        }
        return out;
    }

    static int[] ints(float[] f) {
        int[] out = new int[f.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = (int) f[i];
        }
        return out;
    }

    private static Polygon polygon(String name) {
        float[] f = floats(DATA.get("ARRAY"));
        int[] lbnd = {1, 1};
        int[] ubnd = {NX, NY};
        int[] lbnd2 = {-3, 10};
        int[] ubnd2 = {-3 + NX - 1, 10 + NY - 1};
        switch (name) {
            case "eq5":
                return Polygon.convexF(5.0f, Polygon.AST__EQ, f, lbnd, ubnd, false);
            case "ge3":
                return Polygon.convexF(3.0f, Polygon.AST__GE, f, lbnd, ubnd, false);
            case "gt3":
                return Polygon.convexF(3.0f, Polygon.AST__GT, f, lbnd, ubnd, false);
            case "le0":
                return Polygon.convexF(0.0f, Polygon.AST__LE, f, lbnd, ubnd, false);
            case "lt5":
                return Polygon.convexF(5.0f, Polygon.AST__LT, f, lbnd, ubnd, false);
            case "ne0":
                return Polygon.convexF(0.0f, Polygon.AST__NE, f, lbnd, ubnd, false);
            case "ne0_starpix":
                return Polygon.convexF(0.0f, Polygon.AST__NE, f, lbnd2, ubnd2, true);
            case "int_ge5":
                return Polygon.convexI(5, Polygon.AST__GE, ints(f), lbnd2, ubnd2, false);
            case "single":
                float[] one = new float[NX * NY];
                one[2 * NX + 4] = 1.0f;
                return Polygon.convexF(1.0f, Polygon.AST__EQ, one, lbnd, ubnd, false);
            case "none":
                return Polygon.convexF(9.0f, Polygon.AST__EQ, f, lbnd, ubnd, false);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    @Test
    void convexMatchesTheCLibrary() {
        int run = 0;
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            Polygon got = polygon(name);
            assertEquals(c.get(1).textValue(), got == null ? "" : ChannelText.dump(got), name);
            run++;
        }
        assertEquals(10, run);
        assertNull(polygon("none"));
    }

    @Test
    @SuppressWarnings("PMD.AvoidArrayLoops") // The loop converts each element to another type.
    void eachTypeGivesTheSamePolygon() {
        float[] f = floats(DATA.get("ARRAY"));
        int[] lbnd = {1, 1};
        int[] ubnd = {NX, NY};
        int n = f.length;
        byte[] b = new byte[n];
        short[] s = new short[n];
        long[] l = new long[n];
        double[] d = new double[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) f[i];
            s[i] = (short) f[i];
            l[i] = (long) f[i];
            d[i] = f[i];
        }
        String want = ChannelText.dump(polygon("ge3"));
        int ge = Polygon.AST__GE;
        assertEquals(want, ChannelText.dump(Polygon.convexB((byte) 3, ge, b, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convexS((short) 3, ge, s, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convexI(3, ge, ints(f), lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convexL(3L, ge, l, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convexD(3.0, ge, d, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convex((byte) 3, ge, b, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convex((short) 3, ge, s, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convex(3, ge, ints(f), lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convex(3L, ge, l, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convex(3.0f, ge, f, lbnd, ubnd, false)));
        assertEquals(want, ChannelText.dump(Polygon.convex(3.0, ge, d, lbnd, ubnd, false)));
        assertThrows(IllegalArgumentException.class, () -> Polygon.convex(3.0, ge, f, lbnd, ubnd, false));
        assertThrows(IllegalArgumentException.class, () -> Polygon.convex(3, ge, "text", lbnd, ubnd, false));
    }

    /** The one vertex position of the hull of the pixels selected in a row of three. */
    private static double[] only(Polygon p) {
        double[][] pts = p.getRegionPoints();
        for (double[] row : pts) {
            for (double v : row) {
                assertEquals(row[0], v);
            }
        }
        return new double[] {pts[0][0], pts[1][0]};
    }

    /** A long is not compared as a double, which has the same value for 2^53 and 2^53 + 1. */
    @Test
    void longPixelsAreComparedExactly() {
        long big = 1L << 53;
        long[] a = {big, big + 1, big + 2};
        int[] lo = {1, 1};
        int[] hi = {3, 1};
        assertArrayEquals(new double[] {2.0, 1.0}, only(Polygon.convexL(big + 1, Polygon.AST__EQ, a, lo, hi, false)));
        assertArrayEquals(new double[] {3.0, 1.0}, only(Polygon.convexL(big + 1, Polygon.AST__GT, a, lo, hi, false)));
        assertArrayEquals(new double[] {1.0, 1.0}, only(Polygon.convexL(big + 1, Polygon.AST__LT, a, lo, hi, false)));
    }

    @Test
    void aNanPixelIsSelectedOnlyByNotEqual() {
        double[] a = {Double.NaN};
        int[] one = {1, 1};
        int[] others = {Polygon.AST__LT, Polygon.AST__LE, Polygon.AST__EQ, Polygon.AST__GE, Polygon.AST__GT};
        for (int oper : others) {
            assertNull(Polygon.convexD(1.0, oper, a, one, one, false));
        }
        assertArrayEquals(new double[] {1.0, 1.0}, only(Polygon.convexD(1.0, Polygon.AST__NE, a, one, one, false)));
    }

    private static void assertStatus(String status, Executable call) {
        assertEquals(status, assertThrows(AstException.class, call).getStatusName());
    }

    /** Translation of {@code convex_rejects_an_array_smaller_than_its_bounds}, with bounds that are empty or too large. */
    @Test
    void convexRejectsAnArraySmallerThanItsBounds() {
        int eq = Polygon.AST__EQ;
        int[] one = {1, 1};
        assertStatus("AST__DIMIN", () -> Polygon.convexF(1f, eq, new float[5], one, new int[] {3, 2}, false));
        assertStatus("AST__DIMIN", () -> Polygon.convexF(1f, eq, new float[5], one, new int[] {0, 5}, false));
        assertStatus(
                "AST__DIMIN",
                () -> Polygon.convexF(1f, eq, new float[5], new int[2], new int[] {Integer.MAX_VALUE, 1}, false));
        int[] least = {Integer.MIN_VALUE, Integer.MIN_VALUE};
        int[] most = {Integer.MAX_VALUE, Integer.MAX_VALUE};
        assertStatus("AST__DIMIN", () -> Polygon.convexF(1f, eq, new float[5], least, most, false));
        assertStatus("AST__DIMIN", () -> Polygon.convexF(1f, eq, new float[5], new int[1], one, false));
    }

    /** {@code AST__LT} is 11, so 1 is not a comparison. */
    @Test
    void convexRejectsAnUnknownComparison() {
        assertEquals(11, Polygon.AST__LT);
        int[] one = {1, 1};
        AstException e = assertThrows(AstException.class, () -> Polygon.convexF(1f, 1, new float[1], one, one, false));
        assertEquals("AST__OPRIN", e.getStatusName());
        assertEquals("astConvexF: Invalid operation code (1) supplied (programming error).", e.getMsgText());
    }
}
