package uk.ac.starlink.ast;

/**
 * The quadratic fit to a Mapping with two inputs that {@link Mapping#quadApprox} makes (C's {@code
 * QuadApprox}, mapping.c).
 */
final class QuadApprox {

    private QuadApprox() {}

    /**
     * Fits {@code a0 + a1*x + a2*y + a3*x*y + a4*x*x + a5*y*y} to each output of a Mapping over a
     * regular grid of positions, by least squares.
     *
     * @return the six coefficients of each output in turn, and an array of the RMS residual; or null
     *     if any output has no fit
     */
    static double[][] quadApprox(Mapping map, double[] lbnd, double[] ubnd, int nx, int ny) {
        int nin = map.getNin();
        int nout = map.getNout();
        if (nin != 2) {
            throw Ast.err(
                    AstException.AST__BADNI,
                    "astQuadApprox(" + map.astClass() + "): Input Mapping has " + nin + " "
                            + (nin == 1 ? "input" : "inputs") + " - it must have 2 inputs.");
        }
        map.checkDim("astQuadApprox", "lbnd", lbnd.length, 2);
        map.checkDim("astQuadApprox", "ubnd", ubnd.length, 2);

        // The points on each axis are at least 3.
        int mx = Math.max(nx, 3);
        int my = Math.max(ny, 3);
        long npoint = (long) mx * my;
        // A Java array holds at most Integer.MAX_VALUE elements. C's product is an int, which overflows.
        if (npoint > Integer.MAX_VALUE) {
            throw Ast.err(
                    AstException.AST__EXSPIX,
                    "astQuadApprox(" + map.astClass() + "): Supplied grid contains too many points ("
                            + CFormat.format("%g", (double) npoint) + ").");
        }
        int np = (int) npoint;
        double dx = (ubnd[0] - lbnd[0]) / (mx - 1);
        double dy = (ubnd[1] - lbnd[1]) / (my - 1);
        double[][] in = new double[2][np];
        int k = 0;
        for (int iy = 0; iy < my; iy++) {
            double x = lbnd[0];
            double y = lbnd[1] + iy * dy;
            for (int ix = 0; ix < mx; ix++) {
                in[0][k] = x;
                in[1][k] = y;
                k++;
                x += dx;
            }
        }
        double[][] out = map.transform(in, np, true);

        // The fit is made to offsets from the centre of the box in units of its half-widths, so that
        // the sums have similar sizes whatever the size of the box and its distance from the origin.
        double xcen = 0.5 * (lbnd[0] + ubnd[0]);
        double ycen = 0.5 * (lbnd[1] + ubnd[1]);
        double xhalf = halfWidth(lbnd[0], ubnd[0]);
        double yhalf = halfWidth(lbnd[1], ubnd[1]);
        for (int i = 0; i < np; i++) {
            in[0][i] = (in[0][i] - xcen) / xhalf;
            in[1][i] = (in[1][i] - ycen) / yhalf;
        }

        double[] fit = new double[6 * nout];
        Sums total = new Sums();
        for (int iout = 0; iout < nout; iout++) {
            double[] c = fitOutput(in[0], in[1], out[iout], np, total);
            if (c == null) {
                return null;
            }
            expand(c, xcen, ycen, xhalf, yhalf);
            for (int i = 0; i < 6; i++) {
                // An infinite value of the Mapping can give a NaN, which C returns.
                fit[6 * iout + i] = Double.isNaN(c[i]) ? AstObject.AST__BAD : c[i];
            }
        }
        if (total.n == 0) {
            return null;
        }
        double rms = total.residual > 0.0 ? Math.sqrt(total.residual / total.n) : 0.0;
        return new double[][] {fit, {rms}};
    }

    private static double halfWidth(double lbnd, double ubnd) {
        double half = 0.5 * (ubnd - lbnd);
        return half == 0.0 ? 1.0 : half;
    }

    /** The number of values fitted and the sum of the squares of their residuals, over every output. */
    private static final class Sums {
        long n;
        double residual;
    }

