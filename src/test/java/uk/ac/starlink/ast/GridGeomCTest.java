package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.RecordingGrf;

/**
 * The geometry of every grid line a Plot draws, checked against the Mapping: a translation of C's
 * {@code ast_tester/testgridgeom.c} through Rust's {@code test_gridgeom.rs}.
 *
 * <p>Each row of {@code fixtures/plot/geometry.txt} is drawn as {@code testgrid.c} draws it, with
 * {@code Border=0} (the border follows the edge of the valid region, not a grid line), into a
 * backend that records every polyline, and the polylines are judged against the Plot's own
 * Mapping, so the checks hold on every platform however the curves are segmented.
 *
 * <p>Check A: every drawn segment lies on a grid line. Both ends of each segment at least {@code
 * TINY} Tol long are mapped into the current Frame. For each axis in turn the segment is assumed to
 * lie on the line along which that axis is constant; the line's value is read from the end whose
 * value agrees better with the value at the midpoint of the segment. The line is sampled at {@code
 * NSUB + 1} values of the other axis between the ends, the samples are mapped back to graphics
 * coordinates, and the first and last must land within {@code RTRIP} Tol of the ends or the
 * hypothesis is dropped. The residual is the distance from the midpoint of the segment to the
 * polyline through the samples, where a sub-chord more than five times the median and longer than
 * {@code TINY} Tol is a jump in the mapping, such as the gap between two HPX facets, measured to its
 * ends instead. The smaller residual of the two hypotheses must not exceed {@code KRES} Tol.
 *
 * <p>Check B: every grid line is drawn where it is visible, when the Plot's Grid attribute is on.
 * The values found by check A are clustered into lines on each axis; a cluster is a line when its
 * own segments within a single polyline add up to at least a couple of major tick lengths and, when
 * the Plot's Gap for the axis is known and its ticks are linear, when its value is a multiple of that
 * gap. Each line is sampled at {@code NCOV} values of the other axis over the range seen in the
 * plotting area, and every sample inside the graphics box must have a segment of the same line
 * within {@code KCOV} Tol of it; samples next to a jump in the mapping or on a boundary of the
 * projection are not counted. A run of uncovered samples longer than {@code KRUN} Tol is a gap, and
 * every multiple of the gap strictly between the lowest and highest line on an axis of which a
 * couple of tick lengths would be visible must also be a line.
 *
 * <p>Tol is the Plot's Tol attribute times the larger side of the graphics box. {@code Crv} accepts a
 * lateral deviation of up to Tol/sqrt(2), the largest legitimate residual seen over every
 * projection WcsMap supports is 0.46 Tol, and a straight line across a gap in the sky scores from
 * 0.8 Tol upwards, so {@code KRES} is 0.75.
 *
 * <p>Divergences from the C: one test runs every row, in parallel, and names the rows that fail at
 * their level, where C runs one ctest per row; the used {@code Grid}, {@code Gap} and {@code
 * LogTicks} are read from the Plot after the grid, as C reads them; the {@code GRIDGEOM_DROP} and
 * {@code GRIDGEOM_HOP} self-tests are the tests {@code droppingTheLongestPolylineIsSeen} and {@code
 * aChordAcrossAnInvalidRegionFailsCheckA}; {@code GRIDGEOM_DEBUG} is not ported.
 */
class GridGeomCTest {

    /** Sub-samples of the true curve between the ends of a segment. */
    private static final int NSUB = 8;

    /** Largest acceptable residual, in units of Tol. */
    private static final double KRES = 0.75;

    /** Segments shorter than this, in units of Tol, are not checked. */
    private static final double TINY = 0.25;

    /** Largest acceptable round-trip error of a segment end, in units of Tol. */
    private static final double RTRIP = 0.25;

    /** Samples along each grid line in check B. */
    private static final int NCOV = 3000;

    /** A sample is covered by a segment of its line within this, in units of Tol. */
    private static final double KCOV = 2.0;

    /** A run of uncovered samples longer than this, in units of Tol, is a gap. */
    private static final double KRUN = 3.0;

    /** A cluster is a line when one polyline of its own holds at least the larger of KLINE Tol and KTICK default major tick lengths. */
    private static final double KLINE = 5.0;

    private static final double KTICK = 2.5;

    /** Detail lines kept before the summary. */
    private static final int MAXDETAIL = 12;

    private static final double DD2R = Math.PI / 180.0;

    private static final double BAD = AstObject.AST__BAD;

    /** Which checks may fail a row of {@code geometry.txt}. */
    private enum Level {
        /** Check A or check B failing fails the row. */
        GATE,
        /** Only check A fails the row; check B is reported. */
        RESIDUAL,
        /** Nothing fails the row; for a row with a known, open defect. */
        REPORT
    }

    /** One row of {@code geometry.txt}. */
    private static final class Row {
        final String name;
        final String head;
        final String attr;
        final String fattr;
        final double[] pbox;
        final Level level;

        Row(String name, String head, String attr, String fattr, double[] pbox, Level level) {
            this.name = name;
            this.head = head;
            this.attr = attr;
            this.fattr = fattr;
            this.pbox = pbox;
            this.level = level;
        }
    }

    private static List<Row> geometryRows() {
        List<Row> rows = new ArrayList<>();
        for (String line : CValues.lines(Fixtures.read("plot/geometry.txt"))) {
            if (line.startsWith("#") || line.indexOf('|') < 0) {
                continue;
            }
            String[] f = line.split("\\|", -1);
            for (int i = 0; i < f.length; i++) {
                f[i] = f[i].trim();
            }
            double[] pbox = null;
            if (!f[4].isEmpty()) {
                String[] v = CValues.splitWhitespace(f[4]);
                pbox = new double[] {
                    Double.parseDouble(v[0]),
                    Double.parseDouble(v[1]),
                    Double.parseDouble(v[2]),
                    Double.parseDouble(v[3])
                };
            }
            Level level;
            switch (f[5]) {
                case "gate":
                    level = Level.GATE;
                    break;
                case "residual":
                    level = Level.RESIDUAL;
                    break;
                case "report":
                    level = Level.REPORT;
                    break;
                default:
                    throw new IllegalStateException(f[0] + ": level " + f[5]);
            }
            rows.add(new Row(f[0], f[1], f[2], f[3], pbox, level));
        }
        return rows;
    }

