package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The iteration of {@link PolyMap#iterInverse}, C's {@code IterInverse} (polymap.c).
 *
 * <p>C works on batches of 12000 positions and passes over those that have converged. Here a batch is one
 * block, whose arrays stay in the nearest cache, and a position that has converged leaves them, so that
 * the polynomials are not evaluated for it again. A few positions are done one at a time. Each way does the
 * same arithmetic in the same order, so a position's result does not depend on how many there are.
 */
final class PolyMapInverse {

    private final PolyMap.Evaluator poly;
    private final int ncoord;
    private final int maxiter;

    /** The square of the target relative error. */
    private final double maxerr;

    /** The Jacobian matrix at a position, row by row. */
    private final double[] mat;

    /** The offsets of a position from its targets, and then its step. */
    private final double[] vec;

    // The arrays of a block, from here on.

    /** The targets of the positions still iterating, for each original output. */
    private double[][] y;

    /** Their present positions, for each original input. */
    private double[][] x;

    /** The positions one iteration further on. */
    private double[][] next;

    /** The forward transformation at {@link #x}, and then its derivatives, row by row of the Jacobian. */
    private double[][] f;

    /** The squares of the length of each step and of the limit within which a position has converged. */
    private double[] step;

    private double[] limit;

    /** The determinant of each Jacobian, and the sum of the absolute values of its terms. */
    private double[] det;

    private double[] sum;

    /** Which element of the block each position is. */
    private int[] index;

    /**
     * Prepares an inversion.
     *
     * @param poly evaluates {@link PolyMap#getJacobian}
     */
    PolyMapInverse(PolyMap.Evaluator poly, int ncoord, int maxiter, double tol) {
        this.poly = poly;
        this.ncoord = ncoord;
        this.maxiter = maxiter;
        maxerr = tol * tol;
        mat = new double[ncoord * ncoord];
        vec = new double[ncoord];
    }

    /**
     * Inverts {@code npoint} targets, writing {@code bad} for a bad value. The arrays of {@code result} can
     * be those of {@code target}, in any order.
     *
     * @param guess the Mapping whose inverse gives the first positions
     */
    void invert(Mapping guess, double[][] target, int npoint, double[][] result, double bad) {
        if (npoint < PolyMap.BLOCKED_MIN) {
            double[][] first = new double[ncoord][npoint];
            guess.transformIntoNan(target, npoint, false, first);
            double[] point = new double[ncoord];
            double[] values = new double[ncoord * (1 + ncoord)];
            for (int k = 0; k < npoint; k++) {
                for (int c = 0; c < ncoord; c++) {
                    point[c] = first[c][k];
                }
                boolean good = isGood(target, k) && invertPoint(target, k, point, values);
                // A position that has not converged keeps its last value.
                for (int c = 0; c < ncoord; c++) {
                    result[c][k] = good ? Mapping.nanToBad(point[c], bad) : bad;
                }
            }
            return;
        }
        int size = Math.min(VPoly.BLOCK, npoint);
        int nvalue = ncoord * (1 + ncoord);
        Scratch scratch = Scratch.own();
        double[][] arrays = scratch.take(3 * ncoord + nvalue + 4, size);
        y = Arrays.copyOfRange(arrays, 0, ncoord);
        x = Arrays.copyOfRange(arrays, ncoord, 2 * ncoord);
        next = Arrays.copyOfRange(arrays, 2 * ncoord, 3 * ncoord);
        f = Arrays.copyOfRange(arrays, 3 * ncoord, 3 * ncoord + nvalue);
        step = arrays[3 * ncoord + nvalue];
        limit = arrays[3 * ncoord + nvalue + 1];
        det = arrays[3 * ncoord + nvalue + 2];
        sum = arrays[3 * ncoord + nvalue + 3];
        index = new int[size];
        for (int start = 0; start < npoint; start += size) {
            int n = Math.min(size, npoint - start);
            for (int c = 0; c < ncoord; c++) {
                System.arraycopy(target[c], start, y[c], 0, n);
            }
            guess.transformIntoNan(y, n, false, x);
            invertBlock(start, n, result, bad);
        }
        scratch.give(arrays);
    }

    /** Whether the position of target {@code k} can be found, rather than being bad on every axis. */
    private boolean isGood(double[][] target, int k) {
        // With no iteration, the first guess is the result, whatever axes of it are bad.
        if (maxiter == 0) {
            return true;
        }
        boolean good = !poly.anyBadCoeff();
        for (int c = 0; good && c < ncoord; c++) {
            good = !Mapping.isBad(target[c][k]);
        }
        return good;
    }

    /**
     * Iterates from the position {@code point} towards that of target {@code k}, which replaces it.
     *
     * @param values receives the polynomials at the position
     * @return false if equations could not be solved, so that the position is bad
     */
    private boolean invertPoint(double[][] target, int k, double[] point, double[] values) {
        for (int iter = 0; iter < maxiter; iter++) {
            poly.evalPoint(point, values);
            System.arraycopy(values, ncoord, mat, 0, mat.length);
            for (int c = 0; c < ncoord; c++) {
                vec[c] = target[c][k] - values[c];
            }
            if (!solve()) {
                return false;
            }
            double vlensq = 0.0;
            double xlensq = 0.0;
            for (int c = 0; c < ncoord; c++) {
                double v = point[c] + vec[c];
                point[c] = v;
                xlensq += v * v;
                vlensq += vec[c] * vec[c];
            }
            if (vlensq <= maxerr * xlensq) {
                break;
            }
        }
        return true;
    }

    /** Replaces {@link #vec} by the step that removes it, using {@link #mat}, unless that is singular. */
    private boolean solve() {
        if (ncoord == 1) {
            double size = Math.abs(mat[0]);
            if (MtrSolve.isSolvable(size, size)) {
                vec[0] /= mat[0];
                return true;
            }
        }
        return MtrSolve.mtrSolveVec(ncoord, mat, vec);
    }

    /** Inverts the {@code n} targets in {@link #y} from their first positions in {@link #x}. */
    private void invertBlock(int start, int n, double[][] result, double bad) {
        int m = 0;
        for (int k = 0; k < n; k++) {
            if (isGood(y, k)) {
                move(k, m, y);
                move(k, m, x);
                index[m++] = k;
            } else {
                store(start + k, bad, result);
            }
        }
        for (int iter = 0; iter < maxiter && m > 0; iter++) {
            poly.transform(x, 0, m, f, Double.NaN);
            if (ncoord == 1) {
                step1(m, y[0], f[0], f[1], x[0], next[0], sum, det, step, limit, maxerr);
            } else if (ncoord == 2) {
                step2(m, y, f, x, next, sum, det, step, limit, maxerr);
            } else {
                // No sum of terms is zero, so each position is solved by itself.
                Arrays.fill(sum, 0, m, 0.0);
            }
            m = keepUnresolved(m, start, result, bad);
        }
        // A position that has not converged keeps its last value.
        for (int c = 0; c < ncoord; c++) {
            for (int k = 0; k < m; k++) {
                result[c][start + index[k]] = Mapping.nanToBad(x[c][k], bad);
            }
        }
    }

    private static void move(int from, int to, double[][] axes) {
        if (from != to) {
            for (double[] axis : axes) {
                axis[to] = axis[from];
            }
        }
    }

    private static void store(int point, double value, double[][] result) {
        for (double[] axis : result) {
            axis[point] = value;
        }
    }

    /** One iteration at each position, for one axis, with the formulae of {@link #solve}. */
    private static void step1(
            int n,
            double[] y,
            double[] f,
            double[] a,
            double[] x,
            double[] next,
            double[] sum,
            double[] det,
            double[] step,
            double[] limit,
            double maxerr) {
        for (int k = 0; k < n; k++) {
            double dx = (y[k] - f[k]) / a[k];
            double v = x[k] + dx;
            double size = Math.abs(a[k]);
            next[k] = v;
            sum[k] = size;
            det[k] = size;
            step[k] = dx * dx;
            limit[k] = maxerr * (v * v);
        }
    }

    /** One iteration at each position, for two axes, with the formulae of {@link MtrSolve#mtrSolveVec}. */
    private static void step2(
            int n,
            double[][] y,
            double[][] f,
            double[][] x,
            double[][] next,
            double[] sum,
            double[] det,
            double[] step,
            double[] limit,
            double maxerr) {
        double[] y0 = y[0];
        double[] y1 = y[1];
        double[] f0 = f[0];
        double[] f1 = f[1];
        double[] a = f[2];
        double[] b = f[3];
        double[] c = f[4];
        double[] d = f[5];
        double[] x0 = x[0];
        double[] x1 = x[1];
        double[] next0 = next[0];
        double[] next1 = next[1];
        for (int k = 0; k < n; k++) {
            double v0 = y0[k] - f0[k];
            double v1 = y1[k] - f1[k];
            double p0 = a[k] * d[k];
            double p1 = b[k] * c[k];
            double dt = p0 - p1;
            double dx0 = (d[k] * v0 - b[k] * v1) / dt;
            double dx1 = (a[k] * v1 - c[k] * v0) / dt;
            double xx0 = x0[k] + dx0;
            double xx1 = x1[k] + dx1;
            next0[k] = xx0;
            next1[k] = xx1;
            sum[k] = Math.abs(p0) + Math.abs(p1);
            det[k] = dt;
            step[k] = dx0 * dx0 + dx1 * dx1;
            limit[k] = maxerr * (xx0 * xx0 + xx1 * xx1);
        }
    }

    /**
     * Stores the result of each position that has converged or cannot be found, and moves the others up,
     * with {@link #next} as their positions.
     *
     * @return the number left
     */
    private int keepUnresolved(int n, int start, double[][] result, double bad) {
        int m = 0;
        for (int k = 0; k < n; k++) {
            if (!MtrSolve.isSolvable(sum[k], det[k]) && !stepAlone(k)) {
                store(start + index[k], bad, result);
            } else if (step[k] <= limit[k]) {
                for (int c = 0; c < ncoord; c++) {
                    result[c][start + index[k]] = next[c][k];
                }
            } else {
                for (int c = 0; c < ncoord; c++) {
                    x[c][m] = next[c][k];
                }
                move(k, m, y);
                index[m++] = index[k];
            }
        }
        return m;
    }

    /**
     * One iteration at position {@code k} of the block, for any number of axes.
     *
     * @return whether the equations could be solved
     */
    private boolean stepAlone(int k) {
        for (int i = 0; i < mat.length; i++) {
            mat[i] = f[ncoord + i][k];
        }
        for (int c = 0; c < ncoord; c++) {
            vec[c] = y[c][k] - f[c][k];
        }
        if (!solve()) {
            return false;
        }
        double vlensq = 0.0;
        double xlensq = 0.0;
        for (int c = 0; c < ncoord; c++) {
            double v = x[c][k] + vec[c];
            next[c][k] = v;
            xlensq += v * v;
            vlensq += vec[c] * vec[c];
        }
        step[k] = vlensq;
        limit[k] = maxerr * xlensq;
        return true;
    }
}
