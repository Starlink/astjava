package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The GrismMap of FITS-WCS paper III (Greisen et al. 2006, A&amp;A 446, 747), section 5.1: a
 * translation of C {@code ast_tester/testgrismmap.c}, one test for each of its checks, named after
 * it, with C's values and tolerances, the checks C makes once for each disperser made in a loop
 * over the three. Each is also the translation of the test of Rust {@code tests/test_grismmap.rs}
 * that translates the same check: {@code attributes_default_set_and_clear} of {@code
 * checkAttributes}, {@code transforms_satisfy_the_grating_equation} of {@code checkTransform},
 * {@code bad_and_undispersed_inputs_give_bad_outputs} of {@code checkBad}, {@code
 * rates_are_analytic_and_reciprocal} of {@code checkRate}, {@code
 * a_grismmap_and_its_inverse_cancel_and_a_zoommap_is_absorbed} of {@code checkSimplify}, {@code
 * a_grismmap_with_no_values_is_not_cancelled_by_its_inverse} of {@code checkSimplifyUndefined},
 * {@code no_dispersion_gives_a_constant_inverse_with_zero_rate} of {@code checkConstantInverse},
 * {@code copy_equality_and_dump_round_trip} of {@code checkCopyEqualDump}.
 *
 * <p>The forward transformation takes the grism parameter g to wavelength, the inverse wavelength
 * to g. Three dispersers are used: the KPNO MARS grism of paper III Fig. 5 with a non-zero epsilon
 * and theta, the KPNO Hydra echelle of Fig. 4 in order 11, and a grating used in order -1. Lengths
 * are in metres and angles in radians.
 */
class GrismMapCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** C's {@code DEG2RAD}, whose literal 3.14159265358979323846 rounds to {@link Math#PI}. */
    private static final double DEG2RAD = Math.PI / 180.0;

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /** C's {@code NG}: the number of grism parameter values sampled for a disperser. */
    private static final int NG = 13;

    /** The parameters of one disperser (C's {@code Disperser}). */
    private static final class Disperser {
        final String name;
        /** Ruling density (m^-1). */
        final double g;
        /** Order. */
        final int m;
        /** Angle of incidence (rad). */
        final double alpha;
        /** Refractive index at the reference wavelength. */
        final double nr;
        /** dn/dwave at the reference wavelength (m^-1). */
        final double nrp;
        /** Grating tilt (rad). */
        final double eps;
        /** Detector tilt (rad). */
        final double theta;
        /** Reference wavelength (m). */
        final double waver;
        /** Half-width of the sampled range of diffracted angle about the reference ray (rad). */
        final double dgam;

        Disperser(
                String name,
                double g,
                int m,
                double alpha,
                double nr,
                double nrp,
                double eps,
                double theta,
                double waver,
                double dgam) {
            this.name = name;
            this.g = g;
            this.m = m;
            this.alpha = alpha;
            this.nr = nr;
            this.nrp = nrp;
            this.eps = eps;
            this.theta = theta;
            this.waver = waver;
            this.dgam = dgam;
        }
    }

    private static final Disperser[] DISPERSERS = {
        new Disperser(
                "MARS grism", 4.5E5, 1, 27.0 * DEG2RAD, 1.765, -1.077E6, 3.0 * DEG2RAD, 5.0 * DEG2RAD, 7.2452E-7, 0.3),
        new Disperser("Hydra echelle", 3.16E5, 11, 64.8 * DEG2RAD, 1.0, 0.0, 0.0, 0.0, 5.1368E-7, 0.3),
        new Disperser("order -1 grating", 3.0E5, -1, 0.1, 1.0, 0.0, 0.0, 0.02, 5.0E-7, 0.1),
    };

    /** C's {@code make_grismmap}: a GrismMap for a disperser. */
    private static GrismMap makeGrismMap(Disperser d) {
        GrismMap map = new GrismMap();
        map.setD("GrismG", d.g);
        map.setI("GrismM", d.m);
        map.setD("GrismAlpha", d.alpha);
        map.setD("GrismNR", d.nr);
        map.setD("GrismNRP", d.nrp);
        map.setD("GrismEps", d.eps);
        map.setD("GrismTheta", d.theta);
        map.setD("GrismWaveR", d.waver);
        return map;
    }

    /**
     * C's {@code sample_g}: grism parameter values for which the diffracted angle lies within
     * {@code dgam} of the reference ray, chosen so that every wavelength is positive.
     */
    private static double[] sampleG(Disperser d) {
        double[] g = new double[NG];
        for (int i = 0; i < NG; i++) {
            g[i] = Math.tan(d.dgam * (2.0 * i / (NG - 1.0) - 1.0) - d.theta);
        }
        return g;
    }

    /** Paper III eq. (71): the diffracted angle of the reference ray (C's {@code ref_gamma}). */
    private static double refGamma(Disperser d) {
        return Math.asin(d.g * d.m * d.waver / Math.cos(d.eps) - d.nr * Math.sin(d.alpha));
    }

    /** Paper III eq. (81): dg/dwave at the reference wavelength (C's {@code eq81}). */
    private static double eq81(Disperser d) {
        return (d.g * d.m / Math.cos(d.eps) - d.nrp * Math.sin(d.alpha))
                / (Math.cos(refGamma(d)) * Math.cos(d.theta) * Math.cos(d.theta));
    }

    /** C's {@code numerical_rate}: the Richardson-extrapolated central difference of a 1-D Mapping. */
    private static double numericalRate(Mapping map, double x, double h) {
        double[] y = map.tran1(4, new double[] {x - h, x + h, x - 0.5 * h, x + 0.5 * h}, true);
        return (4.0 * (y[3] - y[2]) / h - (y[1] - y[0]) / (2.0 * h)) / 3.0;
    }

    /** C's {@code close_rel}. */
    private static boolean closeRel(double a, double b, double tol) {
        return a != BAD && b != BAD && Math.abs(a - b) <= tol * Math.abs(b);
    }

    private static double tran1(Mapping map, double x, boolean forward) {
        return map.tran1(1, new double[] {x}, forward)[0];
    }

    private static double rate(Mapping map, double x) {
        return map.rate(new double[] {x}, 1, 1);
    }

    private static <T extends Mapping> T inv(T m) {
        m.invert();
        return m;
    }

    /**
     * The relative tolerance for a rate that is found analytically in two ways, for a ray
     * diffracted at angle {@code beta} (C's {@code rate_tol}). Each rate depends on the cosine of
     * that angle, which the inverse transformation has to find from its sine, so the rounding
     * error of the sine is magnified by 1/cos^2(beta); sixteen units in the last place times that
     * factor are allowed.
     */
    private static double rateTol(double beta) {
        double c = Math.cos(beta);
        return 16.0 * DBL_EPSILON / (c * c);
    }

    /** C's {@code check_same_transform}: {@code simp} transforms {@code in} forward as {@code map} does. */
    private static void checkSameTransform(Mapping map, Mapping simp, double[] in, String what) {
        double[] out1 = map.tran1(in.length, in, true);
        double[] out2 = simp.tran1(in.length, in, true);
        for (int i = 0; i < in.length; i++) {
            if (out1[i] == BAD && out2[i] == BAD) {
                continue;
            }
            assertTrue(
                    closeRel(out2[i], out1[i], 1.0E-12) || Math.abs(out2[i] - out1[i]) <= 1.0E-14,
                    what + ": simplified Mapping gives " + out2[i] + " at " + in[i] + ", original " + out1[i]);
        }
    }

    /** C's {@code check_attributes}: the defaults, and setting, testing and clearing attributes. */
    @Test
    void checkAttributes() {
        String[] names = {
            "GrismNR", "GrismNRP", "GrismWaveR", "GrismAlpha", "GrismG", "GrismM", "GrismEps", "GrismTheta"
        };
        double[] defaults = {1.0, 0.0, 5000.0, 0.0, 0.0, 0.0, 0.0, 0.0};
        GrismMap map = new GrismMap();
        for (int i = 0; i < names.length; i++) {
            assertFalse(map.test(names[i]), names[i] + " is set on a new GrismMap");
            assertEquals(defaults[i], map.getD(names[i]), 0.0, names[i] + " default");
        }
        map.set("GrismG=3.0E5,GrismM=-2,GrismTheta=0.05");
        assertTrue(map.test("GrismG") && map.getD("GrismG") == 3.0E5, "GrismG not set by set");
        assertEquals(-2, map.getI("GrismM"));
        map.clear("GrismTheta");
        assertTrue(!map.test("GrismTheta") && map.getD("GrismTheta") == 0.0, "GrismTheta not cleared");
        assertTrue(map.getI("Nin") == 1 && map.getI("Nout") == 1, "GrismMap is not 1-D");
    }

    /**
     * C's {@code check_transform}: each wavelength satisfies the grating equation in the implicit
     * form of paper III eqs. (68) and (69), g and wavelength round-trip, and g is -tan(theta) at
     * the reference wavelength (eq. (76)).
     */
    @Test
    void checkTransform() {
        for (Disperser d : DISPERSERS) {
            GrismMap map = makeGrismMap(d);
            double[] g = sampleG(d);
            double[] wave = map.tran1(NG, g, true);
            double[] gback = map.tran1(NG, wave, false);
            double[] waveback = map.tran1(NG, gback, true);

            // The grating equation (eq. (68)) with the refractive index of eq. (69) and the
            // diffracted angle of eq. (83).
            double gr = refGamma(d);
            for (int i = 0; i < NG; i++) {
                assertTrue(wave[i] != BAD && wave[i] > 0.0, d.name + ": g = " + g[i] + " gives " + wave[i]);
                double gam = Math.atan(g[i]) + gr + d.theta;
                double n = d.nr + d.nrp * (wave[i] - d.waver);
                double lhs = d.g * d.m * wave[i] / Math.cos(d.eps);
                double rhs = n * Math.sin(d.alpha) + Math.sin(gam);
                assertTrue(
                        Math.abs(lhs - rhs) <= 1.0E-14,
                        d.name + ": g = " + g[i] + ", wavelength " + wave[i] + " violates the grating equation by "
                                + (lhs - rhs));
                assertTrue(
                        closeRel(gback[i], g[i], 1.0E-12) || Math.abs(gback[i] - g[i]) <= 1.0E-14,
                        d.name + ": g = " + g[i] + " round-trips to " + gback[i]);
                assertTrue(
                        closeRel(waveback[i], wave[i], 1.0E-14),
                        d.name + ": wavelength " + wave[i] + " round-trips to " + waveback[i]);
            }

            // Eq. (76): the grism parameter at the reference wavelength.
            double gref = tran1(map, d.waver, false);
            assertTrue(
                    Math.abs(gref + Math.tan(d.theta)) <= 1.0E-14,
                    d.name + ": g at the reference wavelength is " + gref + ", expected " + -Math.tan(d.theta));
        }
    }

    /**
     * C's {@code check_bad}: a bad input, a wavelength that is not diffracted, a reference
     * wavelength that is not diffracted and a GrismMap with no dispersion give bad values and
     * rates.
     */
    @Test
    void checkBad() {
        Disperser d = DISPERSERS[0];
        GrismMap map = makeGrismMap(d);
        assertEquals(BAD, tran1(map, BAD, true), "bad grism parameter");
        assertEquals(BAD, tran1(map, BAD, false), "bad wavelength");
        assertEquals(BAD, rate(map, BAD), "rate at a bad grism parameter is not bad");

        // 10 microns is not diffracted by 450 lines/mm in first order at this angle of
        // incidence: the sine of the diffracted angle exceeds 1.
        double in = 1.0E-5;
        assertEquals(BAD, tran1(map, in, false), "undispersed wavelength");
        map.invert();
        assertEquals(BAD, rate(map, in), "rate at an undispersed wavelength is not bad");

        // Nor is a reference wavelength of 10 microns, and without a reference ray no wavelength
        // has a position, so both directions give bad values.
        map = makeGrismMap(d);
        map.setD("GrismWaveR", 1.0E-5);
        assertEquals(BAD, tran1(map, 0.1, true), "undispersed reference wavelength gives a wavelength");
        assertEquals(BAD, tran1(map, d.waver, false), "undispersed reference wavelength gives g");

        // With the default GrismG and GrismM there is no dispersion, so no wavelength can be found.
        map = new GrismMap();
        assertEquals(BAD, tran1(map, 0.1, true), "default GrismMap gives a wavelength");
        assertEquals(BAD, rate(map, 0.1), "rate of the default GrismMap is not bad");
    }

    /**
     * C's {@code check_rate}: the rate in each direction agrees with a numerical derivative and
     * with the reciprocal of the other direction, and at the reference wavelength with paper III
     * eq. (81).
     */
    @Test
    void checkRate() {
        for (Disperser d : DISPERSERS) {
            GrismMap map = makeGrismMap(d);
            double[] g = sampleG(d);
            double[] wave = map.tran1(NG, g, true);
            for (int i = 0; i < NG; i++) {
                double dwdg = rate(map, g[i]);
                double num = numericalRate(map, g[i], 1.0E-4);
                assertTrue(
                        closeRel(dwdg, num, 1.0E-9),
                        d.name + ": dwave/dg at g = " + g[i] + " is " + dwdg + ", numerically " + num);

                map.invert();
                double dgdw = rate(map, wave[i]);
                double h = 1.0E-4 / dgdw;
                num = numericalRate(map, wave[i], h);
                assertTrue(
                        closeRel(dgdw, num, 1.0E-9),
                        d.name + ": dg/dwave at " + wave[i] + " m is " + dgdw + ", numerically " + num);
                map.invert();

                double beta = Math.atan(g[i]) + refGamma(d) + d.theta;
                assertTrue(
                        closeRel(dwdg * dgdw, 1.0, rateTol(beta)),
                        d.name + ": rates at g = " + g[i] + " are not reciprocal (product " + dwdg * dgdw + ")");
            }

            // Eq. (81) at the reference wavelength.
            map.invert();
            double dgdw = rate(map, d.waver);
            assertTrue(
                    closeRel(dgdw, eq81(d), rateTol(refGamma(d))),
                    d.name + ": dg/dwave at the reference wavelength is " + dgdw + ", eq. (81) gives " + eq81(d));
        }
    }

    /**
     * C's {@code check_constant_inverse}: with no grating order and no prism dispersion the inverse
     * sends every wavelength to one grism parameter and its rate is zero wherever it gives one,
     * while the forward rate is bad. The first two sets of parameters have n*sin(alpha) = +/-1, so
     * the diffracted ray grazes the grism; alpha = +/-pi/2 and n = 1 make that exact.
     */
    @Test
    void checkConstantInverse() {
        double[] alpha = {1.5707963267948966, -1.5707963267948966, 0.3046926540153975};
        double[] nr = {1.0, 1.0, 1.5};
        for (int k = 0; k < 3; k++) {
            GrismMap map = new GrismMap();
            map.setI("GrismM", 0);
            map.setD("GrismNR", nr[k]);
            map.setD("GrismAlpha", alpha[k]);
            map.setD("GrismG", 4.2E5);
            map.setD("GrismWaveR", 5.5E-7);
            String what = "no dispersion, n*sin(alpha) = " + nr[k] * Math.sin(alpha[k]);

            double[] wave = new double[5];
            for (int i = 0; i < 5; i++) {
                wave[i] = 5.5E-7 * (1.0 + 0.05 * (i - 2));
            }
            double[] g = map.tran1(5, wave, false);
            for (int i = 0; i < 5; i++) {
                assertTrue(g[i] != BAD && g[i] == g[0], what + ": wavelength " + wave[i] + " gives g = " + g[i]);
            }

            map.invert();
            for (int i = 0; i < 5; i++) {
                assertEquals(0.0, rate(map, wave[i]), 0.0, what + ": dg/dwave at " + wave[i] + " m");
            }
            map.invert();
            assertEquals(BAD, rate(map, g[0]), what + ": forward rate is not bad");
        }
    }

    /**
     * C's {@code check_simplify}: a GrismMap cancels with its own inverse, on either side, but not
     * with the inverse of one that differs only in its order, or in another attribute, including
     * a reference wavelength 9e-13 m longer; a ZoomMap rescaling the wavelength after a forward
     * GrismMap, or before an inverted one, is absorbed into it. Every simplified Mapping
     * transforms as the original does.
     */
    @Test
    void checkSimplify() {
        Disperser d = DISPERSERS[0];
        double[] g = sampleG(d);
        GrismMap g1 = makeGrismMap(d);
        double[] wave = g1.tran1(NG, g, true);

        // A GrismMap followed by its own inverse is a UnitMap.
        GrismMap g2 = inv(makeGrismMap(d));
        Mapping cm = new CmpMap(g1, g2, true);
        Mapping simp = cm.simplify();
        assertInstanceOf(UnitMap.class, simp, "GrismMap followed by its inverse");
        checkSameTransform(cm, simp, g, "GrismMap then its inverse");

        // The same with the inverse first.
        cm = new CmpMap(g2, g1, true);
        simp = cm.simplify();
        assertInstanceOf(UnitMap.class, simp, "inverse GrismMap followed by the GrismMap");
        checkSameTransform(cm, simp, wave, "inverse GrismMap then GrismMap");

        // GrismMaps that differ only in their order, or only in another attribute, are not
        // inverses of each other. The last has a reference wavelength 9e-13 m longer, which moves
        // every grism parameter by about 1e-6.
        String[] changes = {"GrismM=2", "GrismM=-1", "GrismG=4.6E5", "GrismTheta=0.1", "GrismWaveR=7.245209E-7"};
        for (String change : changes) {
            GrismMap other = makeGrismMap(d);
            other.set(change);
            other.invert();
            cm = new CmpMap(g1, other, true);
            simp = cm.simplify();
            String text = "GrismMap then inverse with " + change;
            assertFalse(simp instanceof UnitMap, text + " simplifies to a UnitMap");
            checkSameTransform(cm, simp, g, text);
        }

        // A ZoomMap rescaling the wavelength after a forward GrismMap, or before an inverse one,
        // is absorbed into the GrismMap's length attributes.
        ZoomMap zm = new ZoomMap(1, 1.0E10);
        cm = new CmpMap(g1, zm, true);
        simp = cm.simplify();
        assertInstanceOf(GrismMap.class, simp, "GrismMap then ZoomMap");
        checkSameTransform(cm, simp, g, "GrismMap then ZoomMap");

        GrismMap g3 = inv((GrismMap) g1.copy());
        ZoomMap zm2 = inv(new ZoomMap(1, 1.0E10));
        cm = new CmpMap(zm2, g3, true);
        simp = cm.simplify();
        assertInstanceOf(GrismMap.class, simp, "ZoomMap then inverse GrismMap");
        double[] ang = new double[NG];
        for (int i = 0; i < NG; i++) {
            ang[i] = wave[i] * 1.0E10;
        }
        checkSameTransform(cm, simp, ang, "ZoomMap then inverse GrismMap");
    }

    /**
     * C's {@code check_simplify_undefined}: a GrismMap that gives no values is not undone by its
     * inverse, since the two together give bad values for every input. The first has the default
     * attributes, and so no dispersion; the reference ray of the second is not diffracted.
     */
    @Test
    void checkSimplifyUndefined() {
        String[] settings = {"", "GrismG=3.0E6,GrismWaveR=5.0E-7"};
        double[] in = {0.1, 4.0E-7, 6.0E-7};
        for (String setting : settings) {
            GrismMap g1 = new GrismMap();
            if (!setting.isEmpty()) {
                g1.set(setting);
            }
            GrismMap g2 = inv((GrismMap) g1.copy());
            for (boolean after : new boolean[] {false, true}) {
                String what = "GrismMap \"" + setting + "\" " + (after ? "after" : "before") + " its inverse";
                Mapping cm = after ? new CmpMap(g2, g1, true) : new CmpMap(g1, g2, true);
                double[] out = cm.tran1(3, in, true);
                for (int k = 0; k < 3; k++) {
                    assertEquals(BAD, out[k], what + " gives a value at " + in[k]);
                }
                Mapping simp = cm.simplify();
                assertFalse(simp instanceof UnitMap, what + " simplifies to a UnitMap");
                checkSameTransform(cm, simp, in, "GrismMap with no values");
            }
        }
    }

    /**
     * C's {@code check_copy_equal_dump}: a copy is equal, one with a different GrismNR or Invert
     * attribute is not, and a GrismMap read back from its native dump is equal and transforms as
     * the original.
     */
    @Test
    void checkCopyEqualDump() {
        Disperser d = DISPERSERS[1];
        GrismMap map = makeGrismMap(d);
        double[] g = sampleG(d);

        GrismMap copy = (GrismMap) map.copy();
        assertTrue(map.astEqual(copy), "copy of a GrismMap is not equal");
        copy.setD("GrismNR", 1.5);
        assertFalse(map.astEqual(copy), "GrismMaps with different GrismNR are equal");
        copy = inv((GrismMap) map.copy());
        assertFalse(map.astEqual(copy), "a GrismMap equals its inverse");

        AstObject back = ChannelText.read(ChannelText.dump(map));
        assertInstanceOf(GrismMap.class, back);
        assertTrue(map.astEqual(back), "GrismMap read back from its dump is not equal");
        GrismMap backMap = (GrismMap) back;
        assertTrue(
                backMap.getI("GrismM") == d.m && backMap.getD("GrismWaveR") == d.waver,
                "GrismMap attributes not preserved by its dump");
        checkSameTransform(map, backMap, g, "GrismMap read back from its dump");
    }
}
