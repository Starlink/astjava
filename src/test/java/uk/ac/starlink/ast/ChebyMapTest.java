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

import java.util.Arrays;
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
 * case {@code ctor_no_axes}); a bounds array shorter than the axes is {@code AST__DIMIN}, as jniast
 * checks its arrays. The tests numbered as C's {@code testchebymap.c} checks (610 to 815, the
 * bounding boxes and the iterative inverse) are translated from C, through Rust.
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

    /**
     * C's astInitChebyMap requires lbnd_i and ubnd_i whenever there are inverse coefficients,
     * reporting AST__NOBOX without them: there is no box to scale the inverse's inputs into.
     */
    @Test
    void chebymapInverseWithoutBoundsRejected() {
        double[] t = term(1.0, 1, 1);
        double[][] pairs = {null, null, {0.0}, null, null, {1.0}};
        for (int i = 0; i < pairs.length; i += 2) {
            double[] li = pairs[i];
            double[] ui = pairs[i + 1];
            AstException e =
                    assertThrows(AstException.class, () -> new ChebyMap(1, 1, 1, t, 1, t, d(0.0), d(1.0), li, ui));
            assertEquals(AstException.AST__NOBOX, e.getStatus());
            assertEquals(
                    "astInitChebyMap(ChebyMap): No output bounding box supplied, but the inverse transformation is"
                            + " defined.",
                    e.getMsgText());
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

    /**
     * No inverse coefficients: a square ChebyMap iterates on its forward transformation (C Error
     * 4); T1(x') over [0, 10] is 0.2x - 1, so y = 0 comes from x = 5.
     */
    @Test
    void aForwardOnlySquareChebymapHasAnIterativeInverse() {
        ChebyMap m = cheby(1, 1, d(0.0), d(10.0), term(1.0, 1, 1));
        assertTrue(m.getIterInverse(), "Error 4");
        assertFalse(m.testIterInverse());
        assertTrue(m.getTranInverse());
        assertEquals(5.0, tran1(m, 0.0, false), 1e-12);
    }

    /** A rectangular ChebyMap has no inverse; C's base Transform raises AST__TRNND. */
    @Test
    void aRectangularChebymapHasNoInverse() {
        ChebyMap m = cheby(2, 1, d(0.0, 0.0), d(10.0, 10.0), term(1.0, 1, 1, 0));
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
        // C: a forward-only square ChebyMap has an iterative inverse by default (since dad380be).
        assertEquals(1, cm.getI("IterInverse"), "Error 4");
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

    // ------------------------------------------------------------------
    // testchebymap.c: bounding boxes (610-622) and the iterative inverse (700-815)
    // ------------------------------------------------------------------

    private static final double[] LO = {0.0, -3.0, 10.0};
    private static final double[] HI = {10.0, 5.0, 12.0};
    private static final double[] LINEAR = {2.0, 1, 1};

    /** C's {@code inverse_near}: a bad or non-finite value, or one further than {@code tol}, fails. */
    private static void assertNear(double got, double want, double tol, int code) {
        assertTrue(
                got != BAD && Double.isFinite(got) && Math.abs(got - want) <= tol,
                "Inverse test " + code + ": got " + got + ", expected " + want);
    }

    private static ChebyMap fwdOnly(int nin, double[] cofs, double[] lbnd, double[] ubnd) {
        return new ChebyMap(nin, nin, cofs.length / (nin + 2), cofs, 0, null, lbnd, ubnd, null, null);
    }

    private static double[] first(double[] v, int n) {
        return Arrays.copyOf(v, n);
    }

    /** A box is required for each direction that has coefficients, and only then (C 610-613). */
    @Test
    void cBoxRequiredOnlyWithCoefficients610613() {
        double[] box = {1.0, 1, 1};
        AstException e = assertThrows(
                AstException.class, () -> new ChebyMap(1, 1, 1, box, 0, null, null, d(1.0), null, null), "Error 610");
        assertEquals(AstException.AST__NOBOX, e.getStatus(), "Error 610");
        assertEquals(
                "astInitChebyMap(ChebyMap): No input bounding box supplied, but the forward transformation is"
                        + " defined.",
                e.getMsgText());
        e = assertThrows(
                AstException.class, () -> new ChebyMap(1, 1, 1, box, 0, null, d(-1.0), null, null, null), "Error 611");
        assertEquals(AstException.AST__NOBOX, e.getStatus(), "Error 611");
        e = assertThrows(
                AstException.class, () -> new ChebyMap(1, 1, 0, null, 1, box, null, null, null, d(1.0)), "Error 612");
        assertEquals(AstException.AST__NOBOX, e.getStatus(), "Error 612");
        assertNotNull(new ChebyMap(1, 1, 1, box, 0, null, d(-1.0), d(1.0), null, null), "Error 613");
    }

    /**
     * The bounds chebyDomain reports evaluate without bad values, and polyTran without bounds can
     * sample at them: the box [0.1, 1.3] reconstructs an upper bound one ulp outside the
     * evaluator's range (C 620-622).
     */
    @Test
    void cDomainBoundsAreEvaluable620622() {
        ChebyMap cm = fwdOnly(1, d(1.0, 1, 1), d(0.1), d(1.3));
        double[][] dom = cm.chebyDomain(true);
        double[] xout = tran1(cm, d(dom[0][0], dom[1][0]), true);
        assertTrue(xout[0] != BAD && xout[1] != BAD, "Error 620");
        assertTrue(Math.abs(dom[0][0] - 0.1) <= 1e-12 && Math.abs(dom[1][0] - 1.3) <= 1e-12, "Error 621");
        assertNotNull(cm.polyTran(false, 1e-8, 1e-6, 6, null, null), "Error 622");
    }

    /**
     * A forward-only square ChebyMap has an iterative inverse by default, which IterInverse turns
     * off and clearing restores, and which inversion swaps into the forward direction (C 700-706).
     */
    @Test
    void cIterativeInverseIsTheDefault700706() {
        ChebyMap cm = fwdOnly(1, LINEAR, first(LO, 1), first(HI, 1));
        assertTrue(cm.getTranInverse() && cm.getIterInverse() && !cm.testIterInverse(), "Error 700");
        double[] u = {-2.0, -1.6, 2.0};
        double[] xr = tran1(cm, u, false);
        assertNear(xr[0], 0.0, 1e-12, 701);
        assertNear(xr[1], 1.0, 1e-12, 702);
        assertNear(xr[2], 10.0, 1e-12, 703);
        cm.setIterInverse(false);
        assertTrue(!cm.getTranInverse() && !cm.getIterInverse(), "Error 704");
        cm.clearIterInverse();
        assertTrue(cm.getTranInverse() && !cm.testIterInverse(), "Error 705");
        cm.invert();
        assertNear(tran1(cm, u, true)[1], 1.0, 1e-12, 706);
    }

    /**
     * A quadratic's inverse against targets sampled independently of the forward transformation;
     * targets outside the range, bad, NaN and infinite are bad; exhausting the iterations is bad too
     * (C 710-714).
     */
    @Test
    void cQuadraticInverse710714() {
        ChebyMap cm = fwdOnly(1, d(1.0, 1, 1, 0.125, 1, 2), first(LO, 1), first(HI, 1));
        cm.set("IterInverse=1,NiterInverse=20,TolInverse=1e-12");
        double[] u = new double[101];
        double[] x = new double[101];
        for (int i = 0; i <= 100; i++) {
            u[i] = -0.875 + 2.0 * i / 100.0;
            x[i] = 5.0 * (1.0 + 2.0 * (u[i] + 0.125) / (1.0 + Math.sqrt(1.0 + u[i] + 0.125)));
        }
        double[] xr = tran1(cm, u, false);
        double[] v = tran1(cm, x, true);
        for (int i = 0; i <= 100; i++) {
            assertNear(xr[i], x[i], 1e-10, 710);
            assertNear(v[i], u[i], 1e-12, 711);
        }
        xr = tran1(cm, d(-1.0, 2.0, BAD, Double.NaN, Double.POSITIVE_INFINITY, -0.125), false);
        for (int i = 0; i < 5; i++) {
            assertEquals(BAD, xr[i], "Error 712");
        }
        assertNear(xr[5], 5.0, 1e-10, 713);
        cm.set("NiterInverse=1");
        assertEquals(BAD, tran1(cm, 0.3, false), "Error 714");
    }

    /** Two polynomial shears with a unique analytic inverse, as one ChebyMap (C 720-724). */
    @Test
    void cTwoShearsInverse720724() {
        double a = 0.125;
        double b = 0.0625;
        double[] coeffs = {
            1.0,
            1,
            1,
            0,
            a,
            1,
            0,
            3,
            1.0,
            2,
            0,
            1,
            b,
            2,
            2,
            0,
            4.0 * a * b,
            2,
            1,
            3,
            a * a * b,
            2,
            0,
            6,
            a * a * b,
            2,
            0,
            0
        };
        ChebyMap cm = fwdOnly(2, coeffs, first(LO, 2), first(HI, 2));
        cm.set("IterInverse=1,NiterInverse=30,TolInverse=1e-12");
        int n = 21 * 21;
        double[] x = new double[n];
        double[] y = new double[n];
        double[] u = new double[n];
        double[] v = new double[n];
        int k = 0;
        for (int i = 0; i <= 20; i++) {
            for (int j = 0; j <= 20; j++, k++) {
                double z = -1.0 + i / 10.0;
                double w = -1.0 + j / 10.0;
                x[k] = 5.0 * (z + 1.0);
                y[k] = 4.0 * (w + 1.0) - 3.0;
                u[k] = z + a * (4.0 * w * w * w - 3.0 * w);
                v[k] = w + b * (2.0 * u[k] * u[k] - 1.0);
            }
        }
        double[][] r = cm.tran2(n, x, y, true);
        for (int i = 0; i < n; i++) {
            assertNear(r[0][i], u[i], 1e-12, 720);
            assertNear(r[1][i], v[i], 1e-12, 721);
        }
        r = cm.tran2(n, u, v, false);
        for (int i = 0; i < n; i++) {
            double w = v[i] - b * (2.0 * u[i] * u[i] - 1.0);
            double z = u[i] - a * (4.0 * w * w * w - 3.0 * w);
            assertNear(r[0][i], 5.0 * (z + 1.0), 1e-10, 722);
            assertNear(r[1][i], 4.0 * (w + 1.0) - 3.0, 1e-10, 723);
        }
        r = cm.tran2(1, d(4.0), d(2.0), false);
        assertTrue(r[0][0] == BAD && r[1][0] == BAD, "Error 724");
    }

    /** A monotonic cubic whose centre linearisation overshoots the box (C 730). */
    @Test
    void cMonotonicCubicInverse730() {
        ChebyMap cm = fwdOnly(1, d(1.0, 1, 1, 0.25, 1, 3), first(LO, 1), first(HI, 1));
        cm.set("NiterInverse=30,TolInverse=1e-12");
        double[] u = new double[101];
        double[] x = new double[101];
        for (int i = 0; i <= 100; i++) {
            double z = -1.0 + i / 50.0;
            u[i] = z * z * z + 0.25 * z;
            x[i] = 5.0 * (z + 1.0);
        }
        double[] xr = tran1(cm, u, false);
        for (int i = 0; i <= 100; i++) {
            assertNear(xr[i], x[i], 1e-10, 730);
        }
    }

    /** A constant forward map accepts an exact solution and rejects any other target (C 740-741). */
    @Test
    void cConstantForwardMap740741() {
        ChebyMap cm = fwdOnly(1, d(7.0, 1, 0), first(LO, 1), first(HI, 1));
        double[] xr = tran1(cm, d(7.0, 8.0), false);
        assertNear(xr[0], 5.0, 1e-12, 740);
        assertEquals(BAD, xr[1], "Error 741");
    }

    /** Explicit inverse coefficients are preferred until iteration is set (C 750-753). */
    @Test
    void cExplicitInversePreferred750753() {
        ChebyMap cm =
                new ChebyMap(1, 1, 1, LINEAR, 1, d(42.0, 1, 0), first(LO, 1), first(HI, 1), first(LO, 1), first(HI, 1));
        assertFalse(cm.getIterInverse(), "Error 750");
        assertNear(tran1(cm, 0.0, false), 42.0, 0.0, 751);
        cm.setIterInverse(true);
        assertNear(tran1(cm, 0.0, false), 5.0, 1e-12, 752);
        cm.clearIterInverse();
        assertNear(tran1(cm, 0.0, false), 42.0, 0.0, 753);
    }

    /**
     * Three dimensions, one domain far from zero; dyadic samples keep the reference coordinates
     * representable on the translated axis (C 760-761).
     */
    @Test
    void cThreeDimensionsWithAFarDomain760761() {
        double[] coeffs = {
            1.0, 1, 1, 0, 0, 0.125, 1, 0, 2, 0,
            1.0, 2, 0, 1, 0, 0.125, 2, 0, 0, 3,
            1.0, 3, 0, 0, 1
        };
        ChebyMap cm = fwdOnly(3, coeffs, d(0.0, -3.0, 1e9), d(10.0, 5.0, 1e9 + 16.0));
        cm.set("NiterInverse=20,TolInverse=1e-12");
        double[][] input = new double[3][125];
        double[][] output = new double[3][125];
        int k = 0;
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                for (int l = 0; l < 5; l++, k++) {
                    double z = -1.0 + 0.5 * i;
                    double w = -1.0 + 0.5 * j;
                    double t = -1.0 + 0.5 * l;
                    input[0][k] = 5.0 * (z + 1.0);
                    input[1][k] = 4.0 * (w + 1.0) - 3.0;
                    input[2][k] = 1e9 + 8.0 * (t + 1.0);
                    output[0][k] = z + 0.125 * (2.0 * w * w - 1.0);
                    output[1][k] = w + 0.125 * (4.0 * t * t * t - 3.0 * t);
                    output[2][k] = t;
                }
            }
        }
        double[][] r = cm.tranP(125, 3, input, true, 3);
        for (int c = 0; c < 3; c++) {
            for (int i = 0; i < 125; i++) {
                assertNear(r[c][i], output[c][i], 1e-12, 760);
            }
        }
        r = cm.tranP(125, 3, output, false, 3);
        for (int c = 0; c < 3; c++) {
            for (int i = 0; i < 125; i++) {
                assertNear(r[c][i], input[c][i], 1e-10, 761);
            }
        }
    }

    /** Branch selection is local; any root returned reproduces the target (C 770-772). */
    @Test
    void cAnyReturnedRootReproducesTheTarget770772() {
        ChebyMap cm = fwdOnly(1, d(1.0, 1, 1, 1.0, 1, 2), first(LO, 1), first(HI, 1));
        cm.set("NiterInverse=30,TolInverse=1e-12");
        double[] u = {-1.0, -0.875, -1.25};
        double[] xr = tran1(cm, u, false);
        double[] v = tran1(cm, first(xr, 2), true);
        assertNear(v[0], u[0], 1e-11, 770);
        assertNear(v[1], u[1], 1e-11, 771);
        assertEquals(BAD, xr[2], "Error 772");
    }

    /**
     * Reconstructing an endpoint from the scale and offset can round just outside the forward
     * domain; the inverse finds the adjacent valid value (C 775-776).
     */
    @Test
    void cEndpointRoundingOutsideTheDomain775776() {
        double blo = -45.701777348010886;
        double bhi = -40.27813046921121;
        ChebyMap cm = fwdOnly(1, LINEAR, d(blo), d(bhi));
        cm.set("NiterInverse=20,TolInverse=1e-12");
        double[] xr = tran1(cm, d(-2.0, 2.0), false);
        assertNear(xr[0], blo, 1e-11, 775);
        assertNear(xr[1], bhi, 1e-11, 776);
    }

    /** Unsupported configurations never advertise an iterative inverse (C 780-783). */
    @Test
    void cUnsupportedConfigurationsHaveNoIterativeInverse780783() {
        ChebyMap rect = new ChebyMap(2, 1, 1, d(1.0, 1, 1, 0), 0, null, first(LO, 2), first(HI, 2), null, null);
        assertTrue(!rect.getIterInverse() && !rect.getTranInverse(), "Error 780");
        AstException e = assertThrows(AstException.class, () -> rect.setIterInverse(true));
        assertEquals(AstException.AST__ATTIN, e.getStatus(), "Error 781");

        ChebyMap inv = new ChebyMap(1, 1, 0, null, 1, LINEAR, null, null, first(LO, 1), first(HI, 1));
        assertTrue(!inv.getIterInverse() && !inv.getTranForward(), "Error 782");
        e = assertThrows(AstException.class, () -> inv.setIterInverse(true));
        assertEquals(AstException.AST__ATTIN, e.getStatus(), "Error 783");
    }

    /**
     * Earlier versions allowed IterInverse to be set on an inverse-only ChebyMap, so dumps recording
     * that exist; they load, the recorded value having no effect (C 784-788).
     */
    @Test
    void cLegacyInverseOnlyDumpWithIterInv784788() {
        ChebyMap cm = assertInstanceOf(
                ChebyMap.class,
                ChannelText.read(" Begin ChebyMap\n Nin = 1\n IsA Mapping\n MPI1 = 1\n NCI1 = 1\n CI1 = 1\n"
                        + " PI1 = 1\n IterInv = 1\n IsA PolyMap\n ISCL1 = 0.1\n IOFF1 = 0\n End ChebyMap\n"),
                "Error 784");
        assertEquals(0, cm.getI("TranForward"), "Error 785");
        assertEquals(0, cm.getI("IterInverse"), "Error 786");
        assertEquals(1, cm.getI("TranInverse"), "Error 787");
        assertEquals(0.5, tran1(cm, 5.0, false), 1e-12, "Error 788");
    }

    /**
     * Refitting the forward transformation samples the iterative inverse, which evaluates the
     * forward transformation; the fit sees the supplied transformation unchanged at every
     * polynomial order even though it normalises its own coefficients differently (C 790-795).
     * f(x) = 500 T1(x/1000) + 100 T2(x/1000) = 0.5x + 2e-4 x^2 - 100.
     */
    @Test
    void cForwardRefitSamplesTheSuppliedTransformation790795() {
        ChebyMap cm = new ChebyMap(
                1, 1, 2, d(500.0, 1, 1, 100.0, 1, 2), 1, d(1.0, 1, 1), d(-1000.0), d(1000.0), d(-400.0), d(600.0));
        cm.set("IterInverse=1");
        // The sampled sub-range of the output box covers inputs [-691, 186].
        PolyMap refit = cm.polyTran(true, 1e-7, 1e-3, 8, d(-350.0), d(0.0));
        assertNotNull(refit, "Error 790");
        for (int i = 0; i < 5; i++) {
            double xi = -600.0 + 150.0 * i;
            double want = 0.5 * xi + 2.0e-4 * xi * xi - 100.0;
            assertEquals(want, tran1(refit, xi, true), 1e-3, "Error " + (791 + i));
        }
    }

    /**
     * A loaded normalisation can describe a box narrower than the resolution of its own centre;
     * inverting such a ChebyMap gives bad values without an error (C 796-798).
     */
    @Test
    void cDegenerateBoxInvertsToBadWithoutError796798() {
        ChebyMap cm = assertInstanceOf(
                ChebyMap.class,
                ChannelText.read(" Begin ChebyMap\n Nin = 1\n IsA Mapping\n MPF1 = 1\n NCF1 = 1\n CF1 = 1\n"
                        + " PF1 = 1\n IsA PolyMap\n FSCL1 = 1\n FOFF1 = 1e17\n End ChebyMap\n"),
                "Error 796");
        assertEquals(BAD, tran1(cm, 0.5, false), "Error 798");
    }

    /**
     * A bounding box given in descending order keeps that order in the domain reported for it, and
     * the inverse is still found (C 800-803).
     */
    @Test
    void cDescendingBox800803() {
        ChebyMap cm = fwdOnly(1, LINEAR, d(10.0), d(0.0));
        cm.set("TolInverse=1e-12");
        double[][] dom = cm.chebyDomain(true);
        assertNear(dom[0][0], 10.0, 1e-12, 800);
        assertNear(dom[1][0], 0.0, 1e-12, 801);
        double[] xr = tran1(cm, d(2.0, -2.0), false);
        assertNear(xr[0], 0.0, 1e-10, 802);
        assertNear(xr[1], 10.0, 1e-10, 803);
    }

    /**
     * The domain of an inverted ChebyMap with different numbers of inputs and outputs: the original
     * forward box has one bound per original input, and the range of the original forward
     * transformation one per original output (C 810-815).
     */
    @Test
    void cDomainOfAnInvertedRectangularChebymap810815() {
        ChebyMap cm =
                new ChebyMap(2, 1, 2, d(1.0, 1, 1, 0, 1.0, 1, 0, 1), 0, null, d(-1.0, -1.0), d(1.0, 1.0), null, null);
        cm.invert();
        double[][] dom = cm.chebyDomain(false);
        assertNear(dom[0][0], -1.0, 1e-12, 810);
        assertNear(dom[1][0], 1.0, 1e-12, 811);
        assertNear(dom[0][1], -1.0, 1e-12, 812);
        assertNear(dom[1][1], 1.0, 1e-12, 813);
        dom = cm.chebyDomain(true);
        assertNear(dom[0][0], -2.0, 1e-8, 814);
        assertNear(dom[1][0], 2.0, 1e-8, 815);
    }

    /** The series T1, which gives the normalised coordinate itself. */
    private static final double[] T1 = {1.0, 1, 1};

    /**
     * The ends of the box are inside it, although rounding can put the normalised coordinate of one
     * just outside [-1, 1], as it does at the upper end of [1, 6]; positions 1e-5 further out are
     * not (C 710-713, the last block of the program, which uses those numbers a second time).
     */
    @Test
    void theEndsOfTheBoxAreInsideIt() {
        double[] lo = {0.0, 1.0, -6.0, 1.0e8};
        double[] hi = {10.0, 6.0, -1.0, 1.0e8 + 9.0};
        for (int i = 0; i < lo.length; i++) {
            checkEnds(fwdOnly(1, T1, d(lo[i]), d(hi[i])), true, lo[i], hi[i], "Error " + (710 + i));
        }
    }

    /** As {@link #theEndsOfTheBoxAreInsideIt}, for a ChebyMap that has only an inverse series. */
    @Test
    void theEndsOfTheInverseBoxAreInsideIt() {
        ChebyMap cm = new ChebyMap(1, 1, 0, null, 1, T1, null, null, d(1.0), d(6.0));
        checkEnds(cm, false, 1.0, 6.0, "inverse");
    }

    private static void checkEnds(ChebyMap cm, boolean forward, double lo, double hi, String what) {
        double[] out = tran1(cm, d(lo - 1.0e-5, lo, hi, hi + 1.0e-5), forward);
        assertEquals(BAD, out[0], what);
        assertTrue(out[1] >= -1.0 && out[1] < -0.99999999, what + ": " + out[1]);
        assertTrue(out[2] <= 1.0 && out[2] > 0.99999999, what + ": " + out[2]);
        assertEquals(BAD, out[3], what);
    }

    /**
     * A normalised coordinate outside [-1, 1] by at most {@code 2 * DBL_EPSILON * (1 + |offset|)} is
     * the end of the box, and one further out is outside it. A box from -1 to 1 has an offset of
     * zero and leaves the input as it is.
     */
    @Test
    void valuesBeyondTheRoundingAllowanceAreOutsideTheBox() {
        ChebyMap cm = new ChebyMap(1, 1, 1, T1, 1, T1, L1, U1, L1, U1);
        double eps = Math.ulp(1.0);
        for (boolean forward : new boolean[] {true, false}) {
            double[] above = {1.0 + eps, 1.0 + 2.0 * eps, 1.0 + 3.0 * eps, Double.POSITIVE_INFINITY};
            assertArrayEquals(d(1.0, 1.0, BAD, BAD), tran1(cm, above, forward), "above, forward " + forward);
            double[] below = {-1.0 - eps, -1.0 - 2.0 * eps, -1.0 - 3.0 * eps, Double.NEGATIVE_INFINITY};
            assertArrayEquals(d(-1.0, -1.0, BAD, BAD), tran1(cm, below, forward), "below, forward " + forward);
        }
    }
}
