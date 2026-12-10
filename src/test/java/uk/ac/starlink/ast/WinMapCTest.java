package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * WinMap simplification of terms that carry the units of their axes: a translation of C {@code
 * ast_tester/testwinmap.c}, one test for each of its checks, named after it, with C's values and
 * tolerances. Each is also the translation of the test of Rust {@code tests/test_winmap.rs} that
 * translates the same check: {@code a_small_shift_survives_simplification} of {@code
 * checkSmallShift}, {@code an_energy_axis_in_joules_maps_crpix_to_crval} of {@code checkJoules},
 * {@code distinct_small_shifts_are_kept} of {@code checkDistinctShifts}, {@code
 * canceling_shifts_leave_no_residue} of {@code checkResidue}, {@code
 * shift_chains_that_cancel_become_a_unitmap} of {@code checkIdentityChain}, {@code
 * a_shift_moved_past_a_matrixmap_leaves_no_rounding_shift} of {@code checkMatrixSwap}, {@code
 * the_exact_difference_of_large_shifts_is_kept} of {@code checkExactDifference}, {@code
 * corners_that_only_scale_give_a_zoommap} of {@code checkCorners}, {@code
 * small_terms_are_compared_relatively} of {@code checkSmallTerms}.
 *
 * <p>A WinMap's terms may legitimately be far smaller than 1e-12: a spectral axis in joules has
 * shifts of order 1e-26. Simplification keeps a small shift, tells apart WinMaps, ShiftMaps,
 * ZoomMaps and MatrixMaps whose small terms differ, and sets to zero a shift that is zero but for
 * the rounding of the values added to form it: when WinMaps and ShiftMaps are merged, when a shift
 * is moved past a full MatrixMap, and when a WinMap's terms are found from the corners of two
 * windows. Every simplified Mapping transforms as the original does.
 */
class WinMapCTest {

    /** C's {@code check_same}: {@code simp} transforms {@code in} as {@code map} does, to 1e-12 relative. */
    private static void checkSame(Mapping map, Mapping simp, double[] in, String what) {
        double[] out1 = map.tran1(in.length, in, true);
        double[] out2 = simp.tran1(in.length, in, true);
        for (int i = 0; i < in.length; i++) {
            assertFalse(
                    Math.abs(out2[i] - out1[i]) > 1.0e-12 * Math.abs(out1[i]),
                    what + ": simplified Mapping gives " + out2[i] + " at " + in[i] + ", original " + out1[i]);
        }
    }

    /** C's {@code check_same_within}: {@code simp} transforms {@code in} as {@code map} does, to {@code tol}. */
    private static void checkSameWithin(Mapping map, Mapping simp, double[] in, double tol, String what) {
        double[] out1 = map.tran1(in.length, in, true);
        double[] out2 = simp.tran1(in.length, in, true);
        for (int i = 0; i < in.length; i++) {
            assertTrue(
                    Math.abs(out2[i] - out1[i]) <= tol,
                    what + ": simplified Mapping gives " + out2[i] + " at " + in[i] + ", original " + out1[i]);
        }
    }

    /**
     * C's {@code winmap}: a WinMap for {@code x -> shift + scale*x}, given as the windows (0,1) to
     * (shift, shift + scale), so that the shift is stored exactly.
     */
    private static WinMap winmap(double shift, double scale) {
        return new WinMap(
                1, new double[] {0.0}, new double[] {1.0}, new double[] {shift}, new double[] {shift + scale});
    }

    private static double tran1(Mapping m, double x) {
        return m.tran1(1, new double[] {x}, true)[0];
    }

    /** C's {@code check_small_shift}: x -> 1.5e-14 + 3e-16*x keeps its shift. */
    @Test
    void checkSmallShift() {
        double[] in = {0.0, 50.0, 100.0};
        Mapping map = new CmpMap(new ZoomMap(1, 3.0e-16), new ShiftMap(new double[] {1.5e-14}), true);
        Mapping simp = map.simplify();
        double out = tran1(simp, in[0]);
        assertEquals(1.5e-14, out, 0.0, "a shift of 1.5e-14 simplifies to " + out);
        checkSame(map, simp, in, "small shift");
    }

