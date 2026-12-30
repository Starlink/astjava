package uk.ac.starlink.ast.internal.vmath;

/**
 * Evaluates two splines of two variables that share their knots, and their derivatives: a port of the AST
 * library's {@code vspline.c}, with the arithmetic it uses for a processor without a fused multiply-add.
 *
 * <p>C evaluates a block of points together, one step after another, to use vector instructions. HotSpot
 * gains nothing from that for a spline of order four or less, since most of the time goes on reading knots
 * and coefficients from places that differ between the points, so one point is done at a time here.
 *
 * <p>An evaluator holds work space, so it must not be used by two threads at once.
 */
public final class VSpline {

    /** The largest order of a spline. An order of four is a cubic. */
    public static final int MAX_ORDER = 6;

    /** The value of AST__BAD. */
    private static final double BAD = -Double.MAX_VALUE;

    private final int kx;
    private final int ky;
    private final int nx;
    private final int ny;
    private final double[] tx;
    private final double[] ty;
    private final double[] cu;
    private final double[] cv;

    // The area over which the splines are defined, and whether it has no width on one of the axes.
    private final double xlo;
    private final double xhi;
    private final double ylo;
    private final double yhi;
    private final boolean flat;

    // The knot intervals of the last point. Neighbouring points are often in the same ones.
    private int ix;
    private int iy;

    // For the last point, the B-splines on each axis that are not zero, and their derivatives.
    private final double[] bx = new double[MAX_ORDER];
    private final double[] by = new double[MAX_ORDER];
    private final double[] dx = new double[MAX_ORDER];
    private final double[] dy = new double[MAX_ORDER];

    /**
     * Creates an evaluator, which uses the arrays that it is given.
     *
     * @param kx the order of the splines along the first axis, no more than {@link #MAX_ORDER}
     * @param ky the order of the splines along the second axis, no more than {@link #MAX_ORDER}
     * @param nx the number of coefficients along the first axis
     * @param ny the number of coefficients along the second axis
     * @param tx the {@code nx + kx} knots on the first axis, none less than the one before
     * @param ty the {@code ny + ky} knots on the second axis, none less than the one before
     * @param cu the coefficients of the first spline, {@code i + nx*j} for position i along the first axis
     *     and j along the second
     * @param cv the coefficients of the second spline, in the same order
     */
    public VSpline(int kx, int ky, int nx, int ny, double[] tx, double[] ty, double[] cu, double[] cv) {
        this.kx = kx;
        this.ky = ky;
        this.nx = nx;
        this.ny = ny;
        this.tx = tx;
        this.ty = ty;
        this.cu = cu;
        this.cv = cv;
        xlo = tx[kx - 1];
        xhi = tx[nx];
        ylo = ty[ky - 1];
        yhi = ty[ny];
        flat = !(xhi > xlo && yhi > ylo);
        ix = kx - 1;
        iy = ky - 1;
    }

    // ------------------------------------------------------------------
    // Any position
    // ------------------------------------------------------------------

    /**
     * Finds the values of the splines at many positions. The results for a position do not depend on the
     * others.
     *
     * @param n the number of positions
     * @param x the positions on the first axis; one that is AST__BAD or NaN is bad
     * @param y the positions on the second axis
     * @param outunit whether a position outside the area covered by the splines has itself as its value,
     *     rather than the bad value
     * @param u receives the values of the first spline; it may be the same array as an input
     * @param v receives the values of the second spline; it may be the same array as an input
     * @param bad the bad value to write
     */
    public void values(int n, double[] x, double[] y, boolean outunit, double[] u, double[] v, double bad) {
        double[] f = new double[2];
        for (int i = 0; i < n; i++) {
            eval(x[i], y[i], outunit, false, f);
            u[i] = orBad(f[0], bad);
            v[i] = orBad(f[1], bad);
        }
    }

    private static boolean isBad(double v) {
        return v == BAD || Double.isNaN(v);
    }

    private static double orBad(double v, double bad) {
        return isBad(v) ? bad : v;
    }

