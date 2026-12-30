package uk.ac.starlink.ast.internal.vmath;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.function.DoubleBinaryOperator;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of C {@code ast_tester/testvmath.c}, with the cases that Rust's {@code vmath/atan2.rs},
 * {@code vmath/sincos.rs} and {@code vmath/mod.rs} add: the sine, cosine and arctangent of {@link
 * VMath}, and the conversion of blocks of points.
 *
 * <p>Java has the arithmetic without fused multiply-adds alone, so the values of the fixtures that are
 * marked with a prime are not used, and the residual is compared with its exact value, rounded, in place
 * of the fused one. It can read no floating-point exception flags, so {@code test_covers_quiet}, {@code
 * test_block_quiet} and that part of {@code test_block_bad} have no counterpart, and it has one build of
 * each loop, so {@code test_builds} becomes a comparison of blocks with single points.
 */
class VMathTest {

    private static final double BAD = -Double.MAX_VALUE;
    private static final double INF = Double.POSITIVE_INFINITY;
    private static final double PIBY2 = Math.PI / 2;

    /** The number of points in the largest block of {@code testvmath.c}. */
    private static final int NB = 256;

    // ------------------------------------------------------------------
    // Test values
    // ------------------------------------------------------------------

    /** C's deterministic sequence of values in [0,1) (SplitMix64). */
    private static final class Uniform {

        private long seed;

        Uniform(long seed) {
            this.seed = seed;
        }

        double next() {
            seed += 0x9e3779b97f4a7c15L;
            long z = seed;
            z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
            z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
            z ^= z >>> 31;
            return (z >>> 11) / 9007199254740992.0;
        }

        /** A value of either sign whose magnitude is from 2^-40 to 2^40. */
        double spread() {
            double v = Math.scalb(1.0 + next(), (int) (next() * 80.0) - 40);
            return next() < 0.5 ? -v : v;
        }
    }

    /** The double {@code k} places along from {@code v}, away from zero if {@code k} is positive. */
    private static double step(double v, int k) {
        return Double.longBitsToDouble(Double.doubleToRawLongBits(v) + k);
    }

    /** The number of doubles between two finite values. */
    private static double ulps(double a, double b) {
        long ia = Double.doubleToRawLongBits(a);
        long ib = Double.doubleToRawLongBits(b);
        ia = ia < 0 ? Long.MIN_VALUE - ia : ia;
        ib = ib < 0 ? Long.MIN_VALUE - ib : ib;
        return ia < 0 == ib < 0 ? Math.abs(ia - ib) : Math.abs((double) ia) + Math.abs((double) ib);
    }

    private static void assertSame(double want, double got, String what) {
        // The text is made only for a failure, since some tests make millions of comparisons.
        if (Double.doubleToLongBits(want) != Double.doubleToLongBits(got)) {
            assertEquals(want, got, what);
        }
    }

    // ------------------------------------------------------------------
    // The reference: double-double arithmetic, a value being hi + lo with lo no more than half an
    // ULP of hi
    // ------------------------------------------------------------------

    private static final class Dd {

        final double hi;
        final double lo;

        Dd(double hi, double lo) {
            this.hi = hi;
            this.lo = lo;
        }

        static Dd twoSum(double a, double b) {
            double s = a + b;
            double bb = s - a;
            return new Dd(s, (a - (s - bb)) + (b - bb));
        }

        private static Dd quickSum(double a, double b) {
            double s = a + b;
            return new Dd(s, b - (s - a));
        }

        static Dd twoProd(double a, double b) {
            double ca = 134217729.0 * a;
            double cb = 134217729.0 * b;
            double ah = ca - (ca - a);
            double bh = cb - (cb - b);
            double al = a - ah;
            double bl = b - bh;
            double p = a * b;
            return new Dd(p, ((ah * bh - p) + ah * bl + al * bh) + al * bl);
        }

        Dd negate() {
            return new Dd(-hi, -lo);
        }

        Dd plus(Dd b) {
            Dd s = twoSum(hi, b.hi);
            return quickSum(s.hi, s.lo + (lo + b.lo));
        }

        Dd times(Dd b) {
            Dd p = twoProd(hi, b.hi);
            return quickSum(p.hi, p.lo + (hi * b.lo + lo * b.hi));
        }

