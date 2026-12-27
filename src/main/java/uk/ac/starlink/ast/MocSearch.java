package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.function.IntPredicate;

/**
 * The search for the HEALPix cells of a Region or of the selected pixels of an array, which a
 * {@link Moc} is combined with.
 *
 * <p>The search is made in the grid of whichever of four HPX-like projections of the sky holds the
 * area in the smallest box. It starts with a grid of cells at one order over that box, and divides
 * those that are partly in the area into cells at the next, and so on down to the highest order,
 * where a cell is in the area if its centre is. For a Region, the cells to divide are those that a
 * mesh of points along its boundary shows to be on the boundary, and any other is decided by its
 * centre. For pixels, or a Region with no such mesh, nine points of each cell are tested, and a cell
 * is divided if they are not all in the area or all out of it.
 *
 * <p>Ported from C {@code moc.c} ({@code AddRegion}, {@code AddPixelMask<X>} and the functions they
 * share), with Rust {@code regions/moc.rs}.
 */
final class MocSearch {

    /** The most cells in the box at the order a search starts at, if MinOrder is not set (C's {@code MAXBOX}). */
    private static final long MAXBOX = 262144;

    /** The most cells tested at once (C's {@code BOXCHUNK}). */
    private static final int BOXCHUNK = 65536;

    /** Half the width of a cell, less enough that a point so far from the centre is in the cell (C's {@code HALF}). */
    private static final double HALF = 0.49999;

    // What is known of a cell that is to be put in the list.

    /** Nothing, so that points in it are to be tested. */
    private static final byte UNKNOWN = 0;

    /** It is wholly in the area. */
    private static final byte IN = 1;

    /** It is wholly out of the area. */
    private static final byte OUT = 2;

    /** It is to be divided without being tested. */
    private static final byte SPLIT = 3;

    private final Moc moc;
    private final String method;

    /** The order of the finest cells, and MaxOrder, which is lower if MinOrder is above it. */
    private int maxOrder;

    private int mocOrder;

    /** The order the search starts at. */
    private int minOrder;

    /** The Mapping, at each order of the search, from the grid of the projection to the Frame of the area. */
    private Mapping[] maps;

    /** The Mapping, at each order of the search, from the grid of the projection to the HPX12 grid. */
    private XphMap[] hpxMaps;

    /** The cells found so far at each order, as nested indices. */
    private Found[] found;

    /** The cells the boundary of the Region passes through, or null to test nine points of each cell. */
    private MocBoundary boundary;

    /** Whether to find the cells outside the area, which are then negated. */
    private boolean outside;

    /** Tests which of a number of points are in the area. */
    @FunctionalInterface
    private interface Area {
        /** Whether each of {@code n} points, in the Frame of the area, is in it. */
        IntPredicate contains(double[][] points, int n);
    }

    private Area area;

    private MocSearch(Moc moc, String method) {
        this.moc = moc;
        this.method = method;
    }

    // ------------------------------------------------------------------
    // Regions
    // ------------------------------------------------------------------

    /** Combines a Region that is not a Moc with a Moc (C's {@code AddRegion}). */
    static void addRegion(Moc moc, int cmode, Region region) {
        new MocSearch(moc, "astAddRegion").regionCells(cmode, region);
    }

