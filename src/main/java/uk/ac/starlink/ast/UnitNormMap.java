package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Objects;

/**
 * A Mapping which converts a vector to a unit vector and its norm, relative to a specified centre.
 *
 * <p>The forward transformation of a UnitNormMap subtracts the specified centre and then
 * transforms the resulting vector to a unit vector and the vector norm. The output contains one
 * more coordinate than the input: the initial Nin outputs are in the same order as the input; the
 * final output is the norm. If the norm is 0, then the output of the forward transformation is
 * {@link #AST__BAD} for each component of the unit vector and 0 for the norm (the final value).
 *
 * <p>The inverse transformation of a UnitNormMap multiplies each component of the provided vector
 * by the provided norm and adds the specified centre. The output contains one fewer coordinate
 * than the input: the initial Nin inputs are in the same order as the output; the final input is
 * the norm. If the provided norm is 0 then the other input values are ignored, and the output
 * vector is the centre.
 *
 * <p>Example: if centre = [1, -1] then [5, 2] transforms to [4, 3] after subtracting the centre;
 * the norm is 5, so the output is [0.8, 0.6, 5].
 *
 * <p>UnitNormMap enables radially symmetric transformations, as follows:
 *
 * <ul>
 *   <li>apply a UnitNormMap to produce a unit vector and norm (radius)
 *   <li>apply a one-dimensional mapping to the norm (radius), while passing the unit vector
 *       unchanged
 *   <li>apply the same UnitNormMap in the inverse direction to produce the result
 * </ul>
 *
 * <p>The UnitNormMap class does not define any new attributes or methods beyond those which are
 * applicable to all Mappings.
 *
 * <p>Both transformations are discontinuous at the centre. The forward transformation tests
 * whether the supplied position coincides with the centre, and the inverse tests whether the
 * supplied norm is zero; each test is exact, because a position that differs from the centre by
 * any representable amount does have a direction, and reporting it is more useful than discarding
 * it. A consequence is that a Mapping which computes a position close to a UnitNormMap's centre,
 * rather than supplying one directly, may not give the same result on every platform. Composing
 * the inverse of one UnitNormMap with the forward transformation of another whose centre is the
 * position the first one reconstructs is the case to watch: the reconstruction is a multiply-add,
 * which a C compiler may contract into a fused multiply-add, rounding once instead of twice, so
 * that the C library, depending on how it was built, can report a direction derived from a
 * rounding residue where this class, which never fuses them, reports none.
 *
 * <p>A bad (or non-finite) centre coordinate makes every output bad, and so does any input value
 * that is bad or not finite, except that in the inverse transformation a zero norm gives the
 * centre whatever the other inputs are, and a bad component of the unit vector makes only its own
 * output bad.
 *
 * <p>Ported from Rust {@code mappings/unitnormmap.rs} and C {@code unitnormmap.c}.
 */
public class UnitNormMap extends Mapping {

    /** The centre, one value per input of the UnitNormMap as created (C's {@code centre}). */
    private double[] centre;

    /**
     * Creates a UnitNormMap.
     *
     * @param ncoord the number of input coordinate values for each point to be transformed (i.e.
     *     the number of dimensions of the space in which the input points will reside); the
     *     output has one more. It must be at least 1
     * @param centre an array containing the coordinates of the centre, one for each input
     *     coordinate
     * @throws NullPointerException if {@code centre} is null
     * @throws AstException with status {@code AST__DIMIN} if {@code centre} holds fewer than
     *     {@code ncoord} values, or {@code AST__BADSM} if {@code ncoord} is less than 1
     */
    public UnitNormMap(int ncoord, double[] centre) {
        super(checkedNcoord(ncoord, centre), ncoord + 1, true, true);
        this.centre = Arrays.copyOf(centre, ncoord);
    }

