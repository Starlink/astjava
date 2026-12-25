package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Objects;

/**
 * Rebinning a grid of data through a Mapping, as C's {@code astRebin<X>} and {@code astRebinSeq<X>}
 * do.
 *
 * <p>The centre of each input pixel of the region is taken through the Mapping's forward
 * transformation to a position in the output grid, and its value spread over the output pixels
 * around that position. To save transforming every pixel, the region is divided recursively along
 * its longest axis until the Mapping is linear within the tolerance over a section, or the section
 * is too small to be worth a linear fit. Each section is then rebinned in blocks of at most {@link
 * #MXPIX} input pixels, whose output positions come from the fit or from the Mapping, and spread
 * by {@link RebinSpreaders}.
 *
 * <p>As in C, simplifying the Mapping for a region of more than 1024 pixels can set the Mapping's
 * own IsSimple flag. A Mapping is used by one thread at a time, as every AST object is; each thread
 * copies the FrameSet it rebins through.
 *
 * <p>Ported from Rust {@code mappings/rebin/mod.rs} and C {@code mapping.c} ({@code Rebin<X>}, {@code RebinSeq<X>},
 * {@code RebinAdaptively}, {@code RebinWithBlocking} and {@code RebinSection}).
 */
final class Rebin {

    /** C's flag {@code AST__USEVAR}: output variances are formed from the input variances. */
    static final int AST__USEVAR = RebinFlags.AST__USEVAR;

    /** The most input pixels rebinned at once (C's {@code mxpix} in {@code RebinWithBlocking}). */
    private static final long MXPIX = 2 * 1024;

    /**
     * The flags {@code Rebin<X>} rejects, in the order C tests them, and their names; any other
     * flag but {@code AST__USEBAD} and {@code AST__USEVAR} is "unknown".
     */
    private static final int[] ILLEGAL_FLAGS = {
        RebinFlags.AST__REBININIT,
        RebinFlags.AST__REBINEND,
        RebinFlags.AST__GENVAR,
        RebinFlags.AST__DISVAR,
        RebinFlags.AST__VARWGT,
        RebinFlags.AST__PARWGT,
        RebinFlags.AST__NONORM,
        RebinFlags.AST__CONSERVEFLUX
    };

    private static final String[] ILLEGAL_FLAG_NAMES = {
        "AST__REBININIT",
        "AST__REBINEND",
        "AST__GENVAR",
        "AST__DISVAR",
        "AST__VARWGT",
        "AST__PARWGT",
        "AST__NONORM",
        "AST__CONSERVEFLUX"
    };

    /** The simplified Mapping, whose forward transformation takes input positions to output ones. */
    private final Mapping map;

    private final long[] lbndIn;
    private final long[] ubndIn;

    /** The spreading scheme (C's {@code spread}). */
    private final int scheme;

    /** The kernel of a kernel scheme, or null for nearest-neighbour and linear spreading. */
    private final ResampleKernels.Setup kernel;

    /** The flags as C's integer. */
    private final int flags;

    private final double tol;
    private final int maxpix;
    private final long[] lbndOut;

    /** What adds input pixels to the output. */
    private final RebinSpreaders spreaders;

    /** What spreads each block: the scheme's spreading function, unless a test gives another. */
    private final BlockSpreading spreading;

    /**
     * The spreading of a block of input pixels at their output positions: what C's {@code
     * RebinSection} does with the positions it has found.
     */
    @FunctionalInterface
    interface BlockSpreading {

        /**
         * Spreads the block.
         *
         * @param npoint the number of input pixels in the block
         * @param offset the offset of each input pixel in the input array
         * @param coords the output position of each input pixel, {@code [ndimOut][npoint]}
         */
        void spread(int npoint, int[] offset, double[][] coords);
    }

    private Rebin(
            Mapping map,
            long[] lbndIn,
            long[] ubndIn,
            RebinSpreaders spreaders,
            Mapping.Spreader spread,
            int flags,
            double tol,
            int maxpix,
            long[] lbndOut,
            BlockSpreading spreading,
            String prefix) {
        this.map = map;
        this.lbndIn = lbndIn;
        this.ubndIn = ubndIn;
        this.spreaders = spreaders;
        this.scheme = spread.scheme;
        this.flags = flags;
        this.tol = tol;
        this.maxpix = maxpix;
        this.lbndOut = lbndOut;
        this.spreading = spreading == null ? this::spreadBlock : spreading;
        // RebinSection's set-up of the scheme; C makes it for each section, always the same.
        switch (scheme) {
            case Mapping.AST__NEAREST:
            case Mapping.AST__LINEAR:
                this.kernel = null;
                break;
            case Mapping.AST__SINC:
            case Mapping.AST__SINCCOS:
            case Mapping.AST__SINCGAUSS:
            case Mapping.AST__GAUSS:
            case Mapping.AST__SINCSINC:
            case Mapping.AST__SOMB:
            case Mapping.AST__SOMBCOS:
                this.kernel = ResampleKernels.setup(scheme, spread.params);
                break;
            default:
                throw Ast.err(AstException.AST__INTER, prefix + "Unexpected pixel spreading scheme (" + scheme + ").");
        }
    }

