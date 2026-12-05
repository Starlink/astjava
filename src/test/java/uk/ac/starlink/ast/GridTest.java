package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.LogGrf;
import uk.ac.starlink.ast.grf.SvgGrf;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.RecordingGrf;

/**
 * Coordinate grids, checked against the C library: a translation of Rust's {@code test_grid.rs}.
 *
 * <p>{@code oracle/plot_grid_values.json} comes from {@code plot_grid_values_probe}, which reads,
 * through C's string getter, the values a grid chooses for the attributes with dynamic defaults
 * ({@code Gap(1)}, {@code Edge(2)}, {@code Labelling} and the rest) on the grid test Plots of {@code
 * fixtures/plot/cases.txt}, built as C's {@code testgrid.c} builds them, and on variants; and the
 * call log of one invisible grid. The call logs and labels of the grids themselves are {@link
 * GridCTest}.
 */
class GridTest {

    private static final JsonNode VALUES = ProbeData.load("plot_grid_values").get("CASES");
    private static final JsonNode NAMES = ProbeData.load("plot_grid_values").get("NAMES");
    private static final JsonNode VARIANTS = ProbeData.load("plot_grid_values").get("VARIANTS");
    private static final JsonNode GRIDS = ProbeData.load("plot_grid").get("CASES");

    /** The Plot of a grid values case: a grid test case or a variant. */
    private static Plot valuesPlot(String name) {
        Plot plot = PlotDrawTest.gridCasePlot(name);
        if (plot != null) {
            return plot;
        }
        JsonNode variant = null;
        for (JsonNode v : VARIANTS) {
            if (v.get(0).textValue().equals(name)) {
                variant = v;
            }
        }
        assertNotNull(variant, "no variant " + name);
        String extra = variant.get(2).textValue();
        if (!variant.get(1).isNull()) {
            String base = variant.get(1).textValue();
            if (variant.get(3).isNull()) {
                plot = PlotDrawTest.gridCasePlot(base);
            } else {
                // The case, with another plot box.
                double[] pbox = PlotDrawTest.doubles(variant.get(3));
                plot = GridFixtures.fixturePlot(
                        "wcsconv/inputs/" + caseHead(base), caseAttr(base), caseFattr(base), pbox);
            }
        } else {
            double[] pbox =
                    extra.contains("LogPlot") ? new double[] {1.0, 0.0, 1000.0, 10.0} : new double[] {0, 0, 10, 10};
            plot = new Plot(new Frame(2), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, pbox);
        }
        if (!extra.isEmpty()) {
            plot.set(extra);
        }
        return plot;
    }

    private static String[] caseFields(String name) {
        for (String line : uk.ac.starlink.ast.testsupport.CValues.lines(
                uk.ac.starlink.ast.testsupport.Fixtures.read("plot/cases.txt"))) {
            if (line.startsWith("#") || line.indexOf('|') < 0) {
                continue;
            }
            String[] f = line.split("\\|", -1);
            for (int i = 0; i < f.length; i++) {
                f[i] = f[i].trim();
            }
            if (f[0].equals(name)) {
                return f;
            }
        }
        throw new IllegalStateException("no case " + name);
    }

    private static String caseHead(String name) {
        String h = caseFields(name)[1];
        return h.substring(h.lastIndexOf('/') + 1);
    }

    private static String caseAttr(String name) {
        return caseFields(name)[2];
    }

    private static String caseFattr(String name) {
        return caseFields(name)[3];
    }

    /** Whether a value printed by Java and one printed by C are the same value. */
    private static boolean same(String got, String want) {
        try {
            return Double.parseDouble(got) == Double.parseDouble(want);
        } catch (NumberFormatException e) {
            return got.equals(want);
        }
    }