    private static Row row(String name) {
        for (Row r : geometryRows()) {
            if (r.name.equals(name)) {
                return r;
            }
        }
        throw new IllegalStateException("no row " + name);
    }

    // ------------------------------------------------------------------
    // The record of what was drawn
    // ------------------------------------------------------------------

    /** C's {@code Record}: the polylines drawn. */
    private static final class Record {
        double[] x = new double[0];
        double[] y = new double[0];
        /** The first vertex of each polyline, and one past the last. */
        final List<Integer> start = new ArrayList<>(Arrays.asList(0));

        int npoly() {
            return start.size() - 1;
        }

        int nv() {
            return x.length;
        }

        /** Appends a polyline; one of no vertices is not recorded. */
        void add(double[] px, double[] py) {
            if (px.length == 0) {
                return;
            }
            int before = x.length;
            x = Arrays.copyOf(x, before + px.length);
            y = Arrays.copyOf(y, before + px.length);
            System.arraycopy(px, 0, x, before, px.length);
            System.arraycopy(py, 0, y, before, py.length);
            start.add(x.length);
        }

        static Record fromGrf(RecordingGrf grf) {
            Record rec = new Record();
            for (double[][] poly : grf.polylines()) {
                rec.add(poly[0], poly[1]);
            }
            return rec;
        }

        /** C's {@code DropLongest}: removes the longest polyline. */
        void dropLongest() {
            double best = -1.0;
            int drop = -1;
            for (int p = 0; p < npoly(); p++) {
                double len = 0.0;
                for (int k = start.get(p); k < Math.max(start.get(p + 1) - 1, 0); k++) {
                    len += Math.hypot(x[k + 1] - x[k], y[k + 1] - y[k]);
                }
                if (len > best) {
                    best = len;
                    drop = p;
                }
            }
            if (drop < 0) {
                return;
            }
            int from = start.get(drop);
            int to = start.get(drop + 1);
            int n = to - from;
            double[] nx = new double[x.length - n];
            double[] ny = new double[x.length - n];
            System.arraycopy(x, 0, nx, 0, from);
            System.arraycopy(x, to, nx, from, x.length - to);
            System.arraycopy(y, 0, ny, 0, from);
            System.arraycopy(y, to, ny, from, y.length - to);
            x = nx;
            y = ny;
            for (int p = drop; p < npoly(); p++) {
                start.set(p, start.get(p + 1) - n);
            }
            start.subList(start.size() - 1, start.size()).clear();
        }
    }

    /** C's {@code Classify}: what is known about each segment after check A. */
    private static final class Classify {
        int[] a;
        int[] b;
        int[] poly;
        /** The constant axis (0 or 1), or -1. */
        int[] axis;

        double[] value;
        double[] residual;
        double[] length;

        int nseg() {
            return a.length;
        }
    }

    /** C's {@code Stats}: counts and extremes reported in the summary line. */
    private static final class Outcome {
        double tol;
        double tolg;
        double linemin;
        int nseg;
        int nclass;
        int ntiny;
        int nunmap;
        int nsing;
        int namb;
        int nflag;
        double maxres;
        boolean grid;
        final int[] nlines = new int[2];
        int ngap;
        double worst;
        int nmissing;
        final List<String> details = new ArrayList<>();
        int ndetail;

        void detail(String line) {
            if (ndetail < MAXDETAIL) {
                details.add(line);
            }
            ndetail++;
        }

        String summary() {
            return String.format(
                    Locale.ROOT,
                    "tol=%s seg=%d class=%d tiny=%d unmapped=%d singular=%d ambig=%d maxres=%.2ftol flagged=%d |"
                            + " grid=%d lines=%d/%d gaps=%d worst=%.1ftol missing=%d",
                    tol,
                    nseg,
                    nclass,
                    ntiny,
                    nunmap,
                    nsing,
                    namb,
                    maxres / tolg,
                    nflag,
                    grid ? 1 : 0,
                    nlines[0],
                    nlines[1],
                    ngap,
                    worst / tolg,
                    nmissing);
        }

        boolean failsAt(Level level) {
            return ((level == Level.GATE || level == Level.RESIDUAL) && nflag > 0)
                    || (level == Level.GATE && (ngap > 0 || nmissing > 0));
        }
    }

    /** C's {@code ChordDist}: the distance from a point to a chord, including its ends. */
    private static double chordDist(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = 0.0;
        if (len2 > 0.0) {
            t = ((px - ax) * dx + (py - ay) * dy) / len2;
            t = Math.min(Math.max(t, 0.0), 1.0);
        }
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }

    /**
     * C's {@code InjectHop}: adds a straight line between two current Frame positions, given in
     * degrees as {@code {lon0, lat0, lon1, lat1}}, to the record.
     */
    private static void injectHop(Plot plot, Record rec, double[] spec) {
        double[] w1 = {spec[0] * DD2R, spec[2] * DD2R};
        double[] w2 = {spec[1] * DD2R, spec[3] * DD2R};
        double[][] g = plot.tran2(2, w1, w2, false);
        if (g[0][0] == BAD || g[0][1] == BAD) {
            throw new IllegalStateException("a hop end has no graphics position");
        }
        rec.add(new double[] {(float) g[0][0], (float) g[0][1]}, new double[] {(float) g[1][0], (float) g[1][1]});
    }