        Dd over(double d) {
            double q = hi / d;
            Dd p = twoProd(q, d);
            return quickSum(q, (((hi - p.hi) - p.lo) + lo) / d);
        }

        double round() {
            return lo == 0.0 ? hi : hi + lo;
        }
    }

    /**
     * The Taylor series of a sine or cosine, from its first term, the square of the argument, and the
     * power of the argument in the first term.
     */
    private static Dd series(Dd first, Dd r2, double power) {
        Dd sum = first;
        Dd term = first;
        double n = power;
        for (int i = 0; i < 40; i++) {
            term = term.times(r2).over(-(n + 1.0) * (n + 2.0));
            sum = sum.plus(term);
            if (Math.abs(term.hi) < Math.abs(sum.hi) * 1.0e-40) {
                break;
            }
            n += 2.0;
        }
        return sum;
    }

    private static final double[] PIO2 = {PIBY2, 6.123233995736766e-17, -1.4973849048591698e-33, 5.562271104316826e-50};

    /**
     * The sine and cosine of {@code x} as double-doubles, for {@code |x|} up to 2^30. The argument is
     * reduced by a multiple of pi/2, held as four doubles, with the products summed exactly as a
     * non-overlapping expansion.
     */
    private static Dd[] sincos(double x) {
        if (Math.abs(x) < 1.0 / 67108864.0) {
            return new Dd[] {new Dd(x, -x * x * x / 6.0), new Dd(1.0, -x * x / 2.0)};
        }
        double k = Math.floor(x * 0.6366197723675814 + 0.5);
        double[] terms = new double[9];
        terms[0] = x;
        for (int i = 0; i < 4; i++) {
            Dd p = Dd.twoProd(k, PIO2[i]);
            terms[2 * i + 1] = -p.hi;
            terms[2 * i + 2] = -p.lo;
        }
        double[] part = new double[10];
        int npart = 0;
        for (double term : terms) {
            double t = term;
            int nkept = 0;
            for (int j = 0; j < npart; j++) {
                Dd sum = Dd.twoSum(t, part[j]);
                if (sum.lo != 0.0) {
                    part[nkept++] = sum.lo;
                }
                t = sum.hi;
            }
            part[nkept++] = t;
            npart = nkept;
        }
        Dd r = new Dd(0.0, 0.0);
        for (int j = npart - 1; j >= 0; j--) {
            r = r.plus(new Dd(part[j], 0.0));
        }
        Dd r2 = r.times(r);
        Dd sr = series(r, r2, 1.0);
        Dd cr = series(new Dd(1.0, 0.0), r2, 0.0);
        int quadrant = (int) ((long) k & 3);
        if (quadrant == 0) {
            return new Dd[] {sr, cr};
        } else if (quadrant == 1) {
            return new Dd[] {cr, sr.negate()};
        } else if (quadrant == 2) {
            return new Dd[] {sr.negate(), cr.negate()};
        } else {
            return new Dd[] {cr.negate(), sr};
        }
    }

    /**
     * The arctangent of {@code y/x}, rounded once. {@code Math.atan2} supplies only a starting value,
     * which is corrected in double-double arithmetic.
     */
    private static double atan2Exact(double y, double x) {
        int e = Math.getExponent(Math.max(Math.abs(y), Math.abs(x))) + 1;
        double sy = Math.scalb(y, -e);
        double sx = Math.scalb(x, -e);
        double t = Math.atan2(sy, sx);
        Dd[] sc = sincos(t);
        Dd num = new Dd(sy, 0.0).times(sc[1]).plus(new Dd(sx, 0.0).times(sc[0]).negate());
        Dd den = new Dd(sx, 0.0).times(sc[1]).plus(new Dd(sy, 0.0).times(sc[0]));
        return new Dd(t, 0.0).plus(new Dd(num.hi / den.hi, 0.0)).round();
    }

    // ------------------------------------------------------------------
    // The kernels
    // ------------------------------------------------------------------

    private static double hex(String s) {
        return Double.longBitsToDouble(Long.parseUnsignedLong(s, 16));
    }

