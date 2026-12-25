package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The pixels of a two-dimensional array that pass a test against a value, and the polygons round
 * them that Polygon's {@code convex<X>} and {@code outline<X>} methods make (polygon.c). The array
 * is given row by row with the first axis varying fastest, and has pixel indices {@code lbnd} to
 * {@code ubnd} inclusive on each axis.
 */
abstract class PolygonPixels {

    /** The distance, in pixels, {@link #traceEdge} moves each vertex off a pixel corner towards the inside. */
    private static final double DELTA = 0.01;

    /** The type letter of the function called, for error messages. */
    private final String code;

    private final int oper;

    private final long[] lbnd;

    private final long[] ubnd;

    private final long xdim;

    private final long ydim;

    /**
     * The checks C makes, and those that keep the search within the array.
     *
     * @param fname C's name of the function without its type letter, for error messages
     */
    private PolygonPixels(String fname, String code, int oper, int length, int[] lbnd, int[] ubnd) {
        if (oper != Polygon.AST__LT
                && oper != Polygon.AST__LE
                && oper != Polygon.AST__EQ
                && oper != Polygon.AST__GE
                && oper != Polygon.AST__GT
                && oper != Polygon.AST__NE) {
            throw Ast.err(
                    AstException.AST__OPRIN,
                    fname + code + ": Invalid operation code (" + oper + ") supplied (programming error).");
        }
        this.code = code;
        this.oper = oper;
        this.lbnd = pair(fname + code, "lbnd", lbnd);
        this.ubnd = pair(fname + code, "ubnd", ubnd);
        xdim = this.ubnd[0] - this.lbnd[0] + 1;
        ydim = this.ubnd[1] - this.lbnd[1] + 1;
        // C reads past the array here. Neither dimension is above the length where they are
        // multiplied, so the product cannot overflow.
        if (xdim < 1 || ydim < 1 || xdim > length || ydim > length || xdim * ydim > length) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    fname + code + ": The array has " + length + " elements, which does not cover pixel bounds ("
                            + lbnd[0] + ":" + ubnd[0] + "," + lbnd[1] + ":" + ubnd[1] + ").");
        }
    }

    private static long[] pair(String method, String what, int[] v) {
        if (v.length < 2) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    method + ": The " + what + " array holds " + v.length
                            + " values.\nThis should not be less than 2.");
        }
        return new long[] {v[0], v[1]};
    }

    static PolygonPixels of(String fname, byte value, int oper, byte[] array, int[] lbnd, int[] ubnd) {
        return new PolygonPixels(fname, "B", oper, array.length, lbnd, ubnd) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PolygonPixels of(String fname, short value, int oper, short[] array, int[] lbnd, int[] ubnd) {
        return new PolygonPixels(fname, "S", oper, array.length, lbnd, ubnd) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PolygonPixels of(String fname, int value, int oper, int[] array, int[] lbnd, int[] ubnd) {
        return new PolygonPixels(fname, "I", oper, array.length, lbnd, ubnd) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PolygonPixels of(String fname, long value, int oper, long[] array, int[] lbnd, int[] ubnd) {
        return new PolygonPixels(fname, "L", oper, array.length, lbnd, ubnd) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PolygonPixels of(String fname, float value, int oper, float[] array, int[] lbnd, int[] ubnd) {
        return new PolygonPixels(fname, "F", oper, array.length, lbnd, ubnd) {
            @Override
            boolean selected(int i) {
                return selects((double) array[i], (double) value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PolygonPixels of(String fname, double value, int oper, double[] array, int[] lbnd, int[] ubnd) {
        return new PolygonPixels(fname, "D", oper, array.length, lbnd, ubnd) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    /** Whether the pixel at an index into the array passes the test. */
    abstract boolean selected(int i);

    /** The value the pixels are compared with, for an error message. */
    abstract double value();

    /** C's {@code ISVALID} for integers, all of which a {@code long} holds exactly. */
    final boolean selects(long v, long value) {
        switch (oper) {
            case Polygon.AST__LT:
                return v < value;
            case Polygon.AST__LE:
                return v <= value;
            case Polygon.AST__EQ:
                return v == value;
            case Polygon.AST__GE:
                return v >= value;
            case Polygon.AST__NE:
                return v != value;
            default:
                return v > value;
        }
    }

    /** C's {@code ISVALID} for floating point: NaN is not equal to anything, and otherwise passes no test. */
    final boolean selects(double v, double value) {
        switch (oper) {
            case Polygon.AST__LT:
                return v < value;
            case Polygon.AST__LE:
                return v <= value;
            case Polygon.AST__EQ:
                return v == value;
            case Polygon.AST__GE:
                return v >= value;
            case Polygon.AST__NE:
                return v != value;
            default:
                return v > value;
        }
    }

    /** {@link #selected(int)} for an index worked out as a {@code long}, which is within the array. */
    private boolean selected(long i) {
        return selected((int) i);
    }

    // ------------------------------------------------------------------
    // Convex hull
    // ------------------------------------------------------------------

    /**
     * The vertices of the convex hull of the selected pixels (C's {@code ConvexHull}), as {@code
     * {x, y}}: the hulls of the bottom right, top right, top left and bottom left corners of their
     * bounding box, each of which has the ends of the corner as vertices. Null if no pixel is
     * selected.
     */
    double[][] convexHull(boolean starpix) {
        long[] lo = findBoxEdge(true, true);
        if (lo[0] == 0) {
            return null;
        }
        long[] hi = findBoxEdge(true, false);
        long[] left = findBoxEdge(false, true);
        long[] right = findBoxEdge(false, false);
        Vertices[] hulls = {
            partHull(lo[1], lo[0], right[0], right[2], starpix),
            partHull(right[0], right[1], hi[1], hi[0], starpix),
            partHull(hi[2], hi[0], left[0], left[1], starpix),
            partHull(left[0], left[2], lo[2], lo[0], starpix)
        };
        Vertices all = new Vertices();
        for (Vertices h : hulls) {
            for (int i = 0; i < h.n; i++) {
                all.add(h.x[i], h.y[i]);
            }
        }
        return all.points();
    }

    /**
     * An edge of the bounding box of the selected pixels (C's {@code FindBoxEdge}), in GRID
     * indices, which start at 1: the lower or upper edge on the second axis ({@code yaxis}) or the
     * first.
     *
     * @return the index of the edge, 0 if no pixel is selected, and the greatest and least index
     *     on the other axis of the selected pixels on it
     */
    private long[] findBoxEdge(boolean yaxis, boolean low) {
        long astep = yaxis ? xdim : 1;
        long bstep = yaxis ? 1 : xdim;
        long alen = yaxis ? ydim : xdim;
        long blen = yaxis ? xdim : ydim;
        long max = 0;
        long min = 0;
        for (long k = 1; k <= alen; k++) {
            long a = low ? k : alen + 1 - k;
            long p = (a - 1) * astep;
            for (long b = 1; b <= blen; b++) {
                if (selected(p)) {
                    if (min == 0) {
                        min = b;
                    }
                    max = b;
                }
                p += bstep;
            }
            if (max != 0) {
                return new long[] {a, max, min};
            }
        }
        return new long[] {0, 0, 0};
    }

    /**
     * The hull of the selected pixels on the outer side of the line from GRID pixel {@code (xs,
     * ys)} to {@code (xe, ye)} (C's {@code PartHull}), in PIXEL coordinates.
     */
    private Vertices partHull(long xs, long ys, long xe, long ye, boolean starpix) {
        double xoff = starpix ? lbnd[0] - 1.5 : lbnd[0] - 1.0;
        double yoff = starpix ? lbnd[1] - 1.5 : lbnd[1] - 1.0;
        Vertices hull = new Vertices();
        if (xs == xe && ys == ye) {
            hull.add(xs + xoff, ys + yoff);
            return hull;
        }
        if (xs == xe || ys == ye) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astOutline(Polygon): Bounding box has zero " + (xs == xe ? "width" : "height")
                            + " (internal AST programming error).");
        }
        double xdelta = (xe - xs) / (double) (ye - ys);
        long xl = Math.min(xs, xe);
        long xr = Math.max(xs, xe);
        int yinc = ye > ys ? 1 : -1;
        for (long iy = ys; iy != ye + yinc; iy += yinc) {
            // The column where the line crosses this row.
            long xlim = (long) (0.5 + xs + xdelta * (iy - ys));
            long x0 = yinc < 0 ? xl : xlim;
            long x1 = yinc < 0 ? xlim : xr;
            long row = (iy - 1) * xdim - 1;
            for (long ix = x0; ix <= x1; ix++) {
                if (selected(row + ix)) {
                    // Remove vertices until the pixel is to the left of the line through the last two.
                    while (hull.n > 1 && !hull.turnsLeft((double) ix, (double) iy)) {
                        hull.n--;
                    }
                    hull.add((double) ix, (double) iy);
                }
            }
        }
        for (int i = 0; i < hull.n; i++) {
            hull.x[i] += xoff;
            hull.y[i] += yoff;
        }
        return hull;
    }

    // ------------------------------------------------------------------
    // Outline
    // ------------------------------------------------------------------

    /**
     * The outline of the block of selected pixels that holds the pixel {@code inside}, or where
     * that is not selected the first selected pixel {@link #findInsidePoint} finds, as {@code {x,
     * y}} (the body of C's {@code astOutline<X>}). It is smoothed if {@code maxerr} is positive or
     * {@code maxvert} above 2, as then its vertices are to be reduced to fewer.
     */
    double[][] outline(double maxerr, int maxvert, int[] inside, boolean starpix) {
        boolean smooth = maxerr > 0.0 || maxvert > 2;
        long[] in = pair("astOutline" + code, "inside", inside);
        long iv = (in[0] - lbnd[0]) + (in[1] - lbnd[1]) * xdim;
        if (in[0] < lbnd[0] || in[0] > ubnd[0] || in[1] < lbnd[1] || in[1] > ubnd[1] || !selected(iv)) {
            in = findInsidePoint();
            iv = (in[0] - lbnd[0]) + (in[1] - lbnd[1]) * xdim;
        }

        // Go right from the pixel to the edge of the block. An outline that does not enclose the
        // block is that of a hole in it, which is crossed to look for the next edge.
        Vertices candidate = null;
        boolean stopAtInvalid = true;
        long ix = in[0] + 1;
        for (; candidate == null && ix <= ubnd[0]; ix++) {
            boolean valid = selected(iv + ix - in[0]);
            if (stopAtInvalid && !valid) {
                candidate = traceEdge(ix - 1, in[1], starpix, smooth);
                stopAtInvalid = false;
            } else if (valid) {
                stopAtInvalid = true;
            }
        }
        if (candidate == null) {
            // The block reaches the edge of the array.
            candidate = traceEdge(ubnd[0], in[1], starpix, smooth);
        }
        if (candidate == null) {
            // C would go on with a null PointSet. The outline of a hole encloses it, so the
            // search leaves every hole before the edge of the array.
            throw Ast.err(
                    AstException.AST__INTER,
                    "astOutline" + code + ": No outline encloses pixel (" + in[0] + "," + in[1]
                            + ") (internal AST programming error).");
        }
        double[][] pts = candidate.points();
        if (smooth) {
            int nv = pts[0].length;
            // A box half as wide as the vertices wanted are apart, no wider than the error
            // allowed, and with room for ten of them round the outline.
            int boxsize = maxerr > 0.0 ? (int) maxerr : Integer.MAX_VALUE;
            if (maxvert > 2) {
                boxsize = (int) Math.min(boxsize, nv / (2L * maxvert));
            }
            boxsize = Math.max(Math.min(boxsize, nv / 20), 1);
            pts = new double[][] {smoothPoly(pts[0], boxsize), smoothPoly(pts[1], boxsize)};
        }
        return pts;
    }

    /**
     * The indices of the central pixel if it is selected, or of the first selected pixel met going
     * out from it in square rings, each anticlockwise from the middle of its right edge (C's {@code
     * FindInsidePoint}). The search ends at the largest ring that fits in the array.
     */
    private long[] findInsidePoint() {
        long cx = (ubnd[0] + lbnd[0]) / 2;
        long cy = (ubnd[1] + lbnd[1]) / 2;
        if (at(cx, cy)) {
            return new long[] {cx, cy};
        }
        long nskin = Math.min(Math.min(ubnd[0] - cx, cx - lbnd[0]), Math.min(ubnd[1] - cy, cy - lbnd[1]));
        for (long r = 1; r <= nskin; r++) {
            for (long iy = cy; iy <= cy + r; iy++) {
                if (at(cx + r, iy)) {
                    return new long[] {cx + r, iy};
                }
            }
            for (long ix = cx + r; ix >= cx - r; ix--) {
                if (at(ix, cy + r)) {
                    return new long[] {ix, cy + r};
                }
            }
            for (long iy = cy + r; iy >= cy - r; iy--) {
                if (at(cx - r, iy)) {
                    return new long[] {cx - r, iy};
                }
            }
            for (long ix = cx - r; ix <= cx + r; ix++) {
                if (at(ix, cy - r)) {
                    return new long[] {ix, cy - r};
                }
            }
            for (long iy = cy - r; iy < cy; iy++) {
                if (at(cx + r, iy)) {
                    return new long[] {cx + r, iy};
                }
            }
        }
        throw Ast.err(
                AstException.AST__NONIN,
                "astOutline" + code + ": Could not find a pixel value " + operText() + " "
                        + CFormat.format("%g", value()) + " in the supplied array.");
    }

    /** Whether the pixel with the given indices, which are within the array, is selected. */
    private boolean at(long ix, long iy) {
        return selected((ix - lbnd[0]) + xdim * (iy - lbnd[1]));
    }

    private String operText() {
        switch (oper) {
            case Polygon.AST__LT:
                return "less than";
            case Polygon.AST__LE:
                return "less than or equal to";
            case Polygon.AST__EQ:
                return "equal to";
            case Polygon.AST__NE:
                return "not equal to";
            case Polygon.AST__GE:
                return "greater than or equal to";
            default:
                return "greater than";
        }
    }

    /**
     * The outline of the selected pixels round pixel {@code (ix0, iy0)}, whose right neighbour is
     * not selected, traced from pixel corner to pixel corner anticlockwise (C's {@code
     * TraceEdge}), in PIXEL coordinates. Each vertex is moved a little off its corner towards the
     * inside. With {@code full} every corner is a vertex, and otherwise only those where the
     * outline turns.
     *
     * @return the vertices, or null if the outline turns right more often than left, and so
     *     encloses a hole rather than the pixels
     */
    private Vertices traceEdge(long ix0, long iy0, boolean starpix, boolean full) {
        // The offsets from the index of a pixel to its lower and upper edges.
        double lower = starpix ? -1.0 : -0.5;
        double upper = starpix ? 0.0 : 0.5;
        Vertices vert = new Vertices();
        long ix = ix0;
        long iy = iy0;
        // The corner of the pixel reached: 0 bottom left, 1 top left, 2 top right, 3 bottom right.
        // The trace starts by going up the right edge of the first pixel.
        int at = 2;
        long nright = 0;
        do {
            // Seen going round a pixel with the pixel on the left, "ahead" is the next pixel along
            // that shares this corner and edge, and "across" the one that touches the corner alone.
            int aheadX;
            int aheadY;
            int acrossX;
            int acrossY;
            switch (at) {
                case 0:
                    aheadX = 0;
                    aheadY = -1;
                    acrossX = -1;
                    acrossY = -1;
                    break;
                case 1:
                    aheadX = -1;
                    aheadY = 0;
                    acrossX = -1;
                    acrossY = 1;
                    break;
                case 2:
                    aheadX = 0;
                    aheadY = 1;
                    acrossX = 1;
                    acrossY = 1;
                    break;
                default:
                    aheadX = 1;
                    aheadY = 0;
                    acrossX = 1;
                    acrossY = -1;
                    break;
            }
            double x = ix + (at < 2 ? lower : upper);
            double y = iy + (at == 1 || at == 2 ? upper : lower);
            boolean straight = false;
            int next;
            if (within(ix + acrossX, iy + acrossY) && at(ix + acrossX, iy + acrossY)) {
                nright++;
                ix += acrossX;
                iy += acrossY;
                next = (at + 1) % 4;
            } else if (within(ix + aheadX, iy + aheadY) && at(ix + aheadX, iy + aheadY)) {
                straight = true;
                ix += aheadX;
                iy += aheadY;
                next = at;
            } else {
                nright--;
                next = (at + 3) % 4;
            }
            if (full || !straight) {
                // Off the corner into the pixels: along both the edge arrived by and that left by.
                vert.add(x + dx(at, next), y + dy(at, next));
            }
            at = next;
        } while (ix != ix0 || iy != iy0 || at != 2);
        return nright > 0 ? null : vert;
    }

    private boolean within(long ix, long iy) {
        return ix >= lbnd[0] && ix <= ubnd[0] && iy >= lbnd[1] && iy <= ubnd[1];
    }

    /** The directions off the edges that arrive at corners 0 to 3, towards the pixels, on the first axis. */
    private static double inwardX(int at) {
        return at == 0 ? DELTA : at == 2 ? -DELTA : 0.0;
    }

    /** As {@link #inwardX}, on the second axis. */
    private static double inwardY(int at) {
        return at == 3 ? DELTA : at == 1 ? -DELTA : 0.0;
    }

    private static double dx(int at, int next) {
        return at == next ? inwardX(at) : inwardX(at) + inwardX(next);
    }

    private static double dy(int at, int next) {
        return at == next ? inwardY(at) : inwardY(at) + inwardY(next);
    }

    /**
     * Replaces each vertex by the mean of the {@code 2*halfWidth + 1} vertices centred on it, going
     * round the ends of the polygon, on one axis (C's {@code SmoothPoly} with a strength of 1).
     * The half width is {@code boxsize}, or less if needed to leave room for two boxes round the
     * polygon.
     */
    private static double[] smoothPoly(double[] old, int boxsize) {
        int nv = old.length;
        int halfWidth = Math.max(Math.min(nv / 4 - 1, boxsize), 1);
        double a = 1.0 / (2 * halfWidth + 1);
        double sum = old[0];
        for (int i = 1; i <= halfWidth; i++) {
            sum += old[i] + old[nv - i];
        }
        double[] out = new double[nv];
        for (int i = 0; i < nv; i++) {
            out[i] = a * sum;
            // Move the box on by one vertex.
            int add = i + halfWidth + 1;
            int drop = i - halfWidth;
            sum += old[add < nv ? add : add - nv] - old[drop < 0 ? drop + nv : drop];
        }
        return out;
    }

    /** A growing list of positions. */
    private static final class Vertices {
        double[] x = new double[200];
        double[] y = new double[200];
        int n;

        void add(double xv, double yv) {
            if (n == x.length) {
                x = Arrays.copyOf(x, 2 * n);
                y = Arrays.copyOf(y, 2 * n);
            }
            x[n] = xv;
            y[n] = yv;
            n++;
        }

        /** Whether a position is to the left of the line through the last two. */
        boolean turnsLeft(double xv, double yv) {
            double dx1 = x[n - 1] - x[n - 2];
            double dy1 = y[n - 1] - y[n - 2];
            double dx2 = xv - x[n - 2];
            double dy2 = yv - y[n - 2];
            return dx1 * dy2 > dx2 * dy1;
        }

        double[][] points() {
            return new double[][] {Arrays.copyOf(x, n), Arrays.copyOf(y, n)};
        }
    }
}
