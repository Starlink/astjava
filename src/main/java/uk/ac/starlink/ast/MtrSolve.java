package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The inversion of a matrix and the solution of simultaneous equations, as C's {@code astMtrSolve} and
 * {@code astMtrSolveVec} (matrixmap.c) do them.
 *
 * <p>The elements of a matrix carry the units of the axes that it connects, so a determinant or a pivot
 * cannot be compared with a fixed limit. A matrix is taken to be singular only if rounding errors leave
 * its inverse with no significant digits, which multiplying a row or a column by a constant does not
 * change.
 */
final class MtrSolve {

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /** The smallest power of two that a row or column is scaled by, C's {@code DBL_MIN_EXP}. */
    private static final int DBL_MIN_EXP = Double.MIN_EXPONENT + 1;

    /**
     * The fraction of the sum of the absolute values of its terms below which a determinant or pivot is
     * rounding error.
     */
    private static final double DETTOL = 16 * DBL_EPSILON;

    /**
     * The range of that sum for which {@link #mtrSolveVec} evaluates the terms directly. They may
     * underflow or overflow outside it.
     */
    private static final double MINSUM = 1.0E-200;

    private static final double MAXSUM = 1.0E200;

    private MtrSolve() {}

    /**
     * Inverts a matrix, and optionally solves {@code A.X = Y}, by Gauss-Jordan elimination with partial
     * pivoting followed by one step of iterative refinement. An element of the inverse with no significant
     * digits is set to zero.
     *
     * @param n the number of rows and columns
     * @param a the {@code n*n} elements of the matrix in row order, none of them bad, replaced by its
     *     inverse; undefined on return if the matrix is singular
     * @param y the {@code n} elements of Y, replaced by those of X, or null if only the inverse is wanted;
     *     undefined on return if the matrix is singular
     * @return the determinant, which is zero if it is too small to be represented, or {@link
     *     AstObject#AST__BAD} if the matrix is singular
     */
    static double mtrSolve(int n, double[] a, double[] y) {
        return solveMatrix(n, a, y, true);
    }

    /**
     * Whether two equations can be solved with the direct formulae of {@link #mtrSolveVec}, which some
     * iterative algorithms use in loops of their own: C's test of the same limits, {@code
     * MTRSOLVE_MINSUM}, {@code MTRSOLVE_MAXSUM} and {@code MTRSOLVE_DETTOL} (matrixmap.h). A NaN fails it.
     *
     * @param sum the sum of the absolute values of the terms of the determinant
     * @param det the determinant
     */
    static boolean isSolvable(double sum, double det) {
        return sum > MINSUM && sum < MAXSUM && Math.abs(det) > DETTOL * sum;
    }

    /**
     * Solves {@code A.X = Y} without inverting the matrix if there are two or three equations, for
     * iterative algorithms that solve a different set of equations at every point.
     *
     * @param n the number of equations
     * @param a the {@code n*n} elements of the matrix in row order, none of them bad; undefined on return
     * @param y the {@code n} elements of Y, replaced by those of X; undefined on return if the matrix is
     *     singular
     * @return true if the equations were solved, and false if the matrix is singular
     */
    static boolean mtrSolveVec(int n, double[] a, double[] y) {
        if (n == 2) {
            double p0 = a[0] * a[3];
            double p1 = a[1] * a[2];
            double sum = Math.abs(p0) + Math.abs(p1);
            // A NaN fails this test.
            if (sum > MINSUM && sum < MAXSUM) {
                double det = p0 - p1;
                if (Math.abs(det) <= DETTOL * sum) {
                    return false;
                }
                double x0 = (a[3] * y[0] - a[1] * y[1]) / det;
                double x1 = (a[0] * y[1] - a[2] * y[0]) / det;
                y[0] = x0;
                y[1] = x1;
                return true;
            }
        } else if (n == 3) {
            // The cofactors of the first row, and so the determinant.
            double p0 = a[4] * a[8];
            double p1 = a[5] * a[7];
            double p2 = a[5] * a[6];
            double p3 = a[3] * a[8];
            double p4 = a[3] * a[7];
            double p5 = a[4] * a[6];
            double sum = Math.abs(a[0]) * (Math.abs(p0) + Math.abs(p1))
                    + Math.abs(a[1]) * (Math.abs(p2) + Math.abs(p3))
                    + Math.abs(a[2]) * (Math.abs(p4) + Math.abs(p5));
            if (sum > MINSUM && sum < MAXSUM) {
                double c0 = p0 - p1;
                double c1 = p2 - p3;
                double c2 = p4 - p5;
                double det = a[0] * c0 + a[1] * c1 + a[2] * c2;
                if (Math.abs(det) <= DETTOL * sum) {
                    return false;
                }
                // Each element of the solution is the product of Y with the cofactors of one column,
                // divided by the determinant.
                double x0 = c0 * y[0] + (a[2] * a[7] - a[1] * a[8]) * y[1] + (a[1] * a[5] - a[2] * a[4]) * y[2];
                double x1 = c1 * y[0] + (a[0] * a[8] - a[2] * a[6]) * y[1] + (a[2] * a[3] - a[0] * a[5]) * y[2];
                double x2 = c2 * y[0] + (a[1] * a[6] - a[0] * a[7]) * y[1] + (a[0] * a[4] - a[1] * a[3]) * y[2];
                y[0] = x0 / det;
                y[1] = x1 / det;
                y[2] = x2 / det;
                return true;
            }
        }
        // More equations, or terms that could not be evaluated safely. The accuracy of the solution does
        // not depend on whether the inverse is refined.
        return solveMatrix(n, a, y, false) != AstObject.AST__BAD;
    }

