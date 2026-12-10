package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_tran_definedness.rs}: which directions a Mapping defines,
 * its TranForward and TranInverse attributes, in its current orientation, a CmpMap combining its
 * components'.
 */
class TranDefinednessTest {

    /**
     * A 1-in, 1-out PolyMap with no usable inverse: forward coefficients only and the iterative
     * inverse explicitly disabled, since IterInverse otherwise defaults on when no inverse
     * coefficients are supplied (polymap.c {@code GetIterInverse}).
     */
    private static PolyMap fwdOnlyPolymap() {
        PolyMap pm = new PolyMap(1, 1, 1, new double[] {1.0, 1.0, 2.0}, 0, null);
        pm.setIterInverse(false);
        return pm;
    }

    @Test
    void polymapForwardOnlyHasNoInverse() {
        PolyMap pm = fwdOnlyPolymap();
        assertTrue(pm.getTranForward());
        assertFalse(pm.getTranInverse());
    }

    @Test
    void polymapIterInverseProvidesInverse() {
        PolyMap pm = fwdOnlyPolymap();
        pm.setIterInverse(true);
        assertTrue(pm.getTranForward());
        assertTrue(pm.getTranInverse());
    }

    /**
     * As for a PolyMap, a forward-only ChebyMap with as many outputs as inputs iterates on its
     * forward transformation, so it has an inverse (chebymap.c since {@code dad380be}).
     */
    @Test
    void chebymapForwardOnlySquareHasAnIterativeInverse() {
        ChebyMap cm = new ChebyMap(
                1, 1, 1, new double[] {1.0, 1.0, 1.0}, 0, null, new double[] {0.0}, new double[] {1.0}, null, null);
        assertTrue(cm.getTranForward());
        assertTrue(cm.getTranInverse());
    }

    @Test
    void chebymapForwardOnlyRectangularHasNoInverse() {
        ChebyMap cm = new ChebyMap(
                2,
                1,
                1,
                new double[] {1.0, 1.0, 1.0, 0.0},
                0,
                null,
                new double[] {0.0, 0.0},
                new double[] {1.0, 1.0},
                null,
                null);
        assertTrue(cm.getTranForward());
        assertFalse(cm.getTranInverse());
    }

    @Test
    void polymapInvertSwapsDefinedness() {
        PolyMap pm = fwdOnlyPolymap();
        pm.invert();
        assertFalse(pm.getTranForward());
        assertTrue(pm.getTranInverse());
    }

    /**
     * A 2-out, 3-in matrix that stays in full form, so that, not being square, it has no inverse
     * (matrixmap.c {@code InvertMatrix}).
     */
    private static MatrixMap nonSquareFullMatrixmap() {
        return new MatrixMap(3, 2, new double[][] {{1.0, 2.0, 3.0}, {4.0, 5.0, 6.0}});
    }

    @Test
    void matrixmapNonSquareFullHasNoInverse() {
        MatrixMap mm = nonSquareFullMatrixmap();
        assertTrue(mm.getTranForward());
        assertFalse(mm.getTranInverse());
    }

    @Test
    void matrixmapInvertSwapsDefinedness() {
        MatrixMap mm = nonSquareFullMatrixmap();
        mm.invert();
        assertFalse(mm.getTranForward());
        assertTrue(mm.getTranInverse());
    }

    @Test
    void matrixmapSingularSquareHasNoInverse() {
        MatrixMap mm = new MatrixMap(2, 2, new double[][] {{1.0, 2.0}, {2.0, 4.0}});
        assertTrue(mm.getTranForward());
        assertFalse(mm.getTranInverse());
    }

    /**
     * A 2-out, 3-in selection matrix compresses to unit form, which C defines in both directions
     * whatever its shape (matrixmap.c {@code GetTranForward} and {@code GetTranInverse}).
     */
    @Test
    void matrixmapNonSquareUnitHasBothDirections() {
        MatrixMap mm = new MatrixMap(3, 2, new double[][] {{1.0, 0.0, 0.0}, {0.0, 1.0, 0.0}});
        assertTrue(mm.getTranForward());
        assertTrue(mm.getTranInverse());
        mm.invert();
        assertTrue(mm.getTranForward());
        assertTrue(mm.getTranInverse());
    }

    @Test
    void cmpmapSeriesDefinednessFollowsComponents() {
        CmpMap cmp = new CmpMap(fwdOnlyPolymap(), new ZoomMap(1, 2.0), true);
        assertTrue(cmp.getTranForward());
        assertFalse(cmp.getTranInverse());
    }

    @Test
    void cmpmapParallelDefinednessFollowsComponents() {
        CmpMap cmp = new CmpMap(fwdOnlyPolymap(), new ZoomMap(1, 2.0), false);
        assertTrue(cmp.getTranForward());
        assertFalse(cmp.getTranInverse());
    }

    @Test
    void cmpmapInvertSwapsDefinedness() {
        CmpMap cmp = new CmpMap(fwdOnlyPolymap(), new ZoomMap(1, 2.0), true);
        cmp.invert();
        assertFalse(cmp.getTranForward());
        assertTrue(cmp.getTranInverse());
    }

    @Test
    void cmpmapOfTwoWayComponentsHasBothDirections() {
        CmpMap cmp = new CmpMap(new ZoomMap(2, 2.0), new ZoomMap(2, 0.5), true);
        assertTrue(cmp.getTranForward());
        assertTrue(cmp.getTranInverse());
    }

    /**
     * A TranMap's forward transformation is its first Mapping's forward one and its inverse its
     * second Mapping's inverse one, so C refuses a second Mapping with no inverse (tranmap.c {@code
     * astInitTranMap}, AST__INTRD) rather than making a TranMap without one.
     */
    @Test
    void tranmapNeedsBothDirections() {
        AstException e = assertThrows(AstException.class, () -> new TranMap(new ZoomMap(1, 2.0), fwdOnlyPolymap()));
        assertEquals(AstException.AST__INTRD, e.getStatus());
    }
}
