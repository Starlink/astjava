package uk.ac.starlink.ast.internal.wcslib;

import uk.ac.starlink.ast.internal.wcslib.Prj.PrjPrm;
import uk.ac.starlink.ast.internal.wcslib.Prj.Status;

/**
 * TPN: the gnomonic projection with polynomial correction terms.
 *
 * <p>The projection is AST's own addition to its fork of wcslib, which uses it to implement the IRAF TNX
 * projection and the DSS plate solution encoding. It is no longer part of the FITS-WCS standard. {@code prm.p}
 * holds the coefficients of the latitude-axis polynomial and {@code prm.p2} those of the longitude axis;
 * {@code prm.n} says whether the TAN projection is applied as well as the polynomial. {@code prm.w[0]} is 0 if there
 * is no polynomial correction, and {@code prm.w[1]} is 0 if the polynomials have no terms above third order.
 *
 * <p>The bounds tests apply unconditionally: the {@code prj->flag > 0} tests of the C bodies are taken as true.
 *
 * <p>Ported from Rust {@code wcslib/tpn.rs}; C {@code wcslib/tpn.c}.
 */
final class Tpn {

    /**
     * Newton's method in the forward projection stops when both corrections are within this fraction of the new
     * coordinate (the {@code tol} of {@code tpn.c}), plus {@link #NEWTON_ABSOLUTE_TOLERANCE} of the radius.
     */
    static final double NEWTON_RELATIVE_TOLERANCE = 1.0e-5;

    /**
     * A correction smaller than this fraction of the radius of the sphere, {@code r0}, also ends the iteration (the
     * {@code atol} of {@code tpn.c}). A coordinate that should be zero is only ever found to be some rounding error,
     * so a relative tolerance alone would not end it. The error that remains after a step this small is negligible,
     * since each step roughly squares it.
     */
    static final double NEWTON_ABSOLUTE_TOLERANCE = 1.0e-12;

    /** The most iterations the forward projection makes before it gives up (the loop bound of {@code tpn.c}). */
    static final int NEWTON_MAX_ITERATIONS = 50;

    private Tpn() {}

    /** The products of a point (x, y) that the terms up to third order use, in the names and arithmetic of C. */
    private static final class LowTerms {
        final double x;
        final double y;
        final double x2;
        final double xy;
        final double y2;
        final double r2;
        final double r;
        final double x3;
        final double x2y;
        final double xy2;
        final double y3;
        final double r3;

        LowTerms(double x, double y) {
            this.x = x;
            this.y = y;
            x2 = x * x;
            xy = x * y;
            y2 = y * y;
            r2 = x2 + y2;
            r = Math.sqrt(r2);
            x3 = x2 * x;
            x2y = x2 * y;
            xy2 = x * y2;
            y3 = y * y2;
            r3 = r * r2;
        }

        /** The longitude-axis polynomial in {@code a} (C's {@code f} and {@code xi}) up to third order. */
        double xi(double[] a) {
            return a[0]
                    + a[1] * x
                    + a[2] * y
                    + a[3] * r
                    + a[4] * x2
                    + a[5] * xy
                    + a[6] * y2
                    + a[7] * x3
                    + a[8] * x2y
                    + a[9] * xy2
                    + a[10] * y3
                    + a[11] * r3;
        }

        /** The latitude-axis polynomial in {@code b} (C's {@code g} and {@code eta}) up to third order. */
        double eta(double[] b) {
            return b[0]
                    + b[1] * y
                    + b[2] * x
                    + b[3] * r
                    + b[4] * y2
                    + b[5] * xy
                    + b[6] * x2
                    + b[7] * y3
                    + b[8] * xy2
                    + b[9] * x2y
                    + b[10] * x3
                    + b[11] * r3;
        }
    }

    /**
     * The products of a point that the terms above third order use, and those terms of the polynomials and of
     * their derivatives. Each method adds its terms to the sum of those up to third order.
     */
    private static final class HighTerms {
        final LowTerms t;
        final double x4;
        final double x3y;
        final double x2y2;
        final double xy3;
        final double y4;
        final double x5;
        final double x4y;
        final double x3y2;
        final double x2y3;
        final double xy4;
        final double y5;
        final double r5;
        final double x6;
        final double x5y;
        final double x4y2;
        final double x3y3;
        final double x2y4;
        final double xy5;
        final double y6;
        final double x7;
        final double x6y;
        final double x5y2;
        final double x4y3;
        final double x3y4;
        final double x2y5;
        final double xy6;
        final double y7;
        final double r7;

