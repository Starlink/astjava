package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.Grf3D;
import uk.ac.starlink.ast.Plot3DCases;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * {@link Camera3D} and {@link Projection3D} against the pictures C's {@code grf3d_log.c} drew, and
 * the camera tests of Rust {@code tests/test_grf3d.rs}, which come from C's {@code
 * ast_tester/testgrf3dlog.c}.
 */
class Camera3DTest {

    private static final double[] CUBE = {-1, -1, -1, 1, 1, 1};
    private static final double[] ORIGIN = {0, 0, 0};
    private static final double[] Z_EYE = {0, 0, 10};
    private static final double[] UP = {0, 1, 0};

    /** The size in pixels of the page of C's pictures. */
    private static final double[] PAGE = {720, 540};

    /**
     * How far from C's whole pixel a position may be. C rounds to the nearest pixel, and works in
     * single precision: a position goes through some twenty roundings of values no larger than the
     * distance of the eye, 7, on a window 2.4 across, so it is within 20 * 7 * 2^-24 / 2.4 * 720 =
     * 0.0025 pixels of the exact one.
     */
    private static final double HALF_PIXEL = 0.5025;

    /** Where C's page has the projected position. */
    private static double[] pixel(double[] window, double[] hr) {
        return new double[] {
            (hr[0] - window[0]) / (window[1] - window[0]) * PAGE[0],
            PAGE[1] - (hr[1] - window[2]) / (window[3] - window[2]) * PAGE[1]
        };
    }

    /** Records the lines drawn, and measures text as C's logging module does. */
    private static final class Lines implements Grf3D {
        private final LogGrf3D log = new LogGrf3D(new StringBuilder());
        private final List<double[][]> drawn = new ArrayList<>();

        @Override
        public void line(int n, float[] x, float[] y, float[] z) {
            double[][] line = new double[n][];
            for (int i = 0; i < n; i++) {
                line[i] = new double[] {x[i], y[i], z[i]};
            }
            drawn.add(line);
        }

        @Override
        public void paint(Graphics g) {
            log.paint(g);
        }

        @Override
        public void clear() {
            drawn.clear();
        }

        @Override
        public void flush() {
            log.flush();
        }

        @Override
        public void mark(int n, float[] x, float[] y, float[] z, int type, float[] norm) {
            log.mark(n, x, y, z, type, norm);
        }

        @Override
        public void text(String text, float[] ref, String just, float[] up, float[] norm) {
            log.text(text, ref, just, up, norm);
        }

        @Override
        public float[][] txExt(String text, float[] ref, String just, float[] up, float[] norm) {
            return log.txExt(text, ref, just, up, norm);
        }

        @Override
        public float qch() {
            return log.qch();
        }

        @Override
        public double attr(int attr, double value, int prim) {
            return log.attr(attr, value, prim);
        }

        @Override
        public int cap(int cap, int value) {
            return log.cap(cap, value);
        }
    }

    private static Plot3DCases.Row row(String name) {
        return Plot3DCases.rows().stream()
                .filter(r -> r.name.equals(name))
                .findFirst()
                .orElseThrow(IllegalArgumentException::new);
    }

    private static double[] box(float[] b) {
        return new double[] {b[0], b[1], b[2], b[3], b[4], b[5]};
    }

    private static Projection3D projection(String camera) {
        double[] c = Arrays.stream(camera.split("\\s+", -1))
                .mapToDouble(Double::parseDouble)
                .toArray();
        return new Projection3D(
                Arrays.copyOfRange(c, 0, 3), Arrays.copyOfRange(c, 3, 6), Arrays.copyOfRange(c, 6, 9), c[9]);
    }

    /** The projections of the lines are where C drew them, in perspective, orthographic and from behind. */
    @ParameterizedTest
    @ValueSource(strings = {"svg_persp", "svg_ortho", "svg_rootcorner5", "svg_behind"})
    void theLinesAreWhereCDrewThem(String name) {
        Plot3DCases.Row row = row(name);
        Lines recorder = new Lines();
        row.build(recorder).grid();
        double[] box = box(row.graphbox);
        Camera3D auto = Camera3D.automatic(box);
        Projection3D given = "auto".equals(row.camera) ? null : projection(row.camera);
        double[] window = given == null ? auto.window() : given.fit(box);

        Matcher m = Pattern.compile("<polyline [^>]*points=\"([^\"]*)\"")
                .matcher(Fixtures.read("plot3d/expected/" + name + ".svg"));
        int points = 0;
        for (double[][] line : recorder.drawn) {
            if (line.length < 2) {
                continue;
            }
            assertTrue(m.find(), "C drew fewer lines");
            String[] want = m.group(1).trim().split("[ ,]", -1);
            assertEquals(2 * line.length, want.length);
            for (int i = 0; i < line.length; i++) {
                double[] p = line[i];
                double[] got =
                        pixel(window, given == null ? auto.project(p[0], p[1], p[2]) : given.project(p[0], p[1], p[2]));
                assertEquals(Double.parseDouble(want[2 * i]), got[0], HALF_PIXEL);
                assertEquals(Double.parseDouble(want[2 * i + 1]), got[1], HALF_PIXEL);
                points++;
            }
        }
        assertFalse(m.find(), "C drew more lines");
        assertTrue(points > 400, "only " + points + " points");
    }