    /**
     * C's {@code Rebin<X>}: rebins the region from {@code lbnd} to {@code ubnd} of {@code in} (and
     * {@code inVar}) on the input grid into {@code out} (and {@code outVar}) on the output grid,
     * through the forward transformation of {@code map}. The output arrays are set to zero first,
     * and each good input pixel is added into the output pixels around its position; when {@code
     * wlim} is positive, output pixels whose weights sum to less than it are then set bad. {@code
     * flags} holds C's {@code AST__USEBAD} and {@code AST__USEVAR}; variances are rebinned when
     * {@code AST__USEVAR} is set and both variance arrays are given, and otherwise {@code inVar}
     * is ignored and {@code outVar}, if given, is set to zero (and bad where the data are).
     *
     * <p>Before C's checks, a data or variance array must have at least one element per pixel of
     * its grid, and each bound array at least as many elements as its grid has dimensions, which C
     * cannot check; these give {@code AST__DIMIN}, with the messages of Rust's {@code rebin}, and
     * leave the output alone. A longer array is accepted and its leading elements used, as in C
     * and jniast. As in C, an error in the axis counts, bounds, tolerance, {@code maxpix} or region
     * sets the first
     * output value (and variance) to zero, and a later error the whole output.
     *
     * @param method C's name of the function, such as {@code astRebinD}, for error messages
     */
    static void rebin(
            Mapping map,
            double wlim,
            int ndimIn,
            int[] lbndIn,
            int[] ubndIn,
            PixelArray in,
            PixelArray inVar,
            Mapping.Spreader spread,
            int flags,
            double tol,
            int maxpix,
            int ndimOut,
            int[] lbndOut,
            int[] ubndOut,
            int[] lbnd,
            int[] ubnd,
            PixelArray out,
            PixelArray outVar,
            String method) {
        rebin(
                map, wlim, ndimIn, lbndIn, ubndIn, in, inVar, spread, flags, tol, maxpix, ndimOut, lbndOut, ubndOut,
                lbnd, ubnd, out, outVar, method, null);
    }

    /**
     * {@link #rebin} with each block spread by {@code spreading} instead of the scheme's spreading
     * function, unless it is null: the blocks and output positions are those the rebinning
     * spreads, which a test records.
     */
    static void rebin(
            Mapping map,
            double wlim,
            int ndimIn,
            int[] lbndIn,
            int[] ubndIn,
            PixelArray in,
            PixelArray inVar,
            Mapping.Spreader spread,
            int flags,
            double tol,
            int maxpix,
            int ndimOut,
            int[] lbndOut,
            int[] ubndOut,
            int[] lbnd,
            int[] ubnd,
            PixelArray out,
            PixelArray outVar,
            String method,
            BlockSpreading spreading) {
        // A null argument is an error before anything, the output included, is changed.
        Objects.requireNonNull(lbndIn, "lbndIn");
        Objects.requireNonNull(ubndIn, "ubndIn");
        Objects.requireNonNull(spread, "spread");
        Objects.requireNonNull(lbndOut, "lbndOut");
        Objects.requireNonNull(ubndOut, "ubndOut");
        Objects.requireNonNull(lbnd, "lbnd");
        Objects.requireNonNull(ubnd, "ubnd");
        String cls = map.astClass();
        String prefix = method + "(" + cls + "): ";

        // The checks C cannot make, which Rust's rebin and jniast make first.
        Resample.checkBounds(prefix, "input lower bounds", lbndIn, ndimIn);
        Resample.checkBounds(prefix, "input upper bounds", ubndIn, ndimIn);
        Resample.checkBounds(prefix, "output lower bounds", lbndOut, ndimOut);
        Resample.checkBounds(prefix, "output upper bounds", ubndOut, ndimOut);
        Resample.checkBounds(prefix, "input region lower bounds", lbnd, ndimIn);
        Resample.checkBounds(prefix, "input region upper bounds", ubnd, ndimIn);
        // A grid whose bounds are inconsistent has no size; that is C's error to report.
        long nIn = consistentSize(lbndIn, ubndIn, ndimIn);
        long nOut = consistentSize(lbndOut, ubndOut, ndimOut);
        if (nIn >= 0) {
            Resample.checkLength(prefix, "input data", in, nIn);
            Resample.checkLength(prefix, "input variance", inVar, nIn);
        }
        if (nOut >= 0) {
            Resample.checkLength(prefix, "output data", out, nOut);
            Resample.checkLength(prefix, "output variance", outVar, nOut);
        }

        // C reports an error in its arguments and carries on to zero the output, of one pixel when
        // the error came before it counted them.
        int npixOut;
        try {
            npixOut = validate(map, prefix, ndimIn, lbndIn, ubndIn, tol, maxpix, ndimOut, lbndOut, ubndOut, lbnd, ubnd);
        } catch (AstException e) {
            zero(out, outVar, 1);
            throw e;
        }
        zero(out, outVar, npixOut);

        long npix = 1;
        for (int idim = 0; idim < ndimIn; idim++) {
            npix *= (long) ubnd[idim] - lbnd[idim] + 1;
        }
        // Simplify only when there are enough pixels to make it worthwhile; otherwise share the
        // Mapping, as C clones it.
        Mapping simple = npix > 1024 ? map.simplify() : map;
        if (!simple.getTranForward()) {
            throw Ast.err(
                    AstException.AST__TRNND,
                    prefix + "An forward coordinate transformation is not defined by the " + cls + " supplied.");
        }
        for (int i = 0; i < ILLEGAL_FLAGS.length; i++) {
            if ((flags & ILLEGAL_FLAGS[i]) != 0) {
                throw illegalFlag(prefix, ILLEGAL_FLAG_NAMES[i]);
            }
        }
        if ((flags & ~(ResampleFlags.AST__USEBAD | AST__USEVAR)) != 0) {
            throw illegalFlag(prefix, "unknown");
        }

        double[] work = wlim > 0.0 ? new double[npixOut] : null;
        long[] lo = Resample.longs(lbndOut, ndimOut);
        long[] hi = Resample.longs(ubndOut, ndimOut);
        Rebin r = new Rebin(
                simple,
                Resample.longs(lbndIn, ndimIn),
                Resample.longs(ubndIn, ndimIn),
                new RebinSpreaders(lo, hi, in, inVar, out, outVar, work, null, npixOut, 1.0, flags),
                spread,
                flags,
                tol,
                maxpix,
                lo,
                spreading,
                prefix);
        // Flux conservation, which can fail, needs AST__CONSERVEFLUX, which Rebin<X> rejects.
        r.adaptively(Resample.longs(lbnd, ndimIn), Resample.longs(ubnd, ndimIn));

        // Output pixels whose weights sum to less than wlim are bad.
        if (work != null) {
            for (int ipix = 0; ipix < npixOut; ipix++) {
                if (Math.abs(work[ipix]) < wlim) {
                    out.setBad(ipix);
                    if (outVar != null) {
                        outVar.setBad(ipix);
                    }
                }
            }
        }
    }

