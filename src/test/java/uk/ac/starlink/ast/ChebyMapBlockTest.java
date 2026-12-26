package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.BlockCheck.assertAgree;
import static uk.ac.starlink.ast.BlockCheck.assertDerivatives;
import static uk.ac.starlink.ast.BlockCheck.assertSame;
import static uk.ac.starlink.ast.BlockCheck.bad;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testchebymapblock.c}, with the cases that Rust's {@code
 * tests/test_chebymapblock.rs} adds: a ChebyMap gives the same results however many points it
 * transforms at once. {@link BlockCheck} says which of C's checks have no counterpart.
 */
class ChebyMapBlockTest {

    private static final double BAD = AstObject.AST__BAD;

    /** The half-width of the box of the degree-3 ChebyMap. */
    static final double BOX = 2048.0;

    /** Degree 3, 12 terms: a slightly distorted rotation of a 4096-pixel square. */
    static final double[] CHEBY3_COEFF = {
        -1024.0, 1, 1, 0, //
        -1773.6, 1, 0, 1, //
        0.9, 1, 2, 0, //
        -0.4, 1, 1, 1, //
        0.3, 1, 0, 2, //
        0.05, 1, 3, 0, //
        -1773.6, 2, 1, 0, //
        1024.0, 2, 0, 1, //
        -0.7, 2, 2, 0, //
        0.2, 2, 1, 1, //
        0.6, 2, 0, 2, //
        -0.04, 2, 0, 3
    };

    /** The first output uses only the first input and the second only the second. */
    private static final double[] SPLIT = {1.0, 1, 1, 0, 1.0, 2, 0, 1};

    /** Two outputs of three inputs, with the third input unused. */
    private static final double[] DEP3 = {
        1.0, 1, 1, 0, 0, //
        0.5, 1, 2, 0, 0, //
        1.0, 2, 0, 1, 0, //
        0.25, 2, 0, 2, 0
    };

    private static final double[] TWO_ONE = {1.0, 1, 1, 0, 0.5, 1, 0, 1, 0.1, 1, 1, 1};

    private static final double[] ONE_ONE = {1.0, 1, 1, 0.3, 1, 3};

    private final BlockCheck u = new BlockCheck();

    private static double[] filled(int n, double value) {
        double[] a = new double[n];
        Arrays.fill(a, value);
        return a;
    }

    /** A ChebyMap over a box from {@code -half} to {@code half} on each axis. */
    static ChebyMap chebyMap(int nin, int nout, double[] table, double half) {
        int ncoeff = table.length / (nin + 2);
        return new ChebyMap(nin, nout, ncoeff, table, 0, null, filled(nin, -half), filled(nin, half), null, null);
    }

    static ChebyMap cheby3() {
        return chebyMap(2, 2, CHEBY3_COEFF, BOX);
    }

    private double[][] pair(int n, double half) {
        return new double[][] {u.fill(n, -half, half), u.fill(n, -half, half)};
    }

    @Test
    void degree3() {
        int np = 600;
        double[][] in = pair(np, BOX);
        assertAgree("cheby3", cheby3(), in, true, 13);
        in[0][0] = BAD;
        in[0][12] = BAD;
        in[0][13] = BAD;
        in[1][255] = BAD;
        in[1][256] = BAD;
        in[0][np - 1] = BAD;
        double[][] out = assertAgree("cheby3 with bad inputs", cheby3(), in, true, 13);
        for (int i = 0; i < np; i++) {
            boolean anyBad = bad(in[0][i]) || bad(in[1][i]);
            assertEquals(anyBad, bad(out[0][i]), "output 1 of point " + i);
            assertEquals(anyBad, bad(out[1][i]), "output 2 of point " + i);
        }
    }

