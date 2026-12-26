package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
