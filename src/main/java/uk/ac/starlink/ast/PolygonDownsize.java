package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reduces the vertices of a polygon to a subset that still follows it (C's {@code DownsizePoly},
 * polygon.c). It starts from a triangle of three of the vertices and adds others one at a time, each
 * the one furthest from the edge that departs furthest from the polygon.
 */
final class PolygonDownsize {

    private final Frame frm;

    /** Whether the Frame is a plain Frame, in which the distances come from plane geometry. */
    private final boolean flat;

    private final double[] x;

    private final double[] y;

    private final int nv;

    private PolygonDownsize(Frame frm, double[][] pts) {
        this.frm = frm;
        flat = "Frame".equals(frm.astClass());
        x = pts[0];
        y = pts[1];
        nv = x.length;
    }

    /**
     * The vertices kept, in their original order.
     *
     * @param pts the vertices, {@code {x, y}}, which are left as they are
     * @param maxerr the greatest distance a vertex left out may be from the result, or zero or
     *     less for no limit
     * @param maxvert the most vertices to keep, or below 3 for no limit
     */
    static double[][] downsize(Frame frm, double[][] pts, double maxerr, int maxvert) {
        int nv = pts[0].length;
        int[] kept = null;
        // Written as C has it, so that a NaN maxerr is not taken for no limit.
        if (!(maxerr <= 0.0 && (maxvert < 3 || maxvert >= nv))) {
            kept = new PolygonDownsize(frm, pts).choose(maxerr, maxvert < 3 ? nv : maxvert);
        }
        if (kept == null || kept.length == nv) {
            return new double[][] {pts[0].clone(), pts[1].clone()};
        }
        Arrays.sort(kept);
        double[][] out = new double[2][kept.length];
        for (int i = 0; i < kept.length; i++) {
            out[0][i] = pts[0][kept[i]];
            out[1][i] = pts[1][kept[i]];
        }
        return out;
    }

    /**
     * Part of the polygon that one edge of the result stands for (C's {@code Segment}): the indices
     * of the vertices at its ends, the second counted on past the end of the polygon if it is
     * before the first; and the furthest vertex between them, and its distance from the edge.
     */
    private final class Segment {
        int i1;
        int i2;
        double error;

        /** The furthest vertex, or -1 until one is found. */
        int imax = -1;

        Segment(int i1, int i2) {
            setEnds(i1, i2);
        }

        /** C's {@code NewSegment} given a Segment to use again, which keeps its error and furthest vertex. */
        void setEnds(int first, int second) {
            int last = second < first ? second + nv : second;
            int wrap = first < nv ? 0 : nv;
            i1 = first - wrap;
            i2 = last - wrap;
        }

        /**
         * Finds the vertex between the ends furthest to the right of the line that joins them, or
         * to either side if {@code abs} (C's {@code FindMax}). Where all are more than one unit to
         * the left, an earlier choice is kept. C has none to keep in a new Segment, and uses a
         * value it never set; here the one least far to the left is chosen.
         */
        void findMax(boolean abs) {
            int n = i2 - i1 - 1;
            if (n < 1) {
                error = 0.0;
                imax = i1;
                return;
            }
            double[] start = {x[i1], y[i1]};
            double[] end = {x[i2 % nv], y[i2 % nv]};
            double[] dist = flat ? planeDistances(start, end, n) : frameDistances(start, end, n);
            error = -1.0;
            int nearest = 0;
            for (int i = 0; i < n; i++) {
                double d = abs ? Math.abs(dist[i]) : dist[i];
                if (d > dist[nearest]) {
                    nearest = i;
                }
                if (d > error) {
                    error = d;
                    imax = i1 + 1 + i;
                }
            }
            if (imax < 0) {
                imax = i1 + 1 + nearest;
            }
        }

