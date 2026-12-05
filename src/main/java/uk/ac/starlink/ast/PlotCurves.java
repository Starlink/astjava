package uk.ac.starlink.ast;

import java.util.Arrays;
import uk.ac.starlink.ast.PlotDrawState.FloatList;

/**
 * The curve tracer: curves in the current Frame of a Plot drawn as polylines in graphics
 * coordinates, subdivided where they bend or break, clipped to the plotting area, and joined into
 * as few polylines as possible before they are drawn.
 *
 * <p>Ported from C {@code plot.c} ({@code Crv}, {@code CrvLine}, {@code CrvChordCheck}, {@code
 * AxPlot}, {@code LinePlot}, {@code GridLine}, {@code Map1}, {@code Map2}, {@code Apoly}, {@code
 * Bpoly}, {@code Opoly}, {@code Fpoly} and {@code PurgeCdata}) with Rust {@code plot/curve.rs}.
 */
final class PlotCurves {

    /** C's {@code CRV_NSEG}: the segments a curve is first divided into. */
    private static final int CRV_NSEG = 14;

    /** C's {@code CRV_NPNT}: the points that divide it. */
    private static final int CRV_NPNT = CRV_NSEG + 1;

    /** C's {@code CRV_MXENT}: how deeply a segment is subdivided. */
    private static final int CRV_MXENT = 10;

    /** C's {@code AST__PLOT_CRV_MXBRK}: the most breaks a curve may have. */
    static final int CRV_MXBRK = 1000;

    private static final double BAD = AstObject.AST__BAD;

    private PlotCurves() {}

    /**
     * C's {@code AstPlotCurveData}: where a curve was drawn, as the points where it enters and
     * leaves the plotting area or a gap in the valid coordinates (two for each break), the unit
     * vectors along it there, and its length in graphics coordinates.
     */
    static final class CurveData {
        /** Whether the curve was entirely outside the plotting area or bad. */
        boolean out;

        FloatList xbrk = new FloatList();
        FloatList ybrk = new FloatList();
        FloatList vxbrk = new FloatList();
        FloatList vybrk = new FloatList();

        /** The length of the curve in graphics coordinates. */
        float length;

        void push(float x, float y, float vx, float vy) {
            xbrk.add(x);
            ybrk.add(y);
            vxbrk.add(vx);
            vybrk.add(vy);
        }

        void clearBreaks() {
            xbrk.clear();
            ybrk.clear();
            vxbrk.clear();
            vybrk.clear();
        }

        /** C's {@code PurgeCdata}: removes breaks that start and end at the same point. */
        void purge() {
            int brk = 0;
            while (brk < xbrk.size()) {
                if (xbrk.get(brk) == xbrk.get(brk + 1) && ybrk.get(brk) == ybrk.get(brk + 1)) {
                    xbrk.removePair(brk);
                    ybrk.removePair(brk);
                    vxbrk.removePair(brk);
                    vybrk.removePair(brk);
                } else {
                    brk += 2;
                }
            }
        }

        CurveData copy() {
            CurveData c = new CurveData();
            c.out = out;
            c.xbrk = xbrk.copy();
            c.ybrk = ybrk.copy();
            c.vxbrk = vxbrk.copy();
            c.vybrk = vybrk.copy();
            c.length = length;
            return c;
        }
    }

    /**
     * A curve as a function from the distance along it, 0 to 1, to graphics positions: C's {@code
     * Crv_map} functions {@code Map1} to {@code Map5}, with the globals each reads.
     */
    @FunctionalInterface
    interface CurveMap {
        /** Gives the graphics positions of the distances {@code d}. */
        void map(Plot p, double[] d, double[] x, double[] y);
    }

    /** C's {@code Map1}: a curve along one axis of the current Frame, the others fixed. */
    private static final class AxisMap implements CurveMap {
        private final double[] origin;
        private final double length;
        private final int axis;
        private final boolean log;
        private final boolean norm;

        AxisMap(double[] origin, double length, int axis, boolean log, boolean norm) {
            this.origin = origin;
            this.length = length;
            this.axis = axis;
            this.log = log;
            this.norm = norm;
        }

        @Override
        public void map(Plot p, double[] d, double[] x, double[] y) {
            int n = d.length;
            int ncoord = origin.length;
            double axorig;
            double axscale;
            boolean neg = false;
            if (log) {
                neg = origin[axis] < 0.0;
                axorig = Math.log10(Math.abs(origin[axis]));
                axscale = Math.log10(Math.abs(origin[axis] + length)) - axorig;
            } else {
                axorig = origin[axis];
                axscale = length;
            }
            double[][] phys = new double[ncoord][n];
            for (int j = 0; j < ncoord; j++) {
                Arrays.fill(phys[j], origin[j]);
            }
            for (int i = 0; i < n; i++) {
                double v = axorig + axscale * d[i];
                if (log) {
                    v = neg ? -CMath.powTen(v) : CMath.powTen(v);
                }
                phys[axis][i] = v;
            }
            double[][] graph = p.trans(null, null, phys, n, false, true);
            System.arraycopy(graph[0], 0, x, 0, n);
            System.arraycopy(graph[1], 0, y, 0, n);
            if (norm) {
                Frame frame = p.getFrame(FrameSet.AST__CURRENT);
                for (int i = 0; i < n; i++) {
                    double[] orig = new double[ncoord];
                    for (int j = 0; j < ncoord; j++) {
                        orig[j] = phys[j][i];
                    }
                    double[] work = orig.clone();
                    frame.norm(work);
                    for (int j = 0; j < ncoord; j++) {
                        if (!MappingHelpers.astEquals(work[j], orig[j], 1.0e8)) {
                            x[i] = BAD;
                            y[i] = BAD;
                            break;
                        }
                    }
                }
            }
        }
    }

    /** C's {@code Map2}: a straight line in graphics coordinates. */
    private static final class LineMap implements CurveMap {
        private final double x0;
        private final double y0;
        private final double dx;
        private final double dy;

        LineMap(double x0, double y0, double dx, double dy) {
            this.x0 = x0;
            this.y0 = y0;
            this.dx = dx;
            this.dy = dy;
        }

