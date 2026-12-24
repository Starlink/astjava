package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * A linear Mapping which transforms a rectangular window in one coordinate system into a similar
 * window in another coordinate system by scaling and shifting each axis, the window edges being
 * parallel to the coordinate axes. The forward transformation of axis {@code i} is {@code
 * output = shift[i] + scale[i] * input}.
 *
 * <p>A WinMap is specified by the coordinates of two opposite corners, A and B, of the window in
 * both the input and output coordinate systems. An axis on which the two input corners coincide,
 * or on which any corner is bad, has no transformation: it gives bad values. A shift found from the
 * corners that is no larger than the rounding error of the values that formed it, as when the two
 * windows differ only in scale, is zero.
 *
 * <p>Ported from Rust {@code mappings/winmap.rs} and C {@code winmap.c}.
 */
public class WinMap extends Mapping {

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /** The shift of each axis (C's {@code a}), bad where the axis is undefined. */
    private double[] shifts;

    /** The scale factor of each axis (C's {@code b}), bad where the axis is undefined. */
    private double[] scales;

    /**
     * Creates a WinMap.
     *
     * @param ncoord the number of coordinate values for each point to be transformed: the number
     *     of dimensions of the space the points lie in, the same for input and output points
     * @param ina the coordinates of corner A of the window in the input coordinate system
     * @param inb the coordinates of corner B of the window in the input coordinate system
     * @param outa the coordinates of corner A of the window in the output coordinate system
     * @param outb the coordinates of corner B of the window in the output coordinate system
     * @throws AstException with status {@code AST__DIMIN} if an array holds fewer than {@code
     *     ncoord} values, or {@code AST__BADNI} if {@code ncoord} is negative or more than 65536
     */
    public WinMap(int ncoord, double[] ina, double[] inb, double[] outa, double[] outb) {
        super(checkedNcoord(ncoord, ina, inb, outa, outb), ncoord, true, true);
        shifts = new double[ncoord];
        scales = new double[ncoord];
        for (int axis = 0; axis < ncoord; axis++) {
            if (ina == null || outa == null || inb == null || outb == null) {
                scales[axis] = AST__BAD;
                shifts[axis] = AST__BAD;
            } else if (isGood(inb[axis]) && isGood(ina[axis]) && isGood(outb[axis]) && isGood(outa[axis])) {
                double denom = inb[axis] - ina[axis];
                if (denom != 0.0) {
                    double diff = outb[axis] - outa[axis];
                    double scale = diff / denom;
                    double prod = scale * ina[axis];
                    double shift = outa[axis] - prod;
                    // C: astInitWinMap. The shift is the difference of two values that are equal
                    // if the two windows differ only in scale, and is then zero but for rounding,
                    // what is left depending on how each operation above was rounded and not on
                    // the windows. So the uncertainty of the shift is found, each corner and the
                    // result of each operation being taken as good to one unit in its last place,
                    // and the shift is set to zero if it is no larger than that. Each uncertainty
                    // is held as the absolute value of the value it refers to, the factor of one
                    // unit in the last place being applied at the end. First that of the scale,
                    // from the two differences and their ratio; then that of the shift, from the
                    // corner of each window, the scale and the product.
                    double unc = (Math.abs(outa[axis]) + Math.abs(outb[axis]) + Math.abs(diff)) / Math.abs(denom)
                            + Math.abs(scale)
                                    * (Math.abs(ina[axis]) + Math.abs(inb[axis]) + Math.abs(denom))
                                    / Math.abs(denom)
                            + Math.abs(scale);
                    unc = Math.abs(outa[axis]) + 2.0 * Math.abs(prod) + unc * Math.abs(ina[axis]);
                    // C: unc <= DBL_MAX && fabs( shift ) <= DBL_EPSILON*unc.
                    if (unc <= Double.MAX_VALUE && Math.abs(shift) <= DBL_EPSILON * unc) {
                        shift = 0.0;
                    }
                    scales[axis] = scale;
                    shifts[axis] = shift;
                } else {
                    scales[axis] = AST__BAD;
                    shifts[axis] = AST__BAD;
                }
            } else {
                scales[axis] = AST__BAD;
                shifts[axis] = AST__BAD;
            }
        }
    }