    /**
     * C's {@code RebinSeq<X>}: adds the region from {@code lbnd} to {@code ubnd} of {@code in} into
     * {@code out} through the forward transformation of {@code map}, as one of a sequence of calls,
     * and the weights it gives into {@code weights}. The arrays are set to zero first, or normalised
     * afterwards, if the flags ask. With a null {@code in} nothing is added or set to zero, and the
     * arguments that describe the input and how it is spread are not used.
     *
     * <p>As for {@link #rebin}, arrays too short for their grids give {@code AST__DIMIN} before
     * anything is changed. As in C, the arrays are still set to zero or normalised after any other
     * error, which is thrown at the end; and the error for a missing weights array or count
     * replaces an earlier one.
     *
     * @param flags C's flags, of those {@link RebinFlags} holds
     * @param inputWeight the weight of every input pixel, used with {@code AST__PARWGT}
     * @param method C's name of the function, such as {@code astRebinSeqD}, for error messages
     */
    static void rebinSeq(
            Mapping map,
            double wlim,
            int ndimIn,
            int[] lbndIn,
            int[] ubndIn,
            PixelArray in,
            PixelArray inVar,
            Mapping.Spreader spread,
            int flags,
            double inputWeight,
            double tol,
            int maxpix,
            int ndimOut,
            int[] lbndOut,
            int[] ubndOut,
            int[] lbnd,
            int[] ubnd,
            PixelArray out,
            PixelArray outVar,
            double[] weights,
            long[] nused,
            String method) {
        String prefix = method + "(" + map.astClass() + "): ";
        boolean genvar = (flags & RebinFlags.AST__GENVAR) != 0;

        // The checks C cannot make.
        Objects.requireNonNull(lbndOut, "lbndOut");
        Objects.requireNonNull(ubndOut, "ubndOut");
        Resample.checkBounds(prefix, "output lower bounds", lbndOut, ndimOut);
        Resample.checkBounds(prefix, "output upper bounds", ubndOut, ndimOut);
        if (in != null) {
            Objects.requireNonNull(lbndIn, "lbndIn");
            Objects.requireNonNull(ubndIn, "ubndIn");
            Objects.requireNonNull(spread, "spread");
            Objects.requireNonNull(lbnd, "lbnd");
            Objects.requireNonNull(ubnd, "ubnd");
            Resample.checkBounds(prefix, "input lower bounds", lbndIn, ndimIn);
            Resample.checkBounds(prefix, "input upper bounds", ubndIn, ndimIn);
            Resample.checkBounds(prefix, "input region lower bounds", lbnd, ndimIn);
            Resample.checkBounds(prefix, "input region upper bounds", ubnd, ndimIn);
            // C itself reports a grid whose bounds are inconsistent or that is too large.
            long nIn = consistentSize(lbndIn, ubndIn, ndimIn);
            if (nIn <= Integer.MAX_VALUE) {
                Resample.checkLength(prefix, "input data", in, nIn);
                Resample.checkLength(prefix, "input variance", inVar, nIn);
            }
        }
        long nOut = consistentSize(lbndOut, ubndOut, ndimOut);
        if (nOut <= Integer.MAX_VALUE || in == null) {
            Resample.checkLength(prefix, "output data", out, nOut);
            Resample.checkLength(prefix, "output variance", outVar, nOut);
            checkWeights(prefix, weights, genvar ? 2 * nOut : nOut);
        }
        if (nused != null && nused.length < 1) {
            throw Ast.err(AstException.AST__DIMIN, prefix + "The 'nused' array has no elements.");
        }
        // A grid C reports as an error has no size it could be set to zero or normalised over.
        int npixOut = nOut < 0 || nOut > Integer.MAX_VALUE ? 0 : (int) nOut;

        AstException error = null;
        PixelArray usedInVar = null;
        PixelArray usedOutVar = outVar;
        try {
            checkNdimOut(map, prefix, ndimOut);
        } catch (AstException e) {
            error = e;
        }
        if (in != null) {
            boolean usevar = (flags & RebinFlags.AST__USEVAR) != 0;
            usedInVar = usevar || (flags & RebinFlags.AST__VARWGT) != 0 ? inVar : null;
            usedOutVar = usevar || genvar ? outVar : null;
            if (error == null) {
                try {
                    checkNdimIn(map, prefix, ndimIn);
                    gridSize(prefix, lbndIn, ubndIn, ndimIn, "input");
                    checkAccuracy(prefix, tol, maxpix);
                    gridSize(prefix, lbndOut, ubndOut, ndimOut, "output");
                    checkRegion(prefix, ndimIn, lbndIn, ubndIn, lbnd, ubnd);
                    checkFlags(prefix, flags, usedInVar, usedOutVar);
                } catch (AstException e) {
                    error = e;
                }
            }
            if ((flags & RebinFlags.AST__NONORM) == 0 && (weights == null || nused == null)) {
                error = badParameter(
                        prefix, weights == null ? "No weights array supplied" : "No 'nused' pointer supplied");
            }
            if ((flags & RebinFlags.AST__REBININIT) != 0) {
                zero(out, usedOutVar, npixOut);
                if (weights != null) {
                    Arrays.fill(weights, 0, genvar ? 2 * npixOut : npixOut, 0.0);
                }
                if (nused != null) {
                    nused[0] = 0;
                }
            }
            if (error == null) {
                long[] lo = Resample.longs(lbndOut, ndimOut);
                long[] hi = Resample.longs(ubndOut, ndimOut);
                double conwgt = (flags & RebinFlags.AST__PARWGT) != 0 ? inputWeight : 1.0;
                try {
                    Rebin r = new Rebin(
                            simplified(map, prefix, ndimIn, lbnd, ubnd),
                            Resample.longs(lbndIn, ndimIn),
                            Resample.longs(ubndIn, ndimIn),
                            new RebinSpreaders(
                                    lo, hi, in, usedInVar, out, usedOutVar, weights, nused, npixOut, conwgt, flags),
                            spread,
                            flags,
                            tol,
                            maxpix,
                            lo,
                            null,
                            prefix);
                    if (r.adaptively(Resample.longs(lbnd, ndimIn), Resample.longs(ubnd, ndimIn))) {
                        error = Ast.err(
                                AstException.AST__CNFLX,
                                prefix + "Flux conservation was requested but could not be performed because the"
                                        + " forward transformation of the supplied Mapping is too non-linear.");
                    }
                } catch (AstException e) {
                    error = e;
                }
            }
        }

        if ((flags & RebinFlags.AST__REBINEND) != 0
                && (flags & RebinFlags.AST__NONORM) == 0
                && weights != null
                && nused != null
                && npixOut > 0
                && !normalise(flags, wlim, npixOut, out, usedOutVar, weights, nused[0])
                && error == null) {
            error = Ast.err(
                    AstException.AST__BADIN,
                    prefix + "The overlap between the " + map.getNin() + "-d input array and the " + map.getNout()
                            + "-d output array contains no pixels with good data "
                            + (usedInVar == null ? "" : "and variance ") + "values.");
        }
        if (error != null) {
            throw error;
        }
    }

