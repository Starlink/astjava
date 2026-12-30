package uk.ac.starlink.ast.internal.vmath;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testvspline.c}, with the cases that Rust's {@code
 * mappings/vspline/tests.rs} and {@code mappings/splinemap.rs} add: the values and derivatives of splines
 * against the definition of a B-spline, for all pairs of orders from one to six.
 *
 * <p>C evaluates blocks of points, and Java one point after another with the knot intervals of the last to
 * start from. So the points are taken in runs of the sizes of C's blocks, and each point must have the same
 * bits in all of them. The first estimate and the step of an inverse, C's {@code test_step}, are part of
 * SplineMap here: the step is that of {@code MtrSolve}, whose tests cover it. {@code double} is used for the
 * reference, as C does where {@code long double} is no longer.
 */
class VSplineTest {

    private static final double BAD = -Double.MAX_VALUE;
    private static final double INF = Double.POSITIVE_INFINITY;
    private static final int MXCOEF = 16;
    private static final int MXPOINT = 200;
    private static final double MARK = -12345.678;
    private static final int[] SIZES = {1, 2, 3, 7, 8, 15, 16, 17, 63, 64};
    private static final String[] NAMES = {"u", "v", "du/dx", "du/dy", "dv/dx", "dv/dy"};

    private long seed = 1L;

    /** C's deterministic sequence of values in [0,1) (SplitMix64). */
    private double uniform() {
        seed += 0x9e3779b97f4a7c15L;
        long z = seed;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        z ^= z >>> 31;
        return (z >>> 11) / 9007199254740992.0;
    }

    // ------------------------------------------------------------------
    // The splines under test
    // ------------------------------------------------------------------

    /** The arrangements of the knots on an axis. */
    private enum Style {
        UNEVEN,
        WIDE,
        REPEATED
    }

    private static final class Spline {
        int kx;
        int ky;
        int nx;
        int ny;
        double[] tx;
        double[] ty;
        double[] cu;
        double[] cv;

        VSpline evaluator() {
            return new VSpline(kx, ky, nx, ny, tx, ty, cu, cv);
        }
    }

    /**
     * The knots of a spline of order {@code k} with {@code n} coefficients. They are unevenly spaced. The
     * first and last {@code k} coincide unless the style is WIDE. If it is REPEATED, up to {@code k} of
     * those between them coincide too, and the last interval has no width.
     */
    private double[] makeKnots(int k, int n, Style style) {
        double[] t = new double[n + k];
        double x = -3.0;
        for (int i = 0; i < n + k; i++) {
            t[i] = x;
            if (style == Style.WIDE || (i >= k - 1 && i < n)) {
                x += 0.3 + uniform();
            }
        }
        if (style == Style.REPEATED) {
            int first = k + 1;
            for (int i = first; i < first + k && i < n; i++) {
                t[i] = t[first];
            }
            t[n - 1] = t[n];
        }
        return t;
    }

    private Spline makeSpline(int kx, int ky, int nx, int ny, Style style) {
        Spline sp = new Spline();
        sp.kx = kx;
        sp.ky = ky;
        sp.nx = nx;
        sp.ny = ny;
        sp.tx = makeKnots(kx, nx, style);
        sp.ty = makeKnots(ky, ny, style);
        sp.cu = new double[nx * ny];
        sp.cv = new double[nx * ny];
        for (int i = 0; i < nx * ny; i++) {
            sp.cu[i] = 20.0 * uniform() - 10.0;
            sp.cv[i] = 1000.0 * uniform();
        }
        return sp;
    }

    /**
     * Positions on one axis of a spline: its knots, including both limits, and then random ones. The order
     * of the points is different for each value of {@code step}, which must share no factor with their
     * number.
     */
    private double[] makePoints(double[] t, int k, int n, int step) {
        double[] x = new double[MXPOINT];
        for (int i = 0; i < MXPOINT; i++) {
            int j = (i * step) % MXPOINT;
            x[j] = k - 1 + i <= n ? t[k - 1 + i] : t[k - 1] + uniform() * (t[n] - t[k - 1]);
        }
        return x;
    }

