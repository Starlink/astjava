package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The cells and attributes of a Moc: the parts of C's {@code ast_tester/testmoc.c}, and of Rust's
 * {@code tests/test_moc.rs}, that use only these, and what the documentation of each says.
 */
class MocTest {

    private static void assertStatus(int status, Executable call) {
        assertEquals(status, assertThrows(AstException.class, call).getStatus());
    }

    private static long cellCount(int order) {
        return 12L << (2 * order);
    }

    private static Moc ofOrder(int maxOrder) {
        Moc moc = new Moc();
        moc.setMaxOrder(maxOrder);
        return moc;
    }

    /** The Moc of the cells that {@code text} lists as the MOC recommendation's string form does. */
    static Moc mocOf(String text) {
        String[] orders = text.split(" ", -1);
        Moc moc = ofOrder(Integer.parseInt(orders[orders.length - 1].split("/", -1)[0]));
        for (String part : orders) {
            String[] cells = part.split("/", -1);
            for (String range : cells[1].split(",", -1)) {
                String[] ends = range.split("-", -1);
                for (long npix = Long.parseLong(ends[0]); npix <= Long.parseLong(ends[ends.length - 1]); npix++) {
                    moc.addCell(Moc.AST__OR, Integer.parseInt(cells[0]), npix);
                }
            }
        }
        return moc;
    }

    @Test
    void aNewMocIsEmpty() {
        Moc moc = new Moc();
        assertEquals(-1, moc.getMaxOrder());
        assertEquals(0.0, moc.getMaxRes());
        assertEquals(0, moc.getMinOrder());
        assertFalse(moc.test("MaxOrder"));
        assertFalse(moc.test("MinOrder"));
        assertEquals(0, moc.getMocLength());
        assertEquals(8, moc.getMocType());
        assertEquals(0.0, moc.getMocArea());
        assertEquals("ICRS", moc.getC("System"));
        assertFalse(moc.testCell(0, 0, true));
    }

    @Test
    void gridIndicesAndNestedIndicesUndoEachOther() {
        for (int order : new int[] {0, 1, 13, 27}) {
            long perFacet = 1L << (2 * order);
            for (int facet = 0; facet < 12; facet++) {
                for (long k : new long[] {0, perFacet / 3, perFacet / 2, perFacet - 1}) {
                    long nested = facet * perFacet + k;
                    int[] xy = MocCells.nestedToXy(nested, order);
                    String what = "order " + order + " cell " + nested;
                    assertEquals(nested, MocCells.xyToNested(order, xy[0], xy[1]), what);
                    assertEquals(nested, MocCells.posToNested(order, xy[0], xy[1]), what);
                }
            }
            assertArrayEquals(new int[] {-1, -1}, MocCells.nestedToXy(12 * perFacet, order));
        }
        assertEquals(Long.MAX_VALUE, MocCells.xyToNested(3, 0, 1));
        assertEquals(Long.MAX_VALUE, MocCells.xyToNested(3, 1, 40));
        assertEquals(Long.MAX_VALUE, MocCells.posToNested(3, AstObject.AST__BAD, 1.0));
        assertEquals(Long.MAX_VALUE, MocCells.posToNested(3, Double.NaN, 1.0));
    }

    @Test
    void maxOrderCanBeSetOnce() {
        Moc moc = new Moc();
        moc.clear("MaxOrder");
        assertStatus(AstException.AST__INVAR, () -> moc.setMaxOrder(28));
        assertStatus(AstException.AST__INVAR, () -> moc.setMaxOrder(-1));
        assertFalse(moc.test("MaxOrder"));
        moc.setMaxOrder(18);
        assertEquals(18, moc.getMaxOrder());
        assertTrue(moc.test("MaxRes"));
        assertEquals(211076.29 / (1 << 18), moc.getMaxRes());
        assertStatus(AstException.AST__NOWRT, () -> moc.setMaxOrder(18));
        assertStatus(AstException.AST__NOWRT, () -> moc.setMaxRes(1.0));
        assertStatus(AstException.AST__NOWRT, () -> moc.clear("MaxOrder"));
        assertStatus(AstException.AST__NOWRT, () -> moc.clear("MaxRes"));
        assertEquals(18, moc.getMaxOrder());
    }

    @Test
    void aResolutionIsTheNearestOrder() {
        Moc moc = new Moc();
        moc.setMaxRes(0.8);
        assertEquals(18, moc.getMaxOrder());
        moc.setMinRes(100.0);
        assertEquals(11, moc.getMinOrder());
        assertEquals(211076.29 / (1 << 11), moc.getMinRes());
        moc.setMinRes(0.0);
        assertEquals(0, moc.getMinOrder());
        moc.clear("MinRes");
        assertFalse(moc.test("MinOrder"));
        assertStatus(AstException.AST__INVAR, () -> new Moc().setMaxRes(1.0e-6));
    }