        HighTerms(LowTerms t) {
            this.t = t;
            x4 = t.x3 * t.x;
            x3y = t.x3 * t.y;
            x2y2 = t.x2 * t.y2;
            xy3 = t.x * t.y3;
            y4 = t.y * t.y3;
            x5 = x4 * t.x;
            x4y = x4 * t.y;
            x3y2 = t.x3 * t.y2;
            x2y3 = t.x2 * t.y3;
            xy4 = t.x * y4;
            y5 = t.y * y4;
            r5 = t.r3 * t.r2;
            x6 = x5 * t.x;
            x5y = x5 * t.y;
            x4y2 = x4 * t.y2;
            x3y3 = t.x3 * t.y3;
            x2y4 = t.x2 * y4;
            xy5 = t.x * y5;
            y6 = t.y * y5;
            x7 = x6 * t.x;
            x6y = x6 * t.y;
            x5y2 = x5 * t.y2;
            x4y3 = x4 * t.y3;
            x3y4 = t.x3 * y4;
            x2y5 = t.x2 * y5;
            xy6 = t.x * y6;
            y7 = t.y * y6;
            r7 = r5 * t.r2;
        }

        /** Adds to {@code f}, the longitude-axis polynomial. */
        double xi(double f, double[] a) {
            return f
                    + a[12] * x4
                    + a[13] * x3y
                    + a[14] * x2y2
                    + a[15] * xy3
                    + a[16] * y4
                    + a[17] * x5
                    + a[18] * x4y
                    + a[19] * x3y2
                    + a[20] * x2y3
                    + a[21] * xy4
                    + a[22] * y5
                    + a[23] * r5
                    + a[24] * x6
                    + a[25] * x5y
                    + a[26] * x4y2
                    + a[27] * x3y3
                    + a[28] * x2y4
                    + a[29] * xy5
                    + a[30] * y6
                    + a[31] * x7
                    + a[32] * x6y
                    + a[33] * x5y2
                    + a[34] * x4y3
                    + a[35] * x3y4
                    + a[36] * x2y5
                    + a[37] * xy6
                    + a[38] * y7
                    + a[39] * r7;
        }

        /** Adds to {@code g}, the latitude-axis polynomial. */
        double eta(double g, double[] b) {
            return g
                    + b[12] * y4
                    + b[13] * xy3
                    + b[14] * x2y2
                    + b[15] * x3y
                    + b[16] * x4
                    + b[17] * y5
                    + b[18] * xy4
                    + b[19] * x2y3
                    + b[20] * x3y2
                    + b[21] * x4y
                    + b[22] * x5
                    + b[23] * r5
                    + b[24] * y6
                    + b[25] * xy5
                    + b[26] * x2y4
                    + b[27] * x3y3
                    + b[28] * x4y2
                    + b[29] * x5y
                    + b[30] * x6
                    + b[31] * y7
                    + b[32] * xy6
                    + b[33] * x2y5
                    + b[34] * x3y4
                    + b[35] * x4y3
                    + b[36] * x5y2
                    + b[37] * x6y
                    + b[38] * x7
                    + b[39] * r7;
        }

        /** Adds to {@code fx}, the partial derivative of xi with respect to x. */
        double dxiDx(double fx, double[] a) {
            return fx
                    + 4.0 * a[12] * t.x3
                    + 3.0 * a[13] * t.x2y
                    + 2.0 * a[14] * t.xy2
                    + a[15] * t.y3
                    + 5.0 * a[17] * x4
                    + 4.0 * a[18] * x3y
                    + 3.0 * a[19] * x2y2
                    + 2.0 * a[20] * xy3
                    + a[21] * y4
                    + 5.0 * a[23] * t.r3 * t.x
                    + 6.0 * a[24] * x5
                    + 5.0 * a[25] * x4y
                    + 4.0 * a[26] * x3y2
                    + 3.0 * a[27] * x2y3
                    + 2.0 * a[28] * xy4
                    + a[29] * y5
                    + 7.0 * a[31] * x6
                    + 6.0 * a[32] * x5y
                    + 5.0 * a[33] * x4y2
                    + 4.0 * a[34] * x3y3
                    + 3.0 * a[35] * x2y4
                    + 2.0 * a[36] * xy5
                    + a[37] * y6
                    + 7.0 * a[39] * r5 * t.x;
        }