    // ------------------------------------------------------------------
    // The reference evaluation
    // ------------------------------------------------------------------

    /** The interval that the definition uses: the last one with a width that starts at or below {@code x}. */
    private static int refInterval(double[] t, int k, int n, double x) {
        int result = -1;
        for (int i = k - 1; i < n; i++) {
            if (t[i] < t[i + 1] && t[i] <= x) {
                result = i;
            }
        }
        return result;
    }

    /** B-spline {@code i} of order {@code k}, with that interval given. */
    private static double refBasis(double[] t, int i, int k, double x, int interval) {
        if (k == 1) {
            return i == interval ? 1.0 : 0.0;
        }
        if (i > interval || i + k <= interval) {
            return 0.0;
        }
        double sum = 0.0;
        if (t[i + k - 1] > t[i]) {
            sum += (x - t[i]) / (t[i + k - 1] - t[i]) * refBasis(t, i, k - 1, x, interval);
        }
        if (t[i + k] > t[i + 1]) {
            sum += (t[i + k] - x) / (t[i + k] - t[i + 1]) * refBasis(t, i + 1, k - 1, x, interval);
        }
        return sum;
    }

    /** Its derivative. */
    private static double refSlope(double[] t, int i, int k, double x, int interval) {
        if (k == 1) {
            return 0.0;
        }
        double sum = 0.0;
        if (t[i + k - 1] > t[i]) {
            sum += refBasis(t, i, k - 1, x, interval) / (t[i + k - 1] - t[i]);
        }
        if (t[i + k] > t[i + 1]) {
            sum -= refBasis(t, i + 1, k - 1, x, interval) / (t[i + k] - t[i + 1]);
        }
        return (k - 1) * sum;
    }

    /** All six outputs at a point, and then the limit on the error of each. */
    private static double[][] refEval(Spline s, double x, double y) {
        int ix = refInterval(s.tx, s.kx, s.nx, x);
        int iy = refInterval(s.ty, s.ky, s.ny, y);
        double fx = (s.kx - 1) / (s.tx[ix + 1] - s.tx[ix]);
        double fy = (s.ky - 1) / (s.ty[iy + 1] - s.ty[iy]);
        double[] sum = new double[6];
        double mostU = 0.0;
        double mostV = 0.0;
        for (int j = 0; j < s.ny; j++) {
            double by = refBasis(s.ty, j, s.ky, y, iy);
            double dy = refSlope(s.ty, j, s.ky, y, iy);
            for (int i = 0; i < s.nx; i++) {
                double cu = s.cu[i + s.nx * j];
                double cv = s.cv[i + s.nx * j];
                if (i <= ix && i > ix - s.kx && j <= iy && j > iy - s.ky) {
                    double bx = refBasis(s.tx, i, s.kx, x, ix);
                    double dx = refSlope(s.tx, i, s.kx, x, ix);
                    sum[0] += cu * bx * by;
                    sum[1] += cv * bx * by;
                    sum[2] += cu * dx * by;
                    sum[3] += cu * bx * dy;
                    sum[4] += cv * dx * by;
                    sum[5] += cv * bx * dy;
                    mostU = Math.max(mostU, Math.abs(cu));
                    mostV = Math.max(mostV, Math.abs(cv));
                }
            }
        }
        double u = 50.0 * Math.ulp(1.0) * mostU;
        double v = 50.0 * Math.ulp(1.0) * mostV;
        return new double[][] {sum, {u, v, u * fx, u * fy, v * fx, v * fy}};
    }

    // ------------------------------------------------------------------
    // The tests
    // ------------------------------------------------------------------

