package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.BlockCheck.assertAgree;
import static uk.ac.starlink.ast.BlockCheck.assertDerivatives;
import static uk.ac.starlink.ast.BlockCheck.assertSame;
import static uk.ac.starlink.ast.BlockCheck.bad;

import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testpolymapblock.c}, with the cases that Rust's {@code
 * tests/test_polymapblock.rs} adds: a PolyMap gives the same results however many points it
 * transforms at once. {@link BlockCheck} says which of C's checks have no counterpart.
 */
class PolyMapBlockTest {

    private static final double BAD = AstObject.AST__BAD;

    /** Degree 2, 10 terms, the distortion of a Roman WCS: coefficient, output, power of x, of y. */
    static final double[] POLY2_COEFF = {
        0.11034133,
        1,
        1,
        0, //
        -3.0e-8,
        1,
        2,
        0, //
        3.4168e-4,
        1,
        0,
        1, //
        -1.0e-8,
        1,
        0,
        2, //
        1.4e-7,
        1,
        1,
        1, //
        3.1436e-4,
        2,
        1,
        0, //
        7.0e-8,
        2,
        2,
        0, //
        0.10828278,
        2,
        0,
        1, //
        2.1e-7,
        2,
        0,
        2, //
        -2.0e-8,
        2,
        1,
        1
    };

    /** The first output uses both inputs, the second only the second input. */
    private static final double[] DEP = {
        0.5, 1, 0, 0, //
        1.25, 1, 1, 0, //
        1.0, 1, 0, 1, //
        2.0, 2, 0, 1, //
        -0.5, 2, 0, 2
    };

    /** Two outputs of three inputs, with powers up to four and the third input unused. */
    private static final double[] THREE = {
        1.0, 1, 1, 0, 0, //
        2.0e-3, 1, 2, 1, 0, //
        -1.0e-9, 1, 4, 0, 0, //
        3.0, 2, 0, 1, 0, //
        5.0e-4, 2, 1, 2, 0, //
        7.0e-7, 2, 0, 3, 0
    };

    private static final double[] CUBIC = {1.0, 1, 0, 0.5, 1, 1, -0.01, 1, 2, 1.0e-4, 1, 3};

    /** A linear transformation and its exact inverse. */
    private static final double[] LIN_F = {2.0, 1, 1, 0, 1.0, 1, 0, 1, 0.0, 2, 1, 0, 4.0, 2, 0, 1};

    private static final double[] LIN_I = {0.5, 1, 1, 0, -0.125, 1, 0, 1, 0.0, 2, 1, 0, 0.25, 2, 0, 1};

    /** A mild quadratic distortion of the identity. */
    static final double[] QUAD = {
        1.0, 1, 1, 0, //
        1.0e-5, 1, 2, 0, //
        2.0e-5, 1, 1, 1, //
        1.0, 2, 0, 1, //
        -1.5e-5, 2, 0, 2, //
        1.0e-5, 2, 1, 1
    };

    /** Three axes; the second output does not use the third input. */
    static final double[] CUBE = {
        1.0, 1, 1, 0, 0, //
        2.0e-3, 1, 2, 1, 0, //
        1.0e-3, 1, 1, 1, 1, //
        0.5, 1, 0, 0, 3, //
        1.0, 2, 0, 1, 0, //
        5.0e-4, 2, 1, 2, 0, //
        1.0, 3, 0, 0, 1, //
        7.0e-4, 3, 4, 0, 2
    };

    private final BlockCheck u = new BlockCheck();

    static PolyMap polyMap(int nin, int nout, double[] table) {
        return new PolyMap(nin, nout, table.length / (nin + 2), table, 0, null);
    }

    private double[][] pair(int n, double half) {
        return new double[][] {u.fill(n, -half, half), u.fill(n, -half, half)};
    }