    /** The median of a sample, as C takes it: the middle element of the sorted values. */
    private static double median(double[] values, int n) {
        double[] v = Arrays.copyOf(values, n);
        Arrays.sort(v);
        return v[n / 2];
    }

    /** C's {@code CheckResidual}: check A. Fills the classification and the outcome's counts. */
    private static Classify checkResidual(Plot plot, Record r, Outcome st) {
        double tolg = st.tolg;
        int per = 2 * (NSUB + 1);
        Classify cls = new Classify();
        List<int[]> segs = new ArrayList<>();
        for (int p = 0; p < r.npoly(); p++) {
            for (int k = r.start.get(p); k < Math.max(r.start.get(p + 1) - 1, 0); k++) {
                segs.add(new int[] {k, k + 1, p});
            }
        }
        int nseg = segs.size();
        cls.a = new int[nseg];
        cls.b = new int[nseg];
        cls.poly = new int[nseg];
        for (int s = 0; s < nseg; s++) {
            cls.a[s] = segs.get(s)[0];
            cls.b[s] = segs.get(s)[1];
            cls.poly[s] = segs.get(s)[2];
        }
        cls.axis = new int[nseg];
        Arrays.fill(cls.axis, -1);
        cls.value = new double[nseg];
        cls.residual = new double[nseg];
        Arrays.fill(cls.residual, -1.0);
        cls.length = new double[nseg];
        st.nseg = nseg;

        // Current Frame coordinates of every vertex and of every midpoint.
        double[][] c = plot.tran2(r.x.length, r.x, r.y, true);
        double[] c1 = c[0];
        double[] c2 = c[1];
        double[] mx = new double[nseg];
        double[] my = new double[nseg];
        for (int s = 0; s < nseg; s++) {
            mx[s] = 0.5 * (r.x[cls.a[s]] + r.x[cls.b[s]]);
            my[s] = 0.5 * (r.y[cls.a[s]] + r.y[cls.b[s]]);
        }
        double[][] m = plot.tran2(nseg, mx, my, true);
        double[] m1 = m[0];
        double[] m2 = m[1];

        // For each segment and each hypothesis, the samples of the true curve.
        double[] s1 = new double[nseg * per];
        double[] s2 = new double[nseg * per];
        Arrays.fill(s1, BAD);
        Arrays.fill(s2, BAD);
        double[] gcand = new double[2 * nseg];
        for (int s = 0; s < nseg; s++) {
            int a = cls.a[s];
            int b = cls.b[s];
            cls.length[s] = Math.hypot(r.x[b] - r.x[a], r.y[b] - r.y[a]);
            if (cls.length[s] < TINY * tolg) {
                st.ntiny++;
                continue;
            }
            if (c1[a] == BAD || c2[a] == BAD || c1[b] == BAD || c2[b] == BAD) {
                st.nunmap++;
                continue;
            }
            double[][] cc = {{c1[a], c1[b]}, {c2[a], c2[b]}};
            for (int hyp = 0; hyp < 2; hyp++) {
                int cax = hyp;
                int vax = 1 - hyp;
                double gm = cax == 0 ? m1[s] : m2[s];
                double g;
                if (gm == BAD) {
                    g = cc[cax][0] + 0.5 * plot.axDistance(cax + 1, cc[cax][0], cc[cax][1]);
                } else if (Math.abs(plot.axDistance(cax + 1, cc[cax][0], gm))
                        <= Math.abs(plot.axDistance(cax + 1, cc[cax][1], gm))) {
                    g = cc[cax][0];
                } else {
                    g = cc[cax][1];
                }
                gcand[2 * s + hyp] = g;
                double v0 = cc[vax][0];
                double dv = plot.axDistance(vax + 1, cc[vax][0], cc[vax][1]);
                int base = s * per + hyp * (NSUB + 1);
                for (int i = 0; i <= NSUB; i++) {
                    double[] inp = new double[2];
                    inp[cax] = g;
                    inp[vax] = v0 + dv * ((double) i / NSUB);
                    s1[base + i] = inp[0];
                    s2[base + i] = inp[1];
                }
            }
        }
        double[][] gg = plot.tran2(s1.length, s1, s2, false);
        double[] gx = gg[0];
        double[] gy = gg[1];

        // Judge each segment.
        for (int s = 0; s < nseg; s++) {
            int a = cls.a[s];
            int b = cls.b[s];
            if (s1[s * per] == BAD && s1[s * per + NSUB + 1] == BAD) {
                continue;
            }
            double[] res = {-1.0, -1.0};
            int nvalid = 0;
            for (int hyp = 0; hyp < 2; hyp++) {
                int base = s * per + hyp * (NSUB + 1);
                // The ends must round-trip, or the frame coordinates there are degenerate.
                if (gx[base] == BAD || gx[base + NSUB] == BAD) {
                    continue;
                }
                double rt = Math.hypot(gx[base] - r.x[a], gy[base] - r.y[a]);
                double rtB = Math.hypot(gx[base + NSUB] - r.x[b], gy[base + NSUB] - r.y[b]);
                if (rtB > rt) {
                    rt = rtB;
                }
                if (rt > RTRIP * tolg) {
                    continue;
                }
                nvalid++;
                // The sampled curve as a polyline; sub-chords that are jumps, or that end at a bad
                // sample, are measured to their ends only.
                double[] cl = new double[NSUB];
                Arrays.fill(cl, -1.0);
                double[] srt = new double[NSUB];
                int nsrt = 0;
                for (int i = 0; i < NSUB; i++) {
                    if (gx[base + i] != BAD && gx[base + i + 1] != BAD) {
                        cl[i] = Math.hypot(gx[base + i + 1] - gx[base + i], gy[base + i + 1] - gy[base + i]);
                        srt[nsrt++] = cl[i];
                    }
                }
                // With no good sub-chord at all the curve leaves the valid region right after each
                // end, and the midpoint is measured to the ends.
                double med = nsrt == 0 ? 0.0 : median(srt, nsrt);
                double resH = 1.0e30;
                for (int i = 0; i < NSUB; i++) {
                    boolean bad = cl[i] < 0.0 || (cl[i] > 5.0 * med && cl[i] > TINY * tolg);
                    if (bad) {
                        if (gx[base + i] != BAD) {
                            double d = Math.hypot(mx[s] - gx[base + i], my[s] - gy[base + i]);
                            if (d < resH) {
                                resH = d;
                            }
                        }
                        if (gx[base + i + 1] != BAD) {
                            double d = Math.hypot(mx[s] - gx[base + i + 1], my[s] - gy[base + i + 1]);
                            if (d < resH) {
                                resH = d;
                            }
                        }
                    } else {
                        double d =
                                chordDist(mx[s], my[s], gx[base + i], gy[base + i], gx[base + i + 1], gy[base + i + 1]);
                        if (d < resH) {
                            resH = d;
                        }
                    }
                }
                res[hyp] = resH;
            }
            if (nvalid == 0) {
                st.nsing++;
                continue;
            }

            // The better hypothesis; when both fit, the axis that changes less.
            int best;
            if (res[0] >= 0.0 && res[1] >= 0.0 && res[0] <= KRES * tolg && res[1] <= KRES * tolg) {
                double da = Math.abs(plot.axDistance(1, c1[a], c1[b]));
                double db = Math.abs(plot.axDistance(2, c2[a], c2[b]));
                best = da <= db ? 0 : 1;
            } else if (res[0] < 0.0) {
                best = 1;
            } else if (res[1] < 0.0 || res[0] <= res[1]) {
                // C's two cases: the second hypothesis dropped, or the first with the smaller residual.
                best = 0;
            } else {
                best = 1;
            }
            if (res[best] < 0.0) {
                st.nsing++;
                continue;
            }
            st.nclass++;
            cls.residual[s] = res[best];
            cls.axis[s] = best;
            double[] inp = new double[2];
            inp[best] = gcand[2 * s + best];
            plot.norm(inp);
            cls.value[s] = inp[best];
            if (res[best] > st.maxres) {
                st.maxres = res[best];
            }

            // A segment along which both axes change comparably lies on neither line: its residual
            // counts but it does not vote for a line.
            double[] cb = best == 0 ? c1 : c2;
            double[] co = best == 0 ? c2 : c1;
            double da = Math.abs(plot.axDistance(best + 1, cb[a], cb[b]));
            double db = Math.abs(plot.axDistance(2 - best, co[a], co[b]));
            if (da > 0.1 * db) {
                st.namb++;
                cls.axis[s] = -1;
            }

            if (res[best] > KRES * tolg) {
                st.nflag++;
                String formatted = plot.format(best + 1, cls.value[s]);
                st.detail(String.format(
                        Locale.ROOT,
                        "seg (%.4f,%.4f)-(%.4f,%.4f) len=%.2f tol: residual %.2f tol (axis %d = %s)",
                        r.x[a],
                        r.y[a],
                        r.x[b],
                        r.y[b],
                        cls.length[s] / tolg,
                        res[best] / tolg,
                        best + 1,
                        formatted));
            }
        }
        return cls;
    }

