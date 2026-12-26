package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The search for the cells of a Region: its parts, as the unit tests of Rust {@code
 * regions/moc.rs} test them, and the checks of C {@code ast_tester/testmoc.c} that compare the
 * search along the boundary with a test of the centre of every cell of the Region's box, which
 * MinOrder equal to MaxOrder gives.
 */
class MocSearchTest {

    private static final double DEG = Math.PI / 180.0;

    // ------------------------------------------------------------------
    // The parts of the search
    // ------------------------------------------------------------------

    @Test
    void theParentOfAChildIsTheCell() {
        for (long ix = -4; ix <= 4; ix++) {
            assertEquals(ix, MocBoundary.parentIndex(2 * ix - 1));
            assertEquals(ix, MocBoundary.parentIndex(2 * ix));
        }
    }

    @Test
    void aKeyHoldsBothIndices() {
        long bias = 1L << 30;
        assertNotEquals(MocBoundary.cellKey(1, 2), MocBoundary.cellKey(2, 1));
        assertEquals(((-5 + bias) << 32) | (3 + bias), MocBoundary.cellKey(3, -5));
    }

    private static boolean[] near(MocBoundary boundary, int order, long... xy) {
        boolean[] out = new boolean[xy.length / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = boundary.near(order, xy[2 * i], xy[2 * i + 1]);
        }
        return out;
    }

    @Test
    void theAncestorsOfTheCellOfAMeshPointAreNearTheBoundary() {
        // Both points are in cell (4, 4) at order 3, and so in (2, 2) at order 2 and (1, 1) at 1 and 0.
        MocBoundary b = new MocBoundary(new double[][] {{4.2, 4.4}, {4.4, 4.3}}, 0.7, 3, 0);
        assertArrayEquals(new boolean[] {true, true, true, false, false}, near(b, 2, 2, 2, 3, 3, 1, 1, 4, 4, 0, 2));
        assertArrayEquals(new boolean[] {true, true, false}, near(b, 1, 1, 1, 2, 0, 3, 1));
        assertArrayEquals(new boolean[] {true, true, false}, near(b, 0, 1, 1, 0, 2, 1, 3));
    }

    @Test
    void aCoarseMeshWidensTheBoundary() {
        // A spacing of 3 cells at order 3 is 1.5 cells at order 2, 0.75 at 1 and 0.375 at 0.
        MocBoundary b = new MocBoundary(new double[][] {{4.2}, {4.4}}, 3.0, 3, 0);
        assertArrayEquals(new boolean[] {true, false}, near(b, 2, 4, 4, 5, 4));
        assertArrayEquals(new boolean[] {true, false}, near(b, 1, 2, 2, 3, 2));
    }

    private static Circle planeCircle(double x, double y, double r) {
        return new Circle(new Frame(2), 1, new double[] {x, y}, new double[] {r}, null);
    }

    @Test
    void theLengthOfAMeshIsThatOfAClosedLoop() {
        assertEquals(4.0, MocBoundary.meshLength(new double[][] {{0, 1, 1, 0}, {0, 0, 1, 1}}));
        assertEquals(AstObject.AST__BAD, MocBoundary.meshLength(new double[][] {{0, 1, AstObject.AST__BAD}, {0, 0, 1}
        }));
        assertEquals(AstObject.AST__BAD, MocBoundary.meshLength(new double[2][0]));
    }

    @Test
    void theScaleIsThatOfTheLongestComponent() {
        CmpRegion both = new CmpRegion(planeCircle(0.0, 0.0, 10.0), planeCircle(100.0, 0.0, 30.0), CmpRegion.AST__OR);
        MocBoundary.Scale scale = new MocBoundary.Scale(8);
        assertTrue(scale.measure(both, null));
        assertEquals(2.0 * Math.PI * 30.0, scale.length, 0.01 * 2.0 * Math.PI * 30.0);
        assertEquals(0.0, scale.spacing);
    }