    @Test
    void poly2() {
        int np = 1030;
        PolyMap pm = polyMap(2, 2, POLY2_COEFF);
        double[][] in = pair(np, 2048.0);
        assertAgree("poly2", pm, in, true, 13);
        for (int i = 0; i < np; i++) {
            if (i % 7 == 0) {
                in[0][i] = BAD;
            }
            if (i % 11 == 0) {
                in[1][i] = BAD;
            }
        }
        in[0][255] = BAD;
        in[1][256] = BAD;
        in[0][511] = BAD;
        in[0][np - 1] = BAD;
        double[][] out = assertAgree("poly2 with bad inputs", pm, in, true, 13);
        for (int i = 0; i < np; i++) {
            boolean anyBad = bad(in[0][i]) || bad(in[1][i]);
            assertEquals(anyBad, bad(out[0][i]), "output 1 of point " + i);
            assertEquals(anyBad, bad(out[1][i]), "output 2 of point " + i);
        }
    }

    /** The first output of DEP follows both inputs and the second only the second. */
    private static void assertDependence(double[][] in, double[][] out) {
        for (int i = 0; i < in[0].length; i++) {
            assertEquals(bad(in[0][i]) || bad(in[1][i]), bad(out[0][i]), "output 1 of point " + i);
            assertEquals(bad(in[1][i]), bad(out[1][i]), "output 2 of point " + i);
        }
    }

    @Test
    void dependence() {
        double[][] in = pair(600, 10.0);
        for (int i = 0; i < 600; i += 5) {
            in[0][i] = BAD;
        }
        in[1][300] = BAD;
        assertDependence(in, assertAgree("dependence", polyMap(2, 2, DEP), in, true, 7));
    }

    /** One bad point in a block of good ones. */
    @Test
    void oneBadPoint() {
        double[][] in = pair(256, 10.0);
        in[0][99] = BAD;
        assertDependence(in, assertAgree("one bad point", polyMap(2, 2, DEP), in, true, 7));
    }

    /**
     * Blocks in which every point has a bad input: the first, the third, where it is the first input
     * of one point and the second of the next, and the partial last.
     */
    @Test
    void badBlocks() {
        double[][] in = pair(1000, 10.0);
        for (int i = 0; i < 1000; i++) {
            if (i / 256 != 1) {
                in[i / 256 == 2 && i % 2 == 1 ? 1 : 0][i] = BAD;
            }
        }
        assertDependence(in, assertAgree("bad blocks", polyMap(2, 2, DEP), in, true, 7));
    }

    /** Blocks with each number of bad points, from none to all of them. */
    @Test
    void anyNumberOfBadPoints() {
        for (int nbad = 0; nbad <= 32; nbad++) {
            double[][] in = pair(32, 10.0);
            for (int i = 0; i < nbad; i++) {
                in[i % 3 == 0 ? 1 : 0][(7 * i + 3) % 32] = BAD;
            }
            assertDependence(in, assertAgree(nbad + " bad points", polyMap(2, 2, DEP), in, true, 7));
        }
    }

    @Test
    void shapes() {
        int np = 700;
        double[][] in = {u.fill(np, -100.0, 100.0), u.fill(np, -100.0, 100.0), new double[np]};
        for (int i = 0; i < np; i++) {
            in[2][i] = i % 3 != 0 ? BAD : 1.0;
        }
        double[][] out = assertAgree("three inputs", polyMap(3, 2, THREE), in, true, 9);
        for (int i = 0; i < np; i++) {
            assertFalse(bad(out[0][i]) || bad(out[1][i]), "point " + i);
        }
        in[0][17] = BAD;
        out = assertAgree("cubic", polyMap(1, 1, CUBIC), new double[][] {in[0]}, true, 5);
        assertTrue(bad(out[0][17]));
        assertFalse(bad(out[0][18]));
    }

