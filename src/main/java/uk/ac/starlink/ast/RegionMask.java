package uk.ac.starlink.ast;

import java.math.BigInteger;

/**
 * Masking a grid of data with a Region: region.c {@code Mask<X>}, which a Region's {@link
 * Region#maskData} uses unless its class has its own, and the checks every class's {@code
 * Mask<X>} makes of its arguments.
 *
 * <p>The array and bound checks are those of {@link Resample}: a bound array with fewer values
 * than {@code ndim}, or a data array with fewer elements than the grid has pixels, is {@code
 * AST__DIMIN}, which C cannot check, and a longer one is accepted with its leading elements used.
 *
 * <p>Ported from C {@code region.c} and {@code pointlist.c} ({@code Mask<X>}), with Rust {@code
 * regions/masking.rs}.
 */
final class RegionMask {

    private RegionMask() {}

    /** The prefix of the messages of {@code method}, such as {@code astMaskD}, on {@code reg}. */
    static String prefix(Region reg, String method) {
        return method + "(" + reg.astClass() + "): ";
    }

    /**
     * The Region in grid coordinates, after the checks of {@code Mask<X>}: {@code reg} itself when
     * {@code map} is null, and otherwise {@code reg} mapped by it into a Frame with Domain GRID
     * (the protected {@code astMapRegion}).
     *
     * @throws AstException with status {@code AST__NGDIN} if {@code map} does not have an input
     *     for each axis of {@code reg} and an output for each grid dimension, or, with no {@code
     *     map}, {@code ndim} is not the number of axes of {@code reg}; {@code AST__DIMIN} if a bound
     *     array has fewer than {@code ndim} values; or {@code AST__GBDIN} if a lower bound is above
     *     its upper bound
     */
    static Region gridRegion(Region reg, Mapping map, int ndim, int[] lbnd, int[] ubnd, String method) {
        String prefix = prefix(reg, method);
        String cls = reg.astClass();
        int numAxes = reg.getNaxes();
        if (map != null) {
            int nin = map.getNin();
            int nout = map.getNout();
            if (numAxes != nin) {
                throw Ast.err(
                        AstException.AST__NGDIN,
                        prefix + "Bad number of mapping inputs (" + nin + ").\nThe " + cls + " given requires "
                                + numAxes + " coordinate value" + (numAxes == 1 ? "" : "s")
                                + " to specify a position.");
            }
            if (ndim != nout) {
                throw Ast.err(
                        AstException.AST__NGDIN,
                        prefix + "Bad number of mapping outputs (" + nout + ").\nThe pixel grid requires " + ndim
                                + " coordinate value" + (ndim == 1 ? "" : "s") + " to specify a position.");
            }
        } else if (ndim != numAxes || ndim < 1) {
            String msg = prefix + "Bad number of input grid dimensions (" + ndim + ").";
            if (ndim != numAxes) {
                msg += "\nThe " + cls + " given requires " + numAxes + " coordinate value" + (numAxes == 1 ? "" : "s")
                        + " to specify an input position.";
            }
            throw Ast.err(AstException.AST__NGDIN, msg);
        }
        Resample.checkBounds(prefix, "lower bounds", lbnd, ndim);
        Resample.checkBounds(prefix, "upper bounds", ubnd, ndim);
        Region used;
        if (map != null) {
            Frame gridFrame = new Frame(ndim);
            gridFrame.setDomain("GRID");
            used = reg.mapRegionInto(map, gridFrame);
        } else {
            used = reg;
        }
        for (int idim = 0; idim < ndim; idim++) {
            if (lbnd[idim] > ubnd[idim]) {
                throw Ast.err(
                        AstException.AST__GBDIN,
                        prefix + "Lower bound of input grid (" + lbnd[idim] + ") exceeds corresponding upper bound ("
                                + ubnd[idim] + ").\nError in input dimension " + (idim + 1) + ".");
            }
        }
        return used;
    }