    @Test
    void usedValuesMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : VALUES) {
            String name = c.get("name").textValue();
            Plot plot = valuesPlot(name);
            StringWriter log = new StringWriter();
            try (LogGrf grf = new LogGrf(log)) {
                plot.setGrf(grf);
                plot.getC("LabelAt(1)");
            }
            String invisibleLog = log.toString();
            for (int i = 0; i < NAMES.size(); i++) {
                String attr = NAMES.get(i).textValue();
                String want = c.get("values").get(i).textValue();
                String got;
                try {
                    got = plot.getC(attr);
                } catch (AstException e) {
                    got = "error " + e.getStatus();
                }
                if (!same(got, want)) {
                    failures.add(name + ": " + attr + " is " + got + ", C gives " + want);
                }
            }
            if (!invisibleLog.equals(c.get("log").textValue())) {
                failures.add(name + ": the invisible grid's log differs from C's");
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void aGridNeedsATwoDimensionalCurrentFrame() {
        Plot plot = new Plot(new Frame(2), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 10, 10});
        plot.addFrame(
                FrameSet.AST__CURRENT,
                new PermMap(2, new int[] {1, -1}, 1, new int[] {1}, new double[] {0.0}),
                new Frame(1));
        plot.setGrf(new LogGrf(new StringWriter()));
        AstException e = assertThrows(AstException.class, plot::grid);
        assertEquals(AstException.AST__NAXIN, e.getStatus());
        e = assertThrows(AstException.class, () -> plot.getC("Gap(1)"));
        assertEquals(AstException.AST__NAXIN, e.getStatus());
    }

    /**
     * What the C library's testgrid reports for each case and setting. Its tick search divides by
     * the gap, and the integer arithmetic on the result overflows, wrapping as C does in practice.
     */
    @Test
    void aZeroOrTinyGapGivesTheCLibraryErrors() {
        String[][] cases = {
            {"car3", "gap=0"},
            {"car3", "gap(1)=0"},
            {"car3", "gap=1e-300"},
            {"aitoff", "gap=0"},
            {"aitoff", "gap(2)=0"},
            {"aitoff", "gap=1e-300"},
        };
        for (String[] c : cases) {
            Plot plot = PlotDrawTest.gridCasePlot(c[0]);
            plot.set(c[1]);
            plot.setGrf(new LogGrf(new StringWriter()));
            AstException e = assertThrows(AstException.class, plot::grid, c[0] + " " + c[1]);
            assertEquals(AstException.AST__INTER, e.getStatus(), c[0] + " " + c[1]);
            assertEquals("astGrid(Plot): No grid curves can be drawn for axis 1.", e.getMsgText(), c[0] + " " + c[1]);
        }
    }

    private static String logOfCase(String name) {
        for (JsonNode c : GRIDS) {
            if (c.get(0).textValue().equals(name)) {
                return c.get(1).textValue();
            }
        }
        throw new IllegalStateException("no case " + name);
    }

    /** A grid that fails part way leaves the Plot as it was, so a second grid draws what it would have drawn first time. */
    @Test
    void aFailingBackendLeavesThePlotUnchanged() {
        Plot plot = PlotDrawTest.gridCasePlot("car3");
        String before = ChannelText.dump(plot);
        plot.setGrf(new RecordingGrf(3));
        AstException e = assertThrows(AstException.class, plot::grid);
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals(before, ChannelText.dump(plot));
        assertEquals(logOfCase("car3"), PlotDrawTest.logOf(plot, Plot::grid));
    }

    /** A second grid on the same Plot, or one after the used values, draws what the first did. */
    @Test
    void drawingTwiceGivesTheSameLog() {
        Plot plot = PlotDrawTest.gridCasePlot("aitoff");
        plot.setGrf(new LogGrf(new StringWriter()));
        plot.getC("Gap(1)");
        for (int i = 0; i < 2; i++) {
            assertEquals(logOfCase("aitoff"), PlotDrawTest.logOf(plot, Plot::grid));
        }
    }

    /** A 2-D Frame Plot with explicit tick values on axis 1, as a Native dump carries them, read back. */
    private static Plot plotWithTicks(String... lines) {
        Plot plot = new Plot(new Frame(2), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 10, 10});
        String dump = ChannelText.dump(plot);
        int end = dump.lastIndexOf(" End Plot");
        StringBuilder text = new StringBuilder(dump.substring(0, end));
        for (String l : lines) {
            text.append("   ").append(l).append('\n');
        }
        text.append(dump.substring(end));
        return (Plot) ChannelText.read(text.toString());
    }

    /**
     * MinTick as a grid uses it is at least 1, as C's SetUsedMinTick makes it, and explicit ticks
     * with one major tick do not divide by zero.
     */
    @Test
    void usedMinTickIsAtLeastOne() {
        Plot plot = plotWithTicks("NMjTk1 = 3", "MjTk1_1 = 2", "MjTk1_2 = 5", "MjTk1_3 = 8");
        plot.setGrf(new LogGrf(new StringWriter()));
        assertEquals(1, plot.usedValues().minTick[0]);
        plot = plotWithTicks("NMjTk1 = 1", "MjTk1_1 = 5", "NMnTk1 = 2", "MnTk1_1 = 4", "MnTk1_2 = 6");
        plot.setGrf(new LogGrf(new StringWriter()));
        // A grid with one major tick may fail; if it draws, the used MinTick is 1.
        PlotUsed used = null;
        try {
            used = plot.usedValues();
        } catch (AstException e) {
            assertNotEquals(0, e.getStatus());
        }
        if (used != null) {
            assertEquals(1, used.minTick[0]);
        }
    }

    /**
     * Text that is not ASCII, such as accented labels and titles, is drawn as given by a backend
     * that can draw it. The C library predates Unicode; the port does not.
     */
    @Test
    void accentedLabelsAndTitlesAreDrawn() {
        Plot plot = PlotDrawTest.gridCasePlot("aitoff");
        plot.set("Title=Déclinaison du ciel (°),Label(1)=Ångström α,Label(2)=Ω-axe," + "DrawTitle=1,TextLab=1");
        StringWriter svg = new StringWriter();
        try (SvgGrf grf = new SvgGrf(svg, 720, 540, true, false)) {
            Plot p = PlotDrawTest.copyOf(plot);
            p.setGrf(grf);
            p.grid();
        }
        for (String drawn : new String[] {"Déclinaison du ciel (°)", "Ångström", "Ω-axe"}) {
            assertTrue(svg.toString().contains(drawn), drawn + " is not in the SVG");
        }
        String log = PlotDrawTest.logOf(plot, Plot::grid);
        assertTrue(log.contains("Déclinaison du ciel"), "the call log lacks the title");
    }

    /**
     * The typed getters of the attributes whose value a grid works out each run a grid with Ink off
     * when the attribute is not set, as C's {@code GetUsed*} functions do: nothing is drawn, and
     * they give what the string getter gives.
     */
    @Test
    void theGridDependentGettersRunAnInvisibleGrid() {
        Plot plot = PlotDrawTest.gridCasePlot("car3");
        StringWriter log = new StringWriter();
        try (LogGrf grf = new LogGrf(log)) {
            plot.setGrf(grf);
            assertEquals(plot.getC("Grid"), plot.getGrid() ? "1" : "0");
            assertEquals(plot.getC("Border"), plot.getBorder() ? "1" : "0");
            assertEquals(plot.getC("Labelling"), plot.getLabelling());
            assertEquals(plot.getC("Edge(2)"), plot.getEdge(2));
            assertEquals(Double.parseDouble(plot.getC("Gap(1)")), plot.getGap(1));
            assertEquals(Double.parseDouble(plot.getC("LogGap(1)")), plot.getLogGap(1));
            assertEquals(Integer.parseInt(plot.getC("MinTick(1)")), plot.getMinTick(1));
            assertEquals(Double.parseDouble(plot.getC("LabelAt(1)")), plot.getLabelAt(1));
            assertEquals(plot.getC("LogTicks(1)"), plot.getLogTicks(1) ? "1" : "0");
            assertEquals(plot.getC("LogLabel(1)"), plot.getLogLabel(1) ? "1" : "0");
            assertEquals(plot.getC("TextLab(2)"), plot.getTextLab(2) ? "1" : "0");
            assertEquals(plot.getC("LabelUnits(1)"), plot.getLabelUnits(1) ? "1" : "0");
            assertEquals(Double.parseDouble(plot.getC("MajTickLen(1)")), plot.getMajTickLen(1));
        }
        String drawn = log.toString();
        assertTrue(drawn.contains("GScales"), "a grid was run");
        assertTrue(!drawn.contains("GLine") && !drawn.contains("GText") && !drawn.contains("GMark"), drawn);
        // A value that is set is not worked out.
        Plot set = PlotDrawTest.gridCasePlot("car3");
        set.setGap(1, 30.0 * Math.PI / 180);
        StringWriter quiet = new StringWriter();
        try (LogGrf grf = new LogGrf(quiet)) {
            set.setGrf(grf);
            assertEquals(30.0 * Math.PI / 180, set.getGap(1));
        }
        assertEquals("", quiet.toString());
    }
}
