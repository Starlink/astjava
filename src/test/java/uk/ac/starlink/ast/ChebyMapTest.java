package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.PolyTerms.flat;
import static uk.ac.starlink.ast.PolyTerms.term;

import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_chebymap.rs}, which follows C's {@code testchebymap.c}.
 *
 * <p>Rust's terms are C's coefficient groups ({@link PolyTerms}); its {@code domain}, {@code
 * coeffs}, {@code forward_terms}/{@code inverse_terms} and {@code poly_tran} are {@link
 * ChebyMap#chebyDomain}, {@link PolyMap#polyCoeffs} and {@link ChebyMap#polyTran}. Its {@code
 * try_merge} tests become the simplification of the pair in a CmpMap, which reaches the same merge
 * (polymap.c {@code MapMerge}). Where the Rust constructor refuses arguments C accepts (no inputs
 * or no outputs, a longer bounds array) the test checks C's behaviour ({@code probes/chebymap_probe}
 * case {@code ctor_no_axes}); inverse coefficients without inverse bounds, which C would read
 * through a null pointer, are a {@link NullPointerException}, and a bounds array shorter than the
 * axes is {@code AST__DIMIN}, as jniast checks its arrays.
 */
class ChebyMapTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final double[] L1 = {-1.0};
    private static final double[] U1 = {1.0};

    /** A ChebyMap with the given forward terms and bounds and no inverse. */
    static ChebyMap cheby(int nin, int nout, double[] lbnd, double[] ubnd, double[]... fwd) {
        return new ChebyMap(nin, nout, fwd.length, flat(fwd), 0, null, lbnd, ubnd, null, null);
    }

    /** A ChebyMap with forward and inverse terms and bounds. */
    static ChebyMap cheby(
            int nin,
            int nout,
            double[][] fwd,
            double[][] inv,
            double[] lbndF,
            double[] ubndF,
            double[] lbndI,
            double[] ubndI) {
        return new ChebyMap(nin, nout, fwd.length, flat(fwd), inv.length, flat(inv), lbndF, ubndF, lbndI, ubndI);
    }

    private static double[] d(double... v) {
        return v;
    }

    private static double[][] terms(double[]... t) {
        return t;
    }

    private static double tran1(Mapping m, double x, boolean forward) {
        return m.tran1(1, d(x), forward)[0];
    }

    private static double[] tran1(Mapping m, double[] x, boolean forward) {
        return m.tran1(x.length, x, forward);
    }

    private static Mapping simplifiedPair(Mapping a, Mapping b) {
        return new CmpMap(a, b, true).simplify();
    }

    // ------------------------------------------------------------------
    // Construction and basic properties
    // ------------------------------------------------------------------

    @Test
    void chebymapDimensions() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.5, 1, 0));
        assertEquals(1, m.getNin());
        assertEquals(1, m.getNout());
        assertFalse(m.getInvert());
    }

    /** C accepts a ChebyMap with no inputs (Rust refuses it): probe case {@code ctor_no_axes}. */
    @Test
    void chebymapNinZeroAccepted() {
        ChebyMap m = new ChebyMap(0, 1, 0, null, 0, null, null, null, null, null);
        assertEquals(0, m.getNin());
        assertEquals(1, m.getNout());
    }

    /** C accepts a ChebyMap with no outputs, as it accepts a PolyMap with none (Rust refuses it). */
    @Test
    void chebymapNoutZeroAccepted() {
        ChebyMap m = new ChebyMap(1, 0, 0, null, 0, null, d(0.0), d(1.0), null, null);
        assertEquals(0, m.getNout());
    }

    /** A bounds array shorter than the axes is AST__DIMIN; a longer one is used as C uses it. */
    @Test
    void chebymapBadBoundsLenRejected() {
        double[] t = term(1.0, 1, 0);
        AstException e = assertThrows(
                AstException.class,
                () -> new ChebyMap(2, 1, 1, flat(term(1.0, 1, 0, 0)), 0, null, d(0.0), d(10.0, 1.0), null, null));
        assertEquals(AstException.AST__DIMIN, e.getStatus());
        assertEquals(
                "astChebyMap(ChebyMap): The lbnd_f array holds 1 values.\nThis should not be less than 2.",
                e.getMsgText());
        ChebyMap m = new ChebyMap(1, 1, 1, t, 0, null, d(0.0, 1.0), d(10.0), null, null);
        assertEquals(1.5, tran1(m, 0.0, true) + 0.5);
    }

    @Test
    void chebymapZeroWidthBoundsRejected() {
        AstException e = assertThrows(AstException.class, () -> cheby(1, 1, d(5.0), d(5.0), term(1.0, 1, 0)));
        assertEquals(AstException.AST__BADBX, e.getStatus());
        assertEquals("astInitChebyMap(ChebyMap): Input bounding box has zero width on input axis 1.", e.getMsgText());
        // Reversed bounds give a negative scale.
        assertNotNull(cheby(1, 1, d(10.0), d(0.0), term(1.0, 1, 0)));
    }

    @Test
    void chebymapInverseWithoutBoundsRejected() {
        double[] t = term(1.0, 1, 1);
        double[][] pairs = {null, null, {0.0}, null, null, {1.0}};
        for (int i = 0; i < pairs.length; i += 2) {
            double[] li = pairs[i];
            double[] ui = pairs[i + 1];
            NullPointerException e = assertThrows(
                    NullPointerException.class, () -> new ChebyMap(1, 1, 1, t, 1, t, d(0.0), d(1.0), li, ui));
            assertTrue(e.getMessage().startsWith(li == null ? "lbnd_i" : "ubnd_i"), e.getMessage());
        }
        // An empty inverse defines nothing, so it needs no box.
        assertNotNull(new ChebyMap(1, 1, 1, t, 0, new double[0], d(0.0), d(1.0), null, null));
        assertNotNull(new ChebyMap(1, 1, 1, t, 1, t, d(0.0), d(1.0), d(0.0), d(1.0)));
    }

    // ------------------------------------------------------------------
    // Evaluation
    // ------------------------------------------------------------------

    @Test
    void chebymap1dConstant() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.5, 1, 0));
        for (double v : tran1(m, d(0.0, 5.0, 10.0), true)) {
            assertEquals(1.5, v, 1e-12);
        }
    }

    /** 2.5 T0 - 2 T2 over [0, 1]: x' = 2x - 1. */
    @Test
    void chebymap1dQuadratic() {
        ChebyMap m = cheby(1, 1, d(0.0), d(1.0), term(2.5, 1, 0), term(-2.0, 1, 2));
        assertEquals(0.5, tran1(m, 0.0, true), 1e-12);
        assertEquals(4.5, tran1(m, 0.5, true), 1e-12);
        assertEquals(0.5, tran1(m, 1.0, true), 1e-12);
        assertEquals(3.5, tran1(m, 0.25, true), 1e-12);
    }

    @Test
    void chebymapOutOfBounds() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1));
        assertEquals(BAD, tran1(m, -0.1, true), "below lower bound should be BAD");
        assertEquals(BAD, tran1(m, 10.1, true), "above upper bound should be BAD");
        double[] edge = tran1(m, d(0.0, 10.0), true);
        assertNotEquals(BAD, edge[0], "at lower bound should not be BAD");
        assertNotEquals(BAD, edge[1], "at upper bound should not be BAD");
    }

    /** A bad or NaN input spoils only the output whose terms use it (chebymap.c PolyPowers). */
    @Test
    void chebymapBadValuePropagation() {
        ChebyMap m = cheby(2, 2, d(-10.0, -10.0), d(10.0, 10.0), term(1.0, 1, 1, 0), term(1.0, 2, 0, 1));
        double[][] out = m.tran2(1, d(BAD), d(3.0), true);
        assertEquals(BAD, out[0][0]);
        assertEquals(0.3, out[1][0], 1e-15);
        out = m.tran2(1, d(Double.NaN), d(3.0), true);
        assertEquals(BAD, out[0][0]);
        assertEquals(0.3, out[1][0], 1e-15);
    }

    /** 3 T1(x') T2(y') over [-1, 1] x [-1, 1]. */
    @Test
    void chebymap2dMixedPowers() {
        ChebyMap m = cheby(2, 1, d(-1.0, -1.0), d(1.0, 1.0), term(3.0, 1, 1, 2));
        assertEquals(-0.75, m.tranP(1, 2, new double[][] {{0.5}, {0.5}}, true, 1)[0][0], 1e-12);
        assertEquals(-3.0, m.tranP(1, 2, new double[][] {{1.0}, {0.0}}, true, 1)[0][0], 1e-12);
        assertEquals(0.0, m.tranP(1, 2, new double[][] {{0.0}, {0.0}}, true, 1)[0][0], 1e-12);
    }

    /** T1(x') over [0, 10] x [0, 20]: x' = 0.2x - 1. */
    @Test
    void chebymap2dNontrivialDomain() {
        ChebyMap m = cheby(2, 1, d(0.0, 0.0), d(10.0, 20.0), term(1.0, 1, 1, 0));
        assertEquals(0.0, m.tranP(1, 2, new double[][] {{5.0}, {10.0}}, true, 1)[0][0], 1e-12);
        assertEquals(1.0, m.tranP(1, 2, new double[][] {{10.0}, {10.0}}, true, 1)[0][0], 1e-12);
        assertEquals(-1.0, m.tranP(1, 2, new double[][] {{0.0}, {10.0}}, true, 1)[0][0], 1e-12);
    }

    /** Forward T1(x') over [0, 10]; inverse 5 T0 + 5 T1 over [-1, 1]. */
    private static ChebyMap roundTripMap() {
        return cheby(1, 1, terms(term(1.0, 1, 1)), terms(term(5.0, 1, 0), term(5.0, 1, 1)), d(0.0), d(10.0), L1, U1);
    }

    @Test
    void chebymapForwardInverseRoundtrip() {
        ChebyMap m = roundTripMap();
        double y = tran1(m, 5.0, true);
        assertEquals(0.0, y, 1e-12);
        assertEquals(5.0, tran1(m, y, false), 1e-12);
        y = tran1(m, 0.0, true);
        assertEquals(-1.0, y, 1e-12);
        assertEquals(0.0, tran1(m, y, false), 1e-12);
    }

    @Test
    void chebymapInvert() {
        ChebyMap m = roundTripMap();
        assertEquals(0.0, tran1(m, 5.0, true), 1e-12);
        m.invert();
        assertTrue(m.getInvert());
        assertEquals(5.0, tran1(m, 0.0, true), 1e-12);
    }

    @Test
    void chebymapNoInverseIsAnError() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1));
        assertFalse(m.getTranInverse());
        AstException e = assertThrows(AstException.class, () -> m.tran1(1, d(5.0), false));
        assertEquals(AstException.AST__TRNND, e.getStatus());
    }

    // ------------------------------------------------------------------
    // Domain
    // ------------------------------------------------------------------

    @Test
    void chebymapDomainAccessor() {
        ChebyMap m = cheby(1, 1, terms(term(1.0, 1, 1)), terms(term(1.0, 1, 1)), d(0.0), d(10.0), L1, U1);
        double[][] f = m.chebyDomain(true);
        assertArrayEquals(d(0.0), f[0]);
        assertArrayEquals(d(10.0), f[1]);
        double[][] i = m.chebyDomain(false);
        assertArrayEquals(d(-1.0), i[0]);
        assertArrayEquals(d(1.0), i[1]);
    }

    /**
     * A forward-only 2-D ChebyMap has no inverse box, so the inverse domain is found by MapBox from
     * the forward box; inverting it swaps the two domains (testchebymap.c errors 800-803). The
     * values are C's astChebyDomain (probe case {@code t_inverted_domain}).
     */
    @Test
    void chebymapDomainInvertedForwardOnly() {
        ChebyMap m =
                cheby(2, 2, d(0.0, -1.0), d(1.0, 2.0), term(1.0, 1, 1, 0), term(1.0, 2, 0, 1), term(0.25, 2, 1, 1));
        double[][] forwardBox = {{0.0, -1.0000000000000002}, {1.0, 2.0}};
        double[][] inverseBox = {{-1.0, -1.25}, {1.0, 1.25}};
        assertArrayEquals(forwardBox, m.chebyDomain(true));
        assertArrayEquals(inverseBox, m.chebyDomain(false));
        m.invert();
        assertArrayEquals(inverseBox, m.chebyDomain(true));
        assertArrayEquals(forwardBox, m.chebyDomain(false));
    }

    /** T3(x) = 4x^3 - 3x over [-1, 1]. */
    @Test
    void chebymapHigherOrderChebyshev() {
        ChebyMap m = cheby(1, 1, L1, U1, term(1.0, 1, 3));
        assertEquals(-1.0, tran1(m, 0.5, true), 1e-12);
        assertEquals(1.0, tran1(m, 1.0, true), 1e-12);
        assertEquals(0.0, tran1(m, 0.0, true), 1e-12);
    }

    // ------------------------------------------------------------------
    // Serialisation
    // ------------------------------------------------------------------

    private static ChebyMap readBack(ChebyMap m) {
        AstObject obj = ChannelText.read(ChannelText.dump(m));
        return assertInstanceOf(ChebyMap.class, obj);
    }

    @Test
    void chebymapSerialisationRoundtrip() {
        ChebyMap m = cheby(
                1,
                1,
                terms(term(2.5, 1, 0), term(-2.0, 1, 2)),
                terms(term(5.0, 1, 0), term(5.0, 1, 1)),
                d(0.0),
                d(1.0),
                L1,
                U1);
        ChebyMap m2 = readBack(m);
        double[] x = {0.0, 0.25, 0.5, 0.75, 1.0};
        double[] out1 = tran1(m, x, true);
        double[] out2 = tran1(m2, x, true);
        for (int i = 0; i < x.length; i++) {
            assertEquals(out1[i], out2[i], 1e-12, "fwd point " + i);
        }
        double[] y = {0.0, 0.5, -0.5};
        out1 = tran1(m, y, false);
        out2 = tran1(m2, y, false);
        for (int i = 0; i < y.length; i++) {
            assertEquals(out1[i], out2[i], 1e-12, "inv point " + i);
        }
    }

    @Test
    void chebymapSerialisationForwardOnly() {
        ChebyMap m = cheby(1, 1, d(-5.0), d(5.0), term(1.0, 1, 0), term(3.0, 1, 1));
        ChebyMap m2 = readBack(m);
        double[] x = {-5.0, 0.0, 5.0};
        double[] out1 = tran1(m, x, true);
        double[] out2 = tran1(m2, x, true);
        for (int i = 0; i < x.length; i++) {
            assertEquals(out1[i], out2[i], 1e-12, "point " + i);
        }
        double[][] box = m2.chebyDomain(true);
        assertArrayEquals(d(-5.0), box[0]);
        assertArrayEquals(d(5.0), box[1]);
    }

    @Test
    void chebymap2dSerialisationRoundtrip() {
        ChebyMap m =
                cheby(2, 2, d(0.0, 0.0), d(10.0, 20.0), term(1.0, 1, 1, 0), term(2.0, 2, 0, 1), term(0.5, 2, 1, 1));
        ChebyMap m2 = readBack(m);
        double[][] pts = {{5.0, 2.5}, {10.0, 15.0}};
        double[][] out1 = m.tranP(2, 2, pts, true, 2);
        double[][] out2 = m2.tranP(2, 2, pts, true, 2);
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) {
                assertEquals(out1[j][i], out2[j][i], 1e-12, "point " + i + " axis " + j);
            }
        }
    }

    @Test
    void chebymapSerialisationPreservesClass() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1));
        assertTrue(ChannelText.dump(m).contains("ChebyMap"), "native string should contain ChebyMap class name");
    }

    // ------------------------------------------------------------------
    // Rate
    // ------------------------------------------------------------------

    /** T1(x) over [-1, 1] is x: the rate is 1 at 0 and at 0.5. */
    @Test
    void chebymapRate() {
        ChebyMap m = cheby(1, 1, L1, U1, term(1.0, 1, 1));
        assertEquals(1.0, m.rate(d(0.0), 1, 1), 1e-6);
        assertEquals(1.0, m.rate(d(0.5), 1, 1), 1e-6);
    }

    // ------------------------------------------------------------------
    // Merging with neighbours (Rust try_merge, here the simplification of the pair)
    // ------------------------------------------------------------------

    private static ChebyMap quadraticWithInverse() {
        return cheby(
                1,
                1,
                terms(term(2.5, 1, 0), term(-2.0, 1, 2)),
                terms(term(5.0, 1, 0), term(5.0, 1, 1)),
                d(0.0),
                d(1.0),
                L1,
                U1);
    }

    private static <T extends Mapping> T inverted(T m) {
        m.invert();
        return m;
    }

    @Test
    void chebymapCancelsWithInverse() {
        ChebyMap m = quadraticWithInverse();
        Mapping s = simplifiedPair(m, inverted((ChebyMap) m.copy()));
        assertInstanceOf(UnitMap.class, s, "should cancel with its own inverse");
        assertEquals(1, s.getNin());
        assertEquals(1, s.getNout());
    }

    @Test
    void chebymapSameDirectionDoesNotCancel() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1), term(0.5, 1, 2));
        Mapping s = simplifiedPair(m, (Mapping) m.copy());
        assertFalse(s instanceof UnitMap, "same direction should not cancel");
    }

    @Test
    void chebymapDifferentMapsDoNotCancel() {
        ChebyMap m1 = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1), term(0.5, 1, 2));
        ChebyMap m2 = cheby(1, 1, d(0.0), d(10.0), term(2.0, 1, 1), term(0.5, 1, 2));
        assertFalse(simplifiedPair(m1, inverted(m2)) instanceof UnitMap, "different maps should not cancel");
    }

    @Test
    void chebymapDifferentBoundsDoNotCancel() {
        ChebyMap m1 = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1), term(0.5, 1, 2));
        ChebyMap m2 = cheby(1, 1, d(0.0), d(20.0), term(1.0, 1, 1), term(0.5, 1, 2));
        assertFalse(simplifiedPair(m1, inverted(m2)) instanceof UnitMap, "different bounds should not cancel");
    }

    @Test
    void chebymapParallelDoesNotMerge() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1), term(0.5, 1, 2));
        Mapping s = new CmpMap(m, inverted((ChebyMap) m.copy()), false).simplify();
        assertInstanceOf(CmpMap.class, s, "parallel should not merge");
    }

    @Test
    void chebymap2dCancelsWithInverse() {
        ChebyMap m = cheby(
                2,
                2,
                terms(term(1.0, 1, 1, 0), term(2.0, 2, 0, 1)),
                terms(term(1.0, 1, 1, 0), term(0.5, 2, 0, 1)),
                d(-1.0, -1.0),
                d(1.0, 1.0),
                d(-1.0, -2.0),
                d(1.0, 2.0));
        Mapping s = simplifiedPair(m, inverted((ChebyMap) m.copy()));
        assertInstanceOf(UnitMap.class, s);
        assertEquals(2, s.getNin());
        assertEquals(2, s.getNout());
        s = simplifiedPair(inverted((ChebyMap) m.copy()), m);
        assertInstanceOf(UnitMap.class, s);
        assertEquals(2, s.getNin());
    }

    /**
     * Identical forward transformations and boxes, inverse transformations with different
     * coefficient counts and maximum powers: the comparison ChebyMap inherits from PolyMap compares
     * them, so the pair stands.
     */
    @Test
    void chebymapDoesNotCancelWhenTheInverseShapesDiffer() {
        double[][] fwd = terms(term(2.0, 1, 2));
        ChebyMap a = cheby(1, 1, fwd, terms(term(0.5, 1, 1)), d(0.0), d(10.0), d(-5.0), d(5.0));
        ChebyMap b = cheby(1, 1, fwd, terms(term(0.5, 1, 1), term(0.3, 1, 2)), d(0.0), d(10.0), d(-5.0), d(5.0));
        assertFalse(simplifiedPair(a, inverted(b)) instanceof UnitMap);
    }

    /** As above, with the same inverse shapes and different inverse coefficient values. */
    @Test
    void chebymapDoesNotCancelWhenOnlyInverseCoefficientValuesDiffer() {
        double[][] fwd = terms(term(2.0, 1, 2));
        ChebyMap a = cheby(1, 1, fwd, terms(term(0.5, 1, 1)), d(0.0), d(10.0), d(-5.0), d(5.0));
        ChebyMap b = cheby(1, 1, fwd, terms(term(0.7, 1, 1)), d(0.0), d(10.0), d(-5.0), d(5.0));
        assertFalse(simplifiedPair(a, inverted(b)) instanceof UnitMap);
    }

    /**
     * A ChebyMap whose every term is linear reduces with its normalisation folded in: over [0, 10]
     * 2 T1(z) is 0.4x - 2 (testchebymap.c, the block after error 601).
     */
    @Test
    void aLinearChebymapReducesWithItsNormalisationFoldedIn() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(2.0, 1, 1));
        Mapping s = m.simplify();
        assertFalse(s instanceof ChebyMap, "a linear ChebyMap must be replaced");
        double[] x = {0.0, 1.0, 10.0};
        double[] ref = tran1(m, x, true);
        double[] simp = tran1(s, x, true);
        for (int i = 0; i < 3; i++) {
            assertEquals(ref[i], simp[i], 1.0e-10, "point " + i);
        }
        assertEquals(-2.0, ref[0], 1.0e-12);
        assertEquals(2.0, ref[2], 1.0e-12);
        double[] back = tran1(s, ref, false);
        for (int i = 0; i < 3; i++) {
            assertEquals(x[i], back[i], 1.0e-10, "point " + i);
        }
    }

    /** fx = 3 T1(x') + 0.5, fy = -T1(y') + 2 over [0, 10] x [-5, 5]: offsets accumulate. */
    @Test
    void aLinearChebymapAccumulatesEachOutputsConstantContributions() {
        ChebyMap m = cheby(
                2,
                2,
                d(0.0, -5.0),
                d(10.0, 5.0),
                term(3.0, 1, 1, 0),
                term(0.5, 1, 0, 0),
                term(-1.0, 2, 0, 1),
                term(2.0, 2, 0, 0));
        Mapping s = m.simplify();
        assertFalse(s instanceof ChebyMap, "a linear ChebyMap must be replaced");
        double[][] x = {{0.0, 10.0, 3.0, 7.5}, {-5.0, 5.0, 1.0, -2.0}};
        double[][] ref = m.tranP(4, 2, x, true, 2);
        double[][] simp = s.tranP(4, 2, x, true, 2);
        double[][] back = s.tranP(4, 2, ref, false, 2);
        for (int i = 0; i < 4; i++) {
            for (int a = 0; a < 2; a++) {
                assertEquals(ref[a][i], simp[a][i], 1.0e-10, "point " + i + " axis " + (a + 1));
                assertEquals(x[a][i], back[a][i], 1.0e-9, "point " + i + " axis " + (a + 1));
            }
        }
    }

    // ------------------------------------------------------------------
    // testchebymap.c, in its order; assertion messages carry C's error numbers
    // ------------------------------------------------------------------

    private static final double[] C_COEFFS_1 = {1.5, 1.0, 0.0, -1.0, 1.0, 2.0, 2.0, 1.0, 3.0, 1.3, 1.0, 4.0};
    private static final double[] C_COEFFS_2 = {1.0, 1.0, 0.0, -2.0, 1.0, 1.0};
    private static final double[] C_COEFFS_3 = {
        1.0, 1.0, 0.0, 0.0, -2.0, 1.0, 1.0, 2.0, 1.0, 1.0, 0.0, 1.0, 1.5, 2.0, 0.0, 0.0, -2.5, 2.0, 1.0, 2.0
    };
    private static final double[] C_COEFFS_4 = {
        1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0, 1.0, 2.0, 1.0, 0.0, -1.0, 2.0, 0.0, 1.0
    };

    /** A forward-only ChebyMap whose inverse box is given too, as testchebymap.c builds them. */
    private static ChebyMap cChebymap(int nin, double[] cofs, int ncoeff, double[] lbnd, double[] ubnd) {
        return new ChebyMap(nin, nin, ncoeff, cofs, 0, null, lbnd, ubnd, lbnd, ubnd);
    }

    private static ChebyMap cChebymap(int nin, double[] cofs, double[] lbnd, double[] ubnd) {
        return cChebymap(nin, cofs, cofs.length / (2 + nin), lbnd, ubnd);
    }

    @Test
    void c1dEvaluation() {
        double[] xin = {-1.0, -0.5, 0.0, 0.5, 1.0};
        for (double v : tran1(cChebymap(1, C_COEFFS_1, 1, L1, U1), xin, true)) {
            assertEquals(1.5, v, "Error 0");
        }
        double[] out = tran1(cChebymap(1, C_COEFFS_1, 2, L1, U1), xin, true);
        for (int i = 0; i < 5; i++) {
            double x = xin[i];
            assertEquals(2.5 - 2.0 * x * x, out[i], "Error 1");
        }
        out = tran1(cChebymap(1, C_COEFFS_1, 3, L1, U1), xin, true);
        for (int i = 0; i < 5; i++) {
            double x = xin[i];
            assertEquals(2.5 - 6.0 * x - 2.0 * x * x + 8.0 * x * x * x, out[i], "Error 2");
        }
        ChebyMap cm = cChebymap(1, C_COEFFS_1, 4, L1, U1);
        out = tran1(cm, xin, true);
        for (int i = 0; i < 5; i++) {
            double x = xin[i];
            double[] w = {1.0, x, 0.0, 0.0, 0.0};
            for (int j = 2; j < 5; j++) {
                w[j] = 2.0 * x * w[j - 1] - w[j - 2];
            }
            assertEquals(1.5 * w[0] - 1.0 * w[2] + 2.0 * w[3] + 1.3 * w[4], out[i], "Error 3");
        }
        assertEquals(0, cm.getI("IterInverse"), "Error 4");
    }

    /** The inverse of 1 - 2x over [-1, 1]: its box is [-1, 3], over which it is -T1. */
    @Test
    void c1dPolyTran() {
        ChebyMap cm = cChebymap(1, C_COEFFS_2, L1, U1);
        ChebyMap cm2 = assertInstanceOf(ChebyMap.class, cm.polyTran(false, 0.01, 0.01, 5, L1, U1), "Error 5");
        double[] xin = {-1.0, -0.5, 0.0, 0.5, 1.0};
        double[] xrec = tran1(cm2, tran1(cm2, xin, true), false);
        for (int i = 0; i < 5; i++) {
            assertTrue(Math.abs(xrec[i] - xin[i]) <= 1.0e-3 * Math.abs(xin[i]), "Error 6");
        }
        double[][] dom = cm2.chebyDomain(false);
        assertEquals(-1.0, dom[0][0], "Error 501");
        assertEquals(3.0, dom[1][0], "Error 502");
        double[] cofs = cm2.polyCoeffs(false);
        assertEquals(1, cofs.length / 3, "Error 503");
        assertEquals(-1.0, cofs[0], 1.0e-10, "Error 504");
        assertEquals(1.0, cofs[1], 1.0e-10, "Error 505");
        assertEquals(1.0, cofs[2], 1.0e-10, "Error 506");
    }

    /** The inverse of a quartic fitted over part of a wider domain; it copies and dumps equal. */
    @Test
    void c1dPolyTranWide() {
        ChebyMap cm = cChebymap(1, C_COEFFS_1, d(-100.0), d(100.0));
        ChebyMap cm2 =
                assertInstanceOf(ChebyMap.class, cm.polyTran(false, 0.01, 0.01, 10, d(-5.0), d(50.0)), "Error 7");
        double[] xin = {0.0, 10.0, 20.0, 30.0, 40.0};
        double[] xrec = tran1(cm2, tran1(cm2, xin, true), false);
        for (int i = 0; i < 5; i++) {
            assertEquals(xin[i], xrec[i], 0.01, "Error 8");
        }
        ChebyMap cm3 = (ChebyMap) cm2.copy();
        assertTrue(cm2.astEqual(cm3), "Error 9");
        assertTrue(readBack(cm2).astEqual(cm2), "Error -3");
    }

    /** fx = T1(x') + T1(y'), fy = T1(x') - T1(y') over [-1, 1]. */
    @Test
    void c2dPolyTranUnitDomain() {
        double[] l = {-1.0, -1.0};
        double[] u = {1.0, 1.0};
        ChebyMap cm = cChebymap(2, C_COEFFS_4, l, u);
        assertInstanceOf(UnitMap.class, simplifiedPair(cm, inverted((ChebyMap) cm.copy())), "Error 1000");
        double[] xin = {0.5, 0.0, -0.5, 0.0};
        double[] yin = {0.0, 0.5, 0.0, -0.5};
        double[][] out = cm.tran2(4, xin, yin, true);
        for (int i = 0; i < 4; i++) {
            double xv = xin[i] + yin[i];
            double yv = xin[i] - yin[i];
            assertTrue(
                    Math.abs(out[0][i] - xv) <= 1.0e-6 * Math.abs(xv)
                            && Math.abs(out[1][i] - yv) <= 1.0e-6 * Math.abs(yv),
                    "Error 101");
        }
        ChebyMap cm2 = assertInstanceOf(ChebyMap.class, cm.polyTran(false, 0.01, 0.01, 10, l, u), "Error 102");
        double[][] rec = cm2.tran2(4, out[0], out[1], false);
        for (int i = 0; i < 4; i++) {
            assertTrue(Math.abs(rec[0][i] - xin[i]) <= 0.01 && Math.abs(rec[1][i] - yin[i]) <= 0.01, "Error 103");
        }
        double[] cofs = cm2.polyCoeffs(false);
        assertEquals(4, cofs.length / 4, "Error 104");
        for (int i = 0; i < 16; i++) {
            assertEquals(C_COEFFS_4[i], cofs[i], 0.01, "Error 105");
        }
        double[][] dom = cm2.chebyDomain(false);
        assertArrayEquals(d(-2.0, -2.0), dom[0], "Error 106-107");
        assertArrayEquals(d(2.0, 2.0), dom[1], "Error 108-109");
    }

    /** A 2-D ChebyMap over [0, 10], a fit of its inverse over [4, 6], and the domains of both. */
    @Test
    // Errors 18 and 19 compare with C's literals, written to more digits than a double holds.
    @SuppressWarnings("FloatingPointLiteralPrecision")
    void c2dPolyTranNonunitDomain() {
        double[] l = {0.0, 0.0};
        double[] u = {10.0, 10.0};
        ChebyMap cm = cChebymap(2, C_COEFFS_3, l, u);
        double[] xin = {0.0, 2.0, 6.0, 10.0};
        double[] yin = {2.0, 5.0, 8.0, 0.0};
        double[][] out = cm.tran2(4, xin, yin, true);
        for (int i = 0; i < 4; i++) {
            double xi = 2.0 * (xin[i] - l[0]) / (u[0] - l[0]) - 1.0;
            double yi = 2.0 * (yin[i] - l[1]) / (u[1] - l[1]) - 1.0;
            double xv = 1.0 - 2.0 * xi * (2.0 * yi * yi - 1.0) + yi;
            double yv = 1.5 - 2.5 * xi * (2.0 * yi * yi - 1.0);
            assertTrue(
                    Math.abs(out[0][i] - xv) <= 1.0e-6 * Math.abs(xv)
                            && Math.abs(out[1][i] - yv) <= 1.0e-6 * Math.abs(yv),
                    "Error 10");
        }
        ChebyMap cm2 = assertInstanceOf(
                ChebyMap.class, cm.polyTran(false, 0.01, 0.01, 10, d(4.0, 4.0), d(6.0, 6.0)), "Error 11");
        double[] x2 = {4.0, 4.5, 5.0, 5.5};
        double[] y2 = {6.0, 5.5, 5.0, 4.5};
        double[][] fwd = cm2.tran2(4, x2, y2, true);
        double[][] rec = cm2.tran2(4, fwd[0], fwd[1], false);
        for (int i = 0; i < 4; i++) {
            assertTrue(Math.abs(rec[0][i] - x2[i]) <= 0.01 && Math.abs(rec[1][i] - y2[i]) <= 0.01, "Error 12");
        }
        double[] f = cm2.polyCoeffs(true);
        assertEquals(5, f.length / 4, "Error 13-14");
        assertArrayEquals(C_COEFFS_3, f, "Error 15");
        double[] inv = cm2.polyCoeffs(false);
        assertEquals(9, inv.length / 4, "Error 16-17");
        assertEquals(5.0000000000000018, inv[0], 1.0e-6, "Error 18");
        assertEquals(0.35096188953505458, inv[12], 1.0e-6, "Error 19");
        assertEquals(2.0, inv[14], "Error 20");
        double[][] dom = cm.chebyDomain(true);
        assertArrayEquals(l, dom[0], "Error 21-22");
        assertArrayEquals(u, dom[1], "Error 23-24");
        dom = cm.chebyDomain(false);
        assertArrayEquals(d(-2.0, -1.0), dom[0], "Error 25-26");
        assertArrayEquals(d(4.0, 4.0), dom[1], "Error 27-28");
        dom = cm2.chebyDomain(true);
        assertArrayEquals(l, dom[0], "Error 29-30");
        assertArrayEquals(u, dom[1], "Error 31-32");
        dom = cm2.chebyDomain(false);
        assertEquals(0.432, dom[0][0], 1.0e-6, "Error 33");
        assertEquals(1.000816, dom[0][1], 1.0e-6, "Error 34");
        assertEquals(1.568, dom[1][0], 1.0e-6, "Error 35");
        assertEquals(1.9991836, dom[1][1], 1.0e-6, "Error 36");
    }

    /**
     * polyTran on a ChebyMap: more than two axes is refused with AST__BADNI with or without a box,
     * and a descending box is sampled in ascending order (Rust {@code c_poly_tran_tests_3001_3004},
     * C 3001-3004, chebymap.c {@code PolyTran} since {@code 383732af} and {@code f0ca6396}).
     */
    @Test
    void cPolyTranTests30013004() {
        double[] cofs3 = {
            1.0, 1, 1, 0, 0,
            1.0, 2, 0, 1, 0,
            1.0, 3, 0, 0, 1
        };
        double[] lb3 = {-1.0, -1.0, -1.0};
        double[] ub3 = {1.0, 1.0, 1.0};
        ChebyMap cm = new ChebyMap(3, 3, 3, cofs3, 0, null, lb3, ub3, null, null);
        AstException e =
                assertThrows(AstException.class, () -> cm.polyTran(false, 1.0e-8, 1.0e-6, 4, lb3, ub3), "Error 3001");
        assertEquals(AstException.AST__BADNI, e.getStatus(), "Error 3001");
        e = assertThrows(AstException.class, () -> cm.polyTran(false, 1.0e-8, 1.0e-6, 4, null, null), "Error 3002");
        assertEquals(AstException.AST__BADNI, e.getStatus(), "Error 3002");

        // y = 2 T1(z) over [10, 0] is y = 2 - 0.4x, so its inverse maps y = 1 to x = 2.5.
        ChebyMap desc = new ChebyMap(1, 1, 1, new double[] {2.0, 1, 1}, 0, null, d(10.0), d(0.0), null, null);
        PolyMap pm = assertInstanceOf(PolyMap.class, desc.polyTran(false, 1.0e-8, 1.0e-6, 3, null, null), "Error 3003");
        assertEquals(2.5, pm.tran1(1, d(1.0), false)[0], 1.0e-6, "Error 3004");
    }

    /**
     * polyCoeffs gives the coefficients of the ChebyMap as it stands, so an inverted ChebyMap's
     * forward coefficients are those it was created with for the inverse, as C's astPolyCoeffs gives
     * them.
     */
    @Test
    void coeffsFollowInversionLikeC() {
        double[][] fwd = terms(term(1.5, 1, 1, 0), term(2.5, 1, 0, 2));
        double[][] inv = terms(term(3.0, 1, 1), term(4.0, 2, 0));
        ChebyMap map = cheby(2, 1, fwd, inv, d(-1.0, -2.0), d(1.0, 2.0), d(0.0), d(5.0));
        assertArrayEquals(flat(fwd), map.polyCoeffs(true));
        assertArrayEquals(flat(inv), map.polyCoeffs(false));
        map.invert();
        assertArrayEquals(flat(inv), map.polyCoeffs(true));
        assertArrayEquals(flat(fwd), map.polyCoeffs(false));
    }

    // ------------------------------------------------------------------
    // Java: the loader and the API
    // ------------------------------------------------------------------

    /** A ChebyMap is a PolyMap, as C's astIsAPolyMap says (probe case {@code isa}). */
    @Test
    void aChebyMapIsAPolyMap() {
        Mapping m = cheby(1, 1, L1, U1, term(1.0, 1, 1));
        assertInstanceOf(PolyMap.class, m);
        assertEquals("ChebyMap", m.getC("Class"));
    }

    /** A fit is made in a copy, which gets its own inverse box; the ChebyMap fitted keeps none. */
    @Test
    void aFitLeavesTheChebyMapFittedAlone() {
        ChebyMap cm = cChebymap(1, C_COEFFS_2, L1, U1);
        ChebyMap copy = (ChebyMap) cm.copy();
        ChebyMap fit = (ChebyMap) cm.polyTran(false, 0.01, 0.01, 5, L1, U1);
        assertNotNull(fit);
        assertEquals(0, cm.polyCoeffs(false).length);
        assertTrue(cm.astEqual(copy));
        assertFalse(cm.astEqual(fit));
        assertEquals(3.0, fit.chebyDomain(false)[1][0]);
    }
}
