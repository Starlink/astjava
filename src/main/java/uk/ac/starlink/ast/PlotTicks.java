package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;

/**
 * Where a grid's major tick marks go on each axis, the labels they carry, and the sections of the
 * grid lines through them.
 *
 * <p>Ported from C {@code plot.c} ({@code GridLines}, {@code TickMarks}, {@code GetTicks}, {@code
 * DefGap}, {@code GoodGrid}, {@code Typical}, {@code CountGood}, {@code FindMajTicks}, {@code
 * FindMajTicks2}, {@code Norm1}, {@code Compared}, {@code CheckLabels} and {@code CheckLabels2})
 * with Rust {@code plot/ticks.rs}. C's casts of doubles to {@code int} truncate and saturate as
 * Java's do; the port casts at the same places. {@code TickMarks} changes the current Frame's
 * Format and axis Digits directly, as C's {@code astGetFrame} pointer does, without FrameSet
 * integrity, and puts them back before it returns.
 */
final class PlotTicks {

    /** C's {@code MAJTICKS_MIN}, {@code MAJTICKS_MAX} and {@code MAJTICKS_OPT}. */
    private static final double MAJTICKS_MIN = 6.0;

    private static final double MAJTICKS_MAX = 14.0;
    private static final int MAJTICKS_OPT = 10;

    private static final double BAD = AstObject.AST__BAD;

    private PlotTicks() {}

    /** C's {@code TickInfo}: the tick marks of one axis of a grid. */
    static final class TickInfo {
        /** The axis values of the major ticks. */
        double[] ticks = new double[0];

        /** The axis values of the minor ticks, if given explicitly. */
        double[] minticks = new double[0];

        /** The number of minor tick divisions between major ticks, or the number of explicit minor ticks. */
        int nminor;

        /** The formatted label of each major tick. */
        String[] labels = new String[0];

        /** The start on the other axis of each section of the grid lines, and its length. */
        double[] start = new double[0];

        double[] length = new double[0];

        /** The number of sections. */
        int nsect;

        /** The Format the labels were made with, or null. */
        String fmt;

        /** The gap between major ticks. */
        double gap;

        int nmajor() {
            return ticks.length;
        }
    }

    /** What C's {@code GetTicks} finds on its first call and keeps for the second axis. */
    private static final class TickStatics {
        Mapping map;
        double[][] phys;
        double[] defgaps;
        double[] typval = new double[2];
        double[] width = new double[2];
        int maxticks;
        int mintick;
        int[] ngood;
        boolean bad;
    }

    /** The ticks found for one axis by {@code getTicks}. */
    private static final class Ticks {
        double usedGap;
        double[] major;
        double[] minor;
        int nminor;
    }

    // ------------------------------------------------------------------
    // Sorting and statistics
    // ------------------------------------------------------------------

    /** C's {@code Compared}: increasing, bad values last. */
    static int compared(double a, double b) {
        if (a == b) {
            return 0;
        } else if (a == BAD) {
            return 1;
        } else if (b == BAD) {
            return -1;
        } else if (a > b) {
            return 1;
        } else {
            return -1;
        }
    }

    /** Sorts the first {@code n} elements with {@link #compared}, stably. */
    static void sortBadLast(double[] a, int n) {
        if (n < 2) {
            return;
        }
        double[] tmp = new double[n];
        mergeSort(a, tmp, 0, n);
    }

    private static void mergeSort(double[] a, double[] tmp, int lo, int hi) {
        if (hi - lo < 2) {
            return;
        }
        int mid = (lo + hi) >>> 1;
        mergeSort(a, tmp, lo, mid);
        mergeSort(a, tmp, mid, hi);
        int i = lo;
        int j = mid;
        int k = lo;
        while (i < mid && j < hi) {
            if (compared(a[j], a[i]) < 0) {
                tmp[k++] = a[j++];
            } else {
                tmp[k++] = a[i++];
            }
        }
        System.arraycopy(a, i, tmp, k, mid - i);
        System.arraycopy(a, j, tmp, k + mid - i, hi - j);
        System.arraycopy(tmp, lo, a, lo, hi - lo);
    }

    /** C's {@code CountGood}: the number of values that are not bad. */
    private static int countGood(double[] data) {
        int n = 0;
        for (double v : data) {
            if (v != BAD) {
                n++;
            }
        }
        return n;
    }