        @Override
        public void map(Plot p, double[] d, double[] x, double[] y) {
            int n = d.length;
            for (int i = 0; i < n; i++) {
                x[i] = x0 + dx * d[i];
                y[i] = y0 + dy * d[i];
            }
            double[][] phys = p.trans(null, null, new double[][] {x.clone(), y.clone()}, n, true, false);
            for (double[] row : phys) {
                for (int i = 0; i < n; i++) {
                    if (row[i] == BAD) {
                        x[i] = BAD;
                        y[i] = BAD;
                    }
                }
            }
        }
    }

    /**
     * C's {@code Map5}: the boundary of a Region in the current Frame, as the Region traces it
     * ({@link Region#regTrace}), mapped into graphics coordinates by the Plot's base to current
     * Mapping with any Regions in it removed.
     */
    private static final class RegionMap implements CurveMap {
        private final Region region;
        private final Mapping toGraphics;

        RegionMap(Region region, Mapping map) {
            this.region = region;
            this.toGraphics = map;
        }

        @Override
        public void map(Plot p, double[] d, double[] x, double[] y) {
            int n = d.length;
            double[][] phys = region.regTrace(d);
            if (phys == null) {
                // A part of a split Region that cannot be traced, which C reads from an array
                // nothing filled, is bad.
                phys = new double[region.getNaxes()][n];
                for (double[] axis : phys) {
                    Arrays.fill(axis, BAD);
                }
            }
            double[][] graph = p.trans(null, toGraphics, phys, n, false, true);
            System.arraycopy(graph[0], 0, x, 0, n);
            System.arraycopy(graph[1], 0, y, 0, n);
        }
    }

    /**
     * C's {@code Map3}: the geodesic from one position of the current Frame to another, mapped into
     * graphics coordinates by the Plot's base to current Mapping.
     */
    private static final class GeodesicMap implements CurveMap {
        private final double[] origin;
        private final double[] end;
        private final double scale;
        private final Mapping toGraphics;

        GeodesicMap(double[] origin, double[] end, double scale, Mapping toGraphics) {
            this.origin = origin;
            this.end = end;
            this.scale = scale;
            this.toGraphics = toGraphics;
        }

        @Override
        public void map(Plot p, double[] d, double[] x, double[] y) {
            int n = d.length;
            Frame frame = p.getFrame(FrameSet.AST__CURRENT);
            double[][] phys = new double[origin.length][n];
            for (int i = 0; i < n; i++) {
                double[] pos = frame.offset(origin, end, scale * d[i]);
                for (int j = 0; j < phys.length; j++) {
                    phys[j][i] = pos[j];
                }
            }
            double[][] graph = p.trans(null, toGraphics, phys, n, false, true);
            System.arraycopy(graph[0], 0, x, 0, n);
            System.arraycopy(graph[1], 0, y, 0, n);
        }
    }

    /**
     * C's {@code Map4}: a curve given by a Mapping from the distance along it to a position in the
     * current Frame.
     */
    private static final class UserMap implements CurveMap {
        private final Mapping umap;
        private final Mapping toGraphics;

        UserMap(Mapping umap, Mapping toGraphics) {
            this.umap = umap;
            this.toGraphics = toGraphics;
        }

        @Override
        public void map(Plot p, double[] d, double[] x, double[] y) {
            int n = d.length;
            double[][] phys = umap.transform(new double[][] {d.clone()}, n, true);
            double[][] graph = p.trans(null, toGraphics, phys, n, false, true);
            System.arraycopy(graph[0], 0, x, 0, n);
            System.arraycopy(graph[1], 0, y, 0, n);
        }
    }

    /**
     * C's {@code CrvChordCheck}: whether the point {@code (px, py)}, which the curve passes through
     * between the ends of the chord {@code (xa, ya)} to {@code (xb, yb)}, is near the chord's
     * middle and within {@code sqrt(limit2)} of it.
     */
    private static boolean crvChordCheck(
            double xa, double ya, double xb, double yb, double px, double py, double limit2, double scerr) {
        double dx = xb - xa;
        double dy = yb - ya;
        double len2 = dx * dx + dy * dy;
        if (len2 <= 0.0) {
            return true;
        }
        // Where the point projects on to the line of the chord, as a fraction of the way from the
        // start to the end: it must fall in the middle part.
        double t = ((px - xa) * dx + (py - ya) * dy) / len2;
        if (t * (1.0 + scerr) < 1.0 || (1.0 - t) * (1.0 + scerr) < 1.0) {
            return false;
        }
        // It must also lie within the tolerance of the chord.
        double qx = xa + t * dx;
        double qy = ya + t * dy;
        return (px - qx) * (px - qx) + (py - qy) * (py - qy) <= limit2;
    }

    /** C's {@code Crv_*} globals: the state of the curve being traced. */
    static final class Crv {
        double scerr;
        double ux0 = BAD;
        double uy0 = BAD;
        double tol;
        double limit;
        boolean ink;
        double xlo;
        double xhi;
        double ylo;
        double yhi;
        boolean clip;
        boolean out = true;
        double xl;
        double yl;
        double vxl;
        double vyl;
        float len;
        CurveData brk = new CurveData();
        int nbrk;
        int nent;
        final String method;

        /**
         * Sets the globals as {@code AxPlot}, {@code LinePlot} and {@code DrawRegion} do.
         *
         * @param limitTol the tolerance that sets how far a curve may be from a straight line
         * @param gapTol the distance that makes a break
         */
        Crv(Plot p, double limitTol, double gapTol, boolean ink, String method) {
            this.scerr = p.logPlot(1) || p.logPlot(2) ? 100.0 : 1.5;
            this.tol = gapTol;
            this.limit = 0.5 * limitTol * limitTol;
            this.ink = ink;
            this.xlo = p.xlo;
            this.xhi = p.xhi;
            this.ylo = p.ylo;
            this.yhi = p.yhi;
            this.clip = (p.clip() & 1) != 0;
            this.method = method;
        }

        /** Gets ready to trace another segment of the same polyline. */
        void startSegment() {
            ux0 = BAD;
            out = true;
            brk = new CurveData();
        }
    }

