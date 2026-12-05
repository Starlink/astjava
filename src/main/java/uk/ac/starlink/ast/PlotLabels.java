package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotCurves.CurveData;
import uk.ac.starlink.ast.PlotText.TextBounds;
import uk.ac.starlink.ast.PlotTicks.TickInfo;

/**
 * A grid's numerical labels, its axis labels and its title.
 *
 * <p>Ported from C {@code plot.c} ({@code Labels}, {@code GVec}, {@code PlotLabels}, {@code
 * Overlap}, {@code SplitValue}, {@code FindDPTZ}, {@code BoxCheck}, {@code Inside}, {@code
 * Cross}, {@code Compare_LL} and {@code TextLabels}) with Rust {@code plot/labels.rs}. Where C
 * sorts labels with {@code qsort}, whose order for labels at the same index depends on the
 * platform, the port sorts stably, as Rust does.
 */
final class PlotLabels {

    private static final double BAD = AstObject.AST__BAD;

    private static final PlotElement[] NUMLAB_ID = {PlotElement.NUMLAB1, PlotElement.NUMLAB2};
    private static final PlotElement[] TEXTLAB_ID = {PlotElement.TEXTLAB1, PlotElement.TEXTLAB2};

    private PlotLabels() {}

    /** C's {@code LabelList}: one numerical label being placed. */
    static final class Label {
        double index;
        String text;
        double x;
        double y;
        char[] just;
        double upx;
        double upy;
        double val;
        int priority;
        int savedPrio;
        /** The offset in {@code text} of its abbreviated form. */
        int atext;

        Label(double index, double x, double y, String text, char[] just, double upx, double upy, double val) {
            this.index = index;
            this.x = x;
            this.y = y;
            this.text = text;
            this.just = just;
            this.upx = upx;
            this.upy = upy;
            this.val = val;
        }

        String abbreviated() {
            return text.substring(atext);
        }
    }

    // ------------------------------------------------------------------
    // Geometry of label boxes
    // ------------------------------------------------------------------

    /** C's {@code Inside}: whether the point is inside the convex polygon of the {@code n} corners. */
    private static boolean inside(int n, float[] cx, float[] cy, float x, float y) {
        boolean sgn = side(cx, cy, 0, 1, x, y);
        for (int i = 1; i < n; i++) {
            int j = i + 1 >= n ? i + 1 - n : i + 1;
            if (side(cx, cy, i, j, x, y) != sgn) {
                return false;
            }
        }
        return true;
    }

    private static boolean side(float[] cx, float[] cy, int i, int j, float x, float y) {
        return (cx[j] - cx[i]) * (y - cy[i]) > (x - cx[i]) * (cy[j] - cy[i]);
    }

    /** C's {@code Cross}: whether the segment AB crosses the segment CD. */
    private static boolean cross(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy) {
        float m1 = dx - cx;
        float m2 = dy - cy;
        float denom = (bx - ax) * m2 - (by - ay) * m1;
        float num = (ay - cy) * m1 - (ax - cx) * m2;
        if (denom == 0.0f) {
            return false;
        }
        float t1 = num / denom;
        if (!(t1 >= 0.0f && t1 <= 1.0f)) {
            return false;
        }
        m1 = bx - ax;
        m2 = by - ay;
        denom = (dx - cx) * m2 - (dy - cy) * m1;
        num = (cy - ay) * m1 - (cx - ax) * m2;
        if (denom == 0.0f) {
            return false;
        }
        float t2 = num / denom;
        return t2 >= 0.0f && t2 <= 1.0f;
    }

    private static void swap(float[] p, int i, int j) {
        float t = p[i];
        p[i] = p[j];
        p[j] = t;
    }

    private static void order(float[] p) {
        if (cross(p[0], p[4], p[1], p[5], p[2], p[6], p[3], p[7])) {
            swap(p, 2, 1);
            swap(p, 6, 5);
        } else if (cross(p[1], p[5], p[2], p[6], p[3], p[7], p[0], p[4])) {
            swap(p, 2, 3);
            swap(p, 6, 7);
        }
    }

