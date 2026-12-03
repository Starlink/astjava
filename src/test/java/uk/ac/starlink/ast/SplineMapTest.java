package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_splinemap.rs}, and of the unit test in Rust {@code
 * mappings/splinemap.rs}.
 *
 * <p>Rust's {@code SplineMap::new} takes the coefficients with the X index varying fastest (CMLIB's
 * order); the Java constructor, like C's {@code astSplineMap}, takes them with the Y index varying
 * fastest (SciPy's order), so each set of coefficients here is the transpose of Rust's. Rust's
 * {@code tx}, {@code ty}, {@code cu} and {@code cv} accessors are {@link SplineMap#splineKnots} and
 * {@link SplineMap#splineCoeffs}, which give the coefficients in the constructor's order.
 */
class SplineMapTest {

    private static final double BAD = AstObject.AST__BAD;

    /**
     * An order-1 SplineMap over the unit square whose outputs are the constants {@code cu} and
     * {@code cv}.
     */
    private static SplineMap constantSpline(double cu, double cv) {
        return new SplineMap(1, 1, 1, 1, d(0.0, 1.0), d(0.0, 1.0), d(cu), d(cv));
    }

    /** A linear (order 2) SplineMap over the unit square giving u = x, v = y. */
    private static SplineMap identitySpline() {
        double[] knots = {0.0, 0.0, 1.0, 1.0};
        return new SplineMap(2, 2, 2, 2, knots, knots.clone(), d(0.0, 0.0, 1.0, 1.0), d(0.0, 1.0, 0.0, 1.0));
    }

    /** A linear SplineMap over the unit square giving u = x + 0.01, v = y + 0.02. */
    private static SplineMap perturbedIdentity() {
        double[] knots = {0.0, 0.0, 1.0, 1.0};
        return new SplineMap(2, 2, 2, 2, knots, knots.clone(), d(0.01, 0.01, 1.01, 1.01), d(0.02, 1.02, 0.02, 1.02));
    }

    private static double[] d(double... v) {
        return v;
    }

    /** The transformation of the points {@code (x[i], y[i])}, as {@code {u, v}}. */
    private static double[][] tran(Mapping m, double[] x, double[] y, boolean forward) {
        return m.tran2(x.length, x, y, forward);
    }

    @Test
    void basicProperties() {
        SplineMap m = constantSpline(1.0, 2.0);
        assertEquals(2, m.getNin());
        assertEquals(2, m.getNout());
        assertEquals(1, m.getSplineKx());
        assertEquals(1, m.getSplineKy());
        assertEquals(1, m.getSplineNx());
        assertEquals(1, m.getSplineNy());
        assertArrayEquals(d(0.0, 1.0), m.splineKnots(1));
        assertArrayEquals(d(0.0, 1.0), m.splineKnots(2));
        assertArrayEquals(d(1.0), m.splineCoeffs(1));
        assertArrayEquals(d(2.0), m.splineCoeffs(2));
        assertFalse(m.getInvert());
        assertEquals(6, m.getInvNiter());
        assertEquals(1.0e-6, m.getInvTol(), 1.0e-15);
        assertFalse(m.getOutUnit());
    }

    @Test
    void forwardConstant() {
        double[][] out = tran(constantSpline(1.0, 2.0), d(0.2, 0.5, 0.8), d(0.3, 0.5, 0.7), true);
        for (int i = 0; i < 3; i++) {
            assertEquals(1.0, out[0][i], 1.0e-10, "point " + i);
            assertEquals(2.0, out[1][i], 1.0e-10, "point " + i);
        }
    }

    @Test
    void forwardIdentity() {
        double[] x = {0.1, 0.3, 0.7, 0.9};
        double[] y = {0.2, 0.4, 0.6, 0.8};
        double[][] out = tran(identitySpline(), x, y, true);
        for (int i = 0; i < 4; i++) {
            assertEquals(x[i], out[0][i], 1.0e-10, "point " + i);
            assertEquals(y[i], out[1][i], 1.0e-10, "point " + i);
        }
    }

    @Test
    void forwardOutsideDomain() {
        double[][] out = tran(identitySpline(), d(1.5), d(0.5), true);
        assertEquals(BAD, out[0][0]);
        assertEquals(BAD, out[1][0]);
    }

    @Test
    void forwardOutsideWithOutUnit() {
        SplineMap m = identitySpline();
        m.setOutUnit(true);
        double[][] out = tran(m, d(1.5), d(0.5), true);
        assertEquals(1.5, out[0][0], 1.0e-10);
        assertEquals(0.5, out[1][0], 1.0e-10);
    }

    @Test
    void inverseRoundTrip() {
        SplineMap m = perturbedIdentity();
        double[][] fwd = tran(m, d(0.5), d(0.5), true);
        assertEquals(0.51, fwd[0][0], 1.0e-10);
        assertEquals(0.52, fwd[1][0], 1.0e-10);
        double[][] inv = tran(m, fwd[0], fwd[1], false);
        assertEquals(0.5, inv[0][0], 1.0e-6);
        assertEquals(0.5, inv[1][0], 1.0e-6);
    }

    @Test
    void inverseMultiplePoints() {
        SplineMap m = perturbedIdentity();
        double[] x = {0.2, 0.4, 0.6, 0.8};
        double[] y = {0.3, 0.5, 0.7, 0.9};
        double[][] fwd = tran(m, x, y, true);
        double[][] inv = tran(m, fwd[0], fwd[1], false);
        for (int i = 0; i < 4; i++) {
            assertEquals(x[i], inv[0][i], 1.0e-6, "point " + i);
            assertEquals(y[i], inv[1][i], 1.0e-6, "point " + i);
        }
    }

    @Test
    void invertFlag() {
        SplineMap m = perturbedIdentity();
        assertFalse(m.getInvert());
        m.invert();
        assertTrue(m.getInvert());
        double[][] out = tran(m, d(0.51), d(0.52), true);
        assertEquals(0.5, out[0][0], 1.0e-6);
        assertEquals(0.5, out[1][0], 1.0e-6);
    }

    @Test
    void equal() {
        SplineMap m1 = perturbedIdentity();
        SplineMap m2 = perturbedIdentity();
        assertTrue(m1.astEqual(m2));
        assertTrue(m2.astEqual(m1));
        assertFalse(m1.astEqual(identitySpline()));
    }

    @Test
    void equalInvertedNotEqual() {
        SplineMap m2 = perturbedIdentity();
        m2.invert();
        assertFalse(perturbedIdentity().astEqual(m2));
    }

    @Test
    void serialisationRoundTrip() {
        SplineMap m = perturbedIdentity();
        SplineMap m2 = assertInstanceOf(SplineMap.class, ChannelText.read(ChannelText.dump(m)));
        assertTrue(m.astEqual(m2));
        assertEquals(2, m2.getSplineKx());
        assertEquals(2, m2.getSplineKy());
        assertEquals(2, m2.getSplineNx());
        assertEquals(2, m2.getSplineNy());
    }

    @Test
    void serialisationRoundTripWithAttributes() {
        SplineMap m = perturbedIdentity();
        m.setInvNiter(10);
        m.setInvTol(1.0e-8);
        m.setOutUnit(true);
        SplineMap m2 = assertInstanceOf(SplineMap.class, ChannelText.read(ChannelText.dump(m)));
        assertEquals(10, m2.getInvNiter());
        assertEquals(1.0e-8, m2.getInvTol(), 1.0e-15);
        assertTrue(m2.getOutUnit());
    }

    @Test
    void inverseCancellationSimplify() {
        SplineMap m2 = perturbedIdentity();
        m2.invert();
        Mapping simp = new CmpMap(perturbedIdentity(), m2, true).simplify();
        assertInstanceOf(UnitMap.class, simp);
    }

    @Test
    void noCancellationSameDirection() {
        Mapping simp = new CmpMap(perturbedIdentity(), perturbedIdentity(), true).simplify();
        assertFalse(simp instanceof UnitMap);
    }

    @Test
    void noCancellationDifferentCoeffs() {
        SplineMap m2 = identitySpline();
        m2.invert();
        Mapping simp = new CmpMap(perturbedIdentity(), m2, true).simplify();
        assertFalse(simp instanceof UnitMap);
    }

    @Test
    void badInputForward() {
        double[][] out = tran(identitySpline(), d(BAD), d(0.5), true);
        assertEquals(BAD, out[0][0]);
        assertEquals(BAD, out[1][0]);
    }

    @Test
    void badInputInverse() {
        double[][] out = tran(perturbedIdentity(), d(BAD), d(0.5), false);
        assertEquals(BAD, out[0][0]);
        assertEquals(BAD, out[1][0]);
    }

    @Test
    void rateForward() {
        SplineMap m = identitySpline();
        double[] at = {0.5, 0.5};
        assertEquals(1.0, m.rate(at, 1, 1), 1.0e-6);
        assertEquals(0.0, m.rate(at, 1, 2), 1.0e-6);
        assertEquals(0.0, m.rate(at, 2, 1), 1.0e-6);
        assertEquals(1.0, m.rate(at, 2, 2), 1.0e-6);
    }

    @Test
    void setInvNiterAndTol() {
        SplineMap m = perturbedIdentity();
        m.setInvNiter(10);
        assertEquals(10, m.getInvNiter());
        m.setInvTol(1.0e-8);
        assertEquals(1.0e-8, m.getInvTol(), 1.0e-15);
    }

    @Test
    void copyIsEqual() {
        SplineMap m = perturbedIdentity();
        assertTrue(m.astEqual(m.copy()));
    }

    /**
     * The lower edge and a point just inside the upper edge give good values; on the upper edge in
     * Y, (1, 1), the pinned C gives bad values for this spline, which has a single knot interval
     * along Y, and the PR that hardens it, which Java follows, the spline's value ({@code
     * SplineMapProbeTest}, case {@code tran_linear_edges}).
     */
    @Test
    void edgeOfDomain() {
        double[][] out = tran(identitySpline(), d(0.0, 0.999), d(0.0, 0.999), true);
        assertEquals(0.0, out[0][0], 1.0e-10);
        assertEquals(0.0, out[1][0], 1.0e-10);
        assertEquals(0.999, out[0][1], 1.0e-10);
        assertEquals(0.999, out[1][1], 1.0e-10);
    }

    /**
     * A NaN input is bad, in both directions and for the rate, with OutUnit set or not, as for
     * every Mapping; the pinned C reads beyond its arrays for a NaN, and the PR that hardens it gives
     * the default value, the NaN itself with OutUnit set.
     */
    @Test
    void nanInputIsBad() {
        double nan = Double.NaN;
        for (boolean outUnit : new boolean[] {false, true}) {
            SplineMap m = perturbedIdentity();
            m.setOutUnit(outUnit);
            for (boolean forward : new boolean[] {true, false}) {
                double[][] out = tran(m, d(nan, 0.5), d(0.5, nan), forward);
                for (int c = 0; c < 2; c++) {
                    assertEquals(BAD, out[c][0], "OutUnit " + outUnit + " forward " + forward);
                    assertEquals(BAD, out[c][1], "OutUnit " + outUnit + " forward " + forward);
                }
            }
            assertEquals(BAD, m.rate(d(nan, 0.5), 1, 1));
            assertEquals(BAD, m.rate(d(0.5, nan), 2, 2));
        }
    }

    /**
     * A derivative of the spline's order or higher is zero, not bad (splinemap.c {@code Dbvalu}):
     * an order-1 spline is constant on each piece.
     */
    @Test
    void dbvaluHighOrderDerivativeIsZero() {
        double[] t = {0.0, 1.0};
        double[] a = {1.5};
        double[] work = new double[3];
        assertEquals(1.5, SplineMap.dbvalu(t, 0, a, 0, 1, 1, 0, 0.5, 0, work, 0, new int[2]));
        assertEquals(0.0, SplineMap.dbvalu(t, 0, a, 0, 1, 1, 1, 0.5, 0, work, 0, new int[2]));
    }
}