    /** C's {@code CrvStatics}: the fields that outlive the call that sets them. */
    private static final class CrvShared {
        double limit2;
        boolean allBad;
    }

    private static double dmax(double a, double b) {
        return a > b ? a : b;
    }

    private static double dmin(double a, double b) {
        return a < b ? a : b;
    }

    /** C's {@code Fpoly_scmp} and {@code Fpoly_ecmp}. */
    private static int fcmp(float a, float b) {
        return a < b ? -1 : (a > b ? 1 : 0);
    }

    /** C's {@code EQUAL} on floats, as Fpoly uses it. */
    private static boolean feq(float a, float b) {
        double tol = Math.max(1.0e8 * ((Math.abs((double) a) + Math.abs((double) b)) * Math.ulp(1.0)), 1.0e-12);
        return Math.abs((double) (a - b)) <= tol;
    }

    // ------------------------------------------------------------------
    // The polyline buffer
    // ------------------------------------------------------------------

    /** C's {@code Apoly}: adds a point to the polyline being built and to the grid's bounding box. */
    static void apoly(Plot p, float x, float y) {
        PlotDrawState d = p.draw;
        d.polyX.add(x);
        d.polyY.add(y);
        d.boxLbnd[0] = PlotGrfAttrs.fmin(x, d.boxLbnd[0]);
        d.boxUbnd[0] = PlotGrfAttrs.fmax(x, d.boxUbnd[0]);
        d.boxLbnd[1] = PlotGrfAttrs.fmin(y, d.boxLbnd[1]);
        d.boxUbnd[1] = PlotGrfAttrs.fmax(y, d.boxUbnd[1]);
    }

    /** C's {@code Bpoly}: starts a new polyline at a point unless it continues the current one. */
    static void bpoly(Plot p, float x, float y) {
        PlotDrawState d = p.draw;
        boolean ignore = !d.polyX.isEmpty() && feq(d.polyX.last(), x) && feq(d.polyY.last(), y);
        if (!ignore) {
            opoly(p);
            apoly(p, x, y);
        }
    }

    /** C's {@code Opoly}: ends the polyline being built. */
    static void opoly(Plot p) {
        PlotDrawState d = p.draw;
        if (!d.polyX.isEmpty()) {
            d.polys.add(new float[][] {d.polyX.toArray(), d.polyY.toArray()});
            d.polyX.clear();
            d.polyY.clear();
        }
    }

    /** The x of the start or the end of a polyline, without allocating. */
    private static float xOf(float[][] poly, boolean first) {
        return first ? poly[0][0] : poly[0][poly[0].length - 1];
    }

    /** The y of the start or the end of a polyline, without allocating. */
    private static float yOf(float[][] poly, boolean first) {
        return first ? poly[1][0] : poly[1][poly[1].length - 1];
    }

    /**
     * The indices of the polylines in increasing order of the x of their starts or ends, equal
     * values in the order of the polylines (a stable merge sort, as Rust's stable sort is).
     */
    private static int[] sortedByX(float[][][] polys, boolean first) {
        int n = polys.length;
        int[] key = new int[n];
        int[] tmp = new int[n];
        for (int i = 0; i < n; i++) {
            key[i] = i;
        }
        mergeSortByX(polys, first, key, tmp, 0, n);
        return key;
    }

    private static void mergeSortByX(float[][][] polys, boolean first, int[] key, int[] tmp, int lo, int hi) {
        if (hi - lo < 2) {
            return;
        }
        int mid = (lo + hi) >>> 1;
        mergeSortByX(polys, first, key, tmp, lo, mid);
        mergeSortByX(polys, first, key, tmp, mid, hi);
        int i = lo;
        int j = mid;
        int k = lo;
        while (i < mid && j < hi) {
            if (fcmp(xOf(polys[key[j]], first), xOf(polys[key[i]], first)) < 0) {
                tmp[k++] = key[j++];
            } else {
                tmp[k++] = key[i++];
            }
        }
        System.arraycopy(key, i, tmp, k, mid - i);
        System.arraycopy(key, j, tmp, k + mid - i, hi - j);
        System.arraycopy(tmp, lo, key, lo, hi - lo);
    }

