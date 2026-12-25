package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * Translation of the unit tests in Rust {@code src/mappings/matrix.rs}, which invert a full
 * matrix as C's {@code InvertMatrix} (matrixmap.c) does, through {@code astMtrSolve}.
 */
class MatrixMapModuleTest {

    @Test
    void gaussJordan2x2() {
        double[] inv = MatrixMap.invertMatrix(MatrixMap.FULL, 2, 2, new double[] {2.0, 0.0, 0.0, 4.0});
        assertNotNull(inv);
        assertEquals(0.5, inv[0], 1e-12);
        assertEquals(0.0, inv[1], 1e-12);
        assertEquals(0.0, inv[2], 1e-12);
        assertEquals(0.25, inv[3], 1e-12);
    }

    @Test
    void gaussJordanSingular() {
        assertNull(MatrixMap.invertMatrix(MatrixMap.FULL, 2, 2, new double[] {1.0, 2.0, 2.0, 4.0}));
    }

    /** The MatrixMap of the rotation about the x, z and x axes by {@code angles}, in radians. */
    private static MatrixMap eulerMatrix(double... angles) {
        double[][] m = Pal.deuler("xzx", angles[0], angles[1], angles[2]);
        return new MatrixMap(3, 3, m);
    }

    private static MatrixMap diagonal(int nin, int nout, double... diag) {
        return new MatrixMap(nin, nout, MatrixMap.DIAGONAL, diag);
    }

    /** The angles are within the ranges the formulae give: the second in (0, pi), the others in (-pi, pi]. */
    @Test
    void eulerAnglesAreThoseOfTheRotation() {
        for (double[] angles : new double[][] {{0.3, 1.1, -2.0}, {-2.5, 0.2, 0.7}, {1.0, 3.0, 3.1}}) {
            assertArrayEquals(angles, eulerMatrix(angles).mtrEuler(), 1e-12);
        }
    }

    @Test
    void eulerAnglesOfAnInvertedMatrixMapAreThoseOfItsInverse() {
        MatrixMap map = eulerMatrix(0.3, 1.1, -2.0);
        double[] forward = map.mtrGet(true, true, new int[1]);
        map.invert();
        double[] angles = map.mtrEuler();
        double[] back = eulerMatrix(angles).mtrGet(true, true, new int[1]);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                assertEquals(forward[3 * j + i], back[3 * i + j], 1e-12);
            }
        }
        assertEquals(1.1, angles[1], 1e-12);
    }

    @Test
    void eulerAnglesAtTheEndsOfTheRangeOfTheSecond() {
        assertArrayEquals(
                new double[] {0.4, 0.0, 0.0}, eulerMatrix(0.4, 0.0, 0.0).mtrEuler(), 1e-12);
        assertArrayEquals(new double[3], diagonal(3, 3, 1.0, 1.0, 1.0).mtrEuler(), 1e-12);
        assertArrayEquals(
                new double[] {0.0, Math.PI, 0.0},
                diagonal(3, 3, -1.0, -1.0, 1.0).mtrEuler(),
                1e-12);
    }

    @Test
    void whatIsNotARotationOfThreeAxesHasNoEulerAngles() {
        MatrixMap[] others = {
            diagonal(3, 3, 2.0, 2.0, 2.0),
            diagonal(3, 3, -1.0, 1.0, 1.0),
            new MatrixMap(3, 3, new double[][] {{1.0, 1.0, 0.0}, {0.0, 1.0, 0.0}, {0.0, 0.0, 1.0}}),
            diagonal(2, 2, 1.0, 1.0),
            diagonal(3, 2, 1.0, 1.0),
            new MatrixMap(3, 3, new double[][] {{1.0, 0.0, 0.0}, {1.0, 0.0, 0.0}, {0.0, 0.0, 1.0}}),
            new MatrixMap(3, 3, new double[][] {{1.0, AstObject.AST__BAD, 0.0}, {0.0, 1.0, 0.0}, {0.0, 0.0, 1.0}})
        };
        for (MatrixMap map : others) {
            assertNull(map.mtrEuler());
        }
        // Within 1e-5 of a rotation is a rotation.
        assertNotNull(diagonal(3, 3, 1.0 + 2e-6, 1.0, 1.0).mtrEuler());
    }
}
