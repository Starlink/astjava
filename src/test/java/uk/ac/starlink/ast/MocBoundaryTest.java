package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testmocboundary.c}, by way of Rust {@code
 * tests/test_mocboundary.rs}: a Moc made from a Region honours the Closed attribute of the Region
 * where the centre of a cell lies on the boundary of the Region.
 *
 * <p>A closed Region holds the points on its boundary and an open one does not, whether or not the
 * Region is negated. The search finds the cells of a Region that covers most of the sky by finding
 * those of the rest of the sky, so the Regions include some of each, with boundaries through the
 * centres of cells; one round the pole is searched in a projection whose cuts pass through the pole
 * and halve cells. Each is used closed and open, negated and not, with MinOrder at MaxOrder, at its
 * default, and two orders above MaxOrder. In the last case the Moc must hold every cell all of
 * whose cells at MinOrder have their centres in the Region, and none that has no such cell; whether
 * it holds a cell that has some depends on the search.
 */
class MocBoundaryTest {

    private static final int ORDER = 5;
    private static final int NSIDE = 1 << ORDER;
    private static final int NCELL = 12 * NSIDE * NSIDE;
    private static final int OVERSAMPLE = 2;
    private static final double D2R = 0.017453292519943295;

    /** The ranges of longitude and latitude of two Polygons. The corners of the first are the centres of cells. */
    private static final double[] BOX1 = {7.03125, 18.28125, 0.0, 8.0};

    private static final double[] BOX2 = {200.0, 210.0, -30.0, -20.0};

    /** The centres of the cells, from the formulae for the rings of HEALPix (Gorski et al. 2005, ApJ 622, 759). */
    private static final double[][] CENTRES = findCentres();

    private static double[][] findCentres() {
        double[][] out = new double[2][NCELL];
        double nside = NSIDE;
        int n = 0;
        for (int i = 1; i < 4 * NSIDE; i++) {
            int ring = Math.min(i, 4 * NSIDE - i);
            boolean cap = ring < NSIDE;
            double z = cap ? 1.0 - ring * ring / (3.0 * nside * nside) : 4.0 / 3.0 - 2.0 * i / (3.0 * nside);
            double lat = cap && i > ring ? -Math.asin(z) : Math.asin(z);
            double s = (i - NSIDE) % 2 == 0 ? 1.0 : 0.0;
            int count = cap ? 4 * ring : 4 * NSIDE;
            for (int j = 0; j < count; j++) {
                out[0][n] = cap ? (j + 0.5) * Math.PI / (2 * ring) : (j + 0.5 * s) * Math.PI / (2.0 * nside);
                out[1][n] = lat;
                n++;
            }
        }
        if (n != NCELL) {
            throw new IllegalStateException(n + " cells");
        }
        return out;
    }

    /** A Polygon with its vertices anticlockwise, so that it covers the area inside them, unless {@code clockwise}. */
    private static Polygon polygon(double[] range, boolean clockwise, boolean closed) {
        double[] lon = {range[0], range[1], range[1], range[0]};
        double[] lat = {range[3], range[3], range[2], range[2]};
        double[] x = new double[4];
        double[] y = new double[4];
        for (int i = 0; i < 4; i++) {
            int j = clockwise ? 3 - i : i;
            x[i] = lon[j] * D2R;
            y[i] = lat[j] * D2R;
        }
        Polygon result = new Polygon(MocAddTest.sky("ICRS"), 4, x, y, null);
        result.setClosed(closed);
        return result;
    }

    /** A Polygon with 8 vertices round the north pole at latitude 80 degrees. */
    private static Polygon ring(boolean closed) {
        double[] x = new double[8];
        double[] y = new double[8];
        for (int i = 0; i < 8; i++) {
            x[i] = (360.0 - 45.0 * i) * D2R;
            y[i] = 80.0 * D2R;
        }
        Polygon result = new Polygon(MocAddTest.sky("ICRS"), 8, x, y, null);
        result.setClosed(closed);
        return result;
    }

    private static CmpRegion outsideTwo(boolean closed) {
        Polygon first = polygon(BOX1, false, closed);
        first.negate();
        Polygon second = polygon(BOX2, false, closed);
        second.negate();
        return new CmpRegion(first, second, CmpRegion.AST__AND);
    }