    /**
     * C's {@code PropagateLines}: gives every segment without a line the line of the nearest segment
     * with one in the same polyline, so that a whole drawn polyline counts towards its line's
     * coverage.
     */
    private static void propagateLines(Classify cls) {
        int nseg = cls.nseg();
        for (int s = 0; s < nseg; s++) {
            if (cls.axis[s] >= 0) {
                continue;
            }
            // Search outwards from the segment until both directions have left its polyline, taking
            // the first classified segment met.
            int lo = s - 1;
            int hi = s + 1;
            while ((lo >= 0 && cls.poly[lo] == cls.poly[s]) || (hi < nseg && cls.poly[hi] == cls.poly[s])) {
                int q = -1;
                if (lo >= 0 && cls.poly[lo] == cls.poly[s]) {
                    if (cls.axis[lo] >= 0) {
                        q = lo;
                    }
                    lo--;
                }
                if (q < 0 && hi < nseg && cls.poly[hi] == cls.poly[s]) {
                    if (cls.axis[hi] >= 0) {
                        q = hi;
                    }
                    hi++;
                }
                if (q >= 0) {
                    cls.axis[s] = cls.axis[q];
                    cls.value[s] = cls.value[q];
                    break;
                }
            }
        }
    }

    /** C's {@code Buckets}: a bucket grid over the plotting area for finding nearby segments. */
    private static final class Buckets {
        final int nx;
        final int ny;
        final double x0;
        final double y0;
        final double cell;
        /** The segments whose bounding box overlaps each cell. */
        final List<List<Integer>> items = new ArrayList<>();

        Buckets(int nx, int ny, double x0, double y0, double cell) {
            this.nx = nx;
            this.ny = ny;
            this.x0 = x0;
            this.y0 = y0;
            this.cell = cell;
        }

        /**
         * The cells covering {@code [lo, hi]} along an axis, clamped to the grid, as {@code {first,
         * last}}. C clamps the lower cell up to the first and the upper cell down to the last, each
         * on its own, so a span wholly outside the grid covers no cell (first &gt; last).
         */
        int[] range(double lo, double hi, double origin, int n) {
            double a = Math.max(Math.floor((lo - origin) / cell), 0.0);
            double b = Math.min(Math.floor((hi - origin) / cell), n - 1.0);
            if (a > b) {
                return new int[] {1, 0};
            }
            return new int[] {(int) a, (int) b};
        }

