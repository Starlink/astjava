package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.MappingTestData.point;
import static uk.ac.starlink.ast.MappingTestData.transformRows;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_unitnormmap.rs} (C's {@code unitnormmap.c} and {@code
 * testunitnormmap.c}): the unit vector and norm of the forward transformation, the vector of the
 * inverse, the zero-norm and bad cases, inversion, comparison, dumps, and the merges with
 * ShiftMaps, WinMaps and other UnitNormMaps. Rust's {@code try_merge} tests, a Rust-only API,
 * simplify the pair in a CmpMap instead, which reaches the same merge (unitnormmap.c {@code
 * MapMerge}). {@code NormMapProbeTest} holds the values C gives.
 */
class UnitNormMapTest {

    private static final double BAD = AstObject.AST__BAD;

    private static UnitNormMap unm(double... centre) {
        return new UnitNormMap(centre.length, centre);
    }

    private static UnitNormMap inverted(UnitNormMap m) {
        m.invert();
        return m;
    }

    private static double[] fwd(Mapping m, double... p) {
        return point(transformRows(m, true, p), 0);
    }

    private static double[] inv(Mapping m, double... p) {
        return point(transformRows(m, false, p), 0);
    }

    // ------------------------------------------------------------------
    // Forward transformation
    // ------------------------------------------------------------------

    @Test
    void forwardBasicOrigin() {
        UnitNormMap m = unm(0.0, 0.0);
        assertEquals(2, m.getNin());
        assertEquals(3, m.getNout());
        double[] p = fwd(m, 3.0, 4.0);
        assertEquals(3, p.length);
        assertEquals(0.6, p[0], 1e-14);
        assertEquals(0.8, p[1], 1e-14);
        assertEquals(5.0, p[2], 1e-14);
    }

    @Test
    void forwardWithCentre() {
        double[] p = fwd(unm(1.0, -1.0), 5.0, 2.0);
        assertEquals(0.8, p[0], 1e-14);
        assertEquals(0.6, p[1], 1e-14);
        assertEquals(5.0, p[2], 1e-14);
    }

    @Test
    void forwardZeroVector() {
        assertArrayEquals(new double[] {BAD, BAD, 0.0}, fwd(unm(1.0, 2.0), 1.0, 2.0));
    }

    @Test
    void forwardBadInput() {
        assertArrayEquals(new double[] {BAD, BAD, BAD}, fwd(unm(0.0, 0.0), BAD, 4.0));
    }

    @Test
    void forwardMultiplePoints() {
        double[][] out =
                transformRows(unm(0.0, 0.0, 0.0), true, new double[] {1.0, 0.0, 0.0}, new double[] {0.0, 0.0, 0.0});
        double[] p0 = point(out, 0);
        assertEquals(1.0, p0[0], 1e-14);
        assertEquals(0.0, p0[1], 1e-14);
        assertEquals(0.0, p0[2], 1e-14);
        assertEquals(1.0, p0[3], 1e-14);
        assertArrayEquals(new double[] {BAD, BAD, BAD, 0.0}, point(out, 1));
    }

    // ------------------------------------------------------------------
    // Inverse transformation
    // ------------------------------------------------------------------

    @Test
    void inverseBasic() {
        double[] p = inv(unm(0.0, 0.0), 0.6, 0.8, 5.0);
        assertEquals(3.0, p[0], 1e-14);
        assertEquals(4.0, p[1], 1e-14);
    }

    @Test
    void inverseWithCentre() {
        double[] p = inv(unm(1.0, -1.0), 0.8, 0.6, 5.0);
        assertEquals(5.0, p[0], 1e-14);
        assertEquals(2.0, p[1], 1e-14);
    }

    @Test
    void inverseZeroNorm() {
        assertArrayEquals(new double[] {3.0, 7.0}, inv(unm(3.0, 7.0), 999.0, -42.0, 0.0));
    }

    @Test
    void inverseBadNorm() {
        assertArrayEquals(new double[] {BAD, BAD}, inv(unm(0.0, 0.0), 0.6, 0.8, BAD));
    }

    @Test
    void inverseBadComponent() {
        double[] p = inv(unm(0.0, 0.0), BAD, 0.8, 5.0);
        assertEquals(BAD, p[0]);
        assertEquals(4.0, p[1], 1e-14);
    }

    // ------------------------------------------------------------------
    // Round trips
    // ------------------------------------------------------------------