    /**
     * {@code ncoord}, after the checks of jniast's arguments (a null or short array) and then that
     * of C's {@code astInitUnitNormMap}, which refuses a centre of no axes with a message giving no
     * function name.
     */
    private static int checkedNcoord(int ncoord, double[] centre) {
        Objects.requireNonNull(centre, "centre");
        if (centre.length < ncoord) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    "astUnitNormMap(UnitNormMap): The centre array holds " + centre.length
                            + " values.\nThis should not be less than " + ncoord + ".");
        }
        if (ncoord <= 0) {
            throw Ast.err(AstException.AST__BADSM, "The centre must have at least one axis");
        }
        return ncoord;
    }

    /**
     * Loads a UnitNormMap from its description, as C's {@code astLoadUnitNormMap} does: the centre
     * has one value for each input of the UnitNormMap as created, the value for axis {@code i}
     * being item {@code Ctr<i>}, zero if absent.
     *
     * <p>The pinned C checks only that there is an input, and stores the numbers of inputs and
     * outputs it reads (the PR that hardens it refuses other numbers too). With Nout less than Nin
     * its forward transformation writes beyond the last output and its inverse reads beyond the
     * last input; with Nout equal to Nin the forward transformation's norm overwrites the last
     * component of the unit vector, and the inverse takes that component as the norm; with Nout
     * more than Nin + 1 the forward transformation leaves the outputs between the unit vector and
     * the norm unwritten, and the inverse ignores those inputs.
     *
     * @throws AstException with status {@code AST__LDERR} if the UnitNormMap as created has no
     *     inputs, with C's message, which gives no function name, or does not have one more output
     *     than inputs
     */
    UnitNormMap(NativeNode node) {
        super(node);
        // C takes Nout if the UnitNormMap is inverted and Nin if not, which is the Nin it was made with.
        int ncoord = createdNin();
        if (ncoord <= 0) {
            throw Ast.err(
                    AstException.AST__LDERR, "The UnitNormMap has " + ncoord + " axes - it must have at least one.");
        }
        NativeNode part = node.section("UnitNormMap");
        centre = new double[ncoord];
        for (int axis = 0; axis < ncoord; axis++) {
            centre[axis] = part.readDouble("Ctr" + (axis + 1), 0.0);
        }
        if (createdNout() != ncoord + 1) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadUnitNormMap(UnitNormMap): The UnitNormMap read has " + ncoord + " inputs and "
                            + createdNout() + " outputs; it must have one more output than inputs.");
        }
    }

    /** A copy of the centre, one value per input of the UnitNormMap as created. */
    double[] getCentre() {
        return centre.clone();
    }

    @Override
    String dumpComment() {
        return "Compute unit vector and norm relative to a centre";
    }

    /** Writes each centre value, set when it is not zero, as C's {@code Dump} (unitnormmap.c) does. */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        for (int axis = 0; axis < centre.length; axis++) {
            node.writeDouble(
                    "Ctr" + (axis + 1), centre[axis] != 0.0, false, centre[axis], "Centre for axis " + (axis + 1));
        }
    }

    /** Gives the copy its own centre, as C's {@code Copy} (unitnormmap.c) does. */
    @Override
    void deepCopy() {
        super.deepCopy();
        centre = centre.clone();
    }

    // ------------------------------------------------------------------
    // Transformation
    // ------------------------------------------------------------------

    /**
     * C's {@code Transform} (unitnormmap.c). A bad centre coordinate makes every output of every
     * point bad (C writes these through indices in the wrong order, see {@code
     * docs/c-library-bugs.md}). Forward, a point bad on any input is bad on every output; one at
     * the centre (the largest absolute difference from it zero) has a bad unit vector and a zero
     * norm; otherwise the norm is the largest absolute difference times the square root of the sum
     * of the squares of the differences scaled by it, which cannot overflow, and the unit vector is
     * the differences divided by the norm. Inverse, a bad norm makes the point bad, a zero norm
     * gives the centre, and otherwise each output is its component times the norm plus the centre,
     * bad where the component is bad. Any value that is not finite counts as bad.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        boolean fwd = effectiveForward(forward);
        int ncoord = centre.length;
        int ncoordOut = fwd ? ncoord + 1 : ncoord;
        for (double c : centre) {
            if (isBad(c)) {
                for (int k = 0; k < ncoordOut; k++) {
                    Arrays.fill(out[k], 0, npoint, AST__BAD);
                }
                return;
            }
        }
        if (fwd) {
            forward(in, npoint, out);
        } else {
            inverse(in, npoint, out);
        }
    }

    /** The forward transformation: vector to unit vector and norm. */
    private void forward(double[][] in, int npoint, double[][] out) {
        int ncoord = centre.length;
        for (int p = 0; p < npoint; p++) {
            double maxRelin = 0.0;
            boolean bad = false;
            for (int c = 0; c < ncoord; c++) {
                double v = in[c][p];
                if (isBad(v)) {
                    bad = true;
                    break;
                }
                double absRelin = Math.abs(v - centre[c]);
                if (absRelin > maxRelin) {
                    maxRelin = absRelin;
                }
            }
            if (bad) {
                for (int k = 0; k <= ncoord; k++) {
                    out[k][p] = AST__BAD;
                }
                continue;
            }
            if (maxRelin == 0.0) {
                for (int k = 0; k < ncoord; k++) {
                    out[k][p] = AST__BAD;
                }
                out[ncoord][p] = 0.0;
                continue;
            }
            double scaledSum = 0.0;
            for (int c = 0; c < ncoord; c++) {
                double scaledIn = (in[c][p] - centre[c]) / maxRelin;
                scaledSum += scaledIn * scaledIn;
            }
            double norm = maxRelin * Math.sqrt(scaledSum);
            for (int c = 0; c < ncoord; c++) {
                out[c][p] = (in[c][p] - centre[c]) / norm;
            }
            out[ncoord][p] = norm;
        }
    }

    /** The inverse transformation: unit vector and norm to vector. */
    private void inverse(double[][] in, int npoint, double[][] out) {
        int ncoord = centre.length;
        double[] norms = in[ncoord];
        for (int p = 0; p < npoint; p++) {
            double norm = norms[p];
            if (isBad(norm)) {
                for (int c = 0; c < ncoord; c++) {
                    out[c][p] = AST__BAD;
                }
            } else if (norm == 0.0) {
                for (int c = 0; c < ncoord; c++) {
                    out[c][p] = centre[c];
                }
            } else {
                for (int c = 0; c < ncoord; c++) {
                    double v = in[c][p];
                    out[c][p] = isBad(v) ? AST__BAD : v * norm + centre[c];
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Equality
    // ------------------------------------------------------------------

    /**
     * unitnormmap.c {@code Equal}: {@code that} is a UnitNormMap with the same Invert attribute and
     * number of inputs whose centre is equal to this one's, each value to within {@code astEQUAL}.
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof UnitNormMap)) {
            return false;
        }
        UnitNormMap other = (UnitNormMap) that;
        if (getInvert() != other.getInvert()) {
            return false;
        }
        int nin = getNin();
        if (nin != other.getNin()) {
            return false;
        }
        // The centre has one value per axis of the UnitNormMap as created: the smaller of Nin and Nout.
        int nc = Math.min(getNout(), nin);
        for (int i = 0; i < nc; i++) {
            if (!MappingHelpers.astEqual(centre[i], other.centre[i])) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Simplification
    // ------------------------------------------------------------------

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /** C's {@code DBL_MIN}. */
    private static final double DBL_MIN = Double.MIN_NORMAL;

    /**
     * unitnormmap.c's {@code EQUAL} macro, which its {@code MakeMergedMap} uses in place of {@code
     * astEQUAL}: two bad values are equal, a bad and a good one are not, and otherwise {@code |a -
     * b| <= 1.0E9 * max((|a| + |b|) * DBL_EPSILON, DBL_MIN)}.
     */
    private static boolean equal(double a, double b) {
        if (a == AST__BAD) {
            return b == AST__BAD;
        }
        return b != AST__BAD && Math.abs(a - b) <= 1.0e9 * Math.max((Math.abs(a) + Math.abs(b)) * DBL_EPSILON, DBL_MIN);
    }

    /**
     * unitnormmap.c {@code MapMerge}: in series, each adjacent pair of the list from the one
     * before this UnitNormMap (or from the first) to the end is offered, each Mapping applied with
     * the Invert value the list gives it, to {@link #makeMergedMap}, and the first pair that merges
     * is replaced by the merged Mapping, applied with its own Invert value. A UnitNormMap does not
     * merge in parallel.
     */
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        if (!series) {
            return -1;
        }
        for (int i1 = Math.max(where - 1, 0); i1 + 1 < list.size(); i1++) {
            int i2 = i1 + 1;
            Mapping map1 = list.map(i1);
            Mapping map2 = list.map(i2);
            int saved1 = map1.swapInvert(list.invert(i1));
            int saved2 = map2.swapInvert(list.invert(i2));
            Mapping newmap;
            try {
                newmap = makeMergedMap(map1, map2);
            } finally {
                map1.restoreInvert(saved1);
                map2.restoreInvert(saved2);
            }
            if (newmap != null) {
                list.replacePairWith(i1, newmap, newmap.getInvert());
                return i1;
            }
        }
        return -1;
    }

    /** unitnormmap.c {@code GetMappingType}: 1 for a UnitNormMap, 2 for a ShiftMap, 3 for a WinMap, 0 otherwise. */
    private static int mappingType(Mapping map) {
        // C compares the class names, so a subclass is none of these.
        switch (map.astClass()) {
            case "UnitNormMap":
                return 1;
            case "ShiftMap":
                return 2;
            case "WinMap":
                return 3;
            default:
                return 0;
        }
    }

    /**
     * unitnormmap.c {@code MakeMergedMap}: the Mapping equivalent to {@code map1} followed by
     * {@code map2}, each in its current orientation, or null. One must be a UnitNormMap and the
     * other a UnitNormMap, a ShiftMap or a WinMap. A ShiftMap, or a WinMap whose scales are all 1
     * ({@link #equal}), before a forward UnitNormMap moves its centre back by the shift; one after
     * an inverted UnitNormMap moves its centre on by the shift, giving an inverted UnitNormMap.
     * Two UnitNormMaps applied in opposite directions with equal centres give a UnitMap; with
     * different centres, the forward one followed by the inverted one gives the ShiftMap from the
     * first centre to the second, and the other order does not merge.
     */
    static Mapping makeMergedMap(Mapping map1, Mapping map2) {
        int type1 = mappingType(map1);
        int type2 = mappingType(map2);
        if (type1 == 0 || type2 == 0 || !(type1 == 1 || type2 == 1)) {
            return null;
        }
        if (type1 == 2) {
            if (map2.getInvert()) {
                return null;
            }
            ShiftMap shiftmap = (ShiftMap) map1;
            UnitNormMap unm = (UnitNormMap) map2;
            int nin = shiftmap.getNin();
            double shiftmult = shiftmap.getInvert() ? -1 : 1;
            double[] shift = shiftmap.storedShifts();
            double[] newcentre = new double[nin];
            for (int coord = 0; coord < nin; coord++) {
                newcentre[coord] = unm.centre[coord] - shiftmult * shift[coord];
            }
            return new UnitNormMap(nin, newcentre);
        } else if (type1 == 3) {
            if (map2.getInvert()) {
                return null;
            }
            WinMap winmap = (WinMap) map1;
            UnitNormMap unm = (UnitNormMap) map2;
            int nin = winmap.getNin();
            double shiftmult = winmap.getInvert() ? -1 : 1;
            double[] a = winmap.storedShifts();
            double[] b = winmap.storedScales();
            double[] newcentre = new double[nin];
            boolean ok = true;
            for (int coord = 0; coord < nin; coord++) {
                if (!equal(b[coord], 1.0)) {
                    ok = false;
                }
                newcentre[coord] = unm.centre[coord] - shiftmult * a[coord];
            }
            return ok ? new UnitNormMap(nin, newcentre) : null;
        } else if (type2 == 2) {
            if (!map1.getInvert()) {
                return null;
            }
            ShiftMap shiftmap = (ShiftMap) map2;
            UnitNormMap unm = (UnitNormMap) map1;
            int nin = shiftmap.getNin();
            double shiftmult = shiftmap.getInvert() ? -1 : 1;
            double[] shift = shiftmap.storedShifts();
            double[] newcentre = new double[nin];
            for (int coord = 0; coord < nin; coord++) {
                newcentre[coord] = unm.centre[coord] + shiftmult * shift[coord];
            }
            return invertedUnitNormMap(nin, newcentre);
        } else if (type2 == 3) {
            if (!map1.getInvert()) {
                return null;
            }
            WinMap winmap = (WinMap) map2;
            UnitNormMap unm = (UnitNormMap) map1;
            int nin = winmap.getNin();
            double shiftmult = winmap.getInvert() ? -1 : 1;
            double[] a = winmap.storedShifts();
            double[] b = winmap.storedScales();
            double[] newcentre = new double[nin];
            boolean ok = true;
            for (int coord = 0; coord < nin; coord++) {
                if (!equal(b[coord], 1.0)) {
                    ok = false;
                }
                newcentre[coord] = unm.centre[coord] + shiftmult * a[coord];
            }
            return ok ? invertedUnitNormMap(nin, newcentre) : null;
        } else if (type1 == 1 && type2 == 1) {
            if (map1.getInvert() == map2.getInvert()) {
                return null;
            }
            UnitNormMap unm1 = (UnitNormMap) map1;
            UnitNormMap unm2 = (UnitNormMap) map2;
            int ctrlen = Math.min(map1.getNin(), map2.getNin());
            boolean centresEqual = true;
            for (int i = 0; i < ctrlen; i++) {
                if (!equal(unm1.centre[i], unm2.centre[i])) {
                    centresEqual = false;
                    break;
                }
            }
            if (centresEqual) {
                return new UnitMap(map1.getNin());
            }
            if (!map2.getInvert()) {
                return null;
            }
            int nin = map1.getNin();
            double[] shift = new double[nin];
            for (int coord = 0; coord < nin; coord++) {
                shift[coord] = unm2.centre[coord] - unm1.centre[coord];
            }
            return new ShiftMap(shift);
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astMapMerge(UnitNormMap): Unexpected Mapping types " + type1 + " and " + type2
                            + " (internal AST programming error).");
        }
    }

    /** A UnitNormMap with the Invert attribute set, as C's {@code astUnitNormMap( ..., "Invert=1" )} makes. */
    private static UnitNormMap invertedUnitNormMap(int nin, double[] centre) {
        UnitNormMap m = new UnitNormMap(nin, centre);
        m.setInvert(true);
        return m;
    }
}
