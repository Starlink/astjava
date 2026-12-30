package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The arithmetic of polynomials, C's {@code vpoly.c}, in loops that the JIT compiler can vectorise.
 *
 * <p>The methods form the powers, or Chebyshev values, of the inputs of a polynomial and add up its
 * terms. Those for a block of points have the loop over points innermost, each in a method of its own
 * with no branches and no calls, whose arrays all have the same index. There is a method for one point
 * to match each of them, which gives the same bits. Every product and every sum is rounded, so all
 * processors give the same results. The methods know nothing of bad values.
 */
final class VPoly {

    /** The number of points that callers put in a block, C's {@code AST__VPOLY_BLOCK}. */
    static final int BLOCK = 256;

    private VPoly() {}

    /**
     * The terms of one output of a polynomial, as {@link #sum} and {@link #sum1} use them. C works out which
     * powers a term uses each time that it evaluates the term; here it is done once.
     */
    static final class Series {
        private final int nterm;
        private final double[] coeff;

        /** For each term, the element of {@link #factor} after its last factor. */
        private final int[] end;

        /** For the factors of each term in turn, which are its powers above zero, the place of the value. */
        private final int[] factor;

        /**
         * @param nterm the number of terms; the sum of none is zero
         * @param coeff the coefficient of each term
         * @param power for each term, the power of each input
         * @param first for each input, the place of its zeroth power among the powers of all inputs
         */
        Series(int nterm, double[] coeff, int[][] power, int[] first) {
            this.nterm = nterm;
            this.coeff = coeff;
            end = new int[nterm];
            int[] places = new int[nterm * first.length];
            int n = 0;
            for (int k = 0; k < nterm; k++) {
                for (int i = 0; i < first.length; i++) {
                    if (power[k][i] > 0) {
                        places[n++] = first[i] + power[k][i];
                    }
                }
                end[k] = n;
            }
            factor = Arrays.copyOf(places, n);
        }

        /** Whether any power that the terms use is bad, of those of one point. */
        boolean usesBad(double[] powers) {
            for (int place : factor) {
                if (powers[place] == AstObject.AST__BAD) {
                    return true;
                }
            }
            return false;
        }
    }

    // ------------------------------------------------------------------
    // A block of points
    // ------------------------------------------------------------------

    /**
     * Forms the powers of one input at each point of a block, C's {@code astVpolyPowers}.
     *
     * @param n the number of points
     * @param mxpow the highest power to form
     * @param rows {@code rows[first + p]} holds power {@code p} of the input at each point. Row 1 of the
     *     input must hold the input on entry. Its rows 2 to {@code mxpow} are filled, each power being the
     *     one below it times the input. Its row 0, whose values would all be 1, is not used
     */
    static void powers(int n, int mxpow, double[][] rows, int first) {
        for (int p = 2; p <= mxpow; p++) {
            powersRow(n, rows[first + 1], rows[first + p - 1], rows[first + p]);
        }
    }

    private static void powersRow(int n, double[] x, double[] prev, double[] next) {
        for (int i = 0; i < n; i++) {
            next[i] = prev[i] * x[i];
        }
    }

    /**
     * Forms the Chebyshev values of one input at each point of a block, C's {@code astVpolyCheby}. This
     * is like {@link #powers}, but row {@code p} of the input holds the Chebyshev polynomial of the first kind of
     * degree {@code p} at the input, by the recurrence {@code T(n+1) = 2*x*T(n) - T(n-1)}.
     */
    static void cheby(int n, int mxpow, double[][] rows, int first) {
        if (mxpow >= 2) {
            chebyRow2(n, rows[first + 1], rows[first + 2]);
        }
        for (int p = 3; p <= mxpow; p++) {
            chebyRow(n, rows[first + 1], rows[first + p - 2], rows[first + p - 1], rows[first + p]);
        }
    }

