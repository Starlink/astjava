package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.BlockCheck.assertAgree;
import static uk.ac.starlink.ast.BlockCheck.assertInPlace;
import static uk.ac.starlink.ast.BlockCheck.assertInverseAfterUse;
import static uk.ac.starlink.ast.BlockCheck.assertJacobian;
import static uk.ac.starlink.ast.BlockCheck.assertSame;
import static uk.ac.starlink.ast.BlockCheck.bad;

import java.util.Arrays;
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
        assertAgree("poly2", pm, in, true, 7);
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
        double[][] out = assertAgree("poly2 with bad inputs", pm, in, true, 7);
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
        double[][] good = polyMap(2, 2, DEP).transform(in, 600, true);
        for (int i = 0; i < 600; i += 5) {
            in[0][i] = BAD;
        }
        in[1][300] = BAD;
        double[][] out = assertAgree("dependence", polyMap(2, 2, DEP), in, true, 7);
        assertDependence(in, out);
        good[1][300] = BAD;
        assertSame("the second output", new double[][] {good[1]}, new double[][] {out[1]}, 600);
    }

    /**
     * Terms in which the last, the first or every input has a zero power, with coefficients that are not
     * exact, so that a zero power that was multiplied by rather than left out would change the rounding
     * of the sum.
     */
    @Test
    void zeroPowers() {
        double[] table = {
            1.0 / 3.0, 1, 1, 0, //
            1.0 / 7.0, 1, 0, 1, //
            0.1, 1, 2, 0, //
            0.3, 1, 0, 0, //
            0.3, 2, 0, 0, //
            0.1, 2, 0, 1, //
            1.0 / 7.0, 2, 1, 0, //
            1.0 / 3.0, 2, 1, 1
        };
        assertAgree("zero powers", polyMap(2, 2, table), pair(600, 10.0), true, 7);
    }

    /** Five inputs, and terms with one to five factors. */
    @Test
    void manyInputs() {
        double[] table = {
            1.0 / 3.0, 1, 1, 0, 0, 0, 0, //
            1.0 / 7.0, 1, 0, 1, 0, 2, 0, //
            0.1, 1, 1, 0, 1, 0, 1, //
            0.3, 1, 1, 2, 0, 1, 1, //
            0.7, 1, 1, 1, 1, 1, 0, //
            1.1, 1, 2, 1, 3, 1, 1, //
            0.9, 1, 0, 0, 0, 0, 0
        };
        double[][] in = new double[5][];
        for (int i = 0; i < 5; i++) {
            in[i] = u.fill(600, -2.0, 2.0);
        }
        in[4][50] = BAD;
        double[] out = assertAgree("five inputs", polyMap(5, 1, table), in, true, 7)[0];
        assertTrue(bad(out[50]) && !bad(out[51]));
    }

    /**
     * Many bad inputs, with and without a bad coefficient. (C's {@code test_quiet} checks that these raise
     * no floating-point exception.)
     */
    @Test
    void badInputsAndCoefficient() {
        double[][] in = pair(600, 10.0);
        for (int i = 0; i < 600; i += 3) {
            in[0][i] = BAD;
        }
        for (int i = 0; i < 600; i += 5) {
            in[1][i] = BAD;
        }
        double[] table = DEP.clone();
        table[16] = BAD;
        double[][] quad = assertAgree("bad inputs", polyMap(2, 2, POLY2_COEFF), in, true, 1);
        double[][] dep = assertAgree("bad inputs and coefficient", polyMap(2, 2, table), in, true, 1);
        for (int i = 0; i < 600; i++) {
            boolean anyBad = i % 3 == 0 || i % 5 == 0;
            assertEquals(anyBad, bad(quad[0][i]));
            assertEquals(anyBad, bad(quad[1][i]));
            assertEquals(anyBad, bad(dep[0][i]));
            assertTrue(bad(dep[1][i]));
        }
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
        double[][] out = assertAgree("three inputs", polyMap(3, 2, THREE), in, true, 7);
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
        double[][] out = assertAgree("bad coefficient", polyMap(2, 2, table), pair(300, 10.0), true, 7);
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
        assertAgree("inverse coefficients", pm, in, false, 7);
        pm.invert();
        double[][] out = assertAgree("inverted PolyMap", pm, in, true, 7);
        assertEquals(0.5 * in[0][0] - 0.125 * in[1][0], out[0][0], 1.0e-9);

        PolyMap quad = polyMap(2, 2, QUAD);
        assertTrue(quad.getIterInverse());
        in[1][200] = Double.NaN;
        for (double[] axis : assertAgree("iterative inverse", quad, in, false, 7)) {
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
            assertAgree("iterative inverse of many points", pm, in, false, 7);
            assertAgree("iterative inverse of many points", pm, in, false, 300);
        }
    }

    @Test
    void chebyMap() {
        double[] lbnd = {-2048.0, -2048.0};
        double[] ubnd = {2048.0, 2048.0};
        double[][] in = pair(600, 2048.0);
        in[0][8] = BAD;
        assertAgree("ChebyMap", new ChebyMap(2, 2, 10, POLY2_COEFF, 0, null, lbnd, ubnd, null, null), in, true, 7);
    }

    @Test
    void threshold() {
        for (int np : new int[] {7, 8, 9}) {
            assertAgree(np + " points", polyMap(2, 2, POLY2_COEFF), pair(np, 2048.0), true, 1);
        }
    }

    /**
     * The iterative inverse returns to the original position with one, two and three axes. With the
     * smallest outputs the determinant of the equations is too small to be formed directly.
     */
    @Test
    void roundTrip() {
        int np = 600;
        double[][] x = {u.fill(np, -100.0, 100.0), u.fill(np, -100.0, 100.0), u.fill(np, -100.0, 100.0)};
        for (int nax = 1; nax <= 3; nax++) {
            for (double unit : new double[] {1.0, 1.0E-120, 1.0E-250}) {
                PolyMap pm = distortion(nax, unit);
                pm.setNiterInverse(20);
                pm.setTolInverse(1.0E-10);
                double[][] in = Arrays.copyOf(x, nax);
                double[][] out = assertAgree("round trip", pm, pm.transform(in, np, true), false, 7);
                for (int i = 0; i < nax; i++) {
                    for (int k = 0; k < np; k++) {
                        assertEquals(in[i][k], out[i][k], 1.0E-9, nax + " axes, unit " + unit);
                    }
                }
            }
        }
    }

    /**
     * Each output is a multiple of its own input, plus a little of the next input (or of its own, with one
     * axis) and of its own square.
     */
    private static PolyMap distortion(int nax, double unit) {
        int size = nax + 2;
        double[] table = new double[3 * nax * size];
        for (int i = 0; i < nax; i++) {
            int row = 3 * i * size;
            table[row] = 1.5 * unit;
            table[row + 1] = i + 1;
            table[row + 2 + i] = 1;
            table[row + size] = 0.25 * unit;
            table[row + size + 1] = i + 1;
            table[row + size + 2 + (i + 1) % nax] = 1;
            table[row + 2 * size] = 1.0E-4 * unit;
            table[row + 2 * size + 1] = i + 1;
            table[row + 2 * size + 2 + i] = 2;
        }
        return polyMap(nax, nax, table);
    }

    /**
     * Targets that are bad, NaN or infinite, or that have no solution, in blocks with targets that have
     * one, for each number of axes that has equations of its own, and for more.
     */
    @Test
    void anyTargetsInABlock() {
        double[] odd = {
            BAD,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            1.0E300,
            -1.0E300,
            -1.0E6,
            Double.MAX_VALUE,
            0.0
        };
        int np = 600;
        for (int nax = 1; nax <= 4; nax++) {
            double[][] in = new double[nax][];
            for (int i = 0; i < nax; i++) {
                in[i] = u.fill(np, -500.0, 500.0);
                for (int k = 0; k < odd.length; k++) {
                    in[i][(37 * k + 11 * i) % 256] = odd[k];
                    in[i][256 + 13 * k + i] = odd[k];
                }
            }
            PolyMap pm = distortion(nax, 1.0);
            for (int niter : new int[] {0, 1, 4, 30}) {
                pm.setNiterInverse(niter);
                double[][] out = assertAgree(nax + " axes, " + niter + " iterations", pm, in, false, 1);
                assertTrue(bad(out[0][0]) && !bad(out[0][599]));
            }
        }
    }

    /** Points at which the Jacobian is singular, among others. */
    @Test
    void singularPoints() {
        // The first guess, which leaves out the squares, is where the slope is zero for every tenth target.
        PolyMap one = polyMap(1, 1, new double[] {1.0, 1, 1, 0.5, 1, 2});
        double[] y = u.fill(600, 0.0, 10.0);
        for (int i = 0; i < 600; i += 10) {
            y[i] = -1.0;
        }
        double[] x = assertAgree("one axis", one, new double[][] {y}, false, 1)[0];
        PolyMap two = polyMap(2, 2, new double[] {1.0, 1, 1, 0, 0.5, 1, 2, 0, 1.0, 2, 0, 1, 0.1, 2, 1, 1});
        double[][] xy = assertAgree("two axes", two, new double[][] {y, u.fill(600, 0.0, 1.0)}, false, 1);
        for (int i = 0; i < 600; i++) {
            assertEquals(i % 10 == 0, bad(x[i]), "point " + i);
            assertEquals(i % 10 == 0, bad(xy[0][i]) && bad(xy[1][i]), "point " + i);
        }
    }

    @Test
    void inverseAfterUse() {
        assertInverseAfterUse(polyMap(2, 2, QUAD), pair(600, 500.0));
    }

    /** Points that are bad, or have no solution, do not affect the others. */
    @Test
    void inverseFailures() {
        double[][] in = new double[2][600];
        Arrays.fill(in[0], BAD);
        Arrays.fill(in[1], BAD);
        for (double[] axis : assertAgree("all bad", polyMap(2, 2, QUAD), in, false, 1)) {
            for (double v : axis) {
                assertTrue(bad(v));
            }
        }
        in = pair(600, 500.0);
        for (int i = 0; i < 600; i += 10) {
            in[0][i] = -1.0E6;
        }
        // A PolyMap returns the last position where the iteration does not converge, so nothing says that
        // those points have failed, but the others are good.
        double[][] out = assertAgree("no solution", polyMap(2, 2, QUAD), in, false, 1);
        for (int i = 0; i < 600; i++) {
            assertTrue(i % 10 == 0 || !(bad(out[0][i]) || bad(out[1][i])), "point " + i);
        }
    }

    /**
     * The points either side of the edges of a batch of 12000, C's, and of a block. Those that share one
     * with a point that is bad or has no solution must get the results that they get in small calls.
     */
    @Test
    void inverseBatches() {
        for (boolean cheby : new boolean[] {false, true}) {
            double hi = cheby ? 0.9 : 500.0;
            Mapping map = cheby ? ChebyMapBlockTest.chebyMap(2, 2, QUAD, 600.0) : polyMap(2, 2, QUAD);
            assertTrue(((PolyMap) map).getIterInverse());
            double[][] all = pair(24100, hi);
            for (int edge : new int[] {0, 12000}) {
                all[0][edge + 254] = BAD;
                all[1][edge + 257] = -1.0E6;
            }
            all[0][11998] = BAD;
            all[1][12001] = -1.0E6;
            all[1][23999] = BAD;
            all[0][24009] = 1.0E6;
            for (int np : new int[] {255, 256, 257, 512, 11999, 12000, 12001, 24000, 24011}) {
                double[][] in = {Arrays.copyOf(all[0], np), Arrays.copyOf(all[1], np)};
                double[][] out = assertAgree("batches", map, in, false, 7);
                for (int i = 0; i < np; i++) {
                    if (Math.abs(in[0][i]) != 1.0E6 && Math.abs(in[1][i]) != 1.0E6) {
                        boolean want = bad(in[0][i]) || bad(in[1][i]);
                        assertEquals(want, bad(out[0][i]) || bad(out[1][i]), "point " + i);
                    }
                }
            }
        }
    }

    /**
     * A PolyMap or ChebyMap read from a dump may have a forward transformation with no terms, which is zero
     * everywhere. No point has an inverse, other than one that the initial guess already solves.
     */
    @Test
    void noTerms() {
        String[] dumps = {
            " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 1\n NCF1 = 0\n IterInv = 1\n End PolyMap\n",
            " Begin ChebyMap\n Nin = 1\n IsA Mapping\n MPF1 = 1\n NCF1 = 0\n IterInv = 1\n IsA PolyMap\n"
                    + " FSCL1 = 1\n FOFF1 = 0\n End ChebyMap\n"
        };
        for (String dump : dumps) {
            Mapping map = (Mapping) ChannelText.read(dump);
            for (int np : new int[] {2, 300}) {
                double[] x = u.fill(np, 0.25, 0.5);
                assertArrayEquals(new double[np], map.tran1(np, x, true));
                for (double v : map.tran1(np, x, false)) {
                    assertTrue(bad(v));
                }
            }
        }
    }

    @Test
    void inPlace() {
        double[][] in = pair(600, 2048.0);
        in[1][300] = BAD;
        assertInPlace("in place", polyMap(2, 2, POLY2_COEFF), in, true);
        assertInPlace("one output of each input", polyMap(2, 2, DEP), in, true);
    }

    @Test
    void inverseInPlace() {
        double[] table = {1.0, 1, 1, 0, 0.001, 1, 2, 0, 1.0, 2, 0, 1, 0.001, 2, 1, 1};
        for (PolyMap map : new PolyMap[] {polyMap(2, 2, table), ChebyMapBlockTest.chebyMap(2, 2, table, 10.0)}) {
            assertTrue(map.getIterInverse());
            for (int np : new int[] {5, 600, 24100}) {
                double[][] in = {u.fill(np, -0.9, 0.9), u.fill(np, -0.8, 0.8)};
                in[1][3] = BAD;
                assertInPlace(map.getClass() + " of " + np + " points", map, in, false);
            }
        }
    }

    @Test
    void jacobian() {
        for (int np : new int[] {5, 300}) {
            double[][] in = {u.fill(np, -9.0, 9.0), u.fill(np, -9.0, 9.0), u.fill(np, -9.0, 9.0)};
            in[0][1] = BAD;
            in[2][2] = BAD;
            in[1][3] = Double.POSITIVE_INFINITY;
            assertJacobian(polyMap(3, 3, CUBE), in);
        }
    }

    /** The derivatives of CUBE, worked out by hand, at a point. */
    @Test
    void derivatives() {
        double x = 1.5;
        double y = -2.5;
        double z = 3.0;
        double[] want = {
            1.0 + 4.0E-3 * x * y + 1.0E-3 * y * z,
            2.0E-3 * x * x + 1.0E-3 * x * z,
            1.0E-3 * x * y + 1.5 * z * z,
            5.0E-4 * y * y,
            1.0 + 1.0E-3 * x * y,
            0.0,
            2.8E-3 * x * x * x * z * z,
            0.0,
            1.0 + 1.4E-3 * x * x * x * x * z
        };
        double[][] got = BlockCheck.jacobian(polyMap(3, 3, CUBE), new double[][] {{x}, {y}, {z}});
        for (int i = 0; i < 9; i++) {
            assertEquals(want[i], got[3 + i][0], 1.0E-14, "derivative " + i);
        }
        // The derivative of a term with a bad coefficient is bad, and zero where the term does not vary.
        got = BlockCheck.jacobian(polyMap(2, 2, new double[] {BAD, 1, 1, 0, 2.0, 2, 0, 1}), new double[][] {{x}, {y}});
        double[] bits = {BAD, 2.0 * y, BAD, 0.0, 0.0, 2.0};
        for (int i = 0; i < 6; i++) {
            assertEquals(bits[i], got[i][0], "polynomial " + i);
        }
    }

    /** More axes than C can invert, since its Jacobian is a PolyMap, which has at most 65536 outputs. */
    @Test
    void inverseOfManyAxes() {
        int n = 256;
        double[] table = new double[n * (n + 2)];
        double[][] in = new double[n][20];
        for (int i = 0; i < n; i++) {
            table[i * (n + 2)] = 2.0;
            table[i * (n + 2) + 1] = i + 1;
            table[i * (n + 2) + 2 + i] = 1;
            Arrays.fill(in[i], i);
        }
        double[][] out = polyMap(n, n, table).transform(in, 20, false);
        for (int i = 0; i < n; i++) {
            assertEquals(0.5 * i, out[i][19]);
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
