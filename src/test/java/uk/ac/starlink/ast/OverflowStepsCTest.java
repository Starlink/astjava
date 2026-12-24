package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Transformations of several steps in which an infinity or an overflow makes a NaN, against C
 * ({@code probes/overflow_steps_probe.c}). A value that is a NaN in C is bad here; every other value
 * is C's, bit for bit.
 */
class OverflowStepsCTest {

    private static final Map<String, String> PROBE = ProbeOutput.load("overflow_steps_probe");

    private static final double BAD = AstObject.AST__BAD;

    private static double number(String text) {
        switch (text) {
            case "nan":
                return BAD;
            case "inf":
                return Double.POSITIVE_INFINITY;
            case "-inf":
                return Double.NEGATIVE_INFINITY;
            default:
                return Double.parseDouble(text);
        }
    }

    /** One probe case: the inverse of every position together, by itself, and with the NaN protocol. */
    private static void checkInverse(String name, Mapping map) {
        String[] lines = PROBE.get(name).trim().split("\n", -1);
        int nax = map.getNin();
        double[][] target = new double[nax][lines.length];
        double[][] want = new double[nax][lines.length];
        for (int p = 0; p < lines.length; p++) {
            String[] sides = lines[p].split(" -> ", -1);
            for (int a = 0; a < nax; a++) {
                target[a][p] = number(sides[0].split(" ", -1)[a]);
                want[a][p] = number(sides[1].split(" ", -1)[a]);
            }
        }
        double[][] got = map.transform(target, lines.length, false);
        double[][] protocol = map.transformNanProtocol(target, lines.length, false);
        for (int a = 0; a < nax; a++) {
            assertArrayEquals(want[a], got[a], name + " axis " + a);
            assertArrayEquals(want[a], protocol[a], name + " NaN protocol, axis " + a);
        }
        for (int p = 0; p < lines.length; p++) {
            double[][] one = new double[nax][];
            for (int a = 0; a < nax; a++) {
                one[a] = new double[] {target[a][p]};
            }
            double[][] alone = map.transform(one, 1, false);
            for (int a = 0; a < nax; a++) {
                assertEquals(want[a][p], alone[a][0], name + " position " + p + " alone, axis " + a);
            }
        }
    }

    private static <T extends PolyMap> T iterative(T map, int niter) {
        map.setIterInverse(true);
        map.setNiterInverse(niter);
        map.setTolInverse(1.0e-10);
        return map;
    }

    /**
     * An infinite target gives a NaN offset, which makes the whole position bad, where a bad target
     * runs through the iteration as a number.
     */
    @Test
    void theIterativeInverseOfAnInfiniteTargetIsBad() {
        double[] separate = {1.5, 1, 0, 0, 2.0, 1, 1, 0, 1.0, 2, 0, 0, 2.5, 2, 0, 1};
        double[] mixed = {1.5, 1, 0, 0, 2.0, 1, 1, 0, 0.5, 1, 0, 1, 1.0, 2, 0, 0, 2.5, 2, 0, 1, 0.1, 2, 1, 1};
        double[] square = {2.0, 1, 1, 1.0, 1, 2};
        double[] cheby = {0.5, 1, 0, 2.0, 1, 1};
        for (int n : new int[] {1, 20}) {
            checkInverse("separate_" + n, iterative(new PolyMap(2, 2, 4, separate, 0, null), n));
            checkInverse("mixed_" + n, iterative(new PolyMap(2, 2, 6, mixed, 0, null), n));
            checkInverse("square_" + n, iterative(new PolyMap(1, 1, 2, square, 0, null), n));
            ChebyMap cheb = new ChebyMap(1, 1, 2, cheby, 0, null, new double[] {0.0}, new double[] {10.0}, null, null);
            checkInverse("cheby_" + n, iterative(cheb, n));
        }
    }