    @Test
    void roundtripForwardInverse() {
        UnitNormMap m = unm(2.0, -3.0, 1.5);
        double[] mid = fwd(m, 5.0, -1.0, 4.0);
        double[] p = inv(m, mid);
        assertEquals(5.0, p[0], 1e-12);
        assertEquals(-1.0, p[1], 1e-12);
        assertEquals(4.0, p[2], 1e-12);
    }

    @Test
    void roundtripInverseForward() {
        UnitNormMap m = unm(1.0, 1.0);
        double[] mid = inv(m, 0.6, 0.8, 10.0);
        double[] p = fwd(m, mid);
        assertEquals(0.6, p[0], 1e-12);
        assertEquals(0.8, p[1], 1e-12);
        assertEquals(10.0, p[2], 1e-12);
    }

    // ------------------------------------------------------------------
    // Inversion
    // ------------------------------------------------------------------

    @Test
    void invertedNinNout() {
        UnitNormMap m = unm(0.0, 0.0);
        assertEquals(2, m.getNin());
        assertEquals(3, m.getNout());
        assertFalse(m.getInvert());
        m.invert();
        assertEquals(3, m.getNin());
        assertEquals(2, m.getNout());
        assertTrue(m.getInvert());
    }

    @Test
    void invertedTransform() {
        double[] p = fwd(inverted(unm(0.0, 0.0)), 0.6, 0.8, 5.0);
        assertEquals(3.0, p[0], 1e-14);
        assertEquals(4.0, p[1], 1e-14);
    }

    // ------------------------------------------------------------------
    // Comparison
    // ------------------------------------------------------------------

    @Test
    void equalSame() {
        assertTrue(unm(1.0, 2.0, 3.0).astEqual(unm(1.0, 2.0, 3.0)));
    }

    @Test
    void equalDifferentCentre() {
        assertFalse(unm(1.0, 2.0).astEqual(unm(1.0, 3.0)));
    }

    @Test
    void equalDifferentDim() {
        assertFalse(unm(1.0, 2.0).astEqual(unm(1.0, 2.0, 0.0)));
    }

    @Test
    void equalDifferentInvert() {
        assertFalse(unm(1.0, 2.0).astEqual(inverted(unm(1.0, 2.0))));
    }

    // ------------------------------------------------------------------
    // Dumps
    // ------------------------------------------------------------------

    @Test
    void serializationRoundtrip() {
        UnitNormMap m = unm(1.5, -2.0, 0.0);
        String s = ChannelText.dump(m);
        assertTrue(s.contains("UnitNormMap"));
        assertTrue(s.contains("Ctr1"));
        assertTrue(s.contains("Ctr2"));
        // A zero centre is not written.
        assertFalse(s.contains("Ctr3"));
        UnitNormMap back = assertInstanceOf(UnitNormMap.class, ChannelText.read(s));
        assertTrue(m.astEqual(back));
        assertArrayEquals(new double[] {1.5, -2.0, 0.0}, back.getCentre());
    }

    @Test
    void serializationInvertedRoundtrip() {
        UnitNormMap m = inverted(unm(10.0, 20.0));
        String s = ChannelText.dump(m);
        assertTrue(s.contains("Invert"));
        UnitNormMap back = assertInstanceOf(UnitNormMap.class, ChannelText.read(s));
        assertTrue(m.astEqual(back));
        assertTrue(back.getInvert());
    }

    // ------------------------------------------------------------------
    // Merges
    // ------------------------------------------------------------------

    private static Mapping series(Mapping a, Mapping b) {
        return new CmpMap(a, b, true).simplify();
    }

    @Test
    void mergeInverseCancelSameCentre() {
        Mapping r = series(unm(1.0, 2.0), inverted(unm(1.0, 2.0)));
        assertInstanceOf(UnitMap.class, r);
        assertEquals(2, r.getNin());
    }

    @Test
    void mergeDifferentCentreToShift() {
        Mapping r = series(unm(1.0, 2.0), inverted(unm(4.0, 6.0)));
        assertInstanceOf(ShiftMap.class, r);
        assertEquals(2, r.getNin());
        double[] p = fwd(r, 0.0, 0.0);
        assertEquals(3.0, p[0], 1e-14);
        assertEquals(4.0, p[1], 1e-14);
    }

    @Test
    void mergeUnitnormmapInvPlusShift() {
        Mapping r = series(inverted(unm(1.0, 2.0)), new ShiftMap(new double[] {3.0, -1.0}));
        UnitNormMap merged = assertInstanceOf(UnitNormMap.class, r);
        assertTrue(merged.getInvert());
        assertArrayEquals(new double[] {4.0, 1.0}, merged.getCentre(), 1e-14);
    }

