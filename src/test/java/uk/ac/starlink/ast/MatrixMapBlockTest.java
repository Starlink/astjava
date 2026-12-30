package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.BlockCheck.assertAgree;
import static uk.ac.starlink.ast.BlockCheck.assertSame;
import static uk.ac.starlink.ast.BlockCheck.bad;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testmatrixmapblock.c}, with the cases that Rust's {@code
 * tests/test_matrixmapblock.rs} adds: a MatrixMap gives the same results however many points it
 * transforms at once. {@link BlockCheck} says which of C's checks have no counterpart.
 */
class MatrixMapBlockTest {

    private static final double BAD = AstObject.AST__BAD;

    /** A rotation by about 37 degrees, with no zero element. */
    private static final double[] ROT = {0.8, -0.6, 0.6, 0.8};

    /** The first output depends on both inputs, the second on the second input only. */
    private static final double[] ZEL = {2.0, 1.0, 0.0, 3.0};

    /** The second row is zero. */
    private static final double[] ZROW = {2.0, 1.0, 0.0, 0.0};

    /** Negative and positive elements, for the sign of zero. */
    private static final double[] SIGNS = {-2.0, 1.0, 0.5, 1.0};

    /** A bad element in the second row. */
    private static final double[] BADEL = {2.0, 1.0, BAD, 3.0};

    private final BlockCheck u = new BlockCheck();

    private static MatrixMap full(int nin, int nout, double[] elements) {
        return new MatrixMap(nin, nout, MatrixMap.FULL, elements);
    }

    private double[][] pair(int n, double half) {
        return new double[][] {u.fill(n, -half, half), u.fill(n, -half, half)};
    }

    /** Whether a value is a zero with a positive sign. */
    private static boolean positiveZero(double v) {
        return Double.doubleToRawLongBits(v) == 0L;
    }

    /** Both elements of each row are non-zero, so a bad input makes both outputs bad. */
    @Test
    void rotation() {
        int np = 1030;
        double[][] in = pair(np, 1000.0);
        assertAgree("rotation", full(2, 2, ROT), in, true, 7);
        for (int i = 0; i < np; i++) {
            if (i % 7 == 0) {
                in[0][i] = BAD;
            }
            if (i % 11 == 0) {
                in[1][i] = BAD;
            }
        }
        in[1][0] = BAD;
        in[0][255] = BAD;
        in[1][256] = BAD;
        in[0][511] = BAD;
        in[0][np - 1] = BAD;
        double[][] out = assertAgree("rotation with bad inputs", full(2, 2, ROT), in, true, 7);
        for (int i = 0; i < np; i++) {
            boolean anyBad = bad(in[0][i]) || bad(in[1][i]);
            assertEquals(anyBad, bad(out[0][i]), "output 1 of point " + i);
            assertEquals(anyBad, bad(out[1][i]), "output 2 of point " + i);
        }
    }

    /** A bad value in one block only, which leaves the blocks around it with none. */
    @Test
    void oneBlockWithABadInput() {
        double[][] in = pair(1030, 1000.0);
        in[1][600] = BAD;
        double[][] out = assertAgree("one bad input", full(2, 2, ROT), in, true, 7);
        for (int i = 0; i < 1030; i++) {
            assertEquals(i == 600, bad(out[0][i]), "output 1 of point " + i);
            assertEquals(i == 600, bad(out[1][i]), "output 2 of point " + i);
        }
    }

    /** An input that is bad throughout the second of three blocks. */
    @Test
    void oneBlockWithNoGoodInput() {
        double[][] in = pair(600, 10.0);
        Arrays.fill(in[0], 256, 512, BAD);
        double[][] out = assertAgree("one bad block", full(2, 2, ZEL), in, true, 7);
        for (int i = 0; i < 600; i++) {
            assertEquals(i >= 256 && i < 512, bad(out[0][i]), "output 1 of point " + i);
            assertFalse(bad(out[1][i]), "output 2 of point " + i);
        }
    }

    @Test
    void zeroElement() {
        double[][] given = {{1.0, BAD, 1.0, 3.0}, {2.0, 2.0, BAD, -1.0}};
        double[][] want = {{4.0, BAD, BAD, 5.0}, {6.0, 6.0, BAD, -3.0}};
        double[][] in = pair(600, 10.0);
        for (int a = 0; a < 2; a++) {
            System.arraycopy(given[a], 0, in[a], 0, 4);
            System.arraycopy(given[a], 0, in[a], 300, 4);
        }
        in[0][100] = BAD;
        double[][] out = assertAgree("zero element", full(2, 2, ZEL), in, true, 7);
        for (int a = 0; a < 2; a++) {
            assertArrayEquals(want[a], Arrays.copyOf(out[a], 4));
            assertArrayEquals(want[a], Arrays.copyOfRange(out[a], 300, 304));
        }
        assertTrue(bad(out[0][100]) && !bad(out[1][100]));
    }

    /** A zero row gives a positive zero, and negative zero products do not change a zero's sign. */
    @Test
    void zeroSigns() {
        double[][] in = pair(300, 10.0);
        double[][] out = assertAgree("zero row", full(2, 2, ZROW), in, true, 9);
        for (double v : out[1]) {
            assertTrue(positiveZero(v));
        }
        Arrays.fill(in[0], 0.0);
        Arrays.fill(in[1], -0.0);
        for (double[] axis : assertAgree("negative zero products", full(2, 2, SIGNS), in, true, 9)) {
            for (double v : axis) {
                assertTrue(positiveZero(v));
            }
        }
    }

