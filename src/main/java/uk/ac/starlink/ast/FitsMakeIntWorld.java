package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * C's {@code MakeIntWorld}, {@code CrossOK} and {@code NearestPix} (fitschan.c): the CRPIX, PC, CDELT and WCSAXES
 * values of a FitsChan write, from the Mapping from grid to intermediate world coordinates.
 *
 * <p>Ported from Rust {@code fitschan/fset_to_store/make_int_world.rs}, following fitschan.c.
 */
final class FitsMakeIntWorld {

    private static final double AST__BAD = AstObject.AST__BAD;

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /** The number of positions {@link #crossOK} uses on either side of the root position. */
    private static final int NPO2 = 5;

    /** The number of positions {@link #crossOK} uses on each axis. */
    private static final int NP = 2 * NPO2 + 1;

    /** The number of positions {@link FitsWcsDecompose#fitLine} uses on each axis. */
    private static final int NPLINE = 101;

    /** The gap between the positions of {@link #crossOK} on the first axis of a pair, in units of the fit's gap. */
    private static final double STEP1 = 10.007;

    /** The same for the second axis of a pair. */
    private static final double STEP2 = 10.002;

    private FitsMakeIntWorld() {}

    /**
     * Stores in {@code store} the CRPIX, PC and CDELT values (and WCSAXES, when there are fewer
     * grid than WCS axes) describing {@code cmap}, which must be linear with an optional shift of
     * origin. A Mapping with more outputs than inputs gets degenerate grid axes ({@link
     * FitsAddColumns#addColumns}), which are never used to find a position other than at the axis value
     * of 1.0. An existing grid axis is treated in the same way if it spans a single pixel and has no effect
     * on the world coordinates. The CRVAL values, which the caller stores first, may be changed for the
     * degenerate axes, and one that is very small compared with the pixel size becomes zero. The CRPIX value
     * of a real grid axis is rounded to a millionth of a pixel; that of a degenerate one is not, since the
     * size of a pixel on it is arbitrary. When {@code sipok} is true
     * and {@code fr} holds a celestial longitude axis, any distortion of the celestial axes that
     * {@link FitsSipIntWorld#sipIntWorld} can describe with SIP coefficients is stored as those
     * coefficients, and its CRPIX and CD values are used for the celestial axes.
     *
     * <p>C stores CDELT values even when it fails, from memory it never sets; when the
     * description fails nothing is stored here but the SIP coefficients and CTYPE values, which C
     * stores too.
     *
     * @param cmap the grid to intermediate world coordinate Mapping, with at least as many
     *     outputs as inputs
     * @param fr the final WCS Frame
     * @param wperm for each axis of {@code fr}, the zero-based index of the FITS-WCS axis that
     *     describes it
     * @param s the axis description character: a space for the primary description, else
     *     {@code 'A'} to {@code 'Z'}
     * @param store the store, which must hold as many axes as {@code cmap} has outputs
     * @param dim the grid dimensions, {@code AST__BAD} where unknown, one per input of {@code
     *     cmap}
     * @param fitstol the largest departure from linearity allowed on any axis, as a fraction of a
     *     grid pixel
     * @param sipok whether distortion may be described with SIP coefficients
     * @return whether the values were found
     */
    static boolean makeIntWorld(
            Mapping cmap, Frame fr, int[] wperm, char s, FitsStore store, double[] dim, double fitstol, boolean sipok) {
        int nin = cmap.getNin();
        int nout = cmap.getNout();
        if (nout < nin) {
            return false;
        }
        Mapping map = cmap.simplify();

        // The Mapping outputs of the longitude and latitude axes of any SkyFrame.
        int lonax = -1;
        int latax = -1;
        int[] paxis = new int[1];
        for (int i = 0; i < nout; i++) {
            Frame pfrm = fr.primaryFrame(i + 1, paxis);
            if (pfrm instanceof SkyFrame) {
                if (paxis[0] == 1) {
                    lonax = i;
                } else {
                    latax = i;
                }
            }
        }

        // SIP coefficients for any distortion of the celestial axes, with their CRPIX and CD
        // values; the Mapping without the distortion is used from here on, so that it does not
        // break the linearity test of the other axes.
        boolean havesip = false;
        int[] sipax = new int[2];
        double[] crpixSip = new double[2];
        double[] cdSip = new double[4];
        if (sipok && lonax != -1) {
            Mapping sipmap =
                    FitsSipIntWorld.sipIntWorld(map, fitstol, lonax, latax, s, store, dim, sipax, crpixSip, cdSip);
            if (sipmap != null) {
                map = sipmap;
                havesip = true;
            }
        }

        int nwcs = fr.getNaxes();

        double[] g = new double[nin];
        double[] g0 = new double[nin];
        double[] w0 = new double[nout];
        double[] tol = new double[nout];
        double[][] partmat = new double[nout][];
        boolean[] lin = new boolean[nout];
        double[] wcsval = new double[nout];
        double[] rnderr = new double[nout];
        double[] cdmat = new double[nout * nout];
        double[] cdelt = new double[nout];
        double[][] ptrg = new double[nin][nin + 1];
        double[][] ptrw = new double[nout][nin + 1];

        // A root grid position with good IWC coordinates, those coordinates, and a tolerance on
        // each IWC axis: a fraction fitstol of the largest change caused by moving 1 pixel along
        // any grid axis, or, if that is zero, a very small fraction of the axis value.
        boolean ret = FitsWcsDecompose.findBasisVectors(map, nin, nout, dim, ptrg, ptrw);
        for (int j = 0; j < nin; j++) {
            g0[j] = ptrg[j][0];
        }

        // The number of grid axes that have an effect on the IWC position.
        int nused = 0;
        for (int i = 0; i < nin; i++) {
            for (int j = 0; j < nout; j++) {
                if (ptrw[j][i + 1] != ptrw[j][0]) {
                    nused++;
                    break;
                }
            }
        }

        for (int j = 0; j < nout; j++) {
            w0[j] = ptrw[j][0];
            tol[j] = 0.0;
            for (int i = 0; i < nin; i++) {
                double err = Math.abs(ptrw[j][i + 1] - w0[j]);
                if (err > tol[j]) {
                    tol[j] = err;
                }
            }
            tol[j] *= fitstol;
            if (tol[j] == 0.0) {
                tol[j] = Math.abs(w0[j]) * DBL_EPSILON * 1.0e5;
            }
            if (tol[j] == 0.0) {
                tol[j] = Math.sqrt(Double.MIN_NORMAL);
            }

            // If there are fewer useful grid axes than WCS axes, some WCS axes may have a value that is constant
            // except for rounding errors (for instance, the right ascension along a slit that is aligned with
            // north). Such an axis would not appear to be linear if the tolerance were smaller than those.
            if (nused < nout) {
                double crv = item(store.crval[wperm[j]]);
                if (crv == AST__BAD) {
                    crv = 0.0;
                }
                wcsval[j] = crv + w0[j];
                rnderr[j] = FitsAxisError.axisError(fr, j, store.cunit[wperm[j]], crv, w0[j]);
                tol[j] = Math.max(tol[j], rnderr[j]);
            }
        }

        // The CD matrix: column i is the IWC vector of a unit vector along grid axis i.
        Arrays.fill(cdmat, AST__BAD);
        for (int i = 0; i < nin && ret; i++) {
            Arrays.fill(g, 0.0);
            g[i] = 1.0;
            partmat[i] = FitsWcsDecompose.fitLine(map, g, g0, w0, dim[i], tol);
            if (partmat[i] == null) {
                ret = false;
            }
        }

        // The fits only show that the Mapping is linear along each grid axis. The effect of moving along one axis
        // must also not depend on the position on any other.
        ret = ret && crossOK(map, g0, dim, tol);

        // The CD values SIPIntWorld found replace those of the celestial axes, once every column
        // has been found.
        if (ret && havesip) {
            partmat[sipax[0]][lonax] = cdSip[0];
            partmat[sipax[1]][lonax] = cdSip[1];
            partmat[sipax[0]][latax] = cdSip[2];
            partmat[sipax[1]][latax] = cdSip[3];
        }

        if (!ret) {
            return false;
        }

        // A WCS axis whose value changes over the whole grid by no more than its rounding error is taken to be
        // constant. A grid axis of unknown length is assumed to have 100 pixels.
        for (int j = 0; j < nout; j++) {
            double err = 0.0;
            for (int i = 0; i < nin; i++) {
                err += (dim[i] != AST__BAD ? dim[i] : 100.0) * Math.abs(partmat[i][j]);
            }
            if (err <= rnderr[j]) {
                for (int i = 0; i < nin; i++) {
                    partmat[i][j] = 0.0;
                }
            }
        }

        // A grid axis that spans a single pixel, and has no effect on the WCS position, is no different to an axis
        // that is missing.
        for (int i = 0; i < nin; i++) {
            if (dim[i] == 1.0 && isZero(partmat[i])) {
                partmat[i] = null;
            }
        }

        // Columns for the missing grid axes.
        double[][] fullmat = FitsAddColumns.addColumns(nout, nin, partmat, lonax, latax, wperm, wcsval, rnderr);
        if (fullmat == null) {
            return false;
        }

        // Whether the Mapping from IWC to world coordinates is linear on each axis, as it is taken to be for a
        // plain Frame.
        for (int i = 0; i < nout; i++) {
            lin[i] = "Frame".equals(fr.primaryFrame(i + 1, paxis).astClass());
        }

        // CRPIX: w0 = fullmat * (g0 - crpix), solved for y = g0 - crpix, with g0 zero on the
        // degenerate axes. There are no CRPIX values if the matrix is singular.
        double[] mat = new double[nout * nout];
        double[] y = w0.clone();
        int m = 0;
        for (int i = 0; i < nout; i++) {
            for (int j = 0; j < nout; j++) {
                mat[m++] = fullmat[j][i];
            }
        }
        if (MtrSolve.mtrSolve(nout, mat, y) == AST__BAD) {
            return false;
        }

        for (int j = 0; j < nout; j++) {
            double[] colvec = fullmat[j];

            // A degenerate axis is at grid value 1, where w0 has it at 0.
            double crp;
            if (partmat[j] != null) {
                crp = g0[j] - y[j];
                if (havesip) {
                    if (j == sipax[0]) {
                        crp = crpixSip[0];
                    } else if (j == sipax[1]) {
                        crp = crpixSip[1];
                    }
                }
                crp = Math.floor(crp * 1.0e6 + 0.5) * 1.0e-6;
            } else {
                crp = 1.0 - y[j];
            }

            for (int i = 0; i < nout; i++) {
                cdmat[wperm[i] * nout + j] = colvec[i];
            }
            store.crpix[j] = crp;
        }

        // A degenerate axis that alone feeds a linear world axis, and feeds no other, has its
        // reference point moved to grid value 1.
        for (int i = 0; i < nout; i++) {
            if (lin[i]) {
                int jax = -1;
                for (int j = 0; j < nout; j++) {
                    if (fullmat[j][i] != 0.0) {
                        if (jax == -1) {
                            jax = j;
                        } else {
                            jax = -1;
                            break;
                        }
                    }
                }
                if (jax != -1 && partmat[jax] == null) {
                    for (int ii = 0; ii < nout; ii++) {
                        if (ii != i && fullmat[jax][ii] != 0.0) {
                            jax = -1;
                            break;
                        }
                    }
                    if (jax != -1) {
                        double crv = item(store.crval[wperm[i]]);
                        double cd = cdmat[wperm[i] * nout + jax];
                        double crp = item(store.crpix[jax]);
                        if (crv != AST__BAD && crp != AST__BAD && cd != AST__BAD) {
                            store.crpix[jax] = 1.0;
                            store.crval[wperm[i]] = cd * (1.0 - crp) + crv;
                        }
                    }
                }
            }
        }

        // CRVAL values very small compared with the pixel size become zero. The degenerate axes are not included when
        // finding the pixel size, since the size of a pixel on such an axis is arbitrary.
        for (int i = 0; i < nout; i++) {
            double crv = item(store.crval[wperm[i]]);
            if (crv != AST__BAD) {
                double cd = 0.0;
                for (int j = 0; j < nin; j++) {
                    if (partmat[j] != null) {
                        cd += partmat[j][i] * partmat[j][i];
                    }
                }
                if (Math.abs(crv) < Math.sqrt(DBL_EPSILON * cd)) {
                    store.crval[wperm[i]] = 0.0;
                }
            }
        }

        if (nin < nwcs) {
            store.wcsaxes = nwcs;
        }

        // PC and CDELT from the CD matrix, which can be made only if every element of the CD
        // matrix was found; a unit diagonal and zero off-diagonal PC element is not stored.
        if (!FitsWcsDecompose.splitMat(nout, cdmat, cdelt)) {
            return false;
        }
        int c = 0;
        for (int i = 0; i < nout; i++) {
            for (int j = 0; j < nout; j++) {
                double val = cdmat[c++];
                if (i == j) {
                    if (MappingHelpers.astEqual(val, 1.0)) {
                        val = AST__BAD;
                    }
                } else {
                    if (MappingHelpers.astEqual(val, 0.0)) {
                        val = AST__BAD;
                    }
                }
                if (val != AST__BAD) {
                    store.pc[i][j] = val;
                }
            }
            store.cdelt[i] = cdelt[i];
        }
        return true;
    }

