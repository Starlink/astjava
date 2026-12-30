package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testvpoly.c}: each method of {@link VPoly} is compared bit for bit
 * with a plain evaluation of one point at a time, which rounds every product and every sum. Blocks of
 * many sizes are used, so that the points left over from a whole number of vectors are checked too.
 *
 * <p>C tests each of its builds for particular processors, where Java has one. C's rows of powers are
 * parts of one array, with a distance between them that it varies; Java's are arrays of their own, whose
 * lengths are varied instead.
 */
class VPolyTest {

    /** The most inputs. */
    private static final int MXCOORD = 6;

    /** The highest power. */
    private static final int MXPOW = 9;

    /** Marks an element that must not be written. */
    private static final double MARK = -12345.678;

    /** The numbers of points in a block. */
    private static final int[] SIZES = {1, 2, 3, 7, 15, 16, 17, 255, 256};

    /** The highest powers. */
    private static final int[] MAXIMA = {0, 1, 2, 3, MXPOW};

    /** The state of C's sequence of values (SplitMix64), from its seed. */
    private long seed = 1L;

    /** The next value of the sequence, in [0, 1). */
    private double uniform() {
        seed += 0x9e3779b97f4a7c15L;
        long z = seed;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        z ^= z >>> 31;
        return (z >>> 11) / 9007199254740992.0;
    }

    /** Requires the same bits, all NaNs being equal. */
    private static void check(String test, int n, int point, double got, double want) {
        if (Double.doubleToLongBits(got) != Double.doubleToLongBits(want)) {
            assertEquals(want, got, test + ", point " + point + " of " + n);
        }
    }

    // The reference evaluations, of one point.

    private static double[] refPowers(int mxpow, double x) {
        double[] p = new double[Math.max(1, mxpow) + 1];
        p[0] = 1.0;
        p[1] = x;
        for (int ip = 2; ip <= mxpow; ip++) {
            p[ip] = p[ip - 1] * x;
        }
        return p;
    }

    private static double[] refCheby(int mxpow, double x) {
        double[] t = new double[Math.max(1, mxpow) + 1];
        t[0] = 1.0;
        t[1] = x;
        for (int ip = 2; ip <= mxpow; ip++) {
            double product = 2.0 * x * t[ip - 1];
            t[ip] = product + -t[ip - 2];
        }
        return t;
    }

    /** The sum of terms in which a zero power is left out rather than multiplied by. */
    private static double refSum(int nterm, double[] coeff, int[][] power, double[][] p) {
        double sum = 0.0;
        for (int k = 0; k < nterm; k++) {
            double t = coeff[k];
            for (int i = 0; i < power[k].length; i++) {
                if (power[k][i] > 0) {
                    t *= p[i][power[k][i]];
                }
            }
            sum += t;
        }
        return sum;
    }

    // The tests.

    /** Rows of powers or Chebyshev values, for a block and for one point. */
    private static void checkRows(String test, boolean cheby, int n, int length, int mxpow, double[] x) {
        // One more row than is needed, to see that it is not touched.
        double[][] rows = new double[MXPOW + 2][length];
        for (double[] row : rows) {
            Arrays.fill(row, MARK);
        }
        System.arraycopy(x, 0, rows[1], 0, n);
        // The rows of the input come after those of another.
        double[][] shifted = new double[rows.length + 2][];
        System.arraycopy(rows, 0, shifted, 2, rows.length);
        if (cheby) {
            VPoly.cheby(n, mxpow, shifted, 2);
        } else {
            VPoly.powers(n, mxpow, shifted, 2);
        }
        for (int point = 0; point < n; point++) {
            double[] want = cheby ? refCheby(mxpow, x[point]) : refPowers(mxpow, x[point]);
            double[] one = new double[MXPOW + 4];
            Arrays.fill(one, MARK);
            one[3] = x[point];
            if (cheby) {
                VPoly.cheby1(mxpow, one, 2);
            } else {
                VPoly.powers1(mxpow, one, 2);
            }
            check(test + " row 0", n, point, rows[0][point], MARK);
            for (int ip = 1; ip < MXPOW + 2; ip++) {
                double w = ip < want.length ? want[ip] : MARK;
                check(test + " row " + ip, n, point, rows[ip][point], w);
                check(test + " one point, power " + ip, n, point, one[ip + 2], w);
            }
        }
        for (double[] row : rows) {
            for (int point = n; point < length; point++) {
                check(test + " beyond the block", n, point, row[point], MARK);
            }
        }
    }

    @Test
    void rows() {
        for (boolean cheby : new boolean[] {false, true}) {
            for (int n : SIZES) {
                for (int mxpow : MAXIMA) {
                    double[] x = new double[n];
                    for (int point = 0; point < n; point++) {
                        x[point] = (2.0 * uniform() - 1.0) * (cheby ? 1.0 : 1.0E3);
                    }
                    String test = cheby ? "cheby" : "powers";
                    checkRows(test, cheby, n, n, mxpow, x);
                    checkRows(test, cheby, n, n + 5, mxpow, x);
                }
            }
        }
    }