    /** C's {@code check_joules}: the pixel-to-energy chain of a FITS axis in joules maps CRPIX to CRVAL. */
    @Test
    void checkJoules() {
        double crpix = 512.5;
        double cdelt = 9.425e-29;
        double crval = 9.425e-25;
        double[] in = {1.0, 512.5, 1024.0};
        Mapping map = new CmpMap(
                new CmpMap(new ShiftMap(new double[] {-crpix}), new ZoomMap(1, cdelt), true),
                new ShiftMap(new double[] {crval}),
                true);
        Mapping simp = map.simplify();
        double out = tran1(simp, crpix);
        assertFalse(
                Math.abs(out - crval) > 1.0e-14 * crval,
                "energy axis in joules maps CRPIX to " + out + " J, not CRVAL " + crval + " J");
        checkSame(map, simp, in, "energy axis in joules");
    }

    /** C's {@code check_distinct_shifts}: WinMaps whose small shifts differ are neither equal nor cancelled. */
    @Test
    void checkDistinctShifts() {
        double[] in = {0.0, 1.0, -2.0};
        WinMap w1 = winmap(1.0e-14, 1.0);
        WinMap w2 = winmap(5.0e-14, 1.0);
        assertFalse(w1.astEqual(w2), "WinMaps with shifts 1e-14 and 5e-14 are equal");

        // x + 1e-14 followed by the inverse of x + 5e-14 is x - 4e-14, not the identity.
        w2.invert();
        Mapping map = new CmpMap(w1, w2, true);
        Mapping simp = map.simplify();
        double out = tran1(simp, in[0]);
        assertFalse(
                Math.abs(out + 4.0e-14) > 1.0e-12 * 4.0e-14,
                "x + 1e-14 then the inverse of x + 5e-14 maps 0 to " + out + ", not -4e-14");
        checkSame(map, simp, in, "distinct small shifts");
    }

    /**
     * C's {@code check_residue}: x + 1.1 followed by 7e6*x - 7.7e6 is 7e6*x; merging leaves a shift
     * of about 1e-9, within the rounding error of the 7.7e6 terms that cancel, which is set to zero.
     */
    @Test
    void checkResidue() {
        double[] in = {1.0, 2.0, -3.0};
        Mapping map = new CmpMap(new ShiftMap(new double[] {1.1}), winmap(-7.7e6, 7.0e6), true);
        Mapping simp = map.simplify();
        double out = tran1(simp, 0.0);
        assertEquals(0.0, out, 0.0, "x + 1.1 then 7e6*x - 7.7e6 maps 0 to " + out + ", not 0");
        assertFalse(simp instanceof WinMap, "x + 1.1 then 7e6*x - 7.7e6 simplifies to a WinMap with a shift");
        checkSame(map, simp, in, "canceling shifts");
    }

    /**
     * C's {@code check_identity_chain}: a series of ShiftMaps whose larger shifts cancel first, so
     * that what the smaller ones leave is the rounding error of a larger value, followed either by
     * the inverses of the first two or by ShiftMaps of the opposite shifts, becomes a UnitMap.
     */
    @Test
    void checkIdentityChain() {
        double[][] shifts = {{1023.5, 0.3}, {-10.0, -0.1}, {512.5, 1.0e-3}};
        double[] in = {0.0, 1.0, -37.5};
        for (double[] pair : shifts) {
            for (int j = 0; j < 2; j++) {
                ShiftMap[] sm = new ShiftMap[4];
                for (int k = 0; k < 4; k++) {
                    double sh = pair[k % 2];
                    if (k > 1 && j != 0) {
                        sh = -sh;
                    }
                    sm[k] = new ShiftMap(new double[] {sh});
                    if (k > 1 && j == 0) {
                        sm[k].invert();
                    }
                }
                Mapping map = sm[0];
                for (int k = 1; k < 4; k++) {
                    map = new CmpMap(map, sm[k], true);
                }
                Mapping simp = map.simplify();
                assertInstanceOf(
                        UnitMap.class,
                        simp,
                        "shifts of " + pair[0] + " and " + pair[1] + " followed by "
                                + (j != 0 ? "the opposite shifts" : "their inverses") + " simplify to a "
                                + simp.getClass().getSimpleName() + ", not a UnitMap");
                checkSameWithin(map, simp, in, 4.0e-13, "shifts that cancel");
            }
        }
    }