    /** Whether every element is exactly zero. */
    private static boolean isZero(double[] column) {
        for (double v : column) {
            if (v != 0.0) {
                return false;
            }
        }
        return true;
    }

    /**
     * C's {@code CrossOK}: whether the effect of each grid axis is independent of the others. {@link
     * FitsWcsDecompose#fitLine} checks that a Mapping is linear along the lines that pass through a grid position
     * and are parallel to each of the grid axes. That is not enough to show that the Mapping is linear: {@code x +
     * y + c*x*y} is linear along every such line, but the change caused by moving one pixel along x depends on y.
     * The wavelength in an image of a slit has this form if the slit is tilted.
     *
     * <p>For every pair of grid axes, the outputs are found on a grid of positions in the plane containing the two
     * axes, and each is compared with the value found by adding together the changes caused by moving along each
     * axis separately. Those changes are found from single lines of positions, so a rounding error in one of these
     * values affects a whole row or column of differences. The mean difference in each row and column is therefore
     * removed, which has no effect on a term such as {@code c*x*y}. Positions at which the Mapping is undefined are
     * ignored.
     *
     * @param g0 the grid position at which the lines that were fitted cross
     * @param dim the length of each grid axis in pixels, {@code AST__BAD} where unknown
     * @param tol the largest acceptable RMS difference on each output axis
     */
    private static boolean crossOK(Mapping map, double[] g0, double[] dim, double[] tol) {
        int nin = map.getNin();
        int nout = map.getNout();
        double[][] ptr1 = new double[nin][NP * NP];
        for (int i1 = 0; i1 < nin - 1; i1++) {
            for (int i2 = i1 + 1; i2 < nin; i2++) {
                // Only axes that both have more than one pixel are checked.
                if (dim[i1] == 1.0 || dim[i2] == 1.0) {
                    continue;
                }

                // A position for about every tenth one that the fits use on each axis, covering the length of
                // the axis, or 100 pixels if it is not known. None should be on an edge of the sky, since the
                // same celestial position is then also on another edge, and a rounding error could move it there.
                // The edges of a map of the whole sky are often at a native longitude of exactly -180 and +180
                // degrees, so the positions do not quite reach the ends of the axis. A map can also have edges
                // inside it, at an angle to the axes, such as those of the polar facets in the HPX projection.
                // These often pass through the centres of many pixels, or along a diagonal of the array. So each
                // gap is very slightly more than ten times that of the fits, by a different amount on each axis,
                // and is not a whole number of pixels. A position is then unlikely to be on such an edge,
                // although it can be for an unusual fraction in the reference pixel.
                //
                // The amounts a1 and a2 added to 10 in STEP1 and STEP2 cannot be chosen freely. Consider the
                // position that is n1 gaps from g0 on axis i1 and n2 gaps on axis i2, where neither exceeds NPO2,
                // and an edge with a slope s of 1, 2 or 1/2. Unless n1 and n2 are both zero, n1*a1 + s*n2*a2 and
                // n1*a1 - s*n2*a2 must not be a multiple of a half, or zero. For instance, 0.004 and 0.002 are
                // not suitable, since n1 = 1 and n2 = 2 give zero if s is 1. The amounts must also be small, so
                // that the outermost positions stay on the map: undefined positions are ignored, so with 0.07 and
                // 0.02 a map that is distorted near its edge can be accepted.
                double gap1 = STEP1 * (dim[i1] != AST__BAD ? dim[i1] / NPLINE : 1.0);
                double gap2 = STEP2 * (dim[i2] != AST__BAD ? dim[i2] / NPLINE : 1.0);
                for (int k = 0; k < NP * NP; k++) {
                    for (int i = 0; i < nin; i++) {
                        ptr1[i][k] = g0[i];
                    }
                    ptr1[i1][k] += gap1 * (k / NP - NPO2);
                    ptr1[i2][k] += gap2 * (k % NP - NPO2);
                }
                double[][] ptr2 = map.transform(ptr1, NP * NP, true);
                for (int i = 0; i < nout; i++) {
                    if (!isPlane(ptr2[i], tol[i])) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Whether the values {@code w} on a grid of {@code NP} by {@code NP} positions are, to an RMS difference of
     * {@code tol}, the sum of a function of the row and a function of the column.
     */
    private static boolean isPlane(double[] w, double tol) {
        double w0 = w[NPO2 * NP + NPO2];

        // The change caused by moving from the centre to each position, less the changes caused by moving the same
        // distance along each axis alone.
        double[] diff = new double[NP * NP];
        for (int k = 0; k < NP * NP; k++) {
            double row = w[k / NP * NP + NPO2];
            double col = w[NPO2 * NP + k % NP];
            if (w[k] != AST__BAD && w0 != AST__BAD && row != AST__BAD && col != AST__BAD) {
                diff[k] = (w[k] - row) - (col - w0);
            } else {
                diff[k] = AST__BAD;
            }
        }

        // Remove the mean of each row (the first pass) and each column (the second).
        for (int step = 1; step <= NP; step += NP - 1) {
            for (int k1 = 0; k1 < NP; k1++) {
                removeMean(diff, step == 1 ? k1 * NP : k1, step);
            }
        }

        double sum = 0.0;
        int ngood = 0;
        for (double d : diff) {
            if (d != AST__BAD) {
                sum += d * d;
                ngood++;
            }
        }
        return !isOver(sum, ngood * tol * tol);
    }

    /** Whether {@code sum} is larger than {@code limit}; false, as in C, if either is not a number. */
    private static boolean isOver(double sum, double limit) {
        return sum > limit;
    }

    /** Subtracts from the good values of a row or column of {@code diff} their mean. */
    private static void removeMean(double[] diff, int start, int step) {
        double sum = 0.0;
        int ngood = 0;
        for (int k = 0; k < NP; k++) {
            if (diff[start + k * step] != AST__BAD) {
                sum += diff[start + k * step];
                ngood++;
            }
        }
        for (int k = 0; k < NP; k++) {
            if (diff[start + k * step] != AST__BAD) {
                diff[start + k * step] -= sum / ngood;
            }
        }
    }

    /**
     * C's {@code IsASkyFrame} macro in fitschan.c: a SkyFrame whose Domain is {@code SKY}.
     */
    static boolean isASkyFrame(Frame frame) {
        return frame instanceof SkyFrame && "SKY".equals(frame.rawDomain());
    }

    /** A store value as C's {@code GetItem} gives it: {@code AST__BAD} when it is not set. */
    private static double item(Double v) {
        return v == null ? AST__BAD : v;
    }

    /**
     * C's {@code NearestPix}: the value of output {@code axis} of {@code map} at the grid position
     * nearest to where it is {@code val}. The value is transformed back with the other outputs
     * bad, each good grid value rounded to the nearest integer, and the result transformed
     * forward. A Mapping with no inverse is first split, the output split off it being used if
     * the split succeeds.
     *
     * @param map the Mapping, which is inverted and inverted back to split it, as C does
     * @param axis the zero-based output index
     * @return the value at the nearest grid position, or {@code val} if it is bad, the Mapping
     *     has no inverse, or the value found is bad
     */
    static double nearestPix(Mapping map, double val, int axis) {
        double result = val;
        if (result == AST__BAD) {
            return result;
        }
        Mapping tmap;
        int tax = axis;
        if (!map.getTranInverse()) {
            MapSplit split;
            map.invert();
            try {
                split = map.mapSplit(new int[] {axis});
            } finally {
                map.invert();
            }
            if (split != null) {
                tmap = split.map;
                tmap.invert();
                tax = 0;
            } else {
                tmap = map;
            }
        } else {
            tmap = map;
        }

        if (tmap.getTranInverse()) {
            int nin = tmap.getNin();
            int nout = tmap.getNout();
            double[][] ptr2 = new double[nout][1];
            for (int i = 0; i < nout; i++) {
                ptr2[i][0] = AST__BAD;
            }
            ptr2[tax][0] = val;
            double[][] ptr1 = tmap.transform(ptr2, 1, false);
            for (int i = 0; i < nin; i++) {
                if (ptr1[i][0] != AST__BAD) {
                    ptr1[i][0] = CMath.roundHalfAway(ptr1[i][0]);
                }
            }
            ptr2 = tmap.transform(ptr1, 1, true);
            if (ptr2[tax][0] != AST__BAD) {
                result = ptr2[tax][0];
            }
        }
        return result;
    }
}
