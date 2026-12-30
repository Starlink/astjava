package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.BlockCheck.assertAgree;
import static uk.ac.starlink.ast.BlockCheck.assertSame;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of C {@code ast_tester/testsphmapblock.c}, with the cases of Rust's {@code
 * tests/test_sphmapblock.rs}: a SphMap gives the C library's results, and the same results however many
 * points it transforms at once.
 *
 * <p>An output that is not a number is bad, where C's {@code astTranP} gives NaN. {@code test_quiet} has
 * no counterpart, since Java can read no floating-point exception flags. {@link BlockCheck} transforms
 * the points under the NaN protocol too.
 */
class SphMapBlockTest {

    private static final double BAD = AstObject.AST__BAD;
    private static final double INF = Double.POSITIVE_INFINITY;
    private static final double PIBY2 = Math.PI / 2;
    private static final int NP = 1100;

    /** Directions as longitudes and latitudes. */
    private static double[][] directions() {
        double[][] sph = new double[2][NP];
        for (int i = 0; i < NP; i++) {
            sph[0][i] = -3.1 + 6.2 * (i + 0.5) / NP;
            sph[1][i] = -1.55 + 3.1 * ((37 * i) % NP + 0.5) / NP;
        }
        return sph;
    }

    /** Vectors of several lengths in those directions. */
    private static double[][] vectors() {
        double[][] sph = directions();
        double[][] cart = new double[3][NP];
        double[] lengths = {1.0, 1000.0, 0.02};
        for (int i = 0; i < NP; i++) {
            double r = lengths[i % 3];
            cart[0][i] = r * Math.cos(sph[0][i]) * Math.cos(sph[1][i]);
            cart[1][i] = r * Math.sin(sph[0][i]) * Math.cos(sph[1][i]);
            cart[2][i] = r * Math.sin(sph[1][i]);
        }
        return cart;
    }

    private static void assertBits(double want, double got, String what) {
        assertEquals(Double.doubleToLongBits(want), Double.doubleToLongBits(got), what + ": " + got + ", not " + want);
    }

    /** {@code got} is within {@code nulp} ULP of a power of two of {@code want}. */
    private static void assertNear(double want, double got, double nulp, String what) {
        assertEquals(want, got, nulp * Math.ulp(1.0) * Math.abs(want), what);
    }

    /** The values of {@code n} numbers in each record of one kind, as one array for each number. */
    private static double[][] columns(String kind, int n) {
        String[] lines = Arrays.stream(Fixtures.read("vmath/sphmap.txt").split("\n", -1))
                .filter(s -> s.startsWith(kind + " "))
                .toArray(String[]::new);
        assertEquals(300, lines.length);
        double[][] v = new double[n][lines.length];
        for (int i = 0; i < lines.length; i++) {
            String[] w = lines[i].split(" ", -1);
            assertEquals(n + 1, w.length, lines[i]);
            for (int j = 0; j < n; j++) {
                v[j][i] = Double.longBitsToDouble(Long.parseUnsignedLong(w[j + 1], 16));
            }
        }
        return v;
    }

    /** C's results, bit for bit: those of arithmetic without fused multiply-adds. */
    @Test
    void resultsAreThoseOfTheCLibrary() {
        SphMap map = new SphMap();
        double[][] f = columns("F", 7);
        assertSame("forward", Arrays.copyOfRange(f, 3, 5), map.transform(Arrays.copyOfRange(f, 0, 3), 300, true), 300);
        double[][] i = columns("I", 8);
        assertSame("inverse", Arrays.copyOfRange(i, 2, 5), map.transform(Arrays.copyOfRange(i, 0, 2), 300, false), 300);
    }

    /** The points with special ones at the edges of the blocks that C uses. */
    private static double[][] withSpecial(boolean forward) {
        double[][] in = forward ? vectors() : directions();
        if (forward) {
            in[0][0] = BAD;
            in[0][255] = 0.0;
            in[1][255] = 0.0;
            in[2][255] = -1.0;
            in[2][256] = 0.0;
            in[1][1099] = BAD;
        } else {
            in[0][0] = BAD;
            in[1][255] = 0.0;
            in[0][256] = -0.0;
            in[1][1099] = BAD;
        }
        return in;
    }

    @Test
    void anyNumberOfPoints() {
        SphMap map = new SphMap();
        for (int chunk : new int[] {1, 7, 31, 32, 33, 100, 256}) {
            assertAgree("forward", map, withSpecial(true), true, chunk);
            assertAgree("inverse", map, withSpecial(false), false, chunk);
        }
    }

