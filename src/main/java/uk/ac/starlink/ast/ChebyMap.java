package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Objects;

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
 * <p>The forward and inverse transformations are defined independently by separate sets of
 * coefficients, supplied when the ChebyMap is created. If no coefficients are supplied to define
 * the inverse transformation, an iterative inverse is not available, so the ChebyMap has no
 * inverse transformation; C's {@code astPolyTran}, which fits one, is not part of this class's
 * public interface.
 *
 * <p>The ChebyMap class does not define any new attributes beyond those which are applicable to
 * all PolyMaps. A ChebyMap never uses an iterative inverse: its IterInverse attribute is always
 * zero, and setting or clearing it has no effect on the transformation.
 *
 * <p>A transformation whose coefficients were read from a description without a bounding box is
 * an ordinary polynomial of its inputs, as in a PolyMap.
 *
 * <p>Ported from C {@code chebymap.c}, with Rust {@code mappings/chebymap.rs} as a guide. As in
 * C, the class extends PolyMap, which holds the coefficients and transforms with the values of the
 * Chebyshev polynomials in place of the powers of the inputs; the bounding box of each
 * transformation is kept as the scale and offset that map it onto [-1, 1].
 */
public class ChebyMap extends PolyMap {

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
     * @throws NullPointerException if a bounds array that is used is null
     * @throws AstException with status {@code AST__BADCI} if a coefficient names an output that
     *     does not exist, {@code AST__BADPW} if it has a negative power, {@code AST__DIMIN} if an
     *     array is too short, or {@code AST__BADBX} if a bounding box that is used has zero width on
     *     an axis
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
     * {@code ubnd} of {@code naxes} axes onto [-1, 1], after the checks jniast makes of its arrays.
     */
    private static double[][] normalisation(
            int naxes, double[] lbnd, double[] ubnd, String lname, String uname, String space, String axis) {
        Objects.requireNonNull(lbnd, lname);
        Objects.requireNonNull(ubnd, uname);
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
     * is defined. If neither transformation has a box, the bounds are {@link #AST__BAD}, as is any
     * bound of an axis whose scale onto [-1, 1] is zero.
     *
     * <p>The transformations are those of the ChebyMap as it stands: for an inverted ChebyMap the
     * domain of the forward transformation is the box given for the inverse transformation when it
     * was created, with one value for each of its outputs as created, which are the inverted
     * ChebyMap's inputs, and the domain of the inverse transformation is the box given for the
     * forward one. C takes the number of axes from the ChebyMap as it stands but paired with the
     * box as created, so for an inverted ChebyMap with different numbers of inputs and outputs it
     * reads beyond the box or fills too few axes (docs/c-library-bugs.md); here each box has its
     * own number of axes.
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
        // The box C chooses for each direction and Invert value, with the number of axes of that
        // box, the inputs or outputs of the ChebyMap as created, where C takes the number of
        // inputs or outputs of the ChebyMap as it stands.
        if (forward != getInvert()) {
            scale = scaleF;
            offset = offsetF;
            naxes = createdNin();
            scaleO = scaleI;
            offsetO = offsetI;
        } else {
            scale = scaleI;
            offset = offsetI;
            naxes = createdNout();
            scaleO = scaleF;
            offsetO = offsetF;
        }
        double[] lbnd = new double[naxes];
        double[] ubnd = new double[naxes];
        if (scale != null && offset != null) {
            box(scale, offset, naxes, lbnd, ubnd);
        } else if (scaleO != null && offsetO != null) {
            // The other transformation's box, mapped by the direction opposite to the requested
            // one, relative to the ChebyMap as it stands.
            int naxesO = scaleO.length;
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

    /** The box that the scales and offsets of {@code naxes} axes map onto [-1, 1]. */
    private static void box(double[] scale, double[] offset, int naxes, double[] lbnd, double[] ubnd) {
        for (int iax = 0; iax < naxes; iax++) {
            if (scale[iax] != 0.0) {
                lbnd[iax] = (-1.0 - offset[iax]) / scale[iax];
                ubnd[iax] = (1.0 - offset[iax]) / scale[iax];
            } else {
                lbnd[iax] = AST__BAD;
                ubnd[iax] = AST__BAD;
            }
        }
    }

    // ------------------------------------------------------------------
    // PolyMap overrides
    // ------------------------------------------------------------------

    /** C's {@code GetIterInverse} (chebymap.c): always false, whatever the attribute holds. */
    @Override
    boolean getIterInverse() {
        return false;
    }

    /**
     * C's {@code PolyPowers} (chebymap.c): for a transformation with a bounding box, the Chebyshev
     * polynomials of the first kind of each input normalised into [-1, 1] by the box, {@code x' =
     * x * scale + offset}, in place of its powers, by the recurrence {@code Tn+1(x') = 2.x'.Tn(x') -
     * Tn-1(x')}. An input that is bad, or whose normalised value is outside [-1, 1] (a NaN among
     * them), has bad values above degree zero. A transformation without a box is an ordinary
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
                x = x * scales[coord] + offsets[coord];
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

    /** The values {@link #polyPowers} gives are not plain powers. */
    @Override
    boolean isMonomial() {
        return false;
    }

    /**
     * C's {@code PolyTran} (chebymap.c): as PolyMap's, with the box sampled defaulting to the
     * bounding box of the transformation sampled when {@code lbnd} or {@code ubnd} is null. The
     * result is a ChebyMap whose new transformation is a Chebyshev polynomial over the box the
     * sampled values span, which becomes its bounding box.
     *
     * <p>As in C, if both bounds are given they are used; otherwise, when the transformation
     * sampled has a bounding box, the box is rebuilt for every axis, each pair put in ascending
     * order (a ChebyMap's box may descend, and PolyMap's fit only samples the box; since {@code
     * f0ca6396}), and a bound that was given replaces the rebuilt one. The box has as many values
     * as the ChebyMap has axes (since {@code 383732af}), so a ChebyMap of three or more axes is
     * refused by PolyMap's fit with {@code AST__BADNI} with or without a box.
     *
     * @throws AstException with status {@code AST__NOBOX} if a bound is null and the transformation
     *     sampled has no bounding box, or the errors of PolyMap's
     */
    @Override
    // The loop computes and orders the bounds, which PMD mistakes for a copy.
    @SuppressWarnings("PMD.AvoidArrayLoops")
    PolyMap polyTran(boolean forward, double acc, double maxacc, int maxorder, double[] lbnd, double[] ubnd) {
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
            // The positions whose normalised values are -1 and +1. C rebuilds them through
            // AxisBounds, which also moves a bound inwards to one the evaluator accepts and reports
            // AST__NOBOX for an axis whose normalisation describes no interval.
            for (int k = 0; k < naxes; k++) {
                thisLbnd[k] = (-1.0 - offset[k]) / scale[k];
                thisUbnd[k] = (1.0 - offset[k]) / scale[k];
                // C: a descending pair is put in ascending order (chebymap.c PolyTran, since
                // f0ca6396).
                if (thisLbnd[k] > thisUbnd[k]) {
                    double dtmp = thisLbnd[k];
                    thisLbnd[k] = thisUbnd[k];
                    thisUbnd[k] = dtmp;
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