    /**
     * C's {@code Fpoly}: draws the finished polylines, joining those that end where another
     * starts. C marks polyline 0 drawn where it means the first polyline of each joined line, so
     * a polyline that starts a joined line, other than the first, is found again by the search for
     * one ending where the line has reached, and is drawn a second time, reversed, on the end of
     * itself. C sorts with {@code qsort}, whose order of equal values depends on the platform; this
     * sorts stably, as the Rust port does.
     */
    static void fpoly(Plot p) {
        opoly(p);
        PlotDrawState d = p.draw;
        float[][][] polys = d.polys.toArray(new float[0][][]);
        d.polys.clear();
        int npoly = polys.length;
        if (npoly == 1) {
            PlotGrfAttrs.gLine(p, polys[0][0], polys[0][1]);
            return;
        }
        if (npoly == 0) {
            return;
        }
        // Stable sorts of the polyline indices by the x of their starts and of their ends, as Rust's.
        int[] skey = sortedByX(polys, true);
        int[] ekey = sortedByX(polys, false);
        boolean[] drawn = new boolean[npoly];
        // Polylines are marked drawn and never unmarked, so the search for the next undrawn one
        // carries on from where the last stopped.
        int nextUndrawn = 0;
        // Entries are polyline indices, negated for a polyline joined reversed; polyline 0
        // reversed is 0, as in C.
        int[] polylist = new int[npoly + 1];
        while (true) {
            int ipoly = -1;
            while (nextUndrawn < npoly) {
                if (!drawn[nextUndrawn]) {
                    ipoly = nextUndrawn;
                    break;
                }
                nextUndrawn++;
            }
            if (ipoly < 0) {
                break;
            }
            int nlist = 0;
            polylist[nlist++] = ipoly;
            drawn[0] = true;
            float xt = xOf(polys[ipoly], false);
            float yt = yOf(polys[ipoly], false);
            int polylen = polys[ipoly][0].length;
            while (true) {
                int foundPass = -1;
                int foundPoly = -1;
                for (int ipass = 0; ipass < 2 && foundPass < 0; ipass++) {
                    int[] key = ipass == 0 ? skey : ekey;
                    boolean first = ipass == 0;
                    int ilo = 0;
                    int ihi = npoly - 1;
                    int imid;
                    int jpoly;
                    while (true) {
                        imid = (ilo + ihi) / 2;
                        jpoly = key[imid];
                        float xmid = xOf(polys[key[imid]], first);
                        if (feq(xmid, xt)) {
                            break;
                        } else if (xmid > xt) {
                            if (ihi == imid) {
                                jpoly = key[ilo];
                                if (!feq(xOf(polys[key[ilo]], first), xt)) {
                                    jpoly = -1;
                                }
                                break;
                            }
                            ihi = imid;
                        } else {
                            if (ilo == imid) {
                                jpoly = key[ihi];
                                if (!feq(xOf(polys[key[ihi]], first), xt)) {
                                    jpoly = -1;
                                }
                                break;
                            }
                            ilo = imid;
                        }
                    }
                    if (jpoly < 0) {
                        continue;
                    }
                    if (feq(yOf(polys[jpoly], first), yt) && !drawn[jpoly]) {
                        foundPass = ipass;
                        foundPoly = jpoly;
                        continue;
                    }
                    int hit = -1;
                    for (int k = imid - 1; k >= 0; k--) {
                        if (!feq(xOf(polys[key[k]], first), xt)) {
                            break;
                        }
                        if (feq(yOf(polys[key[k]], first), yt) && !drawn[key[k]]) {
                            hit = key[k];
                            break;
                        }
                    }
                    if (hit < 0) {
                        for (int k = imid + 1; k < npoly; k++) {
                            if (!feq(xOf(polys[key[k]], first), xt)) {
                                break;
                            }
                            if (feq(yOf(polys[key[k]], first), yt) && !drawn[key[k]]) {
                                hit = key[k];
                                break;
                            }
                        }
                    }
                    if (hit >= 0) {
                        foundPass = ipass;
                        foundPoly = hit;
                    }
                }
                if (foundPass < 0) {
                    break;
                }
                int ipoint = polys[foundPoly][0].length - 1;
                if (foundPass == 0) {
                    polylist[nlist++] = foundPoly;
                    xt = xOf(polys[foundPoly], false);
                    yt = yOf(polys[foundPoly], false);
                } else {
                    polylist[nlist++] = -foundPoly;
                    xt = xOf(polys[foundPoly], true);
                    yt = yOf(polys[foundPoly], true);
                }
                polylen += ipoint;
                drawn[foundPoly] = true;
            }
            if (nlist == 1) {
                PlotGrfAttrs.gLine(p, polys[polylist[0]][0], polys[polylist[0]][1]);
            } else {
                float[] xnew = new float[polylen];
                float[] ynew = new float[polylen];
                int n = 0;
                for (int k = 0; k < nlist; k++) {
                    int entry = polylist[k];
                    if (entry >= 0) {
                        float[][] poly = polys[entry];
                        int skip = k != 0 ? 1 : 0;
                        for (int i = skip; i < poly[0].length; i++) {
                            xnew[n] = poly[0][i];
                            ynew[n++] = poly[1][i];
                        }
                    } else {
                        float[][] poly = polys[-entry];
                        int np = k == 0 ? poly[0].length : poly[0].length - 1;
                        for (int i = np - 1; i >= 0; i--) {
                            xnew[n] = poly[0][i];
                            ynew[n++] = poly[1][i];
                        }
                    }
                }
                PlotGrfAttrs.gLine(p, xnew, ynew);
            }
        }
    }

    // ------------------------------------------------------------------
    // Crv and CrvLine
    // ------------------------------------------------------------------