    /** Terms of four powers, more than are added in one pass, beside shorter ones. */
    @Test
    void fourPowersInATerm() {
        double[] table = {
            0.3, 1, 1, 2, 1, 1, //
            -1.7, 1, 0, 1, 1, 1, //
            0.9, 1, 3, 0, 0, 2, //
            2.5, 1, 0, 0, 1, 0, //
            -0.1, 1, 0, 0, 0, 0, //
            1.1, 2, 1, 1, 1, 0
        };
        double[][] in = {u.fill(300, -3, 3), u.fill(300, -3, 3), u.fill(300, -3, 3), u.fill(300, -3, 3)};
        in[3][270] = BAD;
        double[][] out = assertAgree("four powers", polyMap(4, 2, table), in, true, 7);
        assertTrue(bad(out[0][270]));
        assertFalse(bad(out[1][270]));
    }

    @Test
    void badCoefficient() {
        double[] table = DEP.clone();
        table[16] = BAD;
        double[][] out = assertAgree("bad coefficient", polyMap(2, 2, table), pair(300, 10.0), true, 11);
        for (int i = 0; i < 300; i++) {
            assertTrue(bad(out[1][i]) && !bad(out[0][i]), "point " + i);
        }
    }

    @Test
    void notFinite() {
        double[][] in = pair(300, 10.0);
        in[0][20] = Double.POSITIVE_INFINITY;
        in[1][21] = Double.NEGATIVE_INFINITY;
        in[0][22] = 1.0e300;
        in[1][22] = 1.0e300;
        in[1][23] = Double.NaN;
        double[][] out = assertAgree("not finite", polyMap(2, 2, POLY2_COEFF), in, true, 7);
        assertTrue(bad(out[0][23]) && bad(out[1][23]));
    }

    @Test
    void inverses() {
        double[][] in = pair(600, 1000.0);
        in[0][100] = BAD;
        PolyMap pm = new PolyMap(2, 2, 4, LIN_F, 4, LIN_I);
        assertAgree("inverse coefficients", pm, in, false, 13);
        pm.invert();
        double[][] out = assertAgree("inverted PolyMap", pm, in, true, 13);
        assertEquals(0.5 * in[0][0] - 0.125 * in[1][0], out[0][0], 1.0e-9);

        PolyMap quad = polyMap(2, 2, QUAD);
        assertTrue(quad.getIterInverse());
        in[1][200] = Double.NaN;
        for (double[] axis : assertAgree("iterative inverse", quad, in, false, 13)) {
            assertTrue(bad(axis[100]) && !bad(axis[101]));
            assertTrue(bad(axis[200]) && !bad(axis[201]));
        }
    }

    /** Targets of which some have no solution, and so use every iteration while others converge. */
    static double[][] manyTargets(BlockCheck u) {
        int np = 5000;
        double[][] in = {u.fill(np, -1000.0, 1000.0), u.fill(np, -1000.0, 1000.0)};
        for (int i = 0; i < np; i += 701) {
            in[0][i] = -1.0e6;
        }
        in[1][1024] = BAD;
        return in;
    }

    @Test
    void iterativeInverseOfManyPoints() {
        double[][] in = manyTargets(u);
        PolyMap pm = polyMap(2, 2, QUAD);
        for (int niter : new int[] {1, 4, 12}) {
            pm.setNiterInverse(niter);
            assertAgree("iterative inverse of many points", pm, in, false, 13);
            assertAgree("iterative inverse of many points", pm, in, false, 300);
        }
    }

    @Test
    void chebyMap() {
        double[] lbnd = {-2048.0, -2048.0};
        double[] ubnd = {2048.0, 2048.0};
        double[][] in = pair(600, 2048.0);
        in[0][8] = BAD;
        assertAgree("ChebyMap", new ChebyMap(2, 2, 10, POLY2_COEFF, 0, null, lbnd, ubnd, null, null), in, true, 13);
    }

