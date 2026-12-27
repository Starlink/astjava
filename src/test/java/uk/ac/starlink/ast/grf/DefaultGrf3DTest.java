package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.Grf3D;
import uk.ac.starlink.ast.Plot3D;
import uk.ac.starlink.ast.Plot3DCases;

/** {@link DefaultGrf3D}: what it measures, and what it paints on images that are not on a screen. */
class DefaultGrf3DTest {

    private static final double[] UNIT = {0, 0, 0, 1, 1, 1};
    private static final int WIDTH = 600;
    private static final int HEIGHT = 500;

    /** A plane tilted to every axis, in which text is seen from the front and the right way up. */
    private static final float[] TILT_NORM = {0.5f, 0.3f, 0.8f};

    private static final float[] TILT_UP = {0.1f, 0.2f, 1f};

    private static DefaultGrf3D onUnitBox() {
        DefaultGrf3D grf = new DefaultGrf3D();
        grf.setGraphicsBox(UNIT);
        return grf;
    }

    /** A picture of what the object has, on black. */
    private static BufferedImage picture(DefaultGrf3D grf, int width, int height) {
        BufferedImage im = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        grf.paint(g, width, height);
        g.dispose();
        return im;
    }

    private static BufferedImage picture(DefaultGrf3D grf) {
        return picture(grf, WIDTH, HEIGHT);
    }