    @Test
    void outsideTheBox() {
        double[][] in = pair(600, BOX);
        in[0][0] = -3000.0;
        in[1][12] = 2049.0;
        in[0][256] = 5000.0;
        in[1][256] = -5000.0;
        in[0][511] = -BOX;
        in[1][511] = BOX;
        in[0][300] = Double.NaN;
        in[0][301] = Double.POSITIVE_INFINITY;
        for (double[] axis : assertAgree("outside the box", cheby3(), in, true, 13)) {
            assertTrue(bad(axis[0]) && bad(axis[12]) && bad(axis[256]) && bad(axis[300]) && bad(axis[301]));
            assertFalse(bad(axis[511]) || bad(axis[1]));
        }

        in = pair(600, BOX);
        in[0][5] = 9999.0;
        double[][] out = assertAgree("one input outside the box", chebyMap(2, 2, SPLIT, BOX), in, true, 13);
        assertTrue(bad(out[0][5]));
        assertFalse(bad(out[1][5]));
    }

    /** The ends of boxes whose normalised values rounding moves outside [-1, 1]. */
    @Test
    void roundedEdges() {
        double[][] boxes = {{0.1, 0.7}, {1.0e6, 1.0e6 + 0.3}, {-3.3, 1000.1}};
        for (double[] box : boxes) {
            ChebyMap cm =
                    new ChebyMap(1, 1, 2, ONE_ONE, 0, null, new double[] {box[0]}, new double[] {box[1]}, null, null);
            double[] x = IntStream.range(0, 32).mapToDouble(i -> box[i % 2]).toArray();
            for (double v : assertAgree("rounded edges", cm, new double[][] {x}, true, 13)[0]) {
                assertFalse(bad(v), Arrays.toString(box));
            }
        }
    }

    /**
     * Blocks in which every point is outside the box or has a bad input: the first, where the first
     * input is outside the box, and the partial last, where the first input of one point is bad and
     * the second input of the next is outside the box.
     */
    @Test
    void flaggedBlocks() {
        double[][] in = pair(600, BOX);
        Arrays.fill(in[0], 0, 256, 2.0 * BOX);
        for (int i = 512; i < 600; i++) {
            if (i % 2 == 1) {
                in[1][i] = -2.0 * BOX;
            } else {
                in[0][i] = BAD;
            }
        }
        double[][] out = assertAgree("flagged blocks", chebyMap(2, 2, SPLIT, BOX), in, true, 13);
        for (int i = 0; i < 600; i++) {
            assertEquals(i < 256 || (i >= 512 && i % 2 == 0), bad(out[0][i]), "output 1 of point " + i);
            assertEquals(i >= 512 && i % 2 == 1, bad(out[1][i]), "output 2 of point " + i);
        }
    }

    @Test
    void unusedInput() {
        double[][] in = {u.fill(300, -8.0, 8.0), u.fill(300, -8.0, 8.0), u.fill(300, -8.0, 8.0)};
        for (int i = 0; i < 300; i += 3) {
            in[2][i] = BAD;
        }
        in[2][7] = 100.0;
        in[2][100] = Double.NaN;
        for (double[] axis : assertAgree("unused input", chebyMap(3, 2, DEP3, 8.0), in, true, 13)) {
            for (double v : axis) {
                assertFalse(bad(v));
            }
        }
    }

    @Test
    void shapes() {
        double[][] in = pair(300, 8.0);
        in[0][20] = BAD;
        in[1][40] = 9.0;
        double[] out = assertAgree("two inputs, one output", chebyMap(2, 1, TWO_ONE, 8.0), in, true, 13)[0];
        assertTrue(bad(out[20]) && bad(out[40]) && !bad(out[41]));

        double[] x = u.fill(300, -4.0, 4.0);
        x[17] = BAD;
        x[40] = 5.0;
        out = assertAgree("one input, one output", chebyMap(1, 1, ONE_ONE, 4.0), new double[][] {x}, true, 13)[0];
        assertTrue(bad(out[17]) && bad(out[40]) && !bad(out[18]));
    }

    /** A ChebyMap read from a dump without its scales and offsets is an ordinary polynomial. */
    static ChebyMap legacyMap() {
        String dump = ChannelText.dump(cheby3());
        String kept = Arrays.stream(dump.split("\n"))
                .filter(line -> !line.toUpperCase(Locale.ROOT).contains("FSCL")
                        && !line.toUpperCase(Locale.ROOT).contains("FOFF"))
                .collect(Collectors.joining("\n"));
        assertTrue(kept.length() < dump.length() - 10, "no scale was removed");
        return (ChebyMap) ChannelText.read(kept);
    }

