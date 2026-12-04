package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_numeric_rate.rs}: rates that are known exactly, found
 * through {@code rate} at positions that test how the interval about the position is chosen. The
 * tolerances are the Rust tests' own, on exact values.
 *
 * <p>{@code numericRateMatchesTheTanDerivatives} is not in the Rust file: it checks the rates of a
 * TAN WcsMap, which is nonlinear, against its derivatives, which they match to within 3e-8
 * relative.
 */
class NumericRateTest {

    /**
     * 3 T1(x) over [-1, 1] is 3x: the rate is 3, at 0 as well, where the interval C starts from is
     * small enough to keep the samples inside the ChebyMap's box (probe case {@code t_rate}).
     */
    @Test
    void numericRateChebymapQuadratic() {
        ChebyMap m = new ChebyMap(
                1, 1, 1, new double[] {3.0, 1.0, 1.0}, 0, null, new double[] {-1.0}, new double[] {1.0}, null, null);
        assertEquals(3.0, m.rate(new double[] {0.5}, 1, 1), 1e-4, "chebymap linear rate at x=0.5");
        assertEquals(3.0, m.rate(new double[] {0.0}, 1, 1), 1e-4, "chebymap linear rate at x=0");
    }

    /** x^3 = (3 T1(x) + T3(x)) / 4 over [-1, 1]: the rate is 0.75 at 0.5 and 0 at 0. */
    @Test
    void numericRateChebymapCubic() {
        ChebyMap m = new ChebyMap(
                1,
                1,
                2,
                new double[] {0.75, 1.0, 1.0, 0.25, 1.0, 3.0},
                0,
                null,
                new double[] {-1.0},
                new double[] {1.0},
                null,
                null);
        assertEquals(0.75, m.rate(new double[] {0.5}, 1, 1), 1e-3, "chebymap cubic rate at x=0.5");
        assertTrue(Math.abs(m.rate(new double[] {0.0}, 1, 1)) < 1e-4, "chebymap cubic rate at x=0");
    }

    @Test
    void numericRateLinearMapping() {
        ZoomMap zoom = new ZoomMap(2, 3.0);
        assertEquals(3.0, zoom.rate(new double[] {1.0, 2.0}, 1, 1), 1e-6, "zoom rate d(out1)/d(in1)");
        assertEquals(0.0, zoom.rate(new double[] {1.0, 2.0}, 1, 2), 1e-6, "zoom rate d(out1)/d(in2)");
        assertEquals(3.0, zoom.rate(new double[] {1.0, 2.0}, 2, 2), 1e-6, "zoom rate d(out2)/d(in2)");
    }

    /**
     * The rate of {@code tan} at 0 is 1, and at 1 is {@code 1/cos^2(1)}; C's numerical rate
     * converges to both (oracle: {@code astRate} of the MathMap {@code y=tan(x)} at 0 is 1.0).
     */
    @Test
    void numericRateTanAtZero() {
        MathMap m = new MathMap(1, 1, new String[] {"y = tan(x)"}, new String[] {"x = atan(y)"});
        assertEquals(1.0, m.rate(new double[] {0.0}, 1, 1), 1e-6, "rate at x = 0");
        assertEquals(3.4255188224, m.rate(new double[] {1.0}, 1, 1), 1e-6, "rate at x = 1");
    }

    @Test
    void numericRateAtZero() {
        ZoomMap zoom = new ZoomMap(1, 5.0);
        assertEquals(5.0, zoom.rate(new double[] {0.0}, 1, 1), 1e-6, "zoom rate at origin");
    }

    @Test
    void numericRateLargePosition() {
        ZoomMap zoom = new ZoomMap(1, 2.0);
        assertEquals(2.0, zoom.rate(new double[] {1e10}, 1, 1), 1e-4, "zoom rate at large position");
    }

    @Test
    void numericRateSmallPosition() {
        ZoomMap zoom = new ZoomMap(1, 7.0);
        assertEquals(7.0, zoom.rate(new double[] {1e-15}, 1, 1), 1e-4, "zoom rate at small position");
    }

