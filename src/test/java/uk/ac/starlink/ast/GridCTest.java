package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.SvgGrf;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * C's {@code ast_tester/testgrid.c} over the 24 cases of {@code fixtures/plot/cases.txt}, as C's
 * {@code run_grid_test.cmake} and the Rust port's {@code test_grid.rs} check it. The expected call
 * logs, and the {@code <text>} lines and hash of the SVG, are {@code oracle/plot_grid.json},
 * converted from the output of {@code plot_grid_probe} run against the C library at {@code
 * 51123135} with {@code grf_log.c} using PGPLOT's colours.
 *
 * <p>C's own references, {@code fixtures/plot/expected/*.svg}, were drawn on Linux with the
 * unpatched colours. {@code hpxsky-gal} has a label tie that macOS breaks differently from Linux
 * (C's check skips it, {@code skip_text_compare}), so it is a named exclusion from the comparison
 * with the capture, which was made on macOS; Java breaks it as the references do. A grid line that
 * runs along the edge between two faces of a cube or HEALPix projection ({@code cobe}, {@code tsc},
 * {@code hpxsky-gal}) is drawn on one face or the other according to the last bit of the sines and
 * cosines of the projection, which Java's {@code Math} does not reproduce, so those three are
 * named exclusions from the comparison of call logs.
 */
class GridCTest {

    private static final JsonNode CASES = ProbeData.load("plot_grid").get("CASES");

    /**
     * Cases whose labels are compared with the reference SVG only on Linux, where the references
     * were drawn. The reasons are those of {@code cases.txt}.
     */
    private static final List<String> LABEL_TIES = Arrays.asList("hpxsky-gal");

    /**
     * Cases whose call logs are not compared with C's, each drawn along the edge between two faces
     * of its projection; {@code theExcludedLogsStillDiffer} fails when one starts to match.
     */
    private static final List<String> LOG_TIES = Arrays.asList("cobe", "tsc", "hpxsky-gal");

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
        try (SvgGrf grf = new SvgGrf(svg)) {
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

    private static boolean logsComparable(String name) {
        return !LOG_TIES.contains(name);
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
            if (!logsComparable(name)) {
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
            if (!logsComparable(name)) {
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
     * Where the exclusions were found, an Apple-silicon Mac, Java's last-bit differences from the
     * platform libm still change the logs of the excluded cases.
     */
    @Test
    void theExcludedLogsStillDiffer() {
        if (!(onCapturePlatform() && "aarch64".equals(System.getProperty("os.arch")))) {
            return;
        }
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            if (LOG_TIES.contains(name)) {
                assertNotEquals(
                        c.get(1).textValue(), logOfGrid(name, ""), name + " now matches C's log; remove its exclusion");
            }
        }
    }
}