    /** It gives the values of the PolyMap with the same coefficients. */
    @Test
    void legacy() {
        double[][] in = pair(600, 1.0);
        in[0][30] = BAD;
        double[][] out = assertAgree("legacy", legacyMap(), in, true, 13);
        assertTrue(bad(out[0][30]) && !bad(out[0][31]));
        assertSame(
                "legacy and PolyMap",
                out,
                PolyMapBlockTest.polyMap(2, 2, CHEBY3_COEFF).transform(in, 600, true),
                600);
    }

    @Test
    void inverseCoefficients() {
        ChebyMap cm = new ChebyMap(
                2,
                2,
                12,
                CHEBY3_COEFF,
                12,
                CHEBY3_COEFF,
                filled(2, -BOX),
                filled(2, BOX),
                filled(2, -1024.0),
                filled(2, 1024.0));
        double[][] in = pair(600, 1024.0);
        in[0][100] = BAD;
        in[1][200] = 1500.0;
        double[][] out = assertAgree("inverse coefficients", cm, in, false, 13);
        assertTrue(bad(out[0][100]) && bad(out[0][200]) && !bad(out[0][201]));
        cm.invert();
        assertSame("inverted ChebyMap", out, assertAgree("inverted ChebyMap", cm, in, true, 13), 600);
    }

    @Test
    void iterativeInverse() {
        ChebyMap cm = cheby3();
        assertTrue(cm.getIterInverse());
        double[][] in = pair(5000, BOX);
        double[][] fwd = cm.transform(in, 5000, true);
        double[][] out = assertAgree("iterative inverse", cm, fwd, false, 13);
        assertAgree("iterative inverse", cm, fwd, false, 300);
        assertArrayEquals(in[0], out[0], 1.0e-2);
        assertArrayEquals(in[1], out[1], 1.0e-2);
    }

    /** Targets of cheby3 of which some have no solution and one each is bad and infinite. */
    static double[][] unsolvedTargets(BlockCheck u) {
        double[][] fwd =
                cheby3().transform(new double[][] {u.fill(3000, -BOX, BOX), u.fill(3000, -BOX, BOX)}, 3000, true);
        for (int i = 0; i < 3000; i += 97) {
            fwd[0][i] = 1.0e5;
        }
        fwd[1][1024] = BAD;
        fwd[1][1025] = Double.POSITIVE_INFINITY;
        return fwd;
    }

    @Test
    void iterativeInverseWithUnsolvedPoints() {
        double[] out = assertAgree("unsolved points", cheby3(), unsolvedTargets(u), false, 13)[0];
        assertTrue(bad(out[97]) && bad(out[1024]) && bad(out[1025]));
        assertFalse(bad(out[98]));

        // T2 alone, whose slope is zero at the centre of the box, where the iteration starts.
        ChebyMap even = chebyMap(1, 1, new double[] {1.0, 1, 2}, 4.0);
        out = assertAgree("singular start", even, new double[][] {u.fill(3000, -1.2, 1.0)}, false, 13)[0];
        long nbad = Arrays.stream(out).filter(BlockCheck::bad).count();
        assertTrue(nbad > 0 && nbad < 3000, nbad + " bad");
    }

    @Test
    void threshold() {
        for (int np : new int[] {15, 16, 17}) {
            assertAgree(np + " points", cheby3(), pair(np, BOX), true, 1);
        }
    }

