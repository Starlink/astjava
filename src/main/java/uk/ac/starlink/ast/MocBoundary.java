package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The cells that the boundary of a Region passes through, at each HEALPix order of a search for the
 * cells of the Region, found from a mesh of points along the boundary in the grid of an HPX-like
 * projection.
 *
 * <p>Ported from C {@code moc.c} ({@code BoundaryMesh}, {@code MeshScale}, {@code MeshLength},
 * {@code BoundaryKeys}, {@code InBoundary}, {@code CellKey} and {@code ParentIndex}), with Rust
 * {@code regions/moc.rs}.
 */
final class MocBoundary {

    /** What is added to each index in a key, so that neither half is negative (C's {@code KEYBIAS}). */
    static final long KEYBIAS = 1L << 30;

    /**
     * The most points in a mesh (C's {@code MESHMAX}). A boundary that needs more is sampled more
     * coarsely, and the cells near it are taken from further away.
     */
    private static final int MESHMAX = 2097152;

    /** The keys, in order, of the cells at each order that hold a point of the mesh. */
    private final long[][] keys;

    /** How many cells away from one of those the boundary may be, at each order. */
    private final int[] radius;

    /**
     * Records the cells, from {@code minOrder} up to the one below {@code maxOrder}, that hold a
     * point of a mesh (C's {@code BoundaryKeys}).
     *
     * @param mesh the points, in grid coordinates at {@code maxOrder}
     * @param spacing the distance between neighbouring points
     */
    MocBoundary(double[][] mesh, double spacing, int maxOrder, int minOrder) {
        keys = new long[maxOrder][];
        radius = new int[maxOrder];
        int n = mesh[0].length;
        long[] cells = new long[n];
        for (int i = 0; i < n; i++) {
            cells[i] = cellKey((long) Math.floor(mesh[0][i] + 0.5), (long) Math.floor(mesh[1][i] + 0.5));
        }
        for (int order = maxOrder - 1; order >= minOrder; order--) {
            long[] parents = new long[cells.length];
            for (int i = 0; i < cells.length; i++) {
                parents[i] = cellKey(
                        parentIndex((cells[i] & 0xFFFFFFFFL) - KEYBIAS), parentIndex((cells[i] >> 32) - KEYBIAS));
            }
            cells = distinct(parents);
            keys[order] = cells;
            radius[order] = Math.max(1, (int) Math.ceil(spacing / (1L << (maxOrder - order))));
        }
    }

    /** The values in {@code v} in order and once each; {@code v} is changed. */
    private static long[] distinct(long[] v) {
        Arrays.sort(v);
        int n = 0;
        for (long value : v) {
            if (n == 0 || value != v[n - 1]) {
                v[n++] = value;
            }
        }
        return Arrays.copyOf(v, n);
    }

    /** One number for the two grid indices of a cell. */
    static long cellKey(long ix, long iy) {
        return ((iy + KEYBIAS) << 32) | (ix + KEYBIAS);
    }

    /** The grid index on one axis of the cell at the order below that holds the cell with index {@code g}. */
    static long parentIndex(long g) {
        return Math.floorDiv(g + 1, 2L);
    }

    /** Whether the boundary may pass through a cell (C's {@code InBoundary}). */
    boolean near(int order, long ix, long iy) {
        int rad = radius[order];
        for (int dy = -rad; dy <= rad; dy++) {
            for (int dx = -rad; dx <= rad; dx++) {
                if (Arrays.binarySearch(keys[order], cellKey(ix + dx, iy + dy)) >= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // The mesh
    // ------------------------------------------------------------------

    /** A mesh of points along the boundary of a Region. */
    static final class Mesh {

        /** The points, one array to an axis. */
        final double[][] points;

        /** The largest distance between neighbouring points, in grid units. */
        final double spacing;

        private Mesh(double[][] points, double spacing) {
            this.points = points;
            this.spacing = spacing;
        }
    }

    /**
     * A mesh of points about one grid unit apart along the boundary of a Region whose Frame is the
     * grid of an HPX-like projection at {@code maxOrder} (C's {@code BoundaryMesh}). The MeshSize of
     * the Region is changed.
     *
     * @return the mesh, or null if the Region has none that can be used
     */
    static Mesh meshOf(Region region, int maxOrder) {
        try {
            Scale scale = new Scale(maxOrder);
            if (!scale.measure(region, null)) {
                return null;
            }
            int size = (int) Math.min(MESHMAX, Math.max(200.0, Math.ceil(scale.length)));
            region.setMeshSizeValue(size);
            double[][] points = region.regMesh();
            if (meshLength(points) == AstObject.AST__BAD) {
                return null;
            }
            return new Mesh(points, Math.max(scale.length / size, scale.spacing));
        } catch (AstException e) {
            // As in C, an error in finding the mesh means only that there is none.
            return null;
        }
    }

    /** What decides the density of a mesh: C's {@code MeshScale}. */
    static final class Scale {

        private final int maxOrder;

        /** The length of the longest boundary of a component of the Region, in grid units. */
        double length;

        /** The size of the largest cells of a Moc in the Region, whose corners are its mesh, in grid units. */
        double spacing;

        Scale(int maxOrder) {
            this.maxOrder = maxOrder;
        }

        /**
         * Measures a Region, or each component of a CmpRegion.
         *
         * @param map the Mapping from the Frame the Region represents to the grid, or null if that
         *     is the grid
         * @return whether each component has a boundary that can be measured
         */
        boolean measure(Region region, Mapping map) {
            if (region instanceof CmpRegion) {
                // The components are in the base Frame of the CmpRegion.
                Mapping toGrid = region.regMapping();
                if (map != null) {
                    toGrid = Region.isUnitMap(toGrid) ? map : new CmpMap(toGrid, map, true);
                }
                CmpRegion cmp = (CmpRegion) region;
                return measure(cmp.getRegion1(), toGrid) && measure(cmp.getRegion2(), toGrid);
            } else if (region instanceof Moc) {
                if (((Moc) region).testMaxOrder()) {
                    spacing = Math.max(spacing, Math.scalb(1.0, maxOrder - ((Moc) region).getMaxOrder()));
                }
                return true;
            } else if (region instanceof PointList) {
                return true;
            } else {
                double[][] mesh = region.regMesh();
                if (map != null) {
                    mesh = map.transform(mesh, mesh[0].length, true);
                }
                double leaf = meshLength(mesh);
                if (leaf == AstObject.AST__BAD) {
                    return false;
                }
                length = Math.max(length, leaf);
                return true;
            }
        }
    }

    /**
     * The length of the closed boundary that a mesh follows, the last of its points being next to
     * the first (C's {@code MeshLength}), or {@code AST__BAD} if there are no points or one is bad.
     * Neighbouring points on either side of a seam of the projection are far apart in the grid, so
     * this is an upper limit.
     */
    static double meshLength(double[][] mesh) {
        double[] x = mesh[0];
        double[] y = mesh[1];
        int n = x.length;
        double result = n < 1 ? AstObject.AST__BAD : 0.0;
        for (int i = 0; i < n; i++) {
            if (x[i] == AstObject.AST__BAD || y[i] == AstObject.AST__BAD) {
                return AstObject.AST__BAD;
            }
            int next = i + 1 < n ? i + 1 : 0;
            double dx = x[next] - x[i];
            double dy = y[next] - y[i];
            result += Math.sqrt(dx * dx + dy * dy);
        }
        return result;
    }
}
