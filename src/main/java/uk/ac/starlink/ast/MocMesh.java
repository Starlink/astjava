package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * The boundary of a {@link Moc}, in ICRS: the corners of cells that lie on it, and the order in
 * which they are met going round it.
 *
 * <p>The cells of the normal form are taken one order at a time from the largest. Those surrounded
 * by others on all sides are dropped, and the rest are divided into their four children, until all
 * that is left is the cells at the highest order along the boundary. Cells and corners refer to
 * each other, so that a perimeter can be followed from corner to corner.
 */
// Ported from C moc.c (RegBaseMesh, MakeCorners, Comp_corner, AppendChildren), with Rust
// regions/moc.rs (Mesh).
// A cell or corner is the same as another only if it is the same object.
@SuppressWarnings("PMD.CompareObjectsWithEquals")
final class MocMesh {

    /** The Dec, in radians, at the eight places where only three cells meet (moc.c {@code THETAX}). */
    private static final double THETAX = 0.729727656226966;

    /** The distance of a corner of a cell from its centre on each grid axis, a little inside the cell. */
    private static final double HALF = 0.49999;

    /** The distance round the perimeter of a corner that has not been reached. */
    private static final int UNREACHED = Integer.MAX_VALUE;

    private static final double TWO_PI = 2.0 * Math.PI;

    /** The positions of a cell's corners in {@link Cell#corners}: west, north, east and south. */
    private static final int BL = 0;

    private static final int TL = 1;
    private static final int TR = 2;
    private static final int BR = 3;

    /** The offsets of those corners from the centre of the cell on each grid axis. */
    private static final double[] CORNER_X = {-HALF, -HALF, HALF, HALF};

    private static final double[] CORNER_Y = {-HALF, HALF, HALF, -HALF};

    /** A cell, given by its indices in the HPX12 grid. */
    private static final class Cell {
        final int ix;
        final int iy;
        final Corner[] corners = new Corner[4];
        boolean interior;
        boolean isolated;

        Cell(int ix, int iy) {
            this.ix = ix;
            this.iy = iy;
        }

        boolean has(Corner corner) {
            return corner != null && indexOf(corner) >= 0;
        }

        int indexOf(Corner corner) {
            for (int k = 0; k < 4; k++) {
                if (corners[k] == corner) {
                    return k;
                }
            }
            return -1;
        }

        boolean allCornersInterior() {
            return corners[BL].interior && corners[TL].interior && corners[TR].interior && corners[BR].interior;
        }

        boolean allCornersIsolated() {
            return corners[BL].isolated && corners[TL].isolated && corners[TR].isolated && corners[BR].isolated;
        }
    }

    /** A corner position, shared by up to four cells. */
    private static final class Corner {
        final double ra;
        final double dec;
        final double cosdec;
        final Cell[] cells = new Cell[4];
        int ncell = 1;

        /** Whether the corner has been merged into another. */
        boolean merged;

        boolean interior;
        boolean isolated;

        /**
         * How many corners round the perimeters it is reached, negative at the start of each
         * perimeter after the first, and where it is reached again if two perimeters touch at it.
         */
        int dist = UNREACHED;

        int dist2 = UNREACHED;

        /** The index of the corner in the mesh. */
        int index;

        /** Where the perimeter through this corner starts, and the corner before this on it. */
        Corner pathStart;

        Corner pathBack;

        /** The distance noted before this corner was reached, for a step back to it. */
        int prevDistBack = UNREACHED;

        /** The corners after this one found to go back over the perimeter. */
        Corner[] pathWrong = new Corner[4];

        Corner(double ra, double dec, Cell cell) {
            this.ra = ra;
            this.dec = dec;
            this.cosdec = Math.cos(dec);
            cells[0] = cell;
        }

        boolean isWrong(Corner next) {
            for (Corner c : pathWrong) {
                if (c == next) {
                    return true;
                }
            }
            return false;
        }
    }

    private final Moc moc;

    /** How close two corners must be on the sky, in radians, to be the same corner. */
    private final double tol;

