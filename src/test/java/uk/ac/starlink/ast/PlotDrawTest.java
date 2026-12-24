package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.Graphics;
import java.awt.geom.Rectangle2D;
import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.LogGrf;
import uk.ac.starlink.ast.grf.SvgGrf;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * The curves, borders and text a Plot draws, checked call for call against the C library: a
 * translation of the parts of Rust {@code tests/test_plot_draw.rs} for {@code astGridLine}, {@code
 * astBorder} and {@code astText}. The expected call logs and SVG are {@code oracle/plot_curve.json},
 * {@code plot_border.json} and {@code plot_text.json}, converted from the output of the probes of
 * the same names run against the C library at {@code 51123135}, the SVG from a build whose {@code
 * grf_log.c} uses PGPLOT's colours. Each case is drawn twice, from copies of the Plot, through a
 * {@link LogGrf} and an {@link SvgGrf}.
 */
class PlotDrawTest {

    private static final JsonNode CURVE = ProbeData.load("plot_curve").get("CASES");

    private static final JsonNode BORDER = ProbeData.load("plot_border");

    private static final JsonNode TEXT = ProbeData.load("plot_text").get("CASES");

    private static final JsonNode METHODS = ProbeData.load("plot_methods");

    private static final JsonNode TICK_VALUES =
            ProbeData.load("plot_tick_values").get("CASES");

    private static final double[] SQUARE = {0.0, 0.0, 10.0, 10.0};

    private static final float[] UNIT_BOX = {0.1f, 0.1f, 0.9f, 0.9f};

    // ------------------------------------------------------------------
    // Building the Plots
    // ------------------------------------------------------------------

    /** A FrameSet read from a header of the C fixtures through a FitsChan with attributes {@code fattr}. */
    static AstObject readHead(String rel, String fattr) {
        FitsChan fc = new FitsChan();
        if (!fattr.isEmpty()) {
            fc.set(fattr);
        }
        for (String line : CValues.lines(Fixtures.read(rel))) {
            fc.putFits(line, false);
        }
        fc.clear("Card");
        return fc.read();
    }

    static float[] floats(JsonNode n) {
        float[] f = new float[n.size()];
        for (int i = 0; i < f.length; i++) {
            f[i] = (float) n.get(i).doubleValue();
        }
        return f;
    }

    static double[] doubles(JsonNode n) {
        double[] d = new double[n.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = ProbeData.toDouble(n.get(i));
        }
        return d;
    }

    /** A Plot of a header under {@code wcsconv/inputs}, or of a 2-D Frame. */
    private static Plot plotOf(JsonNode head, float[] gbox, double[] pbox) {
        Frame frame = head.isNull() ? new Frame(2) : (Frame) readHead("wcsconv/inputs/" + head.textValue(), "");
        return new Plot(frame, gbox, pbox);
    }

    private static Plot plotOf(float[] gbox, double[] pbox) {
        return new Plot(new Frame(2), gbox, pbox);
    }

    /** The graphics box {@code testgrid.c} uses for a plot box, computed in single precision as C does. */
    static float[] testgridGbox(double[] pbox) {
        float[] gbox = {0.1f, 0.1f, 0.9f, 0.9f};
        float asp = (float) ((pbox[3] - pbox[1]) / (pbox[2] - pbox[0]));
        if (!(asp >= 0.05f && asp <= 20.0f)) {
            asp = 1.0f;
        }
        if (asp > 1.0f) {
            float delta = 0.5f * ((gbox[2] - gbox[0]) - (gbox[3] - gbox[1]) / asp);
            gbox[2] -= delta;
            gbox[0] += delta;
        } else {
            float delta = 0.5f * ((gbox[3] - gbox[1]) - asp * (gbox[2] - gbox[0]));
            gbox[3] -= delta;
            gbox[1] += delta;
        }
        return gbox;
    }

    /** The plot box {@code testgrid.c} uses when a case gives none: the pixel grid of the header. */
    static double[] naxisBox(String header) {
        int naxis1 = 100;
        int naxis2 = 100;
        for (String line : CValues.lines(header)) {
            if (line.startsWith("NAXIS1  =")) {
                naxis1 = Integer.parseInt(CValues.splitWhitespace(line.substring(10))[0]);
            }
            if (line.startsWith("NAXIS2  =")) {
                naxis2 = Integer.parseInt(CValues.splitWhitespace(line.substring(10))[0]);
            }
        }
        return new double[] {0.5, 0.5, naxis1 + 0.5, naxis2 + 0.5};
    }

    /** The Plot of a row of {@code fixtures/plot/cases.txt}, as {@code testgrid.c} builds it, or null. */
    static Plot gridCasePlot(String name) {
        String[] f = null;
        for (String line : CValues.lines(Fixtures.read("plot/cases.txt"))) {
            if (line.startsWith("#") || line.indexOf('|') < 0) {
                continue;
            }
            String[] fields = line.split("\\|", -1);
            for (int i = 0; i < fields.length; i++) {
                fields[i] = fields[i].trim();
            }
            if (fields[0].equals(name)) {
                f = fields;
                break;
            }
        }
        if (f != null) {
            String head = f[1].substring(f[1].lastIndexOf('/') + 1);
            String rel = "wcsconv/inputs/" + head;
            double[] pbox = naxisBox(Fixtures.read(rel));
            if (!f[4].isEmpty()) {
                String[] v = CValues.splitWhitespace(f[4]);
                for (int i = 0; i < 4; i++) {
                    pbox[i] = Double.parseDouble(v[i]);
                }
            }
            Plot plot = new Plot((Frame) readHead(rel, f[3]), testgridGbox(pbox), pbox);
            plot.setTitle("A FITS test");
            if (!f[2].isEmpty()) {
                plot.set(f[2]);
            }
            return plot;
        }
        return null;
    }