    /** {@link #chebyRow} for the second degree, for which the value two below is 1. */
    private static void chebyRow2(int n, double[] x, double[] next) {
        for (int i = 0; i < n; i++) {
            next[i] = 2.0 * x[i] * x[i] - 1.0;
        }
    }

    private static void chebyRow(int n, double[] x, double[] prev2, double[] prev, double[] next) {
        for (int i = 0; i < n; i++) {
            next[i] = 2.0 * x[i] * prev[i] - prev2[i];
        }
    }

    /** Replaces each of a block of values by {@code x*scale + offset}, C's {@code astVpolyScale}. */
    static void scale(int n, double scale, double offset, double[] x) {
        for (int i = 0; i < n; i++) {
            x[i] = x[i] * scale + offset;
        }
    }

    /**
     * Adds up the terms of one output of a polynomial at each point of a block, C's {@code
     * astVpolySum}.
     *
     * <p>A term with up to three factors is added in one pass over the points, and two neighbours with one
     * or two factors each in a pass between them. A term with more forms its product in a work array first.
     *
     * @param n the number of points
     * @param series the terms, none of whose coefficients is bad
     * @param rows the powers or Chebyshev values of the inputs (see {@link #powers})
     * @param work work space of {@code n} elements
     * @param out receives the sum at each point; it must not be one of the rows
     */
    static void sum(int n, Series series, double[][] rows, double[] work, double[] out) {
        int nterm = series.nterm;
        double[] coeff = series.coeff;
        int[] end = series.end;
        int[] factor = series.factor;
        // The sum starts at zero. A first term with no factors, the constant of most polynomials, is
        // added to that here, which saves a pass over the points and also makes a term of -0 give +0.
        int f = 0;
        int next = nterm > 0 && end[0] == 0 ? 1 : 0;
        Arrays.fill(out, 0, n, next == 1 ? 0.0 + coeff[0] : 0.0);
        while (next < nterm) {
            int k = next++;
            double c = coeff[k];
            int count = end[k] - f;
            if (count == 0) {
                add0(n, c, out);
            } else if (count > 2) {
                addLong(n, c, factor, f, count, rows, work, out);
            } else {
                double[] f1 = rows[factor[f]];
                double[] f2 = rows[factor[end[k] - 1]];
                // This term has one or two factors: see if the next has too.
                int g = end[k];
                int more = next < nterm ? end[next] - g : 0;
                if (more == 1 || more == 2) {
                    addPair(n, c, f1, f2, count, coeff[next], rows[factor[g]], rows[factor[end[next] - 1]], more, out);
                    next++;
                } else if (count == 1) {
                    add1(n, c, f1, out);
                } else {
                    add2(n, c, f1, f2, out);
                }
            }
            f = end[next - 1];
        }
    }

    /** Adds a term with {@code count} factors, three or more, whose places begin at {@code factor[f]}. */
    private static void addLong(
            int n, double c, int[] factor, int f, int count, double[][] rows, double[] work, double[] out) {
        double[] f1 = rows[factor[f]];
        double[] f2 = rows[factor[f + 1]];
        double[] f3 = rows[factor[f + 2]];
        if (count == 3) {
            add3(n, c, f1, f2, f3, out);
            return;
        }
        product3(n, c, f1, f2, f3, work);
        for (int i = 3; i < count - 1; i++) {
            multiply(n, rows[factor[f + i]], work);
        }
        // The last factor goes with the addition.
        addProduct(n, work, rows[factor[f + count - 1]], out);
    }

    /** Adds two terms with one or two factors each, whose second factor is the first if there is one. */
    private static void addPair(
            int n,
            double c,
            double[] f1,
            double[] f2,
            int count,
            double d,
            double[] g1,
            double[] g2,
            int more,
            double[] out) {
        if (count == 1 && more == 1) {
            addPair11(n, c, f1, d, g1, out);
        } else if (count == 1) {
            addPair12(n, c, f1, d, g1, g2, out);
        } else if (more == 1) {
            addPair21(n, c, f1, f2, d, g1, out);
        } else {
            addPair22(n, c, f1, f2, d, g1, g2, out);
        }
    }