    /** The powers of a block are those of each point, and the points that cannot use them flagged. */
    private static void assertBlockPowers(PolyMap map, double[][] in, int[] maxPows, boolean[] redoWanted) {
        int len = redoWanted.length;
        int start = 3;
        double[][] shifted = new double[in.length][start + len];
        double[][][] rows = new double[in.length][][];
        double[][] work = new double[in.length][];
        for (int a = 0; a < in.length; a++) {
            System.arraycopy(in[a], 0, shifted[a], start, len);
            rows[a] = new double[maxPows[a] + 1][len];
            work[a] = new double[Math.max(1, maxPows[a]) + 1];
        }
        boolean[] redo = new boolean[len];
        int nredo = map.polyPowersBlock(rows, maxPows, shifted, start, len, true, redo);
        assertArrayEquals(redoWanted, redo);
        int nwanted = 0;
        for (int i = 0; i < len; i++) {
            if (redoWanted[i]) {
                nwanted++;
                continue;
            }
            double[] point = new double[in.length];
            for (int a = 0; a < in.length; a++) {
                point[a] = in[a][i];
            }
            assertTrue(map.polyPowers(work, maxPows, point, true));
            for (int a = 0; a < in.length; a++) {
                for (int p = 1; p <= maxPows[a]; p++) {
                    assertEquals(work[a][p], rows[a][p][i], "point " + i + " axis " + a + " power " + p);
                }
            }
        }
        assertEquals(nwanted, nredo);
    }

    @Test
    void aChebyMapFormsItsPowersForABlock() {
        double[][] in = pair(20, BOX);
        boolean[] redo = new boolean[20];
        in[0][2] = BAD;
        in[1][5] = 3000.0;
        in[0][6] = Double.NaN;
        in[0][7] = BAD;
        in[1][7] = BAD;
        for (int i : new int[] {2, 5, 6, 7}) {
            redo[i] = true;
        }
        in[0][9] = BOX;
        in[1][9] = -BOX;
        assertBlockPowers(cheby3(), in, new int[] {3, 4}, redo);

        // An input with no power above zero flags nothing.
        redo = new boolean[20];
        redo[5] = true;
        redo[7] = true;
        assertBlockPowers(cheby3(), in, new int[] {0, 1}, redo);

        // Ordinary powers, of which only those of a bad input cannot be used.
        redo[2] = true;
        redo[5] = false;
        for (PolyMap map : new PolyMap[] {legacyMap(), PolyMapBlockTest.polyMap(2, 2, CHEBY3_COEFF)}) {
            assertBlockPowers(map, in, new int[] {3, 4}, redo);
        }
    }

    @Test
    void theDerivativesAreThoseOfTheJacobian() {
        for (int np : new int[] {5, 300}) {
            double[][] in = {u.fill(np, -9.0, 9.0), u.fill(np, -9.0, 9.0), u.fill(np, -9.0, 9.0)};
            in[0][1] = BAD;
            in[2][2] = 10.0;
            in[1][3] = Double.POSITIVE_INFINITY;
            assertDerivatives(chebyMap(3, 3, PolyMapBlockTest.CUBE, 9.0), in);
        }
    }

    /** The inverse of a refitted ChebyMap is that of a new one, whatever was inverted before. */
    @Test
    void newCoefficientsReplaceTheDerivatives() {
        double[][] in = pair(100, 1000.0);
        ChebyMap cm = cheby3();
        double[][] before = cm.transform(in, 100, false);
        double[] table = CHEBY3_COEFF.clone();
        table[0] = -1100.0;
        cm.storeArrays(true, 12, table);
        double[][] after = cm.transform(in, 100, false);
        assertSame("new coefficients", after, chebyMap(2, 2, table, BOX).transform(in, 100, false), 100);
        assertNotEquals(BlockCheck.hash(before), BlockCheck.hash(after));
    }

    /** The bits of the inverse, unsolved points and singular starts included. */
    @Test
    void theIterativeInverseKeepsItsBits() {
        assertEquals(8014166529055460507L, BlockCheck.hash(cheby3().transform(unsolvedTargets(u), 3000, false)));
        ChebyMap even = chebyMap(1, 1, new double[] {1.0, 1, 2}, 4.0);
        assertEquals(
                1350269616174895056L,
                BlockCheck.hash(even.transform(new double[][] {u.fill(3000, -1.2, 1.0)}, 3000, false)));
    }
}