    @Test
    void mergeShiftPlusUnitnormmapFwd() {
        Mapping r = series(new ShiftMap(new double[] {3.0, -1.0}), unm(5.0, 10.0));
        UnitNormMap merged = assertInstanceOf(UnitNormMap.class, r);
        assertFalse(merged.getInvert());
        assertArrayEquals(new double[] {2.0, 11.0}, merged.getCentre(), 1e-14);
    }

    @Test
    void mergeWinmapUnitScalePlusUnitnormmapFwd() {
        WinMap win = new WinMap(new double[] {2.0, 3.0}, new double[] {1.0, 1.0});
        UnitNormMap merged = assertInstanceOf(UnitNormMap.class, series(win, unm(5.0, 10.0)));
        assertFalse(merged.getInvert());
        assertArrayEquals(new double[] {3.0, 7.0}, merged.getCentre(), 1e-14);
    }

    @Test
    void noMergeWinmapNonUnitScale() {
        WinMap win = new WinMap(new double[] {2.0, 3.0}, new double[] {2.0, 1.0});
        assertInstanceOf(CmpMap.class, series(win, unm(5.0, 10.0)));
    }

    @Test
    void mergeUnitnormmapInvPlusWinmapUnitScale() {
        WinMap win = new WinMap(new double[] {3.0, -1.0}, new double[] {1.0, 1.0});
        UnitNormMap merged = assertInstanceOf(UnitNormMap.class, series(inverted(unm(1.0, 2.0)), win));
        assertTrue(merged.getInvert());
        assertArrayEquals(new double[] {4.0, 1.0}, merged.getCentre(), 1e-14);
    }

    @Test
    void noMergeParallel() {
        assertInstanceOf(CmpMap.class, new CmpMap(unm(0.0, 0.0), unm(0.0, 0.0), false).simplify());
    }

    // ------------------------------------------------------------------
    // One axis and large values
    // ------------------------------------------------------------------

    @Test
    void oneDimensional() {
        UnitNormMap m = unm(2.0);
        assertEquals(1, m.getNin());
        assertEquals(2, m.getNout());
        double[] p = fwd(m, 5.0);
        assertEquals(1.0, p[0], 1e-14);
        assertEquals(3.0, p[1], 1e-14);
        p = fwd(m, -1.0);
        assertEquals(-1.0, p[0], 1e-14);
        assertEquals(3.0, p[1], 1e-14);
    }

    @Test
    void largeValuesNoOverflow() {
        double big = 1.0e300;
        double[] p = fwd(unm(0.0, 0.0), big, big);
        double expected = 1.0 / Math.sqrt(2.0);
        assertEquals(expected, p[0], 1e-10);
        assertEquals(expected, p[1], 1e-10);
        double expectedNorm = big * Math.sqrt(2.0);
        assertTrue(Math.abs(p[2] - expectedNorm) / expectedNorm < 1e-10);
    }

    // ------------------------------------------------------------------
    // testunitnormmap.c
    // ------------------------------------------------------------------

    /** testunitnormmap.c's {@code differ}: a relative difference of 1e-14, with a floor of 1e-14. */
    private static boolean differ(double a, double b) {
        return Math.abs(a - b) > Math.max(Math.abs(0.5 * (a + b)) * 1.0e-14, 1.0e-14);
    }