    /** The kernels give the bits that C's do without fused arithmetic. */
    @Test
    void kernelsGiveTheBitsOfTheCLibrary() {
        int n = 0;
        for (String line : Fixtures.read("vmath/kernels.txt").split("\n", -1)) {
            String[] w = line.split(" ", -1);
            if ("A".equals(w[0])) {
                double y = hex(w[1]);
                double x = hex(w[2]);
                assertTrue(VMath.atan2Covers(y, x), line);
                assertSame(hex(w[3]), VMath.atan2(y, x), line);
                n++;
            } else if ("S".equals(w[0])) {
                double x = hex(w[1]);
                assertTrue(VMath.sinCosCovers(x), line);
                assertSame(hex(w[2]), VMath.sin(x), line);
                assertSame(hex(w[3]), VMath.cos(x), line);
                n++;
            } else {
                assertTrue(line.isEmpty() || line.charAt(0) == '#', line);
            }
        }
        assertEquals(3000, n);
    }

    private static double checkAtan2(double y, double x) {
        double want = atan2Exact(y, x);
        double got = VMath.atan2(y, x);
        double d = ulps(got, want);
        if (d > 1.0) {
            assertEquals(want, got, "atan2(" + y + "," + x + ")");
        }
        return d;
    }

    /** The arctangent is within one ULP of the exact value. */
    @Test
    void atan2IsWithinOneUlp() {
        double total = 0.0;
        Uniform u = new Uniform(1L);
        for (int i = 0; i < 500000; i++) {
            double lon = 2.0 * Math.PI * u.next();
            double lat = Math.PI * (u.next() - 0.5);
            total += checkAtan2(lat, lon);
            double y = u.spread();
            double x = u.spread();
            total += checkAtan2(y, x);
        }
        for (double edge : new double[] {7.0 / 16.0, 11.0 / 16.0, 19.0 / 16.0, 39.0 / 16.0, 1.0}) {
            for (int k = -3; k <= 3; k++) {
                double r = step(edge, k);
                for (int q = 0; q < 4; q++) {
                    double sy = (q & 1) != 0 ? -1.0 : 1.0;
                    double sx = (q & 2) != 0 ? -1.0 : 1.0;
                    total += checkAtan2(sy * r, sx);
                    total += checkAtan2(sy * r * 3.5, sx * 3.5);
                }
            }
        }
        // Pairs where the rounding of y / x would carry into the result.
        total += checkAtan2(0.23205091756292417, 0.9253975077794019);
        total += checkAtan2(4.531536751418496e5, 7.249072995150625e6);
        // A kernel that is never rounded the other way is not the kernel.
        assertTrue(total > 0.0);
    }

    private static double checkSincos(double x) {
        Dd[] want = sincos(x);
        double s = VMath.sin(x);
        double c = VMath.cos(x);
        double ds = ulps(s, want[0].round());
        double dc = ulps(c, want[1].round());
        if (ds > 1.0) {
            assertEquals(want[0].round(), s, "sin(" + x + ")");
        }
        if (dc > 1.0) {
            assertEquals(want[1].round(), c, "cos(" + x + ")");
        }
        return ds + dc;
    }

    /** The sine and cosine are within one ULP of the exact values. */
    @Test
    void sinAndCosAreWithinOneUlp() {
        double total = 0.0;
        Uniform u = new Uniform(2L);
        for (int i = 0; i < 500000; i++) {
            total += checkSincos(4.0 * Math.PI * (u.next() - 0.5));
            double x = u.spread();
            if (Math.abs(x) <= 1.0e6) {
                total += checkSincos(x);
            }
        }
        for (int k = -40; k <= 40; k++) {
            for (int d = -2; k != 0 && d <= 2; d++) {
                total += checkSincos(step(k * (PIBY2 / 2.0), d));
            }
        }
        // Large multiples of pi/2, where the reduction cancels most heavily.
        for (int i = 0; i < 100000; i++) {
            int k = 1 + (int) (636000.0 * u.next());
            total += checkSincos(step(k * PIBY2, i % 5 - 2));
        }
        // The argument at which macOS's libm on x86-64 is furthest from the sine.
        total += checkSincos(-6.452961993231616e5);
        assertTrue(total > 0.0);
    }