    /** The RA and Dec of each point of the boundary, sorted by Dec and then RA, with RA from 0 to 2 pi. */
    private final double[][] points;

    /**
     * The indices of the points in order round each perimeter in turn. Each perimeter ends with the
     * index it starts with, and the first index of each after the first is negative (C's {@code
     * meshdist}).
     */
    private final int[] trace;

    /** The boundary of {@code moc}: a single bad point for one that is empty or the whole sky. */
    MocMesh(Moc moc) {
        this.moc = moc;
        this.tol = 0.1 * (Math.PI / 180.0) * MocCells.orderToRes(moc.getMaxOrder()) / 3600.0;
        if (moc.isEmptyOrWholeSky()) {
            points = new double[][] {{Mapping.AST__BAD}, {Mapping.AST__BAD}};
            trace = new int[] {0};
        } else {
            long[] norm = moc.norm("astRegBaseMesh");
            // The cells are in increasing order of HEALPix order, which may stop short of MaxOrder.
            int maxorder = MocCells.nuniqOrder(norm[norm.length - 1]);
            List<Cell> chain = boundaryCells(norm, maxorder);
            List<Corner> corners = makeCorners(maxorder, chain, true);
            trace = new Perimeters(corners, chain).trace();
            int n = 0;
            for (Corner c : corners) {
                n += c.interior ? 0 : 1;
            }
            points = new double[2][n];
            int i = 0;
            for (Corner c : corners) {
                if (!c.interior) {
                    points[0][i] = c.ra;
                    points[1][i++] = c.dec;
                }
            }
        }
    }

    /** The points, one array to an axis, which the caller must not change. */
    double[][] corners() {
        return points;
    }

