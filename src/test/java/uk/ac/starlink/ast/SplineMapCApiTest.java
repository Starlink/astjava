package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_splinemap_c_api.rs}, which follows C's {@code
 * testsplinemap_c.c}: a SplineMap built from the coefficients in SciPy's order, the order C's
 * {@code astSplineMap}, and the Java constructor, take, read from the fixture {@code
 * programs/testsplinemap/2dspline_c.dat} that the C test reads, and fitted there by {@code
 * scipy.interpolate.RectBivariateSpline}.
 *
 * <p>Rust's {@code from_scipy} is the Java constructor, and its {@code coeffs} is {@link
 * SplineMap#splineCoeffs}. Rust has a second constructor, taking the coefficients in CMLIB's order,
 * which C's public API and Java lack; its test becomes one of the coefficients given back to the
 * constructor. Where Rust refuses an axis other than 1 or 2, the test checks C's behaviour, which
 * gives the second output's coefficients ({@code SplineMapProbeTest}, case {@code knots_coeffs}).
 */
class SplineMapCApiTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final int NX = 150;
    private static final int NY = 100;
    private static final int K = 4;

    /** testsplinemap_c.c's relative tolerance. */
    private static final double TOL = 1.0e-11;

    private static final double[] XIN = {0.0, 12.5, 12.0, 1.0, 15.0, 1.0, 95.0, 149.5, 151.2, 77.77};
    private static final double[] YIN = {-1.0, 8.8, 8.0, 1.0, 15.0, 76.0, 100.0, 99.8, 82.3, 54.3};

    /**
     * The positions SciPy's {@code RectBivariateSpline} gives, with bad values where the input is
     * outside the knots, since CMLIB does not extrapolate (testsplinemap_c.c, whose literals are
     * written here in the shortest form that reads as the same double).
     */
    private static final double[] UEXP = {
        BAD,
        12.049767072857646,
        11.921107191183191,
        1.7788366846173014,
        14.441169003602148,
        0.30566103317717114,
        95.24464880295238,
        147.72545905681767,
        BAD,
        77.68709057730592
    };

    private static final double[] VEXP = {
        BAD,
        6.4394741329528635,
        5.788762120688823,
        1.5841275134629758,
        14.580876752701611,
        77.43010929535424,
        102.707899556638,
        99.94739777629977,
        BAD,
        57.237295512435686
    };

    /** The knots and coefficients of {@code 2dspline_c.dat}, in the order the file holds them. */
    private static final class Spline {
        final double[] tx = new double[NX + K];
        final double[] ty = new double[NY + K];
        final double[] cu = new double[NX * NY];
        final double[] cv = new double[NX * NY];
    }

    private static Spline readSpline() {
        String[] values =
                Fixtures.read("programs/testsplinemap/2dspline_c.dat").trim().split("\\s+", -1);
        Spline s = new Spline();
        int k = 0;
        for (double[] a : new double[][] {s.tx, s.ty, s.cu, s.cv}) {
            for (int i = 0; i < a.length; i++) {
                a[i] = Double.parseDouble(values[k++]);
            }
        }
        assertEquals(k, values.length, "2dspline_c.dat holds more values than the spline");
        return s;
    }

    private static SplineMap scipySplineMap(Spline s) {
        return new SplineMap(K, K, NX, NY, s.tx, s.ty, s.cu, s.cv);
    }

    /** testsplinemap_c.c Errors 100 and 101: the coefficients come back in the order they were given. */
    @Test
    void coeffsAreReturnedInScipyOrder() {
        Spline s = readSpline();
        SplineMap sm = scipySplineMap(s);
        assertArrayEquals(s.cu, sm.splineCoeffs(1));
        assertArrayEquals(s.cv, sm.splineCoeffs(2));
    }

    /** The coefficients ignore the Invert attribute; any axis but 1 gives the second output's, as in C. */
    @Test
    void coeffsIgnoreInvertAndTakeAnyOtherAxisAsTheSecond() {
        Spline s = readSpline();
        SplineMap sm = scipySplineMap(s);
        sm.invert();
        assertArrayEquals(s.cu, sm.splineCoeffs(1));
        for (int axis : new int[] {0, 3}) {
            assertArrayEquals(s.cv, sm.splineCoeffs(axis), "axis " + axis);
        }
    }

    /**
     * The coefficients a SplineMap gives back build the same SplineMap; given in the other order,
     * the same values build a different (transposed) one, without error.
     */
    @Test
    void coefficientsGivenBackBuildTheSameSplineMap() {
        Spline s = readSpline();
        SplineMap sm = scipySplineMap(s);
        SplineMap again = new SplineMap(K, K, NX, NY, s.tx, s.ty, sm.splineCoeffs(1), sm.splineCoeffs(2));
        assertTrue(sm.astEqual(again));
        double[] cuT = new double[NX * NY];
        double[] cvT = new double[NX * NY];
        for (int j = 0; j < NY; j++) {
            for (int i = 0; i < NX; i++) {
                cuT[i + j * NX] = s.cu[j + i * NY];
                cvT[i + j * NX] = s.cv[j + i * NY];
            }
        }
        assertFalse(sm.astEqual(new SplineMap(K, K, NX, NY, s.tx, s.ty, cuT, cvT)));
    }

    /** testsplinemap_c.c Errors 1-8: forward against SciPy, and the iterative inverse back to the input. */
    @Test
    void forwardMatchesScipyAndInverseRecoversTheInput() {
        SplineMap sm = scipySplineMap(readSpline());
        double[][] out = sm.tran2(XIN.length, XIN, YIN, true);
        for (int i = 0; i < XIN.length; i++) {
            double[] got = {out[0][i], out[1][i]};
            double[] exp = {UEXP[i], VEXP[i]};
            for (int c = 0; c < 2; c++) {
                if (exp[c] == BAD) {
                    assertEquals(BAD, got[c], "point " + i);
                } else {
                    assertTrue(Math.abs(got[c] - exp[c]) <= TOL * Math.abs(exp[c]), "point " + i + ": " + got[c]);
                }
            }
        }
        double[][] rec = sm.tran2(XIN.length, out[0], out[1], false);
        for (int i = 0; i < XIN.length; i++) {
            if (out[0][i] != BAD && out[1][i] != BAD) {
                assertTrue(
                        Math.abs(rec[0][i] - XIN[i]) <= TOL * Math.abs(XIN[i])
                                && Math.abs(rec[1][i] - YIN[i]) <= TOL * Math.abs(YIN[i]),
                        "point " + i + ": (" + rec[0][i] + ", " + rec[1][i] + ")");
            } else {
                assertEquals(BAD, rec[0][i], "point " + i);
                assertEquals(BAD, rec[1][i], "point " + i);
            }
        }
    }

    /**
     * testsplinemap_c.c Errors 9 and 10: an order-1 spline has a singular Jacobian, so its inverse
     * gives bad values without an error.
     */
    @Test
    void orderOneInverseIsBad() {
        SplineMap sm = new SplineMap(
                1, 1, 1, 1, new double[] {0.0, 1.0}, new double[] {0.0, 1.0}, new double[] {1.5}, new double[] {2.5});
        double[][] rec = sm.tran2(1, new double[] {0.5}, new double[] {0.5}, false);
        assertEquals(BAD, rec[0][0]);
        assertEquals(BAD, rec[1][0]);
    }

    /**
     * testsplinemap_c.c Errors 11-13: the spline u = 2x, v = 3y has du/dx = 2, and inverted, dx/du =
     * 0.5 and dx/dv = 0, found numerically as C's parent Rate does (to testsplinemap_c.c's
     * tolerances).
     */
    @Test
    void invertedRateIsTheInverseRate() {
        double[] knots = {0.0, 0.0, 1.0, 1.0};
        SplineMap sm = new SplineMap(
                2, 2, 2, 2, knots, knots.clone(), new double[] {0.0, 0.0, 2.0, 2.0}, new double[] {0.0, 3.0, 0.0, 3.0});
        assertEquals(2.0, sm.rate(new double[] {0.5, 0.5}, 1, 1), 1.0e-12);
        sm.invert();
        assertEquals(0.5, sm.rate(new double[] {1.0, 1.5}, 1, 1), 1.0e-6);
        assertEquals(0.0, sm.rate(new double[] {1.0, 1.5}, 1, 2), 1.0e-6);
    }

    /**
     * The forward transformation, and the iterative inverse of its results, bit for bit against C's
     * ({@code oracle/spline_inverse.json}, from the Rust repository's {@code
     * spline_inverse_probe.c}). That probe's values are those of a C library that does not contract
     * a multiply and an add into a fused multiply-add: built with the compiler's default flags,
     * which contract them, C gives different last bits in 8 of the 40 values.
     */
    @Test
    void forwardAndInverseMatchTheCLibraryBitForBit() {
        SplineMap sm = scipySplineMap(readSpline());
        JsonNode consts = ProbeData.load("spline_inverse");
        double[][] fwd = sm.tran2(XIN.length, XIN, YIN, true);
        double[][] inv = sm.tran2(XIN.length, fwd[0], fwd[1], false);
        assertBits(consts.get("U"), fwd[0], "forward u");
        assertBits(consts.get("V"), fwd[1], "forward v");
        assertBits(consts.get("X"), inv[0], "inverse x");
        assertBits(consts.get("Y"), inv[1], "inverse y");
    }

    private static void assertBits(JsonNode want, double[] got, String what) {
        assertEquals(want.size(), got.length, what);
        for (int i = 0; i < got.length; i++) {
            assertEquals(
                    Double.doubleToLongBits(ProbeData.toDouble(want.get(i))),
                    Double.doubleToLongBits(got[i]),
                    what + " " + i + ": " + got[i]);
        }
    }
}
