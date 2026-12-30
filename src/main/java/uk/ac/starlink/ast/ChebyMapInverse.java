package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The iteration of {@link ChebyMap#iterInverse}, C's {@code IterInverse} and {@code IterSteps}
 * (chebymap.c). As in {@link PolyMapInverse}, many positions are done in blocks, which a position leaves
 * when it is resolved, and a few one at a time, with the same arithmetic.
 */
final class ChebyMapInverse {

    /**
     * A Jacobian row whose entries, scaled by the box half-widths, sum to no more than this fraction of
     * the sum of the absolute values of the non-constant coefficients of its output ({@link
     * ChebyMap#outputScale}) is singular, C's {@code SINGULAR_SLOPE}. The output cannot vary by more than
     * twice that sum anywhere in the box, so such a row is what rounding leaves of an exact zero, as at the
     * midpoint of a series with no odd terms, and inverting it would place a position far outside the box.
     */
    static final double SINGULAR_SLOPE = 1.0e-10;

    /** The most trials of a step, the full correction and then successive halvings (C's {@code IterSteps}). */
    private static final int MAX_BACKTRACK = 32;

    /** What an iteration finds of a position. */
    private enum State {
        /** It has been moved, and the polynomials there are not known. */
        MOVED,
        /** It needs a step. */
        STEPPING,
        /** It has taken a step, and the polynomials there are known. */
        STEPPED,
        /** Its equations cannot be solved. */
        SINGULAR,
        /** It is the result. */
        EXACT,
        /** It is the result when its correction has been applied. */
        SOLVED,
        /** It has no result. */
        FAILED
    }

    private final PolyMap.Evaluator poly;
    private final int ncoord;
    private final int nvalue;
    private final int maxiter;
    private final double tol;

    /** The box, and half its width. */
    private final double[] lbnd;

    private final double[] ubnd;
    private final double[] width;

    /** The size of a scaled Jacobian row at and below which it is singular. */
    private final double[] minScale;

    /** Whether any position can be found. */
    private final boolean usable;

    /** For the equations of a position, the matrix, which is its Jacobian, row by row. */
    private final double[] mat;

    /** The residuals of the position, and then its correction in half-widths. */
    private final double[] vec;

    /** The norm of each row of the scaled Jacobian, which divides the residuals. */
    private final double[] rowScale;

    /** The largest scaled residual. */
    private double maxResidual;

    // One position, the forward transformation there followed by its derivatives, row by row of the
    // Jacobian, and the same for a trial.
    private double[] point;
    private double[] values;
    private double[] trialPoint;
    private double[] trialValues;

    // The same of the positions of a block that are not yet resolved, with what is found of each.
    private double[][] y;
    private double[][] x;
    private double[][] f;
    private boolean[] nudged;
    private double[][] scale;
    private double[][] step;
    private double[] norm;
    private double[] stepNorm;

    /** The determinant of the scaled Jacobian, and the sum of the absolute values of its terms. */
    private double[] det;

    private double[] sum;

    /** The trial positions of the steps being tried, the polynomials there, and which position each is for. */
    private double[][] trialX;

    private double[][] trialF;
    private int[] trialOf;

    private State[] state;

    /** Which element of the block each position is. */
    private int[] index;

    /**
     * Prepares an inversion.
     *
     * @param poly evaluates {@link ChebyMap#getJacobian}
     * @param lbnd the lower bound of the box on each axis
     * @param ubnd the upper bound of the box on each axis
     * @param outscale {@link ChebyMap#outputScale} of each output
     */
    ChebyMapInverse(PolyMap.Evaluator poly, double[] lbnd, double[] ubnd, double[] outscale, int maxiter, double tol) {
        this.poly = poly;
        this.lbnd = lbnd;
        this.ubnd = ubnd;
        this.maxiter = maxiter;
        this.tol = tol;
        ncoord = lbnd.length;
        nvalue = ncoord * (1 + ncoord);
        width = new double[ncoord];
        minScale = new double[ncoord];
        for (int c = 0; c < ncoord; c++) {
            width[c] = 0.5 * ubnd[c] - 0.5 * lbnd[c];
            minScale[c] = SINGULAR_SLOPE * outscale[c];
        }
        usable = isBoxValid() && !poly.anyBadCoeff();
        mat = new double[ncoord * ncoord];
        vec = new double[ncoord];
        rowScale = new double[ncoord];
    }

    /** Whether the box has finite bounds, each lower one below the upper. */
    private boolean isBoxValid() {
        for (int c = 0; c < ncoord; c++) {
            if (!Double.isFinite(lbnd[c])
                    || !Double.isFinite(ubnd[c])
                    || !Double.isFinite(width[c])
                    || width[c] <= 0.0) {
                return false;
            }
        }
        return true;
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
            point = new double[ncoord];
            values = new double[nvalue];
            trialPoint = new double[ncoord];
            trialValues = new double[nvalue];
            for (int k = 0; k < npoint; k++) {
                boolean good = isGood(target, k);
                for (int c = 0; good && c < ncoord; c++) {
                    point[c] = firstPosition(c, first[c][k]);
                }
                good = good && invertPoint(target, k);
                for (int c = 0; c < ncoord; c++) {
                    result[c][k] = good ? point[c] : bad;
                }
            }
            return;
        }
        int size = Math.min(VPoly.BLOCK, npoint);
        Scratch scratch = Scratch.own();
        double[][] arrays = scratch.take(5 * ncoord + 2 * nvalue + 4, size);
        divide(arrays);
        trialOf = new int[size];
        state = new State[size];
        nudged = new boolean[size];
        index = new int[size];
        if (ncoord == 1) {
            // One equation can always be solved, which the terms of a determinant of 1 say.
            Arrays.fill(det, 0, size, 1.0);
            Arrays.fill(sum, 0, size, 1.0);
        }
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

    /** Divides the arrays of a block among their uses. */
    private void divide(double[][] arrays) {
        int n = 0;
        y = Arrays.copyOfRange(arrays, n, n + ncoord);
        n += ncoord;
        x = Arrays.copyOfRange(arrays, n, n + ncoord);
        n += ncoord;
        trialX = Arrays.copyOfRange(arrays, n, n + ncoord);
        n += ncoord;
        scale = Arrays.copyOfRange(arrays, n, n + ncoord);
        n += ncoord;
        step = Arrays.copyOfRange(arrays, n, n + ncoord);
        n += ncoord;
        f = Arrays.copyOfRange(arrays, n, n + nvalue);
        n += nvalue;
        trialF = Arrays.copyOfRange(arrays, n, n + nvalue);
        n += nvalue;
        norm = arrays[n];
        stepNorm = arrays[n + 1];
        det = arrays[n + 2];
        sum = arrays[n + 3];
    }

    /** Whether target {@code k} is good and finite and the box can be used. */
    private boolean isGood(double[][] target, int k) {
        boolean good = usable;
        for (int c = 0; good && c < ncoord; c++) {
            good = ChebyMap.isGood(target[c][k]);
        }
        return good;
    }

    /** A first guess on axis {@code c} put into the box, or the centre of the box if it is not good. */
    private double firstPosition(int c, double guess) {
        return clip(c, ChebyMap.isGood(guess) ? guess : 0.5 * lbnd[c] + 0.5 * ubnd[c]);
    }

    /** {@code v}, or the end of the box on axis {@code c} that it is beyond. */
    private double clip(int c, double v) {
        return ChebyMap.cMax(lbnd[c], ChebyMap.cMin(ubnd[c], v));
    }

    /** The coordinate {@code v} on axis {@code c} moved by a correction in half-widths, within the box. */
    private double stepped(int c, double v, double correction) {
        return clip(c, v + correction * width[c]);
    }

    /**
     * The coordinate {@code v} on axis {@code c} of a stationary point, moved upward unless that leaves the
     * box. Comparing the room on each side instead would be a tie at the exact centre broken only by
     * rounding, which a fused multiply-add can flip.
     */
    private double nudge(int c, double v) {
        // C: a quarter of the half-width (chebymap.c IterInverse, since 90e3ecd2 and 1fe98185).
        double quarter = 0.25 * width[c];
        return v + quarter <= ubnd[c] ? v + quarter : v - quarter;
    }

    /**
     * Finds the correction and scaled residuals of a position from its residuals in {@link #vec} and its
     * Jacobian in {@link #mat}, for any number of axes and any values, and so what to do with it.
     */
    private State solve(int iter) {
        // The residual is checked before the Jacobian: an exact solution is usable even at
        // a singular point. Bad values never reach the equation solver.
        boolean valid = true;
        boolean exact = true;
        for (double v : vec) {
            valid &= ChebyMap.isGood(v);
            exact &= v == 0.0;
        }
        if (valid && exact) {
            return State.EXACT;
        }

        // Solve for steps in half-widths, each equation divided by its Jacobian row's norm
        // so that the singularity and residual tests do not depend on the units. A row
        // negligible against the bound on its output is singular whatever the solver
        // would make of it: normalised it would give a step far outside the box.
        boolean sing = false;
        maxResidual = 0.0;
        for (int irow = 0; irow < ncoord; irow++) {
            int first = irow * ncoord;
            double s = 0.0;
            for (int icol = 0; icol < ncoord; icol++) {
                valid &= ChebyMap.isGood(mat[first + icol]);
                mat[first + icol] *= width[icol];
                s += Math.abs(mat[first + icol]);
            }
            valid &= Double.isFinite(s);
            sing |= s <= minScale[irow];
            if (s > 0.0) {
                for (int icol = 0; icol < ncoord; icol++) {
                    mat[first + icol] /= s;
                }
                vec[irow] /= s;
            }
            valid &= Double.isFinite(vec[irow]);
            maxResidual = ChebyMap.cMax(maxResidual, Math.abs(vec[irow]));
            rowScale[irow] = s;
        }
        if (!valid || sing || !solveScaled()) {
            return State.SINGULAR;
        }
        boolean finite = true;
        double maxStep = 0.0;
        for (double v : vec) {
            finite &= Double.isFinite(v);
            maxStep = ChebyMap.cMax(maxStep, Math.abs(v));
        }
        return finite ? judge(maxResidual, maxStep, iter) : State.FAILED;
    }

    /** Solves the scaled equations, whose matrix is plus or minus one for one axis. */
    private boolean solveScaled() {
        if (ncoord == 1) {
            vec[0] /= mat[0];
            return true;
        }
        return MtrSolve.mtrSolveVec(ncoord, mat, vec);
    }

    /**
     * What to do with a position from its largest scaled residual and correction. If both are within
     * TolInverse the correction is applied (since 44342e17).
     */
    private State judge(double residual, double correction, int iter) {
        if (correction <= tol && residual <= tol) {
            return State.SOLVED;
        }
        return iter == maxiter ? State.FAILED : State.STEPPING;
    }

    /**
     * The size of the residual of a trial on one axis, or a NaN if the trial cannot be accepted: its value
     * is bad, the residual is not finite, or the scale is zero and the residual is not.
     */
    private static double scaledResidual(double target, double value, double scale) {
        double residual = Math.abs(target - value);
        if (scale > 0.0) {
            residual /= scale;
        }
        boolean valid = ChebyMap.isGood(value) && Double.isFinite(residual) && (scale != 0.0 || residual == 0.0);
        return valid ? residual : Double.NaN;
    }

    // ------------------------------------------------------------------
    // One position
    // ------------------------------------------------------------------

    /**
     * Newton iterations from {@link #point} until it is resolved or NiterInverse updates have been made; the
     * final pass only checks the last candidate. The polynomials at a position that has been stepped are
     * those found at its trial. A position with singular equations is moved once, if there is an update
     * still to come.
     *
     * @return whether {@link #point} is the position of target {@code k}, rather than there being none
     */
    private boolean invertPoint(double[][] target, int k) {
        boolean known = false;
        boolean nudgedOnce = false;
        for (int iter = 0; iter <= maxiter; iter++) {
            if (!known) {
                poly.evalPoint(point, values);
            }
            System.arraycopy(values, ncoord, mat, 0, mat.length);
            for (int c = 0; c < ncoord; c++) {
                vec[c] = target[c][k] - values[c];
            }
            State found = solve(iter);
            if (found == State.STEPPING && search(target, k)) {
                known = true;
            } else if (found == State.SINGULAR && !nudgedOnce && iter < maxiter) {
                for (int c = 0; c < ncoord; c++) {
                    point[c] = nudge(c, point[c]);
                }
                nudgedOnce = true;
                known = false;
            } else {
                for (int c = 0; found == State.SOLVED && c < ncoord; c++) {
                    point[c] = stepped(c, point[c], vec[c]);
                }
                return found == State.EXACT || found == State.SOLVED;
            }
        }
        return false;
    }

    /**
     * The search of {@link #takeSteps} for one position, which the trial accepted replaces.
     *
     * @return whether one was
     */
    private boolean search(double[][] target, int k) {
        double alpha = 1.0;
        for (int backtrack = 0; backtrack < MAX_BACKTRACK; backtrack++) {
            boolean changed = false;
            for (int c = 0; c < ncoord; c++) {
                trialPoint[c] = stepped(c, point[c], alpha * vec[c]);
                changed |= trialPoint[c] != point[c];
            }
            if (!changed) {
                return false;
            }
            poly.evalPoint(trialPoint, trialValues);
            boolean accepted = true;
            for (int c = 0; accepted && c < ncoord; c++) {
                accepted = scaledResidual(target[c][k], trialValues[c], rowScale[c]) < maxResidual;
            }
            if (accepted) {
                double[] swap = point;
                point = trialPoint;
                trialPoint = swap;
                swap = values;
                values = trialValues;
                trialValues = swap;
                return true;
            }
            alpha *= 0.5;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // A block of positions
    // ------------------------------------------------------------------

    /** Inverts the {@code n} targets in {@link #y} from their first positions in {@link #x}. */
    private void invertBlock(int start, int n, double[][] result, double bad) {
        int m = 0;
        for (int k = 0; k < n; k++) {
            if (isGood(y, k)) {
                for (int c = 0; c < ncoord; c++) {
                    y[c][m] = y[c][k];
                    x[c][m] = firstPosition(c, x[c][k]);
                }
                nudged[m] = false;
                index[m++] = k;
            } else {
                store(start + k, bad, result);
            }
        }
        // As for one position, but if any has been moved the polynomials are found again for them all.
        boolean stale = true;
        for (int iter = 0; iter <= maxiter && m > 0; iter++) {
            if (stale) {
                poly.transform(x, 0, m, f, Double.NaN);
            }
            if (ncoord == 2) {
                solve2(m, y, f, width, scale, step, norm, stepNorm, sum, det);
            } else if (ncoord == 1) {
                solve1(m, y[0], f[0], f[1], width[0], scale[0], step[0], norm, stepNorm);
            } else {
                // No residual is a NaN, so each position is solved by itself.
                Arrays.fill(norm, 0, m, Double.NaN);
            }
            int nstep = 0;
            stale = false;
            for (int k = 0; k < m; k++) {
                State found = isSolved(k) ? judge(norm[k], stepNorm[k], iter) : solveAlone(k, iter);
                if (found == State.STEPPING) {
                    nstep++;
                } else if (found == State.MOVED) {
                    stale = true;
                } else {
                    storeResult(k, found, start, result, bad);
                }
                state[k] = found;
            }
            takeSteps(m, nstep, start, result, bad);
            m = keepUnresolved(m);
        }
    }

    private void store(int element, double value, double[][] result) {
        for (int c = 0; c < ncoord; c++) {
            result[c][element] = value;
        }
    }

    /** Stores the result of position {@code k}, which has been resolved. */
    private void storeResult(int k, State found, int start, double[][] result, double bad) {
        int element = start + index[k];
        if (found == State.SOLVED) {
            for (int c = 0; c < ncoord; c++) {
                result[c][element] = stepped(c, x[c][k], step[c][k]);
            }
        } else if (found == State.EXACT) {
            for (int c = 0; c < ncoord; c++) {
                result[c][element] = x[c][k];
            }
        } else {
            store(element, bad, result);
        }
    }

    /**
     * For one axis, the correction and scaled residual of each position. The scaled Jacobian is plus or
     * minus one, so the correction has the size of the scaled residual.
     */
    private static void solve1(
            int n,
            double[] y,
            double[] f,
            double[] a,
            double width,
            double[] scale,
            double[] step,
            double[] norm,
            double[] stepNorm) {
        for (int k = 0; k < n; k++) {
            double sa = a[k] * width;
            double dx = (y[k] - f[k]) / sa;
            scale[k] = Math.abs(sa);
            step[k] = dx;
            norm[k] = Math.abs(dx);
            stepNorm[k] = Math.abs(dx);
        }
    }

    /**
     * For two axes, the correction and scaled residual of each position, with each equation divided by
     * the norm of its Jacobian row and the formulae of {@link MtrSolve#mtrSolveVec}.
     */
    private static void solve2(
            int n,
            double[][] y,
            double[][] f,
            double[] width,
            double[][] scale,
            double[][] step,
            double[] norm,
            double[] stepNorm,
            double[] sum,
            double[] det) {
        double w0 = width[0];
        double w1 = width[1];
        double[] y0 = y[0];
        double[] y1 = y[1];
        double[] f0 = f[0];
        double[] f1 = f[1];
        double[] fa = f[2];
        double[] fb = f[3];
        double[] fc = f[4];
        double[] fd = f[5];
        double[] scale0 = scale[0];
        double[] scale1 = scale[1];
        double[] step0 = step[0];
        double[] step1 = step[1];
        for (int k = 0; k < n; k++) {
            double a = fa[k] * w0;
            double b = fb[k] * w1;
            double c = fc[k] * w0;
            double d = fd[k] * w1;
            double s0 = Math.abs(a) + Math.abs(b);
            double s1 = Math.abs(c) + Math.abs(d);
            a /= s0;
            b /= s0;
            c /= s1;
            d /= s1;
            double v0 = (y0[k] - f0[k]) / s0;
            double v1 = (y1[k] - f1[k]) / s1;
            double p0 = a * d;
            double p1 = b * c;
            double dt = p0 - p1;
            double dx0 = (d * v0 - b * v1) / dt;
            double dx1 = (a * v1 - c * v0) / dt;
            scale0[k] = s0;
            scale1[k] = s1;
            step0[k] = dx0;
            step1[k] = dx1;
            norm[k] = Math.max(Math.abs(v0), Math.abs(v1));
            stepNorm[k] = Math.max(Math.abs(dx0), Math.abs(dx1));
            sum[k] = Math.abs(p0) + Math.abs(p1);
            det[k] = dt;
        }
    }

    /**
     * Whether {@link #solve1} or {@link #solve2} has found the correction and residual of position {@code
     * k}: everything is finite and the equations are not singular. A residual of zero is left to {@link
     * #solve}, since it ends the iteration whatever the Jacobian.
     */
    private boolean isSolved(int k) {
        boolean solved = norm[k] > 0.0
                && Double.isFinite(norm[k])
                && Double.isFinite(stepNorm[k])
                && MtrSolve.isSolvable(sum[k], det[k]);
        for (int c = 0; solved && c < ncoord; c++) {
            solved = scale[c][k] > minScale[c] && Double.isFinite(scale[c][k]);
        }
        return solved;
    }

    /** Does {@link #solve} for position {@code k}, which is moved if its equations are singular. */
    private State solveAlone(int k, int iter) {
        for (int i = 0; i < mat.length; i++) {
            mat[i] = f[ncoord + i][k];
        }
        for (int c = 0; c < ncoord; c++) {
            vec[c] = y[c][k] - f[c][k];
        }
        State found = solve(iter);
        if (found == State.SINGULAR && !nudged[k] && iter < maxiter) {
            nudged[k] = true;
            for (int c = 0; c < ncoord; c++) {
                x[c][k] = nudge(c, x[c][k]);
            }
            return State.MOVED;
        }
        norm[k] = maxResidual;
        for (int c = 0; c < ncoord; c++) {
            step[c][k] = vec[c];
            scale[c][k] = rowScale[c];
        }
        return found;
    }

    /**
     * C's {@code IterSteps} (chebymap.c, since {@code 4e1e7f06}): one bounded Newton update of each
     * of the {@code nstep} positions among the first {@code m} that need a step. The full correction is
     * tried first and then successive halvings, at most 32 trials, each trial position projected into the
     * box; a trial is accepted when its forward values and scaled residuals are finite (a zero scale
     * requiring a zero residual) and its largest scaled residual is below the position's norm. An accepted
     * trial replaces the position, and its forward value and derivatives those of the position, so that
     * they need not be evaluated again. A position whose trial is the position it holds cannot be
     * improved by a smaller correction; it is bad, as is one with no acceptable trial.
     */
    private void takeSteps(int m, int nstep, int start, double[][] result, double bad) {
        int left = nstep;
        double alpha = 1.0;
        for (int backtrack = 0; backtrack < MAX_BACKTRACK && left > 0; backtrack++) {
            int ntrial = placeTrials(m, alpha, start, result, bad);
            poly.transform(trialX, 0, ntrial, trialF, Double.NaN);
            left = ntrial;
            for (int j = 0; j < ntrial; j++) {
                if (isAccepted(j)) {
                    state[trialOf[j]] = State.STEPPED;
                    left--;
                }
            }
            if (left == 0 && ntrial == m) {
                // Every position took its step, so the trials are the new positions as they stand.
                double[][] swap = x;
                x = trialX;
                trialX = swap;
                swap = f;
                f = trialF;
                trialF = swap;
            } else {
                for (int j = 0; j < ntrial; j++) {
                    int k = trialOf[j];
                    if (state[k] == State.STEPPED) {
                        copy(j, trialX, k, x);
                        copy(j, trialF, k, f);
                    }
                }
            }
            alpha *= 0.5;
        }
        for (int k = 0; left > 0 && k < m; k++) {
            if (state[k] == State.STEPPING) {
                store(start + index[k], bad, result);
                state[k] = State.FAILED;
            }
        }
    }

    /**
     * Fills {@link #trialX} with a trial for each position that needs a step, which is {@code alpha} times
     * its correction. A position that the step does not move is bad.
     *
     * @return the number of trials
     */
    private int placeTrials(int m, double alpha, int start, double[][] result, double bad) {
        int ntrial = 0;
        for (int k = 0; k < m; k++) {
            if (state[k] != State.STEPPING) {
                continue;
            }
            boolean changed = false;
            for (int c = 0; c < ncoord; c++) {
                double value = stepped(c, x[c][k], alpha * step[c][k]);
                trialX[c][ntrial] = value;
                changed |= value != x[c][k];
            }
            if (changed) {
                trialOf[ntrial++] = k;
            } else {
                store(start + index[k], bad, result);
                state[k] = State.FAILED;
            }
        }
        return ntrial;
    }

    /** Whether trial {@code j} reduces the largest scaled residual of its position. */
    private boolean isAccepted(int j) {
        int k = trialOf[j];
        for (int c = 0; c < ncoord; c++) {
            double residual = scaledResidual(y[c][k], trialF[c][j], scale[c][k]);
            if (residual >= norm[k] || Double.isNaN(residual)) {
                return false;
            }
        }
        return true;
    }

    private static void copy(int from, double[][] source, int to, double[][] dest) {
        for (int c = 0; c < source.length; c++) {
            dest[c][to] = source[c][from];
        }
    }

    /**
     * Moves up the positions that have not been resolved.
     *
     * @return the number of them
     */
    private int keepUnresolved(int m) {
        int left = 0;
        for (int k = 0; k < m; k++) {
            if (state[k] == State.MOVED || state[k] == State.STEPPED) {
                if (left != k) {
                    copy(k, x, left, x);
                    copy(k, y, left, y);
                    copy(k, f, left, f);
                    nudged[left] = nudged[k];
                    index[left] = index[k];
                }
                left++;
            }
        }
        return left;
    }
}