    /**
     * C's {@code check_matrix_swap}: a shift moved past a full MatrixMap is the sum of the old
     * shifts, each multiplied by a matrix element; where two products cancel, the result has no
     * shift on that axis, whether or not the products were rounded in the same way, so the dump of
     * the simplified Mapping has no {@code Sft1}.
     */
    @Test
    void checkMatrixSwap() {
        MatrixMap m1 = new MatrixMap(2, 2, new double[][] {{0.3, -0.3}, {1.0, 1.0}});
        m1.setInvert(true);
        WinMap wm = new WinMap(
                2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {0.1, 0.1}, new double[] {1.1, 1.1});
        MatrixMap m2 = new MatrixMap(2, 2, new double[][] {{1.5, 0.25}, {-0.5, 2.0}});
        Mapping map = new CmpMap(new CmpMap(m1, wm, true), m2, true);
        Mapping simp = map.simplify();

        String text = ChannelText.dump(simp);
        assertFalse(
                text.contains("Sft1"),
                "a shift moved past a MatrixMap leaves a shift on an axis where its terms cancel");

        double[] xin = {0.0, 1.0, -3.0};
        double[] yin = {0.0, 2.0, 5.0};
        double[][] out1 = map.tran2(3, xin, yin, true);
        double[][] out2 = simp.tran2(3, xin, yin, true);
        for (int i = 0; i < 3; i++) {
            assertFalse(
                    Math.abs(out2[0][i] - out1[0][i]) > 1.0e-13 || Math.abs(out2[1][i] - out1[1][i]) > 1.0e-13,
                    "shift moved past a MatrixMap: simplified Mapping gives (" + out2[0][i] + "," + out2[1][i]
                            + ") at (" + xin[i] + "," + yin[i] + "), original (" + out1[0][i] + "," + out1[1][i]
                            + ")");
        }
    }

    /**
     * C's {@code check_exact_difference}: two shifts that are nearly equal and opposite leave an exact
     * difference, which is kept, being four or more units in the last place of the shifts: two Julian
     * Dates 161 microseconds apart, two Modified Julian Dates 2.5 microseconds apart, and two
     * frequencies of 230 GHz 0.12 mHz apart.
     */
    @Test
    void checkExactDifference() {
        double[][] pairs = {{2460000.5, 2460000.499999998}, {60000.0, 59999.99999999997}, {2.3e11, 2.3e11 - 1.2e-4}};
        for (double[] pair : pairs) {
            double want = pair[0] - pair[1];
            double sh = -pair[1];
            Mapping map = new CmpMap(new ShiftMap(new double[] {pair[0]}), new ShiftMap(new double[] {sh}), true);
            Mapping simp = map.simplify();
            double out = tran1(simp, 0.0);
            assertEquals(
                    want,
                    out,
                    0.0,
                    "shifts of " + pair[0] + " and " + sh + " simplify to a "
                            + simp.getClass().getSimpleName() + " that maps 0 to " + out + ", not " + want);
        }
    }