    @Test
    void theScaleOfAMocIsTheSizeOfItsCells() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 5, 100);
        MocBoundary.Scale scale = new MocBoundary.Scale(8);
        assertTrue(scale.measure(moc, null));
        assertEquals(8.0, scale.spacing);
        assertEquals(0.0, scale.length);
    }

    @Test
    void theMeshHasAPointToACell() {
        Circle circle = planeCircle(0.0, 0.0, 1000.0);
        MocBoundary.Mesh mesh = MocBoundary.meshOf(circle, 8);
        assertEquals(Math.ceil(2.0 * Math.PI * 1000.0), mesh.points[0].length, 1.0);
        assertEquals(mesh.points[0].length, circle.getMeshSize());
        assertEquals(1.0, mesh.spacing, 1.0e-3);
        assertEquals(200, MocBoundary.meshOf(planeCircle(0.0, 0.0, 10.0), 8).points[0].length);
    }

    @Test
    void theMeshIsOfLimitedSize() {
        MocBoundary.Mesh mesh = MocBoundary.meshOf(planeCircle(0.0, 0.0, 400000.0), 8);
        assertEquals(2097152, mesh.points[0].length);
        assertTrue(mesh.spacing > 1.0);
        assertNull(MocBoundary.meshOf(new NullRegion(new Frame(2), null), 8));
    }

    @Test
    void boundsBeyondAnyGridIndexAreAnError() {
        for (double scale : new double[] {1.0e-300, -1.0e-300}) {
            double[] zero = {0.0, 0.0};
            Mapping[] maps = {
                null, new WinMap(2, zero, new double[] {1.0, 1.0}, zero, new double[] {scale, scale}), new UnitMap(2)
            };
            AstException e = assertThrows(
                    AstException.class,
                    () -> MocSearch.boundsAtMinOrder(maps, 2, 1, new long[] {-5, -5, 5, 5}, "astAddRegion"));
            assertEquals(AstException.AST__NODEF, e.getStatus());
        }
    }

    @Test
    void aMarginBeyondAnyGridIndexIsAnError() {
        assertArrayEquals(new long[] {0, 1, 4, 5}, MocSearch.widenByOneCell(new long[] {1, 2, 3, 4}, "astAddRegion"));
        for (long[] box : new long[][] {{Long.MIN_VALUE, 0, 0, 0}, {0, 0, 0, Long.MAX_VALUE}}) {
            AstException e = assertThrows(AstException.class, () -> MocSearch.widenByOneCell(box, "astAddRegion"));
            assertEquals(AstException.AST__NODEF, e.getStatus());
        }
    }

    // ------------------------------------------------------------------
    // The search against a test of every cell
    // ------------------------------------------------------------------

    private static Circle circle(double lon, double lat, double radius) {
        return MocAddTest.circle(lon * DEG, lat * DEG, radius * DEG);
    }

    private static Moc mocOf(Region region, int maxOrder, int minOrder) {
        Moc moc = MocAddTest.ordered(maxOrder, minOrder);
        moc.addRegion(Moc.AST__OR, region);
        return moc;
    }

    private static void assertSameCells(Moc want, Moc got) {
        assertNotEquals(0, want.getMocLength(), "an empty Moc proves nothing");
        Moc diff = (Moc) got.copy();
        diff.addRegion(Moc.AST__XOR, want);
        assertEquals(0, diff.getMocLength(), "cells that differ");
    }

    /** The default search gives the cells that testing every cell does. */
    private static Moc assertSearched(Region region, int maxOrder) {
        Moc moc = mocOf(region, maxOrder, -1);
        assertSameCells(mocOf(region, maxOrder, maxOrder), moc);
        return moc;
    }

    @Test
    void aLargeRegionIsTheAreaOutsideItsBoundary() {
        MocAddTest.assertCells("0/4-11 1/0-2 4-6 8-10 12-14 2/12 28 44 60", mocOf(circle(0, -90, 150), 2, 2));
    }

    /** Two ways of finding the same cells, but for those whose centres rounding puts on either side of the boundary. */
    @Test
    void aLargeRegionAtHighOrderIsFoundFromItsComplement() {
        Moc moc = mocOf(circle(20, 30, 170), 16, -1);
        Moc other = MocAddTest.ordered(16, -1);
        other.addMocString(Moc.AST__OR, false, -1, "0/0-11");
        other.addRegion(Moc.AST__XOR, circle(200, -30, 10));
        moc.addRegion(Moc.AST__XOR, other);
        double res = moc.getMaxRes() / 60.0;
        assertTrue(moc.getMocArea() / (res * res) <= 100.0);
    }

    @Test
    void theOrderTheSearchStartsAtDoesNotMatter() {
        Circle c = circle(20, 30, 80);
        Moc moc = mocOf(c, 10, -1);
        assertEquals(5, moc.getMinOrder());
        assertFalse(moc.test("MinOrder"));
        assertTrue(moc.getMocLength() >= 1000);
        assertSameCells(moc, mocOf(c, 10, 5));
        assertSameCells(moc, mocOf(c, 10, 9));
    }

    @Test
    void theCellWhoseCentreIsInTheRegionIsFound() {
        Moc one = MocAddTest.ordered(8, -1);
        one.addCell(Moc.AST__OR, 8, 340025);
        double[][] box = one.getRegionBounds();
        double lon = 0.5 * (box[0][0] + box[1][0]);
        double lat = 0.5 * (box[0][1] + box[1][1]);
        Moc moc = mocOf(MocAddTest.circle(lon, lat, 2.0 * Math.PI / (180.0 * 60.0)), 8, 8);
        assertEquals(1, moc.getMocLength());
        assertTrue(moc.testCell(8, 340025, false));
    }

    @Test
    void simpleRegionsAreSearched() {
        assertSearched(circle(30, 20, 0.3), 8);
        assertSearched(circle(0, 0, 10), 9);
        assertSearched(circle(80, 10, 40), 2);
        Circle negated = circle(250, -40, 10);
        negated.negate();
        assertSearched(negated, 8);
        // Thinner than a cell.
        Polygon strip = new Polygon(
                MocAddTest.sky("ICRS"),
                4,
                new double[] {202 * DEG, 200 * DEG, 200 * DEG, 202 * DEG},
                new double[] {9.98 * DEG, 9.98 * DEG, 10.02 * DEG, 10.02 * DEG},
                null);
        assertSearched(strip, 10);
    }

    @Test
    void theMeshSizeOfTheRegionDoesNotMatter() {
        Circle small = circle(300, 60, 4);
        small.setMeshSize(20);
        assertSearched(small, 9);
        assertEquals(20, small.getMeshSize());

        Moc plain = mocOf(circle(100, -20, 60), 8, -1);
        Circle coarse = circle(100, -20, 60);
        coarse.setMeshSize(5);
        assertSameCells(plain, assertSearched(coarse, 8));
        assertEquals(5, coarse.getMeshSize());
    }

    @Test
    void aRegionWithNoMeshIsSearched() {
        assertEquals(
                0, mocOf(new NullRegion(MocAddTest.sky("ICRS"), null), 6, -1).getMocLength());
        // An Interval without limits in longitude has no mesh; the lengths are from C
        // docs/c-library-bugs/moc_of_pointlist.c.
        Interval band = new Interval(
                MocAddTest.sky("ICRS"),
                new double[] {AstObject.AST__BAD, -0.1},
                new double[] {AstObject.AST__BAD, 0.1},
                null);
        assertEquals(267, mocOf(band, 6, -1).getMocLength());
        assertEquals(45, mocOf(band, 6, 6).getMocLength());
    }

    /** From C {@code docs/c-library-bugs/moc_of_pointlist.c}. */
    @Test
    void pointsOffTheSkyAreInAPointListAsInC() {
        SkyFrame sky = MocAddTest.sky("ICRS");
        PointList one = new PointList(sky, 1, new double[][] {{0.2}, {0.1}}, null);
        PointList two = new PointList(sky, 2, new double[][] {{0.2, 0.3}, {0.1, 0.4}}, null);
        assertEquals("0/1-3 6-7 9-11 1/1 3 20-21 23 32-33 6/", mocOf(one, 6, -1).getMocString(false));
        assertEquals(
                "0/1-2 6-7 9-11 1/1 3 14-15 20-21 23 32-33 6/",
                mocOf(two, 6, -1).getMocString(false));
        assertEquals(0, mocOf(two, 6, 6).getMocLength());
    }

    @Test
    void aHoleAndAnIslandSmallerThanACellAreFound() {
        Circle hole = circle(100, -20, 0.1);
        hole.negate();
        CmpRegion cut = new CmpRegion(circle(100, -20, 5), hole, CmpRegion.AST__AND);
        CmpRegion shape = new CmpRegion(cut, circle(107, -20, 0.1), CmpRegion.AST__OR);
        Moc moc = assertSearched(shape, 10);
        double[][] out = moc.tran2(2, new double[] {100 * DEG, 107 * DEG}, new double[] {-20 * DEG, -20 * DEG}, true);
        assertEquals(AstObject.AST__BAD, out[0][0], "the hole is filled in");
        assertNotEquals(AstObject.AST__BAD, out[0][1], "the island is missing");
    }

    /** A Box clipped by a Circle, which keeps a short arc of the Circle's boundary. */
    private static CmpRegion clipped() {
        Box box = new Box(
                MocAddTest.sky("ICRS"),
                0,
                new double[] {239.5 * DEG, 0.0},
                new double[] {241.0 * DEG, 1.0 * DEG},
                null);
        return new CmpRegion(circle(180, 0, 60), box, CmpRegion.AST__AND);
    }

    @Test
    void compoundRegionsAreSearched() {
        assertSearched(clipped(), 10);
        Moc part = mocOf(circle(50, 40, 3), 7, 7);
        assertSearched(new CmpRegion(part, circle(54, 40, 2), CmpRegion.AST__OR), 10);
        StcResourceProfile stc = new StcResourceProfile(clipped(), new AstroCoords[0]);
        assertSearched(new CmpRegion(stc, circle(240, 3, 0.5), CmpRegion.AST__OR), 10);
    }

    @Test
    void aCompoundRegionMappedIntoAnotherSystemIsSearched() {
        SkyFrame fk5 = MocAddTest.sky("FK5");
        final SkyFrame gal = MocAddTest.sky("Galactic");
        double[] centre = {100 * DEG, -20 * DEG};
        Circle disc = new Circle(fk5, 1, centre, new double[] {5 * DEG}, null);
        Circle hole = new Circle(fk5, 1, centre, new double[] {0.1 * DEG}, null);
        hole.negate();
        FrameSet fs = fk5.convert(gal, "");
        Region mapped = new CmpRegion(disc, hole, CmpRegion.AST__AND).mapRegion(fs, gal);
        double[][] g = fs.tran2(1, new double[] {centre[0]}, new double[] {centre[1]}, true);
        Circle other = new Circle(gal, 1, new double[] {g[0][0] + 3 * DEG, g[1][0]}, new double[] {2 * DEG}, null);
        assertSearched(new CmpRegion(mapped, other, CmpRegion.AST__OR), 10);
    }
}