    /** The outputs at all the points, each run of {@code size} of them having an evaluator of its own. */
    private static double[][] evalRuns(Spline sp, double[] x, double[] y, int size, boolean deriv, boolean any) {
        double[][] result = new double[deriv ? 6 : 2][MXPOINT];
        double[] f = new double[6];
        for (int start = 0; start < MXPOINT; start += size) {
            VSpline spline = sp.evaluator();
            for (int i = start; i < Math.min(MXPOINT, start + size); i++) {
                Arrays.fill(f, MARK);
                spline.eval(x[i], y[i], false, deriv, f);
                if (any) {
                    // The intervals are those of the last position.
                    spline.anyOrders(x[i], y[i], deriv, f);
                }
                for (int j = 0; j < 6; j++) {
                    if (j < result.length) {
                        result[j][i] = f[j];
                    } else {
                        assertEquals(MARK, f[j], "a derivative that is not wanted");
                    }
                }
            }
        }
        return result;
    }

    /** The values at all the points, found {@code size} at a time. */
    private static double[][] values(Spline sp, double[] x, double[] y, int size) {
        double[][] result = new double[2][MXPOINT];
        for (int start = 0; start < MXPOINT; start += size) {
            int n = Math.min(size, MXPOINT - start);
            double[] u = new double[n + 1];
            double[] v = new double[n + 1];
            u[n] = MARK;
            v[n] = MARK;
            double[] xs = Arrays.copyOfRange(x, start, start + n);
            double[] ys = Arrays.copyOfRange(y, start, start + n);
            sp.evaluator().values(n, xs, ys, false, u, v, BAD);
            assertEquals(MARK, u[n], "a value beyond the points");
            assertEquals(MARK, v[n], "a value beyond the points");
            System.arraycopy(u, 0, result[0], start, n);
            System.arraycopy(v, 0, result[1], start, n);
        }
        return result;
    }

    private static void assertSame(double[][] want, double[][] got, String what) {
        for (int j = 0; j < got.length; j++) {
            assertArrayEquals(
                    Arrays.stream(want[j])
                            .mapToLong(Double::doubleToRawLongBits)
                            .toArray(),
                    Arrays.stream(got[j]).mapToLong(Double::doubleToRawLongBits).toArray(),
                    what + ", " + NAMES[j]);
        }
    }

    /** Checks one spline against the reference, and runs of every size against runs of one. */
    private void checkSpline(String test, Spline s) {
        String what = test + ", orders " + s.kx + " and " + s.ky;
        double[] x = makePoints(s.tx, s.kx, s.nx, 7);
        double[] y = makePoints(s.ty, s.ky, s.ny, 11);
        // The points are in a random order, and then sorted on both axes.
        for (int order = 0; order < 2; order++) {
            if (order == 1) {
                Arrays.sort(x);
                Arrays.sort(y);
            }
            double[][] one = evalRuns(s, x, y, 1, true, false);
            for (int i = 0; i < MXPOINT; i++) {
                double[][] want = refEval(s, x[i], y[i]);
                for (int j = 0; j < 6; j++) {
                    assertEquals(want[0][j], one[j][i], want[1][j], what + ", " + NAMES[j] + ", point " + i);
                }
            }
            for (int size : SIZES) {
                String run = what + ", runs of " + size;
                assertSame(one, evalRuns(s, x, y, size, true, false), run);
                assertSame(one, evalRuns(s, x, y, size, false, false), run + " without derivatives");
                assertSame(one, values(s, x, y, size), run + ", values");
            }
            // The code for any order must give the bits of that for cubics.
            if (s.kx == 4 && s.ky == 4) {
                assertSame(one, evalRuns(s, x, y, 64, true, true), what + ", code for any order");
                assertSame(one, evalRuns(s, x, y, 64, false, true), what + ", code for any order");
            }
        }
    }