    /** The exact value of {@code y - q * x}, rounded once, as a fused multiply-add gives it. */
    @SuppressWarnings("PMD.AvoidDecimalLiteralsInBigDecimalConstructor") // The exact values are wanted.
    private static double exactResidual(double y, double q, double x) {
        return new BigDecimal(y)
                .subtract(new BigDecimal(q).multiply(new BigDecimal(x)))
                .doubleValue();
    }

    private static void checkResidual(double y, double x) {
        double got = VMath.residual(y, y / x, x);
        double want = exactResidual(y, y / x, x);
        if (got != want) {
            assertEquals(want, got, "the residual of " + y + "/" + x);
        }
    }

    /**
     * The arguments accepted for an arctangent, at each limit, in every quadrant. Where they are
     * accepted the residual is exact.
     */
    @Test
    void atan2CoversItsLimits() {
        double big = Math.scalb(1.0, 511);
        double least = Math.scalb(1.0, -967);
        double p55 = Math.scalb(1.0, 55);
        double p62 = Math.scalb(1.0, 62);
        double m960 = Math.scalb(1.0, -960);
        double p510 = Math.scalb(1.0, 510);
        double[][] yes = {
            {step(big, -1), 1.0},
            {1.0, step(big, -1)},
            {least, 1.0},
            // The quotient at 2^511.
            {step(p510, -1), 0.5},
            // The quotient at the least normal double.
            {least, p55},
            {least, step(p55, -1)},
            {m960, p62},
            {1.0e-280, -1.0e10},
            {1.0e150, 1.0e-3}
        };
        double[][] no = {
            {big, 1.0},
            {1.0, big},
            {step(least, -1), 1.0},
            {p510, 0.5},
            {least, step(p55, 1)},
            {m960, step(p62, 1)},
            {1.0e-300, -1.0e300},
            {1.0e-300, 1.0},
            {1.0, 1.0e300},
            {1.0e300, 1.0},
            {0.0, 1.0},
            {1.0, 0.0},
            {INF, 1.0},
            {1.0, INF},
            {Double.NaN, 1.0},
            {1.0, Double.NaN}
        };
        for (int q = 0; q < 4; q++) {
            double sy = (q & 1) != 0 ? -1.0 : 1.0;
            double sx = (q & 2) != 0 ? -1.0 : 1.0;
            for (double[] c : yes) {
                assertTrue(VMath.atan2Covers(sy * c[0], sx * c[1]), c[0] + "/" + c[1]);
                checkResidual(sy * c[0], sx * c[1]);
                checkAtan2(sy * c[0], sx * c[1]);
            }
            for (double[] c : no) {
                assertFalse(VMath.atan2Covers(sy * c[0], sx * c[1]), c[0] + "/" + c[1]);
            }
        }
    }

    /**
     * Over the whole range of magnitudes, the residual is exact wherever {@code atan2Covers} accepts
     * the arguments, and not wherever it does not.
     */
    @Test
    void atan2CoversOnlyWhereTheResidualIsExact() {
        Uniform u = new Uniform(0x5eed_a7a2L);
        int covered = 0;
        int inexact = 0;
        for (int i = 0; i < 100000; i++) {
            double[] v = new double[2];
            for (int j = 0; j < 2; j++) {
                v[j] = (1.0 + u.next()) * Math.scalb(1.0, (int) (u.next() * 2098.0) - 1074);
                v[j] = u.next() < 0.5 ? -v[j] : v[j];
            }
            double q = v[0] / v[1];
            if (VMath.atan2Covers(v[0], v[1])) {
                covered++;
                checkResidual(v[0], v[1]);
            } else if (Math.abs(q) <= Double.MAX_VALUE
                    && VMath.residual(v[0], q, v[1]) != exactResidual(v[0], q, v[1])) {
                inexact++;
            }
        }
        assertTrue(covered > 10000, covered + " covered");
        assertTrue(inexact > 0);
    }

    /** The arguments accepted for a sine and cosine. */
    @Test
    void sinCosCoversItsLimits() {
        for (double x : new double[] {0.0, Double.NaN, INF, 1.0e7, step(1.0e6, 1), Double.MAX_VALUE}) {
            assertFalse(VMath.sinCosCovers(x) || VMath.sinCosCovers(-x), "" + x);
        }
        for (double x : new double[] {Double.MIN_VALUE, 1.0e-300, 1.0, 1.0e6}) {
            assertTrue(VMath.sinCosCovers(x) && VMath.sinCosCovers(-x), "" + x);
        }
    }