        /** C's {@code BuildBuckets}: sorts every segment into the cells its bounding box overlaps. */
        static Buckets build(Record r, Classify cls, double x0, double y0, double w, double h, double cell) {
            int nx = (int) (w / cell) + 2;
            int ny = (int) (h / cell) + 2;
            Buckets bk = new Buckets(nx, ny, x0, y0, cell);
            for (int i = 0; i < nx * ny; i++) {
                bk.items.add(new ArrayList<>());
            }
            for (int s = 0; s < cls.nseg(); s++) {
                double ax = r.x[cls.a[s]];
                double ay = r.y[cls.a[s]];
                double bx = r.x[cls.b[s]];
                double by = r.y[cls.b[s]];
                int[] ry = bk.range(Math.min(ay, by), Math.max(ay, by), y0, ny);
                int[] rx = bk.range(Math.min(ax, bx), Math.max(ax, bx), x0, nx);
                for (int iy = ry[0]; iy <= ry[1]; iy++) {
                    for (int ix = rx[0]; ix <= rx[1]; ix++) {
                        bk.items.get(iy * nx + ix).add(s);
                    }
                }
            }
            return bk;
        }

        /**
         * C's {@code NearestOwn}: the distance from a point to the nearest segment of the given line
         * within {@code reach} of it, or {@code reach} itself if there is none.
         */
        double nearestOwn(
                Record r,
                Classify cls,
                Plot plot,
                int axis,
                double value,
                double ctol,
                double px,
                double py,
                double reach) {
            double best = reach;
            int[] ry = range(py - reach, py + reach, y0, ny);
            int[] rx = range(px - reach, px + reach, x0, nx);
            for (int iy = ry[0]; iy <= ry[1]; iy++) {
                for (int ix = rx[0]; ix <= rx[1]; ix++) {
                    for (int s : items.get(iy * nx + ix)) {
                        if (cls.axis[s] != axis) {
                            continue;
                        }
                        if (Math.abs(plot.axDistance(axis + 1, cls.value[s], value)) > ctol) {
                            continue;
                        }
                        double d = chordDist(px, py, r.x[cls.a[s]], r.y[cls.a[s]], r.x[cls.b[s]], r.y[cls.b[s]]);
                        if (d < best) {
                            best = d;
                        }
                    }
                }
            }
            return best;
        }
    }

    /**
     * A graphics coordinate of the range grid: {@code lo} plus the box side {@code side} times the
     * index {@code i} of {@code ng}, as C computes it with the side and the index in single
     * precision and the division in double.
     */
    private static double rangeGridCoordinate(double lo, float side, int i, int ng) {
        return lo + (side * i) / (ng - 1.0);
    }

    /** C's {@code Inside}: whether a sample is inside the graphics box by a margin of 1.5 Tol. */
    private static boolean inside(double x, double y, double[] gbox, double tolg) {
        return x != BAD
                && y != BAD
                && x > gbox[0] + 1.5 * tolg
                && x < gbox[2] - 1.5 * tolg
                && y > gbox[1] + 1.5 * tolg
                && y < gbox[3] - 1.5 * tolg;
    }

    /**
     * C's {@code SampleLine}: samples the line {@code axis = value} at {@code NCOV} values of the
     * other axis between {@code lo} and {@code hi}, mapped to graphics coordinates.
     *
     * @return the graphics positions, {@code {x, y}}
     */
    private static double[][] sampleLine(Plot plot, int axis, double value, double lo, double hi) {
        double[] w1 = new double[NCOV];
        double[] w2 = new double[NCOV];
        for (int k = 0; k < NCOV; k++) {
            double[] inp = new double[2];
            inp[axis] = value;
            inp[1 - axis] = lo + (hi - lo) * (k + 0.5) / NCOV;
            w1[k] = inp[0];
            w2[k] = inp[1];
        }
        return plot.tran2(NCOV, w1, w2, false);
    }