    /**
     * C's {@code Crv}: traces a curve through the {@code CRV_NPNT} points {@code (x, y)} at the
     * distances {@code d}, drawing the segments that are straight to within the tolerance, and
     * subdividing the rest.
     *
     * @param skipbad whether a segment with no point inside the plotting area is not subdivided
     * @param bounds the bounding box of the parent segment, {@code {xlo, xhi, ylo, yhi}}, or null
     */
    private static void crv(
            Plot p,
            CurveMap map,
            Crv crv,
            CrvShared shared,
            double[] d,
            double[] x,
            double[] y,
            boolean skipbad,
            double[] bounds) {
        if (crv.nent == 0) {
            shared.limit2 = 20.0 * crv.limit / (CRV_NSEG * CRV_NSEG);
        }
        crv.nent++;

        boolean lastOk;
        double lastX;
        double lastY;
        if (x[0] != BAD && y[0] != BAD) {
            lastOk = true;
            lastX = x[0];
            lastY = y[0];
            shared.allBad = (x[0] < crv.xlo || x[0] > crv.xhi || y[0] < crv.ylo || y[0] > crv.yhi) && crv.clip;
        } else {
            lastOk = false;
            lastX = 0.0;
            lastY = 0.0;
            shared.allBad = true;
        }
        double[] bbox = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
        double[] dx = new double[CRV_NSEG];
        double[] dy = new double[CRV_NSEG];
        double[] dl2 = new double[CRV_NSEG];
        int nlong = 0;
        int nshort = 0;
        double totlen = 0.0;
        for (int i = 0; i < CRV_NSEG; i++) {
            double px = x[i + 1];
            double py = y[i + 1];
            if (px != BAD && py != BAD) {
                if (px < bbox[0]) {
                    bbox[0] = px;
                }
                if (px > bbox[1]) {
                    bbox[1] = px;
                }
                if (py < bbox[2]) {
                    bbox[2] = py;
                }
                if (py > bbox[3]) {
                    bbox[3] = py;
                }
                if (!crv.clip || (px >= crv.xlo && px <= crv.xhi && py >= crv.ylo && py <= crv.yhi)) {
                    shared.allBad = false;
                }
                if (lastOk) {
                    double t1 = px - lastX;
                    double t2 = py - lastY;
                    double t3 = t1 * t1 + t2 * t2;
                    dx[i] = t1;
                    dy[i] = t2;
                    dl2[i] = t3;
                    if (totlen != BAD) {
                        totlen += Math.sqrt(t3);
                    }
                    if (t3 > shared.limit2) {
                        nlong++;
                    } else {
                        nshort++;
                    }
                } else {
                    dx[i] = BAD;
                    dy[i] = BAD;
                    dl2[i] = BAD;
                    totlen = BAD;
                }
                lastOk = true;
                lastX = px;
                lastY = py;
            } else {
                dx[i] = BAD;
                dy[i] = BAD;
                dl2[i] = BAD;
                totlen = BAD;
                lastOk = false;
            }
        }

        // Which segments can be drawn as single straight lines.
        double vxl = crv.ux0;
        double vyl = crv.uy0;
        double dll = BAD;
        if (totlen != BAD) {
            totlen /= CRV_NSEG;
            totlen *= totlen;
        }
        boolean[] segOk = new boolean[CRV_NSEG];
        for (int i = 0; i < CRV_NSEG; i++) {
            if (dl2[i] != BAD && dl2[i] > 0.0) {
                double dl = Math.sqrt(dl2[i]);
                double vx = dx[i] / dl;
                double vy = dy[i] / dl;
                // A short curve is drawn as one line, unless the segment itself is long, as one
                // that crosses a gap in the sky is.
                if (totlen != BAD && totlen < crv.limit && dl2[i] < crv.limit) {
                    segOk[i] = true;
                } else if (vxl != BAD) {
                    double cosang = vxl * vx + vyl * vy;
                    if (cosang < 0.8 || dl2[i] * (1.0 - cosang * cosang) > crv.limit) {
                        segOk[i] = false;
                        if (i > 0) {
                            segOk[i - 1] = false;
                        }
                    } else if (dll != BAD && (dl < dll / crv.scerr || dl > dll * crv.scerr)) {
                        segOk[i] = false;
                        if (i > 0) {
                            segOk[i - 1] = false;
                        }
                    } else {
                        segOk[i] = true;
                    }
                } else {
                    segOk[i] = true;
                }
                vxl = vx;
                vyl = vy;
                dll = dl;
            } else {
                segOk[i] = false;
                vxl = BAD;
                vyl = BAD;
                dll = BAD;
            }
        }
        // The tests above accept a segment on the evidence of its neighbours alone, so a chord
        // across a gap in the mapping that matches them in length and direction is accepted too.
        // Check every accepted segment long enough for such a chord to be out by more than the
        // tolerance: map the curve at the segment's parameter midpoint and require that point to
        // lie within the tolerance of the chord and near its middle. A segment that fails is
        // treated like one that failed the angle test.
        int[] midi = new int[CRV_NSEG];
        double[] midd = new double[CRV_NSEG];
        int nmid = 0;
        for (int i = 0; i < CRV_NSEG; i++) {
            if (segOk[i] && dl2[i] > 4.0 * crv.limit) {
                midi[nmid] = i;
                midd[nmid] = 0.5 * (d[i] + d[i + 1]);
                nmid++;
            }
        }
        if (nmid > 0) {
            double[] midx = new double[nmid];
            double[] midy = new double[nmid];
            map.map(p, Arrays.copyOf(midd, nmid), midx, midy);
            for (int j = 0; j < nmid; j++) {
                int i = midi[j];
                if (midx[j] == BAD
                        || midy[j] == BAD
                        || !crvChordCheck(x[i], y[i], x[i + 1], y[i + 1], midx[j], midy[j], crv.limit, crv.scerr)) {
                    segOk[i] = false;
                    if (i > 0) {
                        segOk[i - 1] = false;
                    }
                }
            }
        }
        // No isolated segment is drawn straight.
        if (!segOk[1]) {
            segOk[0] = false;
        }
        for (int i = 1; i < CRV_NSEG - 1; i++) {
            if (!segOk[i - 1] && !segOk[i + 1]) {
                segOk[i] = false;
            }
        }
        if (!segOk[CRV_NSEG - 2]) {
            segOk[CRV_NSEG - 1] = false;
        }

        // Draw.
        double delta = (d[CRV_NSEG] - d[0]) / (CRV_NSEG * CRV_NSEG);
        boolean subdivide = crv.nent < CRV_MXENT && (!shared.allBad || !skipbad) && nlong > nshort;
        if (bounds != null
                && bbox[0] != Double.MAX_VALUE
                && bbox[1] - bbox[0] > 0.9 * (bounds[1] - bounds[0])
                && bbox[3] - bbox[2] > 0.9 * (bounds[3] - bounds[2])) {
            subdivide = false;
        }
        double[] dd = new double[0];
        double[] xx = new double[0];
        double[] yy = new double[0];
        if (subdivide) {
            int nseg = 0;
            for (int i = 0; i < CRV_NSEG; i++) {
                if (!segOk[i]) {
                    nseg++;
                }
            }
            dd = new double[nseg * CRV_NPNT];
            int n = 0;
            for (int i = 0; i < CRV_NSEG; i++) {
                if (!segOk[i]) {
                    double d0 = d[i];
                    for (int j = 0; j <= CRV_NSEG; j++) {
                        dd[n++] = d0;
                        d0 += delta;
                    }
                }
            }
            if (dd.length > 0) {
                xx = new double[dd.length];
                yy = new double[dd.length];
                map.map(p, dd, xx, yy);
            }
        }
        int k = 0;
        for (int i = 0; i < CRV_NSEG; i++) {
            if (segOk[i]) {
                crvLine(p, crv, x[i], y[i], x[i + 1], y[i + 1]);
                double dl = Math.sqrt(dl2[i]);
                crv.ux0 = dx[i] / dl;
                crv.uy0 = dy[i] / dl;
            } else if (subdivide) {
                boolean skip = shared.allBad;
                crv(
                        p,
                        map,
                        crv,
                        shared,
                        Arrays.copyOfRange(dd, k, k + CRV_NPNT),
                        Arrays.copyOfRange(xx, k, k + CRV_NPNT),
                        Arrays.copyOfRange(yy, k, k + CRV_NPNT),
                        skip,
                        bbox);
                k += CRV_NPNT;
            } else {
                crv.ux0 = BAD;
                crv.uy0 = BAD;
            }
        }
        crv.nent--;
    }