    /**
     * C's {@code BoxCheck}: whether two boxes, each four x then four y corner coordinates, overlap.
     * Each box is put into order round its edge first, as C does, in place.
     */
    private static boolean boxCheck(float[] b, float[] c) {
        float[] bx = Arrays.copyOfRange(b, 0, 4);
        float[] by = Arrays.copyOfRange(b, 4, 8);
        float[] cx = Arrays.copyOfRange(c, 0, 4);
        float[] cy = Arrays.copyOfRange(c, 4, 8);
        for (int j = 0; j < 4; j++) {
            if (inside(4, cx, cy, bx[j], by[j])) {
                return true;
            }
        }
        for (int j = 0; j < 4; j++) {
            if (inside(4, bx, by, cx[j], cy[j])) {
                return true;
            }
        }
        order(b);
        order(c);
        for (int j = 0; j < 4; j++) {
            int jp = (j + 1) % 4;
            for (int i = 0; i < 4; i++) {
                int ip = (i + 1) % 4;
                if (cross(b[j], b[j + 4], b[jp], b[jp + 4], c[i], c[i + 4], c[ip], c[ip + 4])) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0b || c == 0x0c || c == '\r';
    }

    // ------------------------------------------------------------------
    // Splitting a label
    // ------------------------------------------------------------------

    /**
     * C's {@code SplitValue}: a label as it is to be drawn, split into two lines about its middle
     * space when it is long, or when an earlier label was split, unless it holds escape sequences
     * or they are not interpreted.
     *
     * @param split in the first element whether an earlier label was split; set when this one is
     */
    private static String splitValue(Plot p, String value, int axis, boolean[] split) {
        if (!p.escape() || Escapes.hasEscapes(value)) {
            return value;
        }
        int l = value.length();
        long idmin = 2L * l;
        int imin = -1;
        for (int i = 0; i < l; i++) {
            if (isSpace(value.charAt(i))) {
                long id = Math.abs((long) i - l / 2);
                if (id < idmin) {
                    idmin = id;
                    imin = i;
                }
            }
        }
        if (!(split[0] || (l > 9 && imin >= 0))) {
            return value;
        }
        split[0] = true;
        StringBuilder d = new StringBuilder();
        if (imin < 0) {
            if (axis == 0) {
                for (int i = 0; i < l; i++) {
                    d.append(' ');
                }
                d.append("%v170+");
            }
            d.append(value);
        } else {
            long bs = -1;
            long be = -1;
            for (int i = 0; i < imin; i++) {
                if (!isSpace(value.charAt(i))) {
                    bs = bs < 0 ? i : bs;
                    be = i;
                }
            }
            long as = -1;
            long ae = -1;
            for (int i = imin + 1; i < l; i++) {
                if (!isSpace(value.charAt(i))) {
                    as = as < 0 ? i : as;
                    ae = i;
                }
            }
            long nbef = be - bs + 1;
            long naft = ae - as + 1;
            long nlong = nbef > naft ? nbef : naft;
            long nshort = nbef > naft ? naft : nbef;
            float rsp = (float) (0.5 * (nlong - nshort + 1));
            if (nbef < naft) {
                for (int i = 0; i < (int) rsp; i++) {
                    d.append(' ');
                }
            }
            if (bs >= 0) {
                d.append(value, (int) bs, (int) be + 1);
            }
            d.append("%v100+%<").append((int) (60.0 * (nlong - rsp))).append('+');
            if (as >= 0) {
                d.append(value, (int) as, (int) ae + 1);
            }
        }
        return d.toString();
    }

    private static String drawnLabel(Plot p, Label label, int from, int axis, boolean[] split) {
        return splitValue(p, label.text.substring(from), axis, split);
    }

    /**
     * C's {@code FindDPTZ}: the number of decimal places in the last field of a label, the number
     * of trailing zeros across its fields, and whether it has a non-zero digit, as {@code
     * {ndp, ntz, nonzero}}. C searches for the decimal point past the end of the last field, and
     * tests it with {@code ff - dot}, which is never positive; the port does the same.
     */
    private static int[] findDptz(Plot p, int axis, String fmt, String text) {
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        FieldSplit split = frame.fields(axis + 1, fmt, text, 10);
        int nf = split.count();
        int ndp = 0;
        int ntz = 0;
        boolean result = false;
        if (nf == 0) {
            return new int[] {ndp, ntz, 0};
        }
        int ff = split.start(nf - 1);
        long fnc = split.length(nf - 1);
        int dot = text.indexOf('.', ff);
        if (dot >= 0 && (long) ff - dot >= fnc) {
            dot = -1;
        }
        if (dot >= 0) {
            int q = dot + 1;
            while (q < text.length() && text.charAt(q) >= '0' && text.charAt(q) <= '9') {
                q++;
            }
            ndp = q - (dot + 1);
            int mxnd = (int) (fnc - (dot - ff) - 1);
            if (ndp > mxnd) {
                ndp = mxnd;
            }
        }
        for (int fi = nf - 1; fi >= 0; fi--) {
            int fs = split.start(fi);
            int flen = split.length(fi);
            int l = 0;
            while (fs + l < text.length() && "-+0123456789.".indexOf(text.charAt(fs + l)) >= 0) {
                l++;
            }
            if (l > flen) {
                l = flen;
            }
            boolean stopped = false;
            for (int j = l - 1; j >= 0; j--) {
                char c = text.charAt(fs + j);
                if (c == '0') {
                    ntz++;
                } else if (c >= '0' && c <= '9') {
                    result = true;
                    stopped = true;
                    break;
                }
            }
            if (stopped) {
                break;
            }
        }
        return new int[] {ndp, ntz, result ? 1 : 0};
    }

    /**
     * C's {@code Overlap} in mode -1: whether a label would overlap a label already in {@code
     * boxes}, adding its box to them (and to the grid's bounding box) if not. Text that has no
     * box (empty, at a bad position or with a zero up vector) does not overlap anything and adds
     * none: C reads the box of such text uninitialised, and in practice leaves the text out.
     */
    private static boolean overlap(
            Plot p,
            boolean esc,
            String text,
            float x,
            float y,
            char[] just,
            float upx,
            float upy,
            List<float[]> boxes) {
        TextBounds b = PlotText.renderTextOpt(p, false, esc, text, x, y, just, upx, upy);
        if (b == null) {
            return false;
        }
        float[] box = {
            b.xbn[0], b.xbn[1], b.xbn[2], b.xbn[3], b.ybn[0], b.ybn[1], b.ybn[2], b.ybn[3],
        };
        for (float[] old : boxes) {
            if (boxCheck(box, old)) {
                return true;
            }
        }
        // C stores the box as BoxCheck left it, its corners possibly put in order round its edge.
        boxes.add(box);
        PlotDrawState d = p.draw;
        for (int i = 0; i < 4; i++) {
            d.boxLbnd[0] = PlotGrfAttrs.fmin(b.xbn[i], d.boxLbnd[0]);
            d.boxUbnd[0] = PlotGrfAttrs.fmax(b.xbn[i], d.boxUbnd[0]);
            d.boxLbnd[1] = PlotGrfAttrs.fmin(b.ybn[i], d.boxLbnd[1]);
            d.boxUbnd[1] = PlotGrfAttrs.fmax(b.ybn[i], d.boxUbnd[1]);
        }
        return false;
    }

    private static void truncate(List<float[]> boxes, int n) {
        while (boxes.size() > n) {
            boxes.remove(boxes.size() - 1);
        }
    }

    // ------------------------------------------------------------------
    // PlotLabels
    // ------------------------------------------------------------------

    /**
     * C's {@code PlotLabels}: draws the numerical labels of the 0-based {@code axis}, abbreviated
     * and thinned so that none overlap.
     */
    static void plotLabels(Plot p, boolean esc, int axis, List<Label> labels, String fmt, List<float[]> boxes) {
        if (labels.isEmpty() || p.axisValue(AxisAttr.NUMLAB, axis + 1) == 0) {
            return;
        }
        int nlab = labels.size();
        int nbox = boxes.size();
        List<Label> list = new ArrayList<>(labels);
        // Stable, as Rust's sort; C's qsort breaks ties differently on different platforms.
        list.sort((a, b) -> a.index < b.index ? -1 : a.index > b.index ? 1 : 0);
        double tolx = (float) (0.02 * Math.abs(p.xhi - p.xlo));
        double toly = (float) (0.02 * Math.abs(p.yhi - p.ylo));
        for (int i = 1; i < nlab; i++) {
            for (int j = 0; j < i; j++) {
                if (list.get(i).text.equals(list.get(j).text)
                        && Math.abs(list.get(i).x - list.get(j).x) < tolx
                        && Math.abs(list.get(i).y - list.get(j).y) < toly) {
                    list.get(i).priority = -1;
                    list.get(i).savedPrio = -1;
                    break;
                }
            }
        }
        int mxdp = 0;
        for (Label l : list) {
            int dp = findDptz(p, axis, fmt, l.text)[0];
            if (dp > mxdp) {
                mxdp = dp;
            }
        }
        boolean[] split = {false};
        long lab0 = nlab / 2;
        int nzmax = -1;
        int root = -1;
        long rootoff = 0;
        boolean rootFound = false;
        for (int i = 0; i < nlab; i++) {
            Label li = list.get(i);
            if (li.priority > -1) {
                int[] d = findDptz(p, axis, fmt, li.text);
                boolean found = d[2] != 0;
                int nz = d[1] + mxdp - d[0];
                li.priority = nz;
                li.savedPrio = nz;
                if (nz > nzmax) {
                    nzmax = nz;
                }
                boolean better = root < 0
                        || nz > list.get(root).priority
                        || (nz == list.get(root).priority && Math.abs(i - lab0) < rootoff);
                better = better || !found;
                if (better && !rootFound) {
                    boolean ok = axis == 0
                            || !overlap(
                                    p,
                                    esc,
                                    drawnLabel(p, li, 0, axis, split),
                                    (float) li.x,
                                    (float) li.y,
                                    li.just,
                                    (float) li.upx,
                                    (float) li.upy,
                                    boxes);
                    if (ok) {
                        root = i;
                        rootoff = Math.abs(i - lab0);
                        if (!found) {
                            rootFound = true;
                        }
                    }
                    truncate(boxes, nbox);
                }
            }
            li.atext = 0;
        }
        // When every label overlaps one on an earlier axis, C takes the first label of non-negative
        // priority working out from the middle, and if none is found keeps the last it looked at; it
        // reports an error only when it looked at none (two labels or fewer).
        if (root < 0) {
            int r = -1;
            for (int off = 0; off < (nlab - 1) / 2; off++) {
                int a = nlab / 2 + off;
                r = a;
                if (list.get(a).priority >= 0) {
                    break;
                }
                int b = nlab / 2 - off;
                r = b;
                if (list.get(b).priority >= 0) {
                    break;
                }
            }
            if (r < 0) {
                throw Ast.err(
                        AstException.AST__PLFMT,
                        "astGrid(" + p.astClass() + "): Cannot produce labels for axis " + (axis + 1) + ".");
            }
            root = r;
        }
        list.get(root).priority = nzmax + 1;
        list.get(root).savedPrio = nzmax + 1;
        boolean abb = p.axisValue(AxisAttr.ABBREV, axis + 1) != 0;
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        int jgap = 1;
        int olap = 1;
        boolean odd = false;
        while (olap > 0 && !odd) {
            int prio = nzmax + 1;
            while (prio > 0) {
                prio--;
                for (int i = 0; i < nlab; i++) {
                    if (list.get(i).priority != prio) {
                        continue;
                    }
                    int llhi = -1;
                    for (int j = i + 1; j < nlab && llhi < 0; j++) {
                        if (list.get(j).priority > prio) {
                            llhi = j;
                        }
                    }
                    for (int j = i + 1; j < nlab && llhi < 0; j++) {
                        if (list.get(j).priority == prio) {
                            llhi = j;
                        }
                    }
                    int lllo = -1;
                    for (int j = i - 1; j >= 0 && lllo < 0; j--) {
                        if (list.get(j).priority > prio) {
                            lllo = j;
                        }
                    }
                    for (int j = i - 1; j >= 0 && lllo < 0; j--) {
                        if (list.get(j).priority == prio) {
                            lllo = j;
                        }
                    }
                    String text = list.get(i).text;
                    int at;
                    if (!abb) {
                        at = 0;
                    } else if (lllo < 0 && llhi >= 0) {
                        at = frame.abbrev(axis + 1, fmt, list.get(llhi).text, text);
                    } else if (lllo >= 0 && llhi < 0) {
                        at = frame.abbrev(axis + 1, fmt, list.get(lllo).text, text);
                    } else if (lllo < 0) {
                        at = frame.abbrev(axis + 1, fmt, null, text);
                    } else {
                        int tlo = frame.abbrev(axis + 1, fmt, list.get(lllo).text, text);
                        int thi = frame.abbrev(axis + 1, fmt, list.get(llhi).text, text);
                        int lolen = text.length() - tlo;
                        int hilen = text.length() - thi;
                        at = lolen > 0 && lolen < hilen ? tlo : thi;
                    }
                    if (at >= text.length()) {
                        at = frame.abbrev(axis + 1, fmt, null, text);
                    }
                    list.get(i).atext = at;
                }
            }
            int nleft = 1;
            Label r = list.get(root);
            olap = overlap(
                            p,
                            esc,
                            drawnLabel(p, r, r.atext, axis, split),
                            (float) r.x,
                            (float) r.y,
                            r.just,
                            (float) r.upx,
                            (float) r.upy,
                            boxes)
                    ? 1
                    : 0;
            for (int dir = 1; dir >= -1; dir -= 2) {
                String latext = list.get(root).abbreviated();
                int i = root + dir;
                while (i >= 0 && i < nlab) {
                    Label l = list.get(i);
                    if (l.priority >= 0) {
                        if (!l.abbreviated().equals(latext)) {
                            if (overlap(
                                    p,
                                    esc,
                                    drawnLabel(p, l, l.atext, axis, split),
                                    (float) l.x,
                                    (float) l.y,
                                    l.just,
                                    (float) l.upx,
                                    (float) l.upy,
                                    boxes)) {
                                olap++;
                            } else {
                                nleft++;
                            }
                        }
                        latext = l.abbreviated();
                    }
                    i += dir;
                }
            }
            if (axis == 1 && olap == 1) {
                olap = 0;
            }
            if (olap > 0 && (jgap == 3 || nleft < 3 || p.logPlot(axis + 1))) {
                jgap = 0;
                odd = true;
            } else {
                odd = false;
            }
            if (olap > 0) {
                jgap++;
                int nexti = root + jgap;
                for (int i = root + 1; i < nlab; i++) {
                    Label l = list.get(i);
                    if (i == nexti) {
                        nexti += jgap;
                        l.priority = l.savedPrio;
                    } else {
                        l.priority = -1;
                    }
                }
                nexti = root - jgap;
                for (int i = root - 1; i >= 0; i--) {
                    Label l = list.get(i);
                    if (i == nexti) {
                        nexti -= jgap;
                        l.priority = l.savedPrio;
                    } else {
                        l.priority = -1;
                    }
                }
                // C resets all but the last label's abbreviation.
                for (int i = 0; i < nlab - 1; i++) {
                    list.get(i).atext = 0;
                }
            }
            truncate(boxes, nbox);
        }
        for (int i = 0; i < nlab; i++) {
            Label l = list.get(i);
            if (l.priority < 0) {
                continue;
            }
            String t = drawnLabel(p, l, l.atext, axis, split);
            float x = (float) l.x;
            float y = (float) l.y;
            if (!overlap(p, esc, t, x, y, l.just, (float) l.upx, (float) l.upy, boxes)) {
                String t2 = drawnLabel(p, l, l.atext, axis, split);
                PlotText.renderTextOpt(p, true, esc, t2, x, y, l.just, (float) l.upx, (float) l.upy);
            }
        }
    }

    // ------------------------------------------------------------------
    // Labels
    // ------------------------------------------------------------------

    /**
     * C's {@code GVec}: the graphics position of a physical position and the unit tangent in
     * graphics coordinates to the 0-based {@code axis} there, found from points {@code delta}
     * either side. {@code g} receives the position; the tangent {@code d} is updated only when one
     * can be found.
     */
    private static void gvec(Plot p, double[] phy, int axis, double delta, double[] g, double[] d) {
        double[][] p1 = new double[2][3];
        for (int i = 0; i < 2; i++) {
            Arrays.fill(p1[i], phy[i]);
        }
        if (phy[axis] != BAD) {
            p1[axis][0] = phy[axis] - delta;
            p1[axis][2] = phy[axis] + delta;
        }
        double[][] p2 = p.trans(null, null, p1, 3, false, false);
        double[] x = p2[0];
        double[] y = p2[1];
        g[0] = x[1];
        g[1] = y[1];
        double gx = g[0];
        double gy = g[1];
        if (gx == BAD || gy == BAD) {
            return;
        }
        double dx1 = 0.0;
        double dy1 = 0.0;
        double dd1 = BAD;
        if (x[2] != BAD && y[2] != BAD) {
            dx1 = x[2] - gx;
            dy1 = y[2] - gy;
            dd1 = dx1 * dx1 + dy1 * dy1;
            if (dd1 > 0.0) {
                dd1 = Math.sqrt(dd1);
                dx1 /= dd1;
                dy1 /= dd1;
            } else {
                dd1 = BAD;
            }
        }
        double dx2 = 0.0;
        double dy2 = 0.0;
        double dd2 = BAD;
        if (x[0] != BAD && y[0] != BAD) {
            dx2 = gx - x[0];
            dy2 = gy - y[0];
            dd2 = dx2 * dx2 + dy2 * dy2;
            if (dd2 > 0.0) {
                dd2 = Math.sqrt(dd2);
                dx2 /= dd2;
                dy2 /= dd2;
            } else {
                dd2 = BAD;
            }
        }
        if (dd1 == BAD && dd2 == BAD) {
            return;
        }
        boolean first;
        if (dd1 == BAD) {
            first = false;
        } else if (dd2 == BAD || dd2 > 100.0 * dd1) {
            first = true;
        } else if (dd1 > 100.0 * dd2) {
            first = false;
        } else if (d[0] != BAD) {
            // C tests *dx twice where it means *dx and *dy.
            first = (dx1 * d[0] + dy1 * d[1]) / dd1 > (dx2 * d[0] + dy2 * d[1]) / dd2;
        } else {
            first = dd1 < dd2;
        }
        if (first) {
            d[0] = dx1;
            d[1] = dy1;
        } else {
            d[0] = dx2;
            d[1] = dy2;
        }
    }

    /**
     * C's {@code Labels}: draws the numerical labels, round the edges, or along the curves at {@code
     * labelat}.
     */
    static void labels(Plot p, TickInfo[] grid, List<List<CurveData>> cdata, double[] gap, double[] labelat) {
        boolean esc = p.escape();
        if (labelat[0] == BAD || labelat[1] == BAD) {
            PlotGrid.edgeLabels(p, true, grid, cdata, true);
            return;
        }
        float[] ab = PlotGrfAttrs.gScales(p);
        double alpha = ab[0];
        double beta = ab[1];
        double a = Math.abs(alpha * (p.xhi - p.xlo));
        double b = Math.abs(beta * (p.yhi - p.ylo));
        double mindim = a < b ? a : b;
        double sin45 = 1.0 / Math.sqrt(2.0);
        List<float[]> boxes = new ArrayList<>();
        for (int axis = 0; axis < 2; axis++) {
            int a1 = axis + 1;
            boolean logticks = p.logTicks(a1);
            PlotGrfAttrs.grfAttrs(p, NUMLAB_ID[axis], true, Grf.GRF__TEXT);
            TickInfo info = grid[axis];
            List<Label> labellist = new ArrayList<>();
            boolean upfree = p.axisValue(AxisAttr.LABELUP, a1) == 0;
            double[] d = {BAD, BAD};
            double txtgap = p.axisValue(AxisAttr.NUMLABGAP, a1) * mindim;
            List<Double> used = new ArrayList<>();
            long nmajor = info.nmajor();
            long t0 = nmajor / 2;
            long tick = t0 - 1;
            int tinc = 1;
            while (true) {
                tick += tinc;
                if (tick < 0) {
                    break;
                }
                if (tick == nmajor) {
                    tick = t0 - 1;
                    tinc = -1;
                    // C re-tests the loop condition only on the next pass.
                    if (tick < 0) {
                        break;
                    }
                }
                int t = (int) tick;
                double[] val = new double[2];
                val[axis] = info.ticks[t];
                val[1 - axis] = labelat[axis];
                double diff = logticks ? info.ticks[t] * (gap[axis] - 1.0) : gap[axis];
                boolean seen = false;
                for (double u : used) {
                    if (Math.abs(val[axis] - u) < 1.0e-3 * diff) {
                        seen = true;
                        break;
                    }
                }
                if (seen) {
                    continue;
                }
                used.add(val[axis]);
                double[] g = {BAD, BAD};
                gvec(p, val, axis, 0.01 * diff, g, d);
                double gx = g[0];
                double gy = g[1];
                double dx = d[0];
                double dy = d[1];
                if (dx == BAD || dy == BAD || gx == BAD || gy == BAD) {
                    continue;
                }
                dx *= alpha;
                dy *= beta;
                double rx = -dy;
                double ry = dx;
                double rlen = Math.sqrt(rx * rx + ry * ry);
                double offx = rx * txtgap / rlen;
                double offy = ry * txtgap / rlen;
                gx += offx / alpha;
                gy += offy / beta;
                char[] just;
                double upx;
                double upy;
                if (upfree) {
                    if (dx < -0.01 * Math.abs(alpha)) {
                        upx = -rx;
                        upy = -ry;
                        just = txtgap < 0.0 ? new char[] {'B', 'C'} : new char[] {'T', 'C'};
                    } else {
                        upx = rx;
                        upy = ry;
                        just = txtgap < 0.0 ? new char[] {'T', 'C'} : new char[] {'B', 'C'};
                    }
                    if (txtgap == 0.0) {
                        just = new char[] {'C', 'C'};
                    }
                } else {
                    upx = 0.0;
                    upy = 1.0;
                    double lim = Math.abs(txtgap) * sin45;
                    just = new char[] {
                        offy > lim ? 'B' : offy < -lim ? 'T' : 'C', offx < -lim ? 'R' : offx > lim ? 'L' : 'C'
                    };
                    if (txtgap == 0.0) {
                        just = new char[] {'C', 'C'};
                    }
                }
                pushLabel(p, labellist, info, t, gx, gy, just, upx, upy, val[axis]);
            }
            if (!labellist.isEmpty()) {
                String fmt = info.fmt != null
                        ? info.fmt
                        : p.getFrame(FrameSet.AST__CURRENT).rawFormat(a1);
                plotLabels(p, esc, axis, labellist, fmt, boxes);
            }
            PlotGrfAttrs.grfAttrs(p, NUMLAB_ID[axis], false, Grf.GRF__TEXT);
        }
    }

    /** Adds an interior label to the list if its position is in the plotting area. */
    private static void pushLabel(
            Plot p,
            List<Label> list,
            TickInfo info,
            int tick,
            double gx,
            double gy,
            char[] just,
            double upx,
            double upy,
            double val) {
        if (tick >= info.labels.length) {
            return;
        }
        if (gx >= p.xlo && gx <= p.xhi && gy >= p.ylo && gy <= p.yhi) {
            list.add(new Label(tick, gx, gy, info.labels[tick], just, (float) upx, (float) upy, val));
        }
    }

    /** C's {@code TextLabels}: draws the axes' descriptive labels and the title. */
    static void textLabels(Plot p, boolean edgeticks, boolean[] dounits) {
        double xrange = p.xhi - p.xlo;
        double yrange = p.yhi - p.ylo;
        double mindim = xrange < yrange ? xrange : yrange;
        float[] bnd = bounds(p, xrange, yrange);
        boolean esc = p.escape();
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        for (int axis = 0; axis < 2; axis++) {
            int a1 = axis + 1;
            PlotGrfAttrs.grfAttrs(p, TEXTLAB_ID[axis], true, Grf.GRF__TEXT);
            boolean draw = p.testAxisValue(AxisAttr.TEXTLAB, a1) ? p.axisValue(AxisAttr.TEXTLAB, a1) != 0 : edgeticks;
            if (draw) {
                String label = frame.rawLabel(a1);
                StringBuilder text = new StringBuilder(label.substring(0, PlotText.chrLen(label)));
                if (dounits[axis]) {
                    String units = frame.rawUnit(a1);
                    if (!units.isEmpty()) {
                        text.append(" (")
                                .append(units, 0, PlotText.chrLen(units))
                                .append(')');
                    }
                }
                float txtgap = (float) (mindim * p.axisValue(AxisAttr.TEXTLABGAP, a1));
                int edge = (int) p.axisValue(AxisAttr.EDGE, a1);
                float upx;
                float upy;
                char[] just;
                float xref;
                float yref;
                switch (edge) {
                    case 0:
                        upx = -1.0f;
                        upy = 0.0f;
                        just = new char[] {'M', 'C'};
                        xref = p.xrev ? bnd[1] + txtgap : bnd[0] - txtgap;
                        yref = mid(bnd[2], bnd[3], p.ylo, p.yhi);
                        break;
                    case 1:
                        upx = 0.0f;
                        upy = 1.0f;
                        just = new char[] {'M', 'C'};
                        xref = mid(bnd[0], bnd[1], p.xlo, p.xhi);
                        yref = p.yrev ? bnd[2] - txtgap : bnd[3] + txtgap;
                        break;
                    case 2:
                        upx = 1.0f;
                        upy = 0.0f;
                        just = new char[] {'M', 'C'};
                        xref = p.xrev ? bnd[0] - txtgap : bnd[1] + txtgap;
                        yref = mid(bnd[2], bnd[3], p.ylo, p.yhi);
                        break;
                    default:
                        upx = 0.0f;
                        upy = 1.0f;
                        just = new char[] {'T', 'C'};
                        xref = mid(bnd[0], bnd[1], p.xlo, p.xhi);
                        yref = p.yrev ? bnd[3] + txtgap : bnd[2] - txtgap;
                        break;
                }
                PlotText.renderTextOpt(p, true, esc, text.toString(), xref, yref, just, upx, upy);
            }
            PlotGrfAttrs.grfAttrs(p, TEXTLAB_ID[axis], false, Grf.GRF__TEXT);
        }
        if (p.scalar(Scalar.DRAWTITLE) != 0) {
            String title = frame.rawTitle();
            String text = title.substring(0, PlotText.chrLen(title));
            PlotGrfAttrs.grfAttrs(p, PlotElement.TITLE, true, Grf.GRF__TEXT);
            float[] b2 = bounds(p, xrange, yrange);
            float xref = mid(b2[0], b2[1], p.xlo, p.xhi);
            float gap = (float) (mindim * p.scalar(Scalar.TITLEGAP));
            float yref = p.yrev ? b2[2] - gap : b2[3] + gap;
            PlotText.renderTextOpt(p, true, esc, text, xref, yref, new char[] {'M', 'C'}, 0.0f, 1.0f);
            PlotGrfAttrs.grfAttrs(p, PlotElement.TITLE, false, Grf.GRF__TEXT);
        }
        PlotDrawState d = p.draw;
        if (d.boxLbnd[0] != Float.MAX_VALUE) {
            d.boxLbnd[0] = PlotGrfAttrs.fmin(d.boxLbnd[0], d.boxpLbnd[0]);
            d.boxUbnd[0] = PlotGrfAttrs.fmax(d.boxUbnd[0], d.boxpUbnd[0]);
            d.boxLbnd[1] = PlotGrfAttrs.fmin(d.boxLbnd[1], d.boxpLbnd[1]);
            d.boxUbnd[1] = PlotGrfAttrs.fmax(d.boxUbnd[1], d.boxpUbnd[1]);
        } else {
            System.arraycopy(d.boxpLbnd, 0, d.boxLbnd, 0, 2);
            System.arraycopy(d.boxpUbnd, 0, d.boxUbnd, 0, 2);
        }
    }

    /** The bounds label gaps are measured from: {@code {xlo, xhi, ylo, yhi}}. */
    private static float[] bounds(Plot p, double xrange, double yrange) {
        if (p.scalar(Scalar.TEXTGAPTYPE) == 1) {
            return new float[] {(float) p.xlo, (float) p.xhi, (float) p.ylo, (float) p.yhi};
        } else if (p.draw.boxLbnd[0] != Float.MAX_VALUE) {
            return new float[] {p.draw.boxLbnd[0], p.draw.boxUbnd[0], p.draw.boxLbnd[1], p.draw.boxUbnd[1]};
        } else {
            return new float[] {
                (float) (p.xlo + 0.2 * xrange),
                (float) (p.xhi - 0.2 * xrange),
                (float) (p.ylo + 0.2 * yrange),
                (float) (p.yhi - 0.2 * yrange)
            };
        }
    }

    /** C's {@code astMIN} and {@code astMAX} of a float and a double, which are doubles. */
    private static float mid(float lo, float hi, double plo, double phi) {
        double a = hi < phi ? hi : phi;
        double b = lo > plo ? lo : plo;
        return (float) (0.5 * (a + b));
    }
}
