package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * A Mapping which permutes the order of coordinates, and possibly also changes the number of
 * coordinates, between its input and output. A PermMap may also assign constant values to
 * coordinates, which is useful when the number of coordinates is increased, as it allows fixed
 * values to be assigned to the new ones.
 *
 * <p>No attempt is made to make the forward and inverse transformations consistent with each
 * other, so the permutations may be chosen to give whatever effect is wanted.
 *
 * <p>As in C, a permutation is held with zero-based coordinate numbers: a value from zero to one
 * less than the number of coordinates on the other side selects that coordinate, a negative value
 * {@code -j} selects constant {@code j}, and any other value gives a bad coordinate. A
 * permutation that is not given is held as null, and selects the coordinate with the same number.
 *
 * <p>Ported from Rust {@code mappings/perm.rs} and C {@code permmap.c}.
 */
public class PermMap extends Mapping {

    /**
     * The most constants a dump can name (C's {@code MXLOADCON}, permmap.c): a dump names them
     * {@code Con1}, {@code Con2} and so on, and a name has at most eight characters.
     */
    static final int MXLOADCON = 99_999;

    /**
     * For each input coordinate, the output coordinate it takes in the inverse transformation (C's
     * {@code inperm}), or null for the null permutation.
     */
    private int[] inperm;

    /**
     * For each output coordinate, the input coordinate it takes in the forward transformation (C's
     * {@code outperm}), or null for the null permutation.
     */
    private int[] outperm;

    /** The constants the permutations may select (C's {@code constant}), or null if there are none. */
    private double[] constant;

    /** The PermSplit attribute: 0, 1, or {@link #UNSET_FLAG}. */
    private int permSplit = UNSET_FLAG;

    /**
     * Creates a PermMap.
     *
     * @param nin the number of input coordinates
     * @param inperm for each input coordinate, the number of the output coordinate whose value it
     *     takes, coordinates being numbered from 1, so that this array defines the inverse
     *     transformation; or null, so that each input coordinate takes the output coordinate with
     *     the same number, or the bad value if there is none. A negative value {@code -j} takes
     *     element {@code j} of {@code constant}, and zero gives the bad value.
     * @param nout the number of output coordinates
     * @param outperm for each output coordinate, the number of the input coordinate whose value it
     *     takes, so that this array defines the forward transformation; or null, so that each
     *     output coordinate takes the input coordinate with the same number, or the bad value if
     *     there is none. Negative values and zero are as for {@code inperm}.
     * @param constant the values a negative entry in {@code inperm} or {@code outperm} selects, -1
     *     the first, -2 the second, and so on; or null, which acts as an array of bad values. An
     *     entry selecting an element beyond the array gives the bad value.
     * @throws AstException with status {@code AST__BADNI} if {@code inperm} has fewer than {@code
     *     nin} elements or {@code nin} is negative or more than 65536, or {@code AST__BADNO} if
     *     {@code outperm} has fewer than {@code nout} elements or {@code nout} is negative or more
     *     than 65536
     */
    public PermMap(int nin, int[] inperm, int nout, int[] outperm, double[] constant) {
        super(checkedNin(nin, inperm, nout, outperm), nout, true, true);
        this.inperm = internal(inperm, nin, nout);
        this.outperm = internal(outperm, nout, nin);
        if (constant != null) {
            int neg = 0;
            neg = Math.min(neg, mostNegative(inperm, nin));
            neg = Math.min(neg, mostNegative(outperm, nout));
            int nconst = Math.min(constant.length, -neg);
            this.constant = nconst > 0 ? Arrays.copyOf(constant, nconst) : null;
        }
    }