    /**
     * C's {@code CrvLine}: draws the straight line from {@code (xa, ya)} to {@code (xb, yb)},
     * clipped to the plotting area, noting where each piece starts and stops.
     */
    private static void crvLine(Plot p, Crv crv, double xa, double ya, double xb, double yb) {
        double dx = xb - xa;
        double dy = yb - ya;
        if (dx == 0.0 && dy == 0.0) {
            return;
        }
        double alpha = p.draw.alpha;
        double beta = p.draw.beta;
        double xam;
        double yam;
        double xbm;
        double ybm;
        double dl;
        if (crv.clip
                && (xa < crv.xlo
                        || xa > crv.xhi
                        || xb < crv.xlo
                        || xb > crv.xhi
                        || ya < crv.ylo
                        || ya > crv.yhi
                        || yb < crv.ylo
                        || yb > crv.yhi)) {
            double a1;
            double a2;
            if (dx != 0.0) {
                a1 = (xb - crv.xlo) / dx;
                a2 = (xb - crv.xhi) / dx;
                if (a1 < a2) {
                    double t = a1;
                    a1 = a2;
                    a2 = t;
                }
            } else if ((xa > crv.xlo || MappingHelpers.astEquals(xa, crv.xlo, 1.0e8))
                    && (xa < crv.xhi || MappingHelpers.astEquals(xa, crv.xhi, 1.0e8))) {
                a1 = Double.MAX_VALUE;
                a2 = -Double.MAX_VALUE;
            } else {
                a1 = 0.0;
                a2 = 0.0;
            }
            double a3;
            double a4;
            if (dy != 0.0) {
                a3 = (yb - crv.ylo) / dy;
                a4 = (yb - crv.yhi) / dy;
                if (a3 < a4) {
                    double t = a3;
                    a3 = a4;
                    a4 = t;
                }
            } else if ((ya > crv.ylo || MappingHelpers.astEquals(ya, crv.ylo, 1.0e8))
                    && (ya < crv.yhi || MappingHelpers.astEquals(ya, crv.yhi, 1.0e8))) {
                a3 = Double.MAX_VALUE;
                a4 = -Double.MAX_VALUE;
            } else {
                a3 = 0.0;
                a4 = 0.0;
            }
            double aamin = dmin(1.0, dmax(0.0, dmax(a2, a4)));
            double aamax = dmax(0.0, dmin(1.0, dmin(a1, a3)));
            if (aamax > aamin) {
                xam = xb - aamax * dx;
                yam = yb - aamax * dy;
                xbm = xb - aamin * dx;
                ybm = yb - aamin * dy;
                dx *= alpha;
                dy *= beta;
                dl = Math.sqrt(dx * dx + dy * dy);
                dx /= dl;
                dy /= dl;
                dl *= dmax(0.0, aamax - aamin);
            } else {
                return;
            }
        } else {
            xam = xa;
            yam = ya;
            xbm = xb;
            ybm = yb;
            dx *= alpha;
            dy *= beta;
            dl = Math.sqrt(dx * dx + dy * dy);
            dx /= dl;
            dy /= dl;
        }
        if (crv.out) {
            crv.nbrk = 1;
            crv.brk.push((float) xam, (float) yam, (float) dx, (float) dy);
            crv.out = false;
            crv.len = (float) dl;
            if (crv.ink) {
                bpoly(p, (float) xam, (float) yam);
            }
        } else {
            crv.len += (float) dl;
            if (Math.abs(xam - crv.xl) > crv.tol || Math.abs(yam - crv.yl) > crv.tol) {
                crv.nbrk += 2;
                if (crv.nbrk > CRV_MXBRK) {
                    throw Ast.err(
                            AstException.AST__CVBRK,
                            crv.method + "(" + p.astClass() + "): Number of breaks in plotted curve exceeds "
                                    + CRV_MXBRK + ".");
                }
                crv.brk.push((float) crv.xl, (float) crv.yl, (float) -crv.vxl, (float) -crv.vyl);
                crv.brk.push((float) xam, (float) yam, (float) dx, (float) dy);
                if (crv.ink) {
                    bpoly(p, (float) xam, (float) yam);
                }
            }
        }
        if (crv.ink) {
            apoly(p, (float) xbm, (float) ybm);
        }
        crv.xl = xbm;
        crv.yl = ybm;
        crv.vxl = dx;
        crv.vyl = dy;
    }

    // ------------------------------------------------------------------
    // Tracing a curve
    // ------------------------------------------------------------------

    /**
     * The map over {@code CRV_NPNT} evenly spaced distances and {@code Crv}, which {@code
     * PolyCurve} makes for each segment of one polyline.
     */
    static void crvPass(Plot p, CurveMap map, Crv crv) {
        double[] d = new double[CRV_NPNT];
        for (int i = 0; i < CRV_NPNT; i++) {
            d[i] = (double) i / CRV_NSEG;
        }
        double[] x = new double[CRV_NPNT];
        double[] y = new double[CRV_NPNT];
        map.map(p, d, x, y);
        crv(p, map, crv, new CrvShared(), d, x, y, false, null);
    }

    /** {@code Crv} over {@code CRV_NPNT} points and {@code Opoly}. */
    static void traceCurve(Plot p, CurveMap map, Crv crv) {
        crvPass(p, map, crv);
        opoly(p);
    }

    /**
     * The part {@code AxPlot}, {@code LinePlot} and {@code DrawRegion} share: {@code Crv} over
     * {@code CRV_NPNT} points, {@code Opoly}, the final break and {@code PurgeCdata}.
     */
    static CurveData trace(Plot p, CurveMap map, Crv crv) {
        traceCurve(p, map, crv);
        return endCurve(p, crv);
    }

