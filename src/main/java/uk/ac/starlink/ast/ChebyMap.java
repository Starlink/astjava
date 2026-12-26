package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A Mapping which performs a Chebyshev polynomial transformation. Each output coordinate is a
 * linear combination of Chebyshev polynomials of the first kind, of order zero up to a specified
 * maximum order, evaluated at the input coordinates. The coefficients to be used in the linear
 * combination are specified separately for each output coordinate.
 *
 * <p>For a 1-dimensional ChebyMap, the forward transformation is defined as follows:
 *
 * <pre>
 *    f(x) = c0.T0(x') + c1.T1(x') + c2.T2(x') + ...
 * </pre>
 *
 * where:
 *
 * <ul>
 *   <li>Tn(x') is the nth Chebyshev polynomial of the first kind: T0(x') = 1, T1(x') = x',
 *       Tn+1(x') = 2.x'.Tn(x') - Tn-1(x')
 *   <li>x' is the input axis value, x, offset and scaled to the range [-1, 1] as x ranges over a
 *       specified bounding box, given when the ChebyMap is created. The input positions, x,
 *       supplied to the forward transformation must fall within the bounding box - bad axis values
 *       ({@link #AST__BAD}) are generated for points outside the bounding box.
 * </ul>
 *
 * <p>For an N-dimensional ChebyMap, the forward transformation is a generalisation of the above
 * form. Each output axis value is the sum of {@code ncoeff} terms, where each term is the product
 * of a single coefficient value and N factors of the form Tn(x'_i), where x'_i is the normalised
 * value of the i'th input axis value.
 *
 * <p>The forward and inverse transformations may be defined independently by separate sets of
 * coefficients, supplied when the ChebyMap is created. If forward coefficients are supplied, no
 * inverse coefficients are supplied, and the numbers of inputs and outputs are equal, an iterative
 * inverse is provided by default. It uses the analytic Jacobian of the forward series and confines
 * candidate solutions to the forward bounding box; a position it cannot solve is returned as
 * {@link #AST__BAD}. Supplied inverse coefficients are used by default; setting IterInverse to one
 * selects iteration instead, setting it to zero disables iteration, and clearing it restores the
 * default selection. A local iterative inverse does not guarantee a unique solution or convergence
 * at every position. {@link #polyTran} can instead fit an inverse Chebyshev series.
 *
 * <p>The ChebyMap class does not define any new attributes beyond those which are applicable to
 * all PolyMaps. For the iterative inverse, TolInverse measures each input correction as a fraction
 * of the half-width of the forward bounding box on that input, and NiterInverse defaults to 10 for
 * a ChebyMap whose forward transformation has a bounding box. The iteration is Newton's method,
 * seeded from an affine approximation at the centre of the box, with each correction projected
 * into the box and halved until it reduces the residual.
 *
 * <p>A transformation whose coefficients were read from a description without a bounding box is
 * an ordinary polynomial of its inputs, as in a PolyMap, and its iterative inverse is PolyMap's,
 * with PolyMap's defaults.
 *
 * <p>Ported from C {@code chebymap.c}, with Rust {@code mappings/chebymap.rs} as a guide. As in
 * C, the class extends PolyMap, which holds the coefficients and transforms with the values of the
 * Chebyshev polynomials in place of the powers of the inputs; the bounding box of each
 * transformation is kept as the scale and offset that map it onto [-1, 1]. The iterative inverse
 * overrides PolyMap's protected hooks, as C's ChebyMap overrides {@code astIterInverse}, {@code
 * astGetJacobian}, {@code astLinearGuess} and {@code astGetNiterInverse}.
 */
public class ChebyMap extends PolyMap {

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /**
     * C's {@code SINGULAR_SLOPE} (chebymap.c): a Jacobian row whose entries, scaled by the box
     * half-widths, sum to no more than this fraction of the sum of the absolute values of the
     * non-constant coefficients of its output ({@link #outputScale}) is singular. The output cannot
     * vary by more than twice that sum anywhere in the box, so such a row is what rounding leaves of
     * an exact zero, as at the midpoint of a series with no odd terms, and inverting it would place
     * a position far outside the box. The affine seed and the Newton iteration both use it.
     */
    // C: #define SINGULAR_SLOPE 1.0e-10 (chebymap.c).
    private static final double SINGULAR_SLOPE = 1.0e-10;

    /** At most 32 trials in IterSteps, the full correction and then successive halvings. */
    // C: backtrack < 32 (chebymap.c IterSteps).
    private static final int MAX_BACKTRACK = 32;

    /**
     * The scale of each input of the ChebyMap as created onto [-1, 1] (C's {@code scale_f}); null
     * when the forward transformation has no bounding box.
     */
    private double[] scaleF;

    /** The offsets that go with {@link #scaleF} (C's {@code offset_f}). */
    private double[] offsetF;

    /**
     * The scale of each output of the ChebyMap as created onto [-1, 1] (C's {@code scale_i}); null
     * when the inverse transformation has no bounding box.
     */
    private double[] scaleI;

    /** The offsets that go with {@link #scaleI} (C's {@code offset_i}). */
    private double[] offsetI;

    /**
     * Creates a ChebyMap.
     *
     * <p>Each coefficient is described by a group of {@code 2 + nin} elements of {@code coeffF}:
     * the coefficient value; the integer index of the ChebyMap output which uses the coefficient
     * within its defining expression (the first output has index 1); and the integer powers to use
     * with each input coordinate value (powers must not be negative, and floating point values are
     * rounded to the nearest integer). For instance, if the ChebyMap has 3 inputs and 2 outputs,
     * the group {@code (1.2, 2.0, 1.0, 3.0, 0.0)} describes a coefficient with value 1.2 which is
     * used within the definition of output 2. The output value is incremented by the product of the
     * coefficient value, the value of the Chebyshev polynomial of power 1 evaluated at input
     * coordinate 1, and the value of the Chebyshev polynomial of power 3 evaluated at input
     * coordinate 2. Input coordinate 3 is not used since its power is specified as zero. As another
     * example, the group {@code (-1.0, 1.0, 0.0, 0.0, 0.0)} adds a constant value -1.0 onto output
     * 1 (it is a constant value since the power for every input axis is given as zero). Each final
     * output coordinate value is the sum of the {@code ncoeffF} terms described by the groups
     * within the supplied array. The inverse coefficients in {@code coeffI} are described the same
     * way with groups of {@code 2 + nout} elements, inputs and outputs transposed.
     *
     * @param nin the number of input coordinates
     * @param nout the number of output coordinates
     * @param ncoeffF the number of non-zero coefficients necessary to define the forward
     *     transformation of the ChebyMap. If zero is supplied, the forward transformation will be
     *     undefined
     * @param coeffF an array containing {@code ncoeffF*(2 + nin)} elements describing the forward
     *     coefficients; may be null if {@code ncoeffF} is zero
     * @param ncoeffI the number of non-zero coefficients necessary to define the inverse
     *     transformation of the ChebyMap. If zero is supplied, the inverse transformation will be
     *     undefined
     * @param coeffI an array containing {@code ncoeffI*(2 + nout)} elements describing the inverse
     *     coefficients; may be null if {@code ncoeffI} is zero
     * @param lbndF an array containing the lower bounds of the input bounding box within which the
     *     ChebyMap is defined, {@code nin} elements. It is not used if {@code ncoeffF} is zero, and
     *     so may be null
     * @param ubndF an array containing the upper bounds of the input bounding box, {@code nin}
     *     elements; not used if {@code ncoeffF} is zero
     * @param lbndI an array containing the lower bounds of the output bounding box within which the
     *     ChebyMap is defined, {@code nout} elements. It is not used if {@code ncoeffI} is zero,
     *     and so may be null
     * @param ubndI an array containing the upper bounds of the output bounding box, {@code nout}
     *     elements; not used if {@code ncoeffI} is zero
     * @throws AstException with status {@code AST__BADCI} if a coefficient names an output that
     *     does not exist, {@code AST__BADPW} if it has a negative power, {@code AST__NOBOX} if a
     *     bounds array that is used is null, {@code AST__DIMIN} if an array is too short, or {@code
     *     AST__BADBX} if a bounding box that is used has zero width on an axis
     */
    public ChebyMap(
            int nin,
            int nout,
            int ncoeffF,
            double[] coeffF,
            int ncoeffI,
            double[] coeffI,
            double[] lbndF,
            double[] ubndF,
            double[] lbndI,
            double[] ubndI) {
        super("ChebyMap", nin, nout, ncoeffF, coeffF, ncoeffI, coeffI);
        // C: a bounding box is needed for each direction that has coefficients (astInitChebyMap,
        // since d06e7d00).
        if (ncoeffF > 0 && (lbndF == null || ubndF == null)) {
            throw Ast.err(
                    AstException.AST__NOBOX,
                    "astInitChebyMap(ChebyMap): No input bounding box supplied, but the forward transformation is"
                            + " defined.");
        } else if (ncoeffI > 0 && (lbndI == null || ubndI == null)) {
            throw Ast.err(
                    AstException.AST__NOBOX,
                    "astInitChebyMap(ChebyMap): No output bounding box supplied, but the inverse transformation is"
                            + " defined.");
        }
        if (ncoeffF > 0) {
            double[][] so = normalisation(nin, lbndF, ubndF, "lbnd_f", "ubnd_f", "Input", "input");
            scaleF = so[0];
            offsetF = so[1];
        }
        if (ncoeffI > 0) {
            double[][] so = normalisation(nout, lbndI, ubndI, "lbnd_i", "ubnd_i", "Output", "output");
            scaleI = so[0];
            offsetI = so[1];
        }
    }

    /**
     * The scales and offsets C's {@code astInitChebyMap} computes to map the box {@code lbnd} to
     * {@code ubnd} of {@code naxes} axes onto [-1, 1], after the length checks jniast makes of its
     * arrays.
     */
    private static double[][] normalisation(
            int naxes, double[] lbnd, double[] ubnd, String lname, String uname, String space, String axis) {
        checkLength(lname, lbnd, naxes);
        checkLength(uname, ubnd, naxes);
        double[] scale = new double[naxes];
        double[] offset = new double[naxes];
        for (int i = 0; i < naxes; i++) {
            if (ubnd[i] != lbnd[i]) {
                scale[i] = 2.0 / (ubnd[i] - lbnd[i]);
                offset[i] = -(ubnd[i] + lbnd[i]) / (ubnd[i] - lbnd[i]);
            } else {
                throw Ast.err(
                        AstException.AST__BADBX,
                        "astInitChebyMap(ChebyMap): " + space + " bounding box has zero width on " + axis + " axis "
                                + (i + 1) + ".");
            }
        }
        return new double[][] {scale, offset};
    }

    /** An {@code AST__DIMIN} error if {@code values} has fewer than {@code naxes} elements. */
    private static void checkLength(String what, double[] values, int naxes) {
        if (values.length < naxes) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    "astChebyMap(ChebyMap): The " + what + " array holds " + values.length
                            + " values.\nThis should not be less than " + naxes + ".");
        }
    }

    /**
     * Loads a ChebyMap from its description, as C's {@code astLoadChebyMap} does: for each
     * transformation that has coefficients, the scales {@code FSCL<i>} and offsets {@code
     * FOFF<i>} of the inputs (forward) or {@code ISCL<i>} and {@code IOFF<i>} of the outputs
     * (inverse). A transformation with none of them is an ordinary polynomial; items of a
     * transformation without coefficients are not read.
     *
     * @throws AstException with status {@code AST__OBJIN} if a transformation has some of its
     *     scales and offsets but not all
     */
    ChebyMap(NativeNode node) {
        super(node);
        NativeNode part = node.section("ChebyMap");
        if (hasCoeffs(true)) {
            double[][] so = readNormalisation(part, createdNin(), "fscl", "foff", "forward");
            if (so != null) {
                scaleF = so[0];
                offsetF = so[1];
            }
        }
        if (hasCoeffs(false)) {
            double[][] so = readNormalisation(part, createdNout(), "iscl", "ioff", "inverse");
            if (so != null) {
                scaleI = so[0];
                offsetI = so[1];
            }
        }
    }

    /** One transformation's scales and offsets in {@link #ChebyMap(NativeNode)}, or null if none. */
    private static double[][] readNormalisation(NativeNode part, int naxes, String skey, String okey, String dir) {
        double[] scale = new double[naxes];
        double[] offset = new double[naxes];
        int ngood = 0;
        for (int i = 0; i < naxes; i++) {
            scale[i] = part.readDouble(skey + (i + 1), AST__BAD);
            if (scale[i] != AST__BAD) {
                ngood++;
            }
        }
        for (int i = 0; i < naxes; i++) {
            offset[i] = part.readDouble(okey + (i + 1), AST__BAD);
            if (offset[i] != AST__BAD) {
                ngood++;
            }
        }
        if (ngood == 0) {
            return null;
        }
        if (ngood != 2 * naxes) {
            throw Ast.err(
                    AstException.AST__OBJIN,
                    "astLoadChebyMap: insufficient scale and offset values for the " + dir
                            + " transformation in loaded ChebyMap.");
        }
        return new double[][] {scale, offset};
    }

    @Override
    String dumpComment() {
        return "Chebyshev polynomial transformation";
    }

    /**
     * Writes the ChebyMap's part of its description, as C's {@code Dump} (chebymap.c) does: the
     * scale and then the offset of each input of a forward transformation with a bounding box, and
     * of each output of an inverse one.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("PolyMap", "Polynomial transformation");
        writeArray(node, scaleF, "FSCL", "Scale factor on input ");
        writeArray(node, offsetF, "FOFF", "Offset on input ");
        writeArray(node, scaleI, "ISCL", "Scale factor on output ");
        writeArray(node, offsetI, "IOFF", "Offset on output ");
    }

    private static void writeArray(NativeNode node, double[] values, String key, String comment) {
        if (values != null) {
            for (int i = 0; i < values.length; i++) {
                node.writeDouble(key + (i + 1), true, true, values[i], comment + (i + 1));
            }
        }
    }

    /** Completes a copy as C's {@code Copy} (chebymap.c) does: the scales and offsets are copied. */
    @Override
    void deepCopy() {
        super.deepCopy();
        scaleF = scaleF == null ? null : scaleF.clone();
        offsetF = offsetF == null ? null : offsetF.clone();
        scaleI = scaleI == null ? null : scaleI.clone();
        offsetI = offsetI == null ? null : offsetI.clone();
    }

    /** The scales of the inputs of the ChebyMap as created onto [-1, 1], or null; not a copy. */
    double[] forwardScale() {
        return scaleF;
    }

    /** The offsets that go with {@link #forwardScale}, or null; not a copy. */
    double[] forwardOffset() {
        return offsetF;
    }

    // ------------------------------------------------------------------
    // The domain
    // ------------------------------------------------------------------

    /**
     * Returns the upper and lower limits of the box defining the domain of either the forward or
     * inverse transformation of a ChebyMap. These are the values that were supplied when the
     * ChebyMap was created.
     *
     * <p>If the requested transformation is undefined (i.e. no transformation coefficients were
     * specified when the ChebyMap was created), this method returns a box determined using the
     * {@link Mapping#mapBox} method on the opposite transformation, if the opposite transformation
     * is defined. If neither transformation has a box, the bounds are {@link #AST__BAD}.
     *
     * <p>The returned bounds are the positions at which the normalised coordinate on each axis is
     * -1 and +1, in that order, so a bounding box that was supplied with descending bounds is
     * returned descending. Each bound may differ from the value supplied when the ChebyMap was
     * created by a few units in the last place, since it is moved inwards where rounding would
     * otherwise put it outside the range over which the transformation can be evaluated. An axis
     * whose normalisation leaves no such position is returned as {@link #AST__BAD}.
     *
     * <p>The transformations are those of the ChebyMap as it stands: for an inverted ChebyMap the
     * domain of the forward transformation is the box given for the inverse transformation when it
     * was created, with one value for each of its outputs as created, which are the inverted
     * ChebyMap's inputs, and the domain of the inverse transformation is the box given for the
     * forward one.
     *
     * @param forward true if the domain of the ChebyMap's forward transformation is to be
     *     returned, false if the domain of the inverse transformation should be returned
     * @return two arrays, the lower bounds and the upper bounds of the domain, with one element
     *     for each input of the ChebyMap as it stands (if {@code forward} is true) or each output
     *     (if {@code forward} is false)
     * @throws AstException with the status of the error {@code mapBox} reports if the box of the
     *     opposite transformation cannot be mapped, as C reports it, although the C prologue says
     *     no error is reported
     */
    public double[][] chebyDomain(boolean forward) {
        double[] scale;
        double[] offset;
        int naxes;
        double[] scaleO;
        double[] offsetO;
        int naxesO;
        // C: the scale and offset arrays describe the original transformations, so their lengths
        // are the original numbers of inputs and outputs (chebymap.c ChebyDomain, since dc9e1037).
        if (forward != getInvert()) {
            scale = scaleF;
            offset = offsetF;
            naxes = createdNin();
            scaleO = scaleI;
            offsetO = offsetI;
            naxesO = createdNout();
        } else {
            scale = scaleI;
            offset = offsetI;
            naxes = createdNout();
            scaleO = scaleF;
            offsetO = offsetF;
            naxesO = createdNin();
        }
        double[] lbnd = new double[naxes];
        double[] ubnd = new double[naxes];
        if (scale != null && offset != null) {
            box(scale, offset, naxes, lbnd, ubnd);
        } else if (scaleO != null && offsetO != null) {
            // The other transformation's box, mapped by the direction opposite to the requested
            // one, relative to the ChebyMap as it stands.
            double[] lbndO = new double[naxesO];
            double[] ubndO = new double[naxesO];
            box(scaleO, offsetO, naxesO, lbndO, ubndO);
            for (int iax = 0; iax < naxes; iax++) {
                double[] b = MapBox.mapBox(this, lbndO, ubndO, !forward, iax, null, null);
                lbnd[iax] = b[0];
                ubnd[iax] = b[1];
            }
        } else {
            Arrays.fill(lbnd, AST__BAD);
            Arrays.fill(ubnd, AST__BAD);
        }
        return new double[][] {lbnd, ubnd};
    }

    /**
     * The box that the scales and offsets of {@code naxes} axes map onto [-1, 1], each axis by
     * {@link #axisBounds}, and bad where that finds none.
     */
    private static void box(double[] scale, double[] offset, int naxes, double[] lbnd, double[] ubnd) {
        for (int iax = 0; iax < naxes; iax++) {
            double[] b = axisBounds(scale[iax], offset[iax]);
            if (b != null) {
                lbnd[iax] = b[0];
                ubnd[iax] = b[1];
            } else {
                lbnd[iax] = AST__BAD;
                ubnd[iax] = AST__BAD;
            }
        }
    }

    /**
     * C's {@code AxisBounds} (chebymap.c, since {@code 38114d58}): the range of axis values over
     * which a Chebyshev series with the given normalisation can be evaluated, as the positions whose
     * normalised coordinates are -1 and +1, in that order, each moved inwards by {@link
     * #nudgeIntoDomain} if necessary so that it normalises within [-1, 1] without the allowance
     * {@link #clampRoundOff} makes, and the evaluator therefore accepts it. A negative scale
     * therefore gives a lower bound above the upper bound, the box having been supplied that way
     * round. Null if the normalisation describes no interval at all: a zero or non-finite scale or
     * offset, bounds that overflow, or bounds that cannot be moved to positions the evaluator
     * accepts. An interval holding a single representable value is returned as such.
     *
     * @return the two bounds, or null
     */
    static double[] axisBounds(double scale, double offset) {
        if (scale == 0.0 || !Double.isFinite(scale) || !Double.isFinite(offset)) {
            return null;
        }
        double a = (-1.0 - offset) / scale;
        double b = (1.0 - offset) / scale;
        if (!Double.isFinite(a) || !Double.isFinite(b)) {
            return null;
        }
        a = nudgeIntoDomain(a, b, scale, offset);
        b = nudgeIntoDomain(b, a, scale, offset);
        if (Math.abs(a * scale + offset) > 1.0) {
            return null;
        }
        if (Math.abs(b * scale + offset) > 1.0) {
            return null;
        }
        return new double[] {a, b};
    }

    /**
     * C's {@code NudgeIntoDomain} (chebymap.c): moves {@code bound} towards {@code towards}, one
     * representable value at a time, for as long as that reduces the magnitude of its normalised
     * coordinate {@code bound * scale + offset} while it lies outside [-1, +1]. Stopping as soon as
     * a step makes no improvement leaves the bound outside where no representable position is
     * evaluable, which the caller detects.
     */
    // The negated comparison is C's, which a NaN residual fails, ending the loop.
    @SuppressWarnings("PMD.LogicInversion")
    private static double nudgeIntoDomain(double bound, double towards, double scale, double offset) {
        double b = bound;
        double resid = Math.abs(b * scale + offset);
        while (resid > 1.0) {
            double next = Math.nextAfter(b, towards);
            if (next == b) {
                break;
            }
            double nresid = Math.abs(next * scale + offset);
            if (!(nresid < resid)) {
                break;
            }
            b = next;
            resid = nresid;
        }
        return b;
    }

    // ------------------------------------------------------------------
    // PolyMap overrides
    // ------------------------------------------------------------------

    /**
     * C's {@code GetNiterInverse} (chebymap.c, since {@code 96baf2aa}): a value that has been set is
     * returned unchanged; otherwise the default is ten for a ChebyMap whose forward transformation
     * has a Chebyshev normalisation, since the bounded iteration checks the final candidate after
     * the last update and gives a bad position when it runs out, and so needs more headroom than
     * PolyMap's unbounded algorithm, whose default of four an ordinary polynomial keeps.
     */
    @Override
    int getNiterInverse() {
        if (testNiterInverse() || scaleF == null) {
            return super.getNiterInverse();
        }
        // C: the bounded algorithm's default NiterInverse (chebymap.c GetNiterInverse).
        return 10;
    }

    /**
     * C's {@code PolyPowers} (chebymap.c): for a transformation with a bounding box, the Chebyshev
     * polynomials of the first kind of each input normalised into [-1, 1] by the box, {@code x' =
     * x * scale + offset}, in place of its powers, by the recurrence {@code Tn+1(x') = 2.x'.Tn(x') -
     * Tn-1(x')}. An input that is bad, or whose normalised value is outside [-1, 1] by more than
     * rounding ({@link #clampRoundOff}; a NaN is), has bad values above degree zero. A transformation without a box is an ordinary
     * polynomial, PolyMap's.
     */
    @Override
    boolean polyPowers(double[][] work, int[] maxPows, double[] input, boolean forward) {
        double[] scales = forward ? scaleF : scaleI;
        double[] offsets = forward ? offsetF : offsetI;
        if (scales == null) {
            return super.polyPowers(work, maxPows, input, forward);
        }
        boolean allGood = true;
        for (int coord = 0; coord < work.length; coord++) {
            double[] pwork = work[coord];
            pwork[0] = 1.0;
            int mp = maxPows[coord];
            double x = input[coord];
            boolean inside = false;
            if (x != AST__BAD) {
                x = clampRoundOff(x * scales[coord] + offsets[coord], offsets[coord]);
                inside = Math.abs(x) <= 1.0;
            }
            if (inside) {
                pwork[1] = x;
                for (int ip = 2; ip <= mp; ip++) {
                    pwork[ip] = 2.0 * x * pwork[ip - 1] - pwork[ip - 2];
                }
            } else {
                Arrays.fill(pwork, 1, mp + 1, AST__BAD);
                allGood &= mp == 0;
            }
        }
        return allGood;
    }

    /**
     * C's {@code PolyPowersBlock} (chebymap.c): {@link #polyPowers} for a block of points. A point
     * that is bad or outside the box on an axis whose polynomials are used is flagged.
     */
    @Override
    int polyPowersBlock(
            double[][][] rows, int[] maxPows, double[][] in, int start, int len, boolean forward, boolean[] redo) {
        double[] scales = forward ? scaleF : scaleI;
        double[] offsets = forward ? offsetF : offsetI;
        if (scales == null) {
            return super.polyPowersBlock(rows, maxPows, in, start, len, forward, redo);
        }
        int nredo = 0;
        for (int coord = 0; coord < rows.length; coord++) {
            int mp = maxPows[coord];
            if (mp == 0) {
                continue;
            }
            double[] x = in[coord];
            double scale = scales[coord];
            double offset = offsets[coord];
            double[] norm = rows[coord][1];
            for (int k = 0; k < len; k++) {
                norm[k] = x[start + k] * scale + offset;
            }
            for (int k = 0; k < len; k++) {
                boolean good = x[start + k] != AST__BAD;
                if (good && Math.abs(norm[k]) <= 1.0) {
                    continue;
                }
                norm[k] = clampRoundOff(norm[k], offset);
                if (good && Math.abs(norm[k]) <= 1.0) {
                    continue;
                }
                norm[k] = 0.0;
                if (!redo[k]) {
                    redo[k] = true;
                    nredo++;
                }
            }
            if (mp >= 2) {
                double[] row = rows[coord][2];
                for (int k = 0; k < len; k++) {
                    row[k] = 2.0 * norm[k] * norm[k] - 1.0;
                }
            }
            for (int ip = 3; ip <= mp; ip++) {
                nextOrder(rows[coord][ip], norm, rows[coord][ip - 1], rows[coord][ip - 2], len);
            }
        }
        return nredo;
    }

    /** The recurrence of {@link #polyPowers} for {@code len} points. */
    private static void nextOrder(double[] row, double[] x, double[] last, double[] lastButOne, int len) {
        for (int k = 0; k < len; k++) {
            row[k] = 2.0 * x[k] * last[k] - lastButOne[k];
        }
    }

    /**
     * The normalised coordinate {@code x}, or the end of [-1, 1] it lies just outside of if no more
     * than rounding put it there (C's {@code PolyPowers}, chebymap.c, since {@code 45bce9c9}). At an
     * end of the box the product of bound and scale is at most {@code 1 + |offset|} in magnitude, so
     * rounding it, and the stored scale and offset, can move the end outside the range, most of all
     * where the two terms nearly cancel. A position further out is left outside, so the series is
     * never evaluated beyond the range.
     */
    private static double clampRoundOff(double x, double offset) {
        double ax = Math.abs(x);
        // C: 2.0*DBL_EPSILON*( 1.0 + fabs( offset ) )
        if (ax > 1.0 && Double.isFinite(x) && ax - 1.0 <= 2.0 * DBL_EPSILON * (1.0 + Math.abs(offset))) {
            return Math.copySign(1.0, x);
        }
        return x;
    }

    /**
     * Makes a copy of this ChebyMap in which one transformation has been replaced by a Chebyshev
     * polynomial fitted to samples of the other, as {@link PolyMap#polyTran} does for a PolyMap.
     * The result is a ChebyMap, and the bounding box of its new transformation is the box the
     * sampled values span.
     *
     * <p>A null bounds array stands for the bounding box of the transformation sampled, drawn in
     * where needed so that every position sampled can be evaluated. Only a ChebyMap of one or two
     * axes can be fitted.
     *
     * @throws AstException with status {@code AST__NOBOX} if a bound is null and the transformation
     *     sampled has no bounding box or none that can be evaluated on an axis, or the errors of
     *     {@link PolyMap#polyTran}
     */
    // chebymap.c PolyTran. If both bounds are given they are used; otherwise, when the
    // transformation sampled has a bounding box, the box is rebuilt for every axis by axisBounds,
    // so that a bound used here always evaluates without bad values, each pair put in ascending
    // order (a ChebyMap's box may descend, and PolyMap's fit only samples the box; since
    // f0ca6396), and a bound that was given replaces the rebuilt one. The box has as many values as
    // the ChebyMap has axes (since 383732af), so a ChebyMap of three or more axes is refused by
    // PolyMap's fit with AST__BADNI with or without a box.
    @Override
    public PolyMap polyTran(boolean forward, double acc, double maxacc, int maxorder, double[] lbnd, double[] ubnd) {
        String word;
        double[] scale;
        double[] offset;
        int naxes;
        if (forward != getInvert()) {
            word = "inverse";
            scale = scaleI;
            offset = offsetI;
            naxes = createdNout();
        } else {
            word = "forward";
            scale = scaleF;
            offset = offsetF;
            naxes = createdNin();
        }
        double[] thisLbnd;
        double[] thisUbnd;
        if (lbnd != null && ubnd != null) {
            thisLbnd = lbnd;
            thisUbnd = ubnd;
        } else if (scale != null && offset != null) {
            thisLbnd = new double[naxes];
            thisUbnd = new double[naxes];
            for (int k = 0; k < naxes; k++) {
                double[] b = axisBounds(scale[k], offset[k]);
                if (b == null) {
                    throw Ast.err(
                            AstException.AST__NOBOX,
                            "astPolyTran(" + astClass() + "): The " + word
                                    + " transformation has no usable bounding box on axis " + (k + 1) + ".");
                }
                // C: AxisBounds keeps the orientation of the box, and a descending pair is put in
                // ascending order (chebymap.c PolyTran, since f0ca6396).
                if (b[0] > b[1]) {
                    thisLbnd[k] = b[1];
                    thisUbnd[k] = b[0];
                } else {
                    thisLbnd[k] = b[0];
                    thisUbnd[k] = b[1];
                }
            }
            if (lbnd != null) {
                thisLbnd = lbnd;
            }
            if (ubnd != null) {
                thisUbnd = ubnd;
            }
        } else {
            throw Ast.err(
                    AstException.AST__NOBOX,
                    "astPolyTran(" + astClass() + "): The " + word + " transformation is not a Chebyshev polynomial "
                            + "and therefore requires a user-supplied bounding box. But no "
                            + (lbnd == null ? "lower" : "upper") + " bounds were supplied. ");
        }
        return super.polyTran(forward, acc, maxacc, maxorder, thisLbnd, thisUbnd);
    }

    /**
     * C's {@code FitPoly1DInit} (chebymap.c): the bounding box of the transformation being
     * replaced becomes the range of the sampled values, as scale and offset onto [-1, 1], and the
     * values each coefficient multiplies are the Chebyshev polynomials of the normalised samples.
     * {@code scales[0]} is set to 1, since the ChebyMap applies the scaling itself.
     *
     * @throws AstException with status {@code AST__BADBX} if the sampled values have no range
     */
    @Override
    double[] fitPoly1DInit(boolean forward, double[][] table, int order, int nsamp, double[] scales) {
        double[] range = range(table[0], nsamp);
        double pmax = range[1] * scales[0];
        double pmin = range[0] * scales[0];
        if (pmax == pmin) {
            throw Ast.err(
                    AstException.AST__BADBX,
                    "astPolyTran(" + astClass() + "): New bounding box has zero width on axis 1.");
        }
        double scl = 2.0 / (pmax - pmin);
        double off = -(pmax + pmin) / (pmax - pmin);
        storeNormalisation(forward, new double[] {scl}, new double[] {off});
        double[] xp = chebyshevBasis(table[0], nsamp, order, scl, scales[0], off);
        scales[0] = 1.0;
        return xp;
    }

    /**
     * C's {@code FitPoly2DInit} (chebymap.c): as {@link #fitPoly1DInit} for each of the two inputs.
     *
     * @throws AstException with status {@code AST__BADBX} if the sampled values of either input
     *     have no range
     */
    @Override
    double[][] fitPoly2DInit(boolean forward, double[][] table, int order, int nsamp, double[] scales) {
        double[] rx = range(table[0], nsamp);
        double[] ry = range(table[1], nsamp);
        double pxmax = rx[1] * scales[0];
        double pxmin = rx[0] * scales[0];
        double pymax = ry[1] * scales[1];
        double pymin = ry[0] * scales[1];
        if (pxmax == pxmin || pymax == pymin) {
            throw Ast.err(
                    AstException.AST__BADBX,
                    "astPolyTran(" + astClass() + "): New bounding box has zero width on or both axes.");
        }
        double[] scl = {2.0 / (pxmax - pxmin), 2.0 / (pymax - pymin)};
        double[] off = {-(pxmax + pxmin) / (pxmax - pxmin), -(pymax + pymin) / (pymax - pymin)};
        storeNormalisation(forward, scl.clone(), off.clone());
        double[] xp1 = chebyshevBasis(table[0], nsamp, order, scl[0], scales[0], off[0]);
        double[] xp2 = chebyshevBasis(table[1], nsamp, order, scl[1], scales[1], off[1]);
        scales[0] = 1.0;
        scales[1] = 1.0;
        return new double[][] {xp1, xp2};
    }

    /**
     * The smallest and largest of the first {@code nsamp} values, found as C's {@code
     * FitPoly1DInit} finds them: a value above the largest so far is not compared with the
     * smallest.
     */
    private static double[] range(double[] v, int nsamp) {
        double min = v[0];
        double max = v[0];
        for (int k = 1; k < nsamp; k++) {
            if (v[k] > max) {
                max = v[k];
            } else if (v[k] < min) {
                min = v[k];
            }
        }
        return new double[] {min, max};
    }

    /**
     * The Chebyshev polynomials of degree 0 to {@code order - 1} of each of the {@code nsamp}
     * values normalised as {@code x * scl * scale + off}, sample by sample.
     */
    private static double[] chebyshevBasis(double[] v, int nsamp, int order, double scl, double scale, double off) {
        double[] xp = new double[nsamp * order];
        int k = 0;
        for (int i = 0; i < nsamp; i++) {
            double x = v[i] * scl * scale + off;
            xp[k] = 1.0;
            xp[k + 1] = x;
            for (int w = 2; w < order; w++) {
                xp[k + w] = 2.0 * x * xp[k + w - 1] - xp[k + w - 2];
            }
            k += order;
        }
        return xp;
    }

    /**
     * Stores the scales and offsets of the transformation {@code forward} replaces, of the
     * ChebyMap as it stands, as C's {@code FitPoly1DInit} and {@code FitPoly2DInit} store them.
     */
    private void storeNormalisation(boolean forward, double[] scale, double[] offset) {
        if (forward != getInvert()) {
            scaleF = scale;
            offsetF = offset;
        } else {
            scaleI = scale;
            offsetI = offset;
        }
    }

    // ------------------------------------------------------------------
    // The iterative inverse
    // ------------------------------------------------------------------

    /** C's {@code astISGOOD}: neither bad nor infinite nor NaN. */
    private static boolean isGood(double x) {
        return x != AST__BAD && Double.isFinite(x);
    }

    /** C's {@code astMAX}, which gives the second value when the comparison fails. */
    private static double cMax(double a, double b) {
        return a > b ? a : b;
    }

    /** C's {@code astMIN}, which gives the second value when the comparison fails. */
    private static double cMin(double a, double b) {
        return a < b ? a : b;
    }

    /**
     * C's {@code GetIterDomain} (chebymap.c): the bounds of each original input, from the forward
     * scales and offsets by {@link #axisBounds} whatever the Invert attribute, in ascending order on
     * each axis, which the iteration clips positions into; null for an ordinary polynomial forward
     * transformation, or if any axis has no interval holding a position the forward evaluator
     * accepts.
     *
     * @return the lower and the upper bounds, or null
     */
    private double[][] getIterDomain() {
        if (scaleF == null) {
            return null;
        }
        int nin = createdNin();
        double[] lbnd = new double[nin];
        double[] ubnd = new double[nin];
        for (int i = 0; i < nin; i++) {
            double[] b = axisBounds(scaleF[i], offsetF[i]);
            if (b == null) {
                return null;
            }
            lbnd[i] = cMin(b[0], b[1]);
            ubnd[i] = cMax(b[0], b[1]);
        }
        return new double[][] {lbnd, ubnd};
    }

    /**
     * C's {@code OutputScale} (chebymap.c): the sum of the absolute values of the forward
     * coefficients of original output {@code out} that are not bad, leaving out every term in which
     * each input has power zero. Each Chebyshev polynomial of positive order lies in [-1, 1] on the
     * box, so the output cannot vary by more than twice this across it; the constant term shifts
     * the output but not its slope, so a large one does not make a usable slope look negligible.
     */
    private double outputScale(int out, int nin) {
        double[] cof = forwardCoeffs()[out];
        int[][] pow = forwardPowers()[out];
        double result = 0.0;
        for (int ico = 0; ico < forwardCounts()[out]; ico++) {
            double c = cof[ico];
            if (c == AST__BAD) {
                continue;
            }
            for (int axis = 0; axis < nin; axis++) {
                if (pow[ico][axis] != 0) {
                    result += Math.abs(c);
                    break;
                }
            }
        }
        return result;
    }

    /**
     * A term of a derivative in {@link #getJacobian}: C's {@code ChebyDerivTerm}. It keeps the
     * orders of the term differentiated except on the axis differentiated, where it has {@code
     * degree}.
     */
    private static final class DerivTerm {
        final int[] powers;
        final int axis;
        final int degree;
        final int output;
        final double coeff;

        DerivTerm(int[] powers, int axis, int degree, int output, double coeff) {
            this.powers = powers;
            this.axis = axis;
            this.degree = degree;
            this.output = output;
            this.coeff = coeff;
        }

        /** The order on input {@code i}. */
        int order(int i) {
            return i == axis ? degree : powers[i];
        }
    }

    /**
     * C's {@code CompareDerivTerms} (chebymap.c): orders terms by output and then lexicographically
     * by their orders; terms that can be combined into one coefficient compare equal.
     */
    private static int compareDerivTerms(DerivTerm ta, DerivTerm tb) {
        if (ta.output != tb.output) {
            return ta.output < tb.output ? -1 : 1;
        }
        for (int i = 0; i < ta.powers.length; i++) {
            int pa = ta.order(i);
            int pb = tb.order(i);
            if (pa != pb) {
                return pa < pb ? -1 : 1;
            }
        }
        return 0;
    }

    /**
     * C's {@code GetJacobian} (chebymap.c, since {@code ea0b04f1} and {@code 1118dc8f}): one
     * ChebyMap for each original input whose forward transformation gives the derivatives of all
     * original outputs with respect to it, whatever the Invert attribute. The derivative of T_n is
     * the first-kind series of orders n-1, n-3, ... with coefficients 2n, except that the
     * coefficient of order zero is n, each also multiplied by the input's scale onto [-1, 1]; orders
     * on the other inputs are unchanged, and terms with equal outputs and orders are combined. Each
     * ChebyMap has the forward normalisation of this one, set directly rather than rebuilt from a
     * box, and IterInverse zero; a column with no terms is a single zero coefficient, so that it is
     * defined. An ordinary polynomial forward transformation has PolyMap's Jacobian. The array is
     * made on the first call and kept until the coefficients are replaced.
     *
     * <p>C sorts the terms with {@code qsort}, which need not keep the order of terms that compare
     * equal, and so the order in which three or more of them are summed; the sort here is stable,
     * as in the Rust port.
     *
     * @return one ChebyMap for each original input, or null if there is no forward transformation
     */
    @Override
    PolyMap[] getJacobian() {
        if (scaleF == null) {
            return super.getJacobian();
        }
        PolyMap[] cached = cachedJacobian();
        if (cached != null) {
            return cached;
        }
        int nin = createdNin();
        int nout = createdNout();
        int[] ncoeff = forwardCounts();
        if (ncoeff == null) {
            return null;
        }
        double[][] coeffF = forwardCoeffs();
        int[][][] powerF = forwardPowers();
        PolyMap[] jac = new PolyMap[nin];
        // C: the canonical box [-1, 1], whose normalisation is replaced by this ChebyMap's below
        // (chebymap.c GetJacobian, since 1118dc8f).
        double[] lbnd = new double[nin];
        double[] ubnd = new double[nin];
        Arrays.fill(lbnd, -1.0);
        Arrays.fill(ubnd, 1.0);
        for (int axis = 0; axis < nin; axis++) {
            List<DerivTerm> terms = new ArrayList<>();
            for (int out = 0; out < nout; out++) {
                for (int ico = 0; ico < ncoeff[out]; ico++) {
                    int n = powerF[out][ico][axis];
                    for (int degree = n - 1; degree >= 0; degree -= 2) {
                        double c = coeffF[out][ico];
                        if (c != AST__BAD) {
                            c *= scaleF[axis] * n * (degree != 0 ? 2.0 : 1.0);
                        }
                        terms.add(new DerivTerm(powerF[out][ico], axis, degree, out + 1, c));
                    }
                }
            }
            terms.sort(ChebyMap::compareDerivTerms);
            double[] coeffs = new double[Math.max(terms.size(), 1) * (nin + 2)];
            int nco = 0;
            int pc = 0;
            for (int it = 0; it < terms.size(); it++) {
                DerivTerm term = terms.get(it);
                if (it > 0 && compareDerivTerms(term, terms.get(it - 1)) == 0) {
                    coeffs[pc] = coeffs[pc] == AST__BAD || term.coeff == AST__BAD ? AST__BAD : coeffs[pc] + term.coeff;
                } else {
                    pc = nco++ * (nin + 2);
                    coeffs[pc] = term.coeff;
                    coeffs[pc + 1] = term.output;
                    for (int i = 0; i < nin; i++) {
                        coeffs[pc + i + 2] = term.order(i);
                    }
                }
            }
            // C: no terms means a defined zero column, not an undefined transformation.
            if (nco == 0) {
                nco = 1;
                coeffs[1] = 1.0;
            }
            ChebyMap deriv = new ChebyMap(nin, nout, nco, coeffs, 0, null, lbnd, ubnd, null, null);
            deriv.setIterInverse(false);
            deriv.scaleF = scaleF.clone();
            deriv.offsetF = offsetF.clone();
            jac[axis] = deriv;
        }
        cacheJacobian(jac);
        return jac;
    }

    /**
     * C's {@code LinearGuess} (chebymap.c, since {@code 3e860a93}): a Mapping whose inverse gives
     * {@link #iterInverse} its initial positions, for the original forward transformation whatever
     * the Invert attribute. It is first the affine approximation of the whole forward transformation
     * at the centre of the box, from its value and its Jacobian there; if that cannot give a finite
     * seed, or has a row whose slope is negligible against {@link #outputScale} ({@link
     * #SINGULAR_SLOPE}), the constant and linear Chebyshev terms with their normalisation are tried;
     * if neither is usable, a PermMap whose inverse gives the centre of the box. The affine Mapping
     * is {@code ShiftMap(-centre)}, the MatrixMap and {@code ShiftMap(value)} in series, the shifts
     * kept apart so that a large {@code J.centre} is not subtracted from the value when the box is
     * far from the origin. Clipping the seeds into the box is for the caller. An ordinary polynomial
     * forward transformation has PolyMap's guess. The Mapping is made on the first call and kept
     * until the coefficients are replaced.
     *
     * @return the Mapping, or null if the forward transformation is undefined or the numbers of
     *     inputs and outputs differ
     */
    @Override
    Mapping linearGuess() {
        if (scaleF == null) {
            return super.linearGuess();
        }
        Mapping cached = cachedLinearGuess();
        if (cached != null) {
            return cached;
        }
        int nin = createdNin();
        int[] ncoeff = forwardCounts();
        if (nin != createdNout() || ncoeff == null) {
            return null;
        }
        double[][] coeffF = forwardCoeffs();
        int[][][] powerF = forwardPowers();
        PolyMap[] jac = getJacobian();
        double[] center = new double[nin];
        for (int i = 0; i < nin; i++) {
            center[i] = -offsetF[i] / scaleF[i];
        }
        double[][] centerPt = new double[nin][];
        for (int i = 0; i < nin; i++) {
            centerPt[i] = new double[] {center[i]};
        }
        double[][] pt = new double[nin][1];
        transformInto(centerPt, 1, !getInvert(), pt);
        double[] value = new double[nin];
        for (int i = 0; i < nin; i++) {
            value[i] = pt[i][0];
        }
        double[] matrix = new double[nin * nin];
        for (int j = 0; j < nin; j++) {
            jac[j].transformInto(centerPt, 1, true, pt);
            for (int i = 0; i < nin; i++) {
                matrix[i * nin + j] = pt[i][0];
            }
        }

        Mapping mm = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) {
                Arrays.fill(matrix, 0.0);
                Arrays.fill(value, 0.0);
                for (int out = 0; out < nin; out++) {
                    for (int ico = 0; ico < ncoeff[out]; ico++) {
                        int axis = -1;
                        int order = 0;
                        for (int j = 0; j < nin; j++) {
                            int p = powerF[out][ico][j];
                            if (p != 0) {
                                if (axis >= 0 || p != 1) {
                                    order = 2;
                                    break;
                                }
                                axis = j;
                                order = 1;
                            }
                        }
                        double c = coeffF[out][ico];
                        if (order == 0) {
                            value[out] += c;
                        } else if (order == 1) {
                            matrix[out * nin + axis] += c * scaleF[axis];
                            value[out] += c * (scaleF[axis] * center[axis] + offsetF[axis]);
                        }
                    }
                }
            }
            boolean valid = true;
            for (int i = 0; i < nin; i++) {
                if (value[i] == AST__BAD || !Double.isFinite(value[i])) {
                    valid = false;
                }
                double rownorm = 0.0;
                for (int j = 0; j < nin; j++) {
                    double c = matrix[i * nin + j];
                    if (c == AST__BAD || !Double.isFinite(c)) {
                        valid = false;
                    }
                    rownorm += Math.abs(c) / Math.abs(scaleF[j]);
                }
                // The row gives the change in output i for a move of one half-width along each
                // input; one negligible against the bound on the variation of that output
                // describes an output this approximation cannot invert.
                if (rownorm <= SINGULAR_SLOPE * outputScale(i, nin)) {
                    valid = false;
                }
            }
            if (valid) {
                MatrixMap m = new MatrixMap(nin, nin, MatrixMap.FULL, matrix);
                if (m.getTranInverse()) {
                    // A diagonal MatrixMap can advertise an inverse but give bad values for a
                    // zero diagonal element, so check that its inverse gives a seed.
                    double[][] valuePt = new double[nin][];
                    for (int i = 0; i < nin; i++) {
                        valuePt[i] = new double[] {value[i]};
                    }
                    m.transformInto(valuePt, 1, false, pt);
                    for (int i = 0; i < nin; i++) {
                        if (pt[i][0] == AST__BAD || !Double.isFinite(pt[i][0])) {
                            valid = false;
                        }
                    }
                    if (valid) {
                        mm = m;
                        break;
                    }
                }
            }
        }

        Mapping result;
        if (mm != null) {
            double[] shift = new double[nin];
            for (int i = 0; i < nin; i++) {
                shift[i] = -center[i];
            }
            Mapping tmp = new CmpMap(new ShiftMap(shift), mm, true);
            result = new CmpMap(tmp, new ShiftMap(value), true);
        } else {
            int[] inperm = new int[nin];
            for (int i = 0; i < nin; i++) {
                inperm[i] = -i - 1;
            }
            result = new PermMap(nin, inperm, nin, null, center);
        }
        cacheLinearGuess(result);
        return result;
    }

    /**
     * C's {@code IterInverse} (chebymap.c, since {@code cda4a848}): the original inverse
     * transformation of {@code npoint} positions in {@code target} (original outputs) into {@code
     * result} (original inputs), by Newton's method confined to the forward bounding box, whatever
     * the Invert attribute. The seeds are the inverse transformation of {@link #linearGuess},
     * clipped into the box. Each correction is measured in half-widths of the box, each residual is
     * divided by its Jacobian row's norm in those units, and {@link #iterSteps} halves a correction
     * until it reduces the residual. A position has converged when the correction and the scaled
     * residual are both within TolInverse, and then the correction is applied, clipped into the box,
     * so the position is accurate to about the square of TolInverse; an exactly zero residual
     * converges at once. After NiterInverse updates the final candidate is checked once more.
     *
     * <p>A position whose Jacobian is singular is moved once by a quarter of each half-width,
     * upward unless that would leave the box, before it is declared unsolved: a series with no odd
     * terms has zero slope at the centre of the box, where {@link #linearGuess} then seeds every
     * target, and its targets have solutions in symmetric pairs, of which the upward move selects
     * the upper. Singularity is judged against {@link #outputScale} ({@link #SINGULAR_SLOPE}) as well
     * as by the equation solver, since rounding can leave the centre a slope of order 1e-17 on a
     * box that is not symmetric about zero.
     *
     * <p>A position still unsolved, one whose target has a bad or non-finite coordinate, and one
     * whose Jacobian stays singular are bad, without an error. An ordinary polynomial forward
     * transformation has PolyMap's unbounded algorithm; a Chebyshev series whose box holds no
     * position the forward evaluator accepts gives bad positions everywhere.
     *
     * @throws AstException with status {@code AST__INTER} if the numbers of inputs and outputs
     *     differ
     */
    @Override
    void iterInverse(double[][] target, int npoint, double[][] result) {
        int ncoord = getNin();
        if (ncoord != getNout()) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astTransform(" + astClass() + "): Supplied " + astClass() + " has unequal numbers of inputs "
                            + "and outputs and therefore an iterative inverse cannot be used (internal AST "
                            + "Programming error).");
        }
        if (scaleF == null) {
            super.iterInverse(target, npoint, result);
            return;
        }
        double[][] res = result.length == ncoord ? result : Arrays.copyOf(result, ncoord);
        double[][] domain = getIterDomain();
        if (domain == null) {
            for (int icoord = 0; icoord < ncoord; icoord++) {
                Arrays.fill(res[icoord], 0, npoint, AST__BAD);
            }
            return;
        }
        double[] lbnd = domain[0];
        double[] ubnd = domain[1];
        PolyMap[] jacob = getJacobian();
        double[] width = new double[ncoord];
        double[] scale = new double[ncoord];
        double[] outscale = new double[ncoord];
        for (int irow = 0; irow < ncoord; irow++) {
            outscale[irow] = outputScale(irow, ncoord);
        }
        double[][] work = new double[ncoord][npoint];
        boolean fwd = !getInvert();
        double[][][] psJac = new double[ncoord][ncoord][npoint];
        boolean[] flags = new boolean[npoint];
        boolean[] nudged = new boolean[npoint];
        double[] mat = new double[ncoord * ncoord];
        double[] vec = new double[ncoord];
        BatchSteps batch = new BatchSteps(npoint, ncoord);

        linearGuess().transformInto(target, npoint, false, res);
        int maxiter = getNiterInverse();
        double tol = getTolInverse();
        int[] nconv = {0};
        // The positions whose forward value at the top of the next iteration cannot be taken from
        // the trial of the last.
        int stale = 0;

        // The iteration controls are validated by their setters, so only the box is checked here;
        // every seed is then clipped into it. A position with a bad or non-finite target, or an
        // unusable box, is resolved at once as bad.
        boolean boxValid = true;
        for (int icoord = 0; icoord < ncoord; icoord++) {
            width[icoord] = 0.5 * ubnd[icoord] - 0.5 * lbnd[icoord];
            if (!Double.isFinite(lbnd[icoord])
                    || !Double.isFinite(ubnd[icoord])
                    || !Double.isFinite(width[icoord])
                    || width[icoord] <= 0.0) {
                boxValid = false;
            }
        }
        for (int ipoint = 0; ipoint < npoint; ipoint++) {
            boolean good = boxValid;
            for (int icoord = 0; icoord < ncoord; icoord++) {
                if (!isGood(target[icoord][ipoint])) {
                    good = false;
                }
                double xx = res[icoord][ipoint];
                if (!isGood(xx)) {
                    xx = 0.5 * lbnd[icoord] + 0.5 * ubnd[icoord];
                }
                res[icoord][ipoint] = cMax(lbnd[icoord], cMin(ubnd[icoord], xx));
            }
            if (!good) {
                markUnsolved(res, ncoord, ipoint, flags, nconv);
            }
        }

        // Newton iterations until every position is resolved or NiterInverse updates have been
        // made; the final pass only checks the last candidate.
        for (int iter = 0; iter <= maxiter && nconv[0] < npoint; iter++) {
            // The forward values of the current positions. Every position still iterating was
            // either just stepped, whose forward value iterSteps recorded, or nudged, which needs
            // the whole batch evaluated again, as does the first iteration.
            if (iter == 0 || stale > 0) {
                transformInto(res, npoint, fwd, work);
                stale = 0;
            }
            // The offsets from the forward values to the targets.
            for (int icoord = 0; icoord < ncoord; icoord++) {
                double[] pa = target[icoord];
                double[] pb = work[icoord];
                for (int ipoint = 0; ipoint < npoint; ipoint++) {
                    if (pa[ipoint] != AST__BAD && pb[ipoint] != AST__BAD) {
                        pb[ipoint] = pa[ipoint] - pb[ipoint];
                    } else {
                        pb[ipoint] = AST__BAD;
                    }
                }
            }
            // The Jacobian at the current positions.
            for (int icoord = 0; icoord < ncoord; icoord++) {
                jacob[icoord].transformInto(res, npoint, true, psJac[icoord]);
            }

            // Solve Dy = J.Dx for each position not yet resolved.
            for (int ipoint = 0; ipoint < npoint; ipoint++) {
                if (flags[ipoint]) {
                    continue;
                }
                for (int irow = 0; irow < ncoord; irow++) {
                    for (int icol = 0; icol < ncoord; icol++) {
                        mat[irow * ncoord + icol] = psJac[icol][irow][ipoint];
                    }
                    vec[irow] = work[irow][ipoint];
                }

                // The residual is checked before the Jacobian: an exact solution is usable even at
                // a singular point. Bad values never reach the equation solver.
                boolean sing = false;
                double norm = 0.0;
                boolean valid = true;
                boolean exact = true;
                for (int irow = 0; irow < ncoord; irow++) {
                    if (!isGood(vec[irow])) {
                        valid = false;
                    }
                    if (vec[irow] != 0.0) {
                        exact = false;
                    }
                }
                if (valid && exact) {
                    flags[ipoint] = true;
                    nconv[0]++;
                    continue;
                }

                // Solve for steps in half-widths, each equation divided by its Jacobian row's norm
                // so that the singularity and residual tests do not depend on the units. A row
                // negligible against the bound on its output is singular whatever the solver
                // would make of it: normalised it would give a step far outside the box.
                for (int irow = 0; irow < ncoord; irow++) {
                    scale[irow] = 0.0;
                    for (int icol = 0; icol < ncoord; icol++) {
                        int k = irow * ncoord + icol;
                        if (!isGood(mat[k])) {
                            valid = false;
                        }
                        mat[k] *= width[icol];
                        scale[irow] += Math.abs(mat[k]);
                    }
                    if (!Double.isFinite(scale[irow])) {
                        valid = false;
                    }
                    if (scale[irow] <= SINGULAR_SLOPE * outscale[irow]) {
                        sing = true;
                    }
                    if (scale[irow] > 0.0) {
                        for (int icol = 0; icol < ncoord; icol++) {
                            mat[irow * ncoord + icol] /= scale[irow];
                        }
                        vec[irow] /= scale[irow];
                    }
                    if (!Double.isFinite(vec[irow])) {
                        valid = false;
                    }
                    norm = cMax(norm, Math.abs(vec[irow]));
                }
                if (!valid) {
                    sing = true;
                }
                if (!sing) {
                    sing = !MtrSolve.mtrSolveVec(ncoord, mat, vec);
                }

                if (sing) {
                    // Move once off the stationary point, upward unless that leaves the box, and
                    // evaluate the forward transformation there next time; this needs an update
                    // still to come. Comparing the room on each side instead would be a tie at the
                    // exact centre broken only by rounding, which a fused multiply-add can flip.
                    if (!nudged[ipoint] && iter < maxiter) {
                        nudged[ipoint] = true;
                        stale++;
                        for (int icoord = 0; icoord < ncoord; icoord++) {
                            double xx = res[icoord][ipoint];
                            // C: a quarter of the half-width (chebymap.c IterInverse, since
                            // 90e3ecd2 and 1fe98185).
                            if (xx + 0.25 * width[icoord] <= ubnd[icoord]) {
                                xx += 0.25 * width[icoord];
                            } else {
                                xx -= 0.25 * width[icoord];
                            }
                            res[icoord][ipoint] = xx;
                        }
                    } else {
                        markUnsolved(res, ncoord, ipoint, flags, nconv);
                    }
                } else {
                    // Converged, out of updates, or in need of a step?
                    boolean finite = true;
                    double stepnorm = 0.0;
                    for (int icoord = 0; icoord < ncoord; icoord++) {
                        if (!Double.isFinite(vec[icoord])) {
                            finite = false;
                        }
                        stepnorm = cMax(stepnorm, Math.abs(vec[icoord]));
                    }
                    if (finite && stepnorm <= tol && norm <= tol) {
                        // Apply the converged correction (since 44342e17).
                        for (int icoord = 0; icoord < ncoord; icoord++) {
                            double xx = res[icoord][ipoint] + vec[icoord] * width[icoord];
                            res[icoord][ipoint] = cMax(lbnd[icoord], cMin(ubnd[icoord], xx));
                        }
                        flags[ipoint] = true;
                        nconv[0]++;
                    } else if (!finite || iter == maxiter) {
                        markUnsolved(res, ncoord, ipoint, flags, nconv);
                    } else {
                        // Defer the backtracking, so that all the positions looking for a step
                        // share one evaluation of the forward transformation at each trial size.
                        for (int icoord = 0; icoord < ncoord; icoord++) {
                            batch.steps[ipoint * ncoord + icoord] = vec[icoord];
                            batch.scales[ipoint * ncoord + icoord] = scale[icoord];
                        }
                        batch.norms[ipoint] = norm;
                        batch.stepping[ipoint] = true;
                    }
                }
            }

            iterSteps(batch, res, target, work, lbnd, ubnd, width, flags, nconv);
        }
    }

    /**
     * The deferred Newton updates of one iteration of {@link #iterInverse}: for each position, its
     * correction in half-widths ({@code steps}) and its residual scales ({@code scales}), both
     * indexed as {@code [point * ncoord + axis]}, the largest scaled residual at its current
     * position ({@code norms}), and whether it is to be stepped ({@code stepping}).
     */
    private static final class BatchSteps {
        final double[] steps;
        final double[] scales;
        final double[] norms;
        final boolean[] stepping;

        BatchSteps(int npoint, int ncoord) {
            steps = new double[npoint * ncoord];
            scales = new double[npoint * ncoord];
            norms = new double[npoint];
            stepping = new boolean[npoint];
        }
    }

    /**
     * C's {@code MarkUnsolved} (chebymap.c): makes every coordinate of position {@code ipoint} bad
     * and records it as resolved.
     */
    private static void markUnsolved(double[][] inputs, int ncoord, int ipoint, boolean[] flags, int[] nconv) {
        for (int i = 0; i < ncoord; i++) {
            inputs[i][ipoint] = AST__BAD;
        }
        flags[ipoint] = true;
        nconv[0]++;
    }

    /**
     * C's {@code IterSteps} (chebymap.c, since {@code 4e1e7f06}): one bounded Newton update of each
     * position {@code batch} marks as stepping. The full correction is tried first and then
     * successive halvings, at most 32 trials, each trial position projected into the box; a trial is
     * accepted when its forward values and scaled residuals are finite (a zero scale requiring a
     * zero residual) and its largest scaled residual is below the position's norm. An accepted trial
     * replaces the position and its forward value is stored in {@code work}, so that it need not be
     * evaluated again. A position whose trial is the position it holds cannot be improved by a
     * smaller correction, and one with no acceptable trial, is unsolved. All the positions still
     * searching at a trial size are evaluated in one call of the forward transformation; every
     * stepping flag is clear on return.
     */
    private void iterSteps(
            BatchSteps batch,
            double[][] inputs,
            double[][] outputs,
            double[][] work,
            double[] lbnd,
            double[] ubnd,
            double[] width,
            boolean[] flags,
            int[] nconv) {
        int ncoord = inputs.length;
        int npoint = flags.length;
        boolean[] stepping = batch.stepping;
        int nsearch = 0;
        for (int ipoint = 0; ipoint < npoint; ipoint++) {
            if (stepping[ipoint]) {
                nsearch++;
            }
        }
        if (nsearch == 0) {
            return;
        }
        int[] index = new int[nsearch];
        boolean fwd = !getInvert();
        // The trial positions and their forward values, sized for the largest batch.
        double[][] x = new double[ncoord][nsearch];
        double[][] y = new double[ncoord][nsearch];

        double alpha = 1.0;
        for (int backtrack = 0; backtrack < MAX_BACKTRACK && nsearch > 0; backtrack++, alpha *= 0.5) {
            int ntrial = 0;
            for (int ipoint = 0; ipoint < npoint; ipoint++) {
                if (!stepping[ipoint]) {
                    continue;
                }
                boolean changed = false;
                for (int i = 0; i < ncoord; i++) {
                    double value = inputs[i][ipoint] + alpha * batch.steps[ipoint * ncoord + i] * width[i];
                    value = cMax(lbnd[i], cMin(ubnd[i], value));
                    x[i][ntrial] = value;
                    if (value != inputs[i][ipoint]) {
                        changed = true;
                    }
                }
                if (changed) {
                    index[ntrial++] = ipoint;
                } else {
                    markUnsolved(inputs, ncoord, ipoint, flags, nconv);
                    stepping[ipoint] = false;
                    nsearch--;
                }
            }
            if (ntrial > 0) {
                transformInto(x, ntrial, fwd, y);
            }
            // Accept each trial that reduces the scaled residual.
            for (int jpoint = 0; jpoint < ntrial; jpoint++) {
                int ipoint = index[jpoint];
                boolean valid = true;
                double newnorm = 0.0;
                for (int i = 0; i < ncoord; i++) {
                    double value = y[i][jpoint];
                    if (!isGood(value)) {
                        valid = false;
                        break;
                    }
                    double s = batch.scales[ipoint * ncoord + i];
                    double residual = Math.abs(outputs[i][ipoint] - value);
                    if (s > 0.0) {
                        residual /= s;
                    }
                    if (!Double.isFinite(residual) || (s == 0.0 && residual != 0.0)) {
                        valid = false;
                        break;
                    }
                    newnorm = cMax(newnorm, residual);
                }
                if (valid && newnorm < batch.norms[ipoint]) {
                    for (int i = 0; i < ncoord; i++) {
                        inputs[i][ipoint] = x[i][jpoint];
                    }
                    for (int i = 0; i < ncoord; i++) {
                        work[i][ipoint] = y[i][jpoint];
                    }
                    stepping[ipoint] = false;
                    nsearch--;
                }
            }
        }

        // A position that exhausted the trials has no acceptable step.
        for (int ipoint = 0; ipoint < npoint; ipoint++) {
            if (stepping[ipoint]) {
                markUnsolved(inputs, ncoord, ipoint, flags, nconv);
                stepping[ipoint] = false;
            }
        }
    }

    // ------------------------------------------------------------------
    // Equality
    // ------------------------------------------------------------------

    /**
     * chebymap.c {@code Equal}: PolyMap's comparison and then, if {@code that} is a ChebyMap, the
     * scales and offsets of both transformations, each absent in both or equal to within {@code
     * astEQUAL}. A PolyMap that is not a ChebyMap is compared by PolyMap's comparison alone, as C
     * compares it.
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!super.equalTo(that)) {
            return false;
        }
        if (!(that instanceof ChebyMap)) {
            return true;
        }
        ChebyMap other = (ChebyMap) that;
        return sameNormalisation(scaleF, other.scaleF, offsetF, other.offsetF, createdNin())
                && sameNormalisation(scaleI, other.scaleI, offsetI, other.offsetI, createdNout());
    }

    private static boolean sameNormalisation(double[] s1, double[] s2, double[] o1, double[] o2, int naxes) {
        if (s1 != null && s2 != null && o1 != null && o2 != null) {
            for (int i = 0; i < naxes; i++) {
                if (!MappingHelpers.astEqual(s1[i], s2[i]) || !MappingHelpers.astEqual(o1[i], o2[i])) {
                    return false;
                }
            }
            return true;
        }
        return s1 == null && s2 == null && o1 == null && o2 == null;
    }
}
