package uk.ac.starlink.ast;

import java.util.Objects;

/**
 * A Mapping which normalises coordinate values using the {@link Frame#norm} method of a supplied
 * Frame. The number of inputs and outputs of a NormMap are both equal to the number of axes in
 * the supplied Frame.
 *
 * <p>The forward and inverse transformation of a NormMap are both defined but are identical (that
 * is, they do not form a real inverse pair in that the inverse transformation does not undo the
 * normalisation, instead it reapplies it). However, the {@link #simplify} method will replace
 * neighbouring pairs of forward and inverse NormMaps by a single UnitMap (so long as the Frames
 * encapsulated by the two NormMaps are equal - i.e. have the same class and the same attribute
 * values). This means, for instance, that if a CmpMap contains a NormMap, the CmpMap will still
 * cancel with its own inverse. Simplification also replaces a run of equal NormMaps applied in
 * the same direction by one of them, a NormMap whose Frame simplifies by a NormMap of the
 * simplified Frame, and a NormMap of a plain Frame, whose normalisation does nothing, by a
 * UnitMap.
 *
 * <p>The NormMap class does not define any new attributes or methods beyond those which are
 * applicable to all Mappings.
 *
 * <p>A NormMap holds the Frame it is given, not a copy, as C's {@code astNormMap} does: later
 * changes to the Frame change the NormMap. Each point is normalised as it stands, a bad
 * coordinate included, so the Frame decides what a bad value means (a SkyFrame still normalises
 * the longitude of a point whose latitude is bad); a NaN is given to the Frame as {@link
 * #AST__BAD}, and the Mapping never gives a NaN.
 *
 * <p>Ported from Rust {@code mappings/normmap.rs} and C {@code normmap.c}.
 */
public class NormMap extends Mapping {

    /** The Frame whose normalisation the NormMap applies (C's {@code frame}). */
    private Frame frame;

    /**
     * Creates a NormMap.
     *
     * @param frame the Frame which is to be used to normalise the supplied axis values. The NormMap
     *     holds it, not a copy
     * @throws NullPointerException if {@code frame} is null
     */
    public NormMap(Frame frame) {
        this(Objects.requireNonNull(frame, "frame"), true);
    }

    /**
     * C's {@code astInitNormMap} (normmap.c): as many inputs and outputs as {@code frame} has axes,
     * both directions defined, holding {@code frame}, which is marked shared if {@code share}, as
     * C's {@code astClone} of a Frame its caller keeps makes it. A Frame only the new NormMap refers
     * to, as one made within a computation, is not marked.
     */
    NormMap(Frame frame, boolean share) {
        super(frame.getNaxes(), frame.getNaxes(), true, true);
        this.frame = frame;
        if (share) {
            frame.markShared();
        }
    }

