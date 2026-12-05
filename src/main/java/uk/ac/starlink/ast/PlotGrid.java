package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotCurves.CurveData;
import uk.ac.starlink.ast.PlotLabels.Label;
import uk.ac.starlink.ast.PlotTicks.TickInfo;

/**
 * Annotated coordinate grids: where the ticks and grid lines go, whether the axes are labelled
 * round the edges of the plotting area or inside it, and the values the grid records for the
 * attributes left unset.
 *
 * <p>Ported from C {@code plot.c} ({@code Grid}, {@code DrawGrid}, {@code AddCdt}, {@code
 * EdgeLabels}, {@code swapEdges}, {@code Labelat} and the {@code SetUsed*} functions) with Rust
 * {@code plot/grid.rs}.
 */
final class PlotGrid {

    /** C's {@code AST__MXBRK}: the most breaks a grid line made of several sections may have. */
    private static final int MXBRK = 100;

    private static final double BAD = AstObject.AST__BAD;

    private static final PlotElement[] NUMLAB_ID = {PlotElement.NUMLAB1, PlotElement.NUMLAB2};

    private PlotGrid() {}

    /** C's {@code AddCdt}: joins the breaks of a later section of a grid line to the earlier ones. */
    private static void addCdt(Plot p, CurveData cdt1, CurveData cdt2, String method) {
        if (cdt1.xbrk.size() + cdt2.xbrk.size() > MXBRK) {
            throw Ast.err(
                    AstException.AST__CVBRK,
                    method + "(" + p.astClass() + "): Number of breaks in curve exceeds " + MXBRK + ".");
        }
        for (int i = 0; i < cdt2.xbrk.size(); i++) {
            cdt1.xbrk.add(cdt2.xbrk.get(i));
            cdt1.ybrk.add(cdt2.ybrk.get(i));
            cdt1.vxbrk.add(cdt2.vxbrk.get(i));
            cdt1.vybrk.add(cdt2.vybrk.get(i));
        }
        cdt1.length += cdt2.length;
        if (!cdt2.out) {
            cdt1.out = false;
        }
    }

