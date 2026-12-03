package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A SplineMap at the edges of the area its spline covers: a translation of C {@code
 * ast_tester/testsplinemapedge.c}, through Rust {@code tests/test_splinemapedge.rs}. Positions on
 * the edges and corners of the area covered give the spline's value, and positions just outside
 * it, or anywhere when the knots on an axis are all equal, give a bad value.
 *
 * <p>The tests named after C's cases are its six cases. Rust adds knots that are not coincident at
 * the ends ("open" knots), where the spline covers less than the full range of the knots, and a
 * NaN input; their expected values came from a probe of the C library at the pinned commit.
 */
class SplineMapEdgeCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** Knots for a single knot interval covering (0:1), order two. */
    private static final double[] T2 = {0.0, 0.0, 1.0, 1.0};

    /** Knots for a single knot interval covering (0:1), order one. */
    private static final double[] T1 = {0.0, 1.0};

    /** Knots for two knot intervals covering (0:2), order two. */
    private static final double[] T22 = {0.0, 0.0, 1.0, 2.0, 2.0};

    /** Knots that are all equal, so that they cover no area. */
    private static final double[] TZERO = {1.0, 1.0, 1.0, 1.0};

    private static double uval(double x, double y) {
        return 1.0 + 2.0 * x + 3.0 * y + 4.0 * x * y;
    }

    private static double vval(double x, double y) {
        return 5.0 - x + 2.0 * y - 3.0 * x * y;
    }

    /**
     * The order-two SplineMap whose coefficients are {@link #uval} and {@link #vval} at the knots,
     * {@code nx} by {@code ny} of them, stored with the Y index varying fastest as C's {@code
     * astSplineMap} takes them.
     */
    private static SplineMap bilinear(double[] tx, double[] ty, int nx, int ny) {
        double[] cu = new double[nx * ny];
        double[] cv = new double[nx * ny];
        for (int ix = 0; ix < nx; ix++) {
            for (int iy = 0; iy < ny; iy++) {
                cu[iy + ny * ix] = uval(ix, iy);
                cv[iy + ny * ix] = vval(ix, iy);
            }
        }
        return new SplineMap(2, 2, nx, ny, tx, ty, cu, cv);
    }

    /**
     * C's {@code check_map}: a grid over the edges, corners and interior of the rectangle
     * (0:xhi, 0:yhi), and positions just outside it. Inside, the outputs are {@link #uval} and
     * {@link #vval} if {@code bilinear}, and otherwise {@code ucon} and {@code vcon}, to within
     * C's 1e-12; outside, and everywhere if {@code allbad}, they are bad.
     */
    private static void checkMap(
            SplineMap map, double xhi, double yhi, boolean bilinear, double ucon, double vcon, boolean allbad) {
        double[] frac = {-1.0e-6, 0.0, 0.25, 0.5, 0.75, 1.0, 1.0 + 1.0e-6};
        double[] xin = new double[49];
        double[] yin = new double[49];
        for (int iy = 0; iy < 7; iy++) {
            for (int ix = 0; ix < 7; ix++) {
                xin[ix + 7 * iy] = frac[ix] * xhi;
                yin[ix + 7 * iy] = frac[iy] * yhi;
            }
        }
        double[][] out = map.tran2(49, xin, yin, true);
        for (int iy = 0; iy < 7; iy++) {
            for (int ix = 0; ix < 7; ix++) {
                int i = ix + 7 * iy;
                boolean inside = ix > 0 && ix < 6 && iy > 0 && iy < 6 && !allbad;
                String at = "at (" + xin[i] + ", " + yin[i] + ")";
                if (!inside) {
                    assertEquals(BAD, out[0][i], at);
                    assertEquals(BAD, out[1][i], at);
                } else {
                    double uexp = bilinear ? uval(xin[i], yin[i]) : ucon;
                    double vexp = bilinear ? vval(xin[i], yin[i]) : vcon;
                    assertTrue(out[0][i] != BAD && out[1][i] != BAD, at);
                    assertEquals(uexp, out[0][i], 1.0e-12, at);
                    assertEquals(vexp, out[1][i], 1.0e-12, at);
                }
            }
        }
    }

    @Test
    void cBilinearWithOneIntervalPerAxis() {
        checkMap(bilinear(T2, T2, 2, 2), 1.0, 1.0, true, 0.0, 0.0, false);
    }

    @Test
    void cConstantWithOneIntervalPerAxis() {
        SplineMap map = new SplineMap(1, 1, 1, 1, T1, T1, new double[] {7.0}, new double[] {-3.0});
        checkMap(map, 1.0, 1.0, false, 7.0, -3.0, false);
    }

    @Test
    void cTwoXIntervalsAndOneYInterval() {
        checkMap(bilinear(T22, T2, 3, 2), 2.0, 1.0, true, 0.0, 0.0, false);
    }

    @Test
    void cOneXIntervalAndTwoYIntervals() {
        checkMap(bilinear(T2, T22, 2, 3), 1.0, 2.0, true, 0.0, 0.0, false);
    }

    @Test
    void cEqualXKnotsCoverNothing() {
        checkMap(bilinear(TZERO, T2, 2, 2), 1.0, 1.0, true, 0.0, 0.0, true);
    }

    @Test
    void cEqualYKnotsCoverNothing() {
        checkMap(bilinear(T2, TZERO, 2, 2), 1.0, 1.0, true, 0.0, 0.0, true);
    }

    /**
     * The values C gives at each {x, y, expected} of {@code cases} for the SplineMap of order 2 on
     * each axis with the given knots and the coefficients 1 to 6 for both outputs.
     */
    private static void checkOpenKnots(double[] tx, double[] ty, int nx, int ny, double[][] cases) {
        double[] c = {1.0, 2.0, 3.0, 4.0, 5.0, 6.0};
        SplineMap map = new SplineMap(2, 2, nx, ny, tx, ty, c, c);
        for (double[] k : cases) {
            double[][] out = map.tran2(1, new double[] {k[0]}, new double[] {k[1]}, true);
            String at = "at (" + k[0] + ", " + k[1] + ")";
            assertEquals(k[2], out[0][0], 0.0, at);
            assertEquals(k[2], out[1][0], 0.0, at);
        }
    }

    @Test
    void openYKnotsCoverOnlyTheBasicInterval() {
        // Along Y the spline covers knot 2 to knot 4 (1 to 3).
        checkOpenKnots(T2, new double[] {0.0, 1.0, 2.0, 3.0, 4.0}, 2, 3, new double[][] {
            {0.5, 0.5, BAD}, {0.5, 3.0, 4.5}, {0.5, 3.5, BAD}, {0.5, 2.0, 3.5}
        });
    }

    @Test
    void openXKnotsCoverOnlyTheBasicInterval() {
        checkOpenKnots(new double[] {0.0, 1.0, 2.0, 3.0, 4.0}, T2, 3, 2, new double[][] {
            {0.5, 0.3, BAD}, {0.5, 0.1, BAD}, {2.0, 0.5, 3.5}, {3.5, 0.5, BAD}
        });
    }

    @Test
    void nanIsOutsideTheSpline() {
        SplineMap map = bilinear(T2, T2, 2, 2);
        double[][] at = {{Double.NaN, 0.5}, {0.5, Double.NaN}, {Double.NaN, Double.NaN}};
        for (double[] p : at) {
            double[][] out = map.tran2(1, new double[] {p[0]}, new double[] {p[1]}, true);
            assertEquals(BAD, out[0][0]);
            assertEquals(BAD, out[1][0]);
        }
        assertTrue(map.getTranForward());
    }
}