    @Test
    void threshold() {
        for (int np : new int[] {15, 16, 17}) {
            assertAgree(np + " points", polyMap(2, 2, POLY2_COEFF), pair(np, 2048.0), true, 1);
        }
    }

    @Test
    void theDerivativesAreThoseOfTheJacobian() {
        for (int np : new int[] {5, 300}) {
            double[][] in = {u.fill(np, -9.0, 9.0), u.fill(np, -9.0, 9.0), u.fill(np, -9.0, 9.0)};
            in[0][1] = BAD;
            in[2][2] = BAD;
            in[1][3] = Double.POSITIVE_INFINITY;
            assertDerivatives(polyMap(3, 3, CUBE), in);
        }
    }

    /** The inverse after a new forward transformation is that of a new PolyMap of its coefficients. */
    @Test
    void newCoefficientsReplaceTheDerivatives() {
        double[][] in = pair(100, 100.0);
        PolyMap pm = polyMap(2, 2, QUAD);
        double[][] before = pm.transform(in, 100, false);
        double[] table = QUAD.clone();
        table[4] = 5.0e-4;
        pm.storeArrays(true, 6, table);
        double[][] after = pm.transform(in, 100, false);
        assertSame("new coefficients", after, polyMap(2, 2, table).transform(in, 100, false), 100);
        assertNotEquals(BlockCheck.hash(before), BlockCheck.hash(after));

        PolyMap copy = (PolyMap) pm.copy();
        copy.storeArrays(true, 6, QUAD);
        assertSame("a copy", copy.transform(in, 100, false), before, 100);
        assertSame("the original", pm.transform(in, 100, false), after, 100);
    }

    /** Coefficients replaced after each transformation has been used, in the map and in a copy. */
    @Test
    void newCoefficientsReplaceTheTerms() {
        double[][] in = pair(100, 1.0);
        for (boolean forward : new boolean[] {true, false}) {
            PolyMap pm = new PolyMap(2, 2, 5, DEP, 5, DEP);
            double[][] before = pm.transform(in, 100, forward);
            double[] table = DEP.clone();
            table[4] = 1.5;
            PolyMap copy = (PolyMap) pm.copy();
            pm.storeArrays(forward, 5, table);
            double[][] after = pm.transform(in, 100, forward);
            assertSame("new coefficients", after, polyMap(2, 2, table).transform(in, 100, true), 100);
            assertNotEquals(BlockCheck.hash(before), BlockCheck.hash(after));
            assertSame("the other transformation", pm.transform(in, 100, !forward), before, 100);
            assertSame("a copy", copy.transform(in, 100, forward), before, 100);
        }
    }

    /**
     * Simplifying adds up the terms with the same powers in a copy of the map; the sums, which
     * round differently, must be used although the original has been used already.
     */
    @Test
    void addedUpCoefficientsReplaceTheTerms() {
        double[] twice = {0.1, 1, 2, 0, 0.2, 1, 2, 0, 0.7, 2, 0, 1, 0.1, 2, 0, 1};
        double[][] in = pair(100, 1.0);
        for (boolean forward : new boolean[] {true, false}) {
            PolyMap used = new PolyMap(2, 2, 4, twice, 4, twice);
            double[][] before = used.transform(in, 100, forward);
            PolyMap simplified = assertInstanceOf(PolyMap.class, used.simplify());
            double[][] after = simplified.transform(in, 100, forward);
            double[][] unused = new PolyMap(2, 2, 4, twice, 4, twice).simplify().transform(in, 100, forward);
            assertSame("a map used before it was simplified", after, unused, 100);
            assertNotEquals(BlockCheck.hash(before), BlockCheck.hash(after));
        }
    }

    /** The bits of the inverse, unsolved points included. */
    @Test
    void theIterativeInverseKeepsItsBits() {
        double[][] in = manyTargets(u);
        assertEquals(8786586380279686292L, BlockCheck.hash(polyMap(2, 2, QUAD).transform(in, in[0].length, false)));
    }
}