    /** The car3 grid-test Plot with a 3-D current Frame: a CmpFrame of its sky Frame and a 1-D Frame. */
    static Plot car3ThreeD() {
        Plot plot = gridCasePlot("car3");
        Frame sky = plot.getFrame(FrameSet.AST__CURRENT);
        CmpFrame cube = new CmpFrame(sky, new Frame(1));
        PermMap pm = new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {0.0});
        plot.addFrame(FrameSet.AST__CURRENT, pm, cube);
        return plot;
    }

    /** The names of the Plots whose current Frame is a Moc, which is not ported. */
    private static final List<String> MOC_PLOTS = Collections.singletonList("region_moc");

    /** The Plot of a {@code region_*} case, built as {@code plot_border_probe} builds it. */
    static Plot regionPlot(String name) {
        double[] pbox = {0.0, 0.0, 10.0, 10.0};
        Region reg;
        switch (name) {
            case "region_circle":
                reg = new Circle(new Frame(2), 1, new double[] {5.0, 5.0}, new double[] {3.0}, null);
                break;
            case "region_sky_circle":
                reg = new Circle(icrs(), 1, new double[] {1.0, 0.5}, new double[] {0.05}, null);
                pbox = new double[] {0.9, 0.4, 1.1, 0.6};
                break;
            case "region_box":
                reg = new Box(new Frame(2), 1, new double[] {2.0, 3.0}, new double[] {7.0, 6.0}, null);
                break;
            case "region_or_disjoint":
                reg = new CmpRegion(
                        new Circle(new Frame(2), 1, new double[] {3.0, 3.0}, new double[] {1.5}, null),
                        new Circle(new Frame(2), 1, new double[] {7.0, 7.0}, new double[] {1.5}, null),
                        CmpRegion.AST__OR);
                break;
            case "region_neg_circle":
                reg = new Circle(new Frame(2), 1, new double[] {5.0, 5.0}, new double[] {3.0}, null);
                reg.negate();
                break;
            case "region_prism":
                reg = new Prism(
                        new Interval(new Frame(1), new double[] {2.0}, new double[] {8.0}, null),
                        new Interval(new Frame(1), new double[] {3.0}, new double[] {7.0}, null));
                break;
            case "region_ellipse":
                reg = new Ellipse(
                        new Frame(2), 1, new double[] {5.0, 5.0}, new double[] {3.0, 1.5}, new double[] {0.5}, null);
                break;
            case "region_polygon":
                reg = new Polygon(
                        new Frame(2),
                        7,
                        new double[] {2.0, 5.0, 8.0, 9.5, 8.0, 5.0, 2.6},
                        new double[] {2.0, 0.5, 2.0, 5.0, 8.0, 7.4, 5.0},
                        null);
                break;
            case "region_gal_circle":
                reg = new Circle(icrs(), 1, new double[] {1.0, 0.5}, new double[] {0.05}, null);
                reg.set("System=Galactic");
                pbox = new double[] {2.78, -0.42, 2.94, -0.27};
                break;
            default:
                throw new IllegalArgumentException("no region Plot " + name);
        }
        return new Plot(reg, UNIT_BOX, pbox);
    }

    private static SkyFrame icrs() {
        SkyFrame sky = new SkyFrame();
        sky.setSystem("ICRS");
        return sky;
    }

    /** The Plot of a border case. */
    private static Plot borderPlot(String name) {
        switch (name) {
            case "frame":
                return plotOf(UNIT_BOX, SQUARE);
            case "frame_log":
                Plot log = plotOf(UNIT_BOX, new double[] {1.0, 0.0, 1000.0, 10.0});
                log.set("LogPlot(1)=1");
                return log;
            case "frame_styles":
                Plot styled = plotOf(UNIT_BOX, SQUARE);
                styled.set("Width(border)=2,Colour(border)=4,Style(border)=3");
                return styled;
            case "car3_3d":
                return car3ThreeD();
            default:
                Plot plot = gridCasePlot(name);
                assertNotNull(plot, "no Plot " + name);
                return plot;
        }
    }

    // ------------------------------------------------------------------
    // Drawing and comparing
    // ------------------------------------------------------------------

    static Plot copyOf(Plot plot) {
        return (Plot) plot.copy();
    }

    /** The call log and SVG of drawing with {@code draw}, each on its own copy of the Plot. */
    static String[] logAndSvg(Plot plot, Consumer<Plot> draw) {
        StringWriter log = new StringWriter();
        try (LogGrf grf = new LogGrf(log)) {
            Plot p = copyOf(plot);
            p.setGrf(grf);
            draw.accept(p);
        }
        StringWriter svg = new StringWriter();
        try (SvgGrf grf = new SvgGrf(svg, 720, 540, true, false)) {
            Plot p = copyOf(plot);
            p.setGrf(grf);
            draw.accept(p);
        }
        return new String[] {log.toString(), svg.toString()};
    }

    static String logOf(Plot plot, Consumer<Plot> draw) {
        StringWriter log = new StringWriter();
        try (LogGrf grf = new LogGrf(log)) {
            plot.setGrf(grf);
            draw.accept(plot);
        }
        return log.toString();
    }

    /** The 64-bit FNV-1a hash of a text, as the probes record the SVG of a long drawing. */
    static BigInteger fnv1a(String text) {
        long h = 0xcbf29ce484222325L;
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            h ^= b & 0xffL;
            h *= 0x100000001b3L;
        }
        return new BigInteger(Long.toUnsignedString(h));
    }

    static String firstDifference(String got, String want) {
        String[] g = got.split("\n", -1);
        String[] w = want.split("\n", -1);
        for (int i = 0; i < Math.min(g.length, w.length); i++) {
            if (!g[i].equals(w[i])) {
                return "line " + (i + 1) + ": got " + shorten(g[i]) + ", C gives " + shorten(w[i]);
            }
        }
        return g.length + " lines, C gives " + w.length;
    }

    private static String shorten(String s) {
        return '"' + (s.length() > 160 ? s.substring(0, 160) : s) + '"';
    }

    /** Adds any difference between a drawing and C's to {@code failures}. */
    private static void compare(String name, String[] drawn, String wantLog, JsonNode wantSvg, List<String> failures) {
        if (!drawn[0].equals(wantLog)) {
            failures.add(name + ": log " + firstDifference(drawn[0], wantLog));
        }
        if ("Text".equals(wantSvg.get("variant").textValue())) {
            String want = wantSvg.get("value").textValue();
            if (!drawn[1].equals(want)) {
                failures.add(name + ": SVG " + firstDifference(drawn[1], want));
            }
        } else if (!fnv1a(drawn[1]).equals(wantSvg.get("value").bigIntegerValue())) {
            failures.add(name + ": SVG differs from C's, whose hash is recorded");
        }
    }

    private static void assertNoFailures(List<String> failures) {
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    // ------------------------------------------------------------------
    // astGridLine
    // ------------------------------------------------------------------

    @Test
    void gridLinesMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : CURVE) {
            Plot plot = plotOf(c.get("head"), floats(c.get("gbox")), doubles(c.get("pbox")));
            if (!c.get("attr").textValue().isEmpty()) {
                plot.set(c.get("attr").textValue());
            }
            String[] drawn = logAndSvg(plot, p -> {
                for (JsonNode line : c.get("lines")) {
                    p.gridLine(
                            line.get(0).intValue(),
                            doubles(line.get(1)),
                            line.get(2).doubleValue());
                }
            });
            compare(c.get("name").textValue(), drawn, c.get("log").textValue(), c.get("svg"), failures);
        }
        assertNoFailures(failures);
    }

    @Test
    void drawGridLineRejectsAnInvalidAxis() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        AstException e = assertThrows(AstException.class, () -> plot.gridLine(3, new double[] {1.0, 1.0}, 2.0));
        assertEquals(AstException.AST__AXIIN, e.getStatus());
    }

    @Test
    void aGridLineWithABadStartDrawsNothing() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        String log = logOf(plot, p -> p.gridLine(1, new double[] {AstObject.AST__BAD, 1.0}, 2.0));
        assertEquals("", log);
    }

    @Test
    void aGridLineWithTooFewValuesIsRefused() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        AstException e = assertThrows(AstException.class, () -> plot.gridLine(1, new double[] {1.0}, 2.0));
        assertEquals(AstException.AST__NCPIN, e.getStatus());
    }

    /**
     * A Tol far below the least the Plot allows is raised to it (1e-7), and grid lines, whose
     * subdivision and breaks the tracer bounds whatever the tolerance, finish at once on Plots
     * with and without invalid coordinates; so does the border of a Plot with none.
     */
    @Test
    void aTinyTolDrawsGridLinesAndABorderWithNoInvalidCoordinates() {
        for (String name : new String[] {"car1", "aitoff", "zpn"}) {
            Plot plot = gridCasePlot(name);
            plot.set("Tol=1e-30");
            assertEquals(1.0e-7, plot.getTol());
            plot.setGrf(new LogGrf(new StringWriter()));
            assertTimeoutPreemptively(Duration.ofMinutes(1), () -> {
                plot.gridLine(1, new double[] {0.0, 0.0}, 1.0);
                plot.gridLine(2, new double[] {0.0, 0.0}, 1.0);
            });
        }
        Plot plain = gridCasePlot("car1");
        plain.set("Tol=1e-30");
        plain.setGrf(new LogGrf(new StringWriter()));
        assertTimeoutPreemptively(Duration.ofMinutes(1), plain::border);
    }

    /**
     * The border of a Plot with an invalid-coordinate boundary costs in proportion to 1/Tol, as in
     * C (docs/c-library-bugs.md); at 1e-5 it finishes in seconds. The tolerance of 1e-7 is
     * {@code OpenFindingsTest.aTinyTolBorderIsStillSlow}.
     */
    @Test
    void aBorderWithAnInvalidBoundaryFinishesAtASmallTol() {
        Plot holed = gridCasePlot("aitoff");
        holed.set("Tol=1e-5");
        holed.setGrf(new LogGrf(new StringWriter()));
        assertTimeoutPreemptively(Duration.ofMinutes(1), holed::border);
    }

    // ------------------------------------------------------------------
    // astBorder
    // ------------------------------------------------------------------

    @Test
    void bordersMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (JsonNode c : BORDER.get("CASES")) {
            String name = c.get("name").textValue();
            if (MOC_PLOTS.contains(name)) {
                continue;
            }
            Plot plot = name.startsWith("region_") ? regionPlot(name) : borderPlot(name);
            boolean[] inval = new boolean[1];
            String[] drawn = logAndSvg(plot, p -> inval[0] = p.drawBorder());
            if (inval[0] != c.get("inval").booleanValue()) {
                failures.add(name + ": border gives " + inval[0] + ", C gives " + c.get("inval"));
            }
            compare(name, drawn, c.get("log").textValue(), c.get("svg"), failures);
            checked++;
        }
        assertEquals(37, checked);
        assertNoFailures(failures);
    }

    /** A current Frame of three axes is drawn through its first two, as a border and as a grid. */
    @Test
    void aThreeDimensionalCurrentFrameIsDrawnThroughTwoAxes() {
        JsonNode want = null;
        for (JsonNode c : BORDER.get("CASES")) {
            if ("car3_3d".equals(c.get("name").textValue())) {
                want = c;
            }
        }
        List<String> failures = new ArrayList<>();
        String[] drawn = logAndSvg(car3ThreeD(), Plot::border);
        compare("car3_3d border", drawn, want.get("log").textValue(), want.get("svg"), failures);
        JsonNode grid = BORDER.get("GRID_3D");
        compare("car3_3d grid", logAndSvg(car3ThreeD(), Plot::grid), grid.get(0).textValue(), grid.get(1), failures);
        assertNoFailures(failures);
        assertTrue(drawn[0].startsWith("GScales"));
    }

    /**
     * A grid of a Plot read from a dump carrying supplied tick values, as the C library draws it
     * since b6d01575 and e640543a: MinTick does not change the count of supplied minor ticks, and
     * interior labelling reads exactly the supplied values. The dump read back is written again
     * byte for byte, and drawing leaves it as it was.
     */
    @Test
    void tickValuesMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : TICK_VALUES) {
            String name = c.get("name").textValue();
            String dump = c.get("dump").textValue();
            Plot plot = (Plot) ChannelText.read(dump);
            assertEquals(dump, ChannelText.toCString(plot), name);
            String[] drawn = logAndSvg(plot, Plot::grid);
            compare(name, drawn, c.get("log").textValue(), c.get("svg"), failures);
            Plot again = (Plot) ChannelText.read(dump);
            again.setGrf(new LogGrf(new StringWriter()));
            again.grid();
            assertEquals(dump, ChannelText.toCString(again), name + ": a grid changed what the Plot dumps");
        }
        assertNoFailures(failures);
    }

    /**
     * The grid of a Plot whose current Frame is a Region, whose border C traces with the Region's
     * own boundary tracing where the class has it. The Moc Plot is left out (Moc is not ported).
     */
    @Test
    void regionGridsMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (JsonNode c : BORDER.get("REGION_GRIDS")) {
            String name = c.get(0).textValue();
            if (MOC_PLOTS.contains(name)) {
                continue;
            }
            compare(name, logAndSvg(regionPlot(name), Plot::grid), c.get(1).textValue(), c.get(2), failures);
            checked++;
        }
        assertEquals(9, checked);
        assertNoFailures(failures);
    }

    /** The border of a Plot whose current Frame has one axis gives C's message. */
    @Test
    void aBorderNeedsATwoDimensionalCurrentFrame() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        PermMap pm = new PermMap(2, new int[] {1, -1}, 1, new int[] {1}, new double[] {0.0});
        plot.addFrame(FrameSet.AST__CURRENT, pm, new Frame(1));
        plot.setGrf(new LogGrf(new StringWriter()));
        AstException e = assertThrows(AstException.class, plot::border);
        assertEquals(AstException.AST__NAXIN, e.getStatus());
        assertTrue(
                e.getMessage()
                        .contains("astBorder(Plot): Number of axes (1) in the current Frame of the supplied Plot is "
                                + "invalid - this number should be 2."),
                e.getMessage());
    }

    // ------------------------------------------------------------------
    // astText
    // ------------------------------------------------------------------

    @Test
    void textMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : TEXT) {
            Plot plot = plotOf(c.get("head"), floats(c.get("gbox")), doubles(c.get("pbox")));
            if (!c.get("attr").textValue().isEmpty()) {
                plot.set(c.get("attr").textValue());
            }
            String[] drawn = logAndSvg(plot, p -> {
                for (JsonNode t : c.get("texts")) {
                    p.text(
                            t.get(0).textValue(),
                            doubles(t.get(1)),
                            floats(t.get(2)),
                            t.get(3).textValue());
                }
            });
            compare(c.get("name").textValue(), drawn, c.get("log").textValue(), c.get("svg"), failures);
        }
        assertNoFailures(failures);
    }

    /** A Grf that fails every call of {@code line} and otherwise does what a LogGrf does. */
    // The methods of Grf are declared to throw Exception, so a Grf that fails throws one.
    @SuppressWarnings("PMD.AvoidThrowingRawExceptionTypes")
    private static final class FailingGrf implements Grf {
        private final LogGrf inner = new LogGrf(new StringWriter());

        @Override
        public void paint(Graphics g2) {
            inner.paint(g2);
        }

        @Override
        public void clear() {
            inner.clear();
        }

        @Override
        public void flush() {
            inner.flush();
        }

        @Override
        public void line(int n, float[] x, float[] y) throws Exception {
            throw new Exception("line fails");
        }

        @Override
        public void mark(int n, float[] x, float[] y, int type) {
            inner.mark(n, x, y, type);
        }

        @Override
        public void text(String text, float x, float y, String just, float upx, float upy) {
            inner.text(text, x, y, just, upx, upy);
        }

        @Override
        public double attr(int attr, double value, int prim) {
            return inner.attr(attr, value, prim);
        }

        @Override
        public float[] qch() {
            return inner.qch();
        }

        @Override
        public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
            return inner.txExt(text, x, y, just, upx, upy);
        }

        @Override
        public float[] scales() {
            return inner.scales();
        }

        @Override
        public int cap(int cap, int value) {
            return inner.cap(cap, value);
        }
    }

    /** A Grf that does what a LogGrf does except for one call, which fails or returns arrays of the wrong shape. */
    private static final class MisbehavingGrf implements Grf {
        private final LogGrf inner = new LogGrf(new StringWriter());
        private final String bad;

        MisbehavingGrf(String bad) {
            this.bad = bad;
        }

        @Override
        public void paint(Graphics g2) {
            inner.paint(g2);
        }

        @Override
        public void clear() {
            inner.clear();
        }

        @Override
        public void flush() {
            inner.flush();
        }

        @Override
        public void line(int n, float[] x, float[] y) {
            inner.line(n, x, y);
        }

        @Override
        public void mark(int n, float[] x, float[] y, int type) {
            inner.mark(n, x, y, type);
        }

        @Override
        public void text(String text, float x, float y, String just, float upx, float upy) {
            inner.text(text, x, y, just, upx, upy);
        }

        @Override
        public double attr(int attr, double value, int prim) {
            return inner.attr(attr, value, prim);
        }

        @Override
        public float[] qch() {
            if ("qchNull".equals(bad)) {
                return null;
            }
            return "qchShort".equals(bad) ? new float[] {1.0f} : inner.qch();
        }

        @Override
        public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
            if ("txExtNull".equals(bad)) {
                return null;
            }
            return "txExtShort".equals(bad)
                    ? new float[][] {new float[4], new float[1]}
                    : inner.txExt(text, x, y, just, upx, upy);
        }

        @Override
        public float[] scales() {
            return "scalesShort".equals(bad) ? new float[0] : inner.scales();
        }

        @Override
        public int cap(int cap, int value) {
            if ("capThrows".equals(bad)) {
                throw new IllegalStateException("cap fails");
            }
            return inner.cap(cap, value);
        }
    }

    /** A Grf call that throws, or returns arrays that are missing or too short, gives an AstException naming the call. */
    @Test
    void aMisbehavingGrfGivesAnAstException() {
        String[][] cases = {
            {"capThrows", "astGCap"},
            {"qchNull", "astGQch"},
            {"qchShort", "astGQch"},
            {"txExtNull", "astGTxExt"},
            {"txExtShort", "astGTxExt"},
            {"scalesShort", "astGScales"},
        };
        for (String[] c : cases) {
            Plot plot = styled();
            plot.setGrf(new MisbehavingGrf(c[0]));
            AstException e = assertThrows(AstException.class, plot::grid, c[0]);
            assertEquals(AstException.AST__GRFER, e.getStatus(), c[0]);
            assertTrue(e.getMessage().contains("Graphics error in " + c[1]), c[0] + ": " + e.getMessage());
        }
        Plot none = styled();
        none.setGrf(null);
        AstException e = assertThrows(AstException.class, none::grid);
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertTrue(e.getMessage().contains("Graphics error in astG"), e.getMessage());
    }

    /**
     * A grid whose axis 1 has empty numerical labels has C's call log ({@code
     * probes/plot_empty_label_probe.c}): the labels are left out, and take no room in the bounding
     * box from which the axis labels and the title are placed.
     */
    @Test
    void anEmptyNumericalLabelIsLeftOut() {
        Frame frame = new Frame(2);
        frame.set("Format(1)=");
        Plot plot = new Plot(frame, UNIT_BOX, new double[] {0.0, 0.0, 10.0, 10.0});
        assertEquals(ProbeOutput.load("plot_empty_label_probe").get("grid"), logOf(plot, Plot::grid));
    }

    /**
     * A label that is not drawn, having no text or a zero up vector, overlaps nothing, and neither
     * its box nor its extent is kept. No {@code float} equals {@code AST__BAD}, so a label cannot be
     * given a bad position.
     */
    @Test
    void aLabelThatIsNotDrawnOverlapsNothing() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        try (LogGrf grf = new LogGrf(new StringWriter())) {
            plot.setGrf(grf);
            char[] just = {'C', 'C'};
            List<float[]> boxes = new ArrayList<>();
            assertFalse(PlotLabels.overlap(plot, false, "1", 0.5f, 0.5f, just, 0.0f, 1.0f, boxes));
            assertEquals(1, boxes.size());
            float[] stored = boxes.get(0).clone();
            float[] lbnd = plot.draw.boxLbnd.clone();
            float[] ubnd = plot.draw.boxUbnd.clone();
            assertFalse(PlotLabels.overlap(plot, false, "", 0.5f, 0.5f, just, 0.0f, 1.0f, boxes));
            assertFalse(PlotLabels.overlap(plot, false, "2", 0.5f, 0.5f, just, 0.0f, 0.0f, boxes));
            assertEquals(1, boxes.size());
            assertArrayEquals(stored, boxes.get(0));
            assertArrayEquals(lbnd, plot.draw.boxLbnd);
            assertArrayEquals(ubnd, plot.draw.boxUbnd);
            assertTrue(PlotLabels.overlap(plot, false, "2", 0.5f, 0.5f, just, 0.0f, 1.0f, boxes));
        }
    }

    /**
     * A supplied tangent with one bad component does not choose between the two estimates: the
     * shorter is taken. The Mapping from physical to graphics coordinates is (u, v + u*u), so the
     * estimates either side of u = -1 are (0.1, -0.19), ahead, and (0.1, -0.21).
     */
    @Test
    void gvecNeedsBothTangentComponents() {
        double[] forward = {1.0, 1, 1, 0, 1.0, 2, 0, 1, -1.0, 2, 2, 0};
        double[] inverse = {1.0, 1, 1, 0, 1.0, 2, 0, 1, 1.0, 2, 2, 0};
        FrameSet fs = new FrameSet(new Frame(2));
        fs.addFrame(FrameSet.AST__BASE, new PolyMap(2, 2, 3, forward, 3, inverse), new Frame(2));
        Plot plot = new Plot(fs, new float[] {0.0f, 0.0f, 1.0f, 1.0f}, new double[] {0.0, 0.0, 1.0, 1.0});
        double length = Math.sqrt(0.1 * 0.1 + 0.19 * 0.19);
        double bad = AstObject.AST__BAD;
        for (double[] d : new double[][] {{1.0, bad}, {bad, 1.0}, {bad, bad}}) {
            double[] g = new double[2];
            PlotLabels.gvec(plot, new double[] {-1.0, 0.0}, 0, 0.1, g, d);
            assertArrayEquals(new double[] {-1.0, 1.0}, g, 1.0e-12);
            assertArrayEquals(new double[] {0.1 / length, -0.19 / length}, d, 1.0e-9);
        }
    }

    private static Plot styled() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.set("Colour(Border)=4,Colour(Strings)=3,Colour(Grid1)=2");
        return plot;
    }

    /** A drawing that fails part way leaves no trace on the next. */
    @Test
    void aFailedDrawingDoesNotChangeTheNext() {
        String wantBorder = logOf(styled(), Plot::border);
        Plot plot = styled();
        plot.setGrf(new FailingGrf());
        AstException e = assertThrows(AstException.class, plot::border);
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertTrue(e.getMessage().contains("Graphics error in astGLine"), e.getMessage());
        assertNotNull(e.getCause());
        assertEquals(wantBorder, logOf(plot, Plot::border));

        Consumer<Plot> line = p -> p.gridLine(2, new double[] {1.0, 2.0}, 6.0);
        String wantLine = logOf(styled(), line);
        plot = styled();
        plot.setGrf(new FailingGrf());
        Plot failing = plot;
        assertThrows(AstException.class, () -> line.accept(failing));
        assertEquals(wantLine, logOf(plot, line));

        Consumer<Plot> text = p -> p.text("Label", new double[] {5.0, 5.0}, new float[] {0.0f, 1.0f}, "CC");
        String wantText = logOf(styled(), text);
        plot = styled();
        Plot shortPos = plot;
        shortPos.setGrf(new LogGrf(new StringWriter()));
        AstException ncpin = assertThrows(
                AstException.class, () -> shortPos.text("Label", new double[] {5.0}, new float[] {0.0f, 1.0f}, "CC"));
        assertEquals(AstException.AST__NCPIN, ncpin.getStatus());
        assertEquals(wantText, logOf(plot, text));
    }

    /**
     * Text attributes pushed by an unbalanced {@code %-} stay with the Plot, but a copy starts with
     * none, as C's copy of a Plot does: a {@code %+} on the copy restores the normal colour, not
     * the pushed one.
     */
    @Test
    void aCopiedPlotStartsWithNoPushedTextAttributes() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        plot.text("a%c3+%-b", new double[] {2.0, 2.0}, new float[] {0.0f, 1.0f}, "BL");
        Consumer<Plot> pop = p -> p.text("%+c", new double[] {2.0, 5.0}, new float[] {0.0f, 1.0f}, "BL");
        Plot copy = copyOf(plot);
        assertTrue(logOf(plot, pop).contains("GAttr COLOUR=3.0000"));
        assertFalse(logOf(copy, pop).contains("GAttr COLOUR=3.0000"));
    }

    @Test
    void textWithABadPositionOrNoTextDrawsNothing() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        assertEquals(
                "",
                logOf(
                        plot,
                        p -> p.text("Label", new double[] {AstObject.AST__BAD, 5.0}, new float[] {0.0f, 1.0f}, "CC")));
        assertEquals("", logOf(plot, p -> p.text("   ", new double[] {5.0, 5.0}, new float[] {0.0f, 1.0f}, "CC")));
    }

    // ------------------------------------------------------------------
    // The other drawing methods
    // ------------------------------------------------------------------

    /** The Mapping from distance to position that {@code plot_methods_probe} builds for {@code id}. */
    private static Mapping methodMap(String id) {
        double[] c;
        switch (id) {
            case "parabola":
                c = new double[] {1.0, 1, 0, 8.0, 1, 1, 2.0, 2, 0, 6.0, 2, 2};
                break;
            case "sky_arc":
                c = new double[] {0.5, 1, 0, 1.0, 1, 1, 0.2, 2, 0, 0.4, 2, 1};
                break;
            default:
                throw new IllegalArgumentException("no Mapping " + id);
        }
        return new PolyMap(1, 2, 4, c, 0, null);
    }

    private static Circle circle(Frame frame, double x, double y, double r) {
        return new Circle(frame, 1, new double[] {x, y}, new double[] {r}, null);
    }

    private static SkyFrame galactic() {
        SkyFrame sky = new SkyFrame();
        sky.setSystem("Galactic");
        return sky;
    }

    /** The Region whose outline {@code plot_methods_probe} draws for {@code id}. */
    private static Region methodRegion(String id) {
        double bad = AstObject.AST__BAD;
        switch (id) {
            case "box":
                return new Box(new Frame(2), 1, new double[] {2.0, 3.0}, new double[] {7.0, 6.0}, null);
            case "circle":
                return circle(new Frame(2), 5.0, 5.0, 3.0);
            case "ellipse":
                return new Ellipse(
                        new Frame(2), 1, new double[] {5.0, 5.0}, new double[] {3.0, 1.5}, new double[] {0.5}, null);
            case "interval":
                return new Interval(new Frame(2), new double[] {2.0, 3.0}, new double[] {8.0, 7.0}, null);
            case "interval_open":
                return new Interval(new Frame(2), new double[] {2.0, bad}, new double[] {8.0, 7.0}, null);
            case "polygon":
                return new Polygon(
                        new Frame(2),
                        7,
                        new double[] {2.0, 5.0, 8.0, 9.5, 8.0, 5.0, 2.6},
                        new double[] {2.0, 0.5, 2.0, 5.0, 8.0, 7.4, 5.0},
                        null);
            case "and_overlap":
                return new CmpRegion(
                        circle(new Frame(2), 4.0, 5.0, 2.0), circle(new Frame(2), 6.0, 5.0, 2.0), CmpRegion.AST__AND);
            case "or_disjoint":
                return new CmpRegion(
                        circle(new Frame(2), 3.0, 3.0, 1.5), circle(new Frame(2), 7.0, 7.0, 1.5), CmpRegion.AST__OR);
            case "sky_circle":
                return circle(galactic(), -2.75, -0.45, 0.1);
            case "sky_polygon":
                return new Polygon(
                        galactic(),
                        4,
                        new double[] {-2.3, -2.2, -2.4, -2.5},
                        new double[] {-0.2, -0.4, -0.5, -0.3},
                        null);
            case "icrs_circle":
                return circle(icrs(), 1.512434, -0.106751, 0.08);
            default:
                throw new IllegalArgumentException("no Region " + id);
        }
    }

    /** Whether an operation of a {@code plot_methods} case draws the outline of a Moc, which is not ported. */
    private static boolean isMocOutline(JsonNode op) {
        return "Outline".equals(op.get("variant").textValue())
                && "moc".equals(op.get("value").textValue());
    }

    /** Draws the operations of a {@code plot_methods} case on {@code plot}, leaving out any Moc outline. */
    private static void runOps(Plot plot, JsonNode ops) {
        for (JsonNode op : ops) {
            JsonNode v = op.get("value");
            switch (op.get("variant").textValue()) {
                case "Curve":
                    plot.curve(doubles(v.get(0)), doubles(v.get(1)));
                    break;
                case "PolyCurve":
                    plot.polyCurve(v.get(0).size(), 2, new double[][] {doubles(v.get(0)), doubles(v.get(1))});
                    break;
                case "GenCurve":
                    plot.genCurve(methodMap(v.textValue()));
                    break;
                case "Mark":
                    JsonNode axes = v.get(0);
                    plot.mark(
                            axes.get(0).size(),
                            2,
                            new double[][] {doubles(axes.get(0)), doubles(axes.get(1))},
                            v.get(1).intValue());
                    break;
                case "Clip":
                    int frame;
                    switch (v.get(0).get("variant").textValue()) {
                        case "None":
                            frame = FrameSet.AST__NOFRAME;
                            break;
                        case "Base":
                            frame = FrameSet.AST__BASE;
                            break;
                        case "Current":
                            frame = FrameSet.AST__CURRENT;
                            break;
                        case "Index":
                            frame = v.get(0).get("value").intValue();
                            break;
                        default:
                            throw new IllegalArgumentException("clip frame " + v.get(0));
                    }
                    plot.clip(frame, doubles(v.get(1)), doubles(v.get(2)));
                    break;
                case "Outline":
                    if (!isMocOutline(op)) {
                        plot.regionOutline(methodRegion(v.textValue()));
                    }
                    break;
                default:
                    throw new IllegalArgumentException("operation " + op);
            }
        }
    }

    private static Plot methodPlot(JsonNode c) {
        Plot plot = plotOf(c.get("head"), floats(c.get("gbox")), doubles(c.get("pbox")));
        if (!c.get("attr").textValue().isEmpty()) {
            plot.set(c.get("attr").textValue());
        }
        return plot;
    }

    /** The one {@code plot_methods} case that ends with the outline of a Moc, which is not ported. */
    private static final String MOC_CASE = "aitoff_outline";

    /** The same case with its outlines before the Moc's. */
    private static final String MOC_CASE_WITHOUT_MOC = "aitoff_outline_no_moc";

    private static JsonNode caseNamed(String name) {
        for (JsonNode k : METHODS.get("CASES")) {
            if (k.get("name").textValue().equals(name)) {
                return k;
            }
        }
        throw new IllegalArgumentException("no case " + name);
    }

    /** The exclusion of {@link #MOC_CASE} stays honest: there is still no Moc class to outline. */
    @Test
    void mocOutlineIsStillNotPorted() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("uk.ac.starlink.ast.Moc"));
    }

    private static boolean hasMocOutline(JsonNode c) {
        for (JsonNode op : c.get("ops")) {
            if (isMocOutline(op)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Curves, polycurves, curves given by a Mapping, markers, Region outlines and clip regions, on
     * a plain Plot and a sky Plot, with the call log, SVG and bounding box C gives. The one case
     * that ends with the outline of a Moc (not ported) is replaced by the same case without it.
     */
    @Test
    void methodsMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (JsonNode c : METHODS.get("CASES")) {
            String name = c.get("name").textValue();
            Plot plot = methodPlot(c);
            String[] drawn = logAndSvg(plot, p -> runOps(p, c.get("ops")));
            if (hasMocOutline(c)) {
                // Only aitoff_outline may end with a Moc outline; the outlines before it are
                // compared in full as aitoff_outline_no_moc, and C's log for the whole case must
                // be that log followed by the Moc's calls.
                assertEquals(MOC_CASE, name);
                String before = caseNamed(MOC_CASE_WITHOUT_MOC).get("log").textValue();
                String all = c.get("log").textValue();
                assertTrue(all.startsWith(before) && all.length() > before.length(), name);
                continue;
            }
            checked++;
            compare(name, drawn, c.get("log").textValue(), c.get("svg"), failures);
            Plot box = copyOf(plot);
            box.setGrf(new LogGrf(new StringWriter()));
            runOps(box, c.get("ops"));
            Rectangle2D got = box.boundingBox();
            float[] want = floats(c.get("bbox"));
            // The box is a corner and a size, as C's float bounds make them.
            if ((float) got.getX() != want[0]
                    || (float) got.getY() != want[1]
                    || (float) got.getWidth() != want[2] - want[0]
                    || (float) got.getHeight() != want[3] - want[1]) {
                failures.add(name + ": bounding box " + got + ", C gives " + Arrays.toString(want));
            }
        }
        assertEquals(METHODS.get("CASES").size() - 1, checked);
        assertNoFailures(failures);
    }

    /** The Native dump of a Plot after drawing is C's: drawing and clipping change nothing else. */
    @Test
    void dumpsAfterDrawingMatchTheCLibrary() {
        for (JsonNode d : METHODS.get("DUMPS")) {
            String name = d.get(0).textValue();
            JsonNode c = null;
            for (JsonNode k : METHODS.get("CASES")) {
                if (k.get("name").textValue().equals(name)) {
                    c = k;
                }
            }
            assertNotNull(c, name);
            Plot plot = methodPlot(c);
            plot.setGrf(new LogGrf(new StringWriter()));
            runOps(plot, c.get("ops"));
            assertEquals(d.get(1).textValue(), ChannelText.dump(plot), name);
        }
    }

    /** A drawing method that draws nothing leaves C's initial bounding box. */
    @Test
    void aBoundingBoxOfNothingIsCsInitialBox() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        Rectangle2D box = plot.boundingBox();
        assertEquals(Float.MAX_VALUE, (float) box.getX());
        assertEquals(Float.MAX_VALUE, (float) box.getY());
    }

    @Test
    void drawCurveRejectsAShortStart() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        assertThrows(IllegalArgumentException.class, () -> plot.curve(new double[] {1.0}, new double[] {2.0, 3.0}));
        assertThrows(NullPointerException.class, () -> plot.curve(null, new double[] {2.0, 3.0}));
        AstException e = assertThrows(
                AstException.class, () -> PlotCurves.curve(plot, new double[] {1.0}, new double[] {2.0, 3.0}));
        assertEquals(AstException.AST__NCPIN, e.getStatus());
    }

    @Test
    void drawPolyCurveRejectsTheWrongAxisCount() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        double[] axis = {1.0, 2.0};
        AstException e =
                assertThrows(AstException.class, () -> plot.polyCurve(2, 3, new double[][] {axis, axis, axis}));
        assertEquals(AstException.AST__NAXIN, e.getStatus());
        assertTrue(
                e.getMessage()
                        .contains("astPolyCurve(Plot): Number of axes (2) in the current Frame of the supplied Plot is "
                                + "invalid - this number should be 3 (possible programming error)."),
                e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> plot.polyCurve(3, 2, new double[][] {axis, axis}));
    }

    @Test
    void drawGenCurveRejectsATwoInputMapping() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        AstException e = assertThrows(AstException.class, () -> plot.genCurve(new UnitMap(2)));
        assertEquals(AstException.AST__NCPIN, e.getStatus());
    }

    @Test
    void setClipRegionRejectsBoundsOfTheWrongLength() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        assertThrows(
                IllegalArgumentException.class,
                () -> plot.clip(FrameSet.AST__CURRENT, new double[] {1.0}, new double[] {2.0, 3.0}));
    }

    @Test
    void setClipRegionRejectsAnInvalidFrame() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        AstException e =
                assertThrows(AstException.class, () -> plot.clip(9, new double[] {1.0, 1.0}, new double[] {2.0, 2.0}));
        assertEquals(AstException.AST__FRMIN, e.getStatus());
    }

    /** A Region outline leaves the Plot's Frames, base and current Frame, and clip region as they were. */
    @Test
    void drawRegionOutlineLeavesThePlotAsItWas() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.addFrame(FrameSet.AST__CURRENT, new ZoomMap(2, 2.0), new Frame(2));
        plot.setCurrent(2);
        plot.clip(3, new double[] {0.0, 0.0}, new double[] {12.0, 12.0});
        String before = ChannelText.dump(plot);
        plot.setGrf(new LogGrf(new StringWriter()));
        plot.regionOutline(methodRegion("circle"));
        assertEquals(3, plot.getNframe());
        assertEquals(1, plot.getBase());
        assertEquals(2, plot.getCurrent());
        // Restoring the base Frame marks it set, as C's astSetBase does, so the dump writes it as
        // set; nothing else changes.
        assertEquals(before.replaceFirst("#   Base = 1 ", "    Base = 1 "), ChannelText.dump(plot));
    }

    @Test
    void drawRegionOutlineRejectsARegionItCannotConvert() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        Region cube = new Box(new Frame(3), 1, new double[] {0.0, 0.0, 0.0}, new double[] {1.0, 1.0, 1.0}, null);
        AstException e = assertThrows(AstException.class, () -> plot.regionOutline(cube));
        assertEquals(AstException.AST__NOCNV, e.getStatus());
        assertTrue(
                e.getMessage()
                        .contains("astRegionOutline(Plot): Cannot find a mapping from the 2-dimensional Plot "
                                + "coordinate system (2-d coordinate system) to the 3-dimensional Region coordinate "
                                + "system (3-d coordinate system)."),
                e.getMessage());
    }

    @Test
    void regionOutlineErrorReadsTheRawTitles() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        Frame frame = new Frame(3);
        frame.setTitle("A%^5+B");
        Region cube = new Box(frame, 1, new double[] {0.0, 0.0, 0.0}, new double[] {1.0, 1.0, 1.0}, null);
        AstException e = assertThrows(AstException.class, () -> plot.regionOutline(cube));
        assertTrue(e.getMessage().contains("Region coordinate system (A%^5+B)."), e.getMessage());
    }

    @Test
    void markChecksItsArguments() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        double[] axis = {1.0, 2.0};
        assertThrows(NullPointerException.class, () -> plot.mark(2, 2, null, 1));
        assertThrows(IllegalArgumentException.class, () -> plot.mark(3, 2, new double[][] {axis, axis}, 1));
        assertThrows(IllegalArgumentException.class, () -> plot.mark(2, 3, new double[][] {axis, axis}, 1));
        AstException negative =
                assertThrows(AstException.class, () -> plot.mark(-1, 2, new double[][] {axis, axis}, 1));
        assertEquals(AstException.AST__NPTIN, negative.getStatus());
        assertTrue(
                negative.getMessage().startsWith("astInitPointSet(PointSet): Number of points (-1) is not valid."),
                negative.getMessage());
        assertThrows(AstException.class, () -> plot.polyCurve(-1, 2, new double[][] {axis, axis}));
        assertThrows(AstException.class, () -> plot.mark(2, 1, new double[][] {axis}, 1));
        Plot threeD = plotOf(UNIT_BOX, SQUARE);
        threeD.addFrame(
                FrameSet.AST__CURRENT,
                new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {0.0}),
                new Frame(3));
        threeD.setBase(3);
        threeD.setGrf(new LogGrf(new StringWriter()));
        double[] c = {1.0, 1.0, 1.0};
        double[] poly = {1, 1, 0, 1, 2, 0, 1, 3, 0};
        String[] methods = {"astMark", "astCurve", "astGenCurve", "astBoundingBox"};
        Runnable[] draws = {
            () -> threeD.mark(2, 3, new double[][] {axis, axis, axis}, 1),
            () -> threeD.curve(c, c),
            () -> threeD.genCurve(new PolyMap(1, 3, 3, poly, 0, null)),
            threeD::boundingBox
        };
        for (int i = 0; i < draws.length; i++) {
            AstException n = assertThrows(AstException.class, draws[i]::run);
            assertEquals(AstException.AST__NAXIN, n.getStatus());
            assertTrue(
                    n.getMessage()
                            .contains(methods[i] + "(Plot): Number of axes (3) in the base Frame of the supplied "
                                    + "Plot is invalid - this number should be 2."),
                    n.getMessage());
        }
    }

    @Test
    void curveAndGenCurveGiveCsMessages() {
        Plot plot = plotOf(UNIT_BOX, SQUARE);
        plot.setGrf(new LogGrf(new StringWriter()));
        AstException e = assertThrows(
                AstException.class, () -> PlotCurves.curve(plot, new double[] {1.0}, new double[] {2.0, 3.0}));
        assertTrue(
                e.getMessage()
                        .contains("astCurve(Plot): 1 values given for the start of the curve, but the current Frame "
                                + "has 2 axes."),
                e.getMessage());
        assertThrows(AstException.class, () -> plot.genCurve(new UnitMap(2)));
    }
}