    /** C's {@code CheckCoverage}: check B. Needs the classification as check A left it. */
    // The loops do not copy arrays; PMD takes their element-by-element reads for copies.
    @SuppressWarnings("PMD.AvoidArrayLoops")
    private static void checkCoverage(Plot plot, Record r, Classify cls, Outcome st, double[] gbox, PlotUsed used) {
        double tolg = st.tolg;
        double linemin = st.linemin;
        propagateLines(cls);
        Frame current = plot.getFrame(FrameSet.AST__CURRENT);
        boolean issky = current instanceof SkyFrame;
        int latax = issky ? ((SkyFrame) current).getLatAxis() : 0;

        // The box sides as C has them: differences of the single-precision box.
        float w32 = (float) gbox[2] - (float) gbox[0];
        float h32 = (float) gbox[3] - (float) gbox[1];
        double wf = w32;
        double hf = h32;

        // The range of each axis over the plotting area.
        double[] lo = {1.0e300, 1.0e300};
        double[] hi = {-1.0e300, -1.0e300};
        int ngr = 61;
        double[] bx = new double[ngr * ngr];
        double[] by = new double[ngr * ngr];
        int n = 0;
        for (int i = 0; i < ngr; i++) {
            for (int j = 0; j < ngr; j++) {
                bx[n] = rangeGridCoordinate(gbox[0], w32, i, ngr);
                by[n++] = rangeGridCoordinate(gbox[1], h32, j, ngr);
            }
        }
        double[][] a = plot.tran2(ngr * ngr, bx, by, true);
        for (int q = 0; q < ngr * ngr; q++) {
            if (a[0][q] == BAD || a[1][q] == BAD) {
                continue;
            }
            double[] inp = {a[0][q], a[1][q]};
            if (issky) {
                plot.norm(inp);
            }
            for (int ax = 0; ax < 2; ax++) {
                if (inp[ax] < lo[ax]) {
                    lo[ax] = inp[ax];
                }
                if (inp[ax] > hi[ax]) {
                    hi[ax] = inp[ax];
                }
            }
        }
        if (issky) {
            int lonax = 3 - latax;
            if (hi[lonax - 1] - lo[lonax - 1] > Math.PI) {
                lo[lonax - 1] = 0.0;
                hi[lonax - 1] = 2.0 * Math.PI;
            }
            if (lo[latax - 1] < -Math.PI / 2) {
                lo[latax - 1] = -Math.PI / 2;
            }
            if (hi[latax - 1] > Math.PI / 2) {
                hi[latax - 1] = Math.PI / 2;
            }
        }

        Buckets bk = Buckets.build(
                r,
                cls,
                gbox[0] - 2.0 * tolg,
                gbox[1] - 2.0 * tolg,
                wf + 4.0 * tolg,
                hf + 4.0 * tolg,
                Math.max(KCOV * tolg, wf / 400.0));

        for (int axis = 0; axis < 2; axis++) {
            int other = 1 - axis;

            // Cluster the values of the segments on this axis into lines.
            double[] vals = new double[cls.nseg()];
            int nvals = 0;
            for (int s = 0; s < cls.nseg(); s++) {
                if (cls.axis[s] == axis) {
                    vals[nvals++] = cls.value[s];
                }
            }
            if (nvals == 0) {
                continue;
            }
            vals = Arrays.copyOf(vals, nvals);
            Arrays.sort(vals);
            double span = vals[nvals - 1] - vals[0];
            double ctol = span > 0.0 ? 1.0e-3 * span : 1.0;
            List<Double> reps = new ArrayList<>();
            int first = 0;
            for (int i = 1; i <= nvals; i++) {
                if (i == nvals || vals[i] - vals[i - 1] > ctol) {
                    reps.add(vals[(first + i) / 2]);
                    first = i;
                }
            }
            int ii = 0;
            while (ii < reps.size()) {
                int j = ii + 1;
                while (j < reps.size()) {
                    if (Math.abs(plot.axDistance(axis + 1, reps.get(ii), reps.get(j))) < ctol) {
                        reps.set(j, reps.get(reps.size() - 1));
                        reps.remove(reps.size() - 1);
                    } else {
                        j++;
                    }
                }
                ii++;
            }
            int nreps = reps.size();

            // Support of each cluster: total, and the most within one polyline.
            double[] rlen = new double[nreps];
            double[] rmax = new double[nreps];
            int[] ci = new int[cls.nseg()];
            Arrays.fill(ci, -1);
            for (int s = 0; s < cls.nseg(); s++) {
                if (cls.axis[s] != axis) {
                    continue;
                }
                for (int i = 0; i < nreps; i++) {
                    if (Math.abs(plot.axDistance(axis + 1, reps.get(i), cls.value[s])) <= ctol) {
                        ci[s] = i;
                        rlen[i] += cls.length[s];
                        break;
                    }
                }
            }
            for (int i = 0; i < nreps; i++) {
                double[] own = new double[r.npoly()];
                for (int s = 0; s < cls.nseg(); s++) {
                    if (ci[s] == i) {
                        own[cls.poly[s]] += cls.length[s];
                    }
                }
                for (double o : own) {
                    if (o > rmax[i]) {
                        rmax[i] = o;
                    }
                }
            }

            // The gap the Plot used, when its ticks on this axis are linear.
            double gap = used.logTicks[axis] != 0 ? 0.0 : used.gap[axis];

            // A line has enough support within one polyline and sits at a multiple of the gap.
            boolean[] isline = new boolean[nreps];
            double vmin = 1.0e300;
            double vmax = -1.0e300;
            for (int i = 0; i < nreps; i++) {
                isline[i] = rmax[i] >= linemin;
                if (gap > 0.0) {
                    double ratio = reps.get(i) / gap;
                    if (Math.abs(ratio - Math.floor(ratio + 0.5)) * gap > ctol) {
                        isline[i] = false;
                    }
                }
                if (isline[i]) {
                    st.nlines[axis]++;
                    if (reps.get(i) < vmin) {
                        vmin = reps.get(i);
                    }
                    if (reps.get(i) > vmax) {
                        vmax = reps.get(i);
                    }
                }
            }

            // Every multiple of the gap strictly between the outermost lines should be a line, if
            // enough of it would be visible.
            if (gap > 0.0 && vmax > vmin && !(issky && axis + 1 != latax && vmax - vmin > Math.PI)) {
                long n0 = (long) Math.ceil(vmin / gap + 0.5);
                long n1 = (long) Math.floor(vmax / gap - 0.5);
                if (n1 - n0 > 400) {
                    n1 = n0 + 400;
                }
                for (long nn = n0; nn <= n1; nn++) {
                    double val = nn * gap;
                    boolean found = false;
                    for (int i = 0; i < nreps; i++) {
                        if (isline[i] && Math.abs(plot.axDistance(axis + 1, reps.get(i), val)) <= ctol) {
                            found = true;
                            break;
                        }
                    }
                    if (found) {
                        continue;
                    }
                    double[][] g = sampleLine(plot, axis, val, lo[other], hi[other]);
                    double vislen = 0.0;
                    int nvis = 0;
                    int prev = -1;
                    for (int k = 0; k < NCOV; k++) {
                        if (!inside(g[0][k], g[1][k], gbox, tolg)) {
                            continue;
                        }
                        nvis++;
                        if (prev >= 0 && prev == k - 1) {
                            vislen += Math.hypot(g[0][k] - g[0][prev], g[1][k] - g[1][prev]);
                        }
                        prev = k;
                    }
                    if (nvis > 20 && vislen >= linemin) {
                        st.nmissing++;
                        String formatted = plot.format(axis + 1, val);
                        st.detail(String.format(
                                Locale.ROOT,
                                "line axis %d = %s lies between drawn lines and %.0f tol of it would be visible,"
                                        + " but it is not drawn",
                                axis + 1,
                                formatted,
                                vislen / tolg));
                    }
                }
            }

            // Coverage of each line by its own segments.
            for (int i = 0; i < nreps; i++) {
                if (!isline[i]) {
                    continue;
                }
                double rep = reps.get(i);
                double[][] g = sampleLine(plot, axis, rep, lo[other], hi[other]);
                double[] gx = g[0];
                double[] gy = g[1];
                boolean[] good = new boolean[NCOV];
                for (int k = 0; k < NCOV; k++) {
                    good[k] = gx[k] != BAD && gy[k] != BAD;
                }
                double[] stp = new double[NCOV];
                int nstp = 0;
                for (int k = 1; k < NCOV; k++) {
                    if (good[k] && good[k - 1]) {
                        stp[nstp++] = Math.hypot(gx[k] - gx[k - 1], gy[k] - gy[k - 1]);
                    }
                }
                double med = nstp == 0 ? 0.0 : median(stp, nstp);
                int njump = 0;

                // Samples on a boundary of the projection. With a tiny offset either side of the
                // line, the two points map far apart on a face edge (the Plot drew the line on
                // whichever face its own samples fell) or one of them is bad. With an offset that
                // moves about KCOV Tol, one of them is bad when the line runs along a limb, where the
                // Plot can only draw fragments.
                double eps2 = med > 0.0 ? KCOV * tolg * ((hi[other] - lo[other]) / NCOV) / med : 0.0;
                for (int j = 0; j < 2; j++) {
                    double eps = j == 0 ? 1.0e-6 : eps2;
                    if (eps <= 0.0) {
                        continue;
                    }
                    double[][] p1 = sampleLine(plot, axis, rep - eps, lo[other], hi[other]);
                    double[][] p2 = sampleLine(plot, axis, rep + eps, lo[other], hi[other]);
                    for (int k = 0; k < NCOV; k++) {
                        if (!good[k]) {
                            continue;
                        }
                        if (p1[0][k] == BAD
                                || p2[0][k] == BAD
                                || (j == 0
                                        && med > 0.0
                                        && Math.hypot(p1[0][k] - p2[0][k], p1[1][k] - p2[1][k]) > 5.0 * med)) {
                            good[k] = false;
                            njump++;
                        }
                    }
                }

                int nunc = 0;
                int nin = 0;
                double run = 0.0;
                double lrun = 0.0;
                double lx = 0.0;
                double ly = 0.0;
                boolean inrun = false;
                for (int k = 0; k < NCOV; k++) {
                    boolean isInside = good[k] && inside(gx[k], gy[k], gbox, tolg);
                    boolean jump = isInside
                            && med > 0.0
                            && ((k > 0 && good[k - 1] && Math.hypot(gx[k] - gx[k - 1], gy[k] - gy[k - 1]) > 5.0 * med)
                                    || (k < NCOV - 1
                                            && good[k + 1]
                                            && Math.hypot(gx[k + 1] - gx[k], gy[k + 1] - gy[k]) > 5.0 * med));
                    if (jump) {
                        njump++;
                        isInside = false;
                    }
                    if (isInside) {
                        double dmin = bk.nearestOwn(r, cls, plot, axis, rep, ctol, gx[k], gy[k], 4.0 * KCOV * tolg);
                        nin++;
                        if (dmin > KCOV * tolg) {
                            nunc++;
                            if (inrun) {
                                run += Math.hypot(gx[k] - lx, gy[k] - ly);
                            }
                            inrun = true;
                            lx = gx[k];
                            ly = gy[k];
                            continue;
                        }
                    }
                    if (inrun) {
                        if (run > lrun) {
                            lrun = run;
                        }
                        run = 0.0;
                        inrun = false;
                    }
                }
                if (inrun && run > lrun) {
                    lrun = run;
                }
                if (lrun > KRUN * tolg) {
                    st.ngap++;
                    if (lrun > st.worst) {
                        st.worst = lrun;
                    }
                    String formatted = plot.format(axis + 1, rep);
                    st.detail(String.format(
                            Locale.ROOT,
                            "line axis %d = %s (drawn %.0f tol): %d of %d visible samples uncovered (%d at"
                                    + " boundaries skipped), longest run %.1f tol",
                            axis + 1,
                            formatted,
                            rlen[i] / tolg,
                            nunc,
                            nin,
                            njump,
                            lrun / tolg));
                }
            }
        }
    }