    /**
     * The coefficients that fit one output, by solving the six normal equations, or null if they
     * have no solution.
     *
     * @param total takes the number of good values, and their squared residuals
     */
    private static double[] fitOutput(double[] px, double[] py, double[] pz, int np, Sums total) {
        int n = 0;
        double sx = 0.0;
        double sy = 0.0;
        double sxy = 0.0;
        double sx2 = 0.0;
        double sy2 = 0.0;
        double sx2y = 0.0;
        double sx3 = 0.0;
        double sxy2 = 0.0;
        double sy3 = 0.0;
        double sx2y2 = 0.0;
        double sx3y = 0.0;
        double sxy3 = 0.0;
        double sx4 = 0.0;
        double sy4 = 0.0;
        double sz = 0.0;
        double sz2 = 0.0;
        double szx = 0.0;
        double szy = 0.0;
        double szxy = 0.0;
        double szx2 = 0.0;
        double szy2 = 0.0;
        for (int i = 0; i < np; i++) {
            double z = pz[i];
            if (Mapping.isBad(z)) {
                continue;
            }
            double x = px[i];
            double y = py[i];
            double xx = x * x;
            double yy = y * y;
            double xy = x * y;
            n++;
            sx += x;
            sy += y;
            sxy += xy;
            sx2 += xx;
            sy2 += yy;
            sx2y += xx * y;
            sx3 += xx * x;
            sxy2 += x * yy;
            sy3 += yy * y;
            sx2y2 += xx * yy;
            sx3y += xx * xy;
            sxy3 += xy * yy;
            sx4 += xx * xx;
            sy4 += yy * yy;
            sz += z;
            sz2 += z * z;
            szx += z * x;
            szy += z * y;
            szxy += z * xy;
            szx2 += z * xx;
            szy2 += z * yy;
        }
        double[] mat = {
            n, sx, sy, sxy, sx2, sy2,
            sx, sx2, sxy, sx2y, sx3, sxy2,
            sy, sxy, sy2, sxy2, sx2y, sy3,
            sxy, sx2y, sxy2, sx2y2, sx3y, sxy3,
            sx2, sx3, sx2y, sx3y, sx4, sx2y2,
            sy2, sxy2, sy3, sxy3, sx2y2, sy4
        };
        double[] c = {sz, szx, szy, szxy, szx2, szy2};
        if (MtrSolve.mtrSolve(6, mat, c) == AstObject.AST__BAD) {
            return null;
        }
        total.n += n;
        total.residual += c[0] * c[0] * n
                + 2 * c[0] * c[1] * sx
                + 2 * c[0] * c[2] * sy
                + 2 * (c[0] * c[3] + c[1] * c[2]) * sxy
                + (2 * c[0] * c[4] + c[1] * c[1]) * sx2
                + (2 * c[0] * c[5] + c[2] * c[2]) * sy2
                + 2 * c[1] * c[4] * sx3
                + 2 * (c[1] * c[3] + c[2] * c[4]) * sx2y
                + 2 * (c[1] * c[5] + c[2] * c[3]) * sxy2
                + 2 * c[2] * c[5] * sy3
                + c[4] * c[4] * sx4
                + 2 * c[3] * c[4] * sx3y
                + (2 * c[4] * c[5] + c[3] * c[3]) * sx2y2
                + 2 * c[3] * c[5] * sxy3
                + c[5] * c[5] * sy4
                + sz2
                - 2 * (c[0] * sz + c[1] * szx + c[2] * szy + c[3] * szxy + c[4] * szx2 + c[5] * szy2);
        return c;
    }

    /** Turns the coefficients of scaled offsets from the centre into those of the input values. */
    private static void expand(double[] c, double xcen, double ycen, double xhalf, double yhalf) {
        c[1] /= xhalf;
        c[2] /= yhalf;
        c[3] /= xhalf * yhalf;
        c[4] /= xhalf * xhalf;
        c[5] /= yhalf * yhalf;
        c[0] += -c[1] * xcen - c[2] * ycen + c[3] * xcen * ycen + c[4] * xcen * xcen + c[5] * ycen * ycen;
        c[1] -= c[3] * ycen + 2 * c[4] * xcen;
        c[2] -= c[3] * xcen + 2 * c[5] * ycen;
    }
}
