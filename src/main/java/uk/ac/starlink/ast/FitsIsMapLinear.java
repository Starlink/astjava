package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * C's {@code IsMapLinear} (fitschan.c): whether an output of a Mapping is a linear function of its
 * inputs over a box.
 *
 * <p>Ported from Rust {@code fitschan/fset_to_store/is_map_linear.rs}, following fitschan.c, with C's {@code
 * IsFwdLinear}.
 */
final class FitsIsMapLinear {

    private static final double AST__BAD = AstObject.AST__BAD;

    /** The number of positions fitted, C's {@code NP}. */
    private static final int NP = 20;

    /** The number of positions on each line {@link #isFwdLinear} tests, C's {@code NP} in {@code IsFwdLinear}. */
    private static final int NPFWD = 21;

    private FitsIsMapLinear() {}

    /**
     * Whether output {@code coordOut} of {@code smap} is linear in its inputs over the box from
     * {@code lbndIn} to {@code ubndIn}: {@code NP} positions evenly spread over the range of the
     * output (from C's {@code MapBox}), the other outputs held at their values where it is lowest,
     * are transformed back to the inputs, and a straight line fitted to each input that varies
     * must reproduce it to within 1e-7 of its range. The fit is made to values offset by the first
     * of each. When a single input feeds the output, the Mapping split off for it is used.
     *
     * <p>That can only show that the output is linear if the forward transformation can produce those
     * positions. This is not so if the Mapping has more outputs than inputs, or has an input that has no
     * effect on the outputs (such as a pixel axis that spans a single pixel). So an output that fails that
     * test is still considered to be linear if the forward transformation shows that it is a linear function of
     * all the inputs ({@link #isFwdLinear}). An output that does not depend on any of the inputs is not
     * considered to be linear.
     *
     * @param smap the Mapping, which is inverted and inverted back to split it, as C does
     * @param coordOut the output to test, zero-based
     * @param err the rounding error in the value of the output, which is linear if it departs from a linear
     *     function by no more than can be explained by this error; if zero, an output that varies by less than
     *     about 1.0E-9 of its value may not appear to be linear
     * @param coordIn null, or an array whose first element receives the zero-based index of the
     *     input that alone feeds the output, or -1 if there is none
     */
    static boolean isMapLinear(
            Mapping smap, double[] lbndIn, double[] ubndIn, int coordOut, double err, int[] coordIn) {
        if (coordIn != null) {
            coordIn[0] = -1;
        }

        // Split off the output, inverting the Mapping so that other outputs whose inverse is not
        // defined do not stop the split.
        MapSplit split;
        smap.invert();
        try {
            split = smap.mapSplit(new int[] {coordOut});
        } finally {
            smap.invert();
        }
        Mapping map;
        double[] lbnd = lbndIn;
        double[] ubnd = ubndIn;
        int cout = coordOut;
        if (split != null && split.map.getNout() == 1) {
            int ins0 = split.outputs[0];
            if (coordIn != null) {
                coordIn[0] = ins0;
            }
            map = split.map;
            map.invert();
            lbnd = Arrays.copyOfRange(lbndIn, ins0, lbndIn.length);
            ubnd = Arrays.copyOfRange(ubndIn, ins0, ubndIn.length);
            cout = 0;
        } else {
            map = smap;
        }

        // If the Mapping has more outputs than inputs, the forward transformation produces positions that are
        // confined to a surface in the output space. Varying one output while holding the others fixed leaves that
        // surface, so there is no point in using the inverse transformation.
        boolean ret = false;
        if (map.getTranForward() && map.getTranInverse() && map.getNin() >= map.getNout()) {
            int nin = map.getNin();
            int nout = map.getNout();
            double[] xl = new double[nin];

            // The bounds of the output, and the input position of its lowest value. A box that
            // cannot be found leaves the Mapping non-linear, C clearing the error.
            boolean boxok;
            double lbndOut = 0.0;
            double ubndOut = 0.0;
            try {
                double[] bounds = MapBox.mapBox(map, lbnd, ubnd, true, cout, xl, null);
                lbndOut = bounds[0];
                ubndOut = bounds[1];
                boxok = true;

                // Bounds that are equal, or so close together that rounding errors in the values would be
                // significant, cannot be used, so make new ones. The difference is compared with the values
                // themselves, since they may be very small (for instance, an X-ray energy in joules).
                double m = 0.5 * (lbndOut + ubndOut);
                if (ubndOut - lbndOut <= 1.0e-8 * Math.abs(m)) {
                    if (m != 0.0) {
                        lbndOut = 0.9 * m;
                        ubndOut = 1.1 * m;
                    } else {
                        lbndOut = -1.0;
                        ubndOut = 1.0;
                    }
                }
            } catch (AstException e) {
                boxok = false;
            }

            if (boxok) {
                double[][] ptr1 = new double[nin][NP];
                for (int i = 0; i < nin; i++) {
                    Arrays.fill(ptr1[i], AST__BAD);
                    ptr1[i][0] = xl[i];
                }
                double[][] ptr2 = map.transform(ptr1, NP, true);

                // NP positions spread along the output from its lowest value, the other outputs
                // held at their values there.
                double delta = (ubndOut - lbndOut) / (NP - 1);
                for (int i = 0; i < nout; i++) {
                    double[] p = ptr2[i];
                    if (i == cout) {
                        for (int j = 0; j < NP; j++) {
                            p[j] = lbndOut + j * delta;
                        }
                    } else {
                        double p0 = p[0];
                        Arrays.fill(p, p0);
                    }
                }
                ptr1 = map.transform(ptr2, NP, false);

                ret = true;
                int nvary = 0;
                double[] s = ptr2[cout];
                double soff = s[0];
                for (int i = 0; i < nin; i++) {
                    double[] p = ptr1[i];
                    double poff = p[0];
                    double sp = 0.0;
                    double ss = 0.0;
                    double sps = 0.0;
                    double sn = 0.0;
                    double ss2 = 0.0;
                    double inLbnd = Double.MAX_VALUE;
                    double inUbnd = -Double.MAX_VALUE;
                    for (int j = 0; j < NP; j++) {
                        double sv = s[j];
                        double pv = p[j];
                        if (pv != AST__BAD && sv != AST__BAD) {
                            if (pv < inLbnd) {
                                inLbnd = pv;
                            }
                            if (pv > inUbnd) {
                                inUbnd = pv;
                            }
                            sv -= soff;
                            pv -= poff;
                            sp += pv;
                            ss += sv;
                            sps += pv * sv;
                            sn += 1.0;
                            ss2 += sv * sv;
                        } else {
                            sn = 0.0;
                            break;
                        }
                    }

                    // Inputs independent of the output are ignored.
                    if (!MappingHelpers.astEqualRel(inLbnd, inUbnd)) {
                        nvary++;
                        double d = ss * ss - sn * ss2;
                        if (sn > 0.0 && d != 0.0) {
                            double m = (sp * ss - sps * sn) / d;
                            double c = (sps * ss - sp * ss2) / d;
                            for (int j = 0; j < NP; j++) {
                                p[j] -= poff + m * (s[j] - soff) + c;
                            }

                            // A second fit, to the residuals, which the first sometimes leaves
                            // with a gradient.
                            sp = 0.0;
                            sps = 0.0;
                            for (int j = 0; j < NP; j++) {
                                double pv = p[j];
                                sp += pv;
                                sps += pv * (s[j] - soff);
                            }
                            m = (sp * ss - sps * sn) / d;
                            c = (sps * ss - sp * ss2) / d;
                            for (int j = 0; j < NP; j++) {
                                p[j] -= m * (s[j] - soff) + c;
                            }

                            double tol = 1.0e-7 * (inUbnd - inLbnd);
                            for (int j = 0; j < NP; j++) {
                                if (Math.abs(p[j]) > tol) {
                                    ret = false;
                                    break;
                                }
                            }
                        } else {
                            ret = false;
                        }
                    }
                    if (!ret) {
                        break;
                    }
                }

                // If no input varied, nothing has been learnt about the output. This can happen if the output is
                // constant, or if the inverse transformation is not usable (for instance, because the output is
                // the wavelength in air of an X-ray, which is not defined).
                if (nvary == 0) {
                    ret = false;
                }
            }
        }
        return ret || isFwdLinear(map, lbnd, ubnd, cout, err);
    }