    @Test
    void scale() {
        for (int n : SIZES) {
            double scale = 2.0 / (0.1 + uniform());
            double offset = -scale * uniform();
            double[] x0 = new double[n + 1];
            for (int point = 0; point <= n; point++) {
                x0[point] = uniform();
            }
            if (n > 2) {
                x0[1] = Double.POSITIVE_INFINITY;
            }
            double[] x = x0.clone();
            VPoly.scale(n, scale, offset, x);
            for (int point = 0; point < n; point++) {
                double product = x0[point] * scale;
                check("scale", n, point, x[point], product + offset);
                check("scale one point", n, point, VPoly.scale1(x0[point], scale, offset), product + offset);
            }
            check("scale beyond the block", n, n, x[n], x0[n]);
        }
    }

    /** The sum of the first terms at points whose inputs are {@code x[i][point]}. */
    private static void checkSum(
            String test, int n, int length, int ncoord, int nterm, double[] coeff, int[][] power, double[][] x) {
        int size = MXPOW + 1;
        int[] first = new int[ncoord];
        double[][] rows = new double[ncoord * size][length];
        double[][][] p = new double[n][ncoord][];
        for (int i = 0; i < ncoord; i++) {
            first[i] = i * size;
            // Row 0 is not used.
            Arrays.fill(rows[first[i]], MARK);
            for (int point = 0; point < n; point++) {
                p[point][i] = refPowers(MXPOW, x[i][point]);
                for (int ip = 1; ip <= MXPOW; ip++) {
                    rows[first[i] + ip][point] = p[point][i][ip];
                }
            }
        }
        VPoly.Series series = new VPoly.Series(nterm, coeff, power, first);
        double[] out = new double[n + 1];
        Arrays.fill(out, MARK);
        VPoly.sum(n, series, rows, new double[n], out);
        for (int point = 0; point < n; point++) {
            double want = refSum(nterm, coeff, power, p[point]);
            check(test, n, point, out[point], want);
            double[] one = new double[rows.length];
            for (int ip = 0; ip < one.length; ip++) {
                one[ip] = rows[ip][point];
            }
            check(test + " one point", n, point, VPoly.sum1(series, one), want);
        }
        check(test + " beyond the block", n, n, out[n], MARK);
    }

    /**
     * The terms use every combination of inputs: bit {@code i} of the number of a term says whether it
     * uses input {@code i}. So zero powers come in every position.
     */
    @Test
    void sum() {
        for (int ncoord = 1; ncoord <= MXCOORD; ncoord++) {
            int all = 1 << ncoord;
            double[] coeff = new double[all];
            int[][] power = new int[all][ncoord];
            for (int k = 0; k < all; k++) {
                coeff[k] = 2.0 * uniform() - 1.0;
                for (int i = 0; i < ncoord; i++) {
                    power[k][i] = (k >> i & 1) != 0 ? 1 + (int) (uniform() * MXPOW) : 0;
                }
            }
            double[][] x = new double[ncoord][VPoly.BLOCK];
            for (double[] axis : x) {
                for (int point = 0; point < VPoly.BLOCK; point++) {
                    axis[point] = 3.0 * uniform() - 1.5;
                }
            }
            String test = "sum of " + ncoord + " inputs";
            for (int n : SIZES) {
                checkSum(test, n, n, ncoord, all, coeff, power, x);
                checkSum(test, n, n + 5, ncoord, all, coeff, power, x);
            }
            // Each term by itself, and each pair of neighbours.
            for (int k = 0; k < all; k++) {
                for (int m = 1; m <= 2 && k + m <= all; m++) {
                    checkSum(
                            test + " term " + k,
                            17,
                            17,
                            ncoord,
                            m,
                            Arrays.copyOfRange(coeff, k, k + m),
                            Arrays.copyOfRange(power, k, k + m),
                            x);
                }
            }
        }
    }

    /** Values that overflow, are not finite, or are negative zero. */
    @Test
    void special() {
        double[] special = {
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            Double.NaN,
            1.0E200,
            -1.0E200,
            -0.0,
            0.0,
            Double.MIN_VALUE
        };
        double[] coeff = {-0.0, 1.0, -1.0, 1.0E200, 0.5};
        int[][] power = {{0, 0}, {1, 0}, {0, 3}, {3, 1}, {1, 1}};
        double[][] x = new double[2][64];
        for (int point = 0; point < 64; point++) {
            x[0][point] = special[point % 8];
            x[1][point] = special[point / 8];
        }
        for (int k = 0; k < 5; k++) {
            checkSum("special term " + k, 64, 64, 2, 1, new double[] {coeff[k]}, new int[][] {power[k]}, x);
        }
        checkSum("special", 64, 64, 2, 5, coeff, power, x);
        checkRows("special powers", false, 64, 64, MXPOW, x[0]);
        checkRows("special cheby", true, 64, 64, MXPOW, x[0]);

        // A sum of no terms is +0.0.
        checkSum("no terms", 64, 64, 2, 0, coeff, power, x);
    }
}