    /**
     * The functions for any argument use the kernels where those accept it, and {@link Math}
     * elsewhere. The sine of a zero has its sign.
     */
    @Test
    void singleValues() {
        double[] v = {0.0, -0.0, 1.0, -1.0, 0.3, -2.5, 1.0e7, -1.0e7, 1.0e-310, 1.0e200, INF, -INF, Double.NaN};
        for (double a : v) {
            for (double b : v) {
                double want = VMath.atan2Covers(a, b) ? VMath.atan2(a, b) : Math.atan2(a, b);
                assertSame(want, VMath.atan2Value(a, b), "atan2(" + a + "," + b + ")");
            }
            boolean covers = VMath.sinCosCovers(a);
            assertSame(covers ? VMath.sin(a) : Math.sin(a), VMath.sinValue(a), "sin(" + a + ")");
            assertSame(covers ? VMath.cos(a) : Math.cos(a), VMath.cosValue(a), "cos(" + a + ")");
        }
        assertSame(-0.0, VMath.sinValue(-0.0), "sin(-0)");
        assertSame(1.0, VMath.cosValue(-0.0), "cos(-0)");
    }

    // ------------------------------------------------------------------
    // Blocks of points
    // ------------------------------------------------------------------

    /** What a point with no bad values, away from the poles, should give. */
    private static double[] oneForward(double x, double y, double z) {
        double d2 = x * x + y * y;
        return new double[] {
            d2 == 0.0 ? 0.0 : VMath.atan2Value(y, x), z == 0.0 ? 0.0 : VMath.atan2Value(z, Math.sqrt(d2))
        };
    }

    private static double[] oneInverse(double lon, double lat) {
        double cb = VMath.cosValue(lat);
        return new double[] {VMath.cosValue(lon) * cb, VMath.sinValue(lon) * cb, VMath.sinValue(lat)};
    }

    /** The longitudes and latitudes of directions in all parts of the sphere. */
    private static double[][] directions(int n) {
        double[][] sph = new double[2][n];
        for (int i = 0; i < n; i++) {
            sph[0][i] = -3.0 + 6.1 * i / n;
            sph[1][i] = -1.5 + 3.02 * ((37 * i) % n) / n;
        }
        return sph;
    }

    /** Vectors of several lengths in those directions. */
    private static double[][] vectors(int n) {
        double[][] sph = directions(n);
        double[][] cart = new double[3][n];
        double[] lengths = {1.0, 1000.0, 0.02};
        for (int i = 0; i < n; i++) {
            double r = lengths[i % 3];
            cart[0][i] = r * Math.cos(sph[0][i]) * Math.cos(sph[1][i]);
            cart[1][i] = r * Math.sin(sph[0][i]) * Math.cos(sph[1][i]);
            cart[2][i] = r * Math.sin(sph[1][i]);
        }
        return cart;
    }

    /** Arrays of {@code n} values, with some beyond that must not be written. */
    private static double[][] outputs(int naxes, int n) {
        double[][] out = new double[naxes][n + 3];
        for (double[] axis : out) {
            java.util.Arrays.fill(axis, 99.0);
        }
        return out;
    }

    private static double[][] cartToSph(int n, double polarlong, double bad, double[][] in) {
        double[][] out = outputs(2, n);
        VMath.cartToSph(n, polarlong, in[0], in[1], in[2], out[0], out[1], bad);
        return out;
    }

    private static double[][] sphToCart(int n, double bad, double[][] in) {
        double[][] out = outputs(3, n);
        VMath.sphToCart(n, in[0], in[1], out[0], out[1], out[2], bad);
        return out;
    }

    private static void assertPoint(double[] want, double[][] got, int n, int i, String what) {
        for (int j = 0; j < want.length; j++) {
            assertSame(want[j], got[j][i], what + ": output " + (j + 1) + " of point " + i + " of " + n);
        }
    }

    private static void assertNothingBeyond(double[][] got, int n) {
        for (double[] axis : got) {
            for (int i = n; i < axis.length; i++) {
                assertEquals(99.0, axis[i], "a value beyond the " + n + " points");
            }
        }
    }

