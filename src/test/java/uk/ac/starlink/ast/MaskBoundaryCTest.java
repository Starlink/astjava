package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link Region#maskI} treats the boundary of a Region as its Closed attribute requires: a
 * translation of C {@code ast_tester/testmaskboundary.c} (Starlink/ast pull request 126), through
 * Rust {@code tests/test_maskboundary.rs}.
 *
 * <p>Closed says whether the points on the boundary of a Region are inside it, so masking the
 * inside of a Region must set exactly the pixel centres the Region's own transformation reports as
 * inside, and masking the outside exactly the rest: the two masks are complements, the counts
 * returned are the numbers of pixels in each, and masking leaves Closed and Negated as it found
 * them. Each Region is defined in a 2-dimensional Frame used directly as the grid coordinate
 * system and placed so that its boundary passes through several pixel centres; every combination
 * of Closed and Negated is tested, except for a PointList (Closed has no effect on one) and a
 * CmpRegion whose components differ in Closed (setting Closed on it sets both), for which only
 * Negated is varied.
 *
 * <p>At unit scale each Region is masked on a grid just larger than it and on a much larger one;
 * scaled by 10 its bounding box holds more than 1024 pixels, so the resampling simplifies the
 * Region before using it; scaled by 180 the Box and the Circle have bounding boxes of more than
 * 500000 pixels, which the mask classifies in three chunks of about 240 rows, two of which end part
 * way through the Region. The inside mask is compared with the membership the transformation gives,
 * for a Polygon only within its bounding box (its transformation can misreport the points beyond a
 * vertex on the line from its interior reference point through the vertex, C's open issue {@code
 * docs/issues/2026-12-08-polygon-vertex-ray-crossing.md}), and not for the Ellipse at scale 10,
 * whose simplification rounds its parameters so that a pixel centre on its boundary can fall on
 * either side of the simplified boundary. The case of Starlink/ast issue 125 is also tested: a
 * Polygon in a SkyFrame masked through a TAN Mapping with 0.1 arcsecond pixels, whose edges pass
 * 1.0E-4 pixels, about 4.8E-11 radians, outside 40 pixel centres, within the 1.0E-10 radians a
 * SkyFrame treats as on the edge.
 *
 * <p>Divergences from C: each {@code checkShapes} scale, {@code checkChunks} and {@code checkSky} is
 * one test, and each check is an assertion carrying C's label rather than a counted failure. {@link
 * #chunkedOutsideMaskMatchesOneChunk} has no C counterpart: it masks the outside of the scale-180
 * Regions over the whole grid, in chunks, and over strips of the grid each classified in one chunk,
 * and requires the same array value for value.
 */
class MaskBoundaryCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** The grids for the Regions at unit scale: one just larger than them, and one much larger. */
    private static final int[][][] GRIDS_1 = {{{-1, -1}, {7, 7}}, {{-20, -20}, {30, 30}}};

    /** A grid for the Regions scaled by 10, whose bounding boxes then hold more than 1024 pixels. */
    private static final int[][][] GRIDS_10 = {{{-10, -10}, {70, 70}}};

    /**
     * A grid for the Box and Circle scaled by 180, whose bounding boxes then hold more than 500000
     * pixels and are masked in several chunks.
     */
    private static final int[][] GRID_180 = {{-5, -5}, {905, 905}};

    /** The number of pixels RegionMask classifies in one chunk (C's {@code MASK_CHUNK}). */
    private static final long MASK_CHUNK = 262144;

    /**
     * The number of pixels in the box that the mask of {@code reg} over the grid from {@code lbnd}
     * to {@code ubnd} classifies: the grid clipped to the bounds of the Region, widened by two
     * pixels on each side.
     */
    private static long boxPixels(Region reg, int[] lbnd, int[] ubnd) {
        double[][] bounds = reg.getRegionBounds();
        long npix = 1;
        for (int idim = 0; idim < lbnd.length; idim++) {
            long lo = lbnd[idim];
            long hi = ubnd[idim];
            double lb = bounds[0][idim];
            double ub = bounds[1][idim];
            if (lb != BAD && ub != BAD) {
                lo = Math.max(lo, (long) (CMath.roundHalfAway(lb) - 2.0));
                hi = Math.min(hi, (long) (CMath.roundHalfAway(ub) + 2.0));
            }
            npix *= Math.max(hi - lo + 1, 0);
        }
        return npix;
    }

    private static Frame gridFrame() {
        Frame f = new Frame(2);
        f.setDomain("GRID");
        return f;
    }

    @Test
    void shapesAtUnitScale() {
        checkShapes(1.0, false, GRIDS_1);
    }

    @Test
    void shapesAtScale10() {
        checkShapes(10.0, true, GRIDS_10);
    }

    @Test
    void boxAndCircleInChunksAtScale180() {
        double s = 180.0;
        checkRegion("Box", s, box(s), null, true, true, new int[][][] {GRID_180});
        checkRegion("Circle", s, circle(s), null, true, true, new int[][][] {GRID_180});
    }

    /**
     * The outside mask of the Box and the Circle at scale 180 over the whole grid, whose bounding
     * boxes the mask classifies in three chunks of at most 262144 pixels, equals the masks of the
     * same Regions over strips of 200 rows of the grid, each holding fewer than 262144 pixels and so
     * classified in one chunk, value for value; the data are distinct before masking.
     */
    @Test
    void chunkedOutsideMaskMatchesOneChunk() {
        double s = 180.0;
        int nx = GRID_180[1][0] - GRID_180[0][0] + 1;
        int ny = GRID_180[1][1] - GRID_180[0][1] + 1;
        int[] original = new int[nx * ny];
        for (int i = 0; i < original.length; i++) {
            original[i] = i;
        }
        for (Region reg : new Region[] {box(s), circle(s)}) {
            for (int closed = 0; closed < 2; closed++) {
                for (int negated = 0; negated < 2; negated++) {
                    Region copy = (Region) reg.copy();
                    copy.setClosed(closed == 1);
                    if (negated == 1) {
                        copy.negate();
                    }
                    String label =
                            reg.astClass() + ", scale 180, Closed=" + closed + ", Negated=" + negated + ", outside";
                    assertTrue(
                            boxPixels(copy, GRID_180[0], GRID_180[1]) > MASK_CHUNK,
                            label + ": the whole grid is classified in more than one chunk");
                    int[] whole = original.clone();
                    int nwhole = copy.maskI(null, false, 2, GRID_180[0], GRID_180[1], whole, -1);
                    int[] strips = new int[whole.length];
                    int nstrips = 0;
                    for (int y0 = GRID_180[0][1]; y0 <= GRID_180[1][1]; y0 += 200) {
                        int y1 = Math.min(y0 + 199, GRID_180[1][1]);
                        int off = (y0 - GRID_180[0][1]) * nx;
                        int[] strip = new int[(y1 - y0 + 1) * nx];
                        assertTrue(
                                boxPixels(copy, new int[] {GRID_180[0][0], y0}, new int[] {GRID_180[1][0], y1})
                                        <= MASK_CHUNK,
                                label + ": strip at row " + y0 + " is classified in one chunk");
                        System.arraycopy(original, off, strip, 0, strip.length);
                        nstrips += copy.maskI(
                                null,
                                false,
                                2,
                                new int[] {GRID_180[0][0], y0},
                                new int[] {GRID_180[1][0], y1},
                                strip,
                                -1);
                        System.arraycopy(strip, 0, strips, off, strip.length);
                    }
                    assertEquals(nstrips, nwhole, label + ": count");
                    assertArrayEquals(strips, whole, label);
                }
            }
        }
    }

    @Test
    void skyPolygonThroughATanMapping() {
        // The TAN projection: the tangent point is at the centre of the grid.
        FitsChan fc = new FitsChan();
        for (String card : new String[] {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CRPIX1  = 10.5",
            "CRPIX2  = 10.5",
            "CRVAL1  = 180.0",
            "CRVAL2  = 30.0",
            "CDELT1  = -2.7777777777778E-5",
            "CDELT2  = 2.7777777777778E-5"
        }) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        FrameSet fs = assertInstanceOf(FrameSet.class, fc.read());
        Frame sky = fs.getFrame(FrameSet.AST__CURRENT);
        Mapping sky2grid = fs.getMapping(FrameSet.AST__CURRENT, FrameSet.AST__BASE);

        // The vertices of the square, transformed from grid coordinates on to the sky. The interior
        // of a Polygon in a SkyFrame is the smaller of the two areas its edges enclose, whatever
        // the order of its vertices.
        double eps = 1.0e-4;
        double[] gx = {5.0 - eps, 15.0 + eps, 15.0 + eps, 5.0 - eps};
        double[] gy = {5.0 - eps, 5.0 - eps, 15.0 + eps, 15.0 + eps};
        double[][] v = sky2grid.tran2(4, gx, gy, false);
        Polygon poly = new Polygon(sky, 4, v[0], v[1], null);

        // Confirm that the pixel centre (5,10) is on an edge: inside the Polygon if it is closed,
        // and outside if it is open.
        double[][] p = sky2grid.tran2(1, new double[] {5.0}, new double[] {10.0}, false);
        for (int closed = 0; closed < 2; closed++) {
            Region copy = (Region) poly.copy();
            copy.setClosed(closed == 1);
            double[][] t = copy.tran2(1, p[0], p[1], true);
            boolean inside = t[0][0] != BAD;
            assertEquals(
                    closed == 1,
                    inside,
                    "Polygon in a SkyFrame, Closed=" + closed + ": pixel centre (5,10) is "
                            + (inside ? "inside" : "outside") + " the Polygon, so is not on its edge");
        }

        checkRegion("Polygon in a SkyFrame through a TAN Mapping", 1.0, poly, sky2grid, true, true, new int[][][] {
            {{1, 1}, {20, 20}}
        });
    }

    /** A Box whose edges run through the pixel centres at x=1, x=5, y=1 and y=5, scaled by {@code s}. */
    private static Box box(double s) {
        return new Box(gridFrame(), 1, new double[] {1.0 * s, 1.0 * s}, new double[] {5.0 * s, 5.0 * s}, null);
    }

    /**
     * A Circle of radius 2 centred on pixel (3,3), which passes through the pixel centres (1,3),
     * (5,3), (3,1) and (3,5), scaled by {@code s}.
     */
    private static Circle circle(double s) {
        return new Circle(gridFrame(), new double[] {3.0 * s, 3.0 * s}, 2.0 * s, null);
    }

    /**
     * Checks the masks of each kind of Region, with every coordinate that defines it multiplied by
     * {@code s}, on each of the grids. {@code simplified} is true if the bounding boxes of the
     * Regions hold more than 1024 pixels at this scale, so that the mask uses simplified Regions;
     * the inside mask of the Ellipse is then not compared with the transformation. The pixel
     * centres named are those at unit scale.
     */
    private static void checkShapes(double s, boolean simplified, int[][][] grids) {
        Frame frm = gridFrame();

        // A box whose edges run through the pixel centres at x=1, x=5, y=1 and y=5.
        double[] c1 = {1.0 * s, 1.0 * s};
        double[] c2 = {5.0 * s, 5.0 * s};

        // An ellipse centred on (3,3) with semi-axes of 2 along x and 1.5 along y, which passes
        // through the pixel centres (1,3) and (5,3), and through 12 pixel centres when scaled by 10.
        double[] centre = {3.0 * s, 3.0 * s};
        double[] axis1 = {5.0 * s, 3.0 * s};
        double[] axis2 = {3.0 * s, 4.5 * s};

        // Polygon vertices: a square with the same edges as the box, and a triangle whose sloping
        // edge (x+y=6) passes through the pixel centres (1,5), (2,4), (3,3), (4,2) and (5,1). The
        // vertices of both lie at the corners of their bounding boxes, so the points beyond a vertex
        // on a line from the Polygon's interior reference point, along which the Polygon's
        // transformation may count the boundary crossings wrongly, all lie outside the box.
        double[] sqX = {1.0 * s, 5.0 * s, 5.0 * s, 1.0 * s};
        double[] sqY = {1.0 * s, 1.0 * s, 5.0 * s, 5.0 * s};
        double[] triX = {0.75 * s, 5.55 * s, 0.75 * s};
        double[] triY = {0.45 * s, 0.45 * s, 5.25 * s};

        // Two points that coincide with the pixel centres (1,3) and (4,3).
        double[][] pts = {{1.0 * s, 4.0 * s}, {3.0 * s, 3.0 * s}};

        Box box = new Box(frm, 1, c1, c2, null);
        Interval interval = new Interval(frm, c1, c2, null);
        Circle circle = new Circle(frm, centre, 2.0 * s, null);
        Ellipse ellipse = new Ellipse(frm, 0, centre, axis1, axis2, null);
        Polygon square = new Polygon(frm, 4, sqX, sqY, null);
        Polygon triangle = new Polygon(frm, 3, triX, triY, null);
        PointList pointlist = new PointList(frm, 2, pts, null);

        checkRegion("Box", s, box, null, true, true, grids);
        checkRegion("Interval", s, interval, null, true, true, grids);
        checkRegion("Circle", s, circle, null, true, true, grids);
        checkRegion("Ellipse", s, ellipse, null, true, !simplified, grids);
        checkRegion("Polygon (square)", s, square, null, true, true, grids);
        checkRegion("Polygon (triangle)", s, triangle, null, true, true, grids);

        // Closed has no effect on a PointList, so only Negated is varied.
        checkRegion("PointList", s, pointlist, null, false, true, grids);

        // A CmpRegion combining a closed Box with an open Circle.
        Region closedBox = (Region) box.copy();
        closedBox.setClosed(true);
        Region openCircle = (Region) circle.copy();
        openCircle.setClosed(false);
        checkRegion(
                "CmpRegion (closed Box AND open Circle)",
                s,
                new CmpRegion(closedBox, openCircle, CmpRegion.AST__AND),
                null,
                false,
                true,
                grids);
        checkRegion(
                "CmpRegion (closed Box OR open Circle)",
                s,
                new CmpRegion(closedBox, openCircle, CmpRegion.AST__OR),
                null,
                false,
                true,
                grids);
    }

    /**
     * Checks the masks of a Region and its negation, with Closed set to false and to true if {@code
     * setclosed}, or left as supplied otherwise, on each of the grids. {@code map} is the Mapping
     * from the Frame of the Region to grid coordinates, or null if the Region is in grid
     * coordinates.
     */
    private static void checkRegion(
            String name, double s, Region reg, Mapping map, boolean setclosed, boolean usetran, int[][][] grids) {
        int nclosed = setclosed ? 2 : 1;
        for (int closed = 0; closed < nclosed; closed++) {
            for (int negated = 0; negated < 2; negated++) {
                Region copy = (Region) reg.copy();
                String label;
                if (setclosed) {
                    copy.setClosed(closed == 1);
                    label = name + ", scale " + CFormat.format("%g", s) + ", Closed=" + closed + ", Negated=" + negated;
                } else {
                    label = name + ", scale " + CFormat.format("%g", s) + ", Negated=" + negated;
                }
                if (negated == 1) {
                    copy.negate();
                }
                for (int[][] grid : grids) {
                    checkGrid(label, copy, map, usetran, grid[0], grid[1]);
                }
            }
        }
    }

    /**
     * Checks that the inside and outside masks of a Region over the grid are complements, and, if
     * {@code usetran}, that the inside mask holds exactly the pixel centres that the transformation
     * reports as inside the Region. For a Polygon only the pixel centres within its bounding box are
     * compared with the transformation.
     */
    private static void checkGrid(String label, Region reg, Mapping map, boolean usetran, int[] lbnd, int[] ubnd) {
        int nx = ubnd[0] - lbnd[0] + 1;
        int ny = ubnd[1] - lbnd[1] + 1;
        int npix = nx * ny;

        // The first grid axis varies fastest, as the mask expects.
        double[] x = new double[npix];
        double[] y = new double[npix];
        int i = 0;
        for (int iy = lbnd[1]; iy <= ubnd[1]; iy++) {
            for (int ix = lbnd[0]; ix <= ubnd[0]; ix++) {
                x[i] = ix;
                y[i] = iy;
                i++;
            }
        }

        // The Region's transformation defines membership: it leaves points inside the Region
        // unchanged and sets points outside it to bad. If the Region is not in grid coordinates,
        // the pixel centres are first transformed into its Frame through the inverse of the Mapping.
        double[] sx = x;
        double[] sy = y;
        double[][] tran = null;
        if (usetran) {
            if (map != null) {
                double[][] sp = map.tran2(npix, x, y, false);
                sx = sp[0];
                sy = sp[1];
            }
            tran = reg.tran2(npix, sx, sy, true);
        }

        // For a Polygon, compare only the pixel centres within its bounding box, where its
        // transformation is reliable. The bounds are those of the un-negated Region whatever its
        // Negated attribute. The tolerance admits a pixel centre on the edge of the box and excludes
        // the next pixel centre beyond it, whether the box is in grid coordinates or in radians on
        // the sky. Distances along each axis are measured by the Region's Frame, so that a longitude
        // near 180 degrees compares correctly whichever side of it the Mapping places a value.
        boolean ispoly = reg instanceof Polygon;
        double[][] rbnd = null;
        Frame frm = null;
        double tol = 0.0;
        if (usetran && ispoly) {
            rbnd = reg.getRegionBounds();
            frm = reg.getRegionFrame();
            tol = map != null ? 1.0e-9 : 1.0e-6;
        }

        boolean closedSetBefore = reg.test("Closed");
        boolean closedBefore = reg.getClosed();
        boolean negatedBefore = reg.getNegated();

        int[] min = new int[npix];
        int[] mout = new int[npix];
        int nin = reg.maskI(map, true, 2, lbnd, ubnd, min, 1);
        int nout = reg.maskI(map, false, 2, lbnd, ubnd, mout, 1);

        int nset = 0;
        int nsetout = 0;
        int nboth = 0;
        int nneither = 0;
        int ncompared = 0;
        int ntrue = 0;
        List<Integer> wrong = new ArrayList<>();
        for (i = 0; i < npix; i++) {
            if (min[i] != 0) {
                nset++;
            }
            if (mout[i] != 0) {
                nsetout++;
            }
            if (min[i] != 0 && mout[i] != 0) {
                nboth++;
            }
            if (min[i] == 0 && mout[i] == 0) {
                nneither++;
            }
            if (tran == null) {
                continue;
            }
            boolean compare = true;
            if (rbnd != null) {
                double px = sx[i];
                double py = sy[i];
                if (frm.axDistance(1, rbnd[0][0], px) < -tol
                        || frm.axDistance(1, px, rbnd[1][0]) < -tol
                        || frm.axDistance(2, rbnd[0][1], py) < -tol
                        || frm.axDistance(2, py, rbnd[1][1]) < -tol) {
                    compare = false;
                }
            }
            if (compare) {
                ncompared++;
                boolean inside = tran[0][i] != BAD;
                if (inside) {
                    ntrue++;
                }
                if ((min[i] != 0) != inside) {
                    wrong.add(i);
                }
            }
        }

        assertTrue(
                nboth == 0 && nneither == 0,
                label + ", " + npix + " pixels: " + nboth + " pixels in both masks, " + nneither + " in neither");
        StringBuilder first = new StringBuilder();
        for (int j = 0; j < wrong.size() && j < 5; j++) {
            int k = wrong.get(j);
            first.append(" (")
                    .append(CFormat.format("%g", x[k]))
                    .append(',')
                    .append(CFormat.format("%g", y[k]))
                    .append(')');
        }
        assertEquals(
                0,
                wrong.size(),
                label + ", " + npix + " pixels (" + ncompared + " compared): " + ntrue
                        + " inside; inside mask wrong at " + wrong.size() + ", the first at" + first);
        assertTrue(
                nin == nset && nout == nsetout,
                label + ", " + npix + " pixels: astMask returned " + nin + " and " + nout + ", expected " + nset
                        + " and " + nsetout);
        assertTrue(
                reg.test("Closed") == closedSetBefore
                        && reg.getClosed() == closedBefore
                        && reg.getNegated() == negatedBefore,
                label + ": astMask changed the Closed or Negated attribute");
    }
}