    /**
     * Whether output {@code coordOut} of {@code map} is a linear function of its inputs, using only the forward
     * transformation (C's {@code IsFwdLinear}). The output is evaluated at points spread evenly along a set of
     * lines that pass through the centre of the input box and extend to its edges. One line is parallel to each
     * input axis, and the output values at the ends of these define the linear function. The other lines are the
     * two diagonals of each pair of input axes, so that a dependence on the product of two inputs is detected.
     * The difference between the output and the linear function must be less than some small fraction of the
     * total range of the output at every point, or be so small that it can be caused by rounding errors. An
     * output that has the same value at every point is not considered to be linear.
     */
    private static boolean isFwdLinear(Mapping map, double[] lbndIn, double[] ubndIn, int coordOut, double err) {
        if (!map.getTranForward()) {
            return false;
        }

        // Line (i,i) is parallel to axis i. On lines (i,j) and (j,i) both axes vary, in the same direction on one
        // line and in opposite directions on the other.
        int nin = map.getNin();
        int np = NPFWD * nin * nin;
        double[][] ptr1 = new double[nin][np];
        for (int ip = 0; ip < np; ip++) {
            int i = ip / (NPFWD * nin);
            int j = ip / NPFWD % nin;
            double frac = lineFraction(ip);
            for (int iax = 0; iax < nin; iax++) {
                int step = iax == i ? 1 : iax == j ? diagonalStep(i, j) : 0;
                ptr1[iax][ip] = 0.5 * (ubndIn[iax] + lbndIn[iax]) + 0.5 * step * frac * (ubndIn[iax] - lbndIn[iax]);
            }
        }

        // A linear function should never produce bad values.
        double[] p = map.transform(ptr1, np, true)[coordOut];
        double lo = p[0];
        double hi = p[0];
        for (double v : p) {
            if (v == AST__BAD || Double.isNaN(v) || Double.isInfinite(v)) {
                return false;
            }
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        if (hi == lo) {
            return false;
        }

        // The value at the centre of the box, and half of the change in value along the line that is parallel to
        // each axis.
        double v0 = p[NPFWD / 2];
        double[] grad = new double[nin];
        for (int i = 0; i < nin; i++) {
            int k = i * (nin + 1) * NPFWD;
            grad[i] = 0.5 * (p[k + NPFWD - 1] - p[k]);
        }

        // The difference depends on the output value at the point itself, at the centre, and at the ends of up to
        // two lines (with half weight). So it may be up to four times the rounding error in a single value.
        double tol = Math.max(1.0e-7 * (hi - lo), 4.0 * err);
        for (int ip = 0; ip < np; ip++) {
            int i = ip / (NPFWD * nin);
            int j = ip / NPFWD % nin;
            int step = j == i ? 0 : diagonalStep(i, j);
            if (Math.abs(p[ip] - v0 - lineFraction(ip) * (grad[i] + step * grad[j])) > tol) {
                return false;
            }
        }
        return true;
    }

    /** How far along its line point {@code ip} is, from -1 at one end to +1 at the other. */
    private static double lineFraction(int ip) {
        return 2.0 * (ip % NPFWD) / (NPFWD - 1) - 1.0;
    }

    /** The direction in which axis {@code j} varies on line {@code (i,j)}. */
    private static int diagonalStep(int i, int j) {
        return j > i ? 1 : -1;
    }
}