    /** The tail {@code AxPlot}, {@code LinePlot}, {@code CurvePlot}, {@code GenCurve} and {@code PolyCurve} share. */
    static CurveData endCurve(Plot p, Crv crv) {
        if (crv.out) {
            crv.nbrk = 0;
            crv.len = 0.0f;
            crv.brk.clearBreaks();
        } else {
            crv.nbrk++;
            if (crv.nbrk > CRV_MXBRK) {
                throw Ast.err(
                        AstException.AST__CVBRK,
                        crv.method + "(" + p.astClass() + "): Number of breaks in curve exceeds " + CRV_MXBRK + ".");
            }
            crv.brk.push((float) crv.xl, (float) crv.yl, (float) -crv.vxl, (float) -crv.vyl);
        }
        CurveData cdata = crv.brk;
        crv.brk = new CurveData();
        cdata.length = crv.len;
        cdata.out = crv.out;
        cdata.purge();
        return cdata;
    }

    /** The tolerance in graphics coordinates: Tol times the larger extent of the plotting area. */
    private static double absoluteTol(Plot p) {
        return p.tol() * dmax(p.xhi - p.xlo, p.yhi - p.ylo);
    }

    /** C's {@code IsASkyAxis}: whether an axis of the current Frame is a sky axis. */
    private static boolean isSkyAxis(Frame frame, int axis) {
        return frame.getAxis(axis).isSkyAxis();
    }

    /**
     * C's {@code AxPlot}: draws a curve along an axis of the current Frame, in the style of the
     * grid lines of the other axis.
     *
     * @param axis the axis to vary, numbered from 0
     * @param start the position the curve starts at
     * @param ink whether to draw the curve (it is only traced if not)
     */
    static CurveData axPlot(Plot p, int axis, double[] start, double length, boolean ink, String method) {
        int naxes = p.getNout();
        for (int i = 0; i < naxes; i++) {
            if (start[i] == BAD) {
                CurveData none = new CurveData();
                none.out = true;
                return none;
            }
        }
        if (length == BAD) {
            CurveData none = new CurveData();
            none.out = true;
            return none;
        }
        PlotElement gridid = axis == 0 ? PlotElement.GRID2 : PlotElement.GRID1;
        PlotGrfAttrs.grfAttrs(p, gridid, true, Grf.GRF__LINE);
        PlotGrfAttrs.gScales(p);
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        boolean norm = !isSkyAxis(frame, 1) && !isSkyAxis(frame, 2);
        CurveMap map = new AxisMap(Arrays.copyOf(start, naxes), length, axis, p.logTicks(axis + 1), norm);
        double tol = absoluteTol(p);
        Crv crv = new Crv(p, tol, tol, ink, method);
        CurveData cdata = trace(p, map, crv);
        PlotGrfAttrs.grfAttrs(p, gridid, false, Grf.GRF__LINE);
        return cdata;
    }

