package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The ChebyMap iterative inverse and its building blocks: a translation of C {@code
 * ast_tester/testchebyinverse.c}, one test for each of its check functions, which also translates
 * Rust {@code tests/test_chebyinverse.rs} and the {@code derivatives}, {@code seeds} and {@code
 * caches} tests in Rust's {@code mappings/chebymap.rs}, ports of the same program.
 *
 * <p>The protected hooks {@code astGetJacobian} and {@code astLinearGuess} are the package-private
 * {@link PolyMap#getJacobian} and {@link PolyMap#linearGuess}. C's check that {@code astGetObjSize}
 * counts the affine cache has no counterpart, the port measuring no object size; C sets attributes
 * through options strings, which become {@link AstObject#set}.
 */
class ChebyInverseCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** A forward-only ChebyMap from C's coefficient array of {@code nin + 2} values per term. */
    private static ChebyMap cheby(int nin, double[] cofs, double[] lbnd, double[] ubnd) {
        return new ChebyMap(nin, nin, cofs.length / (nin + 2), cofs, 0, null, lbnd, ubnd, null, null);
    }

    private static double[] d(double... v) {
        return v;
    }

    /** C's {@code near}: bad, non-finite or further from {@code want} than 1e-11 (1 + |want|) fails. */
    private static void near(double got, double want, String message) {
        assertTrue(
                got != BAD && Double.isFinite(got) && Math.abs(got - want) <= 1.0e-11 * (1.0 + Math.abs(want)),
                message + ": got " + got + ", expected " + want);
    }

    /** Independent derivative reference: T_n' = n U_(n-1). */
    private static double tprime(int n, double z) {
        if (n == 0) {
            return 0.0;
        }
        if (n == 1) {
            return 1.0;
        }
        double prev = 1.0;
        double value = 2 * z;
        for (int i = 2; i < n; i++) {
            double next = 2 * z * value - prev;
            prev = value;
            value = next;
        }
        return n * value;
    }

    @Test
    void derivatives() {
        double[] x = {-3.0, -1.0, 5.0, 9.0, 13.0};
        for (int n = 0; n <= 12; n++) {
            ChebyMap cm = cheby(1, d(2.5, 1, n), d(-3.0), d(13.0));
            PolyMap.Terms jac = cm.getJacobian();
            assertEquals(2, jac.count(), "One output and one derivative");
            double[] own = cm.tran1(5, x, true);
            double[][] got = BlockCheck.jacobian(cm, new double[][] {x});
            for (int i = 0; i < 5; i++) {
                assertEquals(own[i], got[0][i], "Same values as the ChebyMap's own");
                near(got[1][i], 2.5 / 8 * tprime(n, (x[i] - 5) / 8), "Scaled derivative");
            }
            cm.invert();
            assertSame(jac, cm.getJacobian(), "Jacobian describes original forward");
        }

        // Cross terms, duplicate orders, cancellation and a constant output.
        // F = (3*T3(z)*T2(w), 2*T4(t), 7), with different axis normalisations.
        double[] coeffs = {
            4, 1, 3, 2, 0, -1, 1, 3, 2, 0,
            2, 2, 0, 0, 4, 7, 3, 0, 0, 0,
            5, 1, 1, 0, 0, -5, 1, 1, 0, 0
        };
        ChebyMap cm = cheby(3, coeffs, d(0, -3, 10), d(10, 5, 12));
        double z = .2;
        double w = .25;
        double t = -.5;
        double[][] at = {{6}, {2}, {10.5}};
        double[][] own = cm.transform(at, 1, true);
        double[][] value = BlockCheck.jacobian(cm, at);
        assertEquals(12, value.length);
        for (int i = 0; i < 3; i++) {
            assertEquals(own[i][0], value[i][0], "Same values as the ChebyMap's own");
            near(
                    value[3 + i][0],
                    i == 0
                            ? 3 * .2 * tprime(3, z) * (2 * w * w - 1)
                            : i == 1 ? 3 * .25 * (4 * z * z * z - 3 * z) * tprime(2, w) : 0,
                    "Mixed derivative");
            near(value[6 + i][0], i == 2 ? 2 * tprime(4, t) : 0, "Independent axis");
            near(value[9 + i][0], 0, "Constant output");
        }
    }

    @Test
    void seeds() {
        double lo = 0;
        double hi = 10;
        ChebyMap cm = cheby(1, d(2, 1, 1), d(lo), d(hi));
        double[] got = cm.linearGuess().tran1(3, d(-2, -1.6, 2), false);
        near(got[0], 0, "Affine seed lower endpoint");
        near(got[1], 1, "Affine seed physical normalisation");
        near(got[2], 10, "Affine seed upper endpoint");
        cm.invert();
        double[][] dom = cm.chebyDomain(false);
        near(dom[0][0], lo, "Original forward lower bound");
        near(dom[1][0], hi, "Original forward upper bound");
        got = cm.linearGuess().tran1(3, d(-2, -1.6, 2), false);
        near(got[1], 1, "Seed ignores Invert");

        // T3 has slope -3 at the centre although it has no T1 coefficient.
        cm = cheby(1, d(2, 1, 3), d(lo), d(hi));
        near(cm.linearGuess().tran1(1, d(1.2), false)[0], 4, "Higher-order contribution to centre Jacobian");

        // A singular constant map has a usable midpoint seed, not an AST error.
        cm = cheby(1, d(2, 1, 0), d(lo), d(hi));
        near(cm.linearGuess().tran1(1, d(1.2), false)[0], 5, "Midpoint fallback");

        // A pure T2 series has zero slope at the midpoint. On this box rounding leaves a slope of
        // order 1e-17 rather than exactly zero, which must not be mistaken for a usable affine
        // approximation: the seed is the midpoint, not a position far outside the box.
        cm = cheby(1, d(2, 1, 2), d(lo), d(hi));
        near(cm.linearGuess().tran1(1, d(1.2), false)[0], 5, "Near-singular affine seed falls back to the midpoint");

        // A constant term far larger than the variation of the output across the box must not make
        // its slope look negligible: the seed is the affine inverse, not the midpoint fallback.
        cm = cheby(1, d(1e10, 1, 0, .5, 1, 1), d(lo), d(hi));
        double g = cm.linearGuess().tran1(1, d(1e10 + .25), false)[0];
        assertTrue(g != BAD && Math.abs(g - 7.5) < 1e-4, "Large constant term does not hide the slope: " + g);
    }

    /**
     * The bounded solver, driven through a ChebyMap on [-1, 1]. The monomial -0.125 + x + 0.25 x^2
     * is 0 T0 + 1 T1 + 0.125 T2, since x^2 = (T0 + T2) / 2.
     */
    @Test
    void boundedSolver() {
        double[] target = {-.875, -.125, 0, .3, 1.125, -1, 2, BAD, Double.NaN, Double.POSITIVE_INFINITY};
        ChebyMap cm = cheby(1, d(1, 1, 1, .125, 1, 2), d(-1), d(1));
        cm.set("NiterInverse=20,TolInverse=1e-12");
        double[] got = cm.tran1(10, target, false);
        for (int i = 0; i < 5; i++) {
            near(got[i], 2 * (target[i] + .125) / (1 + Math.sqrt(1 + target[i] + .125)), "Bounded quadratic inverse");
        }
        for (int i = 5; i < 10; i++) {
            assertEquals(BAD, got[i], "Unsolved bounded input must return BAD");
        }
        cm.set("NiterInverse=1");
        assertEquals(BAD, cm.tran1(1, d(target[3]), false)[0], "Exhaustion must not return the last iterate");

        // The same polynomial as an unbounded PolyMap retains its last-iterate behaviour.
        PolyMap pm = new PolyMap(1, 1, 3, d(-.125, 1, 0, 1, 1, 1, .25, 1, 2), 0, null);
        pm.set("NiterInverse=1");
        double p = pm.tran1(1, d(target[3]), false)[0];
        assertTrue(p != BAD && Double.isFinite(p), "Legacy PolyMap exhaustion");
    }

    /**
     * A constant term far larger than the variation of the output across the box must not make a
     * usable slope look singular: C + 0.5 T1(z) on [0, 10] is exactly invertible, and the inverse of
     * C + 0.25 is 7.5 for any C. The target is resolved only to the spacing of the doubles near C,
     * so the tolerance is relaxed as C grows.
     */
    @Test
    void largeOffset() {
        double[] consts = {1e10, 1e12};
        double[] tols = {1e-5, 1e-3};
        for (int i = 0; i < 2; i++) {
            ChebyMap cm = cheby(1, d(consts[i], 1, 0, .5, 1, 1), d(0), d(10));
            cm.setD("TolInverse", tols[i]);
            assertEquals(1, cm.getI("TranInverse"), "Offset series offers an inverse");
            double got = cm.tran1(1, d(consts[i] + .25), false)[0];
            assertTrue(
                    got != BAD && Math.abs(got - 7.5) < 10 * tols[i],
                    "Large constant term does not make the slope singular: " + got);
        }
    }

    /**
     * The bounded solver against inverses known in closed form: the cubic z^3 = (3 T1(z) + T3(z)) /
     * 4, inverted by the cube root, and the shear u = T1(z) + T2(w) / 10, v = T1(w), inverted by w
     * = v, z = u - (2 w^2 - 1) / 10. The cubic's grid keeps away from its midpoint, where its slope
     * is zero; the midpoint itself is reached by the exact-residual test.
     */
    @Test
    void analyticInverses() {
        ChebyMap cm = cheby(1, d(.75, 1, 1, .25, 1, 3), d(-2), d(2));
        double[] target = new double[21];
        double[] want = new double[21];
        for (int i = 0; i < 20; i++) {
            double z = -0.95 + 0.1 * i;
            want[i] = 2 * z;
            target[i] = z * z * z;
        }
        double[] got = cm.tran1(21, target, false);
        for (int i = 0; i < 21; i++) {
            assertTrue(
                    got[i] != BAD && Math.abs(got[i] - want[i]) < 1e-9,
                    "Cubic inverse at the default tolerance: " + got[i] + " vs " + want[i]);
        }
        cm.set("TolInverse=1e-12");
        got = cm.tran1(21, target, false);
        for (int i = 0; i < 21; i++) {
            near(got[i], want[i], "Cubic inverse");
        }

        // The box is [0, 10] by [-3, 5], so z = 0.2 x - 1 and w = 0.25 y - 0.25.
        cm = cheby(2, d(1, 1, 1, 0, .1, 1, 0, 2, 1, 2, 0, 1), d(0, -3), d(10, 5));
        cm.set("TolInverse=1e-12");
        double[] u = new double[25];
        double[] v = new double[25];
        double[] wx = new double[25];
        double[] wy = new double[25];
        int n = 0;
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++, n++) {
                double z = -1 + 0.5 * i;
                double w = -1 + 0.5 * j;
                wx[n] = 5 * (z + 1);
                wy[n] = 4 * w + 1;
                u[n] = z + .1 * (2 * w * w - 1);
                v[n] = w;
            }
        }
        double[][] g = cm.tran2(n, u, v, false);
        for (int i = 0; i < n; i++) {
            near(g[0][i], wx[i], "Quadratic shear inverse, axis 1");
            near(g[1][i], wy[i], "Quadratic shear inverse, axis 2");
        }
    }

    /**
     * A forward series with no linear term has a singular Jacobian at the domain midpoint, which is
     * where the fallback seed lands; the solver must step off that point rather than report every
     * target as unsolved.
     */
    @Test
    void singularSeed() {
        double[] target = {0, .5, -.5, .9, -.99};
        ChebyMap cm = cheby(1, d(1, 1, 2), d(0), d(10));
        cm.set("TolInverse=1e-12");
        assertEquals(1, cm.getI("TranInverse"), "Pure T2 offers an inverse");
        double[] got = cm.tran1(5, target, false);
        double[] back = cm.tran1(5, got, true);
        for (int i = 0; i < 5; i++) {
            assertNotEquals(BAD, got[i], "Pure T2 target solved");
            near(back[i], target[i], "Pure T2 round trip");
        }

        // The singular-seed path against a closed-form root. T2 + T4/8 is z^4 + z^2 - 7/8, a
        // quadratic in z^2 whose positive root is known in closed form, and the nudge moves upward,
        // so that is the root the solver must find. On [0, 10] rounding leaves the midpoint a slope
        // of order 1e-17 rather than an exact zero, which must take the same path.
        double[] y = {-.75, -.5, 0, .5, 1};
        double[] boxlo = {-1, 0};
        double[] boxhi = {1, 10};
        for (int ibox = 0; ibox < 2; ibox++) {
            double centre = 0.5 * (boxlo[ibox] + boxhi[ibox]);
            double half = 0.5 * (boxhi[ibox] - boxlo[ibox]);
            cm = cheby(1, d(1, 1, 2, .125, 1, 4), d(boxlo[ibox]), d(boxhi[ibox]));
            cm.set("NiterInverse=40,TolInverse=1e-12");
            near(cm.linearGuess().tran1(1, d(y[0]), false)[0], centre, "Even series seeds at the midpoint");
            got = cm.tran1(5, y, false);
            for (int i = 0; i < 5; i++) {
                double s = 0.5 * (-1 + Math.sqrt(1 + 4 * (y[i] + .875)));
                near(got[i], centre + half * Math.sqrt(s), "Known positive root of an even quartic");
            }
        }

        // On a symmetric box the midpoint slope is exactly zero, so the seed is singular and gets
        // nudged. With no updates allowed, the nudged position has not been checked against the
        // target and must not be returned.
        cm = cheby(1, d(1, 1, 2), d(-1), d(1));
        cm.set("NiterInverse=0");
        assertEquals(BAD, cm.tran1(1, d(target[1]), false)[0], "Singular seed with no updates is unsolved");

        cm = cheby(2, d(1, 1, 2, 0, 1, 2, 0, 1), d(0, 0), d(10, 10));
        cm.set("TolInverse=1e-12");
        double[] tx = {0, .5, -.5};
        double[] ty = {.2, -.4, .9};
        double[][] g = cm.tran2(3, tx, ty, false);
        double[][] b = cm.tran2(3, g[0], g[1], true);
        for (int i = 0; i < 3; i++) {
            assertTrue(g[0][i] != BAD && g[1][i] != BAD, "T2,T1 target solved");
            near(b[0][i], tx[i], "T2,T1 round trip x");
            near(b[1][i], ty[i], "T2,T1 round trip y");
        }
    }

    /**
     * A two-dimensional map with every attribute left at its default uses ChebyMap's default of ten
     * Newton iterations, not PolyMap's four, and a 30 by 30 grid spanning the box round trips with
     * no bad points.
     */
    @Test
    void defaultAttributes() {
        ChebyMap cm = cheby(2, d(1, 1, 1, 0, .2, 1, 2, 0, 1, 2, 0, 1, .1, 2, 2, 1), d(0, 0), d(10, 10));
        assertEquals(10, cm.getI("NiterInverse"), "ChebyMap NiterInverse default");
        double[] u = new double[900];
        double[] v = new double[900];
        int n = 0;
        for (int i = 0; i < 30; i++) {
            for (int j = 0; j < 30; j++) {
                u[n] = 10.0 * i / 29.0;
                v[n] = 10.0 * j / 29.0;
                n++;
            }
        }
        double[][] xy = cm.tran2(n, u, v, true);
        double[][] b = cm.tran2(n, xy[0], xy[1], false);
        int nbad = 0;
        for (int i = 0; i < n; i++) {
            if (b[0][i] == BAD || b[1][i] == BAD) {
                nbad++;
            } else {
                assertTrue(
                        Math.abs(b[0][i] - u[i]) <= 1e-5 && Math.abs(b[1][i] - v[i]) <= 1e-5,
                        "Default-attribute round trip accuracy");
            }
        }
        assertEquals(0, nbad, "Default-attribute round trip leaves no BAD points");
    }

    @Test
    void caches() {
        ChebyMap cm = new ChebyMap(1, 1, 1, d(2, 1, 1), 1, d(1, 1, 1), d(-1), d(1), d(-3), d(3));
        assertNotNull(cm.getJacobian());
        assertNotNull(cm.linearGuess());

        ChebyMap copy = (ChebyMap) cm.copy();
        copy.set("IterInverse=1,NiterInverse=0");
        near(copy.tran1(1, d(.6), false)[0], .3, "Copy retains original forward transformation");
        ChebyMap loaded = (ChebyMap) ChannelText.read(ChannelText.toCString(copy));
        near(loaded.tran1(1, d(.6), false)[0], .3, "Reload reconstructs inverse caches");

        // Fitting the forward transformation to the explicit inverse changes 2x to 3x. Zero
        // iterations expose any stale affine initial guess.
        PolyMap fitted = cm.polyTran(true, 1e-12, 1e-12, 2, d(-3), d(3));
        assertNotNull(fitted, "Forward fit succeeded");
        fitted.set("IterInverse=1,NiterInverse=0");
        near(fitted.tran1(1, d(.6), false)[0], .2, "Forward fit invalidates the copied seed");

        // Legacy ChebyMap dumps can define ordinary polynomials by omitting the normalisation
        // coefficients. Their inverse uses the parent hooks.
        loaded = (ChebyMap) ChannelText.read(" Begin ChebyMap\n Nin = 1\n IsA Mapping\n"
                + " MPF1 = 1\n NCF1 = 1\n CF1 = 2\n PF1 = 1\n IsA PolyMap\n End ChebyMap\n");
        near(loaded.tran1(1, d(4), false)[0], 2, "Ordinary-polynomial fallback outside Chebyshev interval");
        assertEquals(
                4, loaded.getI("NiterInverse"), "Ordinary-polynomial ChebyMap keeps the PolyMap iteration default");

        // A normalisation whose evaluable interval is narrower than the spacing of the
        // representable values around it has no usable domain.
        loaded = (ChebyMap) ChannelText.read(" Begin ChebyMap\n Nin = 1\n IsA Mapping\n"
                + " MPF1 = 1\n NCF1 = 1\n CF1 = 2\n PF1 = 1\n IsA PolyMap\n"
                + " FSCL1 = 368727204320.32996\n FOFF1 = -15386044096693470\n End ChebyMap\n");
        double[][] dom = loaded.chebyDomain(true);
        assertTrue(dom[0][0] == BAD && dom[1][0] == BAD, "Unresolvable box has no evaluable domain");
        // The forward series can be evaluated nowhere, so no target has an inverse; the unbounded
        // algorithm must not be used in its place.
        assertEquals(BAD, loaded.tran1(1, d(0.0), false)[0], "Unresolvable box gives a bad inverse without error");

        // A zero scale describes no bounding box, so there is no finite domain.
        loaded = (ChebyMap) ChannelText.read(" Begin ChebyMap\n Nin = 1\n IsA Mapping\n"
                + " MPF1 = 1\n NCF1 = 1\n CF1 = 2\n PF1 = 1\n IsA PolyMap\n FSCL1 = 0\n FOFF1 = 0\n"
                + " End ChebyMap\n");
        dom = loaded.chebyDomain(true);
        assertTrue(dom[0][0] == BAD && dom[1][0] == BAD, "Zero scale has no evaluable domain");

        // With no usable box on either axis of a two-axis ChebyMap, fitting an inverse reports the
        // first axis.
        ChebyMap two = (ChebyMap) ChannelText.read(" Begin ChebyMap\n Nin = 2\n IsA Mapping\n"
                + " MPF1 = 1\n MPF2 = 1\n NCF1 = 1\n NCF2 = 1\n CF1 = 2\n CF2 = 3\n PF1 = 1\n PF4 = 1\n"
                + " IsA PolyMap\n FSCL1 = 0\n FSCL2 = 0\n FOFF1 = 0\n FOFF2 = 0\n End ChebyMap\n");
        AstException e = assertThrows(AstException.class, () -> two.polyTran(false, 1e-8, 1e-8, 2, null, null));
        assertEquals(AstException.AST__NOBOX, e.getStatus(), "Two axes with no box report AST__NOBOX");
        assertEquals(
                "astPolyTran(ChebyMap): The forward transformation has no usable bounding box on axis 1.",
                e.getMsgText());
    }

    /**
     * The Jacobian and the seed are built once and discarded when the coefficients or the box
     * change (Rust's in-module {@code caches} test).
     */
    @Test
    void cachesAreDiscardedWhenTheCoefficientsChange() {
        ChebyMap cm = cheby(1, d(2, 1, 1), d(-1), d(1));
        Mapping guess = cm.linearGuess();
        PolyMap.Terms jac = cm.getJacobian();
        assertSame(guess, cm.linearGuess());
        assertSame(jac, cm.getJacobian());
        cm.storeArrays(true, 1, d(3, 1, 1));
        assertNotSame(jac, cm.getJacobian(), "Jacobian rebuilt after the coefficients change");
        assertNotSame(guess, cm.linearGuess(), "Seed rebuilt after the coefficients change");
        near(BlockCheck.jacobian(cm, new double[][] {{0.5}})[1][0], 3, "Rebuilt Jacobian uses the new coefficients");
    }
}