    /** Points that are bad, NaN, infinite, zero, at a pole or of extreme size, in every place of a block. */
    @Test
    void oddPointsAmongOthers() {
        SphMap map = new SphMap();
        map.setPolarLong(0.7);
        double[] odd = {
            BAD, Double.NaN, INF, -INF, 0.0, -0.0, Double.MIN_VALUE, 1.0e-300, 1.0e-100, 1.0e100, 1.0e160, 1.0e300
        };
        for (boolean forward : new boolean[] {true, false}) {
            double[][] in = forward ? vectors() : directions();
            for (int i = 0; i < NP; i += 3) {
                in[(i / 3) % in.length][i] = odd[(i / 7) % odd.length];
                if (i % 5 == 0) {
                    in[(i / 3 + 1) % in.length][i] = odd[(i / 11) % odd.length];
                }
            }
            assertAgree("odd points", map, in, forward, 1);
            assertAgree("odd points", map, in, forward, 40);
        }
    }

    /**
     * Points whose results do not depend on the accuracy of the arithmetic. A NaN that C gives is bad,
     * and a longitude that is NaN makes every output bad.
     */
    @Test
    void specialPoints() {
        double nan = Double.NaN;
        double[][] fwd = {
            {BAD, 1.0, 1.0, BAD, BAD},
            {1.0, BAD, 1.0, BAD, BAD},
            {1.0, 1.0, BAD, BAD, BAD},
            {0.0, 0.0, 1.0, 0.25, PIBY2},
            {0.0, 0.0, -2.0, 0.25, -PIBY2},
            {1.0e-14, -1.0e-14, 1.0, 0.25, PIBY2},
            {0.0, 0.0, 0.0, 0.0, 0.0},
            {-0.0, -0.0, -0.0, 0.0, 0.0},
            {1.0, 0.0, 0.0, 0.0, 0.0},
            {1.0, -0.0, -0.0, -0.0, 0.0},
            {-1.0, 0.0, 0.0, Math.PI, 0.0},
            {-1.0, -0.0, 0.0, -Math.PI, 0.0},
            {0.0, 1.0, 0.0, PIBY2, 0.0},
            {-0.0, -1.0, 0.0, -PIBY2, 0.0},
            {INF, 1.0, 1.0, 0.0, 0.0},
            {-INF, 1.0, 1.0, Math.PI, 0.0},
            {1.0, INF, 1.0, PIBY2, 0.0},
            {1.0, 1.0, INF, 0.25, PIBY2},
            {nan, 1.0, 1.0, BAD, BAD},
            {1.0, nan, 1.0, BAD, BAD}
        };
        double[][] inv = {
            {BAD, 1.0, BAD, BAD, BAD},
            {1.0, BAD, BAD, BAD, BAD},
            {0.0, 0.0, 1.0, 0.0, 0.0},
            {-0.0, 0.0, 1.0, -0.0, 0.0},
            {0.0, -0.0, 1.0, 0.0, -0.0},
            {INF, 0.0, BAD, BAD, 0.0},
            {0.0, INF, BAD, BAD, BAD},
            {nan, 0.0, BAD, BAD, BAD},
            {0.0, nan, BAD, BAD, BAD}
        };
        SphMap map = new SphMap();
        map.setPolarLong(0.25);
        for (boolean forward : new boolean[] {true, false}) {
            double[][] rows = forward ? fwd : inv;
            double[][] in = forward ? vectors() : directions();
            for (int i = 0; i < rows.length; i++) {
                for (int j = 0; j < in.length; j++) {
                    in[j][250 + i] = rows[i][j];
                }
            }
            double[][] out = map.transform(in, 300, forward);
            for (int i = 0; i < rows.length; i++) {
                for (int j = 0; j < out.length; j++) {
                    assertBits(
                            rows[i][in.length + j],
                            out[j][250 + i],
                            "forward=" + forward + ", output " + (j + 1) + " of row " + i);
                }
            }
        }
    }