    /**
     * The number of pixels in the grid, whose bounds {@link #gridRegion} has checked, after
     * checking that {@code in} has an element for each. The count is exact, so that a grid with
     * more pixels than a {@code long} holds is not mistaken for a small one.
     *
     * @throws AstException with status {@code AST__DIMIN} if {@code in} has fewer elements than the
     *     grid has pixels
     */
    static int checkedGridSize(String prefix, PixelArray in, int ndim, int[] lbnd, int[] ubnd) {
        BigInteger npix = BigInteger.ONE;
        for (int idim = 0; idim < ndim; idim++) {
            npix = npix.multiply(BigInteger.valueOf((long) ubnd[idim] - lbnd[idim] + 1));
        }
        if (npix.compareTo(BigInteger.valueOf(in.length())) > 0) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    prefix + "The data array has " + in.length() + " elements but its grid has " + npix + ".");
        }
        return npix.intValue();
    }

    /**
     * The most pixels of the Region's bounding box that {@link #mask} classifies in one
     * resampling, and so the size of each of the two byte arrays it uses as workspace.
     */
    // C: region.c MASK_CHUNK (262144).
    private static final long MASK_CHUNK = 262144;

    /**
     * C's {@code Mask<X>}: sets to the bad value of {@code in} every pixel of the grid whose centre
     * is inside {@code reg} (if {@code inside}) or not inside it, returning the number set.
     *
     * <p>Pixels outside the bounding box of the Region in grid coordinates, widened by two pixels,
     * are all on one side of it (inside if the Region is negated, outside otherwise), so they are
     * set row by row, without consulting the Region, when that is the side being masked. Within the
     * box each pixel is classified by the Region as supplied, never by its negation, since Closed
     * applies to the negated Region too: an array of zeros is resampled through the Region by
     * nearest neighbour with a bad value of one, which flags each pixel as inside (zero) or outside
     * (one). The box is classified a chunk of whole planes perpendicular to the last grid axis at a
     * time, each of at most {@link #MASK_CHUNK} pixels where a plane is no larger, the planes shared
     * as evenly as possible between the chunks. With more than one chunk the Region is simplified
     * once, so that every chunk is classified by the same Region; the resampling finds it already
     * simplified and uses it as it is.
     *
     * @param method C's name of the function, such as {@code astMaskD}, for error messages
     * @throws AstException with the statuses of {@link #gridRegion}, or {@code AST__DIMIN} if
     *     {@code in} has fewer elements than the grid has pixels
     */
    static int mask(
            Region reg, Mapping map, boolean inside, int ndim, int[] lbnd, int[] ubnd, PixelArray in, String method) {
        Region used = gridRegion(reg, map, ndim, lbnd, ubnd, method);
        int npix = checkedGridSize(prefix(reg, method), in, ndim, lbnd, ubnd);

        // The bounding box in grid coordinates as pixel bounds, two pixels wider each way and kept
        // within the grid. The Region may have no limit on an axis, so each widened bound is
        // compared with the grid's as a double, and converted only if it falls within the grid; a
        // box that does not reach the grid on an axis is null.
        double[][] bounds = used.getRegionBounds();
        int[] lbndg = new int[ndim];
        int[] ubndg = new int[ndim];
        long npixg = 1;
        for (int idim = 0; idim < ndim; idim++) {
            lbndg[idim] = lbnd[idim];
            ubndg[idim] = ubnd[idim];
            double lb = bounds[0][idim];
            double ub = bounds[1][idim];
            if (lb != AstObject.AST__BAD && ub != AstObject.AST__BAD) {
                double dlo = CMath.roundHalfAway(lb) - 2.0;
                double dhi = CMath.roundHalfAway(ub) + 2.0;
                if (dlo > ubnd[idim] || dhi < lbnd[idim]) {
                    npixg = -1;
                } else {
                    if (dlo > lbnd[idim]) {
                        lbndg[idim] = (int) dlo;
                    }
                    if (dhi < ubnd[idim]) {
                        ubndg[idim] = (int) dhi;
                    }
                }
            }
            if (npixg >= 0) {
                npixg *= (long) ubndg[idim] - lbndg[idim] + 1;
            }
        }

        // Every pixel outside the box is on one side of the Region: inside it if the Region is
        // negated, and outside it otherwise. That side is masked when it is the side asked for.
        boolean fillOutside = inside == used.getNegated();
        if (npixg <= 0) {
            if (fillOutside) {
                for (int ipix = 0; ipix < npix; ipix++) {
                    in.setBad(ipix);
                }
                return npix;
            }
            return 0;
        }
        int result = 0;
        int[] pos = new int[ndim];
        if (fillOutside) {
            result += maskOutsideBox(ndim, lbnd, ubnd, lbndg, ubndg, npix, in, pos);
        }
        return result + maskBox(used, inside, ndim, lbnd, ubnd, lbndg, ubndg, npixg, in, pos);
    }

    /**
     * Sets every pixel of the grid outside the box from {@code lbndg} to {@code ubndg}, visiting
     * each row of the grid (a run of pixels along the first grid axis) in turn: the whole row if it
     * misses the box on another axis, and otherwise the pixels before and after the box on the
     * first axis. Returns the number set.
     */
    private static int maskOutsideBox(
            int ndim, int[] lbnd, int[] ubnd, int[] lbndg, int[] ubndg, int npix, PixelArray in, int[] pos) {
        int result = 0;
        int nx = ubnd[0] - lbnd[0] + 1;
        int nrow = npix / nx;
        System.arraycopy(lbnd, 1, pos, 1, ndim - 1);
        int c = 0;
        for (int irow = 0; irow < nrow; irow++) {
            boolean inbox = true;
            for (int idim = 1; idim < ndim; idim++) {
                if (pos[idim] < lbndg[idim] || pos[idim] > ubndg[idim]) {
                    inbox = false;
                    break;
                }
            }
            if (inbox) {
                for (int ipix = 0; ipix < lbndg[0] - lbnd[0]; ipix++) {
                    in.setBad(c + ipix);
                }
                for (int ipix = ubndg[0] - lbnd[0] + 1; ipix < nx; ipix++) {
                    in.setBad(c + ipix);
                }
                result += nx - (ubndg[0] - lbndg[0] + 1);
            } else {
                for (int ipix = 0; ipix < nx; ipix++) {
                    in.setBad(c + ipix);
                }
                result += nx;
            }

            // Move on to the next row, wrapping round to the start of the grid on each axis that
            // has reached its end.
            c += nx;
            for (int idim = 1; idim < ndim; idim++) {
                if (pos[idim] < ubnd[idim]) {
                    pos[idim]++;
                    break;
                }
                pos[idim] = lbnd[idim];
            }
        }
        return result;
    }

    /**
     * Sets each pixel of the box from {@code lbndg} to {@code ubndg}, holding {@code npixg} pixels,
     * that the Region {@code used} puts on the side being masked, classifying the box a chunk at a
     * time. Returns the number set.
     */
    private static int maskBox(
            Region used,
            boolean inside,
            int ndim,
            int[] lbnd,
            int[] ubnd,
            int[] lbndg,
            int[] ubndg,
            long npixg,
            PixelArray in,
            int[] pos) {
        int last = ndim - 1;
        long ntot = (long) ubndg[last] - lbndg[last] + 1;
        long nplane = npixg / ntot;
        long maxpl = Math.max(MASK_CHUNK / nplane, 1);
        long nchunk = (ntot + maxpl - 1) / maxpl;
        int npixc = (int) (nplane * ((ntot + nchunk - 1) / nchunk));

        // The resampling simplifies the Region it is given when it resamples more than 1024
        // pixels, so with more than one chunk the Region is simplified once here.
        Mapping simple = nchunk > 1 ? used.simplify() : used;
        byte[] zeros = new byte[npixc];
        byte[] flags = new byte[npixc];
        PixelArray zeroData = PixelArray.of(zeros, (byte) 1);
        PixelArray flagData = PixelArray.of(flags, (byte) 1);

        // The change in index within the grid for a step along each grid axis; the first grid
        // axis varies fastest.
        int[] stride = new int[ndim];
        stride[0] = 1;
        for (int idim = 1; idim < ndim; idim++) {
            stride[idim] = stride[idim - 1] * (ubnd[idim - 1] - lbnd[idim - 1] + 1);
        }

        // Each chunk spans the whole box on all but the last axis.
        int[] clbnd = lbndg.clone();
        int[] cubnd = ubndg.clone();
        int result = 0;
        for (long ichunk = 0; ichunk < nchunk; ichunk++) {
            clbnd[last] = (int) (lbndg[last] + (ichunk * ntot) / nchunk);
            cubnd[last] = (int) (lbndg[last] + ((ichunk + 1) * ntot) / nchunk - 1);
            int npixChunk = (int) (nplane * ((long) cubnd[last] - clbnd[last] + 1));

            // Flag each pixel in the chunk as inside (zero) or outside (one) the Region.
            Resample.resample(
                    simple,
                    ndim,
                    clbnd,
                    cubnd,
                    zeroData,
                    null,
                    Mapping.NEAREST_INTERPOLATOR,
                    new ResampleFlags(),
                    0.0,
                    100,
                    ndim,
                    clbnd,
                    cubnd,
                    clbnd,
                    cubnd,
                    flagData,
                    null,
                    "astResample8UB");

            // The index within the grid of the first pixel in the chunk.
            System.arraycopy(clbnd, 0, pos, 0, ndim);
            int ipix = 0;
            for (int idim = 0; idim < ndim; idim++) {
                ipix += (clbnd[idim] - lbnd[idim]) * stride[idim];
            }

            // Visit each pixel in the chunk, setting those that are to be masked, then move on to
            // the next, wrapping round to the start of the chunk on each axis that has reached its
            // end.
            for (int ipixc = 0; ipixc < npixChunk; ipixc++) {
                if ((flags[ipixc] == 0) == inside) {
                    in.setBad(ipix);
                    result++;
                }
                for (int idim = 0; idim < ndim; idim++) {
                    if (pos[idim] < cubnd[idim]) {
                        pos[idim]++;
                        ipix += stride[idim];
                        break;
                    }
                    ipix -= (pos[idim] - clbnd[idim]) * stride[idim];
                    pos[idim] = clbnd[idim];
                }
            }
        }
        return result;
    }

    /**
     * pointlist.c {@code Mask<X>}: sets to the bad value of {@code in} the pixels holding the
     * PointList's points (if {@code inside} and the PointList is not negated, or neither), or
     * every other pixel, returning the number set. A point is in the pixel whose centre is nearest
     * to it, rounding halves away from zero; a point outside the grid, or with a bad value, is
     * ignored. As in C, the count is the number of points in the grid, or the number of pixels
     * less that, so that two points in one pixel are counted twice.
     *
     * @param method C's name of the function, such as {@code astMaskD}, for error messages
     * @throws AstException with the statuses of {@link #gridRegion}, or {@code AST__DIMIN} if
     *     {@code in} has fewer elements than the grid has pixels
     */
    static int pointListMask(
            Region reg, Mapping map, boolean inside, int ndim, int[] lbnd, int[] ubnd, PixelArray in, String method) {
        Region used = gridRegion(reg, map, ndim, lbnd, ubnd, method);
        int vlen = checkedGridSize(prefix(reg, method), in, ndim, lbnd, ubnd);
        double[][] ptr2 = used.regTransform(used.getPoints(), true);
        int npnt = ptr2[0].length;
        int[] iv = new int[npnt];
        int nvalid = 0;
        for (int i = 0; i < npnt; i++) {
            int stride = 1;
            int ii = 0;
            for (int j = 0; j < ndim && ii >= 0; j++) {
                double v = ptr2[j][i];
                double gpix = CMath.roundHalfAway(v);
                if (Mapping.isBadOrNonFinite(v) || gpix < lbnd[j] || gpix > ubnd[j]) {
                    ii = -1;
                } else {
                    ii += stride * ((int) gpix - lbnd[j]);
                    stride *= ubnd[j] - lbnd[j] + 1;
                }
            }
            iv[i] = ii;
            if (ii >= 0) {
                nvalid++;
            }
        }
        if (inside != used.getNegated()) {
            for (int i = 0; i < npnt; i++) {
                if (iv[i] >= 0) {
                    in.setBad(iv[i]);
                }
            }
            return nvalid;
        }
        PixelArray temp = in.filled(npnt);
        for (int i = 0; i < npnt; i++) {
            if (iv[i] >= 0) {
                temp.copy(i, in, iv[i]);
            }
        }
        for (int i = 0; i < vlen; i++) {
            in.setBad(i);
        }
        for (int i = 0; i < npnt; i++) {
            if (iv[i] >= 0) {
                in.copy(iv[i], temp, i);
            }
        }
        return vlen - nvalid;
    }
}