    /**
     * The positions at distances along the boundary, from 0 to 1 over all the perimeters in turn
     * (the loop of C's {@code RegTrace}, moc.c). A distance between the end of one perimeter and the
     * start of the next gives a bad position, so that a curve drawn through the positions has a break
     * there.
     */
    double[][] positions(double[] dist) {
        int len = trace.length;
        double[][] out = new double[2][dist.length];
        for (int i = 0; i < dist.length; i++) {
            double x = dist[i] * (len - 1);
            // A place that an int cannot hold is taken as the nearest it can.
            int jlo = (int) x;
            for (int axis = 0; axis < 2; axis++) {
                double[] p = points[axis];
                double value;
                if (jlo < 0) {
                    // C reads before the start of the mesh if the first index is negative.
                    value = trace[0] < 0 ? Mapping.AST__BAD : p[trace[0]];
                } else if (jlo >= len - 1) {
                    value = p[trace[len - 1]];
                } else if (trace[jlo + 1] < 0) {
                    value = Mapping.AST__BAD;
                } else {
                    double whi = x - jlo;
                    value = (1.0 - whi) * p[Math.abs(trace[jlo])] + whi * p[trace[jlo + 1]];
                }
                out[axis][i] = value;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Angles
    // ------------------------------------------------------------------

    /**
     * An angle with its whole turns removed if it is far out of range, as C does before it brings an
     * angle into range a turn at a time. An infinite angle gives NaN, which stays as it is.
     */
    static double reduceTurns(double angle) {
        return Math.abs(angle) > 1.0E6 ? angle % TWO_PI : angle;
    }

    /** An angle in the range from 0 up to, but not including, 2 pi. */
    static double zeroToTwoPi(double angle) {
        double a = reduceTurns(angle);
        while (a >= TWO_PI) {
            a -= TWO_PI;
        }
        while (a < 0.0) {
            a += TWO_PI;
        }
        return a;
    }

    /** An angle in the range from -pi up to, but not including, pi. */
    static double aboutZero(double angle) {
        double a = reduceTurns(angle);
        while (a >= Math.PI) {
            a -= TWO_PI;
        }
        while (a < -Math.PI) {
            a += TWO_PI;
        }
        return a;
    }

    /**
     * Sorts indices by a comparison that need not be a total order, leaving those that compare equal
     * in the order they had.
     */
    static void sort(int[] index, IntBinaryOperator compare) {
        sort(index, new int[index.length], 0, index.length, compare);
    }

    private static void sort(int[] v, int[] work, int from, int to, IntBinaryOperator compare) {
        if (to - from < 2) {
            return;
        }
        int mid = (from + to) >>> 1;
        sort(v, work, from, mid, compare);
        sort(v, work, mid, to, compare);
        int i = from;
        int j = mid;
        int k = from;
        while (i < mid && j < to) {
            work[k++] = compare.applyAsInt(v[j], v[i]) < 0 ? v[j++] : v[i++];
        }
        System.arraycopy(v, i, work, k, mid - i);
        System.arraycopy(v, j, work, k + mid - i, to - j);
        System.arraycopy(work, from, v, from, to - from);
    }

    // ------------------------------------------------------------------
    // Cells and corners
    // ------------------------------------------------------------------

    /**
     * The points, one array to an axis, along the edges of the cell with grid indices {@code (ix,
     * iy)}, {@code n} to an edge, each edge starting at a corner of the cell.
     */
    static double[][] edges(int ix, int iy, int n) {
        double[][] grid = new double[2][4 * n];
        for (int k = 0; k < 4; k++) {
            double x0 = ix + CORNER_X[k];
            double y0 = iy + CORNER_Y[k];
            double x1 = ix + CORNER_X[(k + 1) % 4];
            double y1 = iy + CORNER_Y[(k + 1) % 4];
            for (int j = 0; j < n; j++) {
                double f = (double) j / n;
                grid[0][k * n + j] = x0 + f * (x1 - x0);
                grid[1][k * n + j] = y0 + f * (y1 - y0);
            }
        }
        return grid;
    }

    private static AstException internal(String what) {
        return Ast.err(AstException.AST__INTER, "astRegBaseMesh(Moc): " + what + " (internal programming error).");
    }

    /**
     * The cells at the highest order of the normal form that are left when those inside the Moc have been dropped, in
     * the order C makes them. A cell is dropped when every cell that touches it is itself interior.
     */
    private List<Cell> boundaryCells(long[] norm, int maxorder) {
        List<List<Cell>> chains = new ArrayList<>();
        for (int order = 0; order <= maxorder; order++) {
            chains.add(new ArrayList<>());
        }
        for (long nuniq : norm) {
            int order = MocCells.nuniqOrder(nuniq);
            int[] xy = MocCells.nestedToXy(MocCells.nuniqNpix(nuniq), order);
            chains.get(order).add(new Cell(xy[0], xy[1]));
        }
        for (int order = 0; order < maxorder; order++) {
            List<Cell> chain = chains.get(order);
            if (chain.isEmpty()) {
                continue;
            }
            makeCorners(order, chain, false);
            for (Cell cell : chain) {
                if (cell.allCornersInterior()) {
                    cell.interior = true;
                }
            }
            // C goes through a chain from the cell added last.
            for (int i = chain.size() - 1; i >= 0; i--) {
                Cell cell = chain.get(i);
                if (!isCore(cell)) {
                    addChildren(cell, chains.get(order + 1));
                } else if (!cell.interior) {
                    throw internal("Core cell not flagged as interior");
                }
            }
            chains.set(order, new ArrayList<>());
        }
        return chains.get(maxorder);
    }

    /** Whether every cell that touches {@code cell} is interior. */
    private static boolean isCore(Cell cell) {
        for (Corner corner : cell.corners) {
            for (int i = 0; i < corner.ncell; i++) {
                if (!corner.cells[i].interior) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Adds the four cells at the next order into which {@code cell} divides (C's {@code AppendChildren}). */
    private static void addChildren(Cell cell, List<Cell> chain) {
        int gx = 2 * cell.ix - 1;
        int gy = 2 * cell.iy - 1;
        for (int iy = 0; iy < 2; iy++) {
            for (int ix = 0; ix < 2; ix++) {
                Cell child = new Cell(gx + ix, gy + iy);
                child.interior = cell.interior;
                chain.add(child);
            }
        }
    }

    /**
     * C's {@code Comp_corner}: compares two corners by Dec, taking those within the tolerance as
     * equal, and then by RA.
     *
     * @param exact whether only an equal RA is the same RA, and then to compare by Dec exactly, so
     *     that the order does not depend on how a sort treats ties; otherwise two within the
     *     tolerance on the sky are the same
     * @param about0 whether to order RA from -pi to pi, not from 0 to 2 pi
     */
    private int compare(Corner a, Corner b, boolean exact, boolean about0) {
        if (Math.abs(a.dec - b.dec) > tol) {
            return a.dec < b.dec ? -1 : 1;
        }
        double ra1 = about0 ? aboutZero(a.ra) : a.ra;
        double ra2 = about0 ? aboutZero(b.ra) : b.ra;
        double ratol = exact ? 0.0 : tol / Math.max(a.cosdec, b.cosdec);
        if (Math.abs(ra1 - ra2) > ratol) {
            return ra1 < ra2 ? -1 : 1;
        }
        return exact ? Double.compare(a.dec, b.dec) : 0;
    }

    /**
     * Makes the corners of the cells of {@code chain}, at {@code order}, with those in the same place
     * merged into one (C's {@code MakeCorners}). A corner is interior if it is surrounded by cells, or
     * belongs to an interior cell.
     *
     * @param last whether this is the last time: the corners are then returned sorted by Dec and RA,
     *     and those that touch only one cell, or two diagonally, are isolated, as is a cell with four
     *     such corners
     */
    private List<Corner> makeCorners(int order, List<Cell> chain, boolean last) {
        int ncell = chain.size();
        if (ncell > Integer.MAX_VALUE / 4 - 2) {
            throw Ast.err(AstException.AST__BGMOC, "astRegBaseMesh(Moc): The normalised MOC has too many elements.");
        }
        List<Corner> list = newCorners(order, chain);
        // Corners either side of RA 0 are next to each other only if RA is ordered about 0.
        list = mergeCorners(list, false, last);
        if (crossesZero(order, chain)) {
            list = mergeCorners(list, true, last);
        }
        double ratol = tol / Math.cos(THETAX);
        for (Corner corner : list) {
            corner.interior = isInterior(corner, ratol);
            corner.isolated = last && !corner.interior && isIsolated(corner);
        }
        if (last) {
            for (Cell cell : chain) {
                cell.isolated = cell.allCornersIsolated();
            }
        }
        return list;
    }

    /** Whether any cell is on the line at RA 0. */
    private static boolean crossesZero(int order, List<Cell> chain) {
        int nppf = 1 << order;
        for (Cell cell : chain) {
            int sum = cell.ix + cell.iy;
            if (Math.abs(sum - (nppf + 1)) <= nppf || Math.abs(sum - (9 * nppf + 1)) <= nppf) {
                return true;
            }
        }
        return false;
    }

    /** Four corners for each cell, from the last cell to the first. */
    private List<Corner> newCorners(int order, List<Cell> chain) {
        int ncell = chain.size();
        double[][] grid = new double[2][4 * ncell];
        for (int i = 0; i < ncell; i++) {
            Cell cell = chain.get(ncell - 1 - i);
            for (int k = 0; k < 4; k++) {
                grid[0][4 * i + k] = cell.ix + CORNER_X[k];
                grid[1][4 * i + k] = cell.iy + CORNER_Y[k];
            }
        }
        double[][] sky = moc.cachedMapping(order).transform(grid, 4 * ncell, false);
        List<Corner> list = new ArrayList<>(4 * ncell);
        for (int i = 0; i < 4 * ncell; i++) {
            if (sky[0][i] == Mapping.AST__BAD || sky[1][i] == Mapping.AST__BAD) {
                throw internal("Bad sky coords at corner");
            }
            Cell cell = chain.get(ncell - 1 - i / 4);
            Corner corner = new Corner(zeroToTwoPi(sky[0][i]), sky[1][i], cell);
            cell.corners[i % 4] = corner;
            list.add(corner);
        }
        return list;
    }

    /** The corners of {@code list} with each run of them in the same place merged into the first. */
    private List<Corner> mergeCorners(List<Corner> list, boolean about0, boolean sorted) {
        int n = list.size();
        int[] index = new int[n];
        for (int i = 0; i < n; i++) {
            index[i] = i;
        }
        sort(index, (a, b) -> compare(list.get(a), list.get(b), true, about0));
        Corner root = list.get(index[0]);
        for (int i = 1; i < n; i++) {
            Corner corner = list.get(index[i]);
            if (compare(root, corner, false, about0) == 0) {
                merge(corner, root);
            } else {
                root = corner;
            }
        }
        List<Corner> left = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Corner corner = list.get(sorted ? index[i] : i);
            if (!corner.merged) {
                left.add(corner);
            }
        }
        return left;
    }

    /** Gives the cells of {@code corner} to {@code root}, which is in the same place. */
    private static void merge(Corner corner, Corner root) {
        if (root.ncell + corner.ncell > 4) {
            throw internal("Corner is used more than 4 times");
        }
        for (int i = 0; i < corner.ncell; i++) {
            Cell cell = corner.cells[i];
            int k = cell.indexOf(corner);
            if (k < 0) {
                throw internal("Orphaned Corner");
            }
            cell.corners[k] = root;
            root.cells[root.ncell++] = cell;
        }
        corner.merged = true;
    }

    private boolean isInterior(Corner corner, double ratol) {
        for (int i = 0; i < corner.ncell; i++) {
            if (corner.cells[i].interior) {
                return true;
            }
        }
        if (corner.ncell != 3) {
            return corner.ncell == 4;
        }
        // Only three cells meet at the ends of the edges between the equatorial facets.
        boolean atRa = false;
        for (int i = 0; i <= 4; i++) {
            atRa |= Math.abs(corner.ra - i * (Math.PI / 2)) < ratol;
        }
        return atRa && Math.abs(Math.abs(corner.dec) - THETAX) < tol;
    }

    /** Whether a corner on the boundary touches one cell, or two that have no edge in common. */
    private static boolean isIsolated(Corner corner) {
        if (corner.ncell != 2) {
            return corner.ncell < 2;
        }
        Corner[] a = corner.cells[0].corners;
        Corner[] b = corner.cells[1].corners;
        return a[TL] != b[BL] && a[TR] != b[TL] && a[BR] != b[TR] && a[BL] != b[BR];
    }

    // ------------------------------------------------------------------
    // Perimeters
    // ------------------------------------------------------------------

    /** The walk round each perimeter of the cells (the second half of C's {@code RegBaseMesh}). */
    private static final class Perimeters {
        private final List<Corner> corners;
        private final List<Cell> chain;

        /** How many places on the perimeters have been passed. */
        private int dist;

        Perimeters(List<Corner> corners, List<Cell> chain) {
            this.corners = corners;
            this.chain = chain;
        }

        int[] trace() {
            for (Corner corner : corners) {
                if (!corner.interior && !corner.isolated && corner.dist == UNREACHED) {
                    walk(corner);
                }
            }
            return indices(separateCells());
        }

        /** Notes the distance of each corner of the perimeter that starts at {@code start}. */
        private void walk(Corner start) {
            Corner corner = start;
            Corner old = null;
            int prevDist = UNREACHED;
            boolean steppedBack = false;
            while (true) {
                if (steppedBack) {
                    prevDist = corner.prevDistBack;
                } else {
                    reach(corner, old, start, prevDist);
                }
                Step step = new Step(corner, start, cellsToTry(corner, old), prevDist);
                Corner next = step.next();
                prevDist = step.prevDist;
                if (next == start) {
                    return;
                }
                if (next == null) {
                    // A dead end, such as a link of one corner into a hole: go back a corner.
                    if (corner.pathBack == null) {
                        throw internal("Next perimeter corner is undefined");
                    }
                    dist--;
                    if (corner.dist2 == dist) {
                        corner.dist2 = UNREACHED;
                    } else if (corner.dist == dist) {
                        corner.dist = UNREACHED;
                    }
                    corner = corner.pathBack;
                    old = corner.pathBack;
                    steppedBack = true;
                } else if (next.interior) {
                    throw internal("Next perimeter corner is interior");
                } else {
                    old = corner;
                    corner = next;
                    steppedBack = false;
                }
            }
        }

        private void reach(Corner corner, Corner old, Corner start, int prevDist) {
            if (corner.dist == UNREACHED) {
                corner.dist = old == null ? -dist : dist;
                dist++;
            } else if (corner.dist2 == UNREACHED) {
                corner.dist2 = dist++;
            } else {
                throw internal("Corner found in more than 2 regions");
            }
            if (old == null) {
                corner.pathBack = null;
                corner.prevDistBack = UNREACHED;
            } else {
                corner.pathStart = start;
                corner.pathBack = old;
                corner.prevDistBack = prevDist;
            }
            corner.pathWrong = new Corner[4];
        }

        /**
         * The cells in which to look for the corner after {@code corner}, in order of preference: away
         * from the cell that holds the corner before it, {@code old}, and, at a corner of three cells,
         * first the cell diagonally opposite that one.
         */
        private static Cell[] cellsToTry(Corner corner, Corner old) {
            Cell[] used = corner.cells;
            switch (corner.ncell) {
                case 1:
                    return new Cell[] {used[0], null, null};
                case 2:
                    return used[0].has(old) ? new Cell[] {used[1], used[0], null} : new Cell[] {used[0], used[1], null};
                case 3:
                    int i = 0;
                    if (old != null) {
                        while (i < 3 && !used[i].has(old)) {
                            i++;
                        }
                        if (i == 3) {
                            throw internal("Old corner not found");
                        }
                    }
                    Cell holder = used[i];
                    Cell first = used[(i + 1) % 3];
                    Cell second = used[(i + 2) % 3];
                    // Opposite corners of a cell are two apart.
                    boolean opposite = holder.corners[(second.indexOf(corner) + 2) % 4] == corner;
                    return opposite ? new Cell[] {second, first, holder} : new Cell[] {first, second, holder};
                default:
                    throw internal("Boundary corner used by " + corner.ncell + " cells");
            }
        }

        /**
         * The number of cells whose four corners are perimeters of their own, which touch the rest at
         * a corner or not at all. Those cells, and no others, are left marked as isolated, and so
         * are their corners. An isolated cell whose corners the walk went round in order is on the
         * perimeter walked.
         */
        private int separateCells() {
            for (Corner corner : corners) {
                if (!corner.interior) {
                    corner.isolated = false;
                }
            }
            int count = 0;
            for (Cell cell : chain) {
                if (cell.isolated) {
                    boolean walked = true;
                    for (int k = 0; k < 4; k++) {
                        walked &= areConsecutive(cell.corners[k], cell.corners[(k + 1) % 4]);
                    }
                    cell.isolated = !walked;
                    if (cell.isolated) {
                        count++;
                        for (Corner corner : cell.corners) {
                            corner.isolated = true;
                        }
                    }
                }
            }
            return count;
        }

        /** Whether the walk went from one of two corners to the other. */
        private static boolean areConsecutive(Corner a, Corner b) {
            if (a.dist == UNREACHED || b.dist == UNREACHED) {
                return false;
            }
            int a1 = Math.abs(a.dist);
            int b1 = Math.abs(b.dist);
            return Math.abs(a1 - b1) == 1
                    || (a.dist2 != UNREACHED && Math.abs(a.dist2 - b1) == 1)
                    || (b.dist2 != UNREACHED && Math.abs(a1 - b.dist2) == 1)
                    || (a.dist2 != UNREACHED && b.dist2 != UNREACHED && Math.abs(a.dist2 - b.dist2) == 1);
        }

        /** The indices of the corners in the mesh, in order round each perimeter: see {@link #trace}. */
        private int[] indices(int nseparate) {
            int nplace = 4 * nseparate;
            for (Corner corner : corners) {
                if (!corner.interior) {
                    if (corner.dist != UNREACHED) {
                        nplace += corner.dist2 == UNREACHED ? 1 : 2;
                    } else if (!corner.isolated) {
                        throw internal("Non-isolated exterior cell was not assigned to a path");
                    }
                }
            }
            if (dist + 4 * nseparate != nplace) {
                throw internal("Initial mesh distance array has wrong length");
            }
            int[] places = new int[nplace];
            int nperimeter = 1;
            int index = 0;
            for (Corner corner : corners) {
                if (corner.interior) {
                    continue;
                }
                corner.index = index++;
                if (corner.dist != UNREACHED) {
                    if (corner.dist < 0) {
                        nperimeter++;
                        places[-corner.dist] = -corner.index;
                    } else {
                        places[corner.dist] = corner.index;
                    }
                    if (corner.dist2 != UNREACHED) {
                        places[corner.dist2] = corner.index;
                    }
                }
            }
            int place = dist;
            // C goes through the chain from the cell added last.
            for (int i = chain.size() - 1; i >= 0; i--) {
                Cell cell = chain.get(i);
                if (cell.isolated) {
                    nperimeter++;
                    places[place++] = -cell.corners[TL].index;
                    places[place++] = cell.corners[TR].index;
                    places[place++] = cell.corners[BR].index;
                    places[place++] = cell.corners[BL].index;
                }
            }
            return closed(places, nperimeter);
        }

        /** The places with each perimeter closed by a repeat of its first index. */
        private static int[] closed(int[] places, int nperimeter) {
            int[] out = new int[places.length + nperimeter];
            int n = 0;
            int first = places[0];
            for (int place : places) {
                if (n >= out.length - 1) {
                    throw internal("Mesh distance array has wrong length");
                }
                if (place < 0) {
                    out[n++] = first;
                    first = -place;
                }
                out[n++] = place;
            }
            if (n != out.length - 1) {
                throw internal("Mesh distance array has wrong length");
            }
            out[n] = first;
            return out;
        }
    }

    /** The choice of the corner that follows one on its perimeter. */
    private static final class Step {
        private final Corner corner;
        private final Corner start;
        private final Cell[] cells;

        /** The distance of the corner chosen, if another perimeter had reached it, for the next choice. */
        private int prevDist;

        Step(Corner corner, Corner start, Cell[] cells, int prevDist) {
            this.corner = corner;
            this.start = start;
            this.cells = cells;
            this.prevDist = prevDist;
        }

        /**
         * The next corner clockwise round a cell that is on the boundary and not yet on this
         * perimeter, or null. Failing one that no perimeter has reached, it may be one reached once,
         * where two perimeters touch. A step that would go back over the perimeter just walked is
         * noted as wrong, and the search made again.
         */
        Corner next() {
            for (int attempt = 0; attempt < 4; attempt++) {
                Corner next = search(false);
                if (next != null) {
                    prevDist = UNREACHED;
                    return next;
                }
                next = search(true);
                if (next != null) {
                    int dist = next.dist;
                    boolean goesBack = dist != UNREACHED
                            && prevDist != UNREACHED
                            && (dist == Math.abs(prevDist) + 1 || prevDist == Math.abs(dist) + 1);
                    if (!goesBack) {
                        prevDist = dist;
                        return next;
                    }
                    corner.pathWrong[attempt] = next;
                }
            }
            return null;
        }

        private Corner search(boolean again) {
            for (int i = 0; i < 3; i++) {
                if (cells[i] != null) {
                    int k = cells[i].indexOf(corner);
                    Corner next = k < 0 ? null : cells[i].corners[(k + 1) % 4];
                    if (next != null
                            && !next.interior
                            && next.pathStart != start
                            && (again ? next.dist2 : next.dist) == UNREACHED
                            && !corner.isWrong(next)
                            && !isHeldBy(cells[(i + 1) % 3], next)
                            && !isHeldBy(cells[(i + 2) % 3], next)) {
                        return next;
                    }
                }
            }
            return null;
        }

        /** The boundary cannot run between two corners that a neighbouring cell also has. */
        private static boolean isHeldBy(Cell cell, Corner next) {
            return cell != null && cell.has(next);
        }
    }
}
