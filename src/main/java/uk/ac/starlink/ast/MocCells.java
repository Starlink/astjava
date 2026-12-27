package uk.ac.starlink.ast;

/**
 * The arithmetic of HEALPix cells that a {@link Moc} needs: their number, size and indices, and the
 * grid of an HPX12 projection of the sky in which each pixel is one cell.
 *
 * <p>Ported from the static functions of C {@code moc.c}, with Rust {@code regions/moc.rs}.
 */
final class MocCells {

    /** The highest HEALPix order (C's {@code AST__MXORDHPX}). */
    static final int MAX_ORDER = XphMap.AST__MXORDHPX;

    private MocCells() {}

    /**
     * Checks a value for MaxOrder.
     *
     * @throws AstException with status {@code AST__INVAR} if it is out of range
     */
    static void checkMaxOrder(int order) {
        if (order < 0 || order > MAX_ORDER) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    "astSetMaxOrder(Moc): Invalid value (" + order + ") supplied for parameter 'MaxOrder'.");
        }
    }

    /** The largest nested index at {@code order} (C's {@code MaxNpix}). */
    static long maxNpix(int order) {
        return 12 * (1L << (2 * order)) - 1;
    }

    /** The mean size of a cell at {@code order}, in arc-seconds, or 0 if there is no such order (C's {@code OrderToRes}). */
    static double orderToRes(int order) {
        return order < 0 || order > MAX_ORDER ? 0.0 : 211076.29 / (1 << order);
    }

    /**
     * The order whose cells are nearest to {@code res} arc-seconds in size (C's {@code
     * ResToOrder}). It is above {@link #MAX_ORDER} for a small enough size.
     */
    // The divisor is C's value of the logarithm of 2.
    static int resToOrder(double res) {
        return res <= 0.0 ? 0 : (int) (0.5 + Math.log(211076.29 / res) / 0.6931472);
    }

    /** The HEALPix order of a cell given by its NUNIQ value, {@code 4 * 4^order + npix}. */
    static int nuniqOrder(long nuniq) {
        return (63 - Long.numberOfLeadingZeros(nuniq / 4)) / 2;
    }

    /** The nested index, in its order, of a cell given by its NUNIQ value. */
    static long nuniqNpix(long nuniq) {
        return nuniq - (1L << (2 + 2 * nuniqOrder(nuniq)));
    }

    /** The bits of {@code v} at even positions, closed up. */
    private static long evenBits(long v) {
        long t = v & 0x5555555555555555L;
        t = (t | (t >> 1)) & 0x3333333333333333L;
        t = (t | (t >> 2)) & 0x0F0F0F0F0F0F0F0FL;
        t = (t | (t >> 4)) & 0x00FF00FF00FF00FFL;
        t = (t | (t >> 8)) & 0x0000FFFF0000FFFFL;
        return (t | (t >> 16)) & 0x00000000FFFFFFFFL;
    }

    /** The low 32 bits of {@code v} spread out to the even positions. */
    private static long spreadBits(long v) {
        long t = (v | (v << 16)) & 0x0000FFFF0000FFFFL;
        t = (t | (t << 8)) & 0x00FF00FF00FF00FFL;
        t = (t | (t << 4)) & 0x0F0F0F0F0F0F0F0FL;
        t = (t | (t << 2)) & 0x3333333333333333L;
        return (t | (t << 1)) & 0x5555555555555555L;
    }

    /**
     * The indices, counting from 1, in the HPX12 grid at {@code order} of the cell with nested
     * index {@code nested}, or {-1, -1} for an index beyond the last cell (C's {@code NestedToXy}).
     */
    static int[] nestedToXy(long nested, int order) {
        long facet = nested >> (2 * order);
        if (facet >= 12) {
            return new int[] {-1, -1};
        }
        int fi = (int) facet;
        long tj = nested & ((1L << (2 * order)) - 1);
        long nppf = 1L << order;
        long tx = nppf - 1 - evenBits(tj >> 1);
        long ty = evenBits(tj);
        int fx;
        int fy;
        if (fi < 4) {
            fx = fi;
            fy = fi + 1;
        } else if (fi < 8) {
            fx = fi - 4;
            fy = fi - 4;
        } else {
            fx = fi - 7;
            fy = fi - 8;
        }
        return new int[] {(int) (tx + fx * nppf + 1), (int) (ty + fy * nppf + 1)};
    }

    /**
     * The nested index of the cell at {@code (ix, iy)}, counting from 1, in the HPX12 grid at
     * {@code order}, or {@code Long.MAX_VALUE} for a pixel that is off the sky (C's {@code
     * XyToNested}).
     */
    static long xyToNested(int order, int ix, int iy) {
        if (ix < 1 || iy < 1) {
            return Long.MAX_VALUE;
        }
        int nppf = 1 << order;
        int fx = (ix - 1) >> order;
        int fy = (iy - 1) >> order;
        long tx = (ix - 1) - (long) nppf * fx;
        long ty = (iy - 1) - (long) nppf * fy;
        // The top right facet of the grid is the bottom left one again.
        if (fx == 4 && fy == 4) {
            fx = 0;
            fy = 0;
        }
        if (fx >= 5 || fy >= 5 || fx < fy - 1 || fx > fy + 1) {
            return Long.MAX_VALUE;
        }
        int fi = (fx + fy) / 2 + (fx - fy + 1) * 4;
        return ((long) fi << (2 * order)) | spreadBits(ty) | (spreadBits(nppf - 1 - tx) << 1);
    }

    /**
     * The nested index of the cell that holds the position {@code (x, y)} in the HPX12 grid at
     * {@code order}, or {@code Long.MAX_VALUE} for a bad position or one off the sky (C's {@code
     * PosToNested}). It is the cell with the nearest centre, or, for a position on the edge of the
     * sky for which that cell is off the sky, the one across the edge. A position within the margin
     * that the HPX projection allows for rounding is on the edge.
     */
    static long posToNested(int order, double x, double y) {
        if (x == Mapping.AST__BAD || y == Mapping.AST__BAD) {
            return Long.MAX_VALUE;
        }
        int nppf = 1 << order;
        double size = 5.0 * nppf;
        double tol = XphMap.AST__HPXTOL * nppf / 45.0;
        double ix = CMath.roundHalfAway(x);
        double iy = CMath.roundHalfAway(y);
        long result = cellIfOnGrid(order, size, ix, iy);
        if (result != Long.MAX_VALUE) {
            return result;
        }
        double edgeX = Math.floor(x) + 0.5;
        double edgeY = Math.floor(y) + 0.5;
        boolean edgeOfX = Math.abs(x - edgeX) <= tol;
        boolean edgeOfY = Math.abs(y - edgeY) <= tol;
        double ix2 = ix > edgeX ? edgeX - 0.5 : edgeX + 0.5;
        double iy2 = iy > edgeY ? edgeY - 0.5 : edgeY + 0.5;
        if (edgeOfX) {
            result = cellIfOnGrid(order, size, ix2, iy);
        }
        if (edgeOfY && result == Long.MAX_VALUE) {
            result = cellIfOnGrid(order, size, ix, iy2);
            if (edgeOfX && result == Long.MAX_VALUE) {
                result = cellIfOnGrid(order, size, ix2, iy2);
            }
        }
        return result;
    }

    /** {@link #xyToNested} for whole numbers held in doubles, which may be of any size or NaN. */
    private static long cellIfOnGrid(int order, double size, double ix, double iy) {
        return ix >= 1.0 && ix <= size && iy >= 1.0 && iy <= size
                ? xyToNested(order, (int) ix, (int) iy)
                : Long.MAX_VALUE;
    }

    /**
     * The Mapping from HPX12 grid coordinates at {@code order}, in which each pixel is one cell, to
     * ICRS longitude and latitude (C's {@code GetHPX12FrameSet}).
     */
    static Mapping hpx12GridToIcrs(int order) {
        double nppf = 1 << order;
        double origin = -0.5 * (1.0 + 5.0 * nppf);
        double m = Math.PI / (4.0 * nppf);
        WcsMap wcs = new WcsMap(2, WcsMap.AST__HPX, 1, 2);
        wcs.setPV(0, 3, 180.0);
        // A longitude outside the projection's primary range is not made bad.
        wcs.setLonCheck(false);
        wcs.invert();
        Mapping map = new CmpMap(
                new ShiftMap(new double[] {origin, origin}), new MatrixMap(2, 2, 0, new double[] {m, m, -m, m}), true);
        map = new CmpMap(map, wcs, true);
        return new CmpMap(map, new ShiftMap(new double[] {Math.PI, 0.0}), true);
    }

    /** The Mapping from ICRS longitude and latitude to HPX12 grid coordinates at {@code order}. */
    static Mapping hpx12Mapping(int order) {
        Mapping map = hpx12GridToIcrs(order);
        map.invert();
        return map;
    }
}
