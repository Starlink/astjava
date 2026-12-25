package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * C's {@code AddColumns} (fitschan.c): the columns of a CD matrix that belong to the pixel axes an array does
 * not have, chosen so that the matrix is square and can be inverted.
 */
final class FitsAddColumns {

    /** The weight for a world axis associated with a missing grid axis, C's {@code LOWWT}. */
    private static final double LOWWT = 0.01;

    private FitsAddColumns() {}

    /**
     * Adds columns to a CD matrix so that it is square and can be inverted. Each column of a CD matrix holds the
     * changes in the intermediate world coordinates caused by moving one pixel along a grid axis. This is given
     * the columns for the grid axes of an array, and invents a column for each grid axis that is missing. An
     * array has missing grid axes if it has fewer grid axes than there are world axes. A grid axis that spans a
     * single pixel, and that has no effect on the world coordinates, can also be treated as missing. Each new
     * column changes only one world axis, so the values of all other world axes can be found by a reader that
     * ignores the missing grid axis.
     *
     * <p>The world axes that are changed by the new columns are the ones that {@code wperm} associates with the
     * missing grid axes, unless this would result in a matrix that is close to being singular, or one in which
     * the position on a supplied grid axis has to be found from a world axis that hardly changes along it. This
     * is decided by using Gaussian elimination with complete pivoting to choose the world axes (one for each
     * supplied column) that are enough to determine the position on the supplied grid axes. The remaining world
     * axes are changed by the new columns.
     *
     * <p>The elements of a column may have different units, so each world axis value is divided by the size of a
     * pixel on the axis before it is compared with others. This is the largest change in the axis value caused by
     * moving one pixel along any of the supplied grid axes. A new column also changes the world axis by this
     * amount. If the world axis value is constant, the change is one for a celestial axis (minus one for
     * longitude). For other axes it is 1, or the absolute world axis value if that is less than 1 but not zero. A
     * larger change could cause the value to be lost to rounding errors when the header is used (consider the
     * energy of a photon in joules). For the same reason, the change is always at least 100 times the rounding
     * error in the world axis value (consider the frequency of an X-ray in hertz).
     *
     * <p>Celestial longitude and latitude can be compared directly, so the pair is described using axes that are
     * parallel and perpendicular to the direction on the sky that corresponds to one of the supplied grid axes
     * (the one along which a pixel is largest). So if only one of the two is changed by a new column (as is the
     * case for the spectrum of a long slit), the missing grid axis is perpendicular to the supplied one on the
     * sky, and has the same pixel size.
     *
     * @param nout the number of world axes, which is the number of elements in each column
     * @param nin the number of grid axes in the array, no more than {@code nout}
     * @param in at least {@code nin} columns, each null if the grid axis is to be treated as missing
     * @param lonax the index of the celestial longitude axis within each column, or -1
     * @param latax the index of the celestial latitude axis within each column, or -1
     * @param wperm for each world axis, the zero-based index of the grid axis with which it is associated
     * @param value for each world axis, the value at some point in the grid, which is only used for axes that
     *     have a constant value and are not celestial
     * @param rnderr for each world axis, an estimate of the rounding error in its values
     * @return {@code nout} columns, which are copies of those supplied and the ones added; or null if one of the
     *     supplied columns has no effect on the world coordinates, or is a combination of the others, since the
     *     matrix is then singular whatever columns are added (rounding errors may prevent this from being
     *     detected, so the caller should also check that the matrix can be inverted)
     */
    static double[][] addColumns(
            int nout, int nin, double[][] in, int lonax, int latax, int[] wperm, double[] value, double[] rnderr) {
        double[][] ret = new double[nout][];
        double[][] work = new double[nin][];
        int nsup = 0;
        for (int j = 0; j < nin; j++) {
            if (in[j] != null) {
                ret[j] = in[j].clone();
                work[nsup++] = in[j].clone();
            }
        }
        if (nsup >= nout) {
            return ret;
        }
        boolean sky = lonax != -1 && latax != -1;

        // The size of a pixel on each world axis, zero if the world axis value is constant.
        double[] pixsize = new double[nout];
        for (int i = 0; i < nout; i++) {
            for (int j = 0; j < nsup; j++) {
                double val = Math.abs(work[j][i]);
                if (val > pixsize[i]) {
                    pixsize[i] = val;
                }
            }
        }

        // For celestial axes, that is the largest distance on the sky. The sine and cosine of the angle from the
        // longitude axis to that direction are also needed.
        double pcos = 1.0;
        double psin = 0.0;
        if (sky) {
            double big = 0.0;
            for (int j = 0; j < nsup; j++) {
                double xx = work[j][lonax];
                double yy = work[j][latax];
                double val = Math.sqrt(xx * xx + yy * yy);
                if (val > big) {
                    big = val;
                    pcos = xx / val;
                    psin = yy / val;
                }
            }
            pixsize[lonax] = big;
            pixsize[latax] = big;
        }

        // Convert the work copies of the columns into units of pixels, with the longitude and latitude elements
        // holding the distances moved on the sky parallel and perpendicular to the above direction.
        for (int j = 0; j < nsup; j++) {
            for (int i = 0; i < nout; i++) {
                if (pixsize[i] > 0.0) {
                    work[j][i] /= pixsize[i];
                }
            }
            if (sky) {
                double xx = work[j][lonax];
                double yy = work[j][latax];
                work[j][lonax] = xx * pcos + yy * psin;
                work[j][latax] = yy * pcos - xx * psin;
            }
        }

        // World axes that are associated with a missing grid axis should not be used to determine the position on
        // the supplied grid axes unless the others are inadequate, so give them a low weight. If only one of the
        // celestial axes is associated with a supplied grid axis, the parallel direction should be used in
        // preference to the perpendicular direction.
        double[] weight = new double[nout];
        for (int i = 0; i < nout; i++) {
            weight[i] = ret[wperm[i]] != null ? 1.0 : LOWWT;
        }
        if (sky) {
            double val = weight[lonax];
            weight[lonax] = Math.max(val, weight[latax]);
            weight[latax] = Math.min(val, weight[latax]);
        }

        boolean[] found = new boolean[nout];
        if (!eliminate(work, nsup, nout, weight, found)) {
            return null;
        }

        // Whether the longitude axis is associated with a supplied grid axis, and whether neither direction on the
        // sky can be found using the supplied grid axes.
        boolean lonsup = sky && ret[wperm[lonax]] != null;
        boolean nosky = sky && !found[lonax] && !found[latax];

        // The remaining world axes are changed by the new columns. The first pass uses each missing grid axis that
        // is associated with one of these world axes, and the second pass uses the missing grid axes that are left.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < nout; i++) {
                if (found[i]) {
                    continue;
                }
                int j = wperm[i];
                if (pass == 1) {
                    j = 0;
                    while (ret[j] != null) {
                        j++;
                    }
                }
                if (ret[j] != null) {
                    continue;
                }
                found[i] = true;

                // The size of the change to make, which must be much larger than the rounding error in the world
                // axis value.
                boolean celestial = i == lonax || i == latax;
                double val = pixsize[i];
                if (val == 0.0) {
                    val = 1.0;
                    if (!celestial && value[i] != 0.0) {
                        val = Math.min(1.0, Math.abs(value[i]));
                    }
                }
                val = Math.max(val, 100.0 * rnderr[i]);

                double[] col = new double[nout];
                ret[j] = col;
                if (!celestial) {
                    col[i] = val;
                } else if (nosky) {
                    // Longitude and latitude are changed separately. Longitude increases to the left if latitude
                    // increases upwards.
                    col[i] = i == lonax ? -val : val;
                } else if (i == lonax) {
                    // The position on the sky moves in the parallel direction.
                    col[lonax] = val * pcos;
                    col[latax] = val * psin;
                } else {
                    // It moves in the perpendicular direction, with the sign chosen so that the change in the
                    // celestial axis associated with the missing grid axis has the opposite sign to the change in the
                    // other celestial axis along the supplied grid axis.
                    if (!lonsup) {
                        val = -val;
                    }
                    col[lonax] = val * psin;
                    col[latax] = -val * pcos;
                }
            }
        }
        return ret;
    }

    /**
     * Chooses, by Gaussian elimination with complete pivoting, a world axis that can be used to determine the
     * position on each of the {@code nsup} supplied grid axes, flagging it in {@code found}. At each step it is the
     * axis of the largest remaining element, multiplied by the weight of the axis. The columns in {@code work} are
     * changed.
     *
     * @return false if the columns are not independent of each other
     */
    private static boolean eliminate(double[][] work, int nsup, int nout, double[] weight, boolean[] found) {
        Arrays.fill(found, false);
        for (int k = 0; k < nsup; k++) {
            double big = 0.0;
            int jbig = k;
            int ibig = 0;
            for (int j = k; j < nsup; j++) {
                for (int i = 0; i < nout; i++) {
                    double val = weight[i] * Math.abs(work[j][i]);
                    if (!found[i] && val > big) {
                        big = val;
                        jbig = j;
                        ibig = i;
                    }
                }
            }
            if (big == 0.0) {
                return false;
            }

            // Put the column that contains this element next, and use it to remove the dependence of the later
            // columns on this world axis.
            found[ibig] = true;
            double[] col = work[jbig];
            work[jbig] = work[k];
            work[k] = col;
            for (int j = k + 1; j < nsup; j++) {
                double fac = work[j][ibig] / col[ibig];
                for (int i = 0; i < nout; i++) {
                    work[j][i] -= fac * col[i];
                }
            }
        }
        return true;
    }
}