    private void regionCells(int cmode, Region region) {
        // A copy, so that the attributes of the Region supplied are not changed.
        Region picked = skyRegion(region);
        final boolean negated = picked.getNegated();
        picked.clearNegated();
        // The box is found from the mesh, so a coarse one would leave out part of the Region.
        if (picked.getMeshSize() < 200) {
            picked.clearMeshSize();
        }
        if (moc.testMaxOrder()) {
            maxOrder = moc.getMaxOrder();
        } else {
            double radius = picked.getRegionDisc()[1][0];
            maxOrder = MocCells.resToOrder(0.001 * radius * (180.0 / Math.PI) * 3600.0);
        }
        setOrders();
        minOrder = Math.min(minOrder, maxOrder);

        FrameSet hpx = hpxFrameSet();
        Frame frame = picked.regFrame();
        FrameSet conversion = frame.convert(hpx, "");
        if (conversion == null) {
            throw Ast.err(
                    AstException.AST__NOCNV,
                    method + "(Moc): Cannot find a Mapping from the coordinate system of the supplied "
                            + region.astClass() + " (System=" + frame.getC("System") + ") to ICRS.");
        }
        Mapping toHpx12 = conversion.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        Frame grid = hpx.getFrame(FrameSet.AST__CURRENT);

        Region mapped = null;
        int projection = -1;
        long pixels = 0;
        long[] box = null;
        for (int iproj = 0; iproj <= XphMap.AST__MXPRJHPX; iproj++) {
            Region reg;
            try {
                reg = picked.mapRegionInto(toProjection(toHpx12, iproj), grid);
            } catch (AstException e) {
                if (e.getStatus() != AstException.AST__NODEF) {
                    throw e;
                }
                continue;
            }
            double[][] bounds = reg.getRegionBounds();
            double size = (bounds[1][0] - bounds[0][0] + 1.0) * (bounds[1][1] - bounds[0][1] + 1.0);
            long npix = size < 1.0E18 ? (long) size : 1000000000000000000L;
            if (iproj == 0 || npix < pixels) {
                box = marginBox(bounds[0], bounds[1], HALF);
                pixels = npix;
                projection = iproj;
                mapped = reg;
            }
        }
        if (mapped == null) {
            throw Ast.err(
                    AstException.AST__NODEF,
                    method + "(Moc): The supplied " + region.astClass() + " cannot be mapped to HEALPix coordinates.");
        }
        lowerMinOrder(pixels);
        makeMaps(new UnitMap(2), projection);
        if (minOrder < maxOrder) {
            box = boundsAtMinOrder(maps, maxOrder, minOrder, box, method);
        }
        box = widenByOneCell(box, method);

        // The box holds the boundary of the Region, and so holds the un-negated Region only if that
        // is the area inside its boundary. If the area supplied is not in the box, the area it
        // leaves out is, and the cells of that are found and negated.
        outside = negated != reachesBeyond(mapped, box);
        if (minOrder < maxOrder) {
            MocBoundary.Mesh mesh = MocBoundary.meshOf(mapped, maxOrder);
            if (mesh != null) {
                boundary = new MocBoundary(mesh.points, mesh.spacing, maxOrder, minOrder);
            }
        }
        // The cells outside are those whose points the Region supplied does not hold. The negation of
        // the Region would hold different points on the boundary, as Closed applies to it too.
        mapped.setNegatedValue(negated);
        final Region searched = mapped;
        area = (points, n) -> {
            double[] masked = searched.transform(points, n, true)[0];
            return i -> masked[i] != AstObject.AST__BAD;
        };
        search(box);
        combine(cmode);
    }

    /** The numbers, from 0, of the axes of a Frame that are the longitude and latitude of a SkyFrame. */
    private int[] skyAxes(Frame frame, String cls) {
        int[] axes = {-1, -1};
        int[] primary = new int[1];
        for (int i = 0; i < frame.getNaxes(); i++) {
            if (frame.primaryFrame(i + 1, primary) instanceof SkyFrame) {
                axes[primary[0] == 1 ? 0 : 1] = i;
            }
        }
        if (axes[0] == -1 || axes[1] == -1) {
            throw Ast.err(
                    AstException.AST__NOSKY,
                    method + "(Moc): The supplied " + cls + " does not contain a pair of celestial coordinate axes.");
        }
        return axes;
    }

    /** The part of a Region on its sky axes (C's {@code FindSkyAxes}). */
    private Region skyRegion(Region region) {
        int[] axes = skyAxes(region.regFrame(), region.astClass());
        Frame picked = region.pickAxes(2, new int[] {axes[0] + 1, axes[1] + 1}, null);
        if (!(picked instanceof Region)) {
            throw Ast.err(
                    AstException.AST__BDSKY,
                    method + "(Moc): The region of sky described by the supplied " + region.astClass()
                            + " cannot be determined.");
        }
        return (Region) picked;
    }