    /**
     * Each point of a block, of whatever size, has the value that the functions for a single value
     * give, including points with a zero coordinate.
     */
    @Test
    void blockValues() {
        int max = 1000;
        double[][] cart = vectors(max);
        double[][] sph = directions(max);
        cart[1][2] = 0.0;
        cart[2][5] = 0.0;
        cart[0][6] = 0.0;
        sph[1][1] = 0.0;
        sph[0][4] = -0.0;
        sph[0][100] = 1.0e7;
        for (int n : new int[] {1, 2, 3, 7, 15, 16, 17, 31, 32, 33, 63, 64, 65, 127, 128, 129, 255, NB, 257, max}) {
            double[][] fwd = cartToSph(n, 1.5, BAD, cart);
            double[][] inv = sphToCart(n, BAD, sph);
            for (int i = 0; i < n; i++) {
                assertPoint(oneForward(cart[0][i], cart[1][i], cart[2][i]), fwd, n, i, "forward");
                assertPoint(oneInverse(sph[0][i], sph[1][i]), inv, n, i, "inverse");
            }
            assertNothingBeyond(fwd, n);
            assertNothingBeyond(inv, n);
        }
    }

    /**
     * The same for many random points, whose coordinates have like magnitudes or very different ones,
     * with special points among them.
     */
    @Test
    void blocksOfRandomValues() {
        Uniform u = new Uniform(3L);
        double[] odd = {0.0, -0.0, Double.MIN_VALUE, 1.0e-300, 1.0e-160, 1.0e-80, 1.0e80, 1.0e150, 1.0e200, INF, -INF};
        for (int k = 0; k < 4000; k++) {
            double[][] p = new double[3][NB];
            for (double[] axis : p) {
                for (int i = 0; i < NB; i++) {
                    axis[i] = (k & 1) != 0 ? u.spread() : 6.0 * (u.next() - 0.5);
                }
            }
            for (int j = 0; j < 8; j++) {
                p[(k + j) % 3][(k + 29 * j) % NB] = odd[(k / 3 + j) % odd.length];
            }
            double[][] fwd = cartToSph(NB, 1.5, BAD, p);
            double[][] inv = sphToCart(NB, BAD, p);
            for (int i = 0; i < NB; i++) {
                double[] want = oneForward(p[0][i], p[1][i], p[2][i]);
                double mxerr = Math.abs(1000.0 * p[2][i]) * Math.ulp(1.0);
                if (Math.abs(p[0][i]) < mxerr && Math.abs(p[1][i]) < mxerr) {
                    want = new double[] {1.5, p[2][i] < 0.0 ? -PIBY2 : PIBY2};
                }
                assertPoint(want, fwd, NB, i, "forward");
                want = oneInverse(p[0][i], p[1][i]);
                for (int j = 0; j < 3; j++) {
                    want[j] = Double.isNaN(want[j]) ? BAD : want[j];
                }
                assertPoint(want, inv, NB, i, "inverse");
            }
        }
    }

    /**
     * Blocks in which every longitude, every latitude or both are small, so that no angle needs to be
     * reduced, give what one angle gives; and so do blocks with one angle just over the limit.
     */
    @Test
    void blocksOfSmallAngles() {
        Uniform u = new Uniform(5L);
        double limit = 0.785;
        double[] odd = {0.0, -0.0, Double.MIN_VALUE, -1.0e-300, 1.0e-160, limit, -limit, Math.nextUp(limit), 0.7854, 2.0
        };
        for (int k = 0; k < 600; k++) {
            double[][] p = new double[2][NB];
            for (int j = 0; j < 2; j++) {
                double size = ((k >> j) & 1) != 0 ? 3.0 : limit * Math.pow(10.0, -(k / 4) % 12);
                for (int i = 0; i < NB; i++) {
                    p[j][i] = 2.0 * size * (u.next() - 0.5);
                }
            }
            p[(k / 4) % 2][(7 * k) % NB] = odd[(k / 8) % odd.length];
            double[][] got = sphToCart(NB, BAD, p);
            for (int i = 0; i < NB; i++) {
                assertPoint(oneInverse(p[0][i], p[1][i]), got, NB, i, "small angles");
            }
        }
    }

