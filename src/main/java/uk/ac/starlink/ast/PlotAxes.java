package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotTicks.TickInfo;

/**
 * A grid's tick marks and the curves through them.
 *
 * <p>Ported from C {@code plot.c} ({@code DrawTicks}, {@code Ticker}, {@code EdgeCrossings} and
 * {@code DrawAxis}) with Rust {@code plot/axes.rs}. C also records the positions of the ticks it
 * draws ({@code SaveTick}) for a 3-D Plot to read, which has no use here.
 */
final class PlotAxes {

    /** C's {@code EDGETICKS_DIM}: the number of samples along an edge at which ticks are looked for. */
    private static final int EDGETICKS_DIM = 100;

    /**
     * The most tick marks a grid draws on an axis. C has no such limit (a huge MinTick draws as many
     * tick marks as it asks for, in memory the size of the drawing); here the grid is refused
     * instead, so that a mistaken attribute cannot exhaust memory.
     */
    static final long MAX_TICKS = 100_000;

    private static final double BAD = AstObject.AST__BAD;

    private PlotAxes() {}

    /** A growable list of doubles. */
    private static final class DList {
        private double[] data = new double[64];
        private int count;

        void add(double v) {
            if (count == data.length) {
                data = Arrays.copyOf(data, 2 * count);
            }
            data[count++] = v;
        }

        double[] toArray() {
            return Arrays.copyOf(data, count);
        }
    }

    /** C's {@code EdgeCrossingsStatics}: the samples along one edge, kept between calls for the same edge and axis. */
    static final class EdgeSamples {
        int edge;
        int axis;
        int edgeax;
        double edgeval;
        /** Graphics coordinates of each sample. */
        double[][] graph;
        /** Physical coordinates of each sample. */
        double[][] phys;
        /** The unit vector in graphics coordinates along the other physical axis at each sample. */
        double[][] vec;
        /** Nine times the RMS step in the axis value, or NaN when every sample is bad. */
        double limit = Double.NaN;
    }