    /**
     * C's {@code main}: draws the grid of a row and checks it. With {@code dropLongest} the longest
     * polyline is removed from the record first; with {@code hop} a straight line between the two
     * current Frame positions it gives in degrees is added.
     *
     * @return the outcome
     * @throws IllegalStateException with the reason if the row cannot be checked
     */
    private static Outcome checkRow(Row row, boolean dropLongest, double[] hop) {
        Plot plot = GridFixtures.fixturePlot(row.head, row.attr, row.fattr, row.pbox);
        plot.set("Border=0");
        RecordingGrf grf = new RecordingGrf();
        plot.setGrf(grf);
        try {
            plot.grid();
        } catch (AstException e) {
            throw new IllegalStateException("an error was reported while drawing the grid: " + e.getMessage(), e);
        }
        Record rec = Record.fromGrf(grf);
        if (rec.nv() < 2) {
            throw new IllegalStateException("the grid drew nothing");
        }
        Outcome st = new Outcome();
        st.tol = plot.getTol();
        double[] gbox = {plot.xlo, plot.ylo, plot.xhi, plot.yhi};
        double w = (float) gbox[2] - (float) gbox[0];
        double h = (float) gbox[3] - (float) gbox[1];
        double side = w > h ? w : h;
        st.tolg = st.tol * side;
        st.linemin = KLINE * st.tolg;
        if (KTICK * 0.015 * side > st.linemin) {
            st.linemin = KTICK * 0.015 * side;
        }
        PlotUsed used = plot.usedValues();
        st.grid = used.grid != 0;
        if (dropLongest) {
            rec.dropLongest();
        }
        if (hop != null) {
            injectHop(plot, rec, hop);
        }
        try {
            Classify cls = checkResidual(plot, rec, st);
            if (st.grid) {
                checkCoverage(plot, rec, cls, st, gbox, used);
            }
        } catch (AstException e) {
            throw new IllegalStateException("an error was reported while checking the grid: " + e.getMessage(), e);
        }
        return st;
    }