    private static String count(double[]... values) {
        int nan = 0;
        int bad = 0;
        int inf = 0;
        int other = 0;
        for (double[] axis : values) {
            for (double v : axis) {
                if (v == BAD) {
                    bad++;
                } else if (Double.isNaN(v)) {
                    nan++;
                } else if (Double.isInfinite(v)) {
                    inf++;
                } else {
                    other++;
                }
            }
        }
        return "nan " + nan + " bad " + bad + " inf " + inf + " other " + other;
    }

    /**
     * A fit whose error is NaN, as where the Mapping overflows in the box, does not reproduce the
     * Mapping, so there is none; C takes the comparison of NaN with the tolerance for success.
     */
    @Test
    void aFitWithANanErrorIsNoFit() {
        assertEquals(
                "nan 2 bad 0 inf 2 other 2\nresult 1", PROBE.get("linearapprox").trim());
        assertNull(new ZoomMap(2, 1.0e307).linearApprox(new double[] {-20, -20}, new double[] {40, 40}, 0.5));
    }

    /**
     * A grid over which the Mapping overflows gives with a tolerance what it gives without, but for
     * the rounding of the fits to its finite sections, and without one it gives what C gives; with
     * one C's fit gives NaN positions.
     */
    @Test
    void aGridThatOverflowsHasNoNaNWithATolerance() {
        int[] lbnd = {-20, -20};
        int[] ubnd = {40, 40};
        int npix = 61 * 61;
        double[] in = new double[npix];
        Arrays.fill(in, 1.0);
        ZoomMap up = new ZoomMap(2, 1.0e307);
        ZoomMap down = new ZoomMap(2, 1.0e-307);
        double[][] exact = up.tranGrid(2, lbnd, ubnd, 0.0, 50, true, 2);
        assertEquals(PROBE.get("trangrid_exact").trim(), count(exact));
        double[][] fitted = up.tranGrid(2, lbnd, ubnd, 0.5, 50, true, 2);
        assertEquals(PROBE.get("trangrid_exact").trim(), count(fitted));
        // Where the Mapping is finite over a section its fit stands, and has a few roundings of terms
        // no larger than the greatest double.
        double rounding = 8.0 * Math.ulp(1.0) * Double.MAX_VALUE;
        assertArrayEquals(exact[0], fitted[0], rounding);
        assertArrayEquals(exact[1], fitted[1], rounding);

        ResampleFlags flags = new ResampleFlags();
        flags.setUseBad(true);
        for (double tol : new double[] {0.0, 0.5}) {
            for (boolean linear : new boolean[] {false, true}) {
                String scheme = linear ? "linear" : "nearest";
                double[] out = new double[npix];
                Mapping.Interpolator interp = linear ? Mapping.Interpolator.linear() : Mapping.Interpolator.nearest();
                int nbad = down.resampleD(
                        2, lbnd, ubnd, in, null, interp, flags, tol, 50, BAD, 2, lbnd, ubnd, lbnd, ubnd, out, null);
                assertEquals(
                        PROBE.get("resample_" + scheme + "_exact").trim(),
                        count(out) + "\nnbad " + nbad,
                        scheme + " resampling, tolerance " + tol);

                double[] sum = new double[npix];
                Mapping.Spreader spread = linear ? Mapping.Spreader.linear() : Mapping.Spreader.nearest();
                up.rebinD(
                        0.0, 2, lbnd, ubnd, in, null, spread, true, tol, 50, BAD, 2, lbnd, ubnd, lbnd, ubnd, sum, null);
                double[] want = new double[npix];
                assertEquals(
                        "nan 0 bad 0 inf 0 other 3721\nfirst not zero 1240 value 1",
                        PROBE.get("rebin_" + scheme + "_exact").trim());
                want[1240] = 1.0;
                if (tol > 0.0) {
                    // The rounding of a section's fit can move the one pixel that lands in the grid
                    // out of it, but adds no other.
                    assertTrue(sum[1240] == 0.0 || sum[1240] == 1.0, scheme + " rebinning: " + sum[1240]);
                    want[1240] = sum[1240];
                }
                assertArrayEquals(want, sum, scheme + " rebinning, tolerance " + tol);
            }
        }
    }
}