    /** The samples along {@code edge} for finding where {@code axis} takes a value. */
    private static EdgeSamples edgeSamples(Plot p, int edge, int axis, double[] gap) {
        boolean logticks = p.logTicks(2 - axis);
        int edgeax;
        double edgeval;
        double edgehi;
        double edgelo;
        switch (edge) {
            case 0:
                edgeax = 0;
                edgeval = p.xrev ? p.xhi : p.xlo;
                edgehi = p.yhi;
                edgelo = p.ylo;
                break;
            case 2:
                edgeax = 0;
                edgeval = p.xrev ? p.xlo : p.xhi;
                edgehi = p.yhi;
                edgelo = p.ylo;
                break;
            case 3:
                edgeax = 1;
                edgeval = p.yrev ? p.yhi : p.ylo;
                edgehi = p.xhi;
                edgelo = p.xlo;
                break;
            default:
                edgeax = 1;
                edgeval = p.yrev ? p.ylo : p.yhi;
                edgehi = p.xhi;
                edgelo = p.xlo;
                break;
        }
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        double[][] g1 = new double[2][EDGETICKS_DIM];
        double dd = (edgehi - edgelo) / (EDGETICKS_DIM - 1);
        double value = edgelo;
        for (int i = 0; i < EDGETICKS_DIM; i++) {
            g1[edgeax][i] = edgeval;
            g1[1 - edgeax][i] = value;
            value += dd;
        }
        double[][] p2 = p.trans(frame, null, g1, EDGETICKS_DIM, true, false);
        double limit = Double.MAX_VALUE;
        int nsum = 0;
        for (int pass = 0; pass < 3; pass++) {
            double pq1 = BAD;
            double sum = 0.0;
            nsum = 0;
            for (int i = 0; i < EDGETICKS_DIM; i++) {
                double q = p2[axis][i];
                if (q != BAD && pq1 != BAD) {
                    double diff = q - pq1;
                    if (Math.abs(diff) < limit) {
                        sum += diff * diff;
                        nsum++;
                    }
                }
                pq1 = q;
            }
            if (nsum == 0) {
                break;
            }
            limit = 3.0 * Math.sqrt(sum / nsum);
        }
        EdgeSamples s = new EdgeSamples();
        s.edge = edge;
        s.axis = axis;
        s.edgeax = edgeax;
        s.edgeval = edgeval;
        s.graph = g1;
        s.phys = p2;
        if (nsum == 0) {
            return s;
        }
        double[][] p3 = new double[2][EDGETICKS_DIM];
        double offset = 0.2 * gap[1 - axis];
        for (int i = 0; i < EDGETICKS_DIM; i++) {
            double a = p2[axis][i];
            double b = p2[1 - axis][i];
            if (a != BAD && b != BAD) {
                if (logticks) {
                    offset = 0.2 * b * (gap[1 - axis] - 1.0);
                }
                p3[1 - axis][i] = b + offset;
            } else {
                p3[1 - axis][i] = BAD;
            }
            p3[axis][i] = a;
        }
        double[][] v = p.trans(null, null, p3, EDGETICKS_DIM, false, false);
        for (int i = 0; i < EDGETICKS_DIM; i++) {
            double x = g1[0][i];
            double y = g1[1][i];
            if (x != BAD && y != BAD && v[0][i] != BAD && v[1][i] != BAD) {
                double dx = v[0][i] - x;
                double dy = v[1][i] - y;
                double dl2 = dx * dx + dy * dy;
                if (dl2 > 0.0) {
                    double dl = Math.sqrt(dl2);
                    v[0][i] = dx / dl;
                    v[1][i] = dy / dl;
                } else {
                    v[0][i] = BAD;
                    v[1][i] = BAD;
                }
            } else {
                v[0][i] = BAD;
                v[1][i] = BAD;
            }
        }
        // Discontinuities: steps of more than nine times the RMS step.
        limit *= 3.0;
        double[] q1a = p2[axis];
        double[] q2a = p2[1 - axis];
        double[] p1a = g1[0];
        double[] p2a = g1[1];
        double[] v1a = v[0];
        double[] v2a = v[1];
        DList[] outG = {new DList(), new DList()};
        DList[] outQ = {new DList(), new DList()};
        DList[] outV = {new DList(), new DList()};
        double pq1 = BAD;
        for (int i = 0; i < EDGETICKS_DIM; i++) {
            if (q1a[i] != BAD && pq1 != BAD && Math.abs(q1a[i] - pq1) > limit) {
                // C copies the current sample's graphics position but the previous sample's vector and
                // other axis value here.
                outG[0].add(p1a[i]);
                outG[1].add(p2a[i]);
                outV[0].add(v1a[i - 1]);
                outV[1].add(v2a[i - 1]);
                outQ[1].add(q2a[i - 1]);
                outQ[0].add(i > 1 && q1a[i - 2] != BAD ? 2.0 * pq1 - q1a[i - 2] : pq1);
                for (DList[] list : new DList[][] {outG, outV, outQ}) {
                    list[0].add(BAD);
                    list[1].add(BAD);
                }
                outG[0].add(p1a[i - 1]);
                outG[1].add(p2a[i - 1]);
                outV[0].add(v1a[i]);
                outV[1].add(v2a[i]);
                outQ[1].add(q2a[i]);
                outQ[0].add(i < EDGETICKS_DIM - 1 && q1a[i + 1] != BAD ? 2.0 * q1a[i] - q1a[i + 1] : pq1);
            }
            pq1 = q1a[i];
            outG[0].add(p1a[i]);
            outG[1].add(p2a[i]);
            outQ[0].add(q1a[i]);
            outQ[1].add(q2a[i]);
            outV[0].add(v1a[i]);
            outV[1].add(v2a[i]);
        }
        // outQ holds the searched axis first; store it by axis.
        double[] qa = outQ[0].toArray();
        double[] qb = outQ[1].toArray();
        s.phys = axis == 0 ? new double[][] {qa, qb} : new double[][] {qb, qa};
        s.graph = new double[][] {outG[0].toArray(), outG[1].toArray()};
        s.vec = new double[][] {outV[0].toArray(), outV[1].toArray()};
        s.limit = limit;
        return s;
    }