    @Test
    void theAutomaticCameraOfACube() {
        Camera3D c = Camera3D.automatic(CUBE);
        assertEquals(Math.toDegrees(Math.atan2(3.5, 4.9)), c.getAzimuth(), 1e-12);
        assertEquals(Math.toDegrees(Math.asin(3.5 / Math.sqrt(48.51))), c.getElevation(), 1e-12);
        assertEquals(1.0, c.getZoom());
        assertTrue(c.isPerspective());
        assertArrayEquals(new double[] {4.9, 3.5, 3.5}, c.getProjection().getEye(), 1e-13);
        for (int i = 0; i < 8; i++) {
            double[] p = pixel(c.window(), c.project(2 * (i & 1) - 1, (i & 2) - 1, (i & 4) / 2 - 1));
            assertTrue(p[0] > 0 && p[0] < PAGE[0] && p[1] > 0 && p[1] < PAGE[1], Arrays.toString(p));
        }
    }

    /**
     * The eye is on the side of the second corner, as C's {@code astGrf3DLogAutoCamera} puts it:
     * {@code 7*(0.85*ubnd + 0.15*lbnd - centre) + centre} on X, and with 0.75 and 0.25 on Y and Z.
     */
    @Test
    void theEyeIsOnTheSideOfTheSecondCorner() {
        Camera3D a = Camera3D.automatic(new double[] {0, 0, 0, 1, 2, 3});
        assertArrayEquals(new double[] {2.95, 4.5, 6.75}, a.getProjection().getEye(), 1e-13);
        Camera3D b = Camera3D.automatic(new double[] {1, 0, 3, 0, 2, 0});
        assertArrayEquals(new double[] {-1.95, 4.5, -3.75}, b.getProjection().getEye(), 1e-13);
        double[] all = b.window();
        for (int i = 0; i < 8; i++) {
            double[] p = b.project(i & 1, i & 2, 3 * (i >> 2));
            assertTrue(p[0] > all[0] && p[0] < all[1] && p[1] > all[2] && p[1] < all[3], Arrays.toString(p));
        }
    }

    @Test
    void anOrthographicCameraSpacesPointsEvenly() {
        Projection3D p = new Projection3D(Z_EYE, ORIGIN, UP, 0.0);
        assertArrayEquals(new double[] {0.5, 0.0}, p.project(0.5, 0, 0), 1e-15);
        assertArrayEquals(new double[] {1.0, 0.0}, p.project(1, 0, 10), 1e-15);
    }

    @Test
    void aPerspectiveCameraBringsTheNearPointFurtherOut() {
        Projection3D p = new Projection3D(Z_EYE, ORIGIN, UP, 10.0);
        assertEquals(1.0, p.project(0.5, 0, 5)[0], 1e-15);
        assertEquals(1.0 / 3.0, p.project(0.5, 0, -5)[0], 1e-15);
    }

    @Test
    void nothingIsProjectedFromBehindTheEyeOrBesideIt() {
        Projection3D p = new Projection3D(Z_EYE, ORIGIN, UP, 10.0);
        assertNull(p.project(1, 0, 10));
        assertNull(p.project(1, 0, 20));
        assertArrayEquals(new double[] {1.0, 0.0}, new Projection3D(Z_EYE, ORIGIN, UP, 0.0).project(1, 0, 20), 1e-15);
    }

    @Test
    void aCameraThatDoesNotDefineAViewIsRefused() {
        AstException same = assertThrows(AstException.class, () -> new Projection3D(ORIGIN, ORIGIN, UP, 1.0));
        assertEquals(AstException.AST__GRFER, same.getStatus());
        AstException along =
                assertThrows(AstException.class, () -> new Projection3D(Z_EYE, ORIGIN, new double[] {0, 0, 1}, 1.0));
        assertEquals(AstException.AST__GRFER, along.getStatus());
        for (double[] box : new double[][] {{0, 0, 0, 0, 0, 0}, {0, 0, 0, Double.NaN, 1, 1}, {0, 0}}) {
            assertThrows(IllegalArgumentException.class, () -> Camera3D.automatic(box));
        }
    }

    @Test
    void theAnglesAndTheZoomAreHeldInRange() {
        Camera3D c = Camera3D.automatic(CUBE);
        assertEquals(89.0, c.withElevation(120).getElevation());
        assertEquals(-89.0, c.withElevation(-90).getElevation());
        assertEquals(725.0, c.withAzimuth(725).getAzimuth());
        assertEquals(20.0, c.withZoom(1e9).getZoom());
        assertEquals(0.05, c.withZoom(0).getZoom());
        assertFalse(c.withPerspective(false).isPerspective());
        // A value that is not a number leaves the camera as it was.
        assertEquals(c.getAzimuth(), c.withAzimuth(Double.NaN).getAzimuth());
        assertEquals(c.getElevation(), c.withElevation(Double.POSITIVE_INFINITY).getElevation());
        assertEquals(c.getZoom(), c.withZoom(Double.NaN).getZoom());
        // The camera itself does not change.
        assertNotSame(c, c.withAzimuth(0));
        assertEquals(Math.toDegrees(Math.atan2(3.5, 4.9)), c.getAzimuth(), 1e-12);
    }

    /** Zooming leaves the eye where it is and shows less of the window, about its centre. */
    @Test
    void zoomingNarrowsTheWindow() {
        Camera3D c = Camera3D.automatic(CUBE);
        double[] w = c.window();
        double[] z = c.withZoom(2).window();
        assertEquals((w[1] - w[0]) / 2, z[1] - z[0], 1e-15);
        assertEquals((w[3] - w[2]) / 2, z[3] - z[2], 1e-15);
        assertEquals(w[0] + w[1], z[0] + z[1], 1e-15);
        assertEquals(w[2] + w[3], z[2] + z[3], 1e-15);
        assertArrayEquals(
                c.getProjection().getEye(), c.withZoom(2).getProjection().getEye());
    }

    @Test
    void turningRightRoundComesBack() {
        Camera3D c = Camera3D.automatic(CUBE);
        assertArrayEquals(
                c.project(1, 0.5, -1), c.withAzimuth(c.getAzimuth() + 360).project(1, 0.5, -1), 1e-13);
    }
}
