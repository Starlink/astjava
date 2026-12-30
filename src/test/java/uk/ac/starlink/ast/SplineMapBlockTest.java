package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.BlockCheck.assertSame;
import static uk.ac.starlink.ast.BlockCheck.bad;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testsplinemapblock.c}, with Rust's {@code
 * tests/test_splinemapblock.rs}: a SplineMap gives the same results however many points it transforms at
 * once, and whether or not the output arrays are the input arrays.
 *
 * <p>Java arrays cannot overlap in part, so that part of C's {@code check_agree} has no counterpart. {@link
 * BlockCheck} transforms the points under the NaN protocol too.
 */
class SplineMapBlockTest {

    private static final double BAD = AstObject.AST__BAD;
    private static final double INF = Double.POSITIVE_INFINITY;
    private static final int MAXPOINT = 1030;

    /** The splines cover this range on each axis, in either direction from zero. */
    private static final double HALF = 2048.0;

    private final BlockCheck sequence = new BlockCheck();

    /**
     * The {@code n + k} knots of a spline of order {@code k} that covers (-HALF:HALF), and the coefficients
     * that reproduce the position. The knots are evenly spaced over that range. At each end the others
     * coincide with its limit, or are spaced out beyond it if {@code wide} is set.
     */
    private static double[][] makeAxis(int k, int n, boolean wide) {
        double[] t = new double[n + k];
        double[] g = new double[n];
        double step = 2.0 * HALF / (n - k + 1);
        for (int i = 0; i < n + k; i++) {
            int j = i - k + 1;
            if (!wide) {
                j = Math.max(0, Math.min(n - k + 1, j));
            }
            t[i] = j == n - k + 1 ? HALF : -HALF + j * step;
        }
        for (int i = 0; i < n; i++) {
            for (int j = 1; j < k; j++) {
                g[i] += t[i + j] / (k - 1);
            }
            if (k == 1) {
                g[i] = 0.5 * (t[i] + t[i + 1]);
            }
        }
        return new double[][] {t, g};
    }