    /**
     * C's {@code EdgeCrossings}: the graphics positions, and unit vectors along the other axis,
     * where the 0-based {@code axis} takes the value {@code axval} on {@code edge}, each as
     * {@code {x, y, vx, vy}}.
     */
    private static List<double[]> edgeCrossings(
            Plot p, int edgeIn, int axis, double axval, double[] gap, EdgeSamples[] cache) {
        int edge = edgeIn % 4;
        if (cache[0] == null || cache[0].edge != edge || cache[0].axis != axis) {
            cache[0] = edgeSamples(p, edge, axis, gap);
        }
        EdgeSamples s = cache[0];
        List<double[]> cross = new ArrayList<>();
        if (Double.isNaN(s.limit)) {
            return cross;
        }
        double[] p2 = s.graph[1 - s.edgeax];
        double[] q1 = s.phys[axis];
        double[] q2 = s.phys[1 - axis];
        double[] v1 = s.vec[0];
        double[] v2 = s.vec[1];
        double pp2 = 0.0;
        double pq1 = BAD;
        double pv1 = 0.0;
        double pv2 = 0.0;
        boolean plarger = false;
        for (int i = 0; i < q1.length; i++) {
            if (q1[i] != BAD && q2[i] != BAD) {
                boolean larger = q1[i] > axval;
                if (pq1 != BAD && larger != plarger) {
                    double f = (axval - pq1) / (q1[i] - pq1);
                    if (f != -1.0) {
                        double z = pp2 + f * (p2[i] - pp2);
                        double vx = BAD;
                        double vy = BAD;
                        if (v1[i] != BAD && pv1 != BAD && v2[i] != BAD && pv2 != BAD) {
                            vx = pv1 + f * (v1[i] - pv1);
                            vy = pv2 + f * (v2[i] - pv2);
                            double dl2 = vx * vx + vy * vy;
                            if (dl2 > 0.0) {
                                double dl = Math.sqrt(dl2);
                                vx /= dl;
                                vy /= dl;
                            } else {
                                vx = BAD;
                                vy = BAD;
                            }
                        }
                        cross.add(
                                s.edgeax == 1
                                        ? new double[] {z, s.edgeval, vx, vy}
                                        : new double[] {s.edgeval, z, vx, vy});
                    }
                }
                plarger = larger;
            }
            pp2 = p2[i];
            pq1 = q1[i];
            pv1 = v1[i];
            pv2 = v2[i];
        }
        return cross;
    }

    /**
     * C's {@code Ticker}: draws a tick of length {@code tklen} at each place on {@code edge} where
     * the 0-based {@code axis} takes {@code value}, pointing into the plotting area. C moves on to
     * the next crossing only after drawing one, so a crossing with a bad position or vector is
     * looked at again in its place.
     */
    private static void ticker(
            Plot p, int edge, int axis, double value, double[] gap, double tklen, EdgeSamples[] cache) {
        List<double[]> cross = edgeCrossings(p, edge, axis, value, gap, cache);
        int k = 0;
        for (int n = cross.size(); n > 0; n--) {
            double[] c = cross.get(k);
            double x = c[0];
            double y = c[1];
            double vx = c[2];
            double vy = c[3];
            if (vx == BAD || vy == BAD || x == BAD || y == BAD) {
                continue;
            }
            if (p.xrev) {
                vx = -vx;
            }
            if (p.yrev) {
                vy = -vy;
            }
            if ((edge == 0 && vx < 0.0)
                    || (edge == 1 && vy > 0.0)
                    || (edge == 2 && vx > 0.0)
                    || (edge == 3 && vy < 0.0)) {
                vx = -vx;
                vy = -vy;
            }
            if (p.xrev) {
                vx = -vx;
            }
            if (p.yrev) {
                vy = -vy;
            }
            if (((edge == 1 || edge == 3) && x < p.xhi && x > p.xlo)
                    || ((edge == 0 || edge == 2) && y < p.yhi && y > p.ylo)) {
                double xe = x + tklen * vx;
                double ye = y + tklen * vy;
                if (edge == 1 || edge == 3) {
                    if (xe > p.xhi) {
                        ye = y + tklen * vy * (p.xhi - x) / (xe - x);
                        xe = p.xhi;
                    } else if (xe < p.xlo) {
                        ye = y + tklen * vy * (p.xlo - x) / (xe - x);
                        xe = p.xlo;
                    }
                } else if (ye > p.yhi) {
                    xe = x + tklen * vx * (p.yhi - y) / (ye - y);
                    ye = p.yhi;
                } else if (ye < p.ylo) {
                    xe = x + tklen * vx * (p.ylo - y) / (ye - y);
                    ye = p.ylo;
                }
                if (x != xe || y != ye) {
                    PlotCurves.bpoly(p, (float) x, (float) y);
                    PlotCurves.apoly(p, (float) xe, (float) ye);
                    PlotCurves.opoly(p);
                }
            }
            k++;
        }
    }