    /** An infinite input times a zero element is NaN, and so bad; a NaN input is a bad one. */
    @Test
    void infinite() {
        double[][] in = pair(400, 10.0);
        in[0][5] = Double.POSITIVE_INFINITY;
        in[0][300] = Double.NEGATIVE_INFINITY;
        in[0][20] = Double.NaN;
        double[][] out = assertAgree("infinite input", full(2, 2, ZEL), in, true, 7);
        for (int i : new int[] {5, 300}) {
            assertTrue(Double.isInfinite(out[0][i]) && bad(out[1][i]), "point " + i);
        }
        assertTrue(bad(out[0][20]));
        assertFalse(bad(out[1][20]));
    }

    @Test
    void badElement() {
        double[][] in = pair(500, 10.0);
        in[0][3] = BAD;
        double[][] out = assertAgree("bad element", full(2, 2, BADEL), in, true, 7);
        for (int i = 0; i < 500; i++) {
            assertEquals(i == 3, bad(out[0][i]), "output 1 of point " + i);
            assertTrue(bad(out[1][i]), "output 2 of point " + i);
        }
    }

    /** One to six inputs and outputs, with and without bad inputs, one element being zero. */
    @Test
    void shapes() {
        int np = 530;
        for (int shape = 1; shape < 36; shape++) {
            int nin = shape / 6 + 1;
            int nout = shape % 6 + 1;
            double[] elements = new double[nin * nout];
            Arrays.setAll(elements, i -> i + 1.0);
            elements[elements.length / 2] = 0.0;
            MatrixMap mm = full(nin, nout, elements);
            double[][] in = new double[nin][];
            Arrays.setAll(in, a -> u.fill(np, -10.0, 10.0));
            String what = nin + " inputs, " + nout + " outputs";
            assertAgree(what, mm, in, true, 11);
            for (int i = 0; i < np; i += 37) {
                in[nin - 1][i] = BAD;
            }
            for (int i = 5; i < np; i += 41) {
                in[0][i] = BAD;
            }
            assertAgree(what + ", some bad", mm, in, true, 11);
        }
    }

    @Test
    void inverse() {
        int np = 700;
        MatrixMap mm = full(2, 2, ROT);
        double[][] in = pair(np, 1000.0);
        in[0][17] = BAD;
        double[][] fwd = assertAgree("rotation forward", mm, in, true, 7);
        double[][] back = assertAgree("rotation inverse", mm, fwd, false, 7);
        for (int i = 0; i < np; i++) {
            for (int a = 0; a < 2; a++) {
                if (i == 17) {
                    assertTrue(bad(back[a][i]));
                } else {
                    assertEquals(in[a][i], back[a][i], 1.0e-9, "axis " + a + " of point " + i);
                }
            }
        }
        mm.invert();
        assertSame("inverted rotation", assertAgree("inverted rotation", mm, fwd, true, 7), back, np);
    }

    @Test
    void diagonalAndUnit() {
        double[][] in = pair(300, 10.0);
        in[0][2] = BAD;
        MatrixMap diagonal = new MatrixMap(2, 2, MatrixMap.DIAGONAL, new double[] {2.0, 0.5});
        double[][] out = assertAgree("diagonal", diagonal, in, true, 7);
        assertTrue(bad(out[0][2]) && !bad(out[1][2]));
        assertEquals(2.0 * in[0][3], out[0][3]);
        MatrixMap unit = new MatrixMap(2, 2, MatrixMap.UNIT, new double[0]);
        assertSame("unit", assertAgree("unit", unit, in, true, 7), in, 300);
    }

    /** A bad diagonal element makes its output bad at every point, and leaves the other one alone. */
    @Test
    void badDiagonal() {
        double[][] in = pair(300, 10.0);
        in[0][2] = BAD;
        MatrixMap mm = new MatrixMap(2, 2, MatrixMap.DIAGONAL, new double[] {2.0, BAD});
        double[][] out = assertAgree("bad diagonal", mm, in, true, 7);
        for (int i = 0; i < 300; i++) {
            assertEquals(i == 2 ? BAD : 2.0 * in[0][i], out[0][i]);
            assertTrue(bad(out[1][i]));
        }
    }

    /**
     * Diagonal matrices that are not square. An input with no output is not used, and an output with no
     * input is zero, even where the inputs are bad.
     */
    @Test
    void diagonalShapes() {
        double[][] in = {u.fill(300, -10.0, 10.0), u.fill(300, -10.0, 10.0), u.fill(300, -10.0, 10.0)};
        in[0][2] = BAD;
        in[2][4] = BAD;
        double[] diagonal = {2.0, 0.5};
        double[][] three = assertAgree(
                "three outputs", new MatrixMap(2, 3, MatrixMap.DIAGONAL, diagonal), Arrays.copyOf(in, 2), true, 7);
        double[][] two = assertAgree("three inputs", new MatrixMap(3, 2, MatrixMap.DIAGONAL, diagonal), in, true, 7);
        for (int i = 0; i < 300; i++) {
            assertEquals(i == 2 ? BAD : 2.0 * in[0][i], three[0][i]);
            assertEquals(0.5 * in[1][i], three[1][i]);
            assertEquals(0.0, three[2][i]);
            assertEquals(three[0][i], two[0][i]);
            assertEquals(three[1][i], two[1][i]);
        }
    }

    @Test
    void threshold() {
        for (int np : new int[] {15, 16, 17}) {
            double[][] in = pair(np, 1000.0);
            in[1][14] = BAD;
            assertAgree(np + " points", full(2, 2, ROT), in, true, 5);
        }
    }
}