    /**
     * C's {@code DrawGrid}: traces (and draws if {@code drawgrid}) the grid line through each major
     * tick of each axis, returning where each breaks.
     */
    private static List<List<CurveData>> drawGridLines(Plot p, TickInfo[] grid, boolean drawgrid) {
        List<List<CurveData>> cdata = new ArrayList<>();
        cdata.add(new ArrayList<>());
        cdata.add(new ArrayList<>());
        for (int i = 0; i < 2; i++) {
            TickInfo info = grid[i];
            double totalLength = 0.0;
            for (double tick : info.ticks) {
                double[] start = new double[2];
                start[i] = tick;
                start[1 - i] = info.start[0];
                CurveData cdt = PlotCurves.axPlot(p, 1 - i, start, info.length[0], drawgrid, "astGrid");
                for (int k = 1; k < info.nsect; k++) {
                    start[1 - i] = info.start[k];
                    CurveData tcdt = PlotCurves.axPlot(p, 1 - i, start, info.length[k], drawgrid, "astGrid");
                    addCdt(p, cdt, tcdt, "astGrid");
                }
                totalLength += cdt.length;
                cdata.get(i).add(cdt);
            }
            if (totalLength == 0.0) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "astGrid(" + p.astClass() + "): No grid curves can be drawn for axis " + (i + 1) + ".");
            }
        }
        return cdata;
    }

    private static char[] pick(double txtgap, String pos, String neg) {
        if (txtgap > 0.0) {
            return pos.toCharArray();
        } else if (txtgap < 0.0) {
            return neg.toCharArray();
        }
        return new char[] {'C', 'C'};
    }

    /**
     * C's {@code EdgeLabels}: whether the axes can be labelled round the edges of the plotting
     * area, that is whether enough grid lines cross the edges chosen (or {@code force}). With {@code
     * ink} the labels are drawn.
     */
    static boolean edgeLabels(Plot p, boolean ink, TickInfo[] grid, List<List<CurveData>> cdata, boolean force) {
        double mindim = (p.xhi - p.xlo) < (p.yhi - p.ylo) ? p.xhi - p.xlo : p.yhi - p.ylo;
        double tol = 0.005 * mindim;
        List<List<Label>> llist = new ArrayList<>();
        llist.add(new ArrayList<>());
        llist.add(new ArrayList<>());
        int[] medge = new int[2];
        for (int axis = 0; axis < 2; axis++) {
            int a1 = axis + 1;
            boolean upright = !p.testAxisValue(AxisAttr.LABELUP, a1) || p.axisValue(AxisAttr.LABELUP, a1) != 0;
            double txtgap = p.axisValue(AxisAttr.NUMLABGAP, a1) * mindim;
            int edge = (int) p.axisValue(AxisAttr.EDGE, a1);
            char[] just;
            double edgeval;
            float xref = 0.0f;
            float yref = 0.0f;
            int edgeax;
            switch (edge) {
                case 0:
                    just = !upright ? new char[] {'B', 'C'} : pick(txtgap, "CR", "CL");
                    if (!p.xrev) {
                        edgeval = p.xlo;
                        xref = (float) (edgeval - txtgap);
                    } else {
                        edgeval = p.xhi;
                        xref = (float) (edgeval + txtgap);
                    }
                    edgeax = 1;
                    break;
                case 1:
                    just = pick(txtgap, "BC", "TC");
                    if (!p.yrev) {
                        edgeval = p.yhi;
                        yref = (float) (edgeval + txtgap);
                    } else {
                        edgeval = p.ylo;
                        yref = (float) (edgeval - txtgap);
                    }
                    edgeax = 0;
                    break;
                case 2:
                    just = !upright ? new char[] {'B', 'C'} : pick(txtgap, "CL", "CR");
                    if (!p.xrev) {
                        edgeval = p.xhi;
                        xref = (float) (edgeval + txtgap);
                    } else {
                        edgeval = p.xlo;
                        xref = (float) (edgeval - txtgap);
                    }
                    edgeax = 1;
                    break;
                default:
                    just = pick(txtgap, "TC", "BC");
                    if (!p.yrev) {
                        edgeval = p.ylo;
                        yref = (float) (edgeval - txtgap);
                    } else {
                        edgeval = p.yhi;
                        yref = (float) (edgeval + txtgap);
                    }
                    edgeax = 0;
                    break;
            }
            TickInfo info = grid[axis];
            int maxlab = 0;
            int nmajor = info.nmajor();
            List<CurveData> cd = cdata.get(axis);
            for (int tick = 0; tick < nmajor && tick < cd.size(); tick++) {
                CurveData cdt = cd.get(tick);
                boolean ok = false;
                for (int brk = 0; brk < cdt.xbrk.size(); brk++) {
                    float xb = cdt.xbrk.get(brk);
                    float yb = cdt.ybrk.get(brk);
                    float vxb = cdt.vxbrk.get(brk);
                    float vyb = cdt.vybrk.get(brk);
                    boolean near = (edgeax == 0 && Math.abs(yb - edgeval) < tol && Math.abs(vyb) > 0.09)
                            || (edgeax == 1 && Math.abs(xb - edgeval) < tol && Math.abs(vxb) > 0.09);
                    if (tick >= info.labels.length) {
                        continue;
                    }
                    String text = info.labels[tick];
                    if (near) {
                        double index;
                        double x;
                        double y;
                        if (edgeax == 0) {
                            index = xb;
                            x = xb;
                            y = yref;
                        } else {
                            index = yb;
                            x = xref;
                            y = yb;
                        }
                        float upx;
                        float upy;
                        if (edge == 1 || edge == 3 || upright) {
                            upx = 0.0f;
                            upy = 1.0f;
                        } else if (edge == 0) {
                            upx = -1.0f;
                            upy = 0.0f;
                        } else {
                            upx = 1.0f;
                            upy = 0.0f;
                        }
                        double val = info.ticks[tick];
                        boolean labfound = false;
                        for (Label l : llist.get(axis)) {
                            if (Math.abs(val - l.val) < 0.2 * info.gap) {
                                labfound = true;
                                break;
                            }
                        }
                        llist.get(axis).add(new Label(index, x, y, text, just, upx, upy, val));
                        if (!labfound) {
                            ok = true;
                        }
                    }
                }
                if (ok) {
                    maxlab++;
                }
            }
            medge[axis] = maxlab;
        }
        boolean edgelabs = (medge[0] > (p.logTicks(1) ? 1 : 2) && medge[1] > (p.logTicks(2) ? 1 : 2)) || force;
        if (edgelabs && ink) {
            boolean esc = p.escape();
            List<float[]> boxes = new ArrayList<>();
            for (int axis = 0; axis < 2; axis++) {
                PlotGrfAttrs.grfAttrs(p, NUMLAB_ID[axis], true, Grf.GRF__TEXT);
                String fmt = grid[axis].fmt != null
                        ? grid[axis].fmt
                        : p.getFrame(FrameSet.AST__CURRENT).rawFormat(axis + 1);
                PlotLabels.plotLabels(p, esc, axis, llist.get(axis), fmt, boxes);
                PlotGrfAttrs.grfAttrs(p, NUMLAB_ID[axis], false, Grf.GRF__TEXT);
            }
        }
        return edgelabs;
    }

    /**
     * C's {@code swapEdges}: whether the Edge attributes should be swapped to put the textual
     * labels on suitable edges when the axes are labelled inside.
     */
    private static boolean swapEdges(Plot p, TickInfo[] grid, List<List<CurveData>> cdata) {
        float xmax = -1.0e10f;
        float xmin = 1.0e10f;
        float ymax = -1.0e10f;
        float ymin = 1.0e10f;
        List<CurveData> cd = cdata.get(0);
        for (int i = 0; i < grid[0].nmajor() && i < cd.size(); i++) {
            CurveData cdt = cd.get(i);
            if (cdt.xbrk.size() > 0 && cdt.ybrk.size() > 0) {
                float x = cdt.xbrk.get(0);
                float y = cdt.ybrk.get(0);
                xmax = PlotGrfAttrs.fmax(xmax, x);
                xmin = PlotGrfAttrs.fmin(xmin, x);
                ymax = PlotGrfAttrs.fmax(ymax, y);
                ymin = PlotGrfAttrs.fmin(ymin, y);
            }
        }
        int oldedge = (int) p.axisValue(AxisAttr.EDGE, 1);
        if (xmax - xmin > ymax - ymin) {
            return oldedge == 0 || oldedge == 2;
        }
        return oldedge == 1 || oldedge == 3;
    }

    /**
     * C's {@code Labelat}: finds the other-axis values along which to label each axis inside the
     * plotting area, and says whether doing so labels more ticks than labelling round the edges
     * would. C reads the second tick of the other axis whether or not it has one; with one tick the
     * port takes the gap to be zero, as Rust does.
     *
     * @param labelat receives the values
     */
    private static boolean labelat(Plot p, TickInfo[] grid, List<List<CurveData>> cdata, double[] labelat) {
        boolean result = true;
        double margin = 0.05 * (p.xhi - p.xlo);
        double xlo = p.xlo + margin;
        double xhi = p.xhi - margin;
        margin = 0.05 * (p.yhi - p.ylo);
        double ylo = p.ylo + margin;
        double yhi = p.yhi - margin;
        for (int axis = 0; axis < 2; axis++) {
            TickInfo info = grid[1 - axis];
            int n = grid[axis].nmajor();
            double lim = info.ticks.length > 1 ? 1.0e-6 * Math.abs(info.ticks[1] - info.ticks[0]) : 0.0;
            double maxlen = -1.0;
            double minlen = Double.MAX_VALUE;
            double zerolen = 0.0;
            labelat[axis] = BAD;
            for (int tick = 0; tick < info.ticks.length; tick++) {
                double value = info.ticks[tick];
                double[][] phys = new double[2][n];
                System.arraycopy(grid[axis].ticks, 0, phys[axis], 0, n);
                Arrays.fill(phys[1 - axis], value);
                double[][] graph = p.trans(null, null, phys, n, false, false);
                int nin = 0;
                for (int i = 0; i < n; i++) {
                    double x = graph[0][i];
                    double y = graph[1][i];
                    if (x != BAD && x > xlo && x < xhi && y != BAD && y > ylo && y < yhi) {
                        nin++;
                    }
                }
                // C: sqrt( (float) nin )*cdt->length.
                double efflen = Math.sqrt((float) nin) * cdata.get(1 - axis).get(tick).length;
                if (efflen > maxlen) {
                    maxlen = efflen;
                    labelat[axis] = value;
                }
                if (efflen < minlen && efflen > 0.0) {
                    minlen = efflen;
                }
                if (Math.abs(value) <= lim) {
                    zerolen = efflen;
                }
            }
            if (zerolen > 0.4 * maxlen) {
                labelat[axis] = 0.0;
            }
            if ((maxlen - minlen) / (maxlen + minlen) < 1.0e-5) {
                result = false;
            }
            if (p.testAxisValue(AxisAttr.LABELAT, axis + 1)) {
                labelat[axis] = p.axisValue(AxisAttr.LABELAT, axis + 1);
            }
        }
        return result;
    }

    /**
     * C's {@code Grid}: draws the grid if {@code ink}, and records the values it uses.
     *
     * @throws AstException if the grid cannot be drawn
     */
    static void grid(Plot p, boolean ink) {
        int naxes = p.getNin();
        if (naxes != 2) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astGrid(" + p.astClass() + "): Number of axes (" + naxes + ") in the base Frame of the supplied "
                            + p.astClass() + " is invalid - this number should be 2.");
        }
        boolean escapesWere = Escapes.setEscapes(true);
        try {
            boolean[] logticksset = {p.testAxisValue(AxisAttr.LOGTICKS, 1), p.testAxisValue(AxisAttr.LOGTICKS, 2)};
            boolean[] loglabelset = {p.testAxisValue(AxisAttr.LOGLABEL, 1), p.testAxisValue(AxisAttr.LOGLABEL, 2)};
            PlotGrfAttrs.resetGrf(p);
            // C sets and clears attributes of the Plot and its current Frame as it goes, and on an error
            // skips the clearing; the port puts the Plot's attributes back, and forgets any polylines not
            // yet drawn.
            PlotAttrs saved = p.attrs.copy();
            boolean failed = true;
            try {
                Plot reduced = p.fset2DCurrent();
                if (reduced != null) {
                    p.lendDrawState(reduced);
                    try {
                        grid2D(reduced, ink, logticksset, loglabelset);
                    } finally {
                        p.returnDrawState(reduced);
                        p.used = reduced.used.copy();
                    }
                } else {
                    grid2D(p, ink, logticksset, loglabelset);
                }
                failed = false;
            } finally {
                if (failed) {
                    p.attrs = saved;
                    p.draw.polyX.clear();
                    p.draw.polyY.clear();
                    p.draw.polys.clear();
                    p.draw.grfattrsNesting = 0;
                }
            }
        } finally {
            Escapes.setEscapes(escapesWere);
        }
    }

    /** The rest of {@link #grid}, on a Plot whose current Frame has no more than two axes. */
    private static void grid2D(Plot p, boolean ink, boolean[] logticksset, boolean[] loglabelset) {
        int naxes = p.getNout();
        if (naxes != 2) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astGrid(" + p.astClass() + "): Number of axes (" + naxes + ") in the current Frame of the"
                            + " supplied " + p.astClass() + " is invalid - this number should be 2.");
        }
        boolean clipSet = p.testScalar(Scalar.CLIP);
        double clip = 0;
        if (clipSet) {
            clip = p.scalar(Scalar.CLIP);
            p.setScalar(Scalar.CLIP, 1);
        }
        PlotDrawState d = p.draw;
        d.boxLbnd[0] = Float.MAX_VALUE;
        d.boxLbnd[1] = Float.MAX_VALUE;
        d.boxUbnd[0] = Float.MIN_NORMAL;
        d.boxUbnd[1] = Float.MIN_NORMAL;
        double[] cen = {p.axisValue(AxisAttr.CENTRE, 1), p.axisValue(AxisAttr.CENTRE, 2)};
        double[] gap = new double[2];
        boolean[] inval = new boolean[1];
        TickInfo[] grid = PlotTicks.gridLines(p, cen, gap, inval);
        boolean drawgrid = p.testScalar(Scalar.GRID) ? p.scalar(Scalar.GRID) != 0 : inval[0];
        List<List<CurveData>> cdata = drawGridLines(p, grid, ink && drawgrid);
        boolean clredge = false;
        boolean interior = p.scalar(Scalar.LABELLING) != 0;
        boolean edgeticks;
        if (interior) {
            edgeticks = false;
        } else {
            edgeticks = edgeLabels(p, false, grid, cdata, false);
            if (!edgeticks && !p.testAxisValue(AxisAttr.EDGE, 1) && !p.testAxisValue(AxisAttr.EDGE, 2)) {
                double e0 = p.axisValue(AxisAttr.EDGE, 1);
                double e1 = p.axisValue(AxisAttr.EDGE, 2);
                p.setAxisValue(AxisAttr.EDGE, 1, e1);
                p.setAxisValue(AxisAttr.EDGE, 2, e0);
                edgeticks = edgeLabels(p, false, grid, cdata, false);
                if (edgeticks) {
                    clredge = true;
                } else {
                    p.clearAxisValue(AxisAttr.EDGE, 1);
                    p.clearAxisValue(AxisAttr.EDGE, 2);
                }
            }
        }
        if (!edgeticks && p.scalar(Scalar.FORCEEXTERIOR) != 0) {
            edgeticks = edgeLabels(p, false, grid, cdata, true);
        }
        if (!edgeticks
                && !p.testAxisValue(AxisAttr.EDGE, 1)
                && !p.testAxisValue(AxisAttr.EDGE, 2)
                && swapEdges(p, grid, cdata)) {
            double e0 = p.axisValue(AxisAttr.EDGE, 1);
            double e1 = p.axisValue(AxisAttr.EDGE, 2);
            p.setAxisValue(AxisAttr.EDGE, 1, e1);
            p.setAxisValue(AxisAttr.EDGE, 2, e0);
            clredge = true;
        }
        double[] labelat = {BAD, BAD};
        if (!edgeticks) {
            boolean useint = labelat(p, grid, cdata, labelat);
            if (!useint && !interior) {
                labelat[0] = BAD;
                labelat[1] = BAD;
                edgeticks = edgeLabels(p, false, grid, cdata, true);
            }
        }
        boolean border = p.testScalar(Scalar.BORDER) ? p.scalar(Scalar.BORDER) != 0 : edgeticks;
        boolean[] dounits = {p.axisValue(AxisAttr.LABELUNITS, 1) != 0, p.axisValue(AxisAttr.LABELUNITS, 2) != 0};
        if (ink) {
            PlotAxes.drawTicks(p, grid, drawgrid, labelat, gap);
            PlotAxes.drawAxis(p, grid, labelat, gap);
            if (border) {
                p.drawBorder();
            }
            PlotLabels.labels(p, grid, cdata, gap, labelat);
            PlotLabels.textLabels(p, edgeticks, dounits);
        }
        PlotCurves.fpoly(p);
        PlotUsed u = p.used;
        for (int axis = 0; axis < 2; axis++) {
            int a1 = axis + 1;
            boolean lt = p.logTicks(a1);
            u.logTicks[axis] = lt ? 1 : 0;
            u.logLabel[axis] = p.axisValue(AxisAttr.LOGLABEL, a1) != 0 ? 1 : 0;
            if (lt) {
                u.logGap[axis] = gap[axis];
            } else {
                u.gap[axis] = gap[axis];
            }
            u.centre[axis] = cen[axis];
            u.edge[axis] = (int) p.axisValue(AxisAttr.EDGE, a1);
            u.labelAt[axis] = labelat[axis];
            u.labelUnits[axis] = dounits[axis] ? 1 : 0;
            TickInfo info = grid[axis];
            // C's SetUsedMinTick stores at least 1. With explicit ticks C divides by one less than the
            // number of major ticks, which for a single tick gives 0 on arm64 (and traps on x86); the
            // port takes 0 there, as Rust does.
            int minTick;
            if (info.minticks.length > 0) {
                int nmajor = info.nmajor();
                minTick = nmajor - 1 == 0 ? 0 : (info.nminor + nmajor) / (nmajor - 1);
            } else {
                minTick = info.nminor;
            }
            u.minTick[axis] = Math.max(minTick, 1);
            boolean textLab =
                    p.testAxisValue(AxisAttr.TEXTLAB, a1) ? p.axisValue(AxisAttr.TEXTLAB, a1) != 0 : edgeticks;
            u.textLab[axis] = textLab ? 1 : 0;
            u.majTickLen[axis] = p.testAxisValue(AxisAttr.MAJTICKLEN, a1)
                    ? p.axisValue(AxisAttr.MAJTICKLEN, a1)
                    : drawgrid ? 0.0 : p.axisValue(AxisAttr.MAJTICKLEN, a1);
        }
        u.grid = drawgrid ? 1 : 0;
        u.labelling = !edgeticks ? 1 : 0;
        u.border = border ? 1 : 0;
        if (clredge) {
            p.clearAxisValue(AxisAttr.EDGE, 1);
            p.clearAxisValue(AxisAttr.EDGE, 2);
        }
        for (int axis = 0; axis < 2; axis++) {
            if (!logticksset[axis]) {
                p.clearAxisValue(AxisAttr.LOGTICKS, axis + 1);
            }
            if (!loglabelset[axis]) {
                p.clearAxisValue(AxisAttr.LOGLABEL, axis + 1);
            }
        }
        if (clipSet) {
            p.setScalar(Scalar.CLIP, clip);
        }
        if (!d.boxpFreeze) {
            System.arraycopy(d.boxLbnd, 0, d.boxpLbnd, 0, 2);
            System.arraycopy(d.boxUbnd, 0, d.boxpUbnd, 0, 2);
        }
    }
}