    private static final PlotElement[] TICKS_ID = {PlotElement.TICKS1, PlotElement.TICKS2};
    private static final PlotElement[] AXIS_ID = {PlotElement.AXIS1, PlotElement.AXIS2};

    /**
     * C's {@code DrawTicks}: draws the major and minor tick marks of each axis, round the edges if
     * either axis is labelled there, else along the curves at {@code labelat}.
     */
    static void drawTicks(Plot p, TickInfo[] grid, boolean drawgrid, double[] labelat, double[] gap) {
        for (int axis = 0; axis < 2; axis++) {
            TickInfo info = grid[axis];
            long nmajor = info.nmajor();
            long ntick = info.minticks.length > 0 ? nmajor + info.minticks.length : nmajor + nmajor * info.nminor;
            if (ntick > MAX_TICKS) {
                throw Ast.err(
                        AstException.AST__ATTIN,
                        "astGrid(" + p.astClass() + "): " + ntick + " tick marks would be drawn on axis " + (axis + 1)
                                + ", more than the " + MAX_TICKS + " a grid draws (see the MinTick attribute).");
            }
        }
        double mindim = (p.xhi - p.xlo) < (p.yhi - p.ylo) ? p.xhi - p.xlo : p.yhi - p.ylo;
        if (labelat[0] == BAD || labelat[1] == BAD) {
            drawEdgeTicks(p, grid, drawgrid, gap, mindim);
        } else {
            drawInteriorTicks(p, grid, drawgrid, labelat, gap, mindim);
        }
    }

    private static void drawEdgeTicks(Plot p, TickInfo[] grid, boolean drawgrid, double[] gap, double mindim) {
        int nedge = p.scalar(Scalar.TICKALL) != 0 ? 2 : 1;
        EdgeSamples[] cache = new EdgeSamples[1];
        for (int ed = 0; ed < nedge; ed++) {
            for (int axis = 0; axis < 2; axis++) {
                int a1 = axis + 1;
                PlotGrfAttrs.grfAttrs(p, TICKS_ID[axis], true, Grf.GRF__LINE);
                double mjtklen = p.testAxisValue(AxisAttr.MAJTICKLEN, a1) || !drawgrid
                        ? p.axisValue(AxisAttr.MAJTICKLEN, a1) * mindim
                        : 0.0;
                double mntklen = p.axisValue(AxisAttr.MINTICKLEN, a1) * mindim;
                int edge = ((int) p.axisValue(AxisAttr.EDGE, a1) + ed * 2) % 4;
                TickInfo info = grid[axis];
                int nminor = info.nminor;
                int minlo = (1 - nminor) / 2;
                int minhi = nminor / 2;
                boolean logticks = p.logTicks(a1);
                double delta1 = 0.0;
                double delta2 = 0.0;
                if (!logticks) {
                    delta1 = gap[axis] / nminor;
                    delta2 = delta1;
                }
                int nmajor = info.nmajor();
                for (int tick = 0; tick < nmajor; tick++) {
                    double value = info.ticks[tick];
                    ticker(p, edge, axis, value, gap, mjtklen, cache);
                    if (info.minticks.length == 0) {
                        if (logticks) {
                            delta1 = value * (gap[axis] - 1.0) / nminor;
                            delta2 = delta1 / gap[axis];
                        }
                        // C writes "} if( tick == 1 )" with no else, so the last test pairs with the
                        // second only.
                        if (tick == 0) {
                            minlo = 1 - nminor;
                        }
                        if (tick == 1) {
                            minlo = (1 - nminor) / 2;
                        } else if (tick + 1 == nmajor) {
                            minhi = nminor - 1;
                        }
                        double minval = value + minlo * delta2;
                        for (int i = minlo; i <= minhi; i++) {
                            if (i != 0) {
                                ticker(p, edge, axis, minval, gap, mntklen, cache);
                            }
                            minval += i < 0 ? delta2 : delta1;
                        }
                    }
                }
                for (double value : info.minticks) {
                    ticker(p, edge, axis, value, gap, mntklen, cache);
                }
                PlotGrfAttrs.grfAttrs(p, TICKS_ID[axis], false, Grf.GRF__LINE);
            }
        }
    }