    /**
     * The numerical estimate itself, through a CmpMap, which C's base class differentiates as a
     * whole (cmpmap.c leaves its own {@code Rate} unregistered): a linear CmpMap gives its rate,
     * and a bad position gives a bad rate (mapping.c {@code Rate}).
     */
    @Test
    void aCompoundMappingIsDifferentiatedNumerically() {
        CmpMap m = new CmpMap(new ZoomMap(1, 3.0), new ShiftMap(new double[] {2.0}), true);
        assertEquals(3.0, m.rate(new double[] {4.0}, 1, 1), 1e-6);
        assertEquals(3.0, m.rate(new double[] {0.0}, 1, 1), 1e-6);
        assertEquals(AstObject.AST__BAD, m.rate(new double[] {AstObject.AST__BAD}, 1, 1));
    }

    @Test
    void numericRateWcsmapNonlinear() {
        WcsMap wcs = new WcsMap(2, WcsMap.AST__TAN, 1, 2);
        double rate = wcs.rate(new double[] {0.1, 0.1}, 1, 1);
        assertNotEquals(AstObject.AST__BAD, rate);
        assertTrue(Double.isFinite(rate), "rate should be finite, got " + rate);
        assertTrue(Math.abs(rate) > 0.01, "rate should be non-trivial, got " + rate);
    }

    @Test
    void numericRateWcsmapNearPole() {
        WcsMap wcs = new WcsMap(2, WcsMap.AST__TAN, 1, 2);
        double rate = wcs.rate(new double[] {0.01, 1.4}, 2, 2);
        assertNotEquals(AstObject.AST__BAD, rate);
        assertTrue(Double.isFinite(rate), "rate near pole should be finite, got " + rate);
        assertTrue(Math.abs(rate) > 0.1, "rate near pole should be non-trivial, got " + rate);
    }

    @Test
    void numericRateConsistency() {
        WcsMap wcs = new WcsMap(2, WcsMap.AST__TAN, 1, 2);
        double r1 = wcs.rate(new double[] {0.1, 0.1}, 1, 1);
        double r2 = wcs.rate(new double[] {0.1001, 0.1}, 1, 1);
        assertNotEquals(AstObject.AST__BAD, r1);
        assertNotEquals(AstObject.AST__BAD, r2);
        double relativeDiff = Math.abs(r1 - r2) / Math.max(Math.abs(r1), 1e-10);
        assertTrue(relativeDiff < 0.01, "r1=" + r1 + ", r2=" + r2);
    }

    /**
     * TAN takes native (phi, theta) to x = cot(theta) sin(phi), y = -cot(theta) cos(phi), in
     * radians; the numerical rates match these derivatives to within 3e-8 relative here.
     */
    @Test
    void numericRateMatchesTheTanDerivatives() {
        WcsMap wcs = new WcsMap(2, WcsMap.AST__TAN, 1, 2);
        for (double[] at : new double[][] {{0.01, 1.4}, {0.1, 0.1}, {-2.0, 0.7}}) {
            double phi = at[0];
            double theta = at[1];
            double cot = 1.0 / Math.tan(theta);
            double csc2 = 1.0 / (Math.sin(theta) * Math.sin(theta));
            double[][] want = {{cot * Math.cos(phi), -csc2 * Math.sin(phi)}, {cot * Math.sin(phi), csc2 * Math.cos(phi)}
            };
            for (int ax1 = 1; ax1 <= 2; ax1++) {
                for (int ax2 = 1; ax2 <= 2; ax2++) {
                    double got = wcs.rate(at, ax1, ax2);
                    double w = want[ax1 - 1][ax2 - 1];
                    assertTrue(
                            Math.abs(got - w) <= 1e-7 * Math.max(1.0, Math.abs(w)),
                            "rate(" + ax1 + "," + ax2 + ") at " + phi + "," + theta + ": " + got + ", derivative " + w);
                }
            }
        }
    }

    /**
     * Rust {@code rate_near_zero_terminates}: at a position so close to zero that the first step
     * is too small to represent, the step starts at the smallest normal number and grows from
     * there, as C's {@code Rate} (mapping.c) does, and the rate is found within 10 s.
     */
    @Test
    void rateNearZeroTerminates() {
        MathMap map = new MathMap(1, 1, new String[] {"y=2*x"}, new String[] {"x=y/2"});
        double rate = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> map.rate(new double[] {1.0e-320}, 1, 1));
        assertEquals(2.0, rate, 1.0e-6);
    }
}