    /**
     * C's {@code Typical}: a typical value of the good values of {@code value} between {@code
     * lolim} and {@code hilim}, the mode of a histogram refined recursively, and, in {@code
     * width[0]} if it is not null, the width of the range the values cover.
     */
    static double typical(double[] value, int n, double lolim, double hilim, double[] width) {
        double result = BAD;
        double minval = Double.MAX_VALUE;
        double maxval = -Double.MAX_VALUE;
        int ngood = 0;
        for (int i = 0; i < n; i++) {
            double v = value[i];
            if (v != BAD && v >= lolim && v <= hilim) {
                if (v < minval) {
                    minval = v;
                }
                if (v > maxval) {
                    maxval = v;
                }
                if (ngood == 0) {
                    result = v;
                }
                ngood++;
            }
        }
        double wout = 0.0;
        if (maxval != -Double.MAX_VALUE) {
            wout = maxval - minval;
        }
        if (ngood > 2) {
            int nbin = (ngood + 1) / 2;
            double delta = (maxval - minval) / nbin;
            if (delta > 0.0) {
                int[] hist = new int[nbin];
                double mean = 0.0;
                int nc = 0;
                for (int i = 0; i < n; i++) {
                    double v = value[i];
                    if (v != BAD && v >= lolim && v <= hilim) {
                        mean += v;
                        int ibin = (int) ((v - minval) / delta);
                        if (ibin == nbin) {
                            ibin--;
                        }
                        hist[ibin]++;
                        nc++;
                    }
                }
                mean /= ngood;
                boolean modify = nbin > 4 && (hist[0] + hist[nbin - 1]) < 0.98 * ngood;
                int nonemp = 0;
                int maxcnt = 0;
                int ibin = 0;
                double w0 = nbin >> 1;
                for (int i = 0; i < nbin; i++) {
                    double cnt = hist[i];
                    if (cnt != 0.0) {
                        nonemp++;
                    }
                    if (modify) {
                        double w1 = i * w0;
                        double w2 = (nbin - 1 - i) * w0;
                        double w = w1 < w2 ? w1 : w2;
                        if (w < 1.0) {
                            cnt *= w;
                        }
                    }
                    // C keeps the largest count in an int; its two tests set the same values.
                    if (cnt > maxcnt) {
                        maxcnt = (int) cnt;
                        ibin = i;
                    } else if (cnt == maxcnt
                            && Math.abs(minval + (i - 0.5) * delta - mean)
                                    < Math.abs(minval + (ibin - 0.5) * delta - mean)) {
                        maxcnt = (int) cnt;
                        ibin = i;
                    }
                }
                wout = nonemp * delta;
                if (maxcnt < nc && ibin * delta > 1000.0 * Math.ulp(1.0) * Math.abs(maxval)) {
                    double lo = minval + ibin * delta;
                    result = typical(value, n, lo, lo + delta, null);
                }
            }
        }
        if (width != null) {
            width[0] = wout;
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Finding ticks
    // ------------------------------------------------------------------

    /**
     * C's {@code FindMajTicks2}: tick values at multiples of {@code gap} from {@code centre} that
     * cover the sorted axis values {@code data}, with {@code nfill} extra ticks either side of each
     * gap in their coverage. A gap of zero, or one tiny beside the data, makes the tick indices
     * infinite or huge; the cast saturates and C's {@code int} arithmetic on the results wraps, as
     * Java's does, and the grid reports the error C does.
     */
    private static double[] findMajTicks2(int nfill, double gap, double centre, double[] data, int n) {
        List<Double> ticks = new ArrayList<>();
        int k = (int) Math.floor((data[0] - centre) / gap);
        for (int i = 0; i < nfill; i++) {
            ticks.add(gap * (k - nfill + i) + centre);
        }
        ticks.add(gap * k + centre);
        int klast = k;
        for (int idx = 1; idx < n; idx++) {
            k = (int) Math.floor((data[idx] - centre) / gap);
            int step = k - klast;
            for (int j = 0; j < nfill + 1; j++) {
                if (step > nfill + 2 - j) {
                    ticks.add(gap * (klast + nfill + 1 - j) + centre);
                }
                if (step > nfill - j) {
                    ticks.add(gap * (k - nfill + j) + centre);
                }
            }
            klast = k;
        }
        for (int i = 0; i < nfill; i++) {
            ticks.add(gap * (klast + i + 1) + centre);
        }
        double[] out = new double[ticks.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ticks.get(i);
        }
        return out;
    }

    /**
     * C's {@code GoodGrid}: the physical values on a grid covering the part of the plotting area
     * with valid coordinates, and the fraction of the plotting area it covers. Its grid omits the
     * corners outside a disk; its cell height is measured between two points of one row, so the
     * area is never widened in y.
     *
     * @param frac receives the fraction
     */
    private static double[][] goodGrid(Plot p, double[] frac) {
        int dim = 16;
        int ngood = 0;
        double xmin = 0.0;
        double xmax = 0.0;
        double ymin = 0.0;
        double ymax = 0.0;
        double[][] graph = null;
        double[][] phys = null;
        while (ngood < 4) {
            dim *= 2;
            if (dim >= 512) {
                throw Ast.err(
                        AstException.AST__VSMAL,
                        "astGrid(" + p.astClass() + "): The area of the plot containing usable coordinates on both"
                                + " axes is too small.");
            }
            graph = PlotBorder.graphGrid(dim, true, p.xlo, p.xhi, p.ylo, p.yhi);
            phys = PlotBorder.makeGrid(p, graph, null, false);
            ngood = 0;
            xmin = Double.MAX_VALUE;
            xmax = -Double.MAX_VALUE;
            ymin = Double.MAX_VALUE;
            ymax = -Double.MAX_VALUE;
            int np = graph[0].length;
            for (int j = 0; j < np; j++) {
                if (phys[0][j] != BAD && phys[1][j] != BAD) {
                    double px = graph[0][j];
                    double py = graph[1][j];
                    if (px < xmin) {
                        xmin = px;
                    }
                    if (px > xmax) {
                        xmax = px;
                    }
                    if (py < ymin) {
                        ymin = py;
                    }
                    if (py > ymax) {
                        ymax = py;
                    }
                    ngood++;
                }
            }
        }
        frac[0] = (double) ngood / graph[0].length;
        double dx = graph[0][1] - graph[0][0];
        double dy = graph[1][1] - graph[1][0];
        xmax += dx;
        xmin -= dx;
        ymax += dy;
        ymin -= dy;
        if ((xmax - xmin) < 0.9 * (p.xhi - p.xlo) || (ymax - ymin) < 0.9 * (p.yhi - p.ylo)) {
            double a = (xmax - xmin) / (p.xhi - p.xlo);
            double b = (ymax - ymin) / (p.yhi - p.ylo);
            int d = (int) (dim * (a > b ? a : b));
            if (d < 32) {
                d = 32;
            }
            double[][] graph2 = PlotBorder.graphGrid(d, true, xmin, xmax, ymin, ymax);
            phys = PlotBorder.makeGrid(p, graph2, null, false);
        }
        return phys;
    }

    private static AstException tooSmall(Plot p, int j) {
        return Ast.err(
                AstException.AST__VSMAL,
                "astGrid(" + p.astClass() + "): The range of coordinate values covered by axis " + (j + 1)
                        + " is too small to plot.");
    }

    /**
     * C's {@code DefGap}: the sorted physical values on a grid over the plotting area, a first
     * guess at the gap between major ticks on each axis, and the defaults for LogTicks and
     * LogLabel, which it sets.
     */
    private static TickStatics defGap(Plot p) {
        double[] frac = new double[1];
        double[][] phys = goodGrid(p, frac);
        int psize = phys[0].length;
        double[] gaps = {1.0, 1.0};
        int[] ngood = new int[2];
        boolean inval = false;
        double[][] sorted = {phys[0].clone(), phys[1].clone()};
        for (int j = 0; j < 2; j++) {
            sortBadLast(sorted[j], sorted[j].length);
            ngood[j] = countGood(sorted[j]);
            if (ngood[j] < psize) {
                inval = true;
            }
            if (ngood[j] < MAJTICKS_OPT) {
                throw tooSmall(p, j);
            }
            double minv = sorted[j][0];
            double maxv = sorted[j][ngood[j] - 1];
            boolean logticks;
            if (p.testAxisValue(AxisAttr.LOGTICKS, j + 1)) {
                logticks = p.logTicks(j + 1);
            } else {
                logticks = false;
                if (p.logPlot(j + 1) && minv * maxv > 0.0) {
                    double dran = maxv / minv;
                    if (dran >= 90.0 || dran <= 1.0 / 90.0) {
                        logticks = true;
                    }
                }
                p.setAxisValue(AxisAttr.LOGTICKS, j + 1, logticks ? 1 : 0);
            }
            if (!p.testAxisValue(AxisAttr.LOGLABEL, j + 1)) {
                p.setAxisValue(AxisAttr.LOGLABEL, j + 1, logticks ? 1 : 0);
            }
            if (!logticks) {
                int dk = (int) ((double) ngood[j] / MAJTICKS_OPT);
                double[] qgap = new double[MAJTICKS_OPT];
                int nq = 0;
                int k = dk;
                while (k < ngood[j] && nq < MAJTICKS_OPT) {
                    qgap[nq++] = sorted[j][k] - sorted[j][k - dk];
                    k += dk;
                }
                sortBadLast(qgap, nq);
                gaps[j] = qgap[nq / 2];
                if (gaps[j] <= 0.0) {
                    gaps[j] = (sorted[j][ngood[j] - 1] - sorted[j][0]) / MAJTICKS_OPT;
                    if (gaps[j] <= 0.0) {
                        throw tooSmall(p, j);
                    }
                }
            } else if (maxv * minv <= 0.0) {
                throw Ast.err(
                        AstException.AST__ZERAX,
                        "astGrid(" + p.astClass() + "): The range of coordinate values covered by axis " + (j + 1)
                                + " includes the origin and so logarithmic ticks cannot be produced.");
            } else if (maxv == minv) {
                throw tooSmall(p, j);
            } else {
                int n = (int) (0.5 + MAJTICKS_OPT * Math.sqrt(frac[0]));
                if (n < 5) {
                    n = 5;
                }
                gaps[j] = Math.pow(maxv / minv, 1.0 / (n - 1.0));
            }
        }
        TickStatics s = new TickStatics();
        s.phys = sorted;
        s.defgaps = gaps;
        s.ngood = ngood;
        s.bad = inval;
        s.width = new double[2];
        s.typval = new double[2];
        s.maxticks = (int) (0.5 + MAJTICKS_MAX * Math.sqrt(frac[0]));
        s.mintick = (int) (0.5 + MAJTICKS_MIN * Math.sqrt(frac[0]));
        if (s.mintick < 3) {
            s.mintick = 3;
        }
        if (s.maxticks < 8) {
            s.maxticks = 8;
        }
        if (s.maxticks < s.mintick) {
            s.maxticks = s.mintick;
        }
        return s;
    }

    // The loop does not copy arrays; PMD takes its element-by-element reads for a copy.
    @SuppressWarnings("PMD.AvoidArrayLoops")
    private static TickStatics tickStatics(Plot p) {
        Mapping map = p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        TickStatics s = defGap(p);
        s.map = map;
        for (int i = 0; i < 2; i++) {
            double[] w = new double[1];
            s.typval[i] = typical(s.phys[i], s.ngood[i], -Double.MAX_VALUE, Double.MAX_VALUE, w);
            s.width[i] = w[0];
        }
        return s;
    }

    /**
     * C's {@code Norm1}: puts tick values into the primary domain of the Mapping by transforming
     * them, with the other axis at {@code refval}, to graphics coordinates and back, trying other
     * values of the other axis for those that fail.
     */
    private static void norm1(Mapping map, int axis, double[] vals, double refval, double width) {
        int nv = vals.length;
        double[][] p1 = new double[2][nv];
        System.arraycopy(vals, 0, p1[axis], 0, nv);
        Arrays.fill(p1[1 - axis], refval);
        double[][] p2 = map.transform(p1, nv, false);
        p1 = map.transform(p2, nv, true);
        boolean[] flags = new boolean[nv];
        int nbad = 0;
        for (int i = 0; i < nv; i++) {
            double a = p1[axis][i];
            if (a != BAD) {
                vals[i] = a;
                p1[axis][i] = BAD;
                flags[i] = true;
            } else if (vals[i] != BAD) {
                nbad++;
                p1[axis][i] = vals[i];
            } else {
                flags[i] = true;
            }
        }
        for (int itry = 0; itry < 10; itry++) {
            for (double sign : new double[] {1.0, -1.0}) {
                if (nbad == 0) {
                    continue;
                }
                Arrays.fill(p1[1 - axis], refval + sign * 0.1 * (itry + 1) * width);
                p2 = map.transform(p1, nv, false);
                p1 = map.transform(p2, nv, true);
                nbad = 0;
                for (int i = 0; i < nv; i++) {
                    double a = p1[axis][i];
                    if (a != BAD) {
                        vals[i] = a;
                        flags[i] = true;
                        p1[axis][i] = BAD;
                    } else if (!flags[i]) {
                        nbad++;
                        p1[axis][i] = vals[i];
                    }
                }
            }
        }
    }

    /**
     * C's {@code FindMajTicks}: the major tick values on the 0-based {@code axis} for a gap {@code
     * gap}, placed at multiples of the gap from {@code cen[0]} (found, and returned there, if
     * bad), covering the sorted axis values {@code data}.
     */
    private static double[] findMajTicks(
            Plot p,
            Mapping map,
            int axis,
            double refval,
            double width,
            double gap,
            double[] cen,
            double[] data,
            int n) {
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        double centre;
        if (cen[0] != BAD) {
            centre = cen[0];
        } else {
            centre = frame.centre(axis + 1, data[0], gap);
            cen[0] = centre;
        }
        int nfill = 0;
        double[] ticks = findMajTicks2(nfill, gap, centre, data, n);
        long nticks = ticks.length;
        long linc = -100000L;
        int nsame = 0;
        int useNfill = 0;
        while (nfill < 100) {
            nfill++;
            ticks = findMajTicks2(nfill, gap, centre, data, n);
            long ntnew = ticks.length;
            long inc = ntnew - nticks;
            if (inc == linc) {
                nsame++;
            } else {
                nsame = 0;
                useNfill = nfill;
            }
            if (nsame == 3) {
                ticks = findMajTicks2(useNfill, gap, centre, data, n);
                break;
            }
            linc = inc;
            nticks = ntnew;
        }
        double bot = frame.getBottom(axis + 1);
        double top = frame.getTop(axis + 1);
        if (bot > top) {
            double t = bot;
            bot = top;
            top = t;
        }
        double delta = 0.05 * gap;
        for (int i = 0; i < ticks.length; i++) {
            double r = ticks[i];
            if (r != BAD) {
                if (Math.abs(r - bot) < delta) {
                    ticks[i] = bot + delta;
                } else if (Math.abs(r - top) < delta) {
                    ticks[i] = top - delta;
                } else if (r < bot || r > top) {
                    ticks[i] = BAD;
                }
            }
        }
        norm1(map, axis, ticks, refval, width);
        for (int i = 0; i < ticks.length; i++) {
            double r = ticks[i];
            if (r != BAD) {
                double f = Math.floor(0.5 + (r - centre) / gap);
                r = f * gap + centre;
                if (Math.abs(r) < 1.0e-10 * gap) {
                    r = 0.0;
                }
                ticks[i] = r;
            }
        }
        sortBadLast(ticks, ticks.length);
        // Drop duplicates and bad values; C keeps the first value even if every value is bad.
        int w = 0;
        for (int r = 1; r < ticks.length; r++) {
            if (ticks[r] != BAD && !MappingHelpers.astEquals(ticks[r] - centre, ticks[w] - centre, 1.0e8)) {
                w++;
                ticks[w] = ticks[r];
            }
        }
        return Arrays.copyOf(ticks, w + 1);
    }

    /**
     * C's {@code GetTicks}: the major tick values and gap for the 0-based {@code axis}, the number
     * of minor divisions, and the explicit minor ticks if any, with {@code cen[0]} the tick centre
     * (bad to choose one, returned there).
     */
    private static Ticks getTicks(Plot p, int axis, double[] cen, boolean formatSet, TickStatics statics) {
        String cls = p.astClass();
        double refval = statics.typval[1 - axis];
        double[] major = p.majorTicks[axis];
        Ticks out = new Ticks();
        if (major.length > 0) {
            out.major = major.clone();
            out.minor = p.minorTicks[axis].clone();
            out.nminor = out.minor.length;
            out.usedGap = out.major.length > 1 && out.major[0] != BAD && out.major[1] != BAD
                    ? Math.abs(out.major[1] - out.major[0])
                    : BAD;
            return out;
        }
        boolean logticks = p.logTicks(axis + 1);
        double gap = p.axisValue(logticks ? AxisAttr.LOGGAP : AxisAttr.GAP, axis + 1);
        int ng = statics.ngood[axis];
        double[] data = statics.phys[axis];
        double maxv = data[ng - 1];
        double minv = data[0];
        int nminor = 0;
        double usedGap = 0.0;
        double[] ticks = new double[0];
        if (logticks) {
            double dran = minv != 0.0 ? maxv / minv : 0.0;
            if (dran < 10.0 && dran > 0.1) {
                throw Ast.err(
                        AstException.AST__VSMAL,
                        "astGrid(" + cls + "): Cannot produce logarithmically spaced major tick marks on axis "
                                + (axis + 1) + " since the dynamic range of the axis is too small.");
            }
            boolean findcen = cen[0] == BAD || !formatSet;
            int ilo = 0;
            int ihi = 0;
            double usedCen = 0.0;
            if (gap == BAD) {
                double testGap = statics.defgaps[axis];
                for (int it = 0; it < 10; it++) {
                    double logUsedGap = (int) CMath.roundHalfAway(Math.log10(testGap));
                    if (logUsedGap == 0.0) {
                        logUsedGap = testGap > 1.0 ? 1.0 : -1.0;
                    }
                    nminor = 9;
                    usedGap = Math.pow(10.0, logUsedGap);
                    usedCen = findcen ? logCentre(usedGap, logUsedGap, maxv, minv) : cen[0];
                    int[] r = logRange(usedCen, logUsedGap, minv, maxv);
                    ilo = r[0];
                    ihi = r[1];
                    int nmajor = ihi - ilo + 1;
                    if (nmajor <= 0) {
                        testGap = Math.sqrt(testGap);
                    } else if (nmajor < statics.mintick) {
                        testGap = Math.pow(testGap, (double) nmajor / statics.mintick);
                    } else if (nmajor > statics.maxticks) {
                        testGap = Math.pow(testGap, (double) nmajor / statics.maxticks);
                    } else {
                        break;
                    }
                }
                ilo -= 1;
                ihi += 1;
            } else if (gap == 0.0) {
                throw Ast.err(
                        AstException.AST__ATTIN,
                        "astGrid(" + cls + "): Invalid value zero given for attribute LogGap(" + (axis + 1) + ").");
            } else if (gap < 0.0) {
                throw Ast.err(
                        AstException.AST__ATTIN,
                        "astGrid(" + cls + "): Invalid negative value " + CFormat.format("%f", gap)
                                + " given for attribute LogGap(" + (axis + 1) + ").");
            } else {
                usedGap = gap;
                if (Math.abs(maxv) < Math.abs(minv)) {
                    if (gap > 1.0) {
                        usedGap = 1.0 / gap;
                    }
                } else if (gap < 1.0) {
                    usedGap = 1.0 / gap;
                }
                double logUsedGap = (int) CMath.roundHalfAway(Math.log10(usedGap));
                if (logUsedGap == 0.0) {
                    logUsedGap = gap > 1.0 ? 1.0 : -1.0;
                }
                usedGap = Math.pow(10.0, logUsedGap);
                nminor = 9;
                usedCen = findcen ? logCentre(usedGap, logUsedGap, maxv, minv) : cen[0];
                int[] r = logRange(usedCen, logUsedGap, minv, maxv);
                ilo = r[0];
                ihi = r[1];
                if (ihi - ilo + 1 < 2) {
                    throw Ast.err(
                            AstException.AST__ATTIN,
                            "astGrid(" + cls + "): Unusable value " + CFormat.format("%f", gap)
                                    + " given for attribute LogGap(" + (axis + 1) + ").");
                }
            }
            int count = Math.max(0, ihi - ilo + 1);
            ticks = new double[count];
            for (int i = ilo; i <= ihi; i++) {
                ticks[i - ilo] = usedCen * Math.pow(usedGap, i);
            }
            cen[0] = usedCen;
        } else {
            double cen0 = formatSet ? cen[0] : BAD;
            Frame frame = p.getFrame(FrameSet.AST__CURRENT);
            double width = statics.width[1 - axis];
            Mapping map = statics.map;
            if (gap == BAD) {
                double oldUsedGap = BAD;
                double testGap = statics.defgaps[axis];
                boolean tooLarge = false;
                boolean tooSmall = false;
                int nochange = 0;
                int i = 0;
                while (i < 10) {
                    // C undoes the count of a pass that did not change the gap, but still tests its ticks.
                    boolean counted = true;
                    int[] nt = {Integer.MIN_VALUE};
                    double newUsedGap = frame.gap(axis + 1, testGap, nt);
                    if (nt[0] != Integer.MIN_VALUE) {
                        nminor = nt[0];
                    }
                    if (newUsedGap != usedGap) {
                        nochange = 0;
                        oldUsedGap = usedGap;
                        usedGap = newUsedGap;
                        cen[0] = cen0;
                        ticks = findMajTicks(p, map, axis, refval, width, usedGap, cen, data, ng);
                    } else if (nochange < 25) {
                        nochange++;
                        counted = false;
                    } else {
                        throw Ast.err(
                                AstException.AST__VSMAL,
                                "astGrid(" + cls + "): Cannot produce enough major tick marks on axis " + (axis + 1)
                                        + " using the current axis format (\"" + frame.rawFormat(axis + 1) + "\").");
                    }
                    int nmajor = ticks.length;
                    if (nmajor == 0) {
                        testGap *= 0.5;
                        tooLarge = true;
                        tooSmall = false;
                    } else if (nmajor < statics.mintick) {
                        if (tooSmall) {
                            break;
                        }
                        testGap *= (double) nmajor / statics.mintick;
                        tooLarge = true;
                        tooSmall = false;
                    } else if (nmajor > statics.maxticks) {
                        if (tooLarge) {
                            usedGap = oldUsedGap;
                            cen[0] = cen0;
                            ticks = findMajTicks(p, map, axis, refval, width, usedGap, cen, data, ng);
                            break;
                        }
                        testGap *= (double) nmajor / statics.maxticks;
                        tooSmall = true;
                        tooLarge = false;
                    } else {
                        break;
                    }
                    if (counted) {
                        i++;
                    }
                }
            } else {
                int[] nt = {Integer.MIN_VALUE};
                usedGap = frame.gap(axis + 1, gap, nt);
                if (nt[0] != Integer.MIN_VALUE) {
                    nminor = nt[0];
                }
                cen[0] = cen0;
                ticks = findMajTicks(p, map, axis, refval, width, usedGap, cen, data, ng);
            }
        }
        if (ticks.length == 0) {
            throw Ast.err(AstException.AST__GRFER, "astGrid(" + cls + "): Cannot find any usable tick mark values. ");
        }
        out.usedGap = usedGap;
        out.major = ticks;
        out.minor = new double[0];
        out.nminor = nminor;
        return out;
    }

    /** The index range of logarithmic ticks covering the axis for a gap. */
    private static int[] logRange(double usedCen, double logUsedGap, double minv, double maxv) {
        double lo = Math.log10(minv / usedCen) / logUsedGap;
        double hi = Math.log10(maxv / usedCen) / logUsedGap;
        if (logUsedGap > 0.0) {
            return new int[] {(int) Math.floor(lo), (int) Math.ceil(hi)};
        }
        return new int[] {(int) Math.ceil(lo), (int) Math.floor(hi)};
    }

    /** The centre of logarithmic ticks for a gap. */
    private static double logCentre(double usedGap, double logUsedGap, double maxv, double minv) {
        double c = Math.pow(usedGap, (int) (0.5 * Math.log10(maxv * minv) / logUsedGap));
        return maxv < 0.0 ? -c : c;
    }

    // ------------------------------------------------------------------
    // Labels
    // ------------------------------------------------------------------

    /** The label of a tick value after normalising with the other axis at {@code refval}. */
    private static String label(Frame frame, int axis, double tick, double refval) {
        double[] val = new double[2];
        val[axis] = tick;
        val[1 - axis] = refval;
        frame.norm(val);
        // The text is raw (its escape sequences are kept) because PlotGrid.grid has called
        // Escapes.beginKeep; a caller outside a grid would get the text with them removed.
        return frame.format(axis + 1, val[axis]);
    }

    /**
     * C's {@code CheckLabels}: the labels of the tick values {@code ticks} on the 0-based {@code
     * axis}, formatted after normalising with the other axis at {@code refval}, or null if two
     * adjacent labels are the same (unless {@code force}).
     */
    private static String[] checkLabels(Plot p, int axis, double[] ticks, boolean force, double refval) {
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        String[] labels = new String[ticks.length];
        for (int i = 0; i < ticks.length; i++) {
            String l = label(frame, axis, ticks[i], refval);
            if (!force && i > 0 && labels[i - 1].equals(l)) {
                return null;
            }
            labels[i] = l;
        }
        return labels;
    }

    /**
     * C's {@code CheckLabels2}: the labels of {@code ticks} formatted now, or null if any is longer
     * than the same label in {@code old}.
     */
    private static String[] checkLabels2(Plot p, int axis, double[] ticks, String[] old, double refval) {
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        String[] labels = new String[ticks.length];
        for (int i = 0; i < ticks.length; i++) {
            String l = label(frame, axis, ticks[i], refval);
            if (l.length() > old[i].length()) {
                return null;
            }
            labels[i] = l;
        }
        return labels;
    }

    /**
     * C's {@code TickMarks}: the tick marks and labels of the 0-based {@code axis}, with {@code
     * cen[0]} the tick centre (bad to choose one) and {@code gap[0]} the gap, both returned.
     */
    private static TickInfo tickMarks(Plot p, int axis, double[] cen, double[] gap, TickStatics statics) {
        final int maxfld = 10;
        int a1 = axis + 1;
        Frame fr = p.getFrame(FrameSet.AST__CURRENT);
        boolean fmtset = fr.testFormat(a1);
        String format0 = fmtset ? fr.rawFormat(a1) : null;
        boolean axDigSet0 = fr.testDigits(a1);
        int axDig0 = axDigSet0 ? fr.getDigits(a1) : 0;
        try {
            return tickMarks1(p, fr, axis, cen, gap, statics, fmtset, maxfld);
        } finally {
            if (format0 != null) {
                fr.setFormat(a1, format0);
            } else {
                fr.clearFormat(a1);
            }
            if (axDigSet0) {
                fr.setDigits(a1, axDig0);
            } else {
                fr.clearDigits(a1);
            }
        }
    }

    private static TickInfo tickMarks1(
            Plot p, Frame fr, int axis, double[] cen, double[] gap, TickStatics statics, boolean fmtset, int maxfld) {
        int a1 = axis + 1;
        Ticks t = getTicks(p, axis, cen, fmtset, statics);
        double[] ticks = t.major;
        int nminor = t.nminor;
        double refval = statics.typval[1 - axis];
        String oldFormat = null;
        if (p.axisValue(AxisAttr.LOGLABEL, a1) != 0 && p.escape() && PlotGrfAttrs.gCap(p, Grf.GRF__SCALES, 1)) {
            if (fmtset) {
                oldFormat = fr.rawFormat(a1);
            }
            fr.setFormat(a1, "%&g");
            // Raw for the same reason: PlotGrid.grid has called Escapes.beginKeep.
            String text = fr.format(a1, 1.0e4);
            FieldSplit split = fr.fields(a1, "%&g", text, maxfld);
            boolean ok = split.count() == 2 && split.length(0) == 2 && text.startsWith("10", split.start(0));
            if (!ok) {
                if (oldFormat != null) {
                    fr.setFormat(a1, oldFormat);
                } else {
                    fr.clearFormat(a1);
                }
            }
        }
        boolean digset = false;
        if (fmtset) {
            String fmt = fr.rawFormat(a1);
            digset = true;
            int a = 0;
            int off;
            while ((off = fmt.indexOf('.', a)) >= 0) {
                a = off + 1;
                if (a < fmt.length() && fmt.charAt(a) == '*') {
                    digset = false;
                    break;
                }
            }
        }
        String[] labels = new String[0];
        String usedFmt = null;
        boolean ok = false;
        boolean frameDigitsSet = fr.testDigits(a1) || fr.testDigits();
        if (digset || frameDigitsSet) {
            String[] l = checkLabels(p, axis, ticks, true, refval);
            if (l != null) {
                labels = l;
                ok = true;
            }
            usedFmt = fr.rawFormat(a1);
        } else {
            String[] oldlabels = checkLabels(p, axis, ticks, true, refval);
            int botDigits = 1;
            int start = fr.getDigits() - 1;
            for (int digits = start; digits > 0; digits--) {
                fr.setDigits(a1, digits);
                String[] newlabels = checkLabels2(p, axis, ticks, oldlabels, refval);
                if (newlabels == null) {
                    botDigits = digits + 1;
                    break;
                }
                oldlabels = newlabels;
            }
            for (int digits = botDigits; digits < 1000; digits++) {
                fr.setDigits(a1, digits);
                String[] l = checkLabels(p, axis, ticks, false, refval);
                if (l != null) {
                    labels = l;
                    ok = true;
                    usedFmt = fr.rawFormat(a1);
                    break;
                }
            }
            fr.clearDigits(a1);
        }
        if (!ok) {
            String cls = fr.astClass();
            throw Ast.err(
                    AstException.AST__PLFMT,
                    fmtset
                            ? "astGrid(" + p.astClass() + "): No numerical labels can be produced for axis " + a1
                                    + " using the supplied " + cls + " format string '" + fr.rawFormat(a1) + "'."
                            : "astGrid(" + p.astClass() + "): No suitable format can be found to produce numerical"
                                    + " labels for axis " + a1 + " of a " + cls + ".");
        }
        gap[0] = t.usedGap;
        // Supplied minor tick values keep their count, which DrawTicks reads from the list.
        if (t.minor.length == 0 && p.testAxisValue(AxisAttr.MINTICK, a1)) {
            nminor = (int) p.axisValue(AxisAttr.MINTICK, a1);
        }
        TickInfo info = new TickInfo();
        info.ticks = ticks;
        info.minticks = t.minor;
        info.nminor = nminor;
        info.labels = labels;
        info.fmt = usedFmt;
        info.gap = t.usedGap;
        return info;
    }

    /**
     * C's {@code GridLines}: the major ticks on each axis of a grid, their labels, and the sections
     * of the grid lines through them, with {@code cen} and {@code gap} the tick centres and gaps
     * (bad to choose them, returned).
     *
     * @param invalid receives whether any part of the plotting area has invalid coordinates
     */
    static TickInfo[] gridLines(Plot p, double[] cen, double[] gap, boolean[] invalid) {
        TickStatics statics = tickStatics(p);
        double[] c0 = {cen[0]};
        double[] g0 = {gap[0]};
        TickInfo info0 = tickMarks(p, 0, c0, g0, statics);
        cen[0] = c0[0];
        gap[0] = g0[0];
        boolean lt0 = p.logTicks(1);
        double[] c1 = {cen[1]};
        double[] g1 = {gap[1]};
        TickInfo info1 = tickMarks(p, 1, c1, g1, statics);
        cen[1] = c1[0];
        gap[1] = g1[0];
        boolean lt1 = p.logTicks(2);
        boolean[] logticks = {lt0, lt1};
        Frame frame = p.getFrame(FrameSet.AST__CURRENT);
        for (int j = 0; j < 2; j++) {
            double bot = frame.getBottom(2 - j);
            double top = frame.getTop(2 - j);
            if (bot > top) {
                double t = bot;
                bot = top;
                top = t;
            }
            TickInfo other = j == 0 ? info1 : info0;
            double[] ticks = other.ticks.clone();
            int nticks = ticks.length;
            double g = gap[1 - j];
            List<Double> starts = new ArrayList<>();
            List<Double> lengths = new ArrayList<>();
            int nsect = -1;
            if (logticks[0] || logticks[1]) {
                double s;
                double end;
                if (logticks[1 - j]) {
                    s = clamp(ticks[0] / g, bot, top);
                    end = clamp(ticks[nticks - 1] * g, bot, top);
                } else {
                    s = clamp(ticks[0] - g, bot, top);
                    end = clamp(ticks[nticks - 1] + g, bot, top);
                }
                starts.add(s);
                lengths.add(end - s);
            } else {
                int i = 0;
                while (i < nticks) {
                    double start = ticks[i];
                    i++;
                    while (i < nticks && (ticks[i] - ticks[i - 1]) < 1.5 * g) {
                        i++;
                    }
                    double length = ticks[i - 1] - start;
                    start -= g;
                    length += 2.0 * g;
                    double end = start + length;
                    start = clamp(start, bot, top);
                    starts.add(start);
                    lengths.add(clamp(end, bot, top) - start);
                }
                nsect = starts.size();
            }
            TickInfo target = j == 0 ? info0 : info1;
            target.start = toArray(starts);
            target.length = toArray(lengths);
            // Where either axis has logarithmic ticks C sets the section count of axis 1 for both
            // axes, leaving that of axis 2 at zero.
            if (nsect >= 0) {
                target.nsect = nsect;
            } else {
                info0.nsect = 1;
            }
        }
        invalid[0] = statics.bad;
        return new TickInfo[] {info0, info1};
    }

    private static double clamp(double v, double bot, double top) {
        double m = bot > v ? bot : v;
        return top < m ? top : m;
    }

    private static double[] toArray(List<Double> list) {
        double[] out = new double[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }
}