    /**
     * Creates a PermMap from permutations already in C's internal form (zero-based, a negative
     * value selecting a constant and a value beyond the coordinates giving the bad value), as C's
     * protected {@code astPermMap} does. Only the constants the permutations select are kept.
     *
     * @param inperm the inverse permutation, of {@code nin} elements, or null
     * @param outperm the forward permutation, of {@code nout} elements, or null
     * @param constant the constants, or null
     */
    static PermMap fromInternal(int nin, int[] inperm, int nout, int[] outperm, double[] constant) {
        PermMap pm = new PermMap(nin, null, nout, null, null);
        pm.inperm = inperm == null || nin <= 0 ? null : Arrays.copyOf(inperm, nin);
        pm.outperm = outperm == null || nout <= 0 ? null : Arrays.copyOf(outperm, nout);
        if (constant != null) {
            int neg = Math.min(mostNegative(pm.inperm, nin), mostNegative(pm.outperm, nout));
            int nconst = Math.min(constant.length, -neg);
            pm.constant = nconst > 0 ? Arrays.copyOf(constant, nconst) : null;
        }
        return pm;
    }

    /** {@code nin}, after checking that each permutation given has an element for each coordinate. */
    private static int checkedNin(int nin, int[] inperm, int nout, int[] outperm) {
        if (inperm != null && nin >= 0 && inperm.length < nin) {
            throw Ast.err(
                    AstException.AST__BADNI,
                    "astPermMap(PermMap): " + inperm.length + " input permutation values supplied; the PermMap has "
                            + nin + " inputs.");
        }
        if (outperm != null && nout >= 0 && outperm.length < nout) {
            throw Ast.err(
                    AstException.AST__BADNO,
                    "astPermMap(PermMap): " + outperm.length + " output permutation values supplied; the PermMap has "
                            + nout + " outputs.");
        }
        return nin;
    }

    /**
     * The first {@code n} elements of a permutation given with coordinates numbered from 1, in
     * C's internal form (permmap.c {@code astPermMapId_}): zero-based, with zero, which gives the
     * bad value, as {@code nother}, a coordinate that does not exist. Null for no permutation, or
     * none of any length, as C's {@code astStore} gives for no elements.
     */
    private static int[] internal(int[] perm, int n, int nother) {
        if (perm == null || n <= 0) {
            return null;
        }
        int[] out = new int[n];
        for (int coord = 0; coord < n; coord++) {
            int p = perm[coord];
            out[coord] = p < 0 ? p : p == 0 ? nother : p - 1;
        }
        return out;
    }

    /** The most negative of the first {@code n} elements of {@code perm}, or zero. */
    private static int mostNegative(int[] perm, int n) {
        int neg = 0;
        if (perm != null) {
            for (int i = 0; i < n; i++) {
                neg = Math.min(neg, perm[i]);
            }
        }
        return neg;
    }

