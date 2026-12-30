package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;

/**
 * What the tests of evaluation in blocks share, as in C's {@code testpolymapblock.c}, {@code
 * testchebymapblock.c} and {@code testmatrixmapblock.c}: a Mapping must give the same results
 * however many points it transforms at once.
 *
 * <p>C also checks that no call raises a floating-point exception for a bad value, and that small calls
 * raise every exception that one call does. Java can read no such flags, so those checks have no
 * counterpart here. Nor has a transformation whose output arrays overlap its input arrays in part,
 * since two Java arrays are the same or have nothing in common.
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

    /** The values of the polynomials of {@link PolyMap#getJacobian}, with bad values as {@code AST__BAD}. */
    static double[][] jacobian(PolyMap map, double[][] in) {
        PolyMap.Terms jac = map.getJacobian();
        double[][] out = new double[jac.count()][in[0].length];
        map.polyTransform(jac, in, in[0].length, out, AstObject.AST__BAD);
        return out;
    }

    /**
     * Requires the first polynomials of {@link PolyMap#getJacobian} to give, bit for bit, the outputs of
     * the map, and all of them to give the same for a block as for one point at a time.
     */
    static void assertJacobian(PolyMap map, double[][] in) {
        int np = in[0].length;
        double[][] all = jacobian(map, in);
        assertEquals(map.getNout() * (1 + map.getNin()), all.length);
        assertSame("outputs", Arrays.copyOf(all, map.getNout()), map.transform(in, np, true), np);
        double[][] single = new double[all.length][np];
        for (int k = 0; k < np; k++) {
            int point = k;
            double[][] one = jacobian(
                    map, Arrays.stream(in).map(a -> new double[] {a[point]}).toArray(double[][]::new));
            for (int o = 0; o < all.length; o++) {
                single[o][k] = one[o][0];
            }
        }
        assertSame("polynomials", all, single, 1);
    }

    /**
     * Requires the inverse of the points to have the same bits when the map has been used, copied, dumped
     * and read back, and inverted twice. (C also unlocks and locks it, which Java's objects do not need.)
     */
    static void assertInverseAfterUse(Mapping map, double[][] in) {
        int np = in[0].length;
        double[][] ref = map.transform(in, np, false);
        assertSame("again", ref, map.transform(in, np, false), np);
        assertSame("copy", ref, ((Mapping) map.copy()).transform(in, np, false), np);
        Mapping read = (Mapping) ChannelText.read(ChannelText.dump(map));
        assertSame("read back", ref, read.transform(in, np, false), np);
        map.invert();
        assertSame("inverted", ref, map.transform(in, np, true), np);
        map.invert();
        assertSame("inverted twice", ref, map.transform(in, np, false), np);
    }

    /**
     * Requires a transformation of two coordinates to have the same bits when its output arrays are its
     * input arrays, and when they are those arrays in the other order.
     */
    static void assertInPlace(String what, Mapping map, double[][] in, boolean forward) {
        int np = in[0].length;
        for (double bad : new double[] {AstObject.AST__BAD, Double.NaN}) {
            double[][] want = new double[2][np];
            map.kernel(in, np, forward, want, bad);
            double[][] same = {in[0].clone(), in[1].clone()};
            map.kernel(same, np, forward, same, bad);
            assertSame(what + ", the same arrays", want, same, np);
            double[][] given = {in[0].clone(), in[1].clone()};
            double[][] swapped = {given[1], given[0]};
            map.kernel(given, np, forward, swapped, bad);
            assertSame(what + ", swapped arrays", want, swapped, np);
        }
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
