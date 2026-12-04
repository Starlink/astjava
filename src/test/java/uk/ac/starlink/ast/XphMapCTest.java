package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The cells of the HEALPix grids an XphMap maps between: a translation of the checks C {@code
 * ast_tester/testxphmap.c} makes on the transformation and the order, which Rust {@code
 * tests/test_xphmap.rs} also translates. Its {@code check_type}, {@code check_transform} and
 * {@code check_bad_type} are in {@link XphMapTest}.
 *
 * <p>Every HEALPix pixel is one used cell in the grid of each projection, so the pixel centres an
 * XphMap transforms number the pixels on the sky, and each comes back through the opposite
 * transformation; an HPX grid also holds an unused copy of each pixel of the facet split between
 * its two ends, which both directions accept and which comes back as the used copy. A position on
 * the boundary of a used cell continues the transformation of that cell, or of another used cell
 * it bounds, and a position that bounds no used cell is bad; so is every position outside the
 * grid, and every position too far from it for an integer to index its cell or not finite. A pole
 * transforms to the same pole, a position within the HPX projection's rounding margin of the edge
 * of the sky is on the edge, the loader refuses an order the constructor would refuse, and the
 * largest order works.
 *
 * <p>XphMap has no public constructor, so every XphMap here is read from a dump, as the C test
 * reads them. Every value compared is a multiple of a quarter, or a whole number of pixels at the
 * largest order, so the comparisons are exact, as in C.
 */
class XphMapCTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final String[] TYPES = {"HPX0", "HPX12", "XPHN", "XPHS"};

    /** C's {@code make_dump}. */
    private static String dump(int order, String type) {
        return " Begin XphMap\n    Nin = 2\n IsA Mapping\n    Order = " + order + "\n    Type = \"" + type
                + "\"\n End XphMap\n";
    }

    private static XphMap load(int order, String type) {
        return assertInstanceOf(XphMap.class, ChannelText.read(dump(order, type)));
    }

    private static String dir(boolean forward) {
        return forward ? "forward" : "inverse";
    }

    /** The number of cells along each axis of the grid the transformation in direction {@code forward} takes. */
    private static int ncell(String type, int nppf, boolean forward) {
        return (forward && type.charAt(0) == 'X') ? 4 * nppf : 5 * nppf;
    }

    /**
     * C's {@code check_coverage}: of the pixel centres of the grid each transformation takes, the
     * number it transforms is the number of pixels on the sky, {@code 12 * nppf * nppf}, and each
     * comes back through the opposite transformation as itself, or, for the unused copy of a pixel
     * in an HPX grid, as the used copy, four facets away on both axes; there are {@code nppf *
     * nppf} unused copies, and none in an XPH grid.
     */
    @Test
    void eachPixelAppearsOnceInEachProjection() {
        List<String> failures = new ArrayList<>();
        for (String type : TYPES) {
            for (int order = 0; order <= 3; order++) {
                for (boolean forward : new boolean[] {true, false}) {
                    checkCoverage(type, order, forward, failures);
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static void checkCoverage(String type, int order, boolean forward, List<String> failures) {
        XphMap map = load(order, type);
        int nppf = 1 << order;
        int ncell = ncell(type, nppf, forward);
        int n = ncell * ncell;
        double[] xin = new double[n];
        double[] yin = new double[n];
        int k = 0;
        for (int iy = 1; iy <= ncell; iy++) {
            for (int ix = 1; ix <= ncell; ix++) {
                xin[k] = ix;
                yin[k] = iy;
                k++;
            }
        }
        double[][] mid = map.tran2(n, xin, yin, forward);
        double[][] back = map.tran2(n, mid[0], mid[1], !forward);
        int ngood = 0;
        int ncopy = 0;
        String what = "type " + type + " order " + order + " " + dir(forward);
        for (int i = 0; i < n; i++) {
            if (mid[0][i] == BAD || mid[1][i] == BAD) {
                continue;
            }
            ngood++;
            double dx = back[0][i] - xin[i];
            double dy = back[1][i] - yin[i];
            if (dx == 0.0 && dy == 0.0) {
                continue;
            }
            if ((!forward || type.charAt(0) == 'H') && Math.abs(dx) == 4 * nppf && dy == dx) {
                ncopy++;
                continue;
            }
            failures.add(
                    what + ": (" + xin[i] + "," + yin[i] + ") came back as (" + back[0][i] + "," + back[1][i] + ")");
        }
        if (ngood - ncopy != 12 * nppf * nppf) {
            failures.add(what + ": " + (ngood - ncopy) + " pixel centres were transformed, but the sky has "
                    + 12 * nppf * nppf + " pixels");
        }
        int wantCopies = (forward && type.charAt(0) == 'X') ? 0 : nppf * nppf;
        if (ncopy != wantCopies) {
            failures.add(what + ": " + ncopy + " unused copies of a pixel were transformed");
        }
    }

    /**
     * C's {@code check_far_positions}: positions too far from the grid for an integer to index
     * their cell, and positions that are not finite, are bad in both directions; each far value is
     * tried on both axes, with every other far value and with a position inside the grid on the
     * other axis, since the quadrant of an XPH grid a position falls in selects the arithmetic.
     */
    @Test
    void farPositionsGiveBadValues() {
        double[] far = {
            1.0e10, -1.0e10, 1.0e300, -1.0e300, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN
        };
        List<Double> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        for (double b : far) {
            for (double a : far) {
                xs.add(a);
                ys.add(b);
            }
            xs.add(b);
            ys.add(3.0);
            xs.add(3.0);
            ys.add(b);
        }
        int n = xs.size();
        double[] xin = new double[n];
        double[] yin = new double[n];
        for (int i = 0; i < n; i++) {
            xin[i] = xs.get(i);
            yin[i] = ys.get(i);
        }
        List<String> failures = new ArrayList<>();
        for (String type : TYPES) {
            for (int order : new int[] {0, 3, 27}) {
                XphMap map = load(order, type);
                for (boolean forward : new boolean[] {true, false}) {
                    double[][] out = map.tran2(n, xin, yin, forward);
                    for (int i = 0; i < n; i++) {
                        if (out[0][i] != BAD || out[1][i] != BAD) {
                            failures.add("type " + type + " order " + order + " " + dir(forward) + ": (" + xin[i] + ","
                                    + yin[i] + ") gave (" + out[0][i] + "," + out[1][i] + ")");
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * C's {@code check_outside_grid}: over every quarter of a pixel across the grid and a margin
     * wider than the grid on every side, so that the scan crosses the line of each gore of an XPH
     * grid beyond its corner, every position outside the grid is bad. The edges of the grid are
     * part of it.
     */
    @Test
    void positionsOutsideTheGridAreBad() {
        List<String> failures = new ArrayList<>();
        for (String type : TYPES) {
            for (boolean forward : new boolean[] {true, false}) {
                for (int order = 0; order <= 3; order++) {
                    checkOutsideGrid(type, order, forward, failures);
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static void checkOutsideGrid(String type, int order, boolean forward, List<String> failures) {
        XphMap map = load(order, type);
        int nfacet = (forward && type.charAt(0) == 'X') ? 4 : 5;
        double hi = nfacet * (1 << order) + 0.5;
        double lo = 0.5;
        double margin = 5.0 * (1 << order);
        int n = (int) ((hi - lo + 2.0 * margin) * 4.0) + 1;
        assertTrue(n <= 800, "the scan of the surroundings of a grid is too big");
        String what = "type " + type + " order " + order + " " + dir(forward);
        int ninside = 0;
        int noutside = 0;
        double[] xin = new double[n];
        double[] yin = new double[n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                xin[i] = lo - margin + 0.25 * i;
                yin[i] = lo - margin + 0.25 * j;
            }
            double[][] out = map.tran2(n, xin, yin, forward);
            for (int i = 0; i < n; i++) {
                if (xin[i] >= lo && xin[i] <= hi && yin[i] >= lo && yin[i] <= hi) {
                    if (out[0][i] != BAD && out[1][i] != BAD) {
                        ninside++;
                    }
                } else {
                    noutside++;
                    if (out[0][i] != BAD || out[1][i] != BAD) {
                        failures.add(what + ": (" + xin[i] + "," + yin[i] + ") is outside the grid but gave ("
                                + out[0][i] + "," + out[1][i] + ")");
                    }
                }
            }
        }
        if (ninside < 12 || noutside < 12) {
            failures.add(what + ": the scan transformed " + ninside + " positions inside the grid and tried " + noutside
                    + " outside it");
        }
    }

    /**
     * C's {@code check_boundaries}: over a lattice of positions a quarter of a pixel apart, across
     * the grid and a margin of one pixel, a cell is used if its centre is transformed, and the
     * positions a quarter of a pixel from its centre then give the shift and rotation it is
     * transformed by. Each corner and edge centre is transformed to the position that continues the
     * transformation of one of the used cells it bounds, or is bad if it bounds none.
     */
    @Test
    void cellBoundariesContinueAUsedCell() {
        List<String> failures = new ArrayList<>();
        for (String type : TYPES) {
            for (boolean forward : new boolean[] {true, false}) {
                for (int order = 0; order <= 2; order++) {
                    checkBoundaries(type, order, forward, failures);
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static void checkBoundaries(String type, int order, boolean forward, List<String> failures) {
        XphMap map = load(order, type);
        int nppf = 1 << order;
        int ncell = ncell(type, nppf, forward);
        int nlat = 4 * (ncell + 2) + 1;
        assertTrue(nlat <= 89, "the scan of the cell boundaries is too big");
        String what = "type " + type + " order " + order + " " + dir(forward);

        // Lattice index "a" is at grid coordinate (0.25*a - 0.5), so the centre of the cell with
        // one-based index "k" is at lattice index (4*k + 2) and its edges are two lattice steps
        // either side.
        double[] xin = new double[nlat * nlat];
        double[] yin = new double[nlat * nlat];
        for (int b = 0; b < nlat; b++) {
            for (int a = 0; a < nlat; a++) {
                xin[b * nlat + a] = 0.25 * a - 0.5;
                yin[b * nlat + a] = 0.25 * b - 0.5;
            }
        }
        double[][] out = map.tran2(nlat * nlat, xin, yin, forward);
        double[] xout = out[0];
        double[] yout = out[1];

        int nedge = 0;
        int nbound = 0;
        int[] kx = new int[2];
        int[] ky = new int[2];
        for (int b = 0; b < nlat; b += 2) {
            for (int a = 0; a < nlat; a += 2) {
                int c = b * nlat + a;

                // The one-based indices of the cells that hold this position on each axis: one
                // cell at the centre of a cell on that axis, two on an edge.
                int nkx = 0;
                if (a % 4 == 2) {
                    kx[nkx++] = (a - 2) / 4;
                } else {
                    kx[nkx++] = a / 4 - 1;
                    kx[nkx++] = a / 4;
                }
                int nky = 0;
                if (b % 4 == 2) {
                    ky[nky++] = (b - 2) / 4;
                } else {
                    ky[nky++] = b / 4 - 1;
                    ky[nky++] = b / 4;
                }
                if (nkx * nky == 1) {
                    continue;
                }
                nedge++;

                // Whether the position continues the transformation of any of the used cells.
                int nused = 0;
                boolean match = false;
                for (int ib = 0; ib < nky; ib++) {
                    for (int ia = 0; ia < nkx; ia++) {
                        if (kx[ia] < 1 || kx[ia] > ncell || ky[ib] < 1 || ky[ib] > ncell) {
                            continue;
                        }
                        int ca = 4 * kx[ia] + 2;
                        int cb = 4 * ky[ib] + 2;
                        int k = cb * nlat + ca;
                        if (xout[k] == BAD) {
                            continue;
                        }
                        nused++;
                        if (xout[k + 1] == BAD || xout[k + nlat] == BAD) {
                            failures.add(what + ": the cell at (" + xin[k] + "," + yin[k]
                                    + ") is not transformed as a whole");
                            continue;
                        }
                        double wantx =
                                xout[k] + (a - ca) * (xout[k + 1] - xout[k]) + (b - cb) * (xout[k + nlat] - xout[k]);
                        double wanty =
                                yout[k] + (a - ca) * (yout[k + 1] - yout[k]) + (b - cb) * (yout[k + nlat] - yout[k]);
                        if (xout[c] == wantx && yout[c] == wanty) {
                            match = true;
                        }
                    }
                }

                if (nused > 0) {
                    nbound++;
                }
                if (nused > 0 && !match) {
                    failures.add(what + ": (" + xin[c] + "," + yin[c] + ") is on the boundary of a used cell but gave ("
                            + xout[c] + "," + yout[c] + ")");
                } else if (nused == 0 && (xout[c] != BAD || yout[c] != BAD)) {
                    failures.add(what + ": (" + xin[c] + "," + yin[c] + ") bounds no used cell but gave (" + xout[c]
                            + "," + yout[c] + ")");
                }
            }
        }
        if (nbound < 12 || nedge - nbound < 12) {
            failures.add(what + ": " + nbound + " of " + nedge + " boundary positions bound a used cell");
        }
    }

    /**
     * C's {@code check_point}: transforms one position and compares it with the wanted result,
     * where a wanted X of {@link #BAD} means both outputs must be bad.
     */
    private static void checkPoint(
            XphMap map, boolean forward, String what, double x, double y, double xwant, double ywant) {
        double[][] out = map.tran2(1, new double[] {x}, new double[] {y}, forward);
        String got = what + ": (" + x + "," + y + ") gave (" + out[0][0] + "," + out[1][0] + ")";
        if (xwant == BAD) {
            assertTrue(out[0][0] == BAD && out[1][0] == BAD, got);
        } else {
            assertTrue(out[0][0] == xwant && out[1][0] == ywant, got);
        }
    }

    /** C's {@code check_one_of}: transforms one position, which must give one of four positions. */
    private static void checkOneOf(
            XphMap map, boolean forward, String what, double x, double y, double[] xset, double[] yset) {
        double[][] out = map.tran2(1, new double[] {x}, new double[] {y}, forward);
        boolean found = false;
        for (int i = 0; i < 4; i++) {
            if (out[0][0] == xset[i] && out[1][0] == yset[i]) {
                found = true;
            }
        }
        assertTrue(found, what + ": (" + x + "," + y + ") gave (" + out[0][0] + "," + out[1][0] + ")");
    }

    /**
     * C's {@code check_poles}: in an HPX grid the north pole is the top left corner of each of the
     * four north polar facets and the south pole the bottom right corner of each south polar
     * facet; in an XPH grid the pole the projection is centred on is the centre of the grid and the
     * other pole its four corners. Each is transformed, and to a position of the same pole.
     */
    @Test
    void everyPoleTransformsToTheSamePole() {
        for (int order : new int[] {0, 1, 3, 27}) {
            checkPoles(order);
        }
    }

    private static void checkPoles(int order) {
        double n = 1 << order;
        double[] ntipX = new double[4];
        double[] ntipY = new double[4];
        double[] stipX = new double[4];
        double[] stipY = new double[4];
        double[] cornerX = new double[4];
        double[] cornerY = new double[4];
        double[] centreX = new double[4];
        double[] centreY = new double[4];
        for (int k = 0; k < 4; k++) {
            ntipX[k] = k * n + 0.5;
            ntipY[k] = (k + 2) * n + 0.5;
            stipX[k] = (k + 2) * n + 0.5;
            stipY[k] = k * n + 0.5;
            cornerX[k] = (k % 2) != 0 ? 4 * n + 0.5 : 0.5;
            cornerY[k] = (k / 2) != 0 ? 4 * n + 0.5 : 0.5;
            centreX[k] = 2 * n + 0.5;
            centreY[k] = 2 * n + 0.5;
        }
        for (int itype = 0; itype < 4; itype++) {
            XphMap map = load(order, TYPES[itype]);
            double[] nx;
            double[] ny;
            double[] sx;
            double[] sy;
            if (itype == 2) {
                nx = centreX;
                ny = centreY;
                sx = cornerX;
                sy = cornerY;
            } else if (itype == 3) {
                nx = cornerX;
                ny = cornerY;
                sx = centreX;
                sy = centreY;
            } else {
                nx = ntipX;
                ny = ntipY;
                sx = stipX;
                sy = stipY;
            }
            String what = "type " + TYPES[itype] + " order " + order;
            for (int k = 0; k < 4; k++) {
                checkOneOf(map, true, what + " forward north pole " + k, nx[k], ny[k], ntipX, ntipY);
                checkOneOf(map, true, what + " forward south pole " + k, sx[k], sy[k], stipX, stipY);
                checkOneOf(map, false, what + " inverse north pole " + k, ntipX[k], ntipY[k], nx, ny);
                checkOneOf(map, false, what + " inverse south pole " + k, stipX[k], stipY[k], sx, sy);
            }
        }
    }

    /**
     * C's {@code check_rounding}: the left edge of a north polar facet of an HPX12 grid is an edge
     * of the sky, the cells to its left being unused. A position displaced to its left by less than
     * the HPX projection's rounding margin, 1e-12 degrees where a pixel is {@code 45/2^order}
     * degrees, is transformed as the position on the edge is; one displaced by much more is bad.
     */
    @Test
    void aPositionWithinTheRoundingMarginIsOnTheEdge() {
        for (String type : TYPES) {
            for (int order : new int[] {0, 3, 27}) {
                XphMap map = load(order, type);
                double n = 1 << order;
                double tol = 1.0e-12 * n / 45.0;
                double x = n + 0.5;
                double y = 2 * n + 0.75;
                double[][] edge = map.tran2(1, new double[] {x}, new double[] {y}, false);
                String what = "type " + type + " order " + order;
                assertTrue(
                        edge[0][0] != BAD && edge[1][0] != BAD,
                        what + ": (" + x + "," + y + ") on the edge of a polar facet was not transformed");
                checkPoint(map, false, what + " just off the edge", x - 0.5 * tol, y, edge[0][0], edge[1][0]);
                checkPoint(map, false, what + " well off the edge", x - 100.0 * tol, y, BAD, 0.0);
            }
        }
    }

    /**
     * C's {@code check_bad_order}: the transformation uses the order as a shift count, so the
     * loader refuses an order outside the range the constructor accepts, 0 to 27, with AST__LDERR.
     */
    @Test
    void anOrderOutOfRangeIsRefused() {
        for (int order : new int[] {-1, 28, 31, 32}) {
            AstException e =
                    assertThrows(AstException.class, () -> ChannelText.read(dump(order, "HPX12")), "order " + order);
            assertEquals(AstException.AST__LDERR, e.getStatus(), e.getMsgText());
            assertEquals(
                    "astLoad(XphMap): The HEALPix order read for a XphMap (" + order
                            + ") is not in the range 0 to 27.\n" + "Error while reading a XphMap from a Channel.",
                    e.getMsgText());
        }
    }

    /**
     * C's {@code check_max_order}: at the largest order an HPX grid is {@code 5 * 2^27} pixels wide
     * and an XPH grid {@code 4 * 2^27}; pixels at both ends of the grid, positions beyond them, the
     * unused copy of a pixel, and a pole.
     */
    @Test
    void theLargestOrderWorks() {
        double n = 134217728.0;
        XphMap hpx = load(27, "HPX12");
        checkPoint(hpx, true, "first HPX12 column", 1.0, n + 1.0, 1.0, n + 1.0);
        checkPoint(hpx, true, "before the HPX12 grid", -n, n + 1.0, BAD, 0.0);
        checkPoint(hpx, true, "just before the HPX12 grid", 0.0, 1.5 * n + 1.0, BAD, 0.0);
        checkPoint(hpx, true, "last HPX12 column", 5.0 * n, 4.0 * n + 1.0, 5.0 * n, 4.0 * n + 1.0);
        checkPoint(hpx, true, "after the HPX12 grid", 6.0 * n, 4.0 * n + 1.0, BAD, 0.0);
        checkPoint(hpx, true, "unused HPX12 corner", 5.0 * n, 5.0 * n, n, n);
        checkPoint(hpx, false, "unused HPX12 corner, inverse", 5.0 * n, 5.0 * n, n, n);

        XphMap xphn = load(27, "XPHN");
        checkPoint(xphn, true, "last XPHN column", 4.0 * n, 1.0, 2.0 * n, 1.0);
        checkPoint(xphn, true, "after the XPHN grid", 4.0 * n + 1.0, 1.0, BAD, 0.0);
        checkPoint(xphn, false, "north pole to XPHN", n + 0.5, 3.0 * n + 0.5, 2.0 * n + 0.5, 2.0 * n + 0.5);
        checkPoint(xphn, true, "north pole from XPHN", 2.0 * n + 0.5, 2.0 * n + 0.5, 3.0 * n + 0.5, 5.0 * n + 0.5);
    }
}
