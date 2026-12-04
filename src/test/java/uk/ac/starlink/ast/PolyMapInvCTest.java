package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * A PolyMap offers an iterative inverse only when it can evaluate one: a translation of C {@code
 * ast_tester/testpolymapinv.c}, through Rust {@code tests/test_polymapinv.rs}. The iterative
 * inverse applies the forward transformation repeatedly, so it needs a forward transformation and
 * equal numbers of inputs and outputs.
 *
 * <p>Divergences from the C test:
 *
 * <ul>
 *   <li>C asks for an iterative inverse through the constructor's options string ({@code
 *       "IterInverse=1"}); the Java constructor takes no options, so that case sets the attribute
 *       on the new PolyMap, which is what C's options string does.
 *   <li>The errors' messages are checked as well as their codes, against C's text.
 * </ul>
 */
class PolyMapInvCTest {

    /** The polynomial 1 + 2x, as a forward or as an inverse transformation. */
    private static final double[] COEFF = {1.0, 1, 0, 2.0, 1, 1};

    /** A polynomial with two inputs and one output. */
    private static final double[] COEFF_2IN = {2.0, 1, 1, 0, 3.0, 1, 0, 1};

    private static final String NO_FORWARD = "astSetIterInverse(PolyMap): Cannot use an iterative inverse because"
            + " the PolyMap was created without a forward transformation.";

    /** C's {@code check_tran}: transforming {@code in} gives {@code wanted} to within 1e-9. */
    private static void assertTran(PolyMap pm, boolean forward, double in, double wanted) {
        double out = pm.tran1(1, new double[] {in}, forward)[0];
        assertEquals(wanted, out, 1.0e-9);
    }

    /** Setting IterInverse is refused with AST__ATTIN and {@code message}, leaving it 0. */
    private static void assertRefused(PolyMap pm, String message) {
        AstException e = assertThrows(AstException.class, () -> pm.setI("IterInverse", 1));
        assertEquals(AstException.AST__ATTIN, e.getStatus());
        assertEquals(message, e.getMsgText());
        assertEquals(0, pm.getI("IterInverse"));
    }

    @Test
    void anEmptyPolymapHasNoIterativeInverse() {
        PolyMap pm = new PolyMap(1, 1, 0, null, 0, null);
        assertEquals(0, pm.getI("TranForward"));
        assertEquals(0, pm.getI("IterInverse"));
        assertEquals(0, pm.getI("TranInverse"));
        AstException e = assertThrows(AstException.class, () -> pm.tran1(1, new double[] {0.5}, false));
        assertEquals(AstException.AST__TRNND, e.getStatus());

        pm.invert();
        assertEquals(0, pm.getI("TranForward"));
        e = assertThrows(AstException.class, () -> pm.tran1(1, new double[] {0.5}, true));
        assertEquals(AstException.AST__TRNND, e.getStatus());
        assertRefused(pm, NO_FORWARD);
    }

    @Test
    void anInverseOnlyPolymapUsesItsInverseCoefficients() {
        PolyMap pm = new PolyMap(1, 1, 0, null, 2, COEFF);
        assertEquals(0, pm.getI("TranForward"));
        assertEquals(0, pm.getI("IterInverse"));
        assertEquals(1, pm.getI("TranInverse"));
        assertTran(pm, false, 0.5, 2.0);

        assertRefused(pm, NO_FORWARD);
        assertTran(pm, false, 0.5, 2.0);
    }

    @Test
    void aNewInverseOnlyPolymapRefusesAnIterativeInverse() {
        // C: astPolyMap( 1, 1, 0, NULL, 2, coeff, "IterInverse=1" ).
        PolyMap pm = new PolyMap(1, 1, 0, null, 2, COEFF);
        AstException e = assertThrows(AstException.class, () -> pm.set("IterInverse=1"));
        assertEquals(AstException.AST__ATTIN, e.getStatus());
        assertEquals(NO_FORWARD, e.getMsgText());
    }

    @Test
    void aForwardOnlyPolymapHasAnIterativeInverse() {
        PolyMap pm = new PolyMap(1, 1, 2, COEFF, 0, null);
        assertEquals(1, pm.getI("IterInverse"));
        assertEquals(1, pm.getI("TranInverse"));
        assertTran(pm, true, 0.5, 2.0);
        assertTran(pm, false, 2.0, 0.5);
    }

    @Test
    void aPolymapWithUnequalAxesHasNoIterativeInverse() {
        PolyMap pm = new PolyMap(2, 1, 2, COEFF_2IN, 0, null);
        assertEquals(0, pm.getI("IterInverse"));
        assertEquals(0, pm.getI("TranInverse"));
        assertRefused(
                pm,
                "astSetIterInverse(PolyMap): Cannot use an iterative inverse because the PolyMap"
                        + " has unequal numbers of inputs and outputs.");
        pm.setI("IterInverse", 0);
        assertFalse(pm.getTranInverse());
    }

    @Test
    void aLoadedEmptyPolymapHasNoInverse() {
        PolyMap obj = assertInstanceOf(
                PolyMap.class, ChannelText.read(" Begin PolyMap\n Nin = 1\n IsA Mapping\n End PolyMap\n"));
        assertEquals(0, obj.getI("TranInverse"));
    }

    @Test
    void aDumpCannotAskForAnIterativeInverseWithoutAForward() {
        AstException e = assertThrows(
                AstException.class,
                () -> ChannelText.read(" Begin PolyMap\n Nin = 1\n IsA Mapping\n IterInv = 1\n End PolyMap\n"));
        assertEquals(AstException.AST__ATTIN, e.getStatus());
    }
}
