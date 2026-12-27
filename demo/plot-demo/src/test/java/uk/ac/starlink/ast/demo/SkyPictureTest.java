package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.ArrayList;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.Plot;
import uk.ac.starlink.ast.Region;

/** The picture of a region and its cells, painted on images. */
class SkyPictureTest {

    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static List<StcsCase> cases;

    @BeforeAll
    static void load() throws Exception {
        cases = StcsCases.load(Fixtures.locate());
    }

    private static SkyPicture picture(String name) throws DrawException {
        StcsCase c = StcsCases.named(cases, name);
        return new SkyPicture(c, SkyDocument.read(c.text()));
    }

    private static BufferedImage paint(SkyPicture.Drawing drawing) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        drawing.paint(g);
        g.dispose();
        return image;
    }

    /** Whether a pixel within one of (x, y) differs from the other image's. */
    private static boolean differs(BufferedImage a, BufferedImage b, double x, double y) {
        for (int i = (int) Math.floor(x) - 1; i <= (int) Math.floor(x) + 1; i++) {
            for (int j = (int) Math.floor(y) - 1; j <= (int) Math.floor(y) + 1; j++) {
                if (a.getRGB(i, j) != b.getRGB(i, j)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Where the Plot of a view puts a position on the sky. */
    private static double[] at(Plot plot, double[] sky) {
        double[][] p = plot.tranP(1, 2, new double[][] {{sky[0]}, {sky[1]}}, false, 2);
        return new double[] {p[0][0], p[1][0]};
    }

    @Test
    void theOutlineAndTheCellsAreWhereThePlotPutsThem() throws Exception {
        SkyPicture picture = picture("ellipse");
        StcsCase c = StcsCases.named(cases, "ellipse");
        SkyDocument doc = SkyDocument.read(c.text());
        double[][] mesh = doc.region().getRegionMesh(true);
        SkyPicture.Layers outline = picture.layers(SkyPicture.Settings.NONE);
        SkyPicture.Layers cells = picture.layers(new SkyPicture.Settings(true, 8, true, false));
        SkyPicture.Layers empty = picture("allsky").layers(SkyPicture.Settings.NONE);
        Rectangle2D.Float gbox = Cases.graphicsBox(WIDTH, HEIGHT, SkyPlots.PLOT_BOX);
        int checked = 0;
        for (int m = 0; m < mesh[0].length; m += Math.max(1, mesh[0].length / 5)) {
            double[] sky = {mesh[0][m], mesh[1][m]};
            double[][] px = picture.grid().tranP(1, 2, new double[][] {{sky[0]}, {sky[1]}}, false, 2);
            for (double zoom : new double[] {1, 8, 50}) {
                SkyView view = SkyView.WHOLE.zoomed(Math.log(zoom) / Math.log(1.1), px[0][0], px[1][0]);
                assertEquals(zoom, view.zoom(), 1e-9);
                Plot plot = SkyPlots.plot(picture.grid(), "", "", gbox, view.pbox());
                BufferedImage bare = paint(picture.draw(empty, view, "", WIDTH, HEIGHT, FRC));
                BufferedImage lined = paint(picture.draw(outline, view, "", WIDTH, HEIGHT, FRC));
                double[] at = at(plot, sky);
                assertTrue(differs(bare, lined, at[0], at[1]), "outline, zoom " + zoom + " point " + m);
                BufferedImage celled = paint(picture.draw(cells, view, "", WIDTH, HEIGHT, FRC));
                for (MocCells.Cell cell : cells.cells()) {
                    double[] p = at(plot, new double[] {cell.sky()[0][0], cell.sky()[1][0]});
                    if (cell.outline() != null
                            && p[0] > gbox.getMinX() + 2
                            && p[0] < gbox.getMaxX() - 2
                            && p[1] > gbox.getMinY() + 2
                            && p[1] < gbox.getMaxY() - 2) {
                        assertTrue(differs(lined, celled, p[0], p[1]), "cell, zoom " + zoom);
                        checked++;
                    }
                }
            }
        }
        assertTrue(checked > 100, checked + " corners");
    }

    /** Shapes are made in several threads while this one draws, and are those made alone. */
    @Test
    void shapesMayBeMadeInSeveralThreadsAtOnce() throws Exception {
        SkyPicture picture = picture("compound-with-time");
        SkyPicture.Settings settings = new SkyPicture.Settings(true, 8, false, true);
        SkyPicture.Layers alone = picture.layers(settings);
        FontRenderContext frc = new FontRenderContext(null, true, true);
        ExecutorService workers = StcsTab.workers();
        try {
            List<Future<SkyPicture.Layers>> made = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                made.add(workers.submit(() -> picture.layers(settings)));
            }
            for (Future<SkyPicture.Layers> f : made) {
                picture.draw(alone, SkyView.WHOLE, "System=Galactic", 500, 500, frc);
                SkyPicture.Layers l = f.get(60, TimeUnit.SECONDS);
                assertEquals("", l.message());
                assertEquals(alone.moc().getMocString(false), l.moc().getMocString(false));
                assertEquals(
                        alone.cells().get(5).outline().getBounds2D(),
                        l.cells().get(5).outline().getBounds2D());
            }
        } finally {
            workers.shutdown();
        }
    }

    /** The whole sky is twelve cells, and the edge of the projection cuts some of them. */
    @Test
    void theCdsCellsCutByTheEdgeAreOutlined() throws Exception {
        SkyPicture picture = picture("allsky");
        SkyPicture.Layers layers = picture.layers(new SkyPicture.Settings(false, 8, true, true));
        BufferedImage image = new BufferedImage(1000, 1000, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        picture.draw(layers, SkyView.WHOLE, "", 1000, 1000, g.getFontRenderContext()).paint(g);
        g.dispose();
        // A line of the full colour is brighter than a fill, which is translucent.
        int lines = 0;
        for (int y = 0; y < 1000; y++) {
            for (int x = 0; x < 1000; x++) {
                Color c = new Color(image.getRGB(x, y));
                if (c.getRed() > 200 && c.getBlue() < 90 && c.getGreen() < 180) {
                    lines++;
                }
            }
        }
        assertTrue(lines > 200, "pixels of lines: " + lines);
    }

    /** At the highest zoom a hundredth of a pixel of the image is under half a pixel on the screen. */
    @Test
    void theOutlineIsTrueAtTheHighestZoom() throws Exception {
        for (String name : new String[] {"ellipse", "polygon", "circle-arcsec"}) {
            SkyPicture picture = picture(name);
            Region region = (Region) picture.document().region().copy();
            region.setMeshSize(1000);
            double[][] mesh = region.getRegionMesh(true);
            double[][] at = picture.grid().tranP(mesh[0].length, 2, mesh, false, 2);
            Path2D outline = picture.layers(SkyPicture.Settings.NONE).outline();
            for (int i = 0; i < at[0].length; i++) {
                double best = Double.MAX_VALUE;
                double[] p = new double[6];
                double x = 0;
                double y = 0;
                for (PathIterator it = outline.getPathIterator(null); !it.isDone(); it.next()) {
                    if (it.currentSegment(p) == PathIterator.SEG_LINETO) {
                        best = Math.min(best, Line2D.ptSegDist(x, y, p[0], p[1], at[0][i], at[1][i]));
                    }
                    x = p[0];
                    y = p[1];
                }
                assertTrue(best < 0.01, name + ": " + best);
            }
        }
    }

    @Test
    void theRegionAndItsCellsAreClippedToTheFrame() throws Exception {
        SkyPicture picture = picture("polygon");
        SkyPicture.Layers empty = picture("allsky").layers(SkyPicture.Settings.NONE);
        SkyPicture.Layers full = picture.layers(new SkyPicture.Settings(true, 8, true, true));
        SkyView view = SkyView.WHOLE.zoomed(20, 400, 500);
        BufferedImage bare = paint(picture.draw(empty, view, "", WIDTH, HEIGHT, FRC));
        BufferedImage image = paint(picture.draw(full, view, "", WIDTH, HEIGHT, FRC));
        Rectangle2D.Float gbox = Cases.graphicsBox(WIDTH, HEIGHT, SkyPlots.PLOT_BOX);
        int inside = 0;
        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                if (bare.getRGB(x, y) != image.getRGB(x, y)) {
                    assertTrue(gbox.intersects(x, y, 1, 1), x + "," + y);
                    inside++;
                }
            }
        }
        assertTrue(inside > 1000, inside + " pixels");
    }

    @Test
    void cellsStayInPlaceWhenTheGridHasAnotherSystem() throws Exception {
        SkyPicture picture = picture("polygon");
        SkyPicture.Layers layers = picture.layers(new SkyPicture.Settings(true, 8, true, false));
        SkyPicture.Drawing drawing = picture.draw(layers, SkyView.WHOLE, "System=Galactic", WIDTH, HEIGHT, FRC);
        assertEquals("", drawing.errors());
        BufferedImage galactic = paint(drawing);
        BufferedImage icrs = paint(picture.draw(layers, SkyView.WHOLE, "", WIDTH, HEIGHT, FRC));
        assertEquals(icrs.getRGB(WIDTH / 2, HEIGHT / 2), galactic.getRGB(WIDTH / 2, HEIGHT / 2));
        assertTrue((icrs.getRGB(WIDTH / 2, HEIGHT / 2) & 0xffffff) != 0);
    }

    @Test
    void aGridThatCannotBeDrawnLeavesTheRest() throws Exception {
        SkyPicture picture = picture("polygon");
        SkyPicture.Layers layers = picture.layers(new SkyPicture.Settings(true, 8, true, false));
        SkyPicture.Drawing drawing = picture.draw(layers, SkyView.WHOLE, "nosuch=1", WIDTH, HEIGHT, FRC);
        assertTrue(drawing.errors().contains("nosuch"), drawing.errors());
        assertTrue((paint(drawing).getRGB(WIDTH / 2, HEIGHT / 2) & 0xffffff) != 0);
    }

    @Test
    void theStatusSaysWhatIsDrawn() throws Exception {
        SkyPicture picture = picture("polygon");
        String status = picture.draw(
                        picture.layers(new SkyPicture.Settings(true, 8, true, true)),
                        SkyView.WHOLE.zoomed(1, 500, 500),
                        "",
                        WIDTH,
                        HEIGHT,
                        FRC)
                .status();
        assertTrue(status.contains("Order 8: 154 cells"), status);
        assertTrue(status.contains("0 missing, 0 beyond"), status);
        assertTrue(status.contains("zoom 1.1"), status);
    }
}