    @Test
    void minOrderIsLimitedToTheOrdersThereAre() {
        Moc moc = new Moc();
        moc.set("MinOrder=40");
        assertEquals(27, moc.getMinOrder());
        moc.setMinOrder(-3);
        assertEquals(0, moc.getMinOrder());
        moc.clear("MinOrder");
        moc.setMaxOrder(16);
        assertEquals(11, moc.getMinOrder());
        assertFalse(moc.test("MinRes"));
    }

    @Test
    void derivedAttributesAreReadOnly() {
        Moc moc = new Moc();
        for (String name : new String[] {"MocArea", "MocLength", "MocType"}) {
            assertStatus(AstException.AST__NOWRT, () -> moc.set(name + "=1"));
            assertStatus(AstException.AST__NOWRT, () -> moc.clear(name));
            assertFalse(moc.test(name));
        }
    }

    @Test
    void cellsOutOfRangeAreRefused() {
        Moc moc = ofOrder(5);
        for (int order : new int[] {-1, 28}) {
            assertStatus(AstException.AST__INVAR, () -> moc.addCell(Moc.AST__OR, order, 0));
            assertStatus(AstException.AST__INVAR, () -> moc.testCell(order, 0, true));
        }
        assertStatus(AstException.AST__INVAR, () -> moc.addCell(Moc.AST__OR, 6, 0));
        for (long npix : new long[] {-1, cellCount(4)}) {
            assertStatus(AstException.AST__INVAR, () -> moc.addCell(Moc.AST__OR, 4, npix));
            assertStatus(AstException.AST__INVAR, () -> moc.testCell(4, npix, true));
        }
        assertEquals(0, moc.getMocLength());
        assertStatus(AstException.AST__INVAR, () -> new Moc().addCell(Moc.AST__OR, 28, 0));
    }

    @Test
    void anUnknownWayToCombineLeavesTheMocAlone() {
        Moc moc = new Moc();
        assertStatus(AstException.AST__BDPAR, () -> moc.addCell(4, 3, 7));
        assertFalse(moc.test("MaxOrder"));
        moc.addCell(Moc.AST__OR, 3, 7);
        assertStatus(AstException.AST__BDPAR, () -> moc.addCell(0, 3, 9));
        assertEquals(1, moc.getMocLength());
        assertArrayEquals(new long[] {3, 7}, moc.getCell(0));
    }

    @Test
    void theLastCellAtTheHighestOrderIsHeld() {
        Moc moc = new Moc();
        long last = cellCount(27) - 1;
        moc.addCell(Moc.AST__OR, 27, last);
        assertEquals(27, moc.getMaxOrder());
        assertTrue(moc.testCell(27, last, false));
        assertFalse(moc.testCell(27, last - 1, false));
        assertArrayEquals(new long[] {27, last}, moc.getCell(0));
        assertEquals(1, moc.getMocLength());
        assertEquals(8, moc.getMocType());
        assertStatus(AstException.AST__INVAR, () -> moc.getCell(-1));
        assertStatus(AstException.AST__INVAR, () -> moc.getCell(1));

        moc.addCell(Moc.AST__AND, 0, 10);
        assertEquals(1, moc.getMocLength(), "the Moc does not hold cell 0/10");
        moc.addCell(Moc.AST__AND, 0, 11);
        assertEquals(0, moc.getMocLength(), "cell 0/11 holds the only cell of the Moc");
        moc.addCell(Moc.AST__AND, 0, 11);
        assertEquals(11, moc.getMocLength(), "as in C, a single range combined with nothing is kept");
        assertFalse(moc.testCell(0, 11, true));
    }

    @Test
    void aCellIsAddedRemovedAndToggled() {
        Moc moc = ofOrder(8);
        moc.addCell(Moc.AST__OR, 4, 7);
        moc.addCell(Moc.AST__OR, 4, 7);
        assertEquals(1, moc.getMocLength());
        moc.addCell(Moc.AST__XOR, 5, 28);
        assertEquals(3, moc.getMocLength());
        assertFalse(moc.testCell(5, 28, true));
        assertTrue(moc.testCell(5, 29, true));
        moc.addCell(Moc.AST__XOR, 5, 28);
        assertArrayEquals(new long[] {4, 7}, moc.getCell(0));
        assertTrue(moc.testCell(5, 28, true));
        assertFalse(moc.testCell(5, 28, false));
        moc.addCell(Moc.AST__AND, 4, 7);
        assertEquals(0, moc.getMocLength());
        assertEquals(0.0, moc.getMocArea());
    }