    /**
     * C's {@code checkroundtrip} (testunitnormmap.c): {@code pos} survives the forward then inverse
     * transformation, and the series CmpMap of the Mapping and its inverse.
     */
    private static boolean roundTrips(UnitNormMap map, double[] pos) {
        double[] back = inv(map, fwd(map, pos));
        Mapping invmap = (Mapping) map.copy();
        invmap.invert();
        double[] through = fwd(new CmpMap(map, invmap, true), pos);
        for (int i = 0; i < pos.length; i++) {
            if (differ(back[i], pos[i]) || differ(through[i], pos[i])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Errors 5, 6 and 6b of testunitnormmap.c for one to three axes. At the centre the forward
     * transformation gives bad unit components and a zero norm, and the inverse gives the centre
     * back, because a zero norm takes precedence over bad components (unitnormmap.c inverse).
     */
    @Test
    void notLinearAndRoundTripsIncludingTheCentre() {
        double[] centre = {-1.0, 1.0, 2.0};
        double[] frompos = {-22.0, 3.0, 0.5};
        for (int nin = 1; nin <= 3; nin++) {
            UnitNormMap map = new UnitNormMap(nin, centre);
            assertFalse(map.isLinear(), "Error 5, nin=" + nin);
            assertEquals("0", map.getC("IsLinear"), "Error 5, nin=" + nin);
            assertTrue(roundTrips(map, Arrays.copyOf(frompos, nin)), "Error 6, nin=" + nin);
            assertTrue(roundTrips(map, Arrays.copyOf(centre, nin)), "Error 6b, nin=" + nin);
        }
    }

    /**
     * testunitnormmap.c {@code testsimplify}: seven series pairs of UnitNormMaps, a ShiftMap and
     * unit-scale WinMaps, each simplified to C's class with the same inputs, outputs and
     * transformed values (C's {@code differ}).
     */
    @Test
    void cTestsimplify() {
        double[] centre1 = {2.0, -1.0, 0.0};
        double[] centre2 = {-1.0, 6.0, 4.0};
        double[] shift = {3.0, 7.0, -9.0};
        double[] zeros = {0.0, 0.0, 0.0};
        double[] ones = {1.0, 1.0, 1.0};
        UnitNormMap unm1 = new UnitNormMap(3, centre1);
        UnitNormMap unm1inv = (UnitNormMap) unm1.copy();
        unm1inv.setInvert(true);
        UnitNormMap unm2 = new UnitNormMap(3, centre2);
        UnitNormMap unm2inv = (UnitNormMap) unm2.copy();
        unm2inv.setInvert(true);
        ShiftMap shiftmap = new ShiftMap(shift);
        double[] a = new double[3];
        for (int i = 0; i < 3; i++) {
            a[i] = ones[i] + shift[i];
        }
        WinMap winmap1 = new WinMap(3, zeros, shift, ones, a);
        for (int i = 0; i < 3; i++) {
            a[i] = 2 * ones[i] + shift[i];
        }
        WinMap winmap2 = new WinMap(3, zeros, shift, ones, a);
        Mapping[][] cases = {
            {unm1, unm2inv},
            {shiftmap, unm2},
            {winmap1, unm1},
            {winmap2, unm1},
            {unm1inv, shiftmap},
            {unm1inv, winmap1},
            {unm1inv, winmap2}
        };
        String[] cls = {"ShiftMap", "UnitNormMap", "UnitNormMap", "CmpMap", "UnitNormMap", "UnitNormMap", "CmpMap"};
        double[][] testpoints = {{1.0, 3.0, -5.0}, {2.0, 3.0, 99.0}, {-6.0, -5.0, -7.0}, {30.0, 21.0, 37.0}};
        for (int i = 0; i < cases.length; i++) {
            CmpMap cmp = new CmpMap(cases[i][0], cases[i][1], true);
            Mapping simp = cmp.simplify();
            assertEquals(cls[i], simp.astClass(), "case " + i + ": Simplify error 1");
            int nin = cmp.getNin();
            int nout = cmp.getNout();
            assertEquals(nin, simp.getNin(), "case " + i + ": Simplify error 2");
            assertEquals(nout, simp.getNout(), "case " + i + ": Simplify error 3");
            double[][] in = Arrays.copyOf(testpoints, nin);
            double[][] o1 = cmp.tranP(3, nin, in, true, nout);
            double[][] o2 = simp.tranP(3, nin, in, true, nout);
            for (int j = 0; j < nout; j++) {
                for (int k = 0; k < 3; k++) {
                    assertFalse(
                            differ(o1[j][k], o2[j][k]),
                            "case " + i + ": Simplify error 4: " + o1[j][k] + " vs " + o2[j][k]);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Loading (not in the Rust tests)
    // ------------------------------------------------------------------

    /**
     * A description with no inputs is refused with C's message, and one without one more output
     * than inputs is refused too, as C refuses it.
     */
    @Test
    void loadingRefusesBadCounts() {
        String text = ChannelText.dump(unm(1.0, 2.0));
        assertInstanceOf(UnitNormMap.class, ChannelText.read(text));
        AstException e =
                assertThrows(AstException.class, () -> ChannelText.read(text.replace("    Nout = 3", "    Nout = 4")));
        assertEquals(AstException.AST__LDERR, e.getStatus());
        e = assertThrows(
                AstException.class,
                () -> ChannelText.read(
                        text.replace("    Nin = 2", "    Nin = 0").replace("    Nout = 3", "    Nout = 1")));
        assertEquals(AstException.AST__LDERR, e.getStatus());
        assertEquals(
                "astLoadUnitNormMap(UnitNormMap): The UnitNormMap read has 0 axes - it must have at least one."
                        + "\nError while reading a UnitNormMap from a Channel.",
                e.getMsgText());
    }

    /** Checks the transform of {@code points}, one row per point, together and each alone, bit for bit. */
    private static void assertTransforms(Mapping map, double[][] points, boolean forward, double[][] want) {
        double[][] in = MappingTestData.fromRows(points);
        double[][] got = map.transform(in, points.length, forward);
        for (int i = 0; i < points.length; i++) {
            double[] point = new double[got.length];
            for (int k = 0; k < got.length; k++) {
                point[k] = got[k][i];
            }
            assertArrayEquals(want[i], point, "forward=" + forward + " point " + i);
            double[][] alone = map.transform(MappingTestData.fromRows(points[i]), 1, forward);
            for (int k = 0; k < got.length; k++) {
                assertEquals(point[k], alone[k][0], "forward=" + forward + " point " + i + " alone");
            }
        }
    }

    /** The first {@code ncoord} values of each row, and, if {@code norm}, its last. */
    private static double[][] cut(double[][] rows, int ncoord, boolean norm) {
        double[][] out = new double[rows.length][];
        for (int i = 0; i < rows.length; i++) {
            out[i] = Arrays.copyOf(rows[i], norm ? ncoord + 1 : ncoord);
            if (norm) {
                out[i][ncoord] = rows[i][4];
            }
        }
        return out;
    }

    /**
     * An infinite coordinate is a number, as in C: an infinite result is kept, and a NaN is bad.
     * The values are those the C library gave for these points.
     */
    @Test
    void infiniteCoordinatesFollowCArithmetic() {
        double inf = Double.POSITIVE_INFINITY;
        double[][] vectors = {
            {inf, 1.0, 2.0, 3.0, 0.0},
            {-inf, inf, 0.0, 0.0, 0.0},
            {0.5, -1.0, 2.0, 0.0, 0.0},
            {3.0, 4.0, 5.0, 6.0, 0.0},
            {inf, inf, 1.0, 1.0, 0.0},
            {0.5, inf, 2.0, 0.0, 0.0},
        };
        double[][] unitVectors = {
            {0.6, 0.8, 0.0, 0.0, inf},
            {inf, 0.0, 0.0, 0.0, 1.0},
            {0.0, 1.0, 0.0, 0.0, 0.0},
            {0.6, 0.8, 0.0, 0.0, -inf},
            {0.0, 0.0, 0.0, 0.0, inf},
            {inf, 1.0, 0.0, 0.0, inf},
        };
        UnitNormMap two = unm(0.5, -1.0);
        assertTransforms(two, cut(vectors, 2, false), true, new double[][] {
            {BAD, BAD, BAD},
            {BAD, BAD, BAD},
            {BAD, BAD, 0.0},
            {0.4472135954999579, 0.8944271909999159, 5.5901699437494745},
            {BAD, BAD, BAD},
            {BAD, BAD, BAD},
        });
        assertTransforms(two, cut(unitVectors, 2, true), false, new double[][] {
            {inf, inf}, {inf, -1.0}, {0.5, -1.0}, {-inf, -inf}, {BAD, BAD}, {inf, inf},
        });
        UnitNormMap four = unm(0.5, -1.0, 2.0, 0.0);
        assertTransforms(four, cut(vectors, 4, false), true, new double[][] {
            {BAD, BAD, BAD, BAD, BAD},
            {BAD, BAD, BAD, BAD, BAD},
            {BAD, BAD, BAD, BAD, 0.0},
            {0.2862991671569341, 0.5725983343138682, 0.3435590005883209, 0.6871180011766418, 8.732124598286491},
            {BAD, BAD, BAD, BAD, BAD},
            {BAD, BAD, BAD, BAD, BAD},
        });
        assertTransforms(four, cut(unitVectors, 4, true), false, new double[][] {
            {inf, inf, BAD, BAD},
            {inf, -1.0, 2.0, 0.0},
            {0.5, -1.0, 2.0, 0.0},
            {-inf, -inf, BAD, BAD},
            {BAD, BAD, BAD, BAD},
            {inf, inf, BAD, BAD},
        });
    }
}