    private static boolean[] inside(Mapping map) {
        double[][] out = map.tran2(NCELL, CENTRES[0], CENTRES[1], true);
        boolean[] result = new boolean[NCELL];
        for (int i = 0; i < NCELL; i++) {
            result[i] = out[0][i] != AstObject.AST__BAD;
        }
        return result;
    }

    private static void check(Region region, int minOrder, String label) {
        final boolean closed = region.getClosed();
        final boolean negated = region.getNegated();
        Moc moc = MocAddTest.ordered(ORDER, minOrder);
        moc.addRegion(Moc.AST__OR, region);
        boolean[] want = inside(region);
        boolean[] got = inside(moc);
        int wrong = 0;
        for (int i = 0; i < NCELL; i++) {
            if (want[i] != got[i]) {
                wrong++;
            }
        }
        assertEquals(0, wrong, label + ", MinOrder " + minOrder + ": cells that disagree with the Region");
        assertEquals(closed, region.getClosed(), label);
        assertEquals(negated, region.getNegated(), label);
    }

    private static void checkOversampled(Region region, String label) {
        Moc fine = MocAddTest.ordered(ORDER + OVERSAMPLE, ORDER + OVERSAMPLE);
        fine.addRegion(Moc.AST__OR, region);
        Moc coarse = MocAddTest.ordered(ORDER, ORDER + OVERSAMPLE);
        coarse.addRegion(Moc.AST__OR, region);
        boolean[] any = new boolean[NCELL];
        boolean[] all = new boolean[NCELL];
        for (int i = 0; i < fine.getMocLength(); i++) {
            long[] cell = fine.getCell(i);
            int shift = 2 * (ORDER - (int) cell[0]);
            if (shift >= 0) {
                for (long k = cell[1] << shift; k < (cell[1] + 1) << shift; k++) {
                    any[(int) k] = true;
                    all[(int) k] = true;
                }
            } else {
                any[(int) (cell[1] >> -shift)] = true;
            }
        }
        int missing = 0;
        int spurious = 0;
        for (int k = 0; k < NCELL; k++) {
            boolean held = coarse.testCell(ORDER, k, true);
            if (all[k] && !held) {
                missing++;
            }
            if (!any[k] && held) {
                spurious++;
            }
        }
        assertEquals(0, missing, label + ": cells wholly inside that the Moc does not hold");
        assertEquals(0, spurious, label + ": cells wholly outside that the Moc holds");
    }

    private static void assertClosedIsHonoured(Function<Boolean, Region> make) {
        for (boolean closed : new boolean[] {true, false}) {
            for (boolean negated : new boolean[] {false, true}) {
                Region region = make.apply(closed);
                if (negated) {
                    region.negate();
                }
                String label = "closed " + closed + ", negated " + negated;
                check(region, ORDER, label);
                check(region, -1, label);
                checkOversampled(region, label);
                region.negate();
                checkOversampled(region, label + " and again");
            }
        }
    }

    @Test
    void centresOfCellsLieOnTheBoundary() {
        boolean[] closed = inside(polygon(BOX1, false, true));
        boolean[] open = inside(polygon(BOX1, false, false));
        int n = 0;
        for (int i = 0; i < NCELL; i++) {
            if (closed[i] && !open[i]) {
                n++;
            }
        }
        assertEquals(11, n);
        double[][] pole = ring(true).tran2(1, new double[] {0.0}, new double[] {90.0 * D2R}, true);
        assertNotEquals(AstObject.AST__BAD, pole[0][0], "the pole is not in the Polygon round it");
    }

    @Test
    void aPolygonWithCentresOfCellsOnItsBoundary() {
        assertClosedIsHonoured(closed -> polygon(BOX1, false, closed));
    }

    @Test
    void aClockwisePolygon() {
        assertClosedIsHonoured(closed -> polygon(BOX1, true, closed));
    }

    @Test
    void theSkyOutsideTwoPolygons() {
        assertClosedIsHonoured(MocBoundaryTest::outsideTwo);
    }

    @Test
    void aPolygonRoundThePole() {
        assertClosedIsHonoured(MocBoundaryTest::ring);
    }
}