    private static void checkWeights(String prefix, double[] weights, long want) {
        if (weights != null && weights.length < want) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    prefix + "The weights array has " + weights.length + " elements but " + want + " are needed.");
        }
    }

    private static AstException badParameter(String prefix, String msg) {
        return Ast.err(AstException.AST__BDPAR, prefix + msg + " (programming error).");
    }

    /** {@code RebinSeq<X>}'s checks that the flags agree with each other and with the variance arrays given. */
    private static void checkFlags(String prefix, int flags, PixelArray inVar, PixelArray outVar) {
        boolean usevar = (flags & RebinFlags.AST__USEVAR) != 0;
        boolean genvar = (flags & RebinFlags.AST__GENVAR) != 0;
        boolean varwgt = (flags & RebinFlags.AST__VARWGT) != 0;
        if (usevar && genvar) {
            throw badParameter(prefix, "Incompatible flags AST__GENVAR and AST__USEVAR have been specified together");
        }
        if (inVar == null && (usevar || varwgt)) {
            throw badParameter(
                    prefix,
                    "The " + (usevar ? "AST__USEVAR" : "AST__VARWGT")
                            + " flag was specified but no input variance array was supplied");
        }
        if (outVar == null && (usevar || genvar)) {
            throw badParameter(
                    prefix,
                    "The " + (usevar ? "AST__USEVAR" : "AST__GENVAR")
                            + " flag was specified but no output variance array was supplied");
        }
        if ((flags & RebinFlags.AST__NONORM) != 0) {
            String name = null;
            if (genvar) {
                name = "AST__GENVAR";
            } else if (varwgt) {
                name = "AST__VARWGT";
            } else if ((flags & RebinFlags.AST__PARWGT) != 0) {
                name = "AST__PARWGT";
            } else if ((flags & RebinFlags.AST__CONSERVEFLUX) != 0) {
                name = "AST__CONSERVEFLUX";
            }
            if (name != null) {
                throw badParameter(
                        prefix, "Incompatible flags " + name + " and AST__NONORM have been specified together");
            }
        }
    }

    /**
     * The Mapping to rebin the region from {@code lbnd} to {@code ubnd} through: simplified only when
     * there are enough pixels to make it worthwhile, and otherwise shared, as C clones it.
     */
    private static Mapping simplified(Mapping map, String prefix, int ndimIn, int[] lbnd, int[] ubnd) {
        long npix = 1;
        for (int idim = 0; idim < ndimIn; idim++) {
            npix *= (long) ubnd[idim] - lbnd[idim] + 1;
        }
        Mapping simple = npix > 1024 ? map.simplify() : map;
        if (!simple.getTranForward()) {
            throw Ast.err(
                    AstException.AST__TRNND,
                    prefix + "An forward coordinate transformation is not defined by the " + map.astClass()
                            + " supplied.");
        }
        return simple;
    }

    /**
     * {@code RebinSeq<X>}'s normalisation at the end of a sequence: each output value is divided by
     * its weight and its variance formed, or both set bad where the effective number of input pixels
     * that contribute is below {@code wlim}. Without {@code AST__GENVAR} that number is estimated as
     * the weight over the mean weight of an input pixel.
     *
     * @return whether that mean weight could be found, or is not needed; it cannot if no input pixel
     *     was used, and every output pixel is then bad
     */
    private static boolean normalise(
            int flags, double wlim, int npixOut, PixelArray out, PixelArray outVar, double[] weights, long nused) {
        double limit = wlim < 1.0E-10 ? 1.0E-10 : wlim;
        boolean usevar = (flags & RebinFlags.AST__USEVAR) != 0;
        boolean genvar = (flags & RebinFlags.AST__GENVAR) != 0;
        boolean disvar = (flags & RebinFlags.AST__DISVAR) != 0;
        double mwpip = genvar || nused <= 0 ? AstObject.AST__BAD : meanWeight(npixOut, weights, nused);
        boolean contributed = genvar || mwpip != AstObject.AST__BAD;
        for (int i = 0; i < npixOut; i++) {
            double wgt = weights[i];
            double neff = 0.0;
            if (genvar) {
                if (wgt > 0.0 && weights[i + npixOut] > 0.0) {
                    neff = (wgt * wgt) / weights[i + npixOut];
                }
            } else if (contributed) {
                neff = wgt / mwpip;
            }
            if (neff < limit || neff == 0.0) {
                out.setBad(i);
                if (outVar != null) {
                    outVar.setBad(i);
                }
                continue;
            }
            out.set(i, out.get(i) / wgt);
            if (outVar == null) {
                continue;
            }
            if (usevar) {
                outVar.set(i, outVar.get(i) / (wgt * wgt));
            } else if (genvar && neff > 1.0) {
                // The mean of the squares less the square of the mean, scaled to the variance of the
                // distribution of the input values or to that of their mean.
                outVar.set(i, outVar.get(i) / wgt);
                outVar.subtractSquare(i, out, i);
                if (outVar.get(i) < 0.0) {
                    outVar.set(i, 0.0);
                }
                outVar.set(i, outVar.get(i) * (disvar ? neff / (neff - 1.0) : 1.0 / (neff - 1.0)));
            } else {
                outVar.setBad(i);
            }
        }
        return contributed;
    }

    /**
     * The mean weight of an input pixel: that of the output pixels with a weight, found by iterated
     * 3-sigma clipping that rejects no more than half of them, times their number and over the
     * number of input pixels used. It is bad if no output pixel has a positive weight.
     */
    private static double meanWeight(int npixOut, double[] weights, long nused) {
        double mwpip = AstObject.AST__BAD;
        double wlo = 0.0;
        double whi = Double.MAX_VALUE;
        long nwlim = -1;
        long nwuse = 0;
        boolean more = true;
        while (more) {
            double sw = 0.0;
            double sw2 = 0.0;
            long nw = 0;
            for (int i = 0; i < npixOut; i++) {
                double w = weights[i];
                if (w > wlo && w <= whi) {
                    sw += w;
                    sw2 += w * w;
                    nw++;
                }
            }
            if (nwlim == -1) {
                nwuse = nw;
                nwlim = nw / 2;
            }
            if (nw > nwlim) {
                double newval = sw / nw;
                if (mwpip != AstObject.AST__BAD) {
                    more = Math.abs(newval - mwpip) > 0.05 * mwpip;
                }
                mwpip = newval;
                double var = sw2 / nw - mwpip * mwpip;
                double std = var > 0.0 ? Math.sqrt(var) : 0.0;
                wlo = Math.max(mwpip - 3 * std, 0.0);
                whi = mwpip + 3 * std;
            } else {
                more = false;
            }
        }
        return mwpip == AstObject.AST__BAD ? mwpip : mwpip * ((double) nwuse / nused);
    }

    private static AstException illegalFlag(String prefix, String name) {
        return Ast.err(
                AstException.AST__BADFLG,
                prefix + "An illegal flag (" + name + ") was included in the 'flags' argument.");
    }

    /**
     * The number of pixels in the grid from {@code lbnd} to {@code ubnd}, or -1 if a lower bound
     * exceeds its upper bound or there are more pixels than a {@code long} holds.
     */
    private static long consistentSize(int[] lbnd, int[] ubnd, int ndim) {
        long n = 1;
        for (int idim = 0; idim < ndim; idim++) {
            long dim = (long) ubnd[idim] - lbnd[idim] + 1;
            if (dim <= 0 || n > Long.MAX_VALUE / dim) {
                return -1;
            }
            n *= dim;
        }
        return n;
    }

    /** Sets the first {@code n} values of {@code out} and {@code outVar} (if given) to zero, as far as they go. */
    private static void zero(PixelArray out, PixelArray outVar, int n) {
        for (int i = 0; i < Math.min(n, out.length()); i++) {
            out.set(i, 0.0);
        }
        if (outVar != null) {
            for (int i = 0; i < Math.min(n, outVar.length()); i++) {
                outVar.set(i, 0.0);
            }
        }
    }

    /**
     * {@code Rebin<X>}'s checks of its arguments, in C's order, each reporting as C does, returning
     * the number of output pixels.
     */
    private static int validate(
            Mapping map,
            String prefix,
            int ndimIn,
            int[] lbndIn,
            int[] ubndIn,
            double tol,
            int maxpix,
            int ndimOut,
            int[] lbndOut,
            int[] ubndOut,
            int[] lbnd,
            int[] ubnd) {
        checkNdimIn(map, prefix, ndimIn);
        checkNdimOut(map, prefix, ndimOut);
        gridSize(prefix, lbndIn, ubndIn, ndimIn, "input");
        checkAccuracy(prefix, tol, maxpix);
        int npixOut = gridSize(prefix, lbndOut, ubndOut, ndimOut, "output");

        checkRegion(prefix, ndimIn, lbndIn, ubndIn, lbnd, ubnd);
        return npixOut;
    }

    private static void checkNdimIn(Mapping map, String prefix, int ndimIn) {
        String cls = map.astClass();
        int nin = map.getNin();
        if (ndimIn != nin || ndimIn < 1) {
            String msg = prefix + "Bad number of input grid dimensions (" + ndimIn + ").";
            if (ndimIn != nin) {
                msg += "\nThe " + cls + " given requires " + nin + " coordinate value" + (nin == 1 ? "" : "s")
                        + " to specify an input position.";
            }
            throw Ast.err(AstException.AST__NGDIN, msg);
        }
    }

    private static void checkNdimOut(Mapping map, String prefix, int ndimOut) {
        String cls = map.astClass();
        int nout = map.getNout();
        if (ndimOut != nout || ndimOut < 1) {
            String msg = prefix + "Bad number of output grid dimensions (" + ndimOut + ").";
            if (ndimOut != nout) {
                msg += "\nThe " + cls + " given generates " + (nout < ndimOut ? "only " : "") + nout
                        + " coordinate value" + (nout == 1 ? "" : "s") + " for each output position.";
            }
            throw Ast.err(AstException.AST__NGDIN, msg);
        }
    }

    private static void checkAccuracy(String prefix, double tol, int maxpix) {
        if (tol < 0.0) {
            throw Ast.err(
                    AstException.AST__PATIN,
                    prefix + "Invalid positional accuracy tolerance (" + CFormat.format("%.17g", tol)
                            + " pixel).\nThis value should not be less than zero.");
        }
        if (maxpix < 0) {
            throw Ast.err(
                    AstException.AST__SSPIN,
                    prefix + "Invalid initial scale size in pixels (" + maxpix
                            + ").\nThis value should not be less than zero.");
        }
    }

    private static void checkRegion(String prefix, int ndimIn, int[] lbndIn, int[] ubndIn, int[] lbnd, int[] ubnd) {
        // The input region must lie within the input grid, so it has no more pixels than the
        // grid, which gridSize has allowed.
        for (int idim = 0; idim < ndimIn; idim++) {
            String detail;
            if (lbnd[idim] > ubnd[idim]) {
                detail = "Lower bound of input region (" + lbnd[idim] + ") exceeds corresponding upper bound ("
                        + ubnd[idim] + ").";
            } else if (lbnd[idim] < lbndIn[idim]) {
                detail = "Lower bound of input region (" + lbnd[idim]
                        + ") is less than corresponding bound of input grid (" + lbndIn[idim] + ").";
            } else if (ubnd[idim] > ubndIn[idim]) {
                detail = "Upper bound of input region (" + ubnd[idim] + ") exceeds corresponding bound of input grid ("
                        + ubndIn[idim] + ").";
            } else {
                continue;
            }
            throw Ast.err(AstException.AST__GBDIN, prefix + detail + "\nError in input dimension " + (idim + 1) + ".");
        }
    }

    /**
     * C's check of the bounds of the input or output grid of {@code Rebin<X>}, returning the number
     * of pixels in the grid. A grid with more pixels than a Java array holds gives {@code
     * AST__EXSPIX}, where C's limit is its {@code AstDim}.
     */
    private static int gridSize(String prefix, int[] lbnd, int[] ubnd, int ndim, String what) {
        double mpix = 1.0;
        for (int idim = 0; idim < ndim; idim++) {
            if (lbnd[idim] > ubnd[idim]) {
                throw Ast.err(
                        AstException.AST__GBDIN,
                        prefix + "Lower bound of " + what + " grid (" + lbnd[idim]
                                + ") exceeds corresponding upper bound (" + ubnd[idim] + ").\nError in " + what
                                + " dimension " + (idim + 1) + ".");
            }
            mpix *= (double) ubnd[idim] - lbnd[idim] + 1;
        }
        if (mpix > Integer.MAX_VALUE) {
            throw Ast.err(
                    AstException.AST__EXSPIX,
                    prefix + "Supplied " + what + " array contains too many pixels (" + CFormat.format("%g", mpix)
                            + ").");
        }
        return (int) mpix;
    }

    /**
     * C's {@code RebinAdaptively}: rebins the input section from {@code lbnd} to {@code ubnd},
     * dividing it in two along its longest axis while the Mapping is not linear enough over it.
     *
     * @return whether flux conservation was asked for and was not possible anywhere in the section
     */
    private boolean adaptively(long[] lbnd, long[] ubnd) {
        int ndimIn = lbnd.length;
        long npix = 1;
        long mxdim = 0;
        int dimx = 1;
        long nvertex = 1;
        for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
            long dim = ubnd[coordIn] - lbnd[coordIn] + 1;
            npix *= dim;
            if (dim > mxdim) {
                mxdim = dim;
                dimx = coordIn;
            }
            nvertex *= 2;
        }
        // The number of points astLinearApprox needs; a section with fewer than four times as many
        // pixels is not worth fitting.
        long npoint = 1 + 4L * ndimIn + 2 * nvertex;
        boolean toosmall = npix < 4 * npoint;
        boolean toobig = maxpix < mxdim;

        // Conserving flux always needs a fit, and a section of any size that has one is not divided.
        boolean mayDivide = !toosmall && tol != 0.0;
        double[] linearFit = null;
        if ((flags & RebinFlags.AST__CONSERVEFLUX) != 0 || (mayDivide && !toobig)) {
            // Fit over the edges of the pixels rather than their centres, so that an axis spanned
            // by one pixel still has distinct bounds.
            double[] flbnd = new double[ndimIn];
            double[] fubnd = new double[ndimIn];
            for (int i = 0; i < ndimIn; i++) {
                flbnd[i] = lbnd[i] - 0.5;
                fubnd[i] = ubnd[i] + 0.5;
            }
            linearFit = LinearApprox.linearApprox(map, flbnd, fubnd, tol, true);
            if (linearFit != null) {
                for (double v : linearFit) {
                    if (v == AstObject.AST__BAD) {
                        linearFit = null;
                        break;
                    }
                }
            }
        }

        if (linearFit != null || !mayDivide) {
            return withBlocking(linearFit, lbnd, ubnd);
        }
        long[] lo = lbnd.clone();
        long[] hi = ubnd.clone();
        hi[dimx] = (long) Math.floor(0.5 * (lbnd[dimx] + ubnd[dimx]));
        boolean failedLow = adaptively(lo, hi);
        lo[dimx] = hi[dimx] + 1;
        hi[dimx] = ubnd[dimx];
        boolean failedHigh = lo[dimx] <= hi[dimx] && adaptively(lo, hi);
        return failedLow && failedHigh;
    }

    /**
     * C's {@code RebinWithBlocking}: rebins the section from {@code lbnd} to {@code ubnd} in blocks
     * of at most {@link #MXPIX} input pixels, shaped like the section.
     *
     * @return whether flux conservation was asked for and is not possible, when nothing is rebinned
     */
    private boolean withBlocking(double[] linearFit, long[] lbnd, long[] ubnd) {
        int ndimIn = lbnd.length;
        // Limit the longest dimension of a block, by a binary chop, until a block holds few enough
        // pixels; every dimension of a block is at least 2.
        long npix = 1;
        long mxdimBlock = 0;
        for (int idim = 0; idim < ndimIn; idim++) {
            long dim = ubnd[idim] - lbnd[idim] + 1;
            npix *= dim;
            if (mxdimBlock < dim) {
                mxdimBlock = dim;
            }
        }
        if (npix > MXPIX) {
            long lolim = 1;
            long hilim = mxdimBlock;
            while (hilim - lolim > 1) {
                mxdimBlock = (hilim + lolim) / 2;
                npix = 1;
                for (int idim = 0; idim < ndimIn; idim++) {
                    long dim = ubnd[idim] - lbnd[idim] + 1;
                    npix *= Math.min(dim, mxdimBlock);
                }
                if (npix <= MXPIX) {
                    lolim = mxdimBlock;
                } else {
                    hilim = mxdimBlock;
                }
            }
            mxdimBlock = lolim;
        }
        if (mxdimBlock < 2) {
            mxdimBlock = 2;
        }
        long[] dimBlock = new long[ndimIn];
        long[] lbndBlock = lbnd.clone();
        long[] ubndBlock = new long[ndimIn];
        for (int idim = 0; idim < ndimIn; idim++) {
            long dim = ubnd[idim] - lbnd[idim] + 1;
            dimBlock[idim] = Math.min(dim, mxdimBlock);
            ubndBlock[idim] = Math.min(lbnd[idim] + dimBlock[idim] - 1, ubnd[idim]);
        }

        // The factor that conserves flux is the ratio of the sizes of the input and output pixels.
        if ((flags & RebinFlags.AST__CONSERVEFLUX) != 0) {
            int ndimOut = lbndOut.length;
            double det = linearFit == null
                    ? 0.0
                    : Resample.matrixDet(ndimOut, ndimIn, Arrays.copyOfRange(linearFit, ndimOut, linearFit.length));
            if (det == 0.0) {
                return true;
            }
            spreaders.setFactor(1.0 / Math.abs(det));
        }

        boolean done = false;
        while (!done) {
            section(linearFit, lbndBlock, ubndBlock);
            // Step the block along the least significant axis that has room, returning the axes
            // below it to their start; all blocks are done when the most significant axis returns.
            done = true;
            for (int idim = 0; idim < ndimIn; idim++) {
                if (ubndBlock[idim] < ubnd[idim]) {
                    lbndBlock[idim] = Math.min(lbndBlock[idim] + dimBlock[idim], ubnd[idim]);
                    ubndBlock[idim] = Math.min(lbndBlock[idim] + dimBlock[idim] - 1, ubnd[idim]);
                    done = false;
                    break;
                }
                lbndBlock[idim] = lbnd[idim];
                ubndBlock[idim] = Math.min(lbnd[idim] + dimBlock[idim] - 1, ubnd[idim]);
            }
        }
        return false;
    }

    /**
     * C's {@code RebinSection}: the output position of each input pixel of the block from {@code
     * lbnd} to {@code ubnd}, from the linear fit if there is one and otherwise from the Mapping's
     * forward transformation, and the spreading of its value there.
     */
    private void section(double[] linearFit, long[] lbnd, long[] ubnd) {
        int ndimIn = lbnd.length;
        int ndimOut = lbndOut.length;
        int npoint = 1;
        for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
            npoint *= (int) (ubnd[coordIn] - lbnd[coordIn] + 1);
        }
        int[] offset = new int[npoint];
        long[] stride = new long[ndimIn];
        long s = 1;
        for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
            stride[coordIn] = s;
            s *= ubndIn[coordIn] - lbndIn[coordIn] + 1;
        }

        double[][] ptrOut;
        int point = 0;
        if (linearFit != null) {
            // The fit's zero points, then its gradients row by row.
            int g = ndimOut;
            ptrOut = new double[ndimOut][npoint];
            if (ndimIn == 1 && ndimOut == 1) {
                // C steps along the row by adding the gradient.
                long off = lbnd[0] - lbndIn[0];
                double xx1 = linearFit[0] + linearFit[g] * lbnd[0];
                for (long ix = lbnd[0]; ix <= ubnd[0]; ix++) {
                    ptrOut[0][point] = xx1;
                    xx1 += linearFit[g];
                    offset[point++] = (int) off++;
                }
            } else if (ndimIn == 2 && ndimOut == 2) {
                // C steps along rows and columns by adding the gradients.
                double x1 = linearFit[0] + linearFit[g + 1] * (lbnd[1] - 1);
                double y1 = linearFit[1] + linearFit[g + 3] * (lbnd[1] - 1);
                long off1 = stride[1] * (lbnd[1] - lbndIn[1] - 1) - lbndIn[0];
                for (long iy = lbnd[1]; iy <= ubnd[1]; iy++) {
                    x1 += linearFit[g + 1];
                    y1 += linearFit[g + 3];
                    off1 += stride[1];
                    double xx1 = x1 + linearFit[g] * lbnd[0];
                    double yy1 = y1 + linearFit[g + 2] * lbnd[0];
                    long off = off1 + lbnd[0];
                    for (long ix = lbnd[0]; ix <= ubnd[0]; ix++) {
                        ptrOut[0][point] = xx1;
                        xx1 += linearFit[g];
                        ptrOut[1][point] = yy1;
                        yy1 += linearFit[g + 2];
                        offset[point++] = (int) off++;
                    }
                }
            } else {
                // Accumulate partial sums of the matrix product for the more significant input
                // axes, recomputing only those whose index has changed since the previous pixel.
                double[] accum = new double[ndimIn * ndimOut];
                long[] dim = lbnd.clone();
                long off = 0;
                for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
                    off += stride[coordIn] * (dim[coordIn] - lbndIn[coordIn]);
                }
                for (int coordOut = 0; coordOut < ndimOut; coordOut++) {
                    accum[(coordOut + 1) * ndimIn - 1] = linearFit[coordOut];
                }
                int coordIn = ndimIn - 1;
                boolean done = false;
                while (!done) {
                    for (int coordOut = 0; coordOut < ndimOut; coordOut++) {
                        int i1 = coordOut * ndimIn;
                        for (int idim = coordIn; idim >= 1; idim--) {
                            int i2 = i1 + idim;
                            accum[i2 - 1] = accum[i2] + dim[idim] * linearFit[g + i2];
                        }
                        ptrOut[coordOut][point] = accum[i1] + dim[0] * linearFit[g + i1];
                    }
                    offset[point++] = (int) off;
                    coordIn = 0;
                    done = true;
                    while (coordIn < ndimIn) {
                        if (dim[coordIn] < ubnd[coordIn]) {
                            dim[coordIn]++;
                            off += stride[coordIn];
                            done = false;
                            break;
                        }
                        dim[coordIn] = lbnd[coordIn];
                        off -= stride[coordIn] * (ubnd[coordIn] - lbnd[coordIn]);
                        coordIn++;
                    }
                }
            }
        } else {
            double[][] ptrIn = new double[ndimIn][npoint];
            if (ndimIn == 1 && ndimOut == 1) {
                for (long ix = lbnd[0]; ix <= ubnd[0]; ix++) {
                    ptrIn[0][point] = ix;
                    offset[point++] = (int) (ix - lbndIn[0]);
                }
            } else if (ndimIn == 2 && ndimOut == 2) {
                long off1 = stride[1] * (lbnd[1] - lbndIn[1] - 1) - lbndIn[0];
                for (long iy = lbnd[1]; iy <= ubnd[1]; iy++) {
                    off1 += stride[1];
                    long off2 = off1 + lbnd[0];
                    for (long ix = lbnd[0]; ix <= ubnd[0]; ix++) {
                        ptrIn[0][point] = ix;
                        ptrIn[1][point] = iy;
                        offset[point++] = (int) off2++;
                    }
                }
            } else {
                long[] dim = lbnd.clone();
                long off = 0;
                for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
                    off += stride[coordIn] * (dim[coordIn] - lbndIn[coordIn]);
                }
                boolean done = false;
                while (!done) {
                    for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
                        ptrIn[coordIn][point] = dim[coordIn];
                    }
                    offset[point++] = (int) off;
                    done = true;
                    for (int coordIn = 0; coordIn < ndimIn; coordIn++) {
                        if (dim[coordIn] < ubnd[coordIn]) {
                            dim[coordIn]++;
                            off += stride[coordIn];
                            done = false;
                            break;
                        }
                        dim[coordIn] = lbnd[coordIn];
                        off -= stride[coordIn] * (ubnd[coordIn] - lbnd[coordIn]);
                    }
                }
            }
            ptrOut = map.transform(ptrIn, npoint, true);
        }
        spreading.spread(npoint, offset, ptrOut);
    }

    /** {@code RebinSection}'s call of the spreading function for the scheme. */
    private void spreadBlock(int npoint, int[] offset, double[][] ptrOut) {
        switch (scheme) {
            case Mapping.AST__NEAREST:
                spreaders.nearest(npoint, offset, ptrOut);
                break;
            case Mapping.AST__LINEAR:
                spreaders.linear(npoint, offset, ptrOut);
                break;
            case Mapping.AST__SINC:
            case Mapping.AST__SINCCOS:
            case Mapping.AST__SINCGAUSS:
            case Mapping.AST__GAUSS:
            case Mapping.AST__SINCSINC:
            case Mapping.AST__SOMB:
            case Mapping.AST__SOMBCOS:
                spreaders.kernel1(npoint, offset, ptrOut, kernel.kernel, kernel.neighb, kernel.params);
                break;
            default:
                throw Ast.err(AstException.AST__INTER, "Unexpected pixel spreading scheme (" + scheme + ").");
        }
    }
}