    /** A SplineMap that differs from a unit Mapping by about 5. */
    private static SplineMap makeSpline(int kx, int ky, int nx, int ny, boolean wide) {
        double[][] x = makeAxis(kx, nx, wide);
        double[][] y = makeAxis(ky, ny, wide);
        double[] cu = new double[nx * ny];
        double[] cv = new double[nx * ny];
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                double a = x[1][i] / HALF;
                double b = y[1][j] / HALF;
                cu[j + ny * i] = x[1][i] + 5.0 * Math.sin(2.0 * a + 1.5 * b);
                cv[j + ny * i] = y[1][j] + 5.0 * Math.cos(1.2 * a - 2.2 * b);
            }
        }
        return new SplineMap(kx, ky, nx, ny, x[0], y[0], cu, cv);
    }

    private static SplineMap cubic() {
        return makeSpline(4, 4, 30, 30, false);
    }

    private double[][] positions(int n, double half) {
        return new double[][] {sequence.fill(n, -half, half), sequence.fill(n, -half, half)};
    }

    /**
     * Requires the results not to depend on how the positions are divided into calls, or on whether the
     * output arrays are the input arrays, in the same order or the other.
     */
    private static double[][] checkAgree(String what, SplineMap map, double[][] in, boolean forward) {
        String title = what + " (forward=" + forward + ")";
        double[][] out = BlockCheck.assertAgree(title, map, in, forward, 1);
        BlockCheck.assertAgree(title, map, in, forward, 7);
        int npoint = in[0].length;
        for (int swap = 0; swap < 2; swap++) {
            double[][] work = {in[0].clone(), in[1].clone()};
            double[][] into = {work[swap], work[1 - swap]};
            map.transformInto(work, npoint, forward, into);
            assertSame(title + ", in place, swap=" + swap, out, into, npoint);
        }
        return out;
    }

    /** Splines of many orders. */
    @Test
    void orders() {
        double[][] in = positions(MAXPOINT, HALF);
        int[][] orders = {{4, 4}, {1, 1}, {1, 4}, {4, 1}, {2, 3}, {3, 2}, {5, 6}, {6, 6}};
        for (int i = 0; i < orders.length; i++) {
            int kx = orders[i][0];
            int ky = orders[i][1];
            SplineMap map = makeSpline(kx, ky, 30, i == 0 ? 30 : 17, false);
            String what = "orders " + kx + " and " + ky;
            double[][] out = checkAgree(what, map, in, true);
            // The inverse finds the positions again, for a spline with derivatives.
            if (kx > 1 && ky > 1) {
                double[][] back = checkAgree(what, map, out, false);
                assertTransformed(what + " and back", in, back, 0.01);
            }
        }
    }

    private static void assertTransformed(String what, double[][] want, double[][] got, double tolerance) {
        for (int axis = 0; axis < 2; axis++) {
            for (int i = 0; i < want[axis].length; i++) {
                assertEquals(want[axis][i], got[axis][i], tolerance, what + ", point " + i);
            }
        }
    }

    /** Positions without a value, in among others. */
    @Test
    void mixed() {
        SplineMap map = cubic();
        double[][] in = positions(MAXPOINT, HALF);
        double[] x = in[0];
        double[] y = in[1];
        for (int i = 0; i < MAXPOINT; i++) {
            if (i % 13 == 5) {
                x[i] = i % 2 != 0 ? 2100.0 : -5000.0;
            }
            if (i % 7 == 3) {
                x[i] = BAD;
            }
            if (i % 11 == 6) {
                y[i] = BAD;
            }
        }
        x[100] = Double.NaN;
        y[100] = 1.0;
        x[103] = INF;
        y[103] = 1.0;
        x[107] = 1.0;
        y[107] = -INF;
        for (boolean outunit : new boolean[] {false, true}) {
            String what = "mixed positions, OutUnit=" + outunit;
            map.setOutUnit(outunit);
            double[][] out = checkAgree(what, map, in, true);
            for (int i = 0; i < MAXPOINT; i++) {
                // A NaN is bad here, where C passes it on with OutUnit set.
                boolean none = bad(x[i]) || bad(y[i]) || Double.isNaN(x[i]);
                boolean inside = Math.abs(x[i]) <= HALF && Math.abs(y[i]) <= HALF;
                if (none || (!inside && !outunit)) {
                    assertEquals(BAD, out[0][i], what + ", point " + i);
                    assertEquals(BAD, out[1][i], what + ", point " + i);
                } else {
                    double tolerance = inside ? 10.0 : 0.0;
                    assertEquals(x[i], out[0][i], tolerance, what + ", point " + i);
                    assertEquals(y[i], out[1][i], tolerance, what + ", point " + i);
                }
            }
            checkAgree(what, map, in, false);
        }
    }

    /** Calls in which no position is good. */
    @Test
    void hopeless() {
        SplineMap map = cubic();
        for (double value : new double[] {BAD, 1.0e4}) {
            double[][] in = new double[2][300];
            Arrays.fill(in[0], value);
            Arrays.fill(in[1], value);
            checkAgree("all " + value, map, in, false);
            for (double[] axis : checkAgree("all " + value, map, in, true)) {
                assertTrue(Arrays.stream(axis).allMatch(BlockCheck::bad), "all " + value);
            }
        }
    }

    /** Knots beyond the area that the spline covers. */
    @Test
    void wideKnots() {
        SplineMap map = makeSpline(4, 4, 30, 30, true);
        double[][] in = positions(MAXPOINT, 1.3 * HALF);
        for (boolean outunit : new boolean[] {false, true}) {
            map.setOutUnit(outunit);
            checkAgree("wide knots, OutUnit=" + outunit, map, in, true);
            checkAgree("wide knots, OutUnit=" + outunit, map, in, false);
        }
    }

    /** Targets whose inverse is just beyond the edge of the area covered. */
    @Test
    void edge() {
        SplineMap map = cubic();
        map.setInvTol(1.0e-3);
        // Step across the edge in small amounts, with other points between that take more iterations.
        double[][] in = new double[2][300];
        for (int i = 0; i < 300; i++) {
            in[0][i] = HALF;
            in[1][i] = -HALF + 13.0 * i;
        }
        double[][] target = map.transform(in, 300, true);
        for (int i = 0; i < 300; i++) {
            target[0][i] += i % 2 != 0 ? 0.01 * (i % 50) : -500.0;
        }
        double[][] out = checkAgree("edge", map, target, false);
        int nbad = 0;
        for (int i = 0; i < 300; i++) {
            if (bad(out[0][i])) {
                nbad++;
            } else {
                assertTrue(Math.abs(out[0][i]) <= HALF && Math.abs(out[1][i]) <= HALF, "point " + i);
            }
        }
        assertTrue(nbad < 150, nbad + " bad");
    }

    /** The attributes that limit the inverse, and a point that has none. */
    @Test
    void limits() {
        SplineMap map = cubic();
        double[][] in = positions(300, 0.9 * HALF);
        for (int niter = 0; niter < 2; niter++) {
            map.setInvNiter(niter);
            map.setInvTol(0.0);
            for (double[] axis : checkAgree("limits", map, in, false)) {
                assertTrue(Arrays.stream(axis).allMatch(BlockCheck::bad), "InvNiter=" + niter);
            }
        }
        map.clear("InvNiter,InvTol");
        in[0][150] = 1.0e6;
        double[][] out = checkAgree("one hopeless point", map, in, false);
        for (int i = 0; i < 300; i++) {
            assertEquals(i == 150, bad(out[0][i]), "point " + i);
        }
    }

    /**
     * Values that are far too large, or infinite, have no position. The squares of some of these overflow.
     */
    @Test
    void farValues() {
        SplineMap map = cubic();
        double[] far = {1.0e6, 1.0e153, 1.0e155, -1.0e200, INF, -INF};
        for (boolean outunit : new boolean[] {false, true}) {
            map.setOutUnit(outunit);
            double[][] in = positions(300, 0.9 * HALF);
            for (int i = 0; i < far.length; i++) {
                in[0][20 + 40 * i] = far[i];
                in[1][40 + 40 * i] = far[i];
            }
            double[][] out = checkAgree("far values, OutUnit=" + outunit, map, in, false);
            for (int i = 0; i < 300; i++) {
                boolean isfar = i >= 20 && i <= 240 && i % 20 == 0;
                assertEquals(isfar, bad(out[0][i]), "OutUnit=" + outunit + ", point " + i);
                assertEquals(isfar, bad(out[1][i]), "OutUnit=" + outunit + ", point " + i);
            }
        }
    }

    /** The rates of change agree with finite differences, and do not depend on what has been transformed. */
    @Test
    void rates() {
        SplineMap map = cubic();
        double[][] in = positions(300, 0.99 * HALF);
        double[][] before = new double[300][4];
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 300; i++) {
                double[] at = {in[0][i], in[1][i]};
                for (int j = 0; j < 4; j++) {
                    double rate = map.rate(at, 1 + j / 2, 1 + j % 2);
                    if (pass == 0) {
                        double[][] near = {{at[0], at[0]}, {at[1], at[1]}};
                        near[j % 2][0] -= 0.05;
                        near[j % 2][1] += 0.05;
                        double[] end = map.transform(near, 2, true)[j / 2];
                        double difference = (end[1] - end[0]) / (near[j % 2][1] - near[j % 2][0]);
                        assertEquals(difference, rate, 1.0e-6, "rate " + j + " at point " + i);
                        before[i][j] = rate;
                    } else {
                        assertEquals(before[i][j], rate, "rate " + j + " at point " + i);
                    }
                }
            }
            map.transform(new double[][] {in[1], in[0]}, 300, true);
        }
        // If the knots of an axis all coincide, there is no value or derivative anywhere.
        double[] same = {1.0, 1.0, 1.0, 1.0, 1.0, 1.0};
        double[] knots = {0.0, 1.0, 2.0, 3.0, 4.0, 5.0};
        double[] c = new double[25];
        assertEquals(BAD, new SplineMap(1, 1, 5, 5, same, knots, c, c).rate(new double[] {1.0, 1.0}, 1, 1));
    }
}