    /**
     * Loads a PermMap from its description, as C's {@code astLoadPermMap} does: {@code pmsplt},
     * the permutations from {@code In<i>} and {@code Out<i>} (zero, the bad value, if absent)
     * unless {@code InCpy} or {@code OutCpy} says a permutation is null, and {@code Nconst}
     * constants from {@code Con<i>}, bad if absent.
     *
     * @throws AstException with status {@code AST__LDERR} if a permutation refers to a constant
     *     that is not read, when any are, or holds {@link Integer#MIN_VALUE}, or Nconst is more than
     *     a dump can name ({@code MXLOADCON})
     */
    PermMap(NativeNode node) {
        super(node);
        NativeNode part = node.section("PermMap");
        int nin = createdNin();
        int nout = createdNout();
        Long split = part.getIntIfSet("pmsplt");
        if (split != null) {
            permSplit = split != 0 ? 1 : 0;
        }
        boolean inCpy = part.readInt("InCpy", 0) != 0;
        boolean outCpy = part.readInt("OutCpy", 0) != 0;
        if (!inCpy && nin > 0) {
            inperm = readPerm(part, "In", nin, nout);
        }
        if (!outCpy && nout > 0) {
            outperm = readPerm(part, "Out", nout, nin);
        }
        int nconst = Math.max(0, part.readInt("Nconst", 0));
        // A value of -n in either permutation refers to the n'th constant. A PermMap with no
        // constants can refer to them, and uses AST__BAD for each; otherwise every constant
        // referred to must be among those read. No constant has the number Integer.MIN_VALUE
        // would refer to.
        int neg = Math.min(mostNegative(inperm, nin), mostNegative(outperm, nout));
        if (neg < -Integer.MAX_VALUE) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadPermMap(" + node.className + "): The PermMap read has an invalid coordinate permutation"
                            + " index (" + neg + ").");
        }
        if (nconst > MXLOADCON) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadPermMap(" + node.className + "): The PermMap read has " + nconst
                            + " constants, but a dump cannot hold more than " + MXLOADCON + ".");
        }
        if (nconst > 0 && neg < -nconst) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadPermMap(" + node.className + "): The PermMap read refers to constant number " + -neg
                            + ", but the number of constants is " + nconst + ".");
        }
        if (nconst > 0) {
            constant = new double[nconst];
            for (int iconst = 0; iconst < nconst; iconst++) {
                constant[iconst] = part.readDouble("Con" + (iconst + 1), AST__BAD);
            }
        }
    }

    /** The permutation {@code <prefix><i>} of {@code n} coordinates, in C's internal form. */
    private static int[] readPerm(NativeNode part, String prefix, int n, int nother) {
        int[] perm = new int[n];
        for (int coord = 0; coord < n; coord++) {
            int ival = part.readInt(prefix + (coord + 1), 0);
            perm[coord] = ival == 0 ? nother : ival > 0 ? ival - 1 : ival;
        }
        return perm;
    }

    @Override
    String dumpComment() {
        return "Coordinate permutation";
    }

    /**
     * Writes the PermMap's items as C's {@code Dump} (permmap.c) does: {@code pmsplt}; {@code
     * OutCpy} or the forward permutation and {@code InCpy} or the inverse one, numbered from 1
     * with zero for a coordinate that does not exist; and the constants up to the highest the
     * permutations select, a bad one written unset so that it reads back as bad.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        int nin = createdNin();
        int nout = createdNout();
        boolean split = getPermSplit();
        node.writeInt(
                "pmsplt",
                testPermSplit(),
                false,
                split ? 1 : 0,
                split ? "Use alternative astMapSplit implementation" : "Use normal astMapSplit implementation");
        int nconst = writePerm(node, outperm, "Out", "Output", "input", nout, nin, 0);
        nconst = writePerm(node, inperm, "In", "Input", "output", nin, nout, nconst);
        if (constant == null) {
            nconst = 0;
        }
        node.writeInt("Nconst", nconst != 0, false, nconst, "Number of constants");
        for (int iconst = 0; iconst < nconst && iconst < constant.length; iconst++) {
            String key = "Con" + (iconst + 1);
            String comment = "Constant number " + (iconst + 1);
            if (constant[iconst] != AST__BAD) {
                node.writeDouble(key, true, true, constant[iconst], comment);
            } else {
                node.writeString(key, false, true, "<bad>", comment);
            }
        }
    }

    /**
     * Writes one permutation, or the {@code <prefix>Cpy} item saying it is null, and returns the
     * highest constant number it or the permutations before it select ({@code nconst}).
     */
    private int writePerm(
            NativeNode node, int[] perm, String prefix, String side, String other, int n, int nother, int nconst) {
        boolean cpy = perm == null;
        node.writeInt(
                prefix + "Cpy",
                cpy,
                false,
                cpy ? 1 : 0,
                cpy ? side + " coordinates = " + other + " coordinates" : side + " coordinates specified individually");
        if (cpy) {
            return nconst;
        }
        int top = nconst;
        for (int coord = 0; coord < n; coord++) {
            int ival = perm[coord];
            String comment;
            if (ival >= nother) {
                ival = 0;
                comment = side + " coordinate " + (coord + 1) + " is \"bad\"";
            } else if (ival >= 0) {
                ival++;
                comment = side + " coordinate " + (coord + 1) + " = " + other + " coordinate " + ival;
            } else {
                comment = constant != null
                        ? side + " coordinate " + (coord + 1) + " = constant no. " + -ival
                        : side + " coordinate " + (coord + 1) + " is \"bad\"";
                top = Math.max(top, -ival);
            }
            node.writeInt(prefix + (coord + 1), true, true, ival, comment);
        }
        return top;
    }

    /** Gives the copy its own permutations and constants, as C's {@code Copy} (permmap.c) does. */
    @Override
    void deepCopy() {
        super.deepCopy();
        if (inperm != null) {
            inperm = inperm.clone();
        }
        if (outperm != null) {
            outperm = outperm.clone();
        }
        if (constant != null) {
            constant = constant.clone();
        }
    }

    // ------------------------------------------------------------------
    // PermSplit
    // ------------------------------------------------------------------

    /**
     * The PermSplit attribute (protected in C): which method {@code mapSplit} uses to split the
     * PermMap. When false (the default) it splits on the forward transformation; when true it
     * ignores the forward transformation and takes the inverse one to be its exact inverse.
     */
    boolean getPermSplit() {
        return permSplit != UNSET_FLAG && permSplit != 0;
    }

    /**
     * Sets the PermSplit attribute. A value different from the one held, as any value is from an
     * unset one, discards the record that the PermMap has been simplified (permmap.c).
     */
    void setPermSplit(boolean split) {
        int value = split ? 1 : 0;
        if (value != permSplit) {
            clearIsSimple();
        }
        permSplit = value;
    }

    /** Whether the PermSplit attribute is set. */
    boolean testPermSplit() {
        return permSplit != UNSET_FLAG;
    }

    /** Clears the PermSplit attribute, which also discards the record of simplification. */
    void clearPermSplit() {
        clearIsSimple();
        permSplit = UNSET_FLAG;
    }

    // ------------------------------------------------------------------
    // Rate and splitting
    // ------------------------------------------------------------------

    /**
     * The rate of change: one if the output takes the input, and zero otherwise, from the
     * permutation the forward transformation applies in the current orientation ({@code Rate},
     * permmap.c). A null permutation takes the input with the same number.
     */
    @Override
    double rateAt(double[] at, int ax1, int ax2) {
        int[] perm = getInvert() ? inperm : outperm;
        if (perm != null) {
            return ax2 == perm[ax1] ? 1.0 : 0.0;
        }
        return ax2 == ax1 ? 1.0 : 0.0;
    }

    /**
     * Splits the PermMap as C's {@code MapSplit} (permmap.c) does. An input that does not exist
     * gives no split. Normally, the outputs the forward permutation feeds from the chosen inputs
     * are kept, an output fed by a constant being dropped, and the split needs each chosen input
     * to be fed, in the inverse permutation, by a constant or a kept output. When the PermSplit
     * attribute is set, only the inverse permutation is used, the forward one being taken as its
     * exact inverse: each chosen input must be fed by an output, a different one for each, and the
     * split is a UnitMap.
     */
    @Override
    MapSplit splitOff(int[] in) {
        int nin = in.length;
        int npin = getNin();
        int npout = getNout();
        if (!MapSplit.allInputs(in, npin)) {
            return null;
        }
        int[] outp = getInvert() ? inperm : outperm;
        int[] inp = getInvert() ? outperm : inperm;
        if (!getPermSplit()) {
            int[] result = new int[npout];
            int[] inpm = new int[nin];
            int[] outpm = new int[npout];
            int nout = 0;
            for (int iout = 0; iout < npout; iout++) {
                int iin = permVal(outp, iout, npin);
                if (iin >= 0 && iin < npin) {
                    for (int i = 0; i < nin; i++) {
                        if (in[i] == iin) {
                            outpm[nout] = i;
                            result[nout] = iout;
                            nout++;
                            break;
                        }
                    }
                }
            }
            for (int i = 0; i < nin; i++) {
                int iout = permVal(inp, in[i], npout);
                boolean ok = false;
                if (iout >= 0 && iout < npout) {
                    for (int j = 0; j < nout; j++) {
                        if (result[j] == iout) {
                            ok = true;
                            inpm[i] = j;
                            break;
                        }
                    }
                } else {
                    inpm[i] = iout;
                    ok = true;
                }
                if (!ok) {
                    return null;
                }
            }
            if (nout == 0) {
                return null;
            }
            return new MapSplit(
                    Arrays.copyOf(result, nout), fromInternal(nin, inpm, nout, Arrays.copyOf(outpm, nout), constant));
        }
        // C's astMalloc gives no array, and so no split, for no inputs.
        if (nin == 0) {
            return null;
        }
        int[] result = new int[nin];
        for (int i = 0; i < nin; i++) {
            result[i] = permVal(inp, in[i], npout);
            if (result[i] < 0) {
                return null;
            }
            for (int j = 0; j < i; j++) {
                if (result[j] == result[i]) {
                    return null;
                }
            }
        }
        return new MapSplit(result, new UnitMap(nin));
    }

    // ------------------------------------------------------------------
    // Equality
    // ------------------------------------------------------------------

    /**
     * permmap.c {@code Equal}: {@code that} is a PermMap with the same numbers of inputs and
     * outputs whose permutations, as each PermMap applies them, feed every input in the inverse
     * transformation and every output in the forward one from the same coordinate, or, where both
     * feed it a constant, from constants of the same value (two bad values being the same), whatever
     * their indices. A null permutation feeds each coordinate from the one with the same number, if
     * there is one, and otherwise from the first constant (C's {@code SAFE_PERMVAL}).
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof PermMap)) {
            return false;
        }
        PermMap other = (PermMap) that;
        int nin = getNin();
        int nout = getNout();
        if (other.getNout() != nout || other.getNin() != nin) {
            return false;
        }
        boolean inv = getInvert();
        boolean thatInv = other.getInvert();
        return samePerm(inv ? outperm : inperm, other, thatInv ? other.outperm : other.inperm, nin, nout)
                && samePerm(inv ? inperm : outperm, other, thatInv ? other.inperm : other.outperm, nout, nin);
    }

    /**
     * Whether {@code n} coordinates are fed alike by this PermMap's permutation {@code perm1} and
     * {@code that}'s {@code perm2}, each of whose values is below {@code valmax}, as permmap.c
     * {@code Equal} compares them.
     */
    private boolean samePerm(int[] perm1, PermMap that, int[] perm2, int n, int valmax) {
        for (int i = 0; i < n; i++) {
            int p1 = permVal(perm1, i, valmax);
            int p2 = permVal(perm2, i, valmax);
            if (p1 >= 0 || p2 >= 0) {
                if (p1 != p2) {
                    return false;
                }
            } else if (constantFor(p1) != that.constantFor(p2)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Simplification
    // ------------------------------------------------------------------

    /**
     * permmap.c {@code MapMerge}. The run of PermMaps and UnitMaps around this PermMap is replaced
     * by one Mapping applied forward, whose two permutations are those of the run composed, each
     * constant the run selects held once: a UnitMap if both permutations are null and there are as
     * many outputs as inputs, and otherwise a PermMap holding only the permutations that are not
     * null. That is done if it removes a Mapping, gives a UnitMap or turns this PermMap, applied
     * inverted, forward; and, for this PermMap alone, if a permutation it holds and {@link
     * #nullPerm} does not find null becomes null, or a permutation it still needs differs from the
     * one it holds.
     *
     * <p>As in C, a null permutation of a Mapping in the run is read with {@link #permVal} bounded
     * by the Mapping's number of outputs in its own orientation (permmap.c:1030, 1222), whichever
     * permutation is read; for a null forward permutation of a PermMap with more outputs than
     * inputs and some constants, that gives the surplus outputs the bad value where {@link
     * #transformInto} gives them the first constant.
     */
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        int nmap = list.size();
        int imap1 = where;
        int imap2 = where;
        int nin;
        int nout;
        int[] inperm;
        int[] outperm;
        ConstantList con;
        PermMap permmap = null;
        if (series) {
            while (imap1 - 1 >= 0 && isPermOrUnit(list.map(imap1 - 1))) {
                imap1--;
            }
            while (imap2 + 1 < nmap && isPermOrUnit(list.map(imap2 + 1))) {
                imap2++;
            }
            // C assumes each Mapping of the run has as many inputs as the one before has outputs; a
            // list a C defect elsewhere has left with Mappings that do not fit would make it read
            // past their permutations, so such a run is not merged.
            for (int imap = imap1; imap < imap2; imap++) {
                if (appliedNout(list.map(imap), list.invert(imap))
                        != appliedNin(list.map(imap + 1), list.invert(imap + 1))) {
                    return -1;
                }
            }
            nin = appliedNin(list.map(imap1), list.invert(imap1));
            nout = appliedNout(list.map(imap2), list.invert(imap2));
            inperm = new int[nin];
            outperm = new int[nout];
            con = new ConstantList(nin + nout);
            for (int back = 0; back <= 1; back++) {
                int[] newperm = back != 0 ? outperm : inperm;
                int nperm = back != 0 ? nout : nin;
                for (int coord = 0; coord < nperm; coord++) {
                    newperm[coord] = coord;
                }
                int istart = back != 0 ? imap2 : imap1;
                int iend = back != 0 ? imap1 - 1 : imap2 + 1;
                int inc = back != 0 ? -1 : 1;
                for (int imap = istart; imap != iend; imap += inc) {
                    Mapping map = list.map(imap);
                    boolean invert = list.invert(imap) ^ (back != 0);
                    int[] perm = null;
                    int maxperm = map.getNout();
                    if (map.getClass() == PermMap.class) {
                        permmap = (PermMap) map;
                        perm = invert ? permmap.outperm : permmap.inperm;
                    }
                    int ncoordOut = appliedNout(map, invert);
                    for (int coord = 0; coord < nperm; coord++) {
                        int p = newperm[coord];
                        if (p >= 0) {
                            p = permVal(perm, p, maxperm);
                            if (p >= 0 && p < ncoordOut) {
                                newperm[coord] = p;
                            } else {
                                newperm[coord] = con.reference(permmap, p);
                            }
                        }
                    }
                }
            }
        } else {
            Mapping nominated = list.map(where);
            nin = appliedNin(nominated, list.invert(where));
            nout = appliedNout(nominated, list.invert(where));
            while (imap1 - 1 >= 0 && isPermOrUnit(list.map(imap1 - 1))) {
                Mapping map = list.map(imap1 - 1);
                nin += appliedNin(map, list.invert(imap1 - 1));
                nout += appliedNout(map, list.invert(imap1 - 1));
                imap1--;
            }
            while (imap2 + 1 < nmap && isPermOrUnit(list.map(imap2 + 1))) {
                Mapping map = list.map(imap2 + 1);
                nin += appliedNin(map, list.invert(imap2 + 1));
                nout += appliedNout(map, list.invert(imap2 + 1));
                imap2++;
            }
            inperm = new int[nin];
            outperm = new int[nout];
            con = new ConstantList(nin + nout);
            for (int back = 0; back <= 1; back++) {
                int[] newperm = back != 0 ? outperm : inperm;
                int ninsum = 0;
                int noutsum = 0;
                for (int imap = imap1; imap <= imap2; imap++) {
                    Mapping map = list.map(imap);
                    boolean invert = list.invert(imap) ^ (back != 0);
                    int[] perm = null;
                    int maxperm = map.getNout();
                    if (map.getClass() == PermMap.class) {
                        permmap = (PermMap) map;
                        perm = invert ? permmap.outperm : permmap.inperm;
                    }
                    int ncoordIn = appliedNin(map, invert);
                    int ncoordOut = appliedNout(map, invert);
                    for (int coord = 0; coord < ncoordIn; coord++) {
                        int p = permVal(perm, coord, maxperm);
                        if (p >= 0 && p < ncoordOut) {
                            newperm[coord + ninsum] = p + noutsum;
                        } else {
                            newperm[coord + ninsum] = con.reference(permmap, p);
                        }
                    }
                    ninsum += ncoordIn;
                    noutsum += ncoordOut;
                }
            }
        }

        boolean storeIn = false;
        for (int coord = 0; coord < nin; coord++) {
            if (coord < nout) {
                storeIn = storeIn || inperm[coord] != coord;
            } else {
                storeIn = storeIn || inperm[coord] != -1;
            }
            if (inperm[coord] < 0 && ++inperm[coord] == 0) {
                inperm[coord] = nout;
            }
        }
        boolean storeOut = false;
        for (int coord = 0; coord < nout; coord++) {
            if (coord < nin) {
                storeOut = storeOut || outperm[coord] != coord;
            } else {
                storeOut = storeOut || outperm[coord] != -1;
            }
            if (outperm[coord] < 0 && ++outperm[coord] == 0) {
                outperm[coord] = nin;
            }
        }

        int ngone = imap2 - imap1;
        boolean unit = !storeIn && !storeOut && nin == nout;
        boolean simpler = ngone != 0 || unit || list.invert(where);
        permmap = (PermMap) list.map(where);
        if (!simpler) {
            simpler = (!storeIn && !permmap.nullPerm(false)) || (!storeOut && !permmap.nullPerm(true));
        }
        // C indexes the held arrays directly, and dereferences a null one when a constant fills a
        // coordinate the null permutation leaves without a partner (PERMVAL gives -1, read as the
        // first constant); a held array is read here through permVal with the maxperm MapMerge
        // uses for the PermMap, which gives C's values wherever C has an array.
        int heldMax = permmap.getNout();
        if (!simpler && storeIn) {
            for (int coord = 0; coord < nin; coord++) {
                simpler = inperm[coord] != permVal(permmap.inperm, coord, heldMax);
                if (simpler) {
                    break;
                }
            }
        }
        if (!simpler && storeOut) {
            for (int coord = 0; coord < nout; coord++) {
                simpler = outperm[coord] != permVal(permmap.outperm, coord, heldMax);
                if (simpler) {
                    break;
                }
            }
        }
        if (!simpler) {
            return -1;
        }
        Mapping replacement = unit
                ? new UnitMap(nin)
                : fromInternal(nin, storeIn ? inperm : null, nout, storeOut ? outperm : null, con.values());
        list.replaceRangeWith(imap1, imap2, replacement);
        return imap1;
    }

    /** Whether {@code map} is of class PermMap or UnitMap, as permmap.c {@code MapMerge} compares class names. */
    private static boolean isPermOrUnit(Mapping map) {
        return map.getClass() == PermMap.class || map.getClass() == UnitMap.class;
    }

    /**
     * The constants a permutation composed by permmap.c {@code MapMerge} selects, each held once,
     * in the order first met; C's {@code con} and {@code ncon}.
     */
    private static final class ConstantList {
        private final double[] con;
        private int ncon;

        ConstantList(int size) {
            con = new double[size];
        }

        /**
         * The entry C's {@code MapMerge} puts in a composed permutation for index {@code p} of
         * {@code permmap} that is not a coordinate: -1 for the bad value, which is what {@code p}
         * gives if it is not negative or {@code permmap} has no constants, and otherwise {@code
         * -icon - 2} for the constant it selects, held at {@code icon}.
         */
        int reference(PermMap permmap, int p) {
            double constant;
            if (p < 0 && permmap.constant != null) {
                constant = permmap.constantFor(p);
            } else {
                constant = AST__BAD;
            }
            if (constant == AST__BAD) {
                return -1;
            }
            int icon;
            for (icon = 0; icon < ncon; icon++) {
                if (con[icon] == constant) {
                    break;
                }
            }
            if (icon == ncon) {
                con[ncon++] = constant;
            }
            return -icon - 2;
        }

        /** The constants held, or null if there are none. */
        double[] values() {
            return ncon != 0 ? con : null;
        }
    }

    /**
     * permmap.c {@code NullPerm}: whether the forward permutation, if {@code forward}, or the
     * inverse one otherwise, is null: not held, or taking each coordinate from the one with the
     * same number. As in C, the permutation held is checked over as many elements as the PermMap
     * has outputs, or inputs, in its current orientation; an element beyond those held, which C
     * would read past the end of its array when the PermMap is inverted, is taken as C's {@code
     * SAFE_PERMVAL} (permmap.c) takes it, as -1, the bad value, which is not null.
     */
    boolean nullPerm(boolean forward) {
        int[] perm = forward ? outperm : inperm;
        if (perm == null) {
            return true;
        }
        int n = forward ? getNout() : getNin();
        for (int i = 0; i < n; i++) {
            int value = i < perm.length ? perm[i] : -1;
            if (value != i) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Transformation
    // ------------------------------------------------------------------

    /**
     * The permutation the transformation in direction {@code forward} applies: the inverse one
     * when {@code forward} equals the Invert attribute (permmap.c {@code Transform}).
     */
    private int[] permFor(boolean forward) {
        return getInvert() == forward ? inperm : outperm;
    }

    /**
     * The coordinate (or, if negative, constant) that output {@code coord} of the transformation
     * in direction {@code forward} takes, as C's {@code PERMVAL} macro (permmap.c) finds it. A
     * null permutation gives {@code coord} itself if it is below {@code maxperm}, and otherwise
     * -1, which selects the first constant: {@code maxperm} is the number of outputs of the
     * transformation when it applies the inverse permutation, so this arises only for a null
     * forward permutation with more outputs than inputs, whose surplus outputs C gives the first
     * constant, or the bad value if there are no constants.
     */
    private static int permVal(int[] perm, int coord, int maxperm) {
        if (perm != null) {
            return perm[coord];
        }
        return coord < maxperm ? coord : -1;
    }

    /** C's {@code maxperm} (permmap.c {@code Transform}) for the transformation in direction {@code forward}. */
    private int maxPerm(boolean forward, int ncoordIn, int ncoordOut) {
        return getInvert() == forward ? ncoordOut : ncoordIn;
    }

    /**
     * C's {@code astGetInPerm}: a copy of the inverse permutation as stored, whichever way the
     * PermMap is applied, of as many elements as the PermMap now has inputs; for a null permutation,
     * each input's own number.
     */
    int[] storedInPerm() {
        return storedPerm(inperm, getNin());
    }

    /**
     * C's {@code astGetOutPerm}: a copy of the forward permutation as stored, whichever way the
     * PermMap is applied, of as many elements as the PermMap now has outputs; for a null
     * permutation, each output's own number.
     */
    int[] storedOutPerm() {
        return storedPerm(outperm, getNout());
    }

    /** {@code n} elements of {@code perm}, or the numbers from zero if it is null. */
    private static int[] storedPerm(int[] perm, int n) {
        if (perm == null) {
            int[] result = new int[n];
            for (int i = 0; i < n; i++) {
                result[i] = i;
            }
            return result;
        }
        return Arrays.copyOf(perm, n);
    }

    /** Constant {@code -p}, or the bad value if there is no such constant. */
    double constantFor(int p) {
        int i = -p - 1;
        return constant != null && i < constant.length ? constant[i] : AST__BAD;
    }

    /**
     * Permutes the coordinates as C's {@code Transform} (permmap.c) does: each output takes the
     * input the permutation selects, with a bad input giving a bad output, or the constant it
     * selects, or the bad value. A null permutation selects the input with the same number (see
     * {@link #permVal}).
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        int[] perm = permFor(forward);
        int ncoordIn = in.length;
        int ncoordOut = forward ? getNout() : getNin();
        int maxperm = maxPerm(forward, ncoordIn, ncoordOut);
        for (int coord = 0; coord < ncoordOut; coord++) {
            int p = permVal(perm, coord, maxperm);
            double[] o = out[coord];
            if (p >= 0 && p < ncoordIn) {
                double[] a = in[p];
                for (int i = 0; i < npoint; i++) {
                    double v = a[i];
                    o[i] = isBad(v) ? AST__BAD : v;
                }
            } else if (p < 0) {
                Arrays.fill(o, 0, npoint, constantFor(p));
            } else {
                Arrays.fill(o, 0, npoint, AST__BAD);
            }
        }
    }

    /**
     * NaN protocol: inputs are copied as they are, and a bad constant, or a coordinate given the
     * bad value, is NaN.
     */
    @Override
    void transformIntoNan(double[][] in, int npoint, boolean forward, double[][] out) {
        int[] perm = permFor(forward);
        int ncoordIn = in.length;
        int ncoordOut = forward ? getNout() : getNin();
        int maxperm = maxPerm(forward, ncoordIn, ncoordOut);
        for (int coord = 0; coord < ncoordOut; coord++) {
            int p = permVal(perm, coord, maxperm);
            double[] o = out[coord];
            if (p >= 0 && p < ncoordIn) {
                System.arraycopy(in[p], 0, o, 0, npoint);
            } else {
                double c = p < 0 ? constantFor(p) : AST__BAD;
                Arrays.fill(o, 0, npoint, isBad(c) ? Double.NaN : c);
            }
        }
    }
}