    /** The bounds of the pixels that are not black, null if there are none. */
    private static Rectangle ink(BufferedImage im) {
        Rectangle r = null;
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                if ((im.getRGB(x, y) & 0xffffff) != 0) {
                    Rectangle p = new Rectangle(x, y, 1, 1);
                    r = r == null ? p : r.union(p);
                }
            }
        }
        return r;
    }

    private static int count(BufferedImage im, int rgb) {
        int n = 0;
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                n += (im.getRGB(x, y) & 0xffffff) == rgb ? 1 : 0;
            }
        }
        return n;
    }

    private static void white(DefaultGrf3D grf) {
        for (int prim : new int[] {Grf.GRF__LINE, Grf.GRF__TEXT, Grf.GRF__MARK}) {
            grf.attr(Grf.GRF__COLOUR, 1, prim);
        }
    }

    private static Shape quad(DefaultGrf3D grf, float[][] box) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < 4; i++) {
            double[] p = grf.toPage(box[0][i], box[1][i], box[2][i], WIDTH, HEIGHT);
            if (i == 0) {
                path.moveTo(p[0], p[1]);
            } else {
                path.lineTo(p[0], p[1]);
            }
        }
        path.closePath();
        return path;
    }

    /** Every pixel of the text lies in the projection of the box txExt gives, for each justification. */
    @Test
    void textLiesInTheBoxMeasuredForIt() {
        float[] ref = {0.5f, 0.5f, 0.5f};
        for (String just : new String[] {"TL", "TC", "TR", "CL", "CC", "CR", "BL", "BC", "BR", "ML", "MC", "MR"}) {
            DefaultGrf3D grf = onUnitBox();
            white(grf);
            grf.setCharHeight(0.08);
            grf.text("Right Agj", ref, just, TILT_UP, TILT_NORM);
            float[][] box = grf.txExt("Right Agj", ref, just, TILT_UP, TILT_NORM);
            BufferedImage im = picture(grf);
            assertNotNull(ink(im));
            Shape shape = quad(grf, box);
            // An antialiased edge reaches at most a pixel beyond the outline.
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    if ((im.getRGB(x, y) & 0xffffff) != 0) {
                        assertTrue(shape.intersects(x - 1, y - 1, 3, 3), just + " " + x + "," + y);
                    }
                }
            }
            Rectangle2D b = shape.getBounds2D();
            assertTrue(ink(im).getWidth() > 0.7 * b.getWidth(), just);
        }
    }

    /** The reference point is where the justification says in the measured box. */
    @Test
    void theReferencePointIsWhereTheJustificationSays() {
        DefaultGrf3D grf = onUnitBox();
        float[] up = {0, 1, 0};
        float[] norm = {0, 0, 1};
        float[][] bl = grf.txExt("Text", new float[] {0, 0, 0}, "BL", up, norm);
        assertEquals(0f, bl[0][0], 1e-7f);
        assertTrue(bl[1][0] < 0f && bl[1][2] > 0f);
        assertArrayEquals(new float[] {0, 0, 0}, bl[3], 1e-7f);
        float[][] tr = grf.txExt("Text", new float[] {0, 0, 0}, "TR", up, norm);
        assertEquals(0f, tr[0][1], 1e-7f);
        assertEquals(0f, tr[1][2], 1e-7f);
        assertArrayEquals(new float[4], grf.txExt("", new float[] {1, 1, 1}, "TR", up, norm)[0]);
    }

    /** The fraction of the ink of a picture of an "L" that is in its left half: more than half when it reads normally. */
    private static double leftShare(BufferedImage im) {
        Rectangle r = ink(im);
        double left = 0;
        double all = 0;
        for (int y = r.y; y < r.y + r.height; y++) {
            for (int x = r.x; x < r.x + r.width; x++) {
                int v = im.getRGB(x, y) & 0xff;
                all += v;
                left += x < r.x + r.width / 2.0 ? v : 0;
            }
        }
        return left / all;
    }

    private static double lowerShare(BufferedImage im) {
        Rectangle r = ink(im);
        double low = 0;
        double all = 0;
        for (int y = r.y; y < r.y + r.height; y++) {
            for (int x = r.x; x < r.x + r.width; x++) {
                int v = im.getRGB(x, y) & 0xff;
                all += v;
                low += y > r.y + r.height / 2.0 ? v : 0;
            }
        }
        return low / all;
    }

    /** M puts the bottom of the measured box, below the descenders, at the reference point, and B the baseline. */
    @Test
    void bottomAndBaselineDiffer() {
        float[] ref = {0.5f, 0.5f, 0.5f};
        float[] up = {0, 0, 1};
        float[] norm = {1, 0, 0};
        DefaultGrf3D grf = onUnitBox();
        float[][] m = grf.txExt("Agj", ref, "MC", up, norm);
        float[][] b = grf.txExt("Agj", ref, "BC", up, norm);
        assertEquals(0.5f, m[2][0], 1e-6f);
        assertTrue(b[2][0] < 0.5f - 0.1f * grf.qch(), "the box of B starts at " + b[2][0]);
        assertEquals(m[2][3] - m[2][0], b[2][3] - b[2][0], 1e-6f);
        // The baseline is as far above the bottom in each.
        assertEquals(m[3][2] - m[2][0], b[3][2] - b[2][0], 1e-6f);
    }

    /** Text on the floor, seen from just above or below it, still reads normally. */
    @Test
    void textSeenNearlyEdgeOnReadsNormally() {
        for (boolean perspective : new boolean[] {true, false}) {
            for (double elevation : new double[] {-20, -6, -3, 3, 6, 20}) {
                DefaultGrf3D grf = onUnitBox();
                white(grf);
                grf.setCharHeight(0.3);
                grf.setCamera(Camera3D.automatic(UNIT)
                        .withAzimuth(0)
                        .withElevation(elevation)
                        .withZoom(1.4)
                        .withPerspective(perspective));
                grf.text("L", new float[] {0.5f, 0.5f, 0f}, "CC", new float[] {-1, 0, 0}, new float[] {0, 0, 1});
                BufferedImage im = picture(grf, 2400, 2000);
                String where = elevation + " degrees, " + (perspective ? "perspective" : "orthographic");
                assertTrue(leftShare(im) > 0.55, where + " left " + leftShare(im));
                assertTrue(lowerShare(im) > 0.52, where + " low " + lowerShare(im));
            }
        }
    }

    /**
     * Text seen from the front, from behind, upside down and both reads normally, and stays on the
     * same side of its reference point in space.
     */
    @Test
    void textThatIsTurnedReadsNormallyAndKeepsItsPlace() {
        float[] ref = {0.5f, 0.5f, 0.5f};
        for (float[] norm : new float[][] {{1, 0, 0}, {-1, 0, 0}}) {
            for (float[] up : new float[][] {{0, 0, 1}, {0, 0, -1}}) {
                DefaultGrf3D grf = onUnitBox();
                white(grf);
                grf.setCharHeight(0.2);
                grf.setCamera(
                        Camera3D.automatic(UNIT).withAzimuth(0).withElevation(0).withPerspective(false));
                grf.text("L", ref, "BL", up, norm);
                BufferedImage im = picture(grf);
                String where = Arrays.toString(norm) + Arrays.toString(up);
                assertTrue(leftShare(im) > 0.6, where);
                assertTrue(lowerShare(im) > 0.55, where);

                // Bottom left: along the baseline, up x norm, and up from it. The screen has y to
                // the right and z up it here.
                double[] at = grf.toPage(ref[0], ref[1], ref[2], WIDTH, HEIGHT);
                Rectangle r = ink(im);
                double right = up[2] * norm[0] * (r.getCenterX() - at[0]);
                double above = up[2] * (at[1] - r.getCenterY());
                assertTrue(right > 0, where + right);
                assertTrue(above > 0, where + above);
            }
        }
    }

    /** With the eye far along x, text twice as far from it is half as high. */
    @Test
    void textFurtherAwayIsSmaller() {
        Camera3D camera = Camera3D.automatic(UNIT).withAzimuth(0).withElevation(0);
        double eye = camera.getProjection().getEye()[0];
        int[] heights = new int[2];
        for (int i = 0; i < 2; i++) {
            DefaultGrf3D grf = onUnitBox();
            white(grf);
            grf.setCharHeight(0.4);
            grf.setCamera(camera);
            grf.text(
                    "H",
                    new float[] {(float) (eye - (i + 1) * (eye - 0.5)), 0.5f, 0.5f},
                    "CC",
                    new float[] {0, 0, 1},
                    new float[] {1, 0, 0});
            heights[i] = ink(picture(grf)).height;
        }
        assertEquals(heights[0] / 2.0, heights[1], 1.5);
    }

    /** Text along an axis that recedes lies along the projection of that axis. */
    @Test
    void textLiesAlongItsAxis() {
        DefaultGrf3D grf = onUnitBox();
        white(grf);
        grf.setCharHeight(0.05);
        // On the top face, reading along -y: the axis recedes up the page.
        grf.text("------------------------", new float[] {1, 1, 1}, "BL", new float[] {1, 0, 0}, new float[] {0, 0, 1});
        BufferedImage im = picture(grf);
        double[] a = grf.toPage(1, 1, 1, WIDTH, HEIGHT);
        double[] b = grf.toPage(1, 0, 1, WIDTH, HEIGHT);
        double want = (b[1] - a[1]) / (b[0] - a[0]);
        assertTrue(Math.abs(want) > 0.1, "the axis is level");
        // The slope of the ink by least squares.
        double n = 0;
        double sx = 0;
        double sy = 0;
        double sxx = 0;
        double sxy = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int v = im.getRGB(x, y) & 0xff;
                n += v;
                sx += (double) v * x;
                sy += (double) v * y;
                sxx += (double) v * x * x;
                sxy += (double) v * x * y;
            }
        }
        double slope = (n * sxy - sx * sy) / (n * sxx - sx * sx);
        assertEquals(Math.toDegrees(Math.atan(want)), Math.toDegrees(Math.atan(slope)), 2.0);
    }

    private static DefaultGrf3D oneLine(int attr, double value) {
        DefaultGrf3D grf = onUnitBox();
        white(grf);
        grf.setCamera(Camera3D.automatic(UNIT).withAzimuth(0).withElevation(0));
        grf.attr(attr, value, Grf.GRF__LINE);
        grf.line(2, new float[] {1, 1}, new float[] {0, 1}, new float[] {0.5f, 0.5f});
        return grf;
    }

    @Test
    void widthStyleAndColourReachThePicture() {
        BufferedImage plain = picture(oneLine(Grf.GRF__WIDTH, 1));
        BufferedImage wide = picture(oneLine(Grf.GRF__WIDTH, 5));
        assertTrue(ink(plain).height <= 2, ink(plain).toString());
        assertTrue(ink(wide).height >= 5 && ink(wide).height <= 6, ink(wide).toString());
        BufferedImage dashed = picture(oneLine(Grf.GRF__STYLE, 2));
        assertTrue(ink(dashed).width > 250, ink(dashed).toString());
        long gaps = 0;
        Rectangle r = ink(dashed);
        for (int x = r.x; x < r.x + r.width; x++) {
            gaps += (dashed.getRGB(x, r.y) & 0xffffff) == 0 ? 1 : 0;
        }
        assertTrue(gaps > r.width / 4 && gaps < 3 * r.width / 4, "gaps " + gaps);
        assertTrue(count(picture(wide(2)), 0xff0000) > 1000);
        assertTrue(count(picture(wide(0x123456)), 0x123456) > 1000);
    }

    private static DefaultGrf3D wide(int colour) {
        DefaultGrf3D grf = oneLine(Grf.GRF__WIDTH, 5);
        grf.clear();
        grf.attr(Grf.GRF__COLOUR, colour, Grf.GRF__LINE);
        grf.line(2, new float[] {1, 1}, new float[] {0, 1}, new float[] {0.5f, 0.5f});
        return grf;
    }

    @Test
    void attributesAreKeptForEachPrimitive() {
        DefaultGrf3D grf = new DefaultGrf3D();
        double before = grf.attr(Grf.GRF__WIDTH, 3, Grf.GRF__LINE);
        assertEquals(1.0, before);
        assertEquals(3.0, grf.attr(Grf.GRF__WIDTH, DefaultGrf.BAD, Grf.GRF__LINE));
        assertEquals(1.0, grf.attr(Grf.GRF__WIDTH, DefaultGrf.BAD, Grf.GRF__TEXT));
        double colour = grf.attr(Grf.GRF__COLOUR, 2, Grf.GRF__MARK);
        assertEquals(2.0, grf.attr(Grf.GRF__COLOUR, colour, Grf.GRF__MARK));
        assertEquals(colour, grf.attr(Grf.GRF__COLOUR, DefaultGrf.BAD, Grf.GRF__MARK));
        AstException e = assertThrows(AstException.class, () -> grf.attr(77, 1, Grf.GRF__LINE));
        assertEquals(AstException.AST__GRFER, e.getStatus());
    }

    @Test
    void theHeightOfACharacterFollowsTheBoxTheTextSizeAndTheSetting() {
        DefaultGrf3D grf = new DefaultGrf3D();
        assertEquals(1f / 30f, grf.qch());
        grf.setGraphicsBox(new double[] {100, 0, 0, 0, 200, 60});
        assertEquals(4f, grf.qch());
        assertEquals(4.0, grf.getCharHeight(), 1e-15);
        grf.attr(Grf.GRF__SIZE, 2, Grf.GRF__TEXT);
        assertEquals(8f, grf.qch());
        grf.setCharHeight(3);
        assertEquals(6f, grf.qch());
        grf.attr(Grf.GRF__SIZE, -1, Grf.GRF__TEXT);
        assertEquals(3f, grf.qch());
        for (double bad : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> grf.setCharHeight(bad));
        }
    }

    @Test
    void aFontChangesTheMeasureAndThePicture() {
        DefaultGrf3D grf = onUnitBox();
        float[] ref = {0, 0, 0};
        float[] up = {0, 0, 1};
        float[] norm = {1, 0, 0};
        float narrow = grf.txExt("iiii", ref, "BL", up, norm)[1][1];
        grf.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 30));
        assertTrue(grf.txExt("iiii", ref, "BL", up, norm)[1][1] > 1.3f * narrow);
    }

    @Test
    void markersAreDrawn() {
        DefaultGrf3D grf = onUnitBox();
        white(grf);
        grf.mark(1, new float[] {0.5f}, new float[] {0.5f}, new float[] {0.5f}, 9, new float[] {0, 0, 1});
        Rectangle r = ink(picture(grf));
        double[] at = grf.toPage(0.5, 0.5, 0.5, WIDTH, HEIGHT);
        assertEquals(at[0], r.getCenterX(), 1.0);
        assertEquals(at[1], r.getCenterY(), 1.0);
        grf.attr(Grf.GRF__SIZE, 3, Grf.GRF__MARK);
        grf.mark(1, new float[] {0.5f}, new float[] {0.5f}, new float[] {0.5f}, 9, new float[] {0, 0, 1});
        assertTrue(ink(picture(grf)).width > 2 * r.width);
    }

    /** The box under a text is blanked, when a background is set. */
    @Test
    void aBackgroundBlanksTheBoxUnderText() {
        DefaultGrf3D grf = onUnitBox();
        white(grf);
        grf.setCamera(Camera3D.automatic(UNIT).withAzimuth(0).withElevation(0));
        grf.line(2, new float[] {1, 1}, new float[] {0, 1}, new float[] {0.5f, 0.5f});
        grf.setCharHeight(0.2);
        grf.text("L L", new float[] {1, 0.5f, 0.5f}, "CC", new float[] {0, 0, 1}, new float[] {1, 0, 0});
        assertNull(grf.getBackground());
        assertEquals(0, count(picture(grf), 0x0000ff));
        grf.setBackground(Color.BLUE);
        assertSame(Color.BLUE, grf.getBackground());
        assertTrue(count(picture(grf), 0x0000ff) > 500);
    }

    /** Counts what a Plot3D asks for. */
    private static final class Counting extends DefaultGrf3D {
        private int lines;

        @Override
        public void line(int n, float[] x, float[] y, float[] z) {
            lines++;
            super.line(n, x, y, z);
        }
    }

    private static Plot3DCases.Row row(String name) {
        return Plot3DCases.rows().stream()
                .filter(r -> r.name.equals(name))
                .findFirst()
                .orElseThrow(IllegalArgumentException::new);
    }

    /** An image does not tell its graphics how large it is, so a size has to come from elsewhere. */
    @Test
    void paintingOnAnImageNeedsASize() {
        DefaultGrf3D grf = new DefaultGrf3D();
        white(grf);
        Plot3D plot = row("test1").build(grf);
        plot.grid();
        BufferedImage im = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> plot.paint(g));
        assertTrue(e.getMessage().contains("clip"), e.getMessage());
        grf.paint(g, WIDTH, HEIGHT);
        g.dispose();
        assertTrue(ink(im).width > WIDTH / 2);
    }

    @Test
    void anotherViewpointDrawsNothingAgain() {
        Counting grf = new Counting();
        Plot3D plot = row("test1").build(grf);
        white(grf);
        plot.grid();
        int lines = grf.lines;
        assertTrue(lines > 50);
        BufferedImage im = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setClip(0, 0, WIDTH, HEIGHT);
        plot.paint(g);
        g.dispose();
        Rectangle first = ink(im);
        assertTrue(first.width > WIDTH / 2 && first.height > HEIGHT / 2, first.toString());
        grf.setCamera(Camera3D.automatic(new double[] {-1, -1, -1, 1, 1, 1}).withAzimuth(200));
        assertNotNull(ink(picture(grf)));
        assertEquals(lines, grf.lines);
        plot.clear();
        assertNull(ink(picture(grf)));
    }

    /** A new Plot3D, and one read from a dump, has a DefaultGrf3D that knows the graphics box. */
    @Test
    void aPlot3DHasADefaultGrf3D() {
        Plot3D plot = new Plot3D(null, new float[] {0, 0, 0, 100, 100, 100}, new double[] {0, 0, 0, 10, 20, 30});
        DefaultGrf3D grf = (DefaultGrf3D) plot.getGrf3D();
        assertEquals(10.0 / 3.0, grf.getCharHeight(), 1e-12);
        DefaultGrf3D mine = new DefaultGrf3D();
        plot.setGrf3D(mine);
        assertEquals(10.0 / 3.0, mine.getCharHeight(), 1e-12);
        DefaultGrf3D told = onUnitBox();
        plot.setGrf3D(told);
        assertEquals(1.0 / 30.0, told.getCharHeight(), 1e-15);
        plot.grid();
    }

    /** A box of any shape is wholly in the automatic picture, with labels that can be read. */
    @Test
    void aBoxOfAnyShapeIsInThePicture() {
        for (double[] box : new double[][] {UNIT, {0, 0, 0, 100, 100, 100}, {0, 0, 0, 1, 2, 0.1}, {1, 1, 1, 0, 0, 0}}) {
            DefaultGrf3D grf = new DefaultGrf3D();
            grf.setGraphicsBox(box);
            for (int i = 0; i < 8; i++) {
                double[] p =
                        grf.toPage(box[(i & 1) * 3], box[(i >> 1 & 1) * 3 + 1], box[(i >> 2) * 3 + 2], WIDTH, HEIGHT);
                assertTrue(p[0] > 0 && p[0] < WIDTH && p[1] > 0 && p[1] < HEIGHT, Arrays.toString(p));
            }
            // Text facing the eye's side of the box, at its centre.
            white(grf);
            grf.text(
                    "H",
                    new float[] {
                        (float) (box[0] + box[3]) / 2, (float) (box[1] + box[4]) / 2, (float) (box[2] + box[5]) / 2
                    },
                    "CC",
                    new float[] {0, 0, 1},
                    new float[] {1, 1, 0});
            int high = ink(picture(grf)).height;
            assertTrue(high >= 4 && high <= 35, Arrays.toString(box) + " " + high);
        }
    }

    /** Without a graphics box, the automatic view is of what was drawn. */
    @Test
    void theAutomaticViewWithoutABoxIsOfWhatWasDrawn() {
        DefaultGrf3D grf = new DefaultGrf3D();
        assertNull(ink(picture(grf)));
        white(grf);
        grf.line(3, new float[] {10, 14, 14}, new float[] {5, 5, 9}, new float[] {0, 3, 4});
        Rectangle r = ink(picture(grf));
        assertTrue(r.width > WIDTH / 4 && r.x > 0 && r.x + r.width < WIDTH, r.toString());
        // A line along one axis alone, and a point, have no box to look at.
        DefaultGrf3D flat = new DefaultGrf3D();
        white(flat);
        flat.line(2, new float[] {3, 3}, new float[] {4, 4}, new float[] {5, 5});
        picture(flat);
    }

    /** A line that passes behind the eye is cut there and still drawn in front of it. */
    @Test
    void aLineIsCutAtTheEye() {
        DefaultGrf3D grf = onUnitBox();
        white(grf);
        Camera3D camera = Camera3D.automatic(UNIT).withAzimuth(0).withElevation(0);
        grf.setCamera(camera);
        double eye = camera.getProjection().getEye()[0];
        // From the middle of the box to behind the eye, passing to the side that is right on the
        // page: what is behind the eye would be on the left if it were projected.
        grf.line(2, new float[] {0.5f, (float) (2 * eye)}, new float[] {0.5f, 0.9f}, new float[] {0.5f, 0.5f});
        Rectangle r = ink(picture(grf));
        double[] start = grf.toPage(0.5, 0.5, 0.5, WIDTH, HEIGHT);
        assertEquals(start[0], r.x, 1.5);
        assertTrue(r.x + r.width >= WIDTH - 1, r.toString());
        // Wholly behind it: nothing.
        grf.clear();
        grf.line(2, new float[] {20, 30}, new float[] {0, 1}, new float[] {0, 1});
        grf.text("Behind", new float[] {20, 0.5f, 0.5f}, "CC", new float[] {0, 0, 1}, new float[] {1, 0, 0});
        grf.mark(1, new float[] {20}, new float[] {0.5f}, new float[] {0.5f}, 9, new float[] {0, 0, 1});
        assertNull(ink(picture(grf)));
        // Positions that are not numbers break a line and draw nothing.
        grf.line(3, new float[] {0, Float.NaN, 1}, new float[] {0, 0, 0}, new float[] {0, 0, 0});
        grf.mark(1, new float[] {Float.POSITIVE_INFINITY}, new float[] {0}, new float[] {0}, 9, new float[] {0, 0, 1});
        assertNull(ink(picture(grf)));
    }

    /** A viewpoint whose eye is at {@code eye}, looking along {@code -x}. */
    private static Camera3D from(double... eye) {
        // The eye is a multiple of the side of the box from the centre, so a small box brings it in.
        double side = 0.01;
        double[] box = new double[6];
        double[] at = Camera3D.automatic(new double[] {0, 0, 0, side, side, side})
                .withAzimuth(0)
                .withElevation(0)
                .getProjection()
                .getEye();
        for (int i = 0; i < 3; i++) {
            box[i] = eye[i] - at[i];
            box[i + 3] = box[i] + side;
        }
        return Camera3D.automatic(box).withAzimuth(0).withElevation(0);
    }

    /** The part of a line in front of the eye, on the page, or null. */
    private static Line2D seen(DefaultGrf3D grf, double[] a, double[] b) {
        double[] p = null;
        double[] q = null;
        for (int i = 0; i <= 4000; i++) {
            double t = i / 4000.0;
            double[] at =
                    grf.toPage(a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]), a[2] + t * (b[2] - a[2]), 300, 250);
            if (at != null) {
                p = p == null ? at : p;
                q = at;
            }
        }
        return p == null ? null : new Line2D.Double(p[0], p[1], q[0], q[1]);
    }

    /**
     * With the eye inside the box, on a face of it and beside an edge, every painted pixel is on one of
     * the lines and the lines that cross the page are painted: none is flung across or lost.
     */
    @Test
    void linesArePaintedWhereTheyAreFromInsideTheBox() {
        double[][] ends = new double[12][];
        int n = 0;
        for (int axis = 0; axis < 3; axis++) {
            for (int k = 0; k < 4; k++) {
                double[] e = new double[6];
                e[(axis + 1) % 3] = k & 1;
                e[(axis + 2) % 3] = k >> 1;
                e[3 + (axis + 1) % 3] = k & 1;
                e[3 + (axis + 2) % 3] = k >> 1;
                e[3 + axis] = 1;
                ends[n++] = e;
            }
        }
        for (double[] eye : new double[][] {{0.5, 0.5, 0.5}, {0.9, 0.2, 0.7}, {0.5, 0.5, 0}, {0.5, 0.01, 0.01}}) {
            DefaultGrf3D grf = onUnitBox();
            white(grf);
            grf.setCamera(from(eye).withZoom(0.15));
            assertArrayEquals(eye, grf.getCamera().getProjection().getEye(), 1e-12);
            List<Line2D> lines = new ArrayList<>();
            for (double[] e : ends) {
                grf.line(
                        2,
                        new float[] {(float) e[0], (float) e[3]},
                        new float[] {(float) e[1], (float) e[4]},
                        new float[] {(float) e[2], (float) e[5]});
                Line2D line = seen(grf, Arrays.copyOfRange(e, 0, 3), Arrays.copyOfRange(e, 3, 6));
                if (line != null) {
                    lines.add(line);
                }
            }
            BufferedImage im = picture(grf, 300, 250);
            String where = Arrays.toString(eye);
            assertNotNull(ink(im), where);
            for (int y = 0; y < 250; y++) {
                for (int x = 0; x < 300; x++) {
                    if ((im.getRGB(x, y) & 0xffffff) != 0) {
                        double cx = x + 0.5;
                        double cy = y + 0.5;
                        assertTrue(
                                lines.stream().anyMatch(l -> l.ptSegDist(cx, cy) < 2.0),
                                where + " has paint at " + x + "," + y);
                    }
                }
            }
            for (Line2D line : lines) {
                for (int i = 0; i <= 1000; i++) {
                    int x = (int) Math.floor(line.getX1() + i / 1000.0 * (line.getX2() - line.getX1()));
                    int y = (int) Math.floor(line.getY1() + i / 1000.0 * (line.getY2() - line.getY1()));
                    if (x > 1 && x < 298 && y > 1 && y < 248) {
                        boolean painted = false;
                        for (int k = 0; k < 9; k++) {
                            painted |= (im.getRGB(x - 1 + k % 3, y - 1 + k / 3) & 0xffffff) != 0;
                        }
                        assertTrue(painted, where + " has no paint at " + x + "," + y);
                    }
                }
            }
        }
    }

    /** Every grid that C's fixtures draw, seen along a face, from above and at the limits of the zoom. */
    @Test
    void everyGridIsPaintedFromExtremeViewpoints() {
        for (Plot3DCases.Row row : Plot3DCases.rows()) {
            if (!row.actions.contains("grid") || row.actions.contains("curve")) {
                continue;
            }
            DefaultGrf3D grf = new DefaultGrf3D();
            row.build(grf).grid();
            white(grf);
            float[] b = row.graphbox;
            double[] box = {b[0], b[1], b[2], b[3], b[4], b[5]};
            Camera3D auto = Camera3D.automatic(box);
            for (double[] v : new double[][] {{0, 0, 1}, {90, 0, 20}, {33, 89, 1}, {-100, -89, 0.05}, {45, 0, 20}}) {
                Camera3D c = auto.withAzimuth(v[0]).withElevation(v[1]).withZoom(v[2]);
                grf.setCamera(c);
                assertDoesNotThrow(() -> picture(grf, 200, 150), row.name);
                grf.setCamera(c.withPerspective(false));
                assertDoesNotThrow(() -> picture(grf, 200, 150), row.name);
            }
            // The eye in the middle of the box, and in the plane of its first X-Y face.
            for (double z : new double[] {0.5 * (b[2] + b[5]), b[2]}) {
                grf.setCamera(from(0.5 * (b[0] + b[3]), 0.5 * (b[1] + b[4]), z));
                assertDoesNotThrow(() -> picture(grf, 200, 150), row.name);
            }
        }
    }

    @Test
    void theGraphicsIsLeftAsItWas() {
        DefaultGrf3D grf = oneLine(Grf.GRF__WIDTH, 5);
        BufferedImage im = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        Color colour = g.getColor();
        Object stroke = g.getStroke();
        grf.paint(g, WIDTH, HEIGHT);
        assertEquals(colour, g.getColor());
        assertEquals(stroke, g.getStroke());
        assertNull(g.getClip());
        g.dispose();
    }

    @Test
    void argumentsThatCannotBeUsedAreRefused() {
        Grf3D grf = onUnitBox();
        AstException n = assertThrows(
                AstException.class, () -> grf.line(2, new float[] {1}, new float[] {1, 2}, new float[] {1, 2}));
        assertEquals(AstException.AST__GRFER, n.getStatus());
        AstException up = assertThrows(
                AstException.class,
                () -> grf.text("a", new float[3], "CC", new float[] {0, 0, 1}, new float[] {0, 0, 2}));
        assertEquals(AstException.AST__GRFER, up.getStatus());
        assertEquals(0, grf.cap(Grf.GRF__ESC, 1));
    }
}