    @Test
    void everyOrderAndArrangementOfKnots() {
        for (int kx = 1; kx <= VSpline.MAX_ORDER; kx++) {
            for (int ky = 1; ky <= VSpline.MAX_ORDER; ky++) {
                checkSpline("uneven knots", makeSpline(kx, ky, MXCOEF, MXCOEF - 2, Style.UNEVEN));
                checkSpline("wide knots", makeSpline(kx, ky, MXCOEF - 1, MXCOEF, Style.WIDE));
                checkSpline("repeated knots", makeSpline(kx, ky, MXCOEF, MXCOEF, Style.REPEATED));
                checkSpline("one interval", makeSpline(kx, ky, kx, ky, Style.UNEVEN));
            }
        }
    }

    private static double[] eval(VSpline spline, double x, double y, boolean outunit) {
        double[] f = new double[6];
        spline.eval(x, y, outunit, true, f);
        return f;
    }

    /** Neither a NaN nor a bad value has a value with OutUnit either, and the knots are inside. */
    @Test
    void positionsWithoutAValue() {
        double[] c = {1.0, 2.0, 3.0, 4.0, 5.0, 6.0};
        double[] tx = {0.0, 0.0, 1.0, 1.0};
        double[] ty = {0.0, 1.0, 2.0, 3.0, 4.0};
        VSpline spline = new VSpline(2, 2, 2, 3, tx, ty, c, c);
        double[] none = {BAD, BAD, BAD, BAD, BAD, BAD};
        double nan = Double.NaN;
        double[][] outside = {{-0.1, 2.0}, {1.1, 2.0}, {0.5, 0.9}, {0.5, 3.1}, {INF, -INF}};
        for (double[] p : outside) {
            assertArrayEquals(none, eval(spline, p[0], p[1], false));
            assertArrayEquals(new double[] {p[0], p[1], 1.0, 0.0, 0.0, 1.0}, eval(spline, p[0], p[1], true));
        }
        for (boolean outunit : new boolean[] {false, true}) {
            for (double value : new double[] {BAD, nan}) {
                assertArrayEquals(none, eval(spline, value, 2.0, outunit));
                assertArrayEquals(none, eval(spline, 0.5, value, outunit));
                assertArrayEquals(none, eval(spline, value, INF, outunit));
            }
            for (double x : new double[] {0.0, 1.0}) {
                for (double y : new double[] {1.0, 2.0, 3.0}) {
                    double want = 1.0 + x + 2.0 * (y - 1.0);
                    assertArrayEquals(new double[] {want, want, 1.0, 2.0, 1.0, 2.0}, eval(spline, x, y, outunit));
                }
            }
        }
    }

    /** Where no knot interval has a width there is no value, even at the knots. */
    @Test
    void axisWithNoWidth() {
        double[] same = {1.0, 1.0, 1.0, 1.0};
        double[] knots = {0.0, 1.0, 2.0, 3.0};
        double[] c = new double[9];
        double[] none = {BAD, BAD, BAD, BAD, BAD, BAD};
        for (boolean outunit : new boolean[] {false, true}) {
            assertArrayEquals(none, eval(new VSpline(1, 1, 3, 3, same, knots, c, c), 1.0, 1.0, outunit));
            assertArrayEquals(none, eval(new VSpline(1, 1, 3, 3, knots, same, c, c), 1.0, 1.0, outunit));
        }
        assertEquals(2.0, eval(new VSpline(1, 1, 3, 3, same, knots, c, c), 2.0, 1.0, true)[0]);
    }

    /** An order-1 spline is constant on each interval between knots. */
    @Test
    void derivativeOfAnOrder1SplineIsZero() {
        double[] knots = {0.0, 1.0};
        VSpline spline = new VSpline(1, 1, 1, 1, knots, knots, new double[] {1.5}, new double[] {2.5});
        double[] f = eval(spline, 0.5, 0.5, false);
        assertArrayEquals(new double[] {1.5, 2.5, 0.0, 0.0, 0.0, 0.0}, f);
        assertEquals(0L, Double.doubleToRawLongBits(f[2]), "the zero is positive");
    }
}
