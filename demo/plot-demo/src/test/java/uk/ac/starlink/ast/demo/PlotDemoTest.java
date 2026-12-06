package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.Plot;
import uk.ac.starlink.ast.grf.DefaultGrf;
import uk.ac.starlink.ast.grf.LogGrf;
import uk.ac.starlink.ast.grf.SvgGrf;

/** The tool's logic, which needs no window. */
class PlotDemoTest {

    private static Path fixtures;
    private static List<GridCase> cases;

    @BeforeAll
    static void loadCases() throws IOException {
        fixtures = Fixtures.locate();
        cases = Cases.load(fixtures);
    }

    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    @Test
    void everyCaseHasItsHeader() {
        assertEquals(24, cases.size());
        for (GridCase c : cases) {
            assertFalse(c.header().isEmpty(), c.name());
            assertTrue(c.head().endsWith(".head"), c.name());
        }
    }

    @Test
    void thePlotBoxIsGivenOrTheHeadersPixelGrid() {
        GridCase aitoff = cases.get(0);
        assertEquals("aitoff", aitoff.name());
        assertEquals(10.0, Cases.plotBox(aitoff)[0], 0.0);
        GridCase zpx = null;
        for (GridCase c : cases) {
            if ("zpx".equals(c.name())) {
                zpx = c;
            }
        }
        double[] box = Cases.plotBox(zpx);
        assertEquals(0.5, box[0], 0.0);
        assertEquals(0.5, box[1], 0.0);
        assertTrue(box[2] > 0.5 && box[3] > 0.5);
    }

    @Test
    void theGraphicsBoxKeepsTheAspectRatio() {
        assertBox(300, 50, 400, 400, Cases.graphicsBox(1000, 500, new double[] {0, 0, 100, 100}));
        assertBox(50, 400, 400, 200, Cases.graphicsBox(500, 1000, new double[] {0, 0, 200, 100}));
        // An aspect ratio of 100 counts as 1.
        assertBox(300, 50, 400, 400, Cases.graphicsBox(1000, 500, new double[] {0, 0, 1, 100}));
    }

    private static void assertBox(float x, float y, float w, float h, Rectangle2D.Float got) {
        assertEquals(x, got.x, 1e-3f);
        assertEquals(y, got.y, 1e-3f);
        assertEquals(w, got.width, 1e-3f);
        assertEquals(h, got.height, 1e-3f);
    }

    @Test
    void testgridsBoxIsCentredOnItsPage() {
        float[] box = Cases.testgridBox(new double[] {0, 0, 200, 100});
        assertEquals(0.1f, box[0], 1e-6f);
        assertEquals(0.9f, box[2], 1e-6f);
        assertEquals(0.5f - 0.2f, box[1], 1e-6f);
        assertEquals(0.5f + 0.2f, box[3], 1e-6f);
    }

    @Test
    void theJavaSvgDrawsWithEqualAspect() throws DrawException {
        String svg = Plots.drawSvg(cases.get(0), cases.get(0).attr());
        assertTrue(svg.contains("font-family=\"Helvetica, Arial, 'Liberation Sans', sans-serif\""), svg);
    }

    @Test
    void everyCaseDrawsThroughEachBackend() throws DrawException {
        for (GridCase c : cases) {
            DefaultGrf live = Plots.drawLive(c, c.attr(), 800, 600, FRC, Color.BLACK);
            BufferedImage image = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
            live.paint(image.createGraphics());

            StringWriter svg = new StringWriter();
            try (SvgGrf grf = new SvgGrf(svg)) {
                Plots.drawGrid(Plots.svgPlot(c, c.attr()), grf);
            }
            assertTrue(svg.toString().contains("<polyline"), c.name());

            StringWriter log = new StringWriter();
            try (LogGrf grf = new LogGrf(log)) {
                Plots.drawGrid(Plots.livePlot(c, c.attr(), 800, 600), grf);
            }
            assertTrue(log.toString().contains("GLine"), c.name());
        }
    }

    @Test
    void theCommittedReferenceHasColourOneRedAndThePatchedOneWhite() throws IOException {
        String committed = ReferenceSvg.committed(fixtures, cases.get(0));
        assertTrue(committed.contains("#ff0000"));
        String patched = ReferenceSvg.patched(committed);
        assertFalse(patched.contains("#ff0000"));
        assertTrue(patched.contains("#ffffff"));
    }

    @Test
    void aBadAttributeIsReportedAsPlotSetReportsIt() throws DrawException {
        GridCase c = cases.get(0);
        Plot plot = Plots.livePlot(c, "", 800, 600);
        AstException expected = assertThrows(AstException.class, () -> plot.set("Labelling=sideways"));
        DrawException got = assertThrows(DrawException.class, () -> Plots.applySettings(plot, "Labelling=sideways"));
        assertEquals(expected.getMessage(), got.getMessage());
        assertThrows(DrawException.class, () -> Plots.drawLive(c, "nosuch=1", 800, 600, FRC, Color.BLACK));
        Plots.applySettings(plot, "Labelling=int,Colour(axes)=3");
    }

    @Test
    void aTinyPanelIsRefusedWithAMessage() {
        GridCase c = cases.get(0);
        for (int[] size : new int[][] {{0, 0}, {99, 500}, {500, 99}}) {
            DrawException e = assertThrows(DrawException.class, () -> Plots.drawLive(c, "", size[0], size[1], FRC, Color.BLACK));
            assertEquals(Plots.TOO_SMALL, e.getMessage());
        }
    }

    @Test
    void onlyCarLinOneIsAcceptedAsAFitsChanSetting() {
        GridCase c = new GridCase("x", "x.head", cases.get(0).header(), "", "carlin=0", null, "");
        DrawException e = assertThrows(DrawException.class, () -> Plots.livePlot(c, "", 800, 600));
        assertTrue(e.getMessage().contains("carlin=0"), e.getMessage());
        assertEquals(AstException.AST__BADAT, e.status());
    }

    private static boolean hasLitPixel(java.awt.Component panel) {
        panel.setSize(400, 300);
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        panel.paint(g);
        g.dispose();
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 400; x++) {
                if ((image.getRGB(x, y) & 0xffffff) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void thePanelsPaintEveryCaseWithoutAWindow() throws Exception {
        for (GridCase c : cases) {
            SvgPanel java = new SvgPanel();
            java.setSvg(Plots.drawSvg(c, c.attr()));
            assertTrue(hasLitPixel(java), c.name() + " (Java SVG)");
            SvgPanel reference = new SvgPanel();
            reference.setSvg(ReferenceSvg.patched(ReferenceSvg.committed(fixtures, c)));
            assertTrue(hasLitPixel(reference), c.name() + " (C)");
            LivePanel live = new LivePanel();
            live.show(c, c.attr());
            assertTrue(hasLitPixel(live), c.name() + " (live)");
            assertEquals("", live.error(), c.name());
        }
    }
}