    private static void drawInteriorTicks(
            Plot p, TickInfo[] grid, boolean drawgrid, double[] labelat, double[] gap, double mindim) {
        Mapping map = p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        // C reads LogTicks here only where it makes the minor ticks itself; with explicit minor ticks
        // it uses the value left by an earlier axis, or 0.
        boolean logticks = false;
        for (int axis = 0; axis < 2; axis++) {
            int a1 = axis + 1;
            PlotGrfAttrs.grfAttrs(p, TICKS_ID[axis], true, Grf.GRF__LINE);
            double mjtklen = p.testAxisValue(AxisAttr.MAJTICKLEN, a1) || !drawgrid
                    ? p.axisValue(AxisAttr.MAJTICKLEN, a1) * mindim
                    : 0.0;
            double mntklen = p.axisValue(AxisAttr.MINTICKLEN, a1) * mindim;
            double mjsign = 1.0;
            double mnsign = 1.0;
            double dl2Limit = 0.0001 * mindim;
            dl2Limit *= dl2Limit;
            TickInfo info = grid[axis];
            int nmajor = info.nmajor();
            int nminor = info.nminor;
            DList a = new DList();
            DList b = new DList();
            List<Boolean> majflags = new ArrayList<>();
            long nmaj = nmajor;
            long ntot = info.minticks.length > 0 ? nmaj + nmaj + nminor : nmaj + (nmaj + 1) * (nminor - 1L);
            if (ntot != 0) {
                if (info.minticks.length > 0) {
                    // Reached only with explicit ticks, which a 3-D Plot sets.
                    for (int pass = 0; pass < 2; pass++) {
                        double[] list = pass == 0 ? info.ticks : info.minticks;
                        for (double val : list) {
                            double lblat2 = logticks
                                    ? labelat[axis] + 0.2 * (val * (gap[axis] - 1.0))
                                    : labelat[axis] + 0.2 * gap[1 - axis];
                            push(a, b, majflags, val, labelat[axis], lblat2, pass == 0);
                        }
                    }
                } else {
                    double lblat = labelat[axis];
                    double lblat2 = 0.0;
                    double delta1 = 0.0;
                    logticks = p.logTicks(a1);
                    if (!logticks) {
                        lblat2 = labelat[axis] + 0.2 * gap[1 - axis];
                        delta1 = gap[axis] / nminor;
                    }
                    int minlo = 1;
                    int minhi = nminor - 1;
                    Frame frame = p.getFrame(FrameSet.AST__CURRENT);
                    double axmin = frame.getBottom(a1);
                    double axmax = frame.getTop(a1);
                    for (int tick = -1; tick < nmajor; tick++) {
                        double val;
                        if (tick == -1) {
                            val = !logticks ? info.ticks[0] - gap[axis] : info.ticks[0] / gap[axis];
                        } else {
                            val = info.ticks[tick];
                        }
                        if (logticks) {
                            double diff = val * (gap[axis] - 1.0);
                            lblat2 = labelat[axis] + 0.2 * diff;
                            delta1 = diff / nminor;
                        }
                        if (tick > -1) {
                            push(a, b, majflags, val, lblat, lblat2, true);
                        }
                        double minval = val + minlo * delta1;
                        for (int i = minlo; i <= minhi; i++) {
                            if (i != 0 && minval >= axmin && minval <= axmax) {
                                push(a, b, majflags, minval, lblat, lblat2, false);
                            }
                            minval += delta1;
                        }
                    }
                }
                double[] av = a.toArray();
                double[] bv = b.toArray();
                int nel = av.length;
                double[][] pset1 = new double[2][];
                pset1[axis] = av;
                pset1[1 - axis] = bv;
                double[][] pset2 = map.transform(pset1, nel, false);
                double[][] pset3 = p.trans(null, null, pset1, nel, false, false);
                double[] x = pset2[0];
                double[] y = pset2[1];
                double[] xc = pset3[0];
                double[] yc = pset3[1];
                double ux = BAD;
                double uy = 0.0;
                boolean first = true;
                for (int tick = 0; tick < nel / 2; tick++) {
                    double a0 = av[2 * tick];
                    double x0 = x[2 * tick];
                    double y0 = y[2 * tick];
                    double x1 = x[2 * tick + 1];
                    double y1 = y[2 * tick + 1];
                    double x2 = xc[2 * tick];
                    double y2 = yc[2 * tick];
                    if (x0 != BAD
                            && y0 != BAD
                            && x1 != BAD
                            && y1 != BAD
                            && x2 != BAD
                            && y2 != BAD
                            && x0 <= p.xhi
                            && x0 >= p.xlo
                            && y0 <= p.yhi
                            && y0 >= p.ylo) {
                        double dx = x1 - x0;
                        double dy = y1 - y0;
                        double dl2 = dx * dx + dy * dy;
                        if (dl2 > dl2Limit) {
                            double dl = Math.sqrt(dl2);
                            if (first) {
                                first = false;
                                int k = 2 * tick + 2;
                                if (tick + 1 < nel / 2 && x[k] != BAD && y[k] != BAD && a0 != BAD && av[k] != BAD) {
                                    double ex = x[k] - x0;
                                    double ey = y[k] - y0;
                                    if (av[k] < a0) {
                                        ex = -ex;
                                        ey = -ey;
                                    }
                                    if (ex * dy > ey * dx) {
                                        mjsign = -1.0;
                                        mnsign = -1.0;
                                    }
                                }
                            }
                            ux = dx / dl;
                            uy = dy / dl;
                        }
                        if (ux != BAD) {
                            boolean major = majflags.get(tick);
                            if (major) {
                                x1 = x0 + mjsign * mjtklen * ux;
                                y1 = y0 + mjsign * mjtklen * uy;
                            } else {
                                x1 = x0 + mnsign * mntklen * ux;
                                y1 = y0 + mnsign * mntklen * uy;
                            }
                            if (x0 != x1 || y0 != y1) {
                                PlotCurves.bpoly(p, (float) x0, (float) y0);
                                PlotCurves.apoly(p, (float) x1, (float) y1);
                                PlotCurves.opoly(p);
                            }
                        }
                    }
                }
            }
            PlotGrfAttrs.grfAttrs(p, TICKS_ID[axis], false, Grf.GRF__LINE);
        }
    }