        /** Adds to {@code fy}, the partial derivative of xi with respect to y. */
        double dxiDy(double fy, double[] a) {
            return fy
                    + a[13] * t.x3
                    + 2.0 * a[14] * t.x2y
                    + 3.0 * a[15] * t.xy2
                    + 4.0 * a[16] * t.y3
                    + a[18] * x4
                    + 2.0 * a[19] * x3y
                    + 3.0 * a[20] * x2y2
                    + 4.0 * a[21] * xy3
                    + 5.0 * a[22] * y4
                    + 5.0 * a[23] * t.r3 * t.y
                    + a[25] * x5
                    + 2.0 * a[26] * x4y
                    + 3.0 * a[27] * x3y2
                    + 4.0 * a[28] * x2y3
                    + 5.0 * a[29] * xy4
                    + 6.0 * a[30] * y5
                    + a[32] * x6
                    + 2.0 * a[33] * x5y
                    + 3.0 * a[34] * x4y2
                    + 4.0 * a[35] * x3y3
                    + 5.0 * a[36] * x2y4
                    + 6.0 * a[37] * xy5
                    + 7.0 * a[38] * y6
                    + 7.0 * a[39] * r5 * t.y;
        }

        /** Adds to {@code gx}, the partial derivative of eta with respect to x. */
        double detaDx(double gx, double[] b) {
            return gx
                    + b[13] * t.y3
                    + 2.0 * b[14] * t.xy2
                    + 3.0 * b[15] * t.x2y
                    + 4.0 * b[16] * t.x3
                    + b[18] * y4
                    + 2.0 * b[19] * xy3
                    + 3.0 * b[20] * x2y2
                    + 4.0 * b[21] * x3y
                    + 5.0 * b[22] * x4
                    + 5.0 * b[23] * t.r3 * t.x
                    + b[25] * y5
                    + 2.0 * b[26] * xy4
                    + 3.0 * b[27] * x2y3
                    + 4.0 * b[28] * x3y2
                    + 5.0 * b[29] * x4y
                    + 6.0 * b[30] * x5
                    + b[32] * y6
                    + 2.0 * b[33] * xy5
                    + 3.0 * b[34] * x2y4
                    + 4.0 * b[35] * x3y3
                    + 5.0 * b[36] * x4y2
                    + 6.0 * b[37] * x5y
                    + 7.0 * b[38] * x6
                    + 7.0 * b[39] * r5 * t.x;
        }

        /** Adds to {@code gy}, the partial derivative of eta with respect to y. */
        double detaDy(double gy, double[] b) {
            return gy
                    + 4.0 * b[12] * t.y3
                    + 3.0 * b[13] * t.xy2
                    + 2.0 * b[14] * t.x2y
                    + b[15] * t.x3
                    + 5.0 * b[17] * y4
                    + 4.0 * b[18] * xy3
                    + 3.0 * b[19] * x2y2
                    + 2.0 * b[20] * x3y
                    + b[21] * x4
                    + 5.0 * b[23] * t.r3 * t.y
                    + 6.0 * b[24] * y5
                    + 5.0 * b[25] * xy4
                    + 4.0 * b[26] * x2y3
                    + 3.0 * b[27] * x3y2
                    + 2.0 * b[28] * x4y
                    + b[29] * x5
                    + 7.0 * b[31] * y6
                    + 6.0 * b[32] * xy5
                    + 5.0 * b[33] * x2y4
                    + 4.0 * b[34] * x3y3
                    + 3.0 * b[35] * x4y2
                    + 2.0 * b[36] * x5y
                    + b[37] * x6
                    + 7.0 * b[39] * r5 * t.y;
        }
    }

    // tpn.c astTPNset.
    static Status tpnSet(PrjPrm prm) {
        prm.phi0 = 0.0;
        prm.theta0 = 90.0;

        if (prm.r0 == 0.0) {
            prm.r0 = Trig.R2D;
        }

        // If all coefficients have their "unit" values, the polynomial correction is not needed.
        prm.w[0] = 0.0;

        if (prm.p[0] != 0.0 || prm.p2[0] != 0.0) {
            prm.w[0] = 1.0;
        } else if (prm.p[1] != 1.0 || prm.p2[1] != 1.0) {
            prm.w[0] = 1.0;
        } else {
            for (int m = 2; m < WcsProjection.WCSLIB_MXPAR; m++) {
                if (prm.p[m] != 0.0 || prm.p2[m] != 0.0) {
                    prm.w[0] = 1.0;
                    break;
                }
            }
        }

        // Most polynomials are cubic, so see if the higher terms can be skipped.
        prm.w[1] = 0.0;
        for (int m = 12; m < 40; m++) {
            if (prm.p[m] != 0.0 || prm.p2[m] != 0.0) {
                prm.w[1] = 1.0;
                break;
            }
        }

        return Status.OK;
    }