        private double[] planeDistances(double[] start, double[] end, int n) {
            double bax = end[0] - start[0];
            double bay = end[1] - start[1];
            double ba = Math.sqrt(bax * bax + bay * bay);
            double[] dist = new double[n];
            for (int i = 0; i < n; i++) {
                int k = (i1 + 1 + i) % nv;
                double cax = x[k] - start[0];
                double cay = y[k] - start[1];
                dist[i] = (bay * cax - cay * bax) / ba;
            }
            return dist;
        }

        private double[] frameDistances(double[] start, double[] end, int n) {
            double[][] between = new double[2][n];
            for (int i = 0; i < n; i++) {
                int k = (i1 + 1 + i) % nv;
                between[0][i] = x[k];
                between[1][i] = y[k];
            }
            return frm.resolvePoints(start, end, between, n)[1];
        }
    }

    /** The indices of the vertices to keep, in the order chosen. */
    private int[] choose(double maxerr, int maxvert) {
        // The first two vertices are the extremes on the axis with the greater range.
        double x1 = Double.MAX_VALUE;
        double x2 = -Double.MAX_VALUE;
        double y1 = Double.MAX_VALUE;
        double y2 = -Double.MAX_VALUE;
        int i1x = 0;
        int i1y = 0;
        int i2x = nv / 2;
        int i2y = nv / 2;
        for (int i = 0; i < nv; i++) {
            if (y[i] < y1) {
                y1 = y[i];
                i1y = i;
            } else if (y[i] > y2) {
                y2 = y[i];
                i2y = i;
            }
            if (x[i] < x1) {
                x1 = x[i];
                i1x = i;
            } else if (x[i] > x2) {
                x2 = x[i];
                i2x = i;
            }
        }
        boolean tall = y2 - y1 > x2 - x1;
        int i1 = tall ? i1y : i1x;
        int i2 = tall ? i2y : i2x;

        // The third is the one furthest outside the line between them, on either side of the
        // polygon. The second is then chosen again, as the furthest outside the line between the
        // other two. They are numbered so that they go anticlockwise.
        Segment seg1 = new Segment(i1, i2);
        seg1.findMax(false);
        Segment seg2 = new Segment(i2, i1);
        seg2.findMax(false);
        int i3;
        if (seg2.error > seg1.error) {
            i3 = seg2.imax;
            seg1.setEnds(i1, i3);
            seg1.findMax(false);
            i2 = seg1.imax;
        } else {
            i2 = seg1.imax;
            seg1.setEnds(i2, i1);
            seg1.findMax(false);
            i3 = seg1.imax;
        }
        i2 = i2 >= nv ? i2 - nv : i2;
        i3 = i3 >= nv ? i3 - nv : i3;
        seg1.setEnds(i1, i2);
        seg2.setEnds(i2, i3);
        Segment seg3 = new Segment(i3, i1);

        // Grown as vertices are added: maxvert may be far more than there are.
        int[] kept = new int[8];
        kept[0] = i1;
        kept[1] = i2;
        kept[2] = i3;
        int nkept = 3;
        List<Segment> chain = new ArrayList<>();
        for (Segment seg : new Segment[] {seg3, seg1, seg2}) {
            seg.findMax(true);
            addToChain(chain, seg);
        }

        // Split the edge with the greatest error at its furthest vertex.
        while (chain.get(0).error > maxerr && nkept < maxvert) {
            Segment head = chain.remove(0);
            int at = head.imax;
            if (nkept == kept.length) {
                kept = Arrays.copyOf(kept, 2 * nkept);
            }
            kept[nkept++] = at >= nv ? at - nv : at;
            Segment rest = new Segment(at, head.i2);
            head.i2 = at;
            rest.findMax(true);
            addToChain(chain, rest);
            head.findMax(true);
            addToChain(chain, head);
        }
        return Arrays.copyOf(kept, nkept);
    }

    /** Adds a Segment to a list in order of decreasing error, after any of the same error (C's {@code AddToChain}). */
    private static void addToChain(List<Segment> chain, Segment seg) {
        int at = 0;
        while (at < chain.size() && seg.error <= chain.get(at).error) {
            at++;
        }
        chain.add(at, seg);
    }
}
