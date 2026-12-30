package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.DefaultGrf;
import uk.ac.starlink.ast.grf.DefaultGrfContainer;
import uk.ac.starlink.ast.grf.LogGrf;
import uk.ac.starlink.ast.grf.SvgGrf;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * C's {@code ast_tester/testgrid.c} over the 24 cases of {@code fixtures/plot/cases.txt}, as C's
 * {@code run_grid_test.cmake} and the Rust port's {@code test_grid.rs} check it. The expected call
 * logs, and the {@code <text>} lines and hash of the SVG, are {@code oracle/plot_grid.json},
 * converted by {@link uk.ac.starlink.ast.testsupport.CasesToJson} from the output of {@code
 * plot_grid_probe} run against the C library at {@code 77e916f2} with {@code grf_log.c} using
 * PGPLOT's colours.
 *
 * <p>C's own references, {@code fixtures/plot/expected/*.svg}, were drawn on Linux with the
 * unpatched colours. {@code hpxsky-gal} has a label tie that macOS breaks differently from Linux
 * (C's check skips it, {@code skip_text_compare}), so it is a named exclusion from the comparison
 * of the labels, and of the call log that has them, with the capture, which was made on macOS;
 * Java breaks it as the references do.
 *
 * <p>The logs of {@code hpx} are not compared. Some of its grid lines run along the edge between two
 * faces of the projection, and are drawn on one face or the other according to the last bit of the
 * latitude of the native pole ({@code WcsNatPole} of fitschan.c), an arc tangent for which Java's
 * {@code Math} gives another last bit than C's library. {@link GridGeomCTest} checks that every line
 * of the grid is where it should be.
 */
class GridCTest {

    private static final JsonNode CASES = ProbeData.load("plot_grid").get("CASES");

    /**
     * Cases whose labels are compared with the reference SVG only on Linux, where the references
     * were drawn. The reasons are those of {@code cases.txt}.
     */
    private static final List<String> LABEL_TIES = Arrays.asList("hpxsky-gal");

    /**
     * The case whose call logs are not compared with C's; {@code theExcludedLogStillDiffers} fails
     * when it starts to match.
     */
    private static final String LOG_TIE = "hpx";

    private static final String LINES_ATTRS = "NumLab=0,TextLab=0,DrawTitle=0";

    /** The platform the capture was made on, where the label ties are broken as they were there. */
    private static boolean onCapturePlatform() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac");
    }

    private static List<String> textLines(String svg) {
        List<String> lines = new ArrayList<>();
        for (String l : CValues.lines(svg)) {
            if (l.startsWith("<text ")) {
                lines.add(l);
            }
        }
        lines.sort(null);
        return lines;
    }

    private static String svgOf(Plot plot) {
        StringWriter svg = new StringWriter();
        try (SvgGrf grf = new SvgGrf(svg, 720, 540, true, false)) {
            Plot p = PlotDrawTest.copyOf(plot);
            p.setGrf(grf);
            p.grid();
        }
        return svg.toString();
    }

    private static String logOfGrid(String name, String extra) {
        Plot plot = PlotDrawTest.gridCasePlot(name);
        if (!extra.isEmpty()) {
            plot.set(extra);
        }
        return PlotDrawTest.logOf(plot, Plot::grid);
    }

    @Test
    void thereAreTwentyFourCases() {
        assertEquals(24, CASES.size());
    }

    @Test
    void gridLinesOnlyMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LOG_TIE.equals(name)) {
                continue;
            }
            String got = logOfGrid(name, LINES_ATTRS);
            if (!got.equals(c.get(4).textValue())) {
                failures.add(
                        name + ": " + PlotDrawTest.firstDifference(got, c.get(4).textValue()));
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void gridLogsMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LOG_TIE.equals(name) || LABEL_TIES.contains(name)) {
                continue;
            }
            String got = logOfGrid(name, "");
            if (!got.equals(c.get(1).textValue())) {
                failures.add(
                        name + ": " + PlotDrawTest.firstDifference(got, c.get(1).textValue()));
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** Where the exclusion was found, an Apple-silicon Mac, the last bit still changes the log. */
    @Test
    void theExcludedLogStillDiffers() {
        if (!(onCapturePlatform() && "aarch64".equals(System.getProperty("os.arch")))) {
            return;
        }
        for (JsonNode c : CASES) {
            if (LOG_TIE.equals(c.get(0).textValue())) {
                assertNotEquals(c.get(4).textValue(), logOfGrid(LOG_TIE, LINES_ATTRS), LOG_TIE + " now matches C");
            }
        }
    }

    @Test
    void gridLabelsMatchTheCapture() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LABEL_TIES.contains(name)) {
                continue;
            }
            String svg = svgOf(PlotDrawTest.gridCasePlot(name));
            List<String> want = textLines(c.get(2).textValue());
            if (!textLines(svg).equals(want)) {
                failures.add(name + ": the <text> lines differ from the capture");
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** The capture's {@code <text>} lines with the colour C's reference has: colour 1 is red there. */
    private static List<String> asReference(String textLines) {
        List<String> out = new ArrayList<>();
        for (String l : textLines(textLines)) {
            out.add(l.replace("fill=\"#ffffff\"", "fill=\"#ff0000\""));
        }
        return out;
    }

    private static List<String> referenceLines(String name) {
        return textLines(Fixtures.read("plot/expected/" + name + ".svg"));
    }

    /** The references differ from the capture only in the colour of the text. */
    @Test
    void theCaptureDiffersFromCsReferencesOnlyInFill() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LABEL_TIES.contains(name)) {
                continue;
            }
            if (!asReference(c.get(2).textValue()).equals(referenceLines(name))) {
                failures.add(name);
            }
        }
        assertTrue(failures.isEmpty(), "differ beyond fill: " + failures);
    }

    /** Java breaks the label tie as the Linux references do. */
    @Test
    void theLabelTiesMatchTheReferences() {
        for (String name : LABEL_TIES) {
            List<String> got = new ArrayList<>();
            for (String l : textLines(svgOf(PlotDrawTest.gridCasePlot(name)))) {
                got.add(l.replace("fill=\"#ffffff\"", "fill=\"#ff0000\""));
            }
            assertEquals(referenceLines(name), got, name);
        }
    }

    /**
     * On the platform the capture was made on, the capture differs from the references for the
     * label ties, which is why they are excluded from the comparison with it.
     */
    @Test
    void theCaptureOfTheLabelTiesDiffersFromTheReferencesOnTheCapturePlatform() {
        if (!onCapturePlatform()) {
            return;
        }
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LABEL_TIES.contains(name)) {
                assertNotEquals(
                        referenceLines(name),
                        asReference(c.get(2).textValue()),
                        name + " now matches the Linux reference; remove its exclusion");
            }
        }
    }

    /**
     * On an Apple-silicon Mac, the platform the capture was made on, the label ties still make the logs
     * of the excluded cases differ from C's.
     */
    @Test
    void theExcludedLogsStillDiffer() {
        if (!(onCapturePlatform() && "aarch64".equals(System.getProperty("os.arch")))) {
            return;
        }
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LABEL_TIES.contains(name)) {
                assertNotEquals(
                        c.get(1).textValue(), logOfGrid(name, ""), name + " now matches C's log; remove its exclusion");
            }
        }
    }

    /**
     * A Grf that answers the Plot's queries as a {@link LogGrf} does and passes every drawing call
     * to both a LogGrf and a {@link DefaultGrf}, keeping the calls it was given.
     */
    private static final class TeeGrf implements Grf {
        final LogGrf log = new LogGrf(new StringWriter());
        final DefaultGrf def = new DefaultGrf(new FontRenderContext(null, true, true));
        /** Each drawing call: the container type and the points or the text it was given. */
        final List<Object[]> calls = new ArrayList<>();

        @Override
        public void paint(Graphics g2) {
            log.paint(g2);
        }

        @Override
        public void clear() {
            log.clear();
        }

        @Override
        public void flush() {
            log.flush();
        }

        @Override
        public void line(int n, float[] x, float[] y) throws Exception {
            calls.add(new Object[] {DefaultGrfContainer.LINE, x.clone(), y.clone(), n, 0});
            log.line(n, x, y);
            def.line(n, x, y);
        }

        @Override
        public void mark(int n, float[] x, float[] y, int type) throws Exception {
            calls.add(new Object[] {DefaultGrfContainer.MARK, x.clone(), y.clone(), n, type});
            log.mark(n, x, y, type);
            def.mark(n, x, y, type);
        }

        @Override
        public void text(String text, float x, float y, String just, float upx, float upy) throws Exception {
            calls.add(new Object[] {DefaultGrfContainer.TEXT, text, null, 0, 0});
            log.text(text, x, y, just, upx, upy);
            def.text(text, x, y, just, upx, upy);
        }

        @Override
        public double attr(int attr, double value, int prim) throws Exception {
            def.attr(attr, value, prim);
            return log.attr(attr, value, prim);
        }

        @Override
        public float[] qch() throws Exception {
            return log.qch();
        }

        @Override
        public float[][] txExt(String text, float x, float y, String just, float upx, float upy) throws Exception {
            return log.txExt(text, x, y, just, upx, upy);
        }

        @Override
        public float[] scales() throws Exception {
            return log.scales();
        }

        @Override
        public int cap(int cap, int value) {
            return log.cap(cap, value);
        }
    }

    /**
     * A Plot lays out its labels from the text sizes and scales its Grf reports, so the same Plot
     * sends different calls to {@code DefaultGrf} and to {@code LogGrf}; the two are not compared
     * with each other. Instead, for every grid case, a Grf answers the Plot's queries as {@code
     * LogGrf} does and passes every drawing call to both; what {@code DefaultGrf} records must be
     * exactly the calls it was given (every point of every line and marker, which {@code LogGrf}'s
     * log abbreviates), and painting it onto an off-screen image in headless mode must succeed.
     */
    @Test
    void defaultGrfRecordsWhatItIsGiven() {
        System.setProperty("java.awt.headless", "true");
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            Plot plot = PlotDrawTest.gridCasePlot(name);
            TeeGrf grf = new TeeGrf();
            plot.setGrf(grf);
            grf.def.establishContext("grid");
            plot.grid();
            BufferedImage image = new BufferedImage(200, 150, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            try {
                grf.def.paint(g);
            } finally {
                g.dispose();
            }
            @SuppressWarnings("unchecked")
            List<DefaultGrfContainer> recorded = (List<DefaultGrfContainer>) grf.def.remove("grid");
            assertEquals(grf.calls.size(), recorded.size(), name);
            for (int i = 0; i < recorded.size(); i++) {
                Object[] call = grf.calls.get(i);
                DefaultGrfContainer cont = recorded.get(i);
                assertEquals(call[0], cont.getType(), name + " call " + i);
                if (cont.getType() == DefaultGrfContainer.TEXT) {
                    assertEquals(call[1], cont.getText(), name + " call " + i);
                } else {
                    float[] x = (float[]) call[1];
                    float[] y = (float[]) call[2];
                    int n = (Integer) call[3];
                    assertEquals(n, cont.getXPositions().length, name + " call " + i);
                    for (int k = 0; k < n; k++) {
                        assertEquals((double) x[k], cont.getXPositions()[k], name + " call " + i + " x" + k);
                        assertEquals((double) y[k], cont.getYPositions()[k], name + " call " + i + " y" + k);
                    }
                    if (cont.getType() == DefaultGrfContainer.MARK) {
                        assertEquals(call[4], cont.getInt(), name + " call " + i);
                    }
                }
            }
            assertTrue(recorded.size() > 10, name + " drew almost nothing");
        }
    }
}