    /**
     * Finds the values of the splines at any position, and their derivatives if they are wanted. The splines
     * are defined only within the basic interval of each sequence of knots, which runs from knot k-1 to knot
     * n and includes both. This is the whole extent of the knots if the first k and the last k of them are
     * coincident, but is smaller otherwise.
     *
     * @param x the position on the first axis
     * @param y the position on the second axis
     * @param outunit what to do outside that area: give the values of a unit transformation if true, and
     *     AST__BAD if false
     * @param deriv whether derivatives are needed
     * @param f receives u and v and, if {@code deriv} is set, du/dx, du/dy, dv/dx and dv/dy; all are
     *     AST__BAD if the position is AST__BAD or NaN on either axis, and inside the area if no knot
     *     interval on an axis has a width
     */
    public void eval(double x, double y, boolean outunit, boolean deriv, double[] f) {
        boolean inside = x >= xlo && x <= xhi && y >= ylo && y <= yhi;
        if (inside && !flat && x != BAD && y != BAD) {
            evalInside(x, y, deriv, f);
        } else if (inside || !outunit || isBad(x) || isBad(y)) {
            for (int j = 0; j < (deriv ? 6 : 2); j++) {
                f[j] = BAD;
            }
        } else {
            f[0] = x;
            f[1] = y;
            if (deriv) {
                f[2] = 1.0;
                f[3] = 0.0;
                f[4] = 0.0;
                f[5] = 1.0;
            }
        }
    }

    /** As {@link #eval}, for a position inside the area covered, which must have a width on both axes. */
    private void evalInside(double x, double y, boolean deriv, double[] f) {
        ix = interval(tx, kx, nx, x, ix);
        iy = interval(ty, ky, ny, y, iy);
        if (kx == 4 && ky == 4) {
            cubics(x, y, deriv, f);
        } else {
            anyOrders(x, y, deriv, f);
        }
    }

    /**
     * Finds the knot interval that holds a position on one axis: the {@code i} for which {@code t[i] <= x <
     * t[i + 1]}. At the upper limit of the spline, {@code t[n]}, it is the last interval that has a width.
     * The position must be from {@code t[k - 1]} to {@code t[n]}, and these must differ. The interval {@code
     * hint} is tried first. It has no effect on the result.
     */
    private static int interval(double[] t, int k, int n, double x, int hint) {
        if (x >= t[hint] && x < t[hint + 1]) {
            return hint;
        }
        if (x >= t[n]) {
            int last = n - 1;
            while (t[last] == t[n]) {
                last--;
            }
            return last;
        }
        // The interval is one of the "len" that start at "lo". The number of times round depends only on
        // the number of intervals, which a processor can predict.
        int lo = k - 1;
        int len = n - lo;
        while (len > 1) {
            int half = len >>> 1;
            lo = x >= t[lo + half] ? lo + half : lo;
            len -= half;
        }
        return lo;
    }

    // ------------------------------------------------------------------
    // The arithmetic
    // ------------------------------------------------------------------

    // One step of the recurrence that raises the order of the B-splines takes each B-spline of one order,
    // which is zero outside the knots lo and hi, and finds what it contributes to two of the next order.

    /** A B-spline divided by the distance between its knots. */
    private static double scaled(double b, double lo, double hi) {
        return b / (hi - lo);
    }

    /** The first B-spline of the next order: what this one gives it, and what the one before did. */
    private static double raised(double q, double x, double hi, double saved) {
        return (hi - x) * q + saved;
    }

    /** What a B-spline contributes to the second one of the next order. */
    private static double saved(double q, double x, double lo) {
        return (x - lo) * q;
    }

    /**
     * Finds the derivatives of the {@code k} B-splines of order {@code k}, from the {@link #scaled} ones of
     * the order below. Each has contributions from two of those, but the first and last from one only.
     */
    private static void slopes(int k, double[] w, double[] d) {
        double before = 0.0;
        for (int r = 0; r < k; r++) {
            double after = r < k - 1 ? w[r] : 0.0;
            d[r] = (k - 1) * (before - after);
            before = after;
        }
    }

    /** The sum of the products of two coefficients and B-splines. */
    private static double pair(double[] c, int i, double[] b, int r) {
        return c[i + r + 1] * b[r + 1] + c[i + r] * b[r];
    }

    // ------------------------------------------------------------------
    // Splines of any order
    // ------------------------------------------------------------------

    /** As {@link #evalInside}, once the intervals are known. */
    void anyOrders(double x, double y, boolean deriv, double[] f) {
        int first = ix - kx + 1 + nx * (iy - ky + 1);
        basis(tx, ix, kx, x, bx, dx);
        basis(ty, iy, ky, y, by, dy);
        f[0] = sum(cu, first, bx, by);
        f[1] = sum(cv, first, bx, by);
        if (deriv) {
            slopes(kx, dx, dx);
            slopes(ky, dy, dy);
            f[2] = sum(cu, first, dx, by);
            f[3] = sum(cu, first, bx, dy);
            f[4] = sum(cv, first, dx, by);
            f[5] = sum(cv, first, bx, dy);
        }
    }