    /**
     * Whether a Region holds a point in the ring of cells round a box that holds the whole of its
     * boundary (C's {@code RegionBeyondBox}). Each connected part of the sky outside the box is
     * wholly in or out of the Region, and adjoins the box. The points tested are half a cell apart.
     */
    private boolean reachesBeyond(Region region, long[] box) {
        // In units of half a cell.
        final long left = 2 * box[0] - 3;
        final long right = 2 * box[2] + 3;
        final long bottom = 2 * box[1] - 3;
        final long top = 2 * box[3] + 3;
        double[][] points = new double[2][BOXCHUNK];
        int n = 0;
        for (long j = bottom; j <= top; j++) {
            boolean wholeRow = j < bottom + 3 || j > top - 3;
            long i = left;
            while (i <= right) {
                points[0][n] = 0.5 * i;
                points[1][n] = 0.5 * j;
                n++;
                if (n == BOXCHUNK || (i == right && j == top)) {
                    if (holdsAny(region, points, n)) {
                        return true;
                    }
                    n = 0;
                }
                // Between the rows below the box and those above it, only the ends are outside it.
                i = !wholeRow && i == left + 2 ? right - 2 : i + 1;
            }
        }
        return false;
    }

    private boolean holdsAny(Region region, double[][] points, int n) {
        // A point that is not on the sky is bad already.
        double[] masked = region.transform(maps[minOrder].transform(points, n, true), n, true)[0];
        for (int i = 0; i < n; i++) {
            if (masked[i] != AstObject.AST__BAD) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Pixel masks
    // ------------------------------------------------------------------

    /**
     * Combines the pixels of an array that pass a test with a Moc (C's {@code AddPixelMask<X>}).
     *
     * @param wcs the coordinates of the array
     * @param pixels the pixels, and the test
     * @param bad the test for a bad pixel, or null
     * @param dims the number of pixels on each axis
     */
    static void addPixels(Moc moc, int cmode, FrameSet wcs, PixelTest pixels, PixelTest bad, int[] dims) {
        String method = "astAddPixelMask" + pixels.code;
        pixels.checkOper(method + "(Moc)");
        if (dims[0] < 1 || dims[1] < 1) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    method + "(Moc): Invalid values (" + dims[0] + "," + dims[1] + ") supplied for parameter 'dims'.");
        }
        if ((long) dims[0] * dims[1] > pixels.length) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    method + "(Moc): The array has " + pixels.length + " values, fewer than the "
                            + (long) dims[0] * dims[1] + " its dimensions need.");
        }
        new MocSearch(moc, method).pixelCells(cmode, wcs, pixels, bad, dims[0], dims[1]);
    }

    private void pixelCells(int cmode, FrameSet wcs, PixelTest pixels, PixelTest bad, int nx, int ny) {
        FrameSet picked = skyFrameSet(wcs);
        maxOrder = moc.testMaxOrder() ? moc.getMaxOrder() : orderForPixels(pixelArea(picked, nx, ny));
        setOrders();
        // Unless there is no lower order, the search starts below the highest.
        minOrder = Math.max(0, Math.min(minOrder, maxOrder - 1));

        int[] selection = selectionBounds(pixels, nx, ny);
        if (selection == null) {
            combineNothing(cmode);
            return;
        }
        // The conversion is sought from the sky Frame alone, since one sought from the FrameSet would
        // align the grid Frames if the sky Frame could not be converted to ICRS.
        Frame sky = picked.getFrame(FrameSet.AST__CURRENT);
        FrameSet conversion = sky.convert(hpxFrameSet(), "");
        if (conversion == null) {
            throw Ast.err(
                    AstException.AST__NOCNV,
                    method + "(Moc): Cannot find a Mapping from the celestial coordinate system of the supplied "
                            + "FrameSet (System=" + sky.getC("System") + ") to ICRS.");
        }
        Mapping toHpx12 = new CmpMap(
                        picked.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT),
                        conversion.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT),
                        true)
                .simplify();

        Mapping best = null;
        int projection = -1;
        long cells = 0;
        long[] box = null;
        double[] lbnd = {selection[0] - HALF, selection[1] - HALF};
        double[] ubnd = {selection[2] + HALF, selection[3] + HALF};
        for (int iproj = 0; iproj <= XphMap.AST__MXPRJHPX; iproj++) {
            Mapping map = toProjection(toHpx12, iproj);
            double[] x = map.mapBox(lbnd, ubnd, true, 1, null, null);
            double[] y = map.mapBox(lbnd, ubnd, true, 2, null, null);
            long n = (long) ((x[1] - x[0] + 1.0) * (y[1] - y[0] + 1.0));
            if (iproj == 0 || n < cells) {
                box = marginBox(new double[] {x[0], y[0]}, new double[] {x[1], y[1]}, 0.0);
                cells = n;
                projection = iproj;
                best = map;
            }
        }
        lowerMinOrder(cells);
        best.invert();
        makeMaps(best, projection);
        box = widenByOneCell(boundsAtMinOrder(maps, maxOrder, minOrder, box, method), method);
        area = (points, n) -> i -> {
            double x = CMath.roundHalfAway(points[0][i]);
            double y = CMath.roundHalfAway(points[1][i]);
            if (x >= 1.0 && x <= nx && y >= 1.0 && y <= ny) {
                int k = ((int) x - 1) + ((int) y - 1) * nx;
                return (bad == null || !bad.selected(k)) && pixels.selected(k);
            }
            return false;
        };
        search(box);
        combine(cmode);
    }

    /**
     * A FrameSet that joins the axes of the base Frame on which the sky axes of the current Frame of
     * {@code wcs} depend, in the order they have there, to those sky axes (C's {@code
     * FindSkyAxes}).
     */
    private FrameSet skyFrameSet(FrameSet wcs) {
        int[] axes = skyAxes(wcs.getFrame(FrameSet.AST__CURRENT), "FrameSet");
        FrameSet inverse = (FrameSet) wcs.copy();
        inverse.invert();
        MapSplit split = inverse.mapSplit(axes);
        if (split == null || split.map.getNout() != 2) {
            throw Ast.err(
                    AstException.AST__BDSKY,
                    method + "(Moc): The sky axes in the supplied WCS FrameSet cannot be split from the other axes.");
        }
        int[] order = split.outputs[0] < split.outputs[1] ? new int[] {0, 1} : new int[] {1, 0};
        int[] pixelAxes = {split.outputs[order[0]] + 1, split.outputs[order[1]] + 1};
        FrameSet result = new FrameSet(wcs.getFrame(FrameSet.AST__BASE).pickAxes(2, pixelAxes, null));
        Mapping map = split.map;
        map.invert();
        if (order[0] != 0) {
            map = new CmpMap(PermMap.fromInternal(2, order, 2, order, null), map, true);
        }
        result.addFrame(FrameSet.AST__BASE, map, wcs.pickAxes(2, new int[] {axes[0] + 1, axes[1] + 1}, null));
        return result;
    }

    /** The area of the pixel at the centre of an array, in square arc-seconds (C's {@code GetPixelArea}). */
    private double pixelArea(FrameSet picked, int nx, int ny) {
        double x = 0.5 * (nx + 1.0);
        double y = 0.5 * (ny + 1.0);
        double[][] sky = picked.tran2(3, new double[] {x, x + 1.0, x}, new double[] {y, y, y + 1.0}, true);
        double[] centre = {sky[0][0], sky[1][0]};
        double d1 = picked.distance(centre, new double[] {sky[0][1], sky[1][1]});
        double d2 = picked.distance(centre, new double[] {sky[0][2], sky[1][2]});
        if (d1 == AstObject.AST__BAD || d2 == AstObject.AST__BAD) {
            return AstObject.AST__BAD;
        }
        double scale = (180.0 / Math.PI) * 3600.0;
        return (d1 * scale) * (d2 * scale);
    }

    /** The lowest order whose cells are no larger than half a pixel. */
    private static int orderForPixels(double pixelArea) {
        int order = MocCells.resToOrder(Math.sqrt(0.25 * pixelArea));
        double res = MocCells.orderToRes(order);
        return res * res > 0.25 * pixelArea ? order + 1 : order;
    }

    /**
     * The lowest and then the highest index, from 1, on each axis of the pixels that pass the test,
     * bad or not, or null if there are none (C's {@code GetSelectionBounds<Oper><X>}).
     */
    private static int[] selectionBounds(PixelTest pixels, int nx, int ny) {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, 0, 0};
        int k = 0;
        for (int iy = 1; iy <= ny; iy++) {
            for (int ix = 1; ix <= nx; ix++) {
                if (pixels.selected(k++)) {
                    box[0] = Math.min(box[0], ix);
                    box[1] = Math.min(box[1], iy);
                    box[2] = Math.max(box[2], ix);
                    box[3] = iy;
                }
            }
        }
        return box[3] == 0 ? null : box;
    }

    // ------------------------------------------------------------------
    // The orders, the box and the Mappings
    // ------------------------------------------------------------------

    /**
     * Sets {@link #minOrder} to MinOrder and {@link #mocOrder} to {@link #maxOrder}, which is then
     * raised to MinOrder if that is above it.
     */
    private void setOrders() {
        MocCells.checkMaxOrder(maxOrder);
        mocOrder = maxOrder;
        minOrder = moc.minOrderFor(maxOrder);
        maxOrder = Math.max(maxOrder, minOrder);
    }

    /**
     * If MinOrder is not set, starts the search at a low enough order for the box, which holds {@code
     * cells} cells at the highest, to have no more than {@link #MAXBOX}. Each lower order has a
     * quarter as many.
     */
    private void lowerMinOrder(long cells) {
        if (!moc.testMinOrder()) {
            while (minOrder > 0 && cells > MAXBOX << (2 * (maxOrder - minOrder))) {
                minOrder--;
            }
        }
    }

    /** A FrameSet with ICRS as its base Frame and the HPX12 grid at the highest order as its current Frame. */
    private FrameSet hpxFrameSet() {
        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        FrameSet fs = new FrameSet(grid);
        SkyFrame icrs = new SkyFrame();
        icrs.setSystem("ICRS");
        fs.addFrame(FrameSet.AST__BASE, MocCells.hpx12GridToIcrs(maxOrder), icrs);
        fs.invert();
        return fs;
    }

    /** The Mapping {@code toHpx12} followed by that from the HPX12 grid to the grid of a projection. */
    private Mapping toProjection(Mapping toHpx12, int iproj) {
        XphMap xph = new XphMap(maxOrder, iproj);
        xph.invert();
        return new CmpMap(toHpx12, xph, true);
    }

    /** The cells, as lowest x and y and then highest, that hold a box widened by a twentieth on each side. */
    private static long[] marginBox(double[] lbnd, double[] ubnd, double round) {
        double dx = 0.05 * (ubnd[0] - lbnd[0] + 1.0);
        double dy = 0.05 * (ubnd[1] - lbnd[1] + 1.0);
        return new long[] {
            (long) (lbnd[0] + round - dx),
            (long) (lbnd[1] + round - dy),
            (long) (ubnd[0] + round + dx),
            (long) (ubnd[1] + round + dy)
        };
    }

    /**
     * Makes the Mappings at each order of the search. That from the grid at an order to the Frame of
     * the area is that at the order above, after one that divides each cell into four.
     *
     * @param top the Mapping at the highest order from the grid to the Frame of the area
     */
    private void makeMaps(Mapping top, int projection) {
        double[] half = {0.5, 0.5};
        WinMap divide = new WinMap(2, half, new double[] {1.5, 1.5}, half, new double[] {2.5, 2.5});
        maps = new Mapping[maxOrder + 1];
        hpxMaps = new XphMap[maxOrder + 1];
        found = new Found[maxOrder + 1];
        Mapping map = top;
        for (int order = maxOrder; order >= minOrder; order--) {
            maps[order] = map.simplify();
            map = new CmpMap(divide, map, true);
            hpxMaps[order] = new XphMap(order, projection);
            found[order] = new Found();
        }
    }

    /**
     * A box of cells at {@code maxOrder} taken to {@code minOrder}.
     *
     * @throws AstException with status {@code AST__NODEF} if it has no cells there
     */
    static long[] boundsAtMinOrder(Mapping[] maps, int maxOrder, int minOrder, long[] box, String method) {
        Mapping low = (Mapping) maps[minOrder].copy();
        low.invert();
        double[][] out = new CmpMap(maps[maxOrder], low, true)
                .simplify()
                .tran2(2, new double[] {box[0], box[2]}, new double[] {box[1], box[3]}, true);
        return new long[] {
            gridIndex(out[0][0], method),
            gridIndex(out[1][0], method),
            gridIndex(out[0][1], method),
            gridIndex(out[1][1], method)
        };
    }

    /** A box with a margin of one more cell on each side. */
    static long[] widenByOneCell(long[] box, String method) {
        for (long index : box) {
            gridIndex((double) index, method);
        }
        return new long[] {box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1};
    }

    /**
     * The grid index nearest to {@code v}. The indices of the grid at the highest order there is are
     * well within what the key of a cell can hold; for anything beyond that, or a bad value, C's
     * conversion to an integer is undefined or the arithmetic that follows it overflows.
     */
    private static long gridIndex(double v, String method) {
        if (Math.abs(v) < MocBoundary.KEYBIAS) {
            return (long) CMath.roundHalfAway(v);
        }
        throw Ast.err(
                AstException.AST__NODEF, method + "(Moc): The bounding box cannot be mapped to HEALPix grid indices.");
    }

    // ------------------------------------------------------------------
    // The search
    // ------------------------------------------------------------------

    /** The nested indices of the cells found at one order. */
    private static final class Found {
        private long[] nested = new long[16];
        private int count;

        /** Whether there is room for {@code more}, which there is made if there can be. */
        boolean reserve(int more) {
            if (more > Integer.MAX_VALUE - 8 - count) {
                return false;
            }
            if (count + more > nested.length) {
                nested = Arrays.copyOf(nested, (int)
                        Math.max(count + more, Math.min(2L * nested.length, Integer.MAX_VALUE - 8)));
            }
            return true;
        }
    }

    /** Some cells at one order, by their indices in the grid of the projection, and what is known of each. */
    private static final class Cells {
        private long[] ix = new long[64];
        private long[] iy = new long[64];
        private byte[] state = new byte[64];
        private int count;

        void add(long x, long y, byte what) {
            if (count == ix.length) {
                ix = Arrays.copyOf(ix, 2 * count);
                iy = Arrays.copyOf(iy, 2 * count);
                state = Arrays.copyOf(state, 2 * count);
            }
            ix[count] = x;
            iy[count] = y;
            state[count] = what;
            count++;
        }
    }

    /** Finds the cells of the area in a box of cells at {@link #minOrder} (C's {@code PutBox}). */
    private void search(long[] box) {
        Cells cells = new Cells();
        for (long iy = box[1]; iy <= box[3]; iy++) {
            for (long ix = box[0]; ix <= box[2]; ix++) {
                cells.add(ix, iy, UNKNOWN);
                if (cells.count == BOXCHUNK) {
                    put(cells, minOrder);
                    cells.count = 0;
                }
            }
        }
        put(cells, minOrder);
    }

    /**
     * Adds to {@link #found} the parts of some cells that are in the area (C's {@code PutCell}). C
     * divides all the cells it is given before it goes on to the next order; here that is done
     * whenever there are enough to test at once, so that the memory used is limited.
     */
    private void put(Cells cells, int order) {
        if (cells.count == 0) {
            return;
        }
        boolean alongBoundary = boundary != null && order < maxOrder;
        int npoint = order == maxOrder || alongBoundary ? 1 : 9;
        if (alongBoundary) {
            findSplit(cells, order);
        }
        boolean[] inside = test(cells, order, npoint);
        Cells whole = new Cells();
        Cells children = new Cells();
        int first = 0;
        for (int icell = 0; icell < cells.count; icell++) {
            byte state = cells.state[icell];
            int points = first;
            if (state == UNKNOWN) {
                state = agreed(inside, first, npoint);
                first += npoint;
            }
            if (state == IN) {
                whole.add(cells.ix[icell], cells.iy[icell], IN);
            } else if (state != OUT && order < maxOrder) {
                long ix = 2 * cells.ix[icell] - 1;
                long iy = 2 * cells.iy[icell] - 1;
                for (int j = 0; j < 2; j++) {
                    for (int i = 0; i < 2; i++) {
                        children.add(ix + i, iy + j, npoint == 9 ? cornersOf(inside, points + 3 * j + i) : UNKNOWN);
                    }
                }
                if (children.count >= BOXCHUNK) {
                    put(children, order + 1);
                    children.count = 0;
                }
            }
        }
        keep(whole, order);
        put(children, order + 1);
    }

    /** What points {@code first} to {@code first + n - 1} say of a cell, {@link #UNKNOWN} if they differ. */
    private static byte agreed(boolean[] inside, int first, int n) {
        for (int i = 1; i < n; i++) {
            if (inside[first + i] != inside[first]) {
                return UNKNOWN;
            }
        }
        return inside[first] ? IN : OUT;
    }

    /** What its corners, of which point {@code k} is the first, say of a quarter of a cell with nine test points. */
    private static byte cornersOf(boolean[] inside, int k) {
        boolean in = inside[k];
        if (in != inside[k + 1] || in != inside[k + 3] || in != inside[k + 4]) {
            return UNKNOWN;
        }
        return in ? IN : OUT;
    }

    /**
     * Marks which of the cells are to be divided, those that the boundary of the Region may pass
     * through or that a cut in the projection does, and which left out, those that the projection
     * does not use, whose sky is in cells it does use. The boundary misses each of the rest, so its
     * centre decides it.
     */
    private void findSplit(Cells cells, int order) {
        int[] used = usedChildren(cells, order);
        for (int i = 0; i < cells.count; i++) {
            if (used[i] == 0) {
                cells.state[i] = OUT;
            } else if (used[i] < 4 || boundary.near(order, cells.ix[i], cells.iy[i])) {
                cells.state[i] = SPLIT;
            }
        }
    }

    /**
     * How many of the four children of each cell the projection uses (C's {@code UsedChildren}). An
     * HPX projection has two copies of some facets, of which it uses one, and an XPH projection has
     * cuts through cells. The centre of a cell that is used is unchanged by going to the HPX12 grid
     * and back; any other moves by at least a cell, or becomes bad.
     */
    private int[] usedChildren(Cells cells, int order) {
        int n = 4 * cells.count;
        double[][] centres = new double[2][n];
        for (int k = 0; k < n; k++) {
            centres[0][k] = 2 * cells.ix[k / 4] - 1 + k % 2;
            centres[1][k] = 2 * cells.iy[k / 4] - 1 + (k / 2) % 2;
        }
        XphMap map = hpxMaps[order + 1];
        double[][] back = map.transform(map.transform(centres, n, true), n, false);
        int[] used = new int[cells.count];
        for (int k = 0; k < n; k++) {
            if (Math.abs(back[0][k] - centres[0][k]) < HALF && Math.abs(back[1][k] - centres[1][k]) < HALF) {
                used[k / 4]++;
            }
        }
        return used;
    }

    /**
     * Which test points of the cells of which nothing is known are in the area.
     *
     * @param npoint 1 for the centre of each, or 9 for its corners, the centres of its edges and its
     *     centre, from the bottom left in rows
     */
    private boolean[] test(Cells cells, int order, int npoint) {
        int n = 0;
        for (int i = 0; i < cells.count; i++) {
            if (cells.state[i] == UNKNOWN) {
                n += npoint;
            }
        }
        boolean[] inside = new boolean[n];
        if (n == 0) {
            return inside;
        }
        double[][] points = new double[2][n];
        int k = 0;
        for (int icell = 0; icell < cells.count; icell++) {
            if (cells.state[icell] != UNKNOWN) {
                continue;
            }
            for (int p = 0; p < npoint; p++) {
                points[0][k] = npoint == 1 ? cells.ix[icell] : cells.ix[icell] + HALF * (p % 3 - 1);
                points[1][k] = npoint == 1 ? cells.iy[icell] : cells.iy[icell] + HALF * (p / 3 - 1);
                k++;
            }
        }
        IntPredicate in = area.contains(maps[order].transform(points, n, true), n);
        if (outside) {
            // A Region gives a bad value for a point that is not on the sky as well as for one
            // outside it; the HPX12 coordinates of the former are bad.
            double[][] hpx = hpxMaps[order].transform(points, n, true);
            for (int i = 0; i < n; i++) {
                inside[i] = !in.test(i) && hpx[0][i] != AstObject.AST__BAD && hpx[1][i] != AstObject.AST__BAD;
            }
        } else {
            for (int i = 0; i < n; i++) {
                inside[i] = in.test(i);
            }
        }
        return inside;
    }

    /** Adds whole cells to {@link #found}, by their nested indices (part of C's {@code IncorporateCells}). */
    private void keep(Cells whole, int order) {
        int n = whole.count;
        if (n == 0) {
            return;
        }
        Found to = found[order];
        if (!to.reserve(n)) {
            throw Ast.err(AstException.AST__BGMOC, method + "(Moc): The normalised MOC has too many elements.");
        }
        double[][] points = new double[2][n];
        for (int i = 0; i < n; i++) {
            points[0][i] = whole.ix[i];
            points[1][i] = whole.iy[i];
        }
        double[][] hpx = hpxMaps[order].transform(points, n, true);
        for (int i = 0; i < n; i++) {
            if (hpx[0][i] == AstObject.AST__BAD || hpx[1][i] == AstObject.AST__BAD) {
                throw Ast.err(
                        AstException.AST__INTER,
                        method + "(Moc): Bad HPX12 grid coord element " + i + " order " + order
                                + " (internal programming error).");
            }
            to.nested[to.count++] = MocCells.xyToNested(
                    order, (int) CMath.roundHalfAway(hpx[0][i]), (int) CMath.roundHalfAway(hpx[1][i]));
        }
    }

    // ------------------------------------------------------------------
    // The Moc
    // ------------------------------------------------------------------

    /** Combines the cells found with the Moc (C's {@code IncorporateCells}), setting MaxOrder if it is not set. */
    private void combine(int cmode) {
        setMaxOrder();
        int nold = moc.ranges().size();
        for (int order = minOrder; order <= maxOrder; order++) {
            long[] nested = found[order].nested;
            int n = found[order].count;
            Arrays.sort(nested, 0, n);
            int next;
            for (int i = 0; i < n; i = next) {
                next = i + 1;
                while (next < n && nested[next] == nested[next - 1] + 1) {
                    next++;
                }
                moc.addRange(mocOrder, order, nested[i], nested[next - 1]);
            }
        }
        moc.mocNorm(outside, cmode, nold);
    }

    private void combineNothing(int cmode) {
        setMaxOrder();
        moc.combineNothing(cmode);
    }

    private void setMaxOrder() {
        if (!moc.testMaxOrder()) {
            moc.storeMaxOrder(mocOrder);
        }
    }
}