    // ------------------------------------------------------------------
    // The tests
    // ------------------------------------------------------------------

    /**
     * Check B must see a polyline that is not drawn: with the longest polyline removed from the
     * record, a line has an uncovered run or a gap multiple has no line ({@code GRIDGEOM_DROP}).
     * It is not seen if another polyline covers the same curve, as one does for {@code hpx}, whose
     * longest polyline is the equator.
     */
    @Test
    void droppingTheLongestPolylineIsSeen() {
        for (String name : new String[] {"car3", "hpx-oblique-fk5", "tsc", "zpx"}) {
            Outcome outcome = checkRow(row(name), true, null);
            assertTrue(
                    outcome.ngap + outcome.nmissing > 0,
                    name + ": dropping a polyline is not seen (" + outcome.summary() + ")");
        }
    }

    /** A span of the bucket grid's axis is clamped as C clamps it. */
    @Test
    void aSpanOutsideTheBucketGridCoversNoCell() {
        Buckets bk = new Buckets(10, 10, 0.0, 0.0, 1.0);
        int[] r = bk.range(-5.0, -3.0, 0.0, 10);
        assertTrue(r[0] > r[1]);
        r = bk.range(12.0, 15.0, 0.0, 10);
        assertTrue(r[0] > r[1]);
        assertEquals(Arrays.toString(new int[] {0, 2}), Arrays.toString(bk.range(-1.0, 2.5, 0.0, 10)));
        assertEquals(Arrays.toString(new int[] {7, 9}), Arrays.toString(bk.range(7.5, 30.0, 0.0, 10)));
    }

    /**
     * A graphics position of the range grid is computed as C computes it: the box side times the
     * index in single precision, then divided in double.
     */
    @Test
    void theRangeGridIsSampledInCPrecision() {
        float side = 0.9f - 0.1f;
        int i = 0;
        for (int k = 1; k < 61 && i == 0; k++) {
            if (side * k != (double) side * k) {
                i = k;
            }
        }
        assertTrue(i > 0, "an index at which the single-precision product rounds");
        assertEquals(0.1 + (side * i) / 60.0, rangeGridCoordinate(0.1, side, i, 61));
        assertNotEquals(0.1 + (double) side * i / 60.0, rangeGridCoordinate(0.1, side, i, 61));
    }

    /**
     * Check A must fail a chord whose curve leaves the valid region between its ends: on the oblique
     * COP header a chord between Galactic (80, -50) and (160, -50) crosses the invalid cap of the
     * projection, so a sample of the parallel between the ends has no graphics position ({@code
     * GRIDGEOM_HOP}).
     */
    @Test
    void aChordAcrossAnInvalidRegionFailsCheckA() {
        Row row = row("cop-oblique-galactic");
        Plot plot = GridFixtures.fixturePlot(row.head, row.attr, row.fattr, row.pbox);
        double[] lon = new double[7];
        double[] lat = new double[7];
        for (int k = 1; k <= 7; k++) {
            lon[k - 1] = (80.0 + 10.0 * k) * DD2R;
            lat[k - 1] = -50.0 * DD2R;
        }
        double[][] g = plot.tran2(7, lon, lat, false);
        assertTrue(
                Arrays.stream(g[0]).anyMatch(v -> v == BAD),
                "the parallel between the hop's ends stays in the valid region");
        Outcome outcome = checkRow(row, false, new double[] {80.0, -50.0, 160.0, -50.0});
        assertTrue(outcome.nflag > 0, "the chord across the cap is not flagged (" + outcome.summary() + ")");
    }

    /**
     * Every drawn segment lies on its grid line within 0.75 Tol (check A), and every grid line is
     * drawn where it is visible (check B), for every row of {@code geometry.txt}, each judged at its
     * own level.
     */
    @Test
    void everyGridLineLiesOnItsCurveAndIsDrawnWhereVisible() {
        List<Row> rows = geometryRows();
        // The fixture at the pin has 146 data rows; a short read must not pass.
        assertEquals(146, rows.size());
        List<String> failures = IntStream.range(0, rows.size())
                .parallel()
                .mapToObj(i -> {
                    Row r = rows.get(i);
                    try {
                        Outcome outcome = checkRow(r, false, null);
                        return outcome.failsAt(r.level)
                                ? r.name + ": " + outcome.summary() + "\n" + String.join("\n", outcome.details)
                                : "";
                    } catch (IllegalStateException e) {
                        return r.name + ": " + e.getMessage();
                    }
                })
                .filter(f -> !f.isEmpty())
                .collect(Collectors.toList());
        assertTrue(
                failures.isEmpty(),
                failures.size() + " of " + rows.size() + " rows fail:\n" + String.join("\n", failures));
    }
}