    @Test
    void derivedValuesFollowTheCells() {
        Moc moc = ofOrder(6);
        moc.addCell(Moc.AST__OR, 6, 100);
        double area = moc.getMocArea();
        assertEquals(1, moc.getMocLength());
        moc.addCell(Moc.AST__OR, 6, 200);
        assertEquals(2, moc.getMocLength());
        assertEquals(2.0 * area, moc.getMocArea());
    }

    @Test
    void aCopyHasItsOwnCells() {
        Moc moc = ofOrder(6);
        moc.addCell(Moc.AST__OR, 6, 100);
        Moc copy = (Moc) moc.copy();
        assertEquals(1, copy.getMocLength());
        assertTrue(copy.equalTo(moc));
        copy.addCell(Moc.AST__OR, 6, 200);
        assertEquals(1, moc.getMocLength());
        assertFalse(moc.testCell(6, 200, true));
        assertFalse(copy.equalTo(moc));
        copy.addCell(Moc.AST__AND, 6, 200);
        assertTrue(copy.equalTo(moc));

        Moc finer = ofOrder(7);
        finer.addCell(Moc.AST__OR, 6, 100);
        assertFalse(finer.equalTo(moc), "MaxOrder is part of a Moc");
    }

    @Test
    void theCellsOfAMocMakeItAgain() {
        Moc moc = ofOrder(9);
        for (int i = 0; i < 400; i++) {
            moc.addCell(i % 3 == 0 ? Moc.AST__XOR : Moc.AST__OR, 3 + i % 7, (i * 7919L) % cellCount(3 + i % 7));
        }
        Moc again = ofOrder(moc.getMaxOrder());
        assertNotEquals(0, moc.getMocLength());
        for (int i = 0; i < moc.getMocLength(); i++) {
            long[] cell = moc.getCell(i);
            assertTrue(moc.testCell((int) cell[0], cell[1], false), "cell " + i);
            again.addCell(Moc.AST__OR, (int) cell[0], cell[1]);
        }
        assertTrue(moc.equalTo(again));
    }

    // ------------------------------------------------------------------
    // The Moc as a Region
    // ------------------------------------------------------------------

    /** testmoc.c {@code checkEmptyBounds}: the bounds of an empty Moc and of the whole sky. */
    @Test
    void theBoundsOfNothingAndOfTheWholeSky() {
        Moc moc = new Moc();
        double[][] bounds = moc.getRegionBounds();
        assertArrayEquals(new double[] {1.0, 1.0}, bounds[0]);
        assertArrayEquals(new double[] {-1.0, -1.0}, bounds[1]);
        assertArrayEquals(new double[][] {{AstObject.AST__BAD}, {AstObject.AST__BAD}}, moc.regMesh());
        for (int npix = 0; npix < 12; npix++) {
            moc.addCell(Moc.AST__OR, 0, npix);
        }
        bounds = moc.getRegionBounds();
        assertArrayEquals(new double[] {0.0, -Math.PI / 2}, bounds[0]);
        assertArrayEquals(new double[] {2.0 * Math.PI, Math.PI / 2}, bounds[1]);
        assertArrayEquals(new double[][] {{AstObject.AST__BAD}, {AstObject.AST__BAD}}, moc.regMesh());
    }

