package uk.ac.starlink.ast;

/**
 * C's {@code SIPInverse} (fitschan.c): a polynomial for the inverse of a SIP distortion.
 *
 * <p>Ported from Rust {@code fitschan/sip_inverse.rs}, following fitschan.c.
 */
final class FitsSipInverse {

    /** The largest acceptable error in pixels. */
    private static final double MAXERR = 0.01;

    /** The number of test positions on each axis. */
    private static final int NTEST = 21;

    private FitsSipInverse() {}

    /**
     * A copy of {@code pmap} whose inverse transformation is a polynomial fitted to the forward transformation
     * over an area.
     *
     * <p>The accuracy of a fit that {@link PolyMap#polyTran} finds is an average over the positions used to make
     * it. The error is checked here at each point of a finer grid that includes the edges and corners, where the
     * error is largest.
     *
     * @param pmap a PolyMap with two inputs and two outputs
     * @param lbnd the lower bounds of the area, in the inputs of {@code pmap}
     * @param ubnd the upper bounds of the area
     * @return the new PolyMap, or null if there is no fit that is good to 0.01 at every test position
     */
    static PolyMap sipInverse(PolyMap pmap, double[] lbnd, double[] ubnd) {
        PolyMap ret = pmap.polyTran(false, 0.0001, MAXERR, 7, lbnd, ubnd);
        if (ret == null) {
            return null;
        }
        int npoint = NTEST * NTEST;
        double[] xin = new double[npoint];
        double[] yin = new double[npoint];
        for (int i = 0; i < npoint; i++) {
            int column = i % NTEST;
            int row = i / NTEST;
            xin[i] = lbnd[0] + column * (ubnd[0] - lbnd[0]) / (NTEST - 1);
            yin[i] = lbnd[1] + row * (ubnd[1] - lbnd[1]) / (NTEST - 1);
        }
        double[][] out = pmap.tran2(npoint, xin, yin, true);
        double[][] back = ret.tran2(npoint, out[0], out[1], false);
        for (int i = 0; i < npoint; i++) {
            double xnew = back[0][i];
            double ynew = back[1][i];
            double error = Math.hypot(xnew - xin[i], ynew - yin[i]);
            if (xnew == AstObject.AST__BAD || ynew == AstObject.AST__BAD || Double.isNaN(error) || error > MAXERR) {
                return null;
            }
        }
        return ret;
    }
}
