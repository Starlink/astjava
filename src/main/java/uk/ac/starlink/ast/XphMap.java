package uk.ac.starlink.ast;

/**
 * A Mapping between grid coordinates within different types of HEALPix projection. The available
 * types are:
 *
 * <ul>
 *   <li>"HPX0": an HPX projection centred on RA=0h ({@link #AST__HPX0}).
 *   <li>"HPX12": an HPX projection centred on RA=12h ({@link #AST__HPX12}).
 *   <li>"XPHN": an XPH ("butterfly") projection centred on the north pole ({@link #AST__XPHN}).
 *   <li>"XPHS": an XPH ("butterfly") projection centred on the south pole ({@link #AST__XPHS}).
 * </ul>
 *
 * <p>The HPX projection is described in "Mapping on the HEALPix grid" by Calabretta and Roukema,
 * A&amp;A, 2005. The XPH projection is described in "Representing the 'butterfly' projection in
 * FITS - projection code XPH" by Calabretta and Lowe, PASA, 2018.
 *
 * <p>The forward transformation of an XphMap transforms from grid coordinates within the projection
 * type given when it was created into grid coordinates within an HPX12 projection; a position
 * outside the part of the grid the projection uses is bad. The HEALPix order gives the size of the
 * grid: each facet has {@code 2^order} pixels along each edge.
 *
 * <p>The XphMap class does not define any new attributes or methods beyond those which are
 * applicable to all Mappings. As C's {@code astXphMap} is protected, the class and its constructor
 * are package-private: XphMaps are made by the classes that need them, and otherwise read from a
 * dump.
 *
 * <p>The grid indices of a position are whole numbers held in doubles, as in the C library's
 * hardened transformation, so that a position any distance from the grid is placed in its cell
 * (docs/rust-c-differences.md, "XphMap positions far from the grid"). Any input value that is bad
 * or not finite makes both outputs bad.
 *
 * <p>Ported from Rust {@code mappings/xphmap.rs} and C {@code xphmap.c}.
 */
final class XphMap extends Mapping {

    /** An HPX projection centred on RA=0h (C's {@code AST__HPX0}, xphmap.h). */
    static final int AST__HPX0 = 0;

    /** An HPX projection centred on RA=12h (C's {@code AST__HPX12}). */
    static final int AST__HPX12 = 1;

    /** An XPH projection centred on the north pole (C's {@code AST__XPHN}). */
    static final int AST__XPHN = 2;

    /** An XPH projection centred on the south pole (C's {@code AST__XPHS}). */
    static final int AST__XPHS = 3;

    /** The highest projection type (C's {@code AST__MXPRJHPX}). */
    static final int AST__MXPRJHPX = 3;

    /** The highest HEALPix order (C's {@code AST__MXORDHPX}). */
    static final int AST__MXORDHPX = 27;

    /** The name a dump gives each projection type, indexed by type (C's {@code proj_name}). */
    private static final String[] PROJ_NAME = {"HPX0", "HPX12", "XPHN", "XPHS"};

    /** The comment a dump writes with each name (C's {@code proj_comm}). */
    private static final String[] PROJ_COMM = {
        "HPX projection centred on RA=0h",
        "HPX projection centred on RA=12h",
        "XPH projection centred on north pole",
        "XPH projection centred on south pole"
    };

    /** The HEALPix order (C's {@code order}). */
    private final int order;

    /** The projection type the forward transformation maps from (C's {@code type}). */
    private final int type;