    /**
     * Loads a NormMap from its description, as C's {@code astLoadNormMap} does: the Frame is item
     * {@code Frame}.
     *
     * <p>The pinned C stores what it reads (the PR that hardens it refuses these too). With no
     * Frame, or an Object that is not a Frame, its transformation fails. With Nin equal to Nout but
     * more than the Frame's axes it transforms, normalising only the Frame's axes, but its {@code
     * MapMerge} replaces it with a Mapping of the Frame's axes and its {@code MapSplit} picks the
     * Frame's axes by input number, an input beyond them being none of the Frame's axes (a plain
     * Frame gives an axis of default attributes); with fewer, the Frame's {@code astNorm} reads and writes
     * beyond the values of a point; and with Nin and Nout different, its transformation copies as
     * many values as a point has to the outputs, so it writes beyond the outputs or leaves some
     * unwritten, depending on the direction.
     *
     * @throws AstException with status {@code AST__LDERR} if the Frame is missing or is not a
     *     Frame, or the NormMap does not have one input and one output for each of the Frame's axes
     */
    NormMap(NativeNode node) {
        super(node);
        NativeNode desc = node.section("NormMap").readObject("Frame");
        if (desc == null) {
            throw Ast.err(AstException.AST__LDERR, "astLoadNormMap(NormMap): The NormMap has no Frame.");
        }
        AstObject obj = ObjectRegistry.loadNested(desc, "Frame");
        if (!(obj instanceof Frame)) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadNormMap(NormMap): The Frame item is a " + obj.astClass() + ", not a Frame.");
        }
        frame = (Frame) obj;
        int naxes = frame.getNaxes();
        if (createdNin() != naxes || createdNout() != naxes) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadNormMap(NormMap): The NormMap read has " + createdNin() + " inputs and " + createdNout()
                            + " outputs, but its Frame has " + naxes + " axes.");
        }
    }

    @Override
    String dumpComment() {
        return "Normalise axis values";
    }

    /** Writes the Frame, as C's {@code Dump} (normmap.c) does. */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        node.writeObject("Frame", true, true, NativeNode.of(frame), "Frame defining the normalisation");
    }

    /** Gives the copy a copy of the Frame, as C's {@code Copy} (normmap.c) does. */
    @Override
    void deepCopy() {
        super.deepCopy();
        frame = (Frame) frame.copy();
    }

    // ------------------------------------------------------------------
    // Transformation
    // ------------------------------------------------------------------

    /**
     * C's {@code Transform} (normmap.c): each point, in either direction, normalised by the Frame
     * ({@link Frame#norm}). A NaN input is given to the Frame as {@link #AST__BAD}, which is what C
     * receives for a bad value, and a NaN the Frame gives is returned as {@link #AST__BAD}.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        int ncoord = in.length;
        double[] work = new double[ncoord];
        for (int p = 0; p < npoint; p++) {
            for (int c = 0; c < ncoord; c++) {
                double v = in[c][p];
                work[c] = Double.isNaN(v) ? AST__BAD : v;
            }
            frame.norm(work);
            for (int c = 0; c < ncoord; c++) {
                double v = work[c];
                out[c][p] = Double.isNaN(v) ? AST__BAD : v;
            }
        }
    }

    /** The rate of change: one where the output is the input, zero elsewhere ({@code Rate}, normmap.c). */
    @Override
    double rateAt(double[] at, int ax1, int ax2) {
        return ax1 == ax2 ? 1.0 : 0.0;
    }

    // ------------------------------------------------------------------
    // Equality
    // ------------------------------------------------------------------

    /**
     * normmap.c {@code Equal}: {@code that} is a NormMap with the same Invert attribute whose Frame
     * is equal to this one's ({@link #astEqual}).
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof NormMap)) {
            return false;
        }
        NormMap other = (NormMap) that;
        return getInvert() == other.getInvert() && frame.astEqual(other.frame);
    }

    // ------------------------------------------------------------------
    // Simplification, splitting and Regions
    // ------------------------------------------------------------------

    /**
     * normmap.c {@code MapMerge}, in C's order. If simplifying the Frame gives a different Object,
     * the NormMap is replaced by a NormMap of the simplified Frame; otherwise, if the Frame is a
     * plain Frame (its class exactly {@code Frame}), whose normalisation does nothing, by a UnitMap.
     * Otherwise, in series, the NormMap and a neighbour that is a NormMap applied in the other
     * direction with an equal Frame, the lower neighbour first, are both replaced by UnitMaps,
     * applied forward; failing that, each NormMap in the run that follows it, applied in the same
     * direction with an equal Frame, is replaced by a UnitMap. The NormMap's own Invert attribute
     * is neither read nor changed, as a NormMap's two directions are the same.
     */
    // C compares the pointers: whether astSimplify returned the Frame it was given.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        Mapping smap = frame.simplify();
        if (smap != frame) {
            if (!(smap instanceof Frame)) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "astMapMerge(NormMap): Simplifying a " + frame.astClass() + " gave a " + smap.astClass()
                                + ", not a Frame (internal AST programming error).");
            }
            list.set(where, new NormMap((Frame) smap, false), list.invert(where));
            return where;
        }
        if ("Frame".equals(smap.astClass())) {
            list.set(where, new UnitMap(smap.getNin()), list.invert(where));
            return where;
        }
        if (!series) {
            return -1;
        }
        boolean inv = list.invert(where);
        int cancel = -1;
        int naxes = 0;
        if (where > 0 && list.map(where - 1) instanceof NormMap && inv != list.invert(where - 1)) {
            if (frame.astEqual(((NormMap) list.map(where - 1)).frame)) {
                cancel = where - 1;
            }
            naxes = getNout();
        }
        if (cancel == -1
                && where + 1 < list.size()
                && list.map(where + 1) instanceof NormMap
                && inv != list.invert(where + 1)) {
            if (frame.astEqual(((NormMap) list.map(where + 1)).frame)) {
                cancel = where + 1;
            }
            naxes = getNin();
        }
        if (cancel != -1) {
            list.set(where, new UnitMap(naxes), false);
            list.set(cancel, new UnitMap(naxes), false);
            return Math.min(cancel, where);
        }
        int result = -1;
        naxes = getNin();
        cancel = where;
        while (++cancel < list.size() && list.map(cancel) instanceof NormMap) {
            if (inv == list.invert(cancel) && frame.astEqual(((NormMap) list.map(cancel)).frame)) {
                list.set(cancel, new UnitMap(naxes), list.invert(cancel));
                if (result == -1) {
                    result = cancel;
                }
            }
        }
        return result;
    }

    /**
     * normmap.c {@code MapSplit}: the parent's split if it gives one ({@link MapSplit#baseSplit},
     * which refuses an input that does not exist), and otherwise a NormMap of the chosen axes of
     * the Frame ({@link Frame#pickAxes}, which refuses an axis chosen twice), whose outputs are the
     * inputs chosen. No inputs give no split, as C's {@code astStore} of no indices gives none.
     */
    @Override
    MapSplit splitOff(int[] in) {
        MapSplit result = MapSplit.baseSplit(this, in);
        if (result != null || in.length == 0) {
            return result;
        }
        int[] axes = new int[in.length];
        for (int i = 0; i < in.length; i++) {
            axes[i] = in[i] + 1;
        }
        Frame frm2 = frame.pickAxes(in.length, axes, null);
        return new MapSplit(in.clone(), new NormMap(frm2, false));
    }

    /**
     * normmap.c {@code RemoveRegions}: the NormMap itself if removing the Regions from its Frame
     * leaves the Frame unchanged, and otherwise a copy holding the Frame that gives.
     */
    // C compares the pointers: whether astRemoveRegions returned the Frame it was given.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    @Override
    Mapping removeRegions() {
        Frame newfrm = frame.removeRegions();
        if (newfrm == frame) {
            return this;
        }
        NormMap result = (NormMap) copy();
        result.frame = newfrm;
        return result;
    }
}