    /**
     * A zero coordinate does not change how the others are found: a point on the equator has the
     * longitude of the same direction away from it.
     */
    @Test
    void zeroCoordinate() {
        double[][] cart = vectors();
        double[][] sph = directions();
        for (int i = 0; i < 200; i++) {
            cart[0][i + 200] = cart[0][i];
            cart[1][i + 200] = cart[1][i];
            cart[2][i] = 0.0;
            cart[2][i + 200] = 0.5;
            sph[0][i + 200] = sph[0][i];
            sph[1][i] = 0.0;
            // The cosine of this is exactly one.
            sph[1][i + 200] = 1.0e-20;
        }
        SphMap map = new SphMap();
        double[][] lonlat = map.transform(cart, 400, true);
        double[][] xyz = map.transform(sph, 400, false);
        for (int i = 0; i < 200; i++) {
            assertBits(0.0, lonlat[1][i], "latitude " + i);
            assertBits(lonlat[0][i + 200], lonlat[0][i], "longitude " + i);
            assertBits(xyz[0][i + 200], xyz[0][i], "x " + i);
            assertBits(xyz[1][i + 200], xyz[1][i], "y " + i);
            assertBits(0.0, xyz[2][i], "z " + i);
            assertNear(Math.cos(sph[0][i]), xyz[0][i], 2.0, "x and Math " + i);
            assertNear(Math.sin(sph[0][i]), xyz[1][i], 2.0, "y and Math " + i);
        }
    }

    /** Angles too large for the kernels. */
    @Test
    void largeAngles() {
        double[] angle = {1.0e7, -1.0e7, 1.0e9, 1000001.0};
        double[][] xyz = new SphMap().transform(new double[][] {angle, {0.5, 0.5, 0.5, 0.5}}, 4, false);
        for (int i = 0; i < 4; i++) {
            assertNear(Math.cos(angle[i]) * Math.cos(0.5), xyz[0][i], 4.0, "x " + i);
            assertNear(Math.sin(angle[i]) * Math.cos(0.5), xyz[1][i], 4.0, "y " + i);
            assertNear(Math.sin(0.5), xyz[2][i], 4.0, "z " + i);
        }
    }

    /** PolarLong and Invert apply to every point. */
    @Test
    void attributes() {
        SphMap map = new SphMap();
        map.setPolarLong(1.5);
        double[][] sph = directions();
        double[][] cart = vectors();
        for (int i = 10; i < NP; i += 256) {
            cart[0][i] = 0.0;
            cart[1][i] = 0.0;
        }
        double[][] out = map.transform(cart, NP, true);
        map.invert();
        double[][] inverted = map.transform(cart, NP, false);
        for (int i = 0; i < NP; i++) {
            boolean pole = i % 256 == 10;
            assertEquals(pole ? 1.5 : sph[0][i], out[0][i], 1.0e-13, "longitude " + i);
            assertEquals(pole ? Math.copySign(PIBY2, cart[2][i]) : sph[1][i], out[1][i], 1.0e-13, "latitude " + i);
        }
        assertSame("inverted", out, inverted, NP);
    }

    /** The output arrays may be the input arrays, in any order. */
    @Test
    void inPlace() {
        SphMap map = new SphMap();
        for (int npoint : new int[] {1, 20, NP}) {
            for (int shift = 0; shift < 3; shift++) {
                for (boolean forward : new boolean[] {true, false}) {
                    double[][] start = withSpecial(forward);
                    double[][] want = map.transform(start, npoint, forward);
                    double[][] w = new double[3][NP];
                    for (int j = 0; j < start.length; j++) {
                        w[j] = start[j].clone();
                    }
                    double[][] in = Arrays.copyOf(w, start.length);
                    double[][] turned = {w[shift], w[(shift + 1) % 3], w[(shift + 2) % 3]};
                    double[][] out = Arrays.copyOf(turned, want.length);
                    map.transformInto(in, npoint, forward, out);
                    for (int j = 0; j < out.length; j++) {
                        for (int i = 0; i < npoint; i++) {
                            assertBits(want[j][i], out[j][i], "output " + (j + 1) + " of point " + i);
                        }
                    }
                }
            }
        }
    }

    /** Runs of bad points longer than a block, and calls in which no point is good. */
    @Test
    void longRunsOfBadPoints() {
        SphMap map = new SphMap();
        for (boolean forward : new boolean[] {true, false}) {
            double[][] in = forward ? vectors() : directions();
            Arrays.fill(in[1], 90, 700, BAD);
            double[][] out = assertAgree("a run of bad points", map, in, forward, 1);
            for (int i = 0; i < NP; i++) {
                assertEquals(i >= 90 && i < 700, out[0][i] == BAD, "point " + i);
            }
            Arrays.fill(in[0], BAD);
            for (double[] axis : assertAgree("no good point", map, in, forward, 7)) {
                assertTrue(Arrays.stream(axis).allMatch(v -> v == BAD));
            }
        }
    }
}