    private static void push(
            DList a, DList b, List<Boolean> majflags, double val, double at, double at2, boolean major) {
        a.add(val);
        b.add(at);
        a.add(val);
        b.add(at2);
        majflags.add(major);
    }

    /** C's {@code DrawAxis}: draws the curve through the ticks of each axis labelled inside the plotting area. */
    // The loops do not copy arrays; PMD takes their element-by-element reads for copies.
    @SuppressWarnings("PMD.AvoidArrayLoops")
    static void drawAxis(Plot p, TickInfo[] grid, double[] labelat, double[] gap) {
        for (int axis = 0; axis < 2; axis++) {
            int a1 = axis + 1;
            PlotGrfAttrs.grfAttrs(p, AXIS_ID[axis], true, Grf.GRF__LINE);
            if (p.axisValue(AxisAttr.DRAWAXES, a1) != 0 && labelat[axis] != BAD) {
                Frame frame = p.getFrame(FrameSet.AST__CURRENT);
                double bot = frame.getBottom(a1);
                double top = frame.getTop(a1);
                if (bot > top) {
                    double t = bot;
                    bot = top;
                    top = t;
                }
                boolean logticks = p.logTicks(a1);
                double diff = logticks ? 0.0 : gap[axis];
                double[] start = new double[2];
                double[] ticks = grid[axis].ticks;
                for (int tick = 0; tick < ticks.length; tick++) {
                    double value = ticks[tick];
                    if (logticks) {
                        diff = value * (gap[axis] - 1.0);
                    }
                    start[axis] = value;
                    start[1 - axis] = labelat[axis];
                    if (tick == 0) {
                        double udiff = value - bot;
                        if (udiff > diff) {
                            udiff = diff;
                        }
                        if (udiff > 0.0) {
                            PlotCurves.axPlot(p, axis, start, -udiff, true, "astGrid");
                        }
                    }
                    double udiff = value + diff > top ? top - value : diff;
                    if (udiff > 0.0) {
                        PlotCurves.axPlot(p, axis, start, udiff, true, "astGrid");
                    }
                }
                double udiff = top - start[axis];
                if (udiff > diff) {
                    udiff = diff;
                }
                if (udiff > 0.0) {
                    PlotCurves.axPlot(p, axis, start, udiff, true, "astGrid");
                }
            }
            PlotGrfAttrs.grfAttrs(p, AXIS_ID[axis], false, Grf.GRF__LINE);
        }
    }
}
