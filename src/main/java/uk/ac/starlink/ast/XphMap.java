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
 * type given when it was created into grid coordinates within an HPX12 projection. The HEALPix order
 * gives the size of the grid: each facet has {@code 2^order} pixels along each edge. Each grid is
 * divided into cells one pixel across, of which only some are used, each cell of the sky being one
 * used cell of each grid. A position is on the sky if it is in a used cell or on its boundary, and
 * is transformed by that cell; a position within the HPX projection's rounding margin of the
 * boundary is on it. A pole, which is four positions in an HPX grid, transforms to a position of the
 * same pole. An HPX grid holds an unused copy of each cell of the facet split between its bottom
 * left and top right corners, and a position in the unused copy is moved to the used copy, in both
 * directions. A position that is not on the sky, including every position outside the grid, is
 * bad.
 *
 * <p>The XphMap class does not define any new attributes or methods beyond those which are
 * applicable to all Mappings. As C's {@code astXphMap} is protected, the class and its constructor
 * are package-private: XphMaps are made by the classes that need them, and otherwise read from a
 * dump.
 *
 * <p>The grid indices of a position are whole numbers held in doubles, as in the C library, so that
 * a position any distance from the grid is placed in its cell. Any input value that is bad or not
 * finite makes both outputs bad.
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

    /**
     * The margin, in degrees, that the HPX projection allows for rounding (C's {@code
     * AST__HPXTOL}, xphmap.h): a position within it of the edge of a grid cell is on the edge.
     */
    static final double AST__HPXTOL = 1.0e-12;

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
     * <p>The transformation shifts by the order, reads two inputs and writes two outputs, so other
     * orders and numbers of inputs and outputs are refused when loading, with C's messages. The
     * order is checked first, then the type, then the numbers of inputs and outputs, as C checks
     * them, so a dump with more than one of them wrong gives C's error.
     *
     * @throws AstException with status {@code AST__LDERR} if the order is outside the range the
     *     constructor accepts or the XphMap as created does not have two inputs and two outputs,
     *     or {@code AST__OPT} if the type is no projection name
     */
    XphMap(NativeNode node) {
        super(node);
        NativeNode part = node.section("XphMap");
        int ord = part.readInt("Order", 19);
        if (ord < 0 || ord > AST__MXORDHPX) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoad(XphMap): The HEALPix order read for a XphMap (" + ord + ") is not in the range 0 to "
                            + AST__MXORDHPX + ".");
        }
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
        checkLoadedCoords(node.className, 2, 2);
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
     * projection type to HPX12, the inverse from HPX12 to the type.
     *
     * <p>Each grid is divided into square cells, one pixel across, of which only some are used:
     * each cell of the sky is one used cell of each grid. A position is on the sky if it is within
     * a used cell or on its boundary, and is transformed by the used cell that holds it; any other
     * position is bad. A position within the HPX projection's rounding margin ({@link #AST__HPXTOL}
     * degrees, {@code AST__HPXTOL * nppf / 45} pixels) of the edge of a cell is on the edge. A
     * position on the boundary between two cells belongs to the cell on its high RA side, or, if
     * that cell is not used, to a used cell on another side of it; so a pole, which is four
     * positions in an HPX grid, is transformed by one of the cells it bounds. The indices of cells
     * and facets are whole numbers held in doubles, since a position can be any distance from the
     * grid. A bad input value gives bad outputs; so does a value that is not finite, which C also
     * finds to be in no cell.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        boolean fwd = effectiveForward(forward);
        int nppf = 1 << order;
        double tol = AST__HPXTOL * nppf / 45.0;
        double[] xin = in[0];
        double[] yin = in[1];
        double[] xout = out[0];
        double[] yout = out[1];
        double[] xy = new double[2];
        Cells cells = new Cells();
        for (int p = 0; p < npoint; p++) {
            xy[0] = xin[p];
            xy[1] = yin[p];
            boolean ok = !isBadOrNonFinite(xy[0]) && !isBadOrNonFinite(xy[1]);
            if (ok) {
                ok = fwd ? forwardPoint(xy, nppf, tol, cells) : inversePoint(xy, nppf, tol, cells);
            }
            xout[p] = ok ? xy[0] : AST__BAD;
            yout[p] = ok ? xy[1] : AST__BAD;
        }
    }

    /**
     * The forward transformation of the good position {@code xy}, from the projection type to
     * HPX12, in place; false, leaving {@code xy} unchanged, if the position is not on the sky.
     */
    private boolean forwardPoint(double[] xy, int nppf, double tol, Cells cells) {
        int n2 = 2 * nppf;
        int n3 = 3 * nppf;
        int n4 = 4 * nppf;
        int n5 = 5 * nppf;
        int n6 = 6 * nppf;
        switch (type) {
            case AST__HPX12:
            case AST__HPX0: {
                // HPX12 to HPX12 is a unit transformation of the positions on the sky; a position
                // in the unused copy of a cell is moved to the used copy, as the inverse moves it.
                double s = findHpxCell(xy, nppf, tol, true, cells);
                if (Double.isNaN(s)) {
                    return false;
                }
                if (type == AST__HPX0) {
                    // HPX0 to HPX12 swaps the bottom left and top right halves of the grid.
                    double shift = s <= n5 ? n2 : -n2;
                    xy[0] += shift;
                    xy[1] += shift;
                }
                return true;
            }
            case AST__XPHN:
            case AST__XPHS: {
                // By the gore holding the used cell that holds the position.
                int gore = findXphCell(type, xy, nppf, tol, cells);
                if (gore < 0) {
                    return false;
                }
                double x = xy[0];
                double y = xy[1];
                if (type == AST__XPHN) {
                    if (gore == 0) {
                        xy[0] = n4 + 1.0 - x;
                        xy[1] = n6 + 1.0 - y;
                    } else if (gore == 3) {
                        xy[0] = y - nppf;
                        xy[1] = n5 + 1.0 - x;
                    } else if (gore == 2) {
                        xy[0] = x - n2;
                        xy[1] = y;
                    } else {
                        xy[0] = n5 + 1.0 - y;
                        xy[1] = n3 + x;
                    }
                } else {
                    if (gore == 0) {
                        xy[0] = n2 + y;
                        xy[1] = n4 + 1.0 - x;
                    } else if (gore == 3) {
                        xy[0] = n5 + 1.0 - x;
                        xy[1] = n3 + 1.0 - y;
                    } else if (gore == 2) {
                        xy[0] = n4 + 1.0 - y;
                        xy[1] = x - n2;
                    } else {
                        xy[0] = n3 + x;
                        xy[1] = nppf + y;
                    }
                }
                return true;
            }
            default:
                throw invalidType();
        }
    }

    /**
     * The inverse transformation of the good position {@code xy}, from HPX12 to the projection
     * type, in place; false, leaving {@code xy} unchanged, if the position is not on the sky. A
     * position in the unused copy of a cell is first moved to the used copy, and the result is
     * then decided by the sum of the indices of the used cell holding the position.
     */
    private boolean inversePoint(double[] xy, int nppf, double tol, Cells cells) {
        int n2 = 2 * nppf;
        int n3 = 3 * nppf;
        int n4 = 4 * nppf;
        int n5 = 5 * nppf;
        int n6 = 6 * nppf;
        int n7 = 7 * nppf;
        double s = findHpxCell(xy, nppf, tol, true, cells);
        if (Double.isNaN(s)) {
            return false;
        }
        double x = xy[0];
        double y = xy[1];
        switch (type) {
            case AST__HPX12:
                break;
            case AST__HPX0: {
                double shift = s <= n5 ? n2 : -n2;
                xy[0] = x + shift;
                xy[1] = y + shift;
                break;
            }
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
        return true;
    }

    /**
     * C's {@code EdgeCells}: the zero-based indices, on one axis, of the grid cell that owns the
     * coordinate {@code v} (the centre of the first cell being at 1.0 and its lower edge at 0.5),
     * and, if {@code v} is within {@code tol} of an edge of the cell, of the cell on the other
     * side of that edge, into {@code cell}; and the coordinate to use with each into {@code pos}:
     * {@code v}, then the coordinate of the edge, which is within the second cell. A cell owns its
     * upper edge if {@code upper}, and its lower edge otherwise.
     *
     * @return the number of cells, two if {@code v} is on the edge of a cell and one otherwise; one
     *     for a value that is not finite
     */
    private static int edgeCells(double v, double tol, boolean upper, double[] cell, double[] pos) {
        cell[0] = upper ? Math.ceil(v - 1.5) : Math.floor(v - 0.5);
        pos[0] = v;

        // The edges of the cells are at half-integer coordinates; the cells either side of the
        // nearest one have zero-based indices (edge - 1.5) and (edge - 0.5).
        double edge = Math.floor(v) + 0.5;
        if (Math.abs(v - edge) <= tol) {
            cell[1] = (cell[0] < edge - 1.0) ? edge - 0.5 : edge - 1.5;
            pos[1] = edge;
            return 2;
        }
        return 1;
    }

    /**
     * C's {@code HpxCellUsed}: the value to add to both grid coordinates of a position in the cell
     * with zero-based indices ({@code ix}, {@code iy}) of an HPX grid to get the equivalent
     * position in the used copy of the cell, zero if the cell is the used copy; NaN if the cell is
     * not used and, unless {@code wrap}, if it is an unused copy.
     *
     * <p>The grid holds five facets along each axis, of which those on its diagonal and on either
     * side of the diagonal cover the sky. The bottom left facet and the top right facet are the
     * same facet, and only one copy of each of its cells is used: the copy in the top right half of
     * the bottom left facet or in the bottom left half of the top right facet, the cells on the
     * other diagonal of the facet being used in the top right facet. NaN is given for an index
     * that is not finite.
     */
    private static double hpxCellUsed(double ix, double iy, int nppf, boolean wrap) {
        // The zero-based facet indices, offsets from the bottom left facet.
        double fx = Math.floor(ix / nppf);
        double fy = Math.floor(iy / nppf);
        if (fx >= 0 && fx < 5 && fy >= 0 && fy < 5 && Math.abs(fx - fy) <= 1) {
            // The sum of the zero-based cell indices, plus one. The unused copies, in the bottom
            // left half of the bottom left facet and the top right half of the top right facet,
            // are four facets from the used copies on both axes.
            double s = ix + iy + 1;
            if (s > nppf && s <= 9 * nppf) {
                return 0.0;
            } else if (wrap) {
                return s <= nppf ? 4 * nppf : -4 * nppf;
            }
        }
        return Double.NaN;
    }

    /**
     * The cells on each side of a position, as {@link #edgeCells} finds them for each axis: their
     * zero-based indices and the coordinates of the position moved onto each, held for the points
     * of one transformation, as C holds them on its stack.
     */
    private static final class Cells {
        final double[] ix = new double[2];
        final double[] iy = new double[2];
        final double[] xs = new double[2];
        final double[] ys = new double[2];
    }

    /**
     * C's {@code FindHpxCell}: finds the used cell of an HPX grid that holds the position {@code
     * xy}. A cell owns its low RA edges, its upper edges on both axes; if the cell that owns the
     * position is not used, the cells on the other side of any edge the position is on are tried.
     * If the used cell is not the one that owns the position, {@code xy} is moved onto its edge,
     * and if {@code wrap} accepted an unused copy of the cell, to the used copy.
     *
     * @return the sum of the zero-based indices of the used cell, plus one, or NaN, leaving {@code
     *     xy} unchanged, if the position is not on the sky
     */
    private static double findHpxCell(double[] xy, int nppf, double tol, boolean wrap, Cells cells) {
        double[] ix = cells.ix;
        double[] iy = cells.iy;
        double[] xs = cells.xs;
        double[] ys = cells.ys;
        int nx = edgeCells(xy[0], tol, true, ix, xs);
        int ny = edgeCells(xy[1], tol, true, iy, ys);

        // The cell that owns the position first.
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                double shift = hpxCellUsed(ix[i], iy[j], nppf, wrap);
                if (!Double.isNaN(shift)) {
                    xy[0] = xs[i] + shift;
                    xy[1] = ys[j] + shift;
                    return ix[i] + iy[j] + 1 + 2 * shift;
                }
            }
        }
        return Double.NaN;
    }

    /**
     * C's {@code XphCellGore}: the index, 0 to 3, of the gore that holds the cell with zero-based
     * indices ({@code ix}, {@code iy}) of an XPH grid of type {@code type}, or -1 if the cell is not
     * used or an index is not finite.
     *
     * <p>The grid holds four facets along each axis and has a gore in each quadrant. The used cells
     * of a gore form a band, two facets wide, along the diagonal of the quadrant from the centre of
     * the grid to its corner; the cells on each edge of the band are cut in half by the boundary
     * between two gores, and are used in the gore on their low RA side.
     */
    private static int xphCellGore(int type, double ix, double iy, int nppf) {
        if (!(ix >= 0 && ix < 4 * nppf && iy >= 0 && iy < 4 * nppf)) {
            return -1;
        }

        // The quadrant that holds the cell.
        boolean left = ix < 2 * nppf;
        boolean bottom = iy < 2 * nppf;

        // The band of used cells runs along the diagonal of constant index sum in the top left and
        // bottom right quadrants, and of constant index difference in the other two.
        int n3 = 3 * nppf;
        int n5 = 5 * nppf;
        double s = ix + iy + 1;
        double d = ix - iy;
        int gore;
        boolean used;
        if (type == AST__XPHN) {
            if (left && !bottom) {
                gore = 0;
                used = s >= n3 && s < n5;
            } else if (!left && !bottom) {
                gore = 3;
                used = d >= -nppf && d < nppf;
            } else if (!left && bottom) {
                gore = 2;
                used = s > n3 && s <= n5;
            } else {
                gore = 1;
                used = d > -nppf && d <= nppf;
            }
        } else {
            if (left && bottom) {
                gore = 0;
                used = d >= -nppf && d < nppf;
            } else if (!left && bottom) {
                gore = 3;
                used = s >= n3 && s < n5;
            } else if (!left && !bottom) {
                gore = 2;
                used = d > -nppf && d <= nppf;
            } else {
                gore = 1;
                used = s > n3 && s <= n5;
            }
        }
        return used ? gore : -1;
    }

    /**
     * C's {@code FindXphCell}: finds the used cell of an XPH grid of type {@code type} that holds
     * the position {@code xy}. The four quadrants of the grid meet at the pole at its centre, and
     * each holds one gore, which contains its low RA boundaries but not its high RA ones; a cell
     * owns its low RA edges, which depend on the gore. If the cell that owns the position is not a
     * used cell of the gore, the cells on the other side of any edge the position is on are tried,
     * a cell in the same gore before a cell in another. If the used cell is not the one that owns
     * the position, {@code xy} is moved onto its edge.
     *
     * @return the gore, 0 to 3, holding the used cell, or -1, leaving {@code xy} unchanged, if the
     *     position is not on the sky
     */
    private static int findXphCell(int type, double[] xy, int nppf, double tol, Cells cells) {
        double x = xy[0];
        double y = xy[1];

        // The gore that holds the position, and so which edges of a cell are its low RA edges. The
        // pole at the centre of the grid is put in gore 1.
        double mid = 2 * nppf + 0.5;
        int gore;
        boolean upx;
        boolean upy;
        if (type == AST__XPHN) {
            if (x < mid && y >= mid) {
                gore = 0;
                upx = false;
                upy = false;
            } else if (x >= mid && y > mid) {
                gore = 3;
                upx = false;
                upy = true;
            } else if (x > mid && y <= mid) {
                gore = 2;
                upx = true;
                upy = true;
            } else {
                gore = 1;
                upx = true;
                upy = false;
            }
        } else {
            if (x < mid && y <= mid) {
                gore = 0;
                upx = false;
                upy = true;
            } else if (x >= mid && y < mid) {
                gore = 3;
                upx = false;
                upy = false;
            } else if (x > mid && y >= mid) {
                gore = 2;
                upx = true;
                upy = false;
            } else {
                gore = 1;
                upx = true;
                upy = true;
            }
        }

        double[] ix = cells.ix;
        double[] iy = cells.iy;
        double[] xs = cells.xs;
        double[] ys = cells.ys;
        int nx = edgeCells(x, tol, upx, ix, xs);
        int ny = edgeCells(y, tol, upy, iy, ys);

        // The cell that owns the position first; the first pass accepts only a cell in the gore
        // found above, and the second a cell in any gore.
        for (int pass = 0; pass < 2; pass++) {
            for (int j = 0; j < ny; j++) {
                for (int i = 0; i < nx; i++) {
                    int g = xphCellGore(type, ix[i], iy[j], nppf);
                    if (g >= 0 && (pass == 1 || g == gore)) {
                        xy[0] = xs[i];
                        xy[1] = ys[j];
                        return g;
                    }
                }
            }
        }
        return -1;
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