    /** testmoc.c {@code checkPinsMask}: each point's flag is at its own place, whatever the order. */
    @Test
    void theMaskOfPinsIsInTheOrderOfThePins() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 2, 37);
        double[][] mesh = moc.regMesh();
        int n = mesh[0].length;
        double[][] pins = new double[2][n + 1];
        for (int i = 0; i < n; i++) {
            pins[0][i] = mesh[0][n - 1 - i];
            pins[1][i] = mesh[1][n - 1 - i];
        }
        pins[0][n] = 3.0;
        pins[1][n] = -1.4;
        boolean[] mask = new boolean[n + 1];
        assertFalse(moc.regPins(pins, null, mask));
        assertFalse(mask[n], "the far point is flagged");
        assertTrue(mask[0], "the first mesh point is not flagged");
        assertFalse(moc.regPins(pins, null, null));
        assertTrue(moc.regPins(mesh, null, null));
    }

    /** Pins far out of range, which are brought into range without a step for each turn. */
    @Test
    void aPinFarOutOfRangeIsJudgedInBoundedTime() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 2, 37);
        double dec = moc.regMesh()[1][0];
        double[][] pins = {{1.0e18, Double.POSITIVE_INFINITY, Double.NaN}, {dec, dec, Double.NaN}};
        assertFalse(moc.regPins(pins, null, new boolean[3]));
        assertStatus(AstException.AST__INTER, () -> moc.regPins(new double[][] {{1.0}}, null, null));
    }

    /** testmoc.c {@code checkEmptyTransform}: an empty Moc needs no MaxOrder to be used as a Mapping. */
    @Test
    void anEmptyMocHoldsNoPosition() {
        Moc moc = new Moc();
        double[] x = {1.0, 4.0};
        double[] y = {0.5, -0.5};
        double[][] out = moc.tran2(2, x, y, true);
        assertArrayEquals(new double[] {AstObject.AST__BAD, AstObject.AST__BAD}, out[0]);
        assertArrayEquals(new double[] {AstObject.AST__BAD, AstObject.AST__BAD}, out[1]);
        moc.negate();
        out = moc.tran2(2, x, y, true);
        assertArrayEquals(x, out[0]);
        assertArrayEquals(y, out[1]);
    }

    @Test
    void theBoundaryFollowsTheCells() {
        Moc moc = ofOrder(4);
        moc.addCell(Moc.AST__OR, 4, 1000);
        double[][] mesh = moc.regMesh();
        double[][] bounds = moc.getRegionBounds();
        double[][] trace = moc.regTrace(new double[] {0.1, 0.4});
        moc.addCell(Moc.AST__OR, 4, 2000);
        assertEquals(4, mesh[0].length);
        assertEquals(8, moc.regMesh()[0].length);
        assertFalse(Arrays.deepEquals(bounds, moc.getRegionBounds()));
        assertFalse(Arrays.deepEquals(trace, moc.regTrace(new double[] {0.1, 0.4})));
        moc.addCell(Moc.AST__AND, 4, 2000);
        assertArrayEquals(mesh, moc.regMesh());
        assertArrayEquals(bounds, moc.getRegionBounds());
    }

    /** The default uncertainty is a Circle of the size of a cell, also once MaxOrder has been set. */
    @Test
    void theDefaultUncertaintyIsTheSizeOfACell() {
        Moc moc = new Moc();
        assertEquals(0.0, ((Circle) moc.getUnc(true)).circlePars()[1][0]);
        moc.addCell(Moc.AST__OR, 3, 7);
        double want = Math.PI / 180.0 * moc.getMaxRes() / 3600.0;
        assertEquals(want, ((Circle) moc.getUnc(true)).circlePars()[1][0], 1.0e-15);
        assertNull(moc.getUnc(false));

        Region unc = new Circle(new SkyFrame(), 1, new double[] {0.0, 0.0}, new double[] {0.01}, null);
        moc.setUnc(unc);
        moc.addCell(Moc.AST__OR, 3, 8);
        assertEquals(0.01, ((Circle) moc.getUnc(false)).circlePars()[1][0], 1.0e-15);
    }

    /** A Moc in Galactic coordinates has the cells it had, and holds the same positions on the sky. */
    @Test
    void aMocInAnotherSystemCoversTheSameSky() {
        Moc moc = mocOf("3/25 4/600-603");
        Moc gal = (Moc) moc.copy();
        gal.set("System=Galactic");
        assertEquals(moc.getMocLength(), gal.getMocLength());
        assertArrayEquals(moc.getCell(1), gal.getCell(1));
        assertFalse(gal.equalTo(moc));
        SkyFrame icrs = new SkyFrame();
        icrs.setSystem("ICRS");
        SkyFrame galactic = new SkyFrame();
        galactic.setSystem("Galactic");
        double[][] centre = moc.cellBoundary(4, 4L * 25 + 2, 1);
        double[][] there =
                icrs.convert(galactic, "").tran2(1, new double[] {centre[0][0]}, new double[] {centre[1][0]}, true);
        assertNotEquals(
                AstObject.AST__BAD, moc.tran2(1, new double[] {centre[0][0]}, new double[] {centre[1][0]}, true)[0][0]);
        assertNotEquals(AstObject.AST__BAD, gal.tran2(1, there[0], there[1], true)[0][0]);
        assertEquals(AstObject.AST__BAD, gal.tran2(1, centre[0], centre[1], true)[0][0]);
        Mapping simple = gal.simplify();
        assertNotEquals(AstObject.AST__BAD, simple.tran2(1, there[0], there[1], true)[0][0]);
    }

    /**
     * testmoc.c {@code checkMeshTieBreak}: of two coincident corners that differ by rounding, the
     * mesh keeps the lower, so that it does not depend on how a sort treats ties.
     */
    @Test
    void theMeshKeepsTheLowerOfTwoTiedCorners() {
        double[] dec = MocOracleTest.low().regMesh()[1];
        assertTrue(Arrays.stream(dec).noneMatch(d -> Math.abs(d - 0.5236026246043699) < 1.0e-14));
        assertTrue(Arrays.stream(dec).anyMatch(d -> Math.abs(d - 0.5235949266007811) < 1.0e-14));
    }
}