    /**
     * Finds the B-splines of order {@code k} on one axis that are not zero in interval {@code i}: {@code
     * b[r]} is the one that multiplies coefficient {@code i - k + 1 + r}. {@code w} receives the {@link
     * #scaled} ones of the order below.
     */
    private static void basis(double[] t, int i, int k, double x, double[] b, double[] w) {
        b[0] = 1.0;
        for (int j = 1; j < k; j++) {
            double save = 0.0;
            for (int r = 0; r < j; r++) {
                double lo = t[i + r + 1 - j];
                double hi = t[i + r + 1];
                double q = scaled(b[r], lo, hi);
                w[r] = q;
                b[r] = raised(q, x, hi, save);
                save = saved(q, x, lo);
            }
            b[j] = save;
        }
    }

    /**
     * Adds up the products of the coefficients that apply to a point, the first of which is {@code
     * c[first]}, with the B-splines on both axes, or their derivatives: along the first axis, and then over
     * the rows.
     */
    private double sum(double[] c, int first, double[] b, double[] w) {
        double s = w[0] * row(kx, c, first, b);
        for (int r = 1; r < ky; r++) {
            s = w[r] * row(kx, c, first + r * nx, b) + s;
        }
        return s;
    }

    /** The sum along one row of {@code k} coefficients, in the order in which C adds them up. */
    private static double row(int k, double[] c, int i, double[] b) {
        double s = k > 1 ? pair(c, i, b, 0) : c[i] * b[0];
        if (k > 3) {
            s += pair(c, i, b, 2);
        }
        if (k > 5) {
            s += pair(c, i, b, 4);
        } else if (k == 3 || k == 5) {
            s += c[i + k - 1] * b[k - 1];
        }
        return s;
    }

    // ------------------------------------------------------------------
    // Cubic splines
    // ------------------------------------------------------------------

    // These do as the functions for any order do, with the loops written out, which halves the time.

    /** As {@link #anyOrders}, for splines of order four on both axes. */
    private void cubics(double x, double y, boolean deriv, double[] f) {
        int first = ix - 3 + nx * (iy - 3);
        cubicBasis(tx, ix, x, bx, dx);
        cubicBasis(ty, iy, y, by, dy);
        f[0] = cubicSum(cu, first, nx, bx, by);
        f[1] = cubicSum(cv, first, nx, bx, by);
        if (deriv) {
            slopes(4, dx, dx);
            slopes(4, dy, dy);
            f[2] = cubicSum(cu, first, nx, dx, by);
            f[3] = cubicSum(cu, first, nx, bx, dy);
            f[4] = cubicSum(cv, first, nx, dx, by);
            f[5] = cubicSum(cv, first, nx, bx, dy);
        }
    }

    /** As {@link #basis}. */
    private static void cubicBasis(double[] t, int i, double x, double[] b, double[] w) {
        double t0 = t[i - 2];
        double t1 = t[i - 1];
        double t2 = t[i];
        double t3 = t[i + 1];
        double t4 = t[i + 2];
        double t5 = t[i + 3];

        double q0 = scaled(1.0, t2, t3);
        double b0 = raised(q0, x, t3, 0.0);
        double b1 = saved(q0, x, t2);

        q0 = scaled(b0, t1, t3);
        double q1 = scaled(b1, t2, t4);
        b0 = raised(q0, x, t3, 0.0);
        b1 = raised(q1, x, t4, saved(q0, x, t1));
        double b2 = saved(q1, x, t2);

        q0 = scaled(b0, t0, t3);
        q1 = scaled(b1, t1, t4);
        double q2 = scaled(b2, t2, t5);
        b[0] = raised(q0, x, t3, 0.0);
        b[1] = raised(q1, x, t4, saved(q0, x, t0));
        b[2] = raised(q2, x, t5, saved(q1, x, t1));
        b[3] = saved(q2, x, t2);
        w[0] = q0;
        w[1] = q1;
        w[2] = q2;
    }

    /** As {@link #sum}. */
    private static double cubicSum(double[] c, int first, int nx, double[] b, double[] w) {
        double s = w[0] * cubicRow(c, first, b);
        s = w[1] * cubicRow(c, first + nx, b) + s;
        s = w[2] * cubicRow(c, first + 2 * nx, b) + s;
        return w[3] * cubicRow(c, first + 3 * nx, b) + s;
    }

    /** As {@link #row}. */
    private static double cubicRow(double[] c, int i, double[] b) {
        return pair(c, i, b, 0) + pair(c, i, b, 2);
    }
}