    /**
     * Blocks of vectors for which every quotient y/x, every latitude or both are small, so that no
     * arctangent needs its argument reduced, give what one vector gives; and so do blocks with one vector
     * at or beyond the limit.
     */
    @Test
    void blocksOfSmallQuotients() {
        Uniform u = new Uniform(6L);
        double limit = 0.4375;
        double[] odd = {
            0.0, -0.0, Double.MIN_VALUE, -1.0e-100, Math.nextDown(limit), -limit, Math.nextUp(limit), 3.0, 1.0e3
        };
        for (int k = 0; k < 600; k++) {
            double[][] p = new double[3][NB];
            double sizeY = (k & 1) != 0 ? 3.0 : limit * Math.pow(10.0, -(k / 4) % 9);
            double sizeZ = (k & 2) != 0 ? 3.0 : limit * Math.pow(10.0, -(k / 4) % 9);
            for (int i = 0; i < NB; i++) {
                p[0][i] = u.next() < 0.5 ? -1.0 : 1.0;
                p[1][i] = 2.0 * sizeY * (u.next() - 0.5);
                p[2][i] = 2.0 * sizeZ * (u.next() - 0.5);
            }
            p[1 + (k / 4) % 2][(7 * k) % NB] = odd[(k / 8) % odd.length];
            double[][] got = cartToSph(NB, 1.5, BAD, p);
            for (int i = 0; i < NB; i++) {
                assertPoint(oneForward(p[0][i], p[1][i], p[2][i]), got, NB, i, "small quotients");
            }
        }
    }

    /**
     * A bad coordinate, marked by either bad value, makes its own point bad, in the bad value asked
     * for, and leaves the others alone.
     */
    @Test
    void blockWithABadPoint() {
        for (int axis = 0; axis < 5; axis++) {
            boolean fwd = axis < 3;
            double[][] in = fwd ? vectors(NB) : directions(NB);
            double[] changed = in[fwd ? axis : axis - 3];
            for (int where : new int[] {0, 1, 254, 255}) {
                double save = changed[where];
                double[][] want = fwd ? cartToSph(NB, 1.5, BAD, in) : sphToCart(NB, BAD, in);
                for (double mark : new double[] {BAD, Double.NaN}) {
                    for (double bad : new double[] {BAD, Double.NaN}) {
                        changed[where] = mark;
                        double[][] got = fwd ? cartToSph(NB, 1.5, bad, in) : sphToCart(NB, bad, in);
                        changed[where] = save;
                        for (int j = 0; j < want.length; j++) {
                            want[j][where] = bad;
                            for (int i = 0; i < NB; i++) {
                                assertSame(want[j][i], got[j][i], "axis " + axis + " bad at " + where + ", point " + i);
                            }
                        }
                    }
                }
            }
        }
    }

    /** The poles have the supplied longitude. The zero vector is at (0,0). */
    @Test
    void blockWithPoles() {
        double[][] in = {{0.0, 1.0e-14, 0.0, 0.0}, {0.0, 0.0, 0.0, 0.0}, {1.0, 1.0, -1.0, 0.0}};
        double[][] want = {{1.5, PIBY2}, {1.5, PIBY2}, {1.5, -PIBY2}, {0.0, 0.0}};
        double[][] got = cartToSph(4, 1.5, BAD, in);
        for (int i = 0; i < 4; i++) {
            assertPoint(want[i], got, 4, i, "pole");
        }
    }

    /** Each function agrees with that of {@link Math} to two ULP. */
    @Test
    void kernelsAreNearTheFunctionsOfMath() {
        DoubleBinaryOperator[] pairs = {
            (a, b) -> ulps(VMath.atan2(a, b), Math.atan2(a, b)),
            (a, b) -> ulps(VMath.sin(a), Math.sin(a)),
            (a, b) -> ulps(VMath.cos(b), Math.cos(b))
        };
        Uniform u = new Uniform(4L);
        for (int i = 0; i < 100000; i++) {
            double a = 6.0 * (u.next() - 0.5);
            double b = 6.0 * (u.next() - 0.5);
            for (DoubleBinaryOperator pair : pairs) {
                assertTrue(pair.applyAsDouble(a, b) <= 2.0, a + " " + b);
            }
        }
    }
}
