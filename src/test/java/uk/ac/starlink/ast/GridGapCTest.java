package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.RecordingGrf;

/**
 * No grid line is drawn across a gap in the sky: a translation of C's {@code
 * ast_tester/testgridgap.c} through Rust's {@code test_gridgap.rs}.
 *
 * <p>The grids of Starlink/ast issue 114 (Galactic and FK5 over an HPX image of the whole sky, FK5
 * over the CHIPASS HPX image, whose facets are turned through 45 degrees, and FK5 over an Aitoff
 * image of the whole sky), and the Galactic and FK5 grids over a whole-sky HPX image with an
 * oblique reference point, which moves the facet gaps so that a hop across one is about as long as
 * the segments either side, are drawn into a backend that records every polyline. Each straight
 * segment drawn must be a fair drawing of the curve it stands for: its middle, or a point just
 * round it, is on the sky (some lines run along the edge of a facet), and the sky distance from one
 * end to the other by way of its middle is close to the direct distance between the ends (a segment
 * between the two sides of the seam at the edge of the Aitoff ellipse lies inside the ellipse, but
 * its ends are close together on the sky while its middle is far from both).
 *
 * <p>A segment shorter than the length below which the library draws a segment straight whatever
 * lies under it (the square root of half of the Tol attribute, as a fraction of the longer side of
 * the graphics box) is not checked. The graphics box is the C program's, which differs in the last
 * bit from {@code testgrid.c}'s.
 *
 * <p>Divergences from the C: the Plot is given the title the other grid tests use ({@code
 * DrawTitle=0} keeps it off the page, as in the C, which sets no title), and {@code Grf=1} is not
 * set, as the Plot draws through the backend it is given.
 */
class GridGapCTest {

    /** The grids to draw: a header under the fixtures and the System of the Plot. */
    private static final String[][] CASES = {
        {"wcsconv/inputs/hpx-wholesky.head", "Galactic"},
        {"wcsconv/inputs/hpx-wholesky.head", "FK5"},
        {"wcsconv/inputs/hpx-chipass.head", "FK5"},
        {"wcsconv/inputs/ait-wholesky.head", "FK5"},
        {"plot/proj/hpx-oblique.head", "Galactic"},
        {"plot/proj/hpx-oblique.head", "FK5"},
    };

    /** The offsets from a segment's middle at which it is tried for the sky. */
    private static final double[] DX = {0.0, 0.002, -0.002, 0.0, 0.0};

    private static final double[] DY = {0.0, 0.0, 0.0, 0.002, -0.002};

    private static final double BAD = AstObject.AST__BAD;

    /** Draws one grid and describes what is wrong with it, if anything. */
    private static String checkGrid(String head, String system) {
        String attr = "System=" + system + ",Border=0,NumLab=0,TextLab=0,DrawTitle=0,MajTickLen=0,MinTickLen=0";
        Plot plot = GridFixtures.fixturePlot(head, attr, "", null, GridFixtures::testgridgapGbox);
        RecordingGrf grf = new RecordingGrf();
        plot.setGrf(grf);
        try {
            plot.grid();
        } catch (AstException e) {
            return system + " grid over " + head + ": an error was reported: " + e.getMessage();
        }
        // The ends of each straight line drawn, in graphics coordinates.
        List<double[]> segs = new ArrayList<>();
        for (double[][] poly : grf.polylines()) {
            for (int i = 0; i + 1 < poly[0].length; i++) {
                segs.add(new double[] {poly[0][i], poly[1][i], poly[0][i + 1], poly[1][i + 1]});
            }
        }
        int nline = segs.size();
        if (nline == 0) {
            return system + " grid over " + head + ": no lines were drawn";
        }
        double[] xa = new double[nline];
        double[] ya = new double[nline];
        double[] xb = new double[nline];
        double[] yb = new double[nline];
        for (int i = 0; i < nline; i++) {
            double[] s = segs.get(i);
            xa[i] = s[0];
            ya[i] = s[1];
            xb[i] = s[2];
            yb[i] = s[3];
        }
        // The length below which a segment is drawn straight whatever lies under it, converted from
        // the Tol attribute as the library converts it; the box sides are differences of the
        // single-precision box, as in the C.
        float w = (float) plot.xhi - (float) plot.xlo;
        float h = (float) plot.yhi - (float) plot.ylo;
        double limit = Math.sqrt(0.5) * plot.getTol() * (w > h ? w : h);

        // A line is on the sky if its middle, or a point just round its middle, transforms to a good
        // sky position.
        boolean[] onSky = new boolean[nline];
        double[] lonm = null;
        double[] latm = null;
        for (int k = 0; k < 5; k++) {
            double[] x = new double[nline];
            double[] y = new double[nline];
            for (int i = 0; i < nline; i++) {
                x[i] = 0.5 * (xa[i] + xb[i]) + DX[k];
                y[i] = 0.5 * (ya[i] + yb[i]) + DY[k];
            }
            double[][] sky = plot.tran2(nline, x, y, true);
            for (int i = 0; i < nline; i++) {
                if (sky[0][i] != BAD) {
                    onSky[i] = true;
                }
            }
            if (k == 0) {
                lonm = sky[0];
                latm = sky[1];
            }
        }
        double[][] pa = plot.tran2(nline, xa, ya, true);
        double[][] pb = plot.tran2(nline, xb, yb, true);

        // Count the lines across a gap, and the lines whose way round through the middle is far
        // longer than the direct sky distance between the ends.
        int ngap = 0;
        int nseam = 0;
        for (int i = 0; i < nline; i++) {
            // A segment shorter than the limit is not checked.
            if (Math.hypot(xb[i] - xa[i], yb[i] - ya[i]) >= limit) {
                if (!onSky[i]) {
                    ngap++;
                } else if (pa[0][i] != BAD && pb[0][i] != BAD && lonm[i] != BAD) {
                    double[] a = {pa[0][i], pa[1][i]};
                    double[] b = {pb[0][i], pb[1][i]};
                    double[] m = {lonm[i], latm[i]};
                    double direct = plot.distance(a, b);
                    double via = plot.distance(a, m) + plot.distance(m, b);
                    if (direct != BAD && via != BAD && via > 2.0 * direct + 0.01) {
                        nseam++;
                    }
                }
            }
        }
        if (ngap > 0 || nseam > 0) {
            return system + " grid over " + head + ": " + ngap + " of the " + nline
                    + " lines cross a gap in the sky and " + nseam + " cross a seam";
        }
        return null;
    }

    /**
     * The graphics box {@code testgridgap.c} gives a whole-sky image, 800 by 400 pixels: 0.1 to 0.9
     * across and, in single precision from a double product, 0.3 to 0.7 up.
     */
    @Test
    void theGraphicsBoxIsTheCProgramsOwn() {
        assertArrayEquals(
                new float[] {0.1f, 0.3f, 0.9f, 0.7f},
                GridFixtures.testgridgapGbox(new double[] {0.5, 0.5, 800.5, 400.5}));
        assertArrayEquals(
                new float[] {0.3f, 0.1f, 0.7f, 0.9f},
                GridFixtures.testgridgapGbox(new double[] {0.5, 0.5, 400.5, 800.5}));
    }

    @Test
    void noGridLineCrossesAGapInTheSky() {
        List<String> failures = new ArrayList<>();
        for (String[] c : CASES) {
            String f = checkGrid(c[0], c[1]);
            if (f != null) {
                failures.add(f);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }
}