    /**
     * C's {@code DrawRegion}: draws the outline of the current Frame if it is a Region of a class
     * that can trace its boundary, each part of it that does not overlap the others in turn. One
     * tracer state serves every part, as C sets the {@code Crv} globals once before its loop.
     *
     * @return whether the outline was drawn
     */
    static boolean drawRegion(Plot p, String method) {
        Frame frm = p.getFrame(FrameSet.AST__CURRENT);
        if (!(frm instanceof Region) || ((Region) frm).regTrace(new double[0]) == null) {
            return false;
        }
        Region region = (Region) frm;
        Mapping map = p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT).removeRegions();
        // A tenth of the usual tolerance, since a Region's edges, a Polygon's especially, can be
        // crinkly.
        double tol = 0.1 * p.tol() * dmax(p.xhi - p.xlo, p.yhi - p.ylo);
        PlotGrfAttrs.gScales(p);
        Crv crv = new Crv(p, tol, 2 * tol, true, method);
        for (Region part : region.regSplit()) {
            traceCurve(p, new RegionMap(part, map), crv);
        }
        return true;
    }

    /** C's {@code LinePlot}: draws a straight line in graphics coordinates, as the border does. */
    static CurveData linePlot(Plot p, double xa, double ya, double xb, double yb, boolean ink, String method) {
        if (xa == BAD || ya == BAD || xb == BAD || yb == BAD) {
            return new CurveData();
        }
        double tol = absoluteTol(p);
        PlotGrfAttrs.gScales(p);
        Crv crv = new Crv(p, tol, tol, ink, method);
        return trace(p, new LineMap(xa, ya, xb - xa, yb - ya), crv);
    }

    /** Refuses a Plot whose base Frame is not two-dimensional, as C's drawing methods do. */
    static void checkBase2D(Plot p, String method) {
        int naxes = p.getNin();
        if (naxes != 2) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    method + "(" + p.astClass() + "): Number of axes (" + naxes
                            + ") in the base Frame of the supplied " + p.astClass()
                            + " is invalid - this number should be 2.");
        }
    }

    /** C's {@code GridLine}: draws a curve along an axis of the current Frame. */
    static void gridLine(Plot p, int axis, double[] start, double length) {
        checkBase2D(p, "astGridLine");
        PlotGrfAttrs.resetBoxp(p);
        int nout = p.getNout();
        if (axis < 1 || axis > nout) {
            throw Ast.err(
                    AstException.AST__AXIIN,
                    "astGridLine(" + p.astClass() + "): Axis index (" + axis
                            + ") invalid - it should be in the range 1 to " + nout + ".");
        }
        if (start.length < nout) {
            throw Ast.err(
                    AstException.AST__NCPIN,
                    "astGridLine(" + p.astClass() + "): " + start.length
                            + " values given for the start of the curve, but the current Frame has " + nout
                            + " axes.");
        }
        PlotGrfAttrs.resetGrf(p);
        p.draw.curveData = axPlot(p, axis - 1, start, length, true, "astGridLine");
        fpoly(p);
    }

    /** The tracer state for a curve drawn by {@code Curve}, {@code GenCurve} or {@code PolyCurve}. */
    private static Crv curveCrv(Plot p, boolean ink, String method) {
        double tol = absoluteTol(p);
        return new Crv(p, tol, tol, ink, method);
    }

    /**
     * C's {@code CurvePlot}: traces, and draws if {@code ink}, the geodesic from {@code start} to
     * {@code finish} in the current Frame.
     *
     * @return where the curve breaks, or null if either position has a bad value and nothing was
     *     done
     */
    private static CurveData curvePlot(Plot p, double[] start, double[] finish, boolean ink, String method) {
        int naxes = p.getNout();
        for (int i = 0; i < naxes; i++) {
            if (start[i] == BAD || finish[i] == BAD) {
                return null;
            }
        }
        PlotGrfAttrs.grfAttrs(p, PlotElement.CURVES, true, Grf.GRF__LINE);
        PlotGrfAttrs.gScales(p);
        double[] origin = Arrays.copyOf(start, naxes);
        double[] end = Arrays.copyOf(finish, naxes);
        double scale = p.getFrame(FrameSet.AST__CURRENT).distance(origin, end);
        CurveMap map = new GeodesicMap(origin, end, scale, p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT));
        Crv crv = curveCrv(p, ink, method);
        CurveData cdata = trace(p, map, crv);
        PlotGrfAttrs.grfAttrs(p, PlotElement.CURVES, false, Grf.GRF__LINE);
        return cdata;
    }

    /** C's {@code Curve}: draws the geodesic from {@code start} to {@code finish}. */
    static void curve(Plot p, double[] start, double[] finish) {
        String method = "astCurve";
        checkBase2D(p, method);
        PlotGrfAttrs.resetBoxp(p);
        PlotGrfAttrs.resetGrf(p);
        int nout = p.getNout();
        checkLength(p, method, start, "start", nout);
        checkLength(p, method, finish, "finish", nout);
        CurveData cdata = curvePlot(p, start, finish, true, method);
        if (cdata != null) {
            p.draw.curveData = cdata;
        }
        fpoly(p);
    }

    private static void checkLength(Plot p, String method, double[] pos, String name, int nout) {
        if (pos.length < nout) {
            throw Ast.err(
                    AstException.AST__NCPIN,
                    method + "(" + p.astClass() + "): " + pos.length + " values given for the " + name
                            + " of the curve, but the current Frame has " + nout + " axes.");
        }
    }

    /**
     * C's {@code PolyCurve}: draws the geodesic between each of {@code npoint} positions and the
     * next, joined into one line.
     *
     * @param in the positions, {@code in[ncoord][npoint]}
     */
    static void polyCurve(Plot p, int npoint, int ncoord, double[][] in) {
        String method = "astPolyCurve";
        checkBase2D(p, method);
        PlotGrfAttrs.resetBoxp(p);
        int naxes = p.getNout();
        if (naxes != ncoord) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    method + "(" + p.astClass() + "): Number of axes (" + naxes
                            + ") in the current Frame of the supplied " + p.astClass()
                            + " is invalid - this number should be " + ncoord + " (possible programming error).");
        }
        PlotGrfAttrs.resetGrf(p);
        Mapping toGraphics = p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        PlotGrfAttrs.gScales(p);
        Crv crv = curveCrv(p, true, method);
        PlotGrfAttrs.grfAttrs(p, PlotElement.CURVES, true, Grf.GRF__LINE);
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        for (int i = 1; i < npoint; i++) {
            double[] start = new double[ncoord];
            double[] finish = new double[ncoord];
            boolean bad = false;
            for (int j = 0; j < ncoord; j++) {
                start[j] = in[j][i - 1];
                finish[j] = in[j][i];
                bad |= start[j] == BAD || finish[j] == BAD;
            }
            if (bad) {
                continue;
            }
            CurveMap map = new GeodesicMap(start, finish, frame.distance(start, finish), toGraphics);
            crv.startSegment();
            crvPass(p, map, crv);
            p.draw.curveData = endCurve(p, crv);
        }
        opoly(p);
        fpoly(p);
        PlotGrfAttrs.grfAttrs(p, PlotElement.CURVES, false, Grf.GRF__LINE);
    }

    /** C's {@code GenCurve}: draws the curve a Mapping from distance to position describes. */
    static void genCurve(Plot p, Mapping umap) {
        String method = "astGenCurve";
        checkBase2D(p, method);
        PlotGrfAttrs.resetBoxp(p);
        PlotGrfAttrs.resetGrf(p);
        PlotGrfAttrs.grfAttrs(p, PlotElement.CURVES, true, Grf.GRF__LINE);
        PlotGrfAttrs.gScales(p);
        CurveMap map = new UserMap(umap, p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT));
        Crv crv = curveCrv(p, true, method);
        p.draw.curveData = trace(p, map, crv);
        fpoly(p);
        PlotGrfAttrs.grfAttrs(p, PlotElement.CURVES, false, Grf.GRF__LINE);
    }

    /**
     * C's {@code Mark}: draws a marker at each of {@code nmark} positions that has a graphics
     * position, and is inside the plotting area if the Plot clips markers.
     *
     * @param in the positions, {@code in[ncoord][nmark]}
     */
    static void mark(Plot p, int nmark, double[][] in, int type) {
        String method = "astMark";
        checkBase2D(p, method);
        PlotGrfAttrs.resetBoxp(p);
        PlotGrfAttrs.resetGrf(p);
        PlotGrfAttrs.grfAttrs(p, PlotElement.MARKERS, true, Grf.GRF__MARK);
        Mapping toGraphics = p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        double[][] graph = p.trans(null, toGraphics, in, nmark, false, false);
        boolean clip = (p.clip() & 2) != 0;
        float[] x = new float[nmark];
        float[] y = new float[nmark];
        int nn = 0;
        for (int i = 0; i < nmark; i++) {
            double xx = graph[0][i];
            double yy = graph[1][i];
            if (xx != BAD && yy != BAD && (!clip || (xx >= p.xlo && xx <= p.xhi && yy >= p.ylo && yy <= p.yhi))) {
                x[nn] = (float) xx;
                y[nn] = (float) yy;
                nn++;
            }
        }
        PlotGrfAttrs.gMark(p, Arrays.copyOf(x, nn), Arrays.copyOf(y, nn), type);
        PlotGrfAttrs.grfAttrs(p, PlotElement.MARKERS, false, Grf.GRF__MARK);
    }
}