    private static void add0(int n, double c, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] += c;
        }
    }

    private static void add1(int n, double c, double[] f1, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] += c * f1[i];
        }
    }

    private static void add2(int n, double c, double[] f1, double[] f2, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] += c * f1[i] * f2[i];
        }
    }

    private static void add3(int n, double c, double[] f1, double[] f2, double[] f3, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] += c * f1[i] * f2[i] * f3[i];
        }
    }

    // Two terms, of the numbers of factors in the name: the bits of two calls of add1 or add2, but the
    // sum is read and written once.

    private static void addPair11(int n, double c, double[] f1, double d, double[] g1, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] = out[i] + c * f1[i] + d * g1[i];
        }
    }

    private static void addPair12(int n, double c, double[] f1, double d, double[] g1, double[] g2, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] = out[i] + c * f1[i] + d * g1[i] * g2[i];
        }
    }

    private static void addPair21(int n, double c, double[] f1, double[] f2, double d, double[] g1, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] = out[i] + c * f1[i] * f2[i] + d * g1[i];
        }
    }

    private static void addPair22(
            int n, double c, double[] f1, double[] f2, double d, double[] g1, double[] g2, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] = out[i] + c * f1[i] * f2[i] + d * g1[i] * g2[i];
        }
    }

    private static void product3(int n, double c, double[] f1, double[] f2, double[] f3, double[] work) {
        for (int i = 0; i < n; i++) {
            work[i] = c * f1[i] * f2[i] * f3[i];
        }
    }

    private static void multiply(int n, double[] f, double[] work) {
        for (int i = 0; i < n; i++) {
            work[i] *= f[i];
        }
    }

    private static void addProduct(int n, double[] work, double[] f, double[] out) {
        for (int i = 0; i < n; i++) {
            out[i] += work[i] * f[i];
        }
    }

    // ------------------------------------------------------------------
    // One point
    // ------------------------------------------------------------------

    /**
     * Does as {@link #powers} does for one point, C's {@code astVpolyPowers1}: {@code powers[first + p]} is
     * power {@code p} of the input, and holds the input on entry for {@code p} of 1.
     */
    static void powers1(int mxpow, double[] powers, int first) {
        double x = powers[first + 1];
        double value = x;
        for (int p = first + 2; p <= first + mxpow; p++) {
            value *= x;
            powers[p] = value;
        }
    }

    /**
     * Does as {@link #cheby} does for one point, C's {@code astVpolyCheby1}: {@code powers[first + p]} is
     * the value of degree {@code p}, and holds the input on entry for {@code p} of 1.
     */
    static void cheby1(int mxpow, double[] powers, int first) {
        double x2 = 2.0 * powers[first + 1];
        double prev = 1.0;
        double value = powers[first + 1];
        for (int p = first + 2; p <= first + mxpow; p++) {
            double next = x2 * value - prev;
            powers[p] = next;
            prev = value;
            value = next;
        }
    }

    /** {@code x*scale + offset}, as {@link #scale} gives it, C's {@code astVpolyScale1}. */
    static double scale1(double x, double scale, double offset) {
        return x * scale + offset;
    }

    /**
     * The sum that {@link #sum} gives, for one point, C's {@code astVpolySum1}.
     *
     * @param powers the powers or Chebyshev values of the inputs at the point (see {@link #powers1})
     */
    static double sum1(Series series, double[] powers) {
        double[] coeff = series.coeff;
        int[] end = series.end;
        int[] factor = series.factor;
        double sum = 0.0;
        int f = 0;
        for (int k = 0; k < end.length; k++) {
            double t = coeff[k];
            while (f < end[k]) {
                t *= powers[factor[f++]];
            }
            sum += t;
        }
        return sum;
    }
}