    /**
     * Creates a WinMap from the shift and scale factor of each axis.
     *
     * @param shifts the shift of each axis
     * @param scales the scale factor of each axis, as many as {@code shifts}
     */
    WinMap(double[] shifts, double[] scales) {
        super(shifts.length, shifts.length, true, true);
        if (scales.length != shifts.length) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "WinMap: " + shifts.length + " shifts but " + scales.length + " scale factors.");
        }
        this.shifts = shifts.clone();
        this.scales = scales.clone();
    }

    /** C's {@code astISGOOD}: neither bad nor infinite nor NaN. */
    private static boolean isGood(double v) {
        return v != AST__BAD && Double.isFinite(v);
    }

    /** {@code ncoord}, after checking that each corner array holds a value for every axis. */
    private static int checkedNcoord(int ncoord, double[]... corners) {
        String[] names = {"ina", "inb", "outa", "outb"};
        for (int i = 0; i < corners.length; i++) {
            if (corners[i] != null && corners[i].length < ncoord) {
                throw Ast.err(
                        AstException.AST__DIMIN,
                        "astWinMap(WinMap): The " + names[i] + " array holds " + corners[i].length
                                + " values.\nThis should not be less than " + ncoord + ".");
            }
        }
        return ncoord;
    }

    /**
     * Loads a WinMap from its description, as C's {@code astLoadWinMap} does: the shift and scale
     * of axis {@code i} are the items {@code Sft<i>} and {@code Scl<i>}, zero and one if absent.
     *
     * @throws AstException with status {@code AST__LDERR} if it does not have as many outputs as
     *     inputs
     */
    WinMap(NativeNode node) {
        super(node);
        NativeNode part = node.section("WinMap");
        // C reads astGetNin, which is the same here, since a WinMap has as many outputs as inputs.
        int ncoord = createdNin();
        shifts = new double[ncoord];
        scales = new double[ncoord];
        for (int axis = 0; axis < ncoord; axis++) {
            shifts[axis] = part.readDouble("Sft" + (axis + 1), 0.0);
            scales[axis] = part.readDouble("Scl" + (axis + 1), 1.0);
        }
        checkLoadedCoords(node.className, loadedNin(), loadedNin());
    }

    @Override
    String dumpComment() {
        return "Map one window on to another";
    }

    /**
     * Writes the shift and scale of each axis, each set when it is not the default (zero and one),
     * as C's {@code Dump} (winmap.c) does.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        for (int axis = 0; axis < shifts.length; axis++) {
            node.writeDouble(
                    "Sft" + (axis + 1), shifts[axis] != 0.0, false, shifts[axis], "Shift for axis " + (axis + 1));
            node.writeDouble(
                    "Scl" + (axis + 1),
                    scales[axis] != 1.0,
                    false,
                    scales[axis],
                    "Scale factor for axis " + (axis + 1));
        }
    }

    /** Gives the copy its own shifts and scales, as C's {@code Copy} (winmap.c) does. */
    @Override
    void deepCopy() {
        super.deepCopy();
        shifts = shifts.clone();
        scales = scales.clone();
    }

    @Override
    boolean isLinear() {
        return true;
    }

    /**
     * winmap.c {@code Equal}: {@code that} is a WinMap with the same number of inputs whose stored
     * shift and scale terms equal this one's, to within {@code astEQUALREL} ({@link
     * MappingHelpers#astEqualRel}), since the terms carry the units of the axes, and whose Invert
     * attribute is the same; or, failing that, whose Invert attribute differs and whose terms, each
     * WinMap's taken as it applies them ({@link #winTerms}), are equal.
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof WinMap)) {
            return false;
        }
        WinMap other = (WinMap) that;
        int nin = getNin();
        if (other.getNin() != nin) {
            return false;
        }
        if (sameTerms(shifts, scales, other.shifts, other.scales, nin)) {
            return getInvert() == other.getInvert();
        }
        if (getInvert() != other.getInvert()) {
            double[][] thisTerms = winTerms();
            double[][] thatTerms = other.winTerms();
            return sameTerms(thisTerms[0], thisTerms[1], thatTerms[0], thatTerms[1], nin);
        }
        return false;
    }

    /** Whether the first {@code n} shift and scale terms of two WinMaps are equal to within {@code astEQUALREL}. */
    private static boolean sameTerms(double[] a1, double[] b1, double[] a2, double[] b2, int n) {
        for (int i = 0; i < n; i++) {
            // C: astEQUALREL on this->a[ i ], that->a[ i ] and this->b[ i ], that->b[ i ].
            if (!MappingHelpers.astEqualRel(a1[i], a2[i]) || !MappingHelpers.astEqualRel(b1[i], b2[i])) {
                return false;
            }
        }
        return true;
    }

    /** {@link WinMapMerge#winMapMerge}, winmap.c {@code MapMerge}. */
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        return WinMapMerge.winMapMerge(this, list, where, series);
    }

    /** A copy of the shift terms as stored, for the WinMap as created (C's {@code this->a}). */
    double[] storedShifts() {
        return shifts.clone();
    }

    /**
     * Sets a stored shift term (C's {@code this->a}) to zero, for a merge that finds it to be the
     * rounding error of the terms added to form it (winmap.c {@code MergeSeries}). Only a WinMap
     * that the merge made itself, and that nothing else refers to, is changed.
     */
    void zeroStoredShift(int axis) {
        shifts[axis] = 0.0;
    }

    /** A copy of the scale terms as stored, for the WinMap as created (C's {@code this->b}). */
    double[] storedScales() {
        return scales.clone();
    }

    /**
     * Copies of the shift and scale terms of the transformation this WinMap applies forward in its
     * current orientation, as C's {@code astWinTerms} (winmap.c {@code WinTerms}) gives them when
     * asked to get them: the stored terms, or, if the WinMap is inverted, the terms of their
     * inverse, bad for an axis with a bad term or a zero scale.
     *
     * @return the shift terms at index 0 and the scale terms at index 1
     */
    double[][] winTerms() {
        double[] a = shifts.clone();
        double[] b = scales.clone();
        if (getInvert()) {
            for (int i = 0; i < a.length; i++) {
                if (a[i] != AST__BAD && b[i] != 0.0 && b[i] != AST__BAD) {
                    b[i] = 1.0 / b[i];
                    a[i] *= -b[i];
                } else {
                    b[i] = AST__BAD;
                    a[i] = AST__BAD;
                }
            }
        }
        return new double[][] {a, b};
    }

    /**
     * Stores the shift and scale terms of the transformation this WinMap is to apply forward in its
     * current orientation, as C's {@code astWinTerms} (winmap.c {@code WinTerms}) does when asked to
     * set them: as given, or, if the WinMap is inverted, the terms of their inverse, bad for an axis
     * with a bad term or a zero scale.
     */
    void setWinTerms(double[] shift, double[] scale) {
        boolean inv = getInvert();
        for (int i = 0; i < shifts.length; i++) {
            if (!inv) {
                scales[i] = scale[i];
                shifts[i] = shift[i];
            } else if (shift[i] != AST__BAD && scale[i] != 0.0 && scale[i] != AST__BAD) {
                scales[i] = 1.0 / scale[i];
                shifts[i] = -shift[i] / scale[i];
            } else {
                scales[i] = AST__BAD;
                shifts[i] = AST__BAD;
            }
        }
    }

    /**
     * The rate of change: the scale factor of the axis, or its reciprocal when inverted, where the
     * output is the input, and zero elsewhere ({@code Rate}, winmap.c). An undefined axis gives
     * the bad value.
     */
    @Override
    double rateAt(double[] at, int ax1, int ax2) {
        if (ax1 != ax2) {
            return 0.0;
        }
        double result = scales[ax1];
        if (getInvert()) {
            result = result != 0.0 && result != AST__BAD ? 1.0 / result : AST__BAD;
        }
        return result;
    }

    /**
     * Splits off a WinMap of the chosen inputs, as C's {@code MapSplit} (winmap.c) does: its terms
     * are those this WinMap applies in its current orientation ({@code astWinTerms}), so it is not
     * inverted. An input that does not exist gives no split.
     */
    @Override
    MapSplit splitOff(int[] in) {
        if (in.length == 0 || !MapSplit.allInputs(in, getNin())) {
            return null;
        }
        boolean inv = getInvert();
        double[] a = new double[in.length];
        double[] b = new double[in.length];
        for (int i = 0; i < in.length; i++) {
            double shift = shifts[in[i]];
            double scale = scales[in[i]];
            if (!inv) {
                a[i] = shift;
                b[i] = scale;
            } else if (shift != AST__BAD && scale != 0.0 && scale != AST__BAD) {
                b[i] = 1.0 / scale;
                a[i] = shift * -b[i];
            } else {
                a[i] = AST__BAD;
                b[i] = AST__BAD;
            }
        }
        return new MapSplit(in.clone(), new WinMap(a, b));
    }

    /**
     * The error winmap.c {@code Transform} reports for a WinMap with no axes, which has no window
     * information.
     */
    private AstException noWindow() {
        return Ast.err(
                AstException.AST__BADWM,
                "astTransform(" + astClass() + "): The supplied " + astClass()
                        + " does not contain any window information.");
    }

    /**
     * Applies the shift and scale of each axis, as C's {@code Transform} (winmap.c) does. The
     * inverse transformation inverts the coefficients first, {@code -shift/scale + input/scale},
     * so that its rounding is C's. An axis with a bad shift or scale, or a zero scale in the
     * inverse direction, gives bad values, as does a bad input.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        if (shifts.length == 0) {
            throw noWindow();
        }
        boolean fwd = effectiveForward(forward);
        for (int c = 0; c < in.length; c++) {
            double[] a = in[c];
            double[] o = out[c];
            double aa = shifts[c];
            double bb = scales[c];
            boolean def;
            if (isBadOrNonFinite(aa) || isBadOrNonFinite(bb)) {
                def = false;
            } else if (fwd) {
                def = true;
            } else if (bb != 0.0) {
                bb = 1.0 / bb;
                aa = -aa * bb;
                def = true;
            } else {
                def = false;
            }
            if (!def) {
                Arrays.fill(o, 0, npoint, AST__BAD);
                continue;
            }
            for (int p = 0; p < npoint; p++) {
                double v = a[p];
                o[p] = isBadOrNonFinite(v) ? AST__BAD : aa + bb * v;
            }
        }
    }

    /**
     * NaN protocol: the arithmetic of {@link #transformInto}, through which NaN propagates; an
     * axis with no transformation gives NaN.
     */
    @Override
    void transformIntoNan(double[][] in, int npoint, boolean forward, double[][] out) {
        if (shifts.length == 0) {
            throw noWindow();
        }
        boolean fwd = effectiveForward(forward);
        for (int c = 0; c < in.length; c++) {
            double[] a = in[c];
            double[] o = out[c];
            double aa = shifts[c];
            double bb = scales[c];
            if (isBadOrNonFinite(aa) || isBadOrNonFinite(bb) || (!fwd && bb == 0.0)) {
                Arrays.fill(o, 0, npoint, Double.NaN);
                continue;
            }
            if (!fwd) {
                bb = 1.0 / bb;
                aa = -aa * bb;
            }
            for (int p = 0; p < npoint; p++) {
                o[p] = aa + bb * a[p];
            }
        }
    }
}
