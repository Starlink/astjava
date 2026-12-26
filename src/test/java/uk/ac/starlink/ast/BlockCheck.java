package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;

/**
 * What the tests of evaluation in blocks share, as in C's {@code testpolymapblock.c}, {@code
 * testchebymapblock.c} and {@code testmatrixmapblock.c}: a Mapping must give the same results
 * however many points it transforms at once.
 *
 * <p>C also checks that one call raises no floating-point exception that small calls do not, and
 * transforms in place. Java can read no such flags and its transforms write to new arrays, so neither
 * check has a counterpart here.
 */
final class BlockCheck {

    /** C's deterministic sequence of values, from its seed. */
    private long seed = 42L;

    /** The next {@code n} values, each in [lo, hi). */
    double[] fill(int n, double lo, double hi) {
        double[] a = new double[n];
        for (int i = 0; i < n; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            a[i] = lo + (hi - lo) * ((seed >>> 11) / 9007199254740992.0);
        }
        return a;
    }

    /** Whether a value is {@code AST__BAD}. */
    static boolean bad(double v) {
        return v == AstObject.AST__BAD;
    }

    /**
     * Transforms the points in one call and in calls of {@code chunk} points, with bad values as
     * {@code AST__BAD} and again as NaN, and requires every output of the two to have the same
     * bits, NaNs being equal.
     *
     * @return the outputs of the one call, with bad values as {@code AST__BAD}
     */
    static double[][] assertAgree(String what, Mapping map, double[][] in, boolean forward, int chunk) {
        double[][] one = transform(map, in, forward, in[0].length, false);
        assertSame(what, one, transform(map, in, forward, chunk, false), chunk);
        double[][] nan = new double[in.length][];
        for (int a = 0; a < in.length; a++) {
            nan[a] = Arrays.stream(in[a]).map(v -> bad(v) ? Double.NaN : v).toArray();
        }
        assertSame(
                what + " (NaN for bad)",
                transform(map, nan, forward, in[0].length, true),
                transform(map, nan, forward, chunk, true),
                chunk);
        return one;
    }

    /** Requires two sets of outputs to have the same bits, NaNs being equal. */
    static void assertSame(String what, double[][] one, double[][] many, int chunk) {
        assertEquals(one.length, many.length, what);
        for (int o = 0; o < one.length; o++) {
            for (int i = 0; i < one[o].length; i++) {
                if (Double.doubleToLongBits(one[o][i]) != Double.doubleToLongBits(many[o][i])) {
                    assertEquals(
                            one[o][i],
                            many[o][i],
                            what + ": output " + (o + 1) + " of point " + i + " in one call of " + one[o].length
                                    + " points and in calls of " + chunk);
                }
            }
        }
    }

    /** A hash of the bits of every value, all NaNs being equal. */
    static long hash(double[][] values) {
        long h = 1L;
        for (double[] axis : values) {
            for (double v : axis) {
                h = h * 1000003L + Double.doubleToLongBits(v);
                h ^= h >>> 29;
            }
        }
        return h;
    }

    /**
     * Requires the outputs of a square map's {@link PolyMap#withDerivatives} to be, bit for bit, the
     * map's own and then those of its {@link PolyMap#getJacobian}, output by output.
     */
    static void assertDerivatives(PolyMap map, double[][] in) {
        int n = map.getNin();
        int np = in[0].length;
        double[][] out = new double[n + n * n][np];
        map.polyTransform(map.withDerivatives(), in, np, out, AstObject.AST__BAD, AstObject.AST__BAD);
        double[][] want = new double[n + n * n][];
        System.arraycopy(map.transform(in, np, true), 0, want, 0, n);
        PolyMap[] jac = map.getJacobian();
        for (int j = 0; j < n; j++) {
            double[][] column = jac[j].transform(in, np, true);
            for (int i = 0; i < n; i++) {
                want[n + n * i + j] = column[i];
            }
        }
        assertSame("derivatives", out, want, np);
    }

    /** The points transformed in calls of at most {@code chunk} of them. */
    private static double[][] transform(Mapping map, double[][] in, boolean forward, int chunk, boolean nan) {
        int npoint = in[0].length;
        double[][] out = new double[forward ? map.getNout() : map.getNin()][npoint];
        for (int start = 0; start < npoint; start += chunk) {
            int n = Math.min(chunk, npoint - start);
            double[][] cin = new double[in.length][];
            for (int a = 0; a < in.length; a++) {
                cin[a] = Arrays.copyOfRange(in[a], start, start + n);
            }
            double[][] cout = new double[out.length][n];
            if (nan) {
                map.transformIntoNan(cin, n, forward, cout);
            } else {
                map.transformInto(cin, n, forward, cout);
            }
            for (int o = 0; o < out.length; o++) {
                System.arraycopy(cout[o], 0, out[o], start, n);
            }
        }
        return out;
    }
}