    /** C's {@code SolveMatrix}, which does the work of both functions. */
    private static double solveMatrix(int n, double[] a, double[] y, boolean refine) {
        double[] rfac = new double[n];
        double[] cfac = new double[n];
        int dexp = scale(n, a, rfac, cfac);
        if (dexp == SINGULAR) {
            return AstObject.AST__BAD;
        }
        double[] orig = Arrays.copyOf(a, n * n);
        // For each element, the sum of the absolute values of the terms added together to form it.
        double[] mag = new double[n * n];
        for (int i = 0; i < n * n; i++) {
            mag[i] = Math.abs(a[i]);
        }
        double d = eliminate(n, a, mag);
        if (d == AstObject.AST__BAD || !significant(n, a, orig)) {
            return AstObject.AST__BAD;
        }
        if (refine) {
            refine(n, a, orig, mag);
        }
        if (y != null) {
            solve(n, a, orig, y, rfac, cfac);
        }
        // Remove the scaling. The rows of the inverse correspond to the columns of the supplied matrix, and
        // its columns to the rows.
        boolean finite = true;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                a[i * n + j] *= cfac[i] * rfac[j];
                if (!Double.isFinite(a[i * n + j])) {
                    finite = false;
                }
            }
        }
        return finite ? Math.scalb(d, dexp) : AstObject.AST__BAD;
    }

    /** What {@link #scale} returns for a matrix with a row or column of zeros, or a value not finite. */
    private static final int SINGULAR = Integer.MIN_VALUE;

    /**
     * Scales each row, and then each column, by a power of two so that its largest element is in the range
     * 0.5 to 1. The power is limited so that the reciprocal of the smallest number does not overflow.
     *
     * @return the power of two removed from the determinant, or {@link #SINGULAR}
     */
    // The inverted comparison is one that a NaN does not pass.
    @SuppressWarnings("PMD.LogicInversion")
    private static int scale(int n, double[] a, double[] rfac, double[] cfac) {
        int dexp = 0;
        for (int i = 0; i < n; i++) {
            double big = 0.0;
            for (int j = 0; j < n; j++) {
                double t = Math.abs(a[i * n + j]);
                // Written so that a NaN is found to be the largest element.
                if (!(t <= big)) {
                    big = t;
                }
            }
            if (big == 0.0 || !Double.isFinite(big)) {
                return SINGULAR;
            }
            int e = exponent(big);
            rfac[i] = Math.scalb(1.0, -e);
            for (int j = 0; j < n; j++) {
                a[i * n + j] *= rfac[i];
            }
            dexp += e;
        }
        // No element is now greater than one, so a column with an element of 0.5 or more needs no scaling.
        for (int j = 0; j < n; j++) {
            double big = 0.0;
            for (int i = 0; i < n; i++) {
                double t = Math.abs(a[i * n + j]);
                if (t > big) {
                    big = t;
                }
            }
            if (big == 0.0) {
                return SINGULAR;
            } else if (big >= 0.5) {
                cfac[j] = 1.0;
            } else {
                int e = exponent(big);
                cfac[j] = Math.scalb(1.0, -e);
                for (int i = 0; i < n; i++) {
                    a[i * n + j] *= cfac[j];
                }
                dexp += e;
            }
        }
        return dexp;
    }

    /** The exponent that C's {@code frexp} gives a positive value, no less than {@link #DBL_MIN_EXP}. */
    private static int exponent(double value) {
        return Math.max(Math.getExponent(value) + 1, DBL_MIN_EXP);
    }

    /**
     * Inverts the scaled matrix in place, one pivot at a time.
     *
     * @return its determinant, or bad if a pivot is no larger than the rounding error in the terms from
     *     which it was formed
     */
    // The inverted comparison is one that a NaN does not pass.
    @SuppressWarnings("PMD.LogicInversion")
    private static double eliminate(int n, double[] a, double[] mag) {
        int[] pivot = new int[n];
        double d = 1.0;
        for (int k = 0; k < n; k++) {
            // Use the largest remaining element in this column as the pivot.
            int rowk = k * n;
            int p = k;
            double big = Math.abs(a[rowk + k]);
            for (int i = k + 1; i < n; i++) {
                double t = Math.abs(a[i * n + k]);
                if (t > big) {
                    big = t;
                    p = i;
                }
            }
            pivot[k] = p;
            // Written so that the matrix is singular if the pivot is zero or a NaN.
            if (!(big > DETTOL * mag[p * n + k])) {
                return AstObject.AST__BAD;
            }
            if (p != k) {
                for (int j = 0; j < n; j++) {
                    swap(a, rowk + j, p * n + j);
                    swap(mag, rowk + j, p * n + j);
                }
                d = -d;
            }
            d *= a[rowk + k];

            // Divide the pivot row by the pivot, then subtract a multiple of it from every other row so as
            // to clear the rest of the column, which holds the corresponding column of the inverse.
            a[rowk + k] = 1.0 / a[rowk + k];
            for (int j = 0; j < n; j++) {
                if (j != k) {
                    a[rowk + j] *= a[rowk + k];
                }
            }
            for (int i = 0; i < n; i++) {
                if (i != k) {
                    int row = i * n;
                    for (int j = 0; j < n; j++) {
                        if (j != k) {
                            double t = a[row + k] * a[rowk + j];
                            a[row + j] -= t;
                            mag[row + j] += Math.abs(t);
                        }
                    }
                    a[row + k] *= -a[rowk + k];
                }
            }
        }
        // Swapping two rows of a matrix swaps the corresponding columns of its inverse, so undo the swaps
        // in reverse order.
        for (int k = n - 1; k >= 0; k--) {
            if (pivot[k] != k) {
                for (int i = 0; i < n; i++) {
                    swap(a, i * n + k, i * n + pivot[k]);
                }
            }
        }
        return d;
    }

    private static void swap(double[] v, int i, int j) {
        double t = v[i];
        v[i] = v[j];
        v[j] = t;
    }

    /**
     * Whether an inverse has significant digits. Each diagonal element of the product of the inverse and
     * the matrix is a sum of terms that should come to one, with no significant digit if the sum of their
     * absolute values is of order {@code 1/DBL_EPSILON}. A NaN in the inverse fails the test.
     */
    // The inverted comparison is one that a NaN does not pass.
    @SuppressWarnings("PMD.LogicInversion")
    private static boolean significant(int n, double[] a, double[] orig) {
        for (int i = 0; i < n; i++) {
            double sum = 0.0;
            for (int j = 0; j < n; j++) {
                sum += Math.abs(a[i * n + j] * orig[j * n + i]);
            }
            if (!(DETTOL * sum < 1.0)) {
                return false;
            }
        }
        return true;
    }

    /**
     * One step of iterative refinement. If X is the approximate inverse of the matrix A, and R is the
     * difference between the unit matrix and A.X, the exact inverse is {@code X.(I + R + R.R + ...)}.
     *
     * @param res workspace for R
     */
    private static void refine(int n, double[] a, double[] orig, double[] res) {
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double t = i == j ? 1.0 : 0.0;
                for (int k = 0; k < n; k++) {
                    t -= orig[i * n + k] * a[k * n + j];
                }
                res[i * n + j] = t;
            }
        }
        double[] corr = new double[n];
        double[] err = new double[n];
        for (int i = 0; i < n; i++) {
            // The uncertainty in each new element is the rounding error in the sum, plus an upper limit on
            // the size of the first term left out, (X.R).R.
            int row = i * n;
            for (int j = 0; j < n; j++) {
                corr[j] = 0.0;
                double sum = Math.abs(a[row + j]);
                for (int k = 0; k < n; k++) {
                    double t = a[row + k] * res[k * n + j];
                    corr[j] += t;
                    sum += Math.abs(t);
                }
                err[j] = DETTOL * sum;
            }
            // Leave an element unchanged if the correction is no larger than a few rounding errors in its
            // value. A new value no larger than its uncertainty has no significant digits, and would be
            // zero if there were no rounding errors.
            for (int j = 0; j < n; j++) {
                if (Math.abs(corr[j]) > DETTOL * Math.abs(a[row + j])) {
                    for (int k = 0; k < n; k++) {
                        err[j] += Math.abs(corr[k] * res[k * n + j]);
                    }
                    a[row + j] += corr[j];
                    if (Math.abs(a[row + j]) <= err[j]) {
                        a[row + j] = 0.0;
                    }
                }
            }
        }
    }

    /**
     * Multiplies the scaled Y by the inverse, then finds the amount by which the solution fails to satisfy
     * the equations and corrects it in the same way.
     */
    private static void solve(int n, double[] a, double[] orig, double[] y, double[] rfac, double[] cfac) {
        double[] corr = new double[n];
        for (int i = 0; i < n; i++) {
            y[i] *= rfac[i];
        }
        addProduct(n, a, y, corr);
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                y[i] -= orig[i * n + j] * corr[j];
            }
        }
        addProduct(n, a, y, corr);
        for (int i = 0; i < n; i++) {
            y[i] = corr[i] * cfac[i];
        }
    }

    private static void addProduct(int n, double[] a, double[] y, double[] sum) {
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                sum[i] += a[i * n + j] * y[j];
            }
        }
    }
}