    // tpn.c astTPNfwd.
    static Status tpnFwd(PrjPrm prm, double phi, double theta, double[] out) {
        if (front(prm, phi, theta, out) != Status.OK) {
            out[0] = 0.0;
            out[1] = 0.0;
            return Status.BAD_POINT;
        }

        // Simple tan.
        if (prm.w[0] == 0.0) {
            return Status.OK;
        }

        // Tan with polynomial corrections.
        double xi = out[0];
        double eta = out[1];
        start(prm, xi, eta, out);
        return iterate(prm, xi, eta, NEWTON_MAX_ITERATIONS, out, null);
    }

    /**
     * Puts in {@code out} the gnomonic projection of (phi, theta) to (xi, eta), or (phi, theta) unchanged when the
     * projection excludes the TAN term. A point beyond the equator is bad, and {@code out} is then unchanged.
     */
    static Status front(PrjPrm prm, double phi, double theta, double[] out) {
        if (prm.n != 0) {
            double s = Trig.sind(theta);
            if (s < 0.0) {
                return Status.BAD_POINT;
            }
            double r = prm.r0 * Trig.cosd(theta) / s;
            out[0] = r * Trig.sind(phi);
            out[1] = -r * Trig.cosd(phi);
        } else {
            out[0] = phi;
            out[1] = theta;
        }
        return Status.OK;
    }

    /** Puts in {@code out} the (x, y) from which the iteration for (xi, eta) starts. */
    static void start(PrjPrm prm, double xi, double eta, double[] out) {
        double[] a = prm.p2;
        double[] b = prm.p;

        // Initial guess: linear solution assuming a3,... and b3,... are zero.
        double x;
        double y;
        double denom = a[1] * b[1] - a[2] * b[2];
        if (denom != 0.0) {
            x = (xi * b[1] - eta * a[2] - a[0] * b[1] + b[0] * a[2]) / denom;
            y = -(xi * b[2] - eta * a[1] - a[0] * b[2] + b[0] * a[1]) / denom;
        } else {
            if (a[1] != 0.0) {
                x = (xi - a[0]) / a[1];
            } else {
                x = a[0];
            }

            if (b[1] != 0.0) {
                y = (eta - b[0]) / b[1];
            } else {
                y = b[0];
            }
        }

        // The linear solution can be a long way from the answer if the higher terms are large. They often are
        // for an image that is far from the reference point, even if the whole correction is small, because the
        // terms cancel each other within the image. Newton's method may then converge to another root of the
        // polynomial. The other guess is the uncorrected position, (xi, eta). If the two differ by more than a
        // tenth of the distance from the reference point, use the uncorrected position if the correction there is
        // less than a quarter of that distance, or if the polynomial takes it closer to the required position
        // than it takes the linear solution.
        double dist = Math.abs(xi) + Math.abs(eta);
        if (Math.abs(x - xi) + Math.abs(y - eta) > 0.1 * dist) {
            poly(prm, xi, eta, out);
            double corr = Math.abs(out[0] - xi) + Math.abs(out[1] - eta);
            boolean useLinear = corr >= 0.25 * dist;
            if (useLinear) {
                poly(prm, x, y, out);
                useLinear = Math.abs(out[0] - xi) + Math.abs(out[1] - eta) <= corr;
            }
            if (!useLinear) {
                x = xi;
                y = eta;
            }
        }
        out[0] = x;
        out[1] = y;
    }