    /**
     * Creates an XphMap, as C's {@code astInitXphMap} does: two inputs and two outputs, both
     * transformations defined.
     *
     * @param order the HEALPix order of the HPX transformation, 0 to {@link #AST__MXORDHPX}
     * @param type the type of projection corresponding to the inputs of the XphMap: {@link
     *     #AST__HPX0}, {@link #AST__HPX12}, {@link #AST__XPHN} or {@link #AST__XPHS}
     * @throws AstException with status {@code AST__INTER} if {@code order} or {@code type} is out
     *     of range
     */
    XphMap(int order, int type) {
        super(2, 2, true, true);
        if (order < 0 || order > AST__MXORDHPX) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astInitXphMap(XphMap): Invalid order supplied (" + order + ") (internal programming error).");
        } else if (type < 0 || type > AST__MXPRJHPX) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astInitXphMap(XphMap): Invalid projection type supplied (" + type
                            + ") (internal programming error).");
        }
        this.order = order;
        this.type = type;
    }

    /**
     * Loads an XphMap from its description, as C's {@code astLoadXphMap} does: the order is item
     * {@code Order}, 19 if absent, and the projection type is item {@code Type}, matched to the
     * type names ignoring case and trailing white space, HPX12 if absent.
     *
     * <p>The pinned C stores whatever order and numbers of inputs and outputs it reads; its
     * transformation shifts by the order, reads two inputs and writes two outputs. The hardened C
     * library refuses the others when loading, with the messages used here.
     *
     * @throws AstException with status {@code AST__OPT} if the type is no projection name, or
     *     {@code AST__LDERR} if the order is outside the range the constructor accepts or the
     *     XphMap as created does not have two inputs and two outputs
     */
    XphMap(NativeNode node) {
        super(node);
        NativeNode part = node.section("XphMap");
        int ord = part.readInt("Order", 19);
        String text = part.readString("Type", PROJ_NAME[AST__HPX12]);
        int t = 0;
        while (t <= AST__MXPRJHPX && !chrMatch(text, PROJ_NAME[t])) {
            t++;
        }
        if (t > AST__MXPRJHPX) {
            throw Ast.err(
                    AstException.AST__OPT,
                    "astRead(XphMap): Illegal value '" + text + "' supplied for the XphMap component 'Type'.");
        }
        if (ord < 0 || ord > AST__MXORDHPX) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoad(XphMap): The HEALPix order read for a XphMap (" + ord + ") is not in the range 0 to "
                            + AST__MXORDHPX + ".");
        }
        if (createdNin() != 2 || createdNout() != 2) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoad(XphMap): Invalid numbers of inputs (" + createdNin() + ") and outputs (" + createdNout()
                            + ") read for a XphMap - there should be 2 and 2.");
        }
        this.order = ord;
        this.type = t;
    }

    /** The HEALPix order. */
    int getOrder() {
        return order;
    }

    /** The projection type the forward transformation maps from, {@link #AST__HPX0} to {@link #AST__XPHS}. */
    int getType() {
        return type;
    }

    @Override
    String dumpComment() {
        return "HPX variant mapping";
    }

    /** Writes the order and the projection type's name, as C's {@code Dump} (xphmap.c) does. */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        node.writeInt("Order", true, true, order, "HEALPix order");
        node.writeString("Type", true, true, PROJ_NAME[type], PROJ_COMM[type]);
    }

    /**
     * xphmap.c {@code GetIsLinear}: only an HPX12 XphMap is linear, though even that one makes
     * positions outside the used part of the grid bad.
     */
    @Override
    boolean isLinear() {
        return type == AST__HPX12;
    }

    // ------------------------------------------------------------------
    // Transformation
    // ------------------------------------------------------------------

    /**
     * C's {@code Transform} (xphmap.c). The forward transformation maps from the XphMap's
     * projection type to HPX12, the inverse from HPX12 to the type. A cell of the grid holds its
     * boundaries on the low RA edges, and those on the high RA edges belong to the neighbouring
     * cell.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        boolean fwd = effectiveForward(forward);
        int nppf = 1 << order;
        double[] xin = in[0];
        double[] yin = in[1];
        double[] xout = out[0];
        double[] yout = out[1];
        double[] xy = new double[2];
        for (int p = 0; p < npoint; p++) {
            double x = xin[p];
            double y = yin[p];
            if (isBad(x) || isBad(y)) {
                xy[0] = AST__BAD;
                xy[1] = AST__BAD;
            } else if (fwd) {
                forwardPoint(x, y, nppf, xy);
            } else {
                inversePoint(x, y, nppf, xy);
            }
            xout[p] = xy[0];
            yout[p] = xy[1];
        }
    }

    /**
     * The cell of the HPX layout holding (x, y), as C's {@code Transform} finds it: the
     * zero-based grid indices {@code ceil(x - 1.5)} and {@code ceil(y - 1.5)}, and their facet
     * indices, each divided by {@code nppf} and rounded towards zero. The result is the sum of the
     * grid indices plus one, or NaN when the facet indices are not those of a facet of the layout
     * (both 0 to 4 and differing by at most 1).
     *
     * <p>Rounding towards zero gives facet index 0 to a cell index from {@code -(nppf - 1)} to -1,
     * which is outside the grid, so a position less than one facet left of or below the grid is
     * placed in a bottom-left facet, and the callers accept it wherever its sum is in the used part
     * of the layout, as C does (docs/c-library-bugs.md, "An XphMap accepts positions up to a facet
     * left of or below its grid").
     */
    private static double hpxCellSum(double x, double y, int nppf) {
        double ix = Math.ceil(x - 1.5);
        double iy = Math.ceil(y - 1.5);
        double fx = trunc(ix / nppf);
        double fy = trunc(iy / nppf);
        if (fx >= 0 && fx < 5 && fy >= 0 && fy < 5 && Math.abs(fx - fy) <= 1) {
            return ix + iy + 1;
        }
        return Double.NaN;
    }

    /** C's {@code trunc}: {@code v} rounded towards zero. */
    private static double trunc(double v) {
        return v < 0 ? Math.ceil(v) : Math.floor(v);
    }

    private static void bad(double[] xy) {
        xy[0] = AST__BAD;
        xy[1] = AST__BAD;
    }

    /** The forward transformation of one good position, from the projection type to HPX12, into {@code xy}. */
    private void forwardPoint(double x, double y, int nppf, double[] xy) {
        int n2 = 2 * nppf;
        int n3 = 3 * nppf;
        int n4 = 4 * nppf;
        int n5 = 5 * nppf;
        int n6 = 6 * nppf;
        int n9 = 9 * nppf;
        switch (type) {
            case AST__HPX12: {
                // A unit transformation, except that positions outside the used part of the grid
                // (the bottom left half of the bottom left facet and the top right half of the top
                // right facet, and outside the facets) are bad.
                double s = hpxCellSum(x, y, nppf);
                if (Double.isNaN(s) || s <= nppf || s > n9) {
                    bad(xy);
                } else {
                    xy[0] = x;
                    xy[1] = y;
                }
                break;
            }
            case AST__HPX0: {
                // The bottom left and top right halves of the whole-sky map swap places.
                double s = hpxCellSum(x, y, nppf);
                if (Double.isNaN(s) || s <= nppf || s > n9) {
                    bad(xy);
                } else if (s <= n5) {
                    xy[0] = x + n2;
                    xy[1] = y + n2;
                } else {
                    xy[0] = x - n2;
                    xy[1] = y - n2;
                }
                break;
            }
            case AST__XPHN:
                // By the gore holding the position; a gore holds its low RA boundaries but not its
                // high RA ones.
                if (x < n2 + 0.5 && y >= n2 + 0.5) {
                    // Gore 0.
                    double s = Math.floor(x - 0.5) + Math.floor(y - 0.5) + 1;
                    if (s < n5 && s >= n3) {
                        xy[0] = n4 + 1.0 - x;
                        xy[1] = n6 + 1.0 - y;
                    } else {
                        bad(xy);
                    }
                } else if (x >= n2 + 0.5 && y > n2 + 0.5) {
                    // Gore 3.
                    double d = Math.floor(x - 0.5) - Math.ceil(y - 1.5);
                    if (d >= -nppf && d < nppf) {
                        xy[0] = y - nppf;
                        xy[1] = n5 + 1.0 - x;
                    } else {
                        bad(xy);
                    }
                } else if (x > n2 + 0.5 && y <= n2 + 0.5) {
                    // Gore 2.
                    double s = Math.ceil(x - 1.5) + Math.ceil(y - 1.5) + 1;
                    if (s > n3 && s <= n5) {
                        xy[0] = x - n2;
                        xy[1] = y;
                    } else {
                        bad(xy);
                    }
                } else {
                    // Gore 1.
                    double d = Math.ceil(x - 1.5) - Math.floor(y - 0.5);
                    if (d > -nppf && d <= nppf) {
                        xy[0] = n5 + 1.0 - y;
                        xy[1] = n3 + x;
                    } else {
                        bad(xy);
                    }
                }
                break;
            case AST__XPHS:
                if (x < n2 + 0.5 && y <= n2 + 0.5) {
                    // Gore 0.
                    double d = Math.floor(x - 0.5) - Math.ceil(y - 1.5);
                    if (d >= -nppf && d < nppf) {
                        xy[0] = n2 + y;
                        xy[1] = n4 + 1.0 - x;
                    } else {
                        bad(xy);
                    }
                } else if (x >= n2 + 0.5 && y < n2 + 0.5) {
                    // Gore 3.
                    double s = Math.floor(x - 0.5) + Math.floor(y - 0.5) + 1;
                    if (s >= n3 && s < n5) {
                        xy[0] = n5 + 1.0 - x;
                        xy[1] = n3 + 1.0 - y;
                    } else {
                        bad(xy);
                    }
                } else if (x > n2 + 0.5 && y >= n2 + 0.5) {
                    // Gore 2.
                    double d = Math.ceil(x - 1.5) - Math.floor(y - 0.5);
                    if (d <= nppf && d > -nppf) {
                        xy[0] = n4 + 1 - y;
                        xy[1] = x - n2;
                    } else {
                        bad(xy);
                    }
                } else {
                    // Gore 1.
                    double s = Math.ceil(x - 1.5) + Math.ceil(y - 1.5) + 1;
                    if (s <= n5 && s > n3) {
                        xy[0] = n3 + x;
                        xy[1] = nppf + y;
                    } else {
                        bad(xy);
                    }
                }
                break;
            default:
                throw invalidType();
        }
    }

    /**
     * The inverse transformation of one good position, from HPX12 to the projection type, into
     * {@code xy}: positions outside the used part of the HPX12 grid are bad, and the others are
     * placed by the half (HPX0) or quarter (XPH) of the sky they lie in.
     */
    private void inversePoint(double x, double y, int nppf, double[] xy) {
        int n2 = 2 * nppf;
        int n3 = 3 * nppf;
        int n4 = 4 * nppf;
        int n5 = 5 * nppf;
        int n6 = 6 * nppf;
        int n7 = 7 * nppf;
        int n9 = 9 * nppf;
        double s = hpxCellSum(x, y, nppf);
        if (Double.isNaN(s) || s <= nppf || s > n9) {
            bad(xy);
            return;
        }
        switch (type) {
            case AST__HPX12:
                xy[0] = x;
                xy[1] = y;
                break;
            case AST__HPX0:
                if (s <= n5) {
                    xy[0] = x + n2;
                    xy[1] = y + n2;
                } else {
                    xy[0] = x - n2;
                    xy[1] = y - n2;
                }
                break;
            case AST__XPHN:
                if (s <= n3) {
                    // Gore 2.
                    xy[0] = n2 + x;
                    xy[1] = y;
                } else if (s <= n5) {
                    // Gore 3.
                    xy[0] = n5 + 1.0 - y;
                    xy[1] = nppf + x;
                } else if (s <= n7) {
                    // Gore 0.
                    xy[0] = n4 + 1.0 - x;
                    xy[1] = n6 + 1.0 - y;
                } else {
                    // Gore 1.
                    xy[0] = y - n3;
                    xy[1] = n5 + 1.0 - x;
                }
                break;
            case AST__XPHS:
                if (s <= n3) {
                    // Gore 2.
                    xy[0] = n2 + y;
                    xy[1] = n4 + 1.0 - x;
                } else if (s <= n5) {
                    // Gore 3.
                    xy[0] = n5 + 1.0 - x;
                    xy[1] = n3 + 1.0 - y;
                } else if (s <= n7) {
                    // Gore 0.
                    xy[0] = n4 + 1.0 - y;
                    xy[1] = x - n2;
                } else {
                    // Gore 1.
                    xy[0] = x - n3;
                    xy[1] = y - nppf;
                }
                break;
            default:
                throw invalidType();
        }
    }

    private AstException invalidType() {
        return Ast.err(
                AstException.AST__INTER,
                "astTransform(XphMap): Invalid projection type encountered (" + type
                        + ") (internal programming error).");
    }

    // ------------------------------------------------------------------
    // Equality
    // ------------------------------------------------------------------

    /** xphmap.c {@code Equal}: {@code that} is an XphMap with the same Invert attribute, projection type and order. */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof XphMap)) {
            return false;
        }
        XphMap other = (XphMap) that;
        return getInvert() == other.getInvert() && type == other.type && order == other.order;
    }

    // ------------------------------------------------------------------
    // Simplification
    // ------------------------------------------------------------------

    /**
     * xphmap.c {@code MapMerge}: in series, this XphMap and an adjacent XphMap (the one before it
     * if that is an XphMap, otherwise the one after), each applied with the Invert value the list
     * gives it, become a UnitMap if they are equal and opposite: if inverting the first makes it
     * equal to the second. Nothing else merges; an HPX12 XphMap is not a UnitMap, since it makes
     * positions outside the used part of the grid bad. Each Invert attribute is put back as it
     * was, set or unset.
     */
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        if (!series) {
            return -1;
        }
        int imap1 = -1;
        // C compares the class names, as here.
        if (where > 0 && "XphMap".equals(list.map(where - 1).astClass())) {
            imap1 = where - 1;
        } else if (where < list.size() - 1
                && "XphMap".equals(list.map(where + 1).astClass())) {
            imap1 = where;
        }
        if (imap1 == -1) {
            return -1;
        }
        int imap2 = imap1 + 1;
        Mapping map1 = list.map(imap1);
        Mapping map2 = list.map(imap2);
        int saved1 = map1.swapInvert(list.invert(imap1));
        int saved2 = map2.swapInvert(list.invert(imap2));
        boolean cancel;
        try {
            map1.invert();
            cancel = map1.astEqual(map2);
            map1.invert();
        } finally {
            map2.restoreInvert(saved2);
            map1.restoreInvert(saved1);
        }
        if (!cancel) {
            return -1;
        }
        list.replacePairWith(imap1, new UnitMap(2), false);
        return imap1;
    }
}