    /**
     * C's {@code check_corners}: the corners of two windows that differ only in scale give a shift
     * that is zero but for rounding, so the WinMap is a ZoomMap if the scale is the same on every
     * axis; a window that is shifted as well keeps its shift.
     */
    @Test
    void checkCorners() {
        WinMap wm = new WinMap(
                2, new double[] {0.1, 0.7}, new double[] {0.3, 1.9}, new double[] {0.3, 2.1}, new double[] {0.9, 5.7});
        Mapping simp = wm.simplify();
        assertInstanceOf(
                ZoomMap.class,
                simp,
                "a WinMap that scales both axes by 3 simplifies to a "
                        + simp.getClass().getSimpleName() + ", not a ZoomMap");

        int nbad = 0;
        for (int i = 1; i < 40; i++) {
            for (int j = 1; j < 25; j++) {
                double scale = 1.0 + 0.1 * j;
                double a = 0.01 * i;
                double b = a + 0.37 * j;
                double oa = scale * a;
                double ob = scale * b;
                Mapping s = new WinMap(1, new double[] {a}, new double[] {b}, new double[] {oa}, new double[] {ob})
                        .simplify();
                if (!(s instanceof ZoomMap)) {
                    nbad++;
                }
            }
        }
        assertEquals(0, nbad, nbad + " of 936 WinMaps that only scale an axis do not simplify to a ZoomMap");

        // x -> 3*x + 1e-13, from the windows (0.1,0.3) and (0.3 + 1e-13, 0.9 + 1e-13), has a shift
        // far larger than the rounding error of the corners, so it is kept.
        WinMap shifted = new WinMap(
                1, new double[] {0.1}, new double[] {0.3}, new double[] {0.3 + 1.0e-13}, new double[] {0.9 + 1.0e-13});
        simp = shifted.simplify();
        double out = tran1(simp, 0.0);
        assertFalse(
                simp instanceof ZoomMap || Math.abs(out - 1.0e-13) > 1.0e-15,
                "a window shifted by 1e-13 gives a " + simp.getClass().getSimpleName() + " that maps 0 to " + out);
    }

    /**
     * C's {@code check_small_terms}: terms that carry the units of an axis are compared with a
     * relative tolerance alone by each of the classes a WinMap is simplified to, while two matrices
     * that differ by an amount negligible beside the other elements of the same row and column are
     * still equal, whatever the size of the elements.
     */
    @Test
    void checkSmallTerms() {
        double[] scl = {1.0e-26, 3.0e-26};
        for (int pass = 0; pass < 2; pass++) {
            Mapping simp;
            if (pass == 1) {
                simp = new MatrixMap(2, 2, scl).simplify();
            } else {
                simp = new WinMap(2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {0.0, 0.0}, scl)
                        .simplify();
            }
            double[][] out = simp.tran2(1, new double[] {50.0}, new double[] {50.0}, true);
            double xout = out[0][0];
            double yout = out[1][0];
            assertFalse(
                    simp instanceof ZoomMap || Math.abs(xout - 5.0e-25) > 1.0e-37 || Math.abs(yout - 1.5e-24) > 1.0e-36,
                    "scales of 1e-26 and 3e-26 in a " + (pass == 1 ? "MatrixMap" : "WinMap") + " simplify to a "
                            + simp.getClass().getSimpleName() + " that maps (50,50) to (" + xout + "," + yout + ")");
        }

        assertFalse(
                new ZoomMap(1, scl[0]).astEqual(new ZoomMap(1, scl[1])),
                "ZoomMaps with factors 1e-26 and 3e-26 are equal");
        assertFalse(
                new ShiftMap(new double[] {1.5e-14}).astEqual(new ShiftMap(new double[] {2.5e-14})),
                "ShiftMaps with shifts 1.5e-14 and 2.5e-14 are equal");
        assertFalse(
                new MatrixMap(1, 1, new double[] {scl[0]}).astEqual(new MatrixMap(1, 1, new double[] {scl[1]})),
                "MatrixMaps with elements 1e-26 and 3e-26 are equal");

        assertTrue(
                full(1.0, 1.0e-7, 0.0, 1.0).astEqual(full(1.0, 1.000005e-7, 0.0, 1.0)),
                "matrices of order one that differ by 5e-13 are not equal");
        assertTrue(
                full(1.0e-26, 1.0e-33, 0.0, 1.0e-26).astEqual(full(1.0e-26, 1.000005e-33, 0.0, 1.0e-26)),
                "matrices of order 1e-26 that differ by 5e-39 are not equal");
        assertFalse(
                full(1.0e-26, 1.0e-33, 0.0, 1.0e-26).astEqual(full(1.0e-26, 3.0e-33, 0.0, 1.0e-26)),
                "matrices of order 1e-26 that differ by 2e-33 are equal");
    }

    /** A 2 by 2 MatrixMap of full form, its elements given row by row. */
    private static MatrixMap full(double m00, double m01, double m10, double m11) {
        return new MatrixMap(2, 2, new double[][] {{m00, m01}, {m10, m11}});
    }
}