    /**
     * Finds the (x, y) whose polynomials are (xi, eta) by Newton's method, starting from the point in {@code out},
     * where the last iterate is put whether or not the iteration converged. A point that has not converged after
     * {@code maxIterations} iterations is bad. {@code jacobian}, if not null, receives the partial derivatives of
     * xi with respect to x and y and of eta with respect to x and y that the last iteration used.
     */
    static Status iterate(PrjPrm prm, double xi, double eta, int maxIterations, double[] out, double[] jacobian) {
        double[] a = prm.p2;
        double[] b = prm.p;
        double x = out[0];
        double y = out[1];
        boolean high = prm.w[1] != 0.0;
        double atol = NEWTON_ABSOLUTE_TOLERANCE * prm.r0;
        boolean ok = false;
        for (int i = 0; i < maxIterations; i++) {
            LowTerms t = new LowTerms(x, y);
            double r = t.r;

            // The xi and eta models corresponding to the current x and y.
            double f = t.xi(a);
            double g = t.eta(b);

            double xr = r != 0.0 ? x / r : 0.0;
            double yr = r != 0.0 ? y / r : 0.0;

            // Partial derivative of xi wrt x...
            double fx = a[1]
                    + a[3] * xr
                    + 2.0 * a[4] * x
                    + a[5] * y
                    + 3.0 * a[7] * t.x2
                    + 2.0 * a[8] * t.xy
                    + a[9] * t.y2
                    + 3.0 * a[11] * r * x;
            // Partial derivative of xi wrt y...
            double fy = a[2]
                    + a[3] * yr
                    + a[5] * x
                    + 2.0 * a[6] * y
                    + a[8] * t.x2
                    + 2.0 * a[9] * t.xy
                    + 3.0 * a[10] * t.y2
                    + 3.0 * a[11] * r * y;
            // Partial derivative of eta wrt x...
            double gx = b[2]
                    + b[3] * xr
                    + b[5] * y
                    + 2.0 * b[6] * x
                    + b[8] * t.y2
                    + 2.0 * b[9] * t.xy
                    + 3.0 * b[10] * t.x2
                    + 3.0 * b[11] * r * x;
            // Partial derivative of eta wrt y...
            double gy = b[1]
                    + b[3] * yr
                    + 2.0 * b[4] * y
                    + b[5] * x
                    + 3.0 * b[7] * t.y2
                    + 2.0 * b[8] * t.xy
                    + b[9] * t.x2
                    + 3.0 * b[11] * r * y;

            // Add the terms above third order, if there are any.
            if (high) {
                HighTerms h = new HighTerms(t);
                f = h.xi(f, a);
                g = h.eta(g, b);
                fx = h.dxiDx(fx, a);
                fy = h.dxiDy(fy, a);
                gx = h.detaDx(gx, b);
                gy = h.detaDy(gy, b);
            }

            // Calculate new x and y values.
            f = f - xi;
            g = g - eta;
            double dx = ((-f * gy) + (g * fy)) / ((fx * gy) - (fy * gx));
            double dy = ((-g * fx) + (f * gx)) / ((fx * gy) - (fy * gx));
            x += dx;
            y += dy;
            if (jacobian != null) {
                jacobian[0] = fx;
                jacobian[1] = fy;
                jacobian[2] = gx;
                jacobian[3] = gy;
            }

            // Check if convergence has been achieved.
            if (Math.abs(dx) <= NEWTON_RELATIVE_TOLERANCE * Math.abs(x) + atol
                    && Math.abs(dy) <= NEWTON_RELATIVE_TOLERANCE * Math.abs(y) + atol) {
                ok = true;
                break;
            }
        }

        out[0] = x;
        out[1] = y;
        return ok ? Status.OK : Status.BAD_POINT;
    }

    /** Puts in {@code out} the (xi, eta) that the polynomials give for (x, y); {@code TPNpoly} of {@code tpn.c}. */
    private static void poly(PrjPrm prm, double x, double y, double[] out) {
        LowTerms t = new LowTerms(x, y);
        double f = t.xi(prm.p2);
        double g = t.eta(prm.p);
        if (prm.w[1] != 0.0) {
            HighTerms h = new HighTerms(t);
            f = h.xi(f, prm.p2);
            g = h.eta(g, prm.p);
        }
        out[0] = f;
        out[1] = g;
    }

    // tpn.c astTPNrev.
    static Status tpnRev(PrjPrm prm, double x, double y, double[] out) {
        // Simple tan.
        if (prm.w[0] == 0.0) {
            out[0] = x;
            out[1] = y;
        } else {
            // Tan with polynomial corrections.
            poly(prm, x, y, out);
        }

        // Now do the tan projection.
        if (prm.n != 0) {
            double xi = out[0];
            double eta = out[1];
            double r = Math.sqrt(xi * xi + eta * eta);
            out[0] = r == 0.0 ? 0.0 : Trig.atan2d(xi, -eta);
            out[1] = Trig.atan2d(prm.r0, r);
        }

        return Status.OK;
    }
}
