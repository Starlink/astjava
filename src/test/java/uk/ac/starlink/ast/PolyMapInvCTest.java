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
 * equal numbers of inputs and outputs. A dump written by an earlier version of AST that records an
 * iterative inverse the PolyMap cannot provide, or iteration controls the setters now refuse, still
 * loads with those values unset.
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

    /**
     * Earlier versions of AST let IterInverse be set without a forward transformation, and wrote the
     * value to dumps. Such a dump still loads, with the recorded value treated as unset, so the
     * PolyMap uses its inverse coefficients and reports no iterative inverse.
     */
    @Test
    void aDumpRecordingAnUnusableIterInverseLoadsWithItUnset() {
        PolyMap pm = assertInstanceOf(
                PolyMap.class,
                ChannelText.read(" Begin PolyMap\n Nin = 1\n IsA Mapping\n MPI1 = 1\n NCI1 = 2\n CI1 = 1\n PI1 = 0\n"
                        + " CI2 = 2\n PI2 = 1\n IterInv = 1\n End PolyMap\n"));
        assertFalse(pm.test("IterInverse"), "a loaded unusable IterInverse value is set");
        assertEquals(0, pm.getI("IterInverse"));
        assertTran(pm, false, 0.5, 2.0);
    }

    /**
     * Earlier versions of AST accepted any TolInverse and NiterInverse value, so a dump may record
     * values the setters now refuse. Such a dump still loads, with the unusable values treated as
     * unset, so the defaults apply and the iterative inverse still works.
     */
    @Test
    void aDumpWithUnusableIterationControlsLoadsWithDefaults() {
        PolyMap pm = assertInstanceOf(
                PolyMap.class,
                ChannelText.read(" Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 1\n NCF1 = 2\n CF1 = 1\n PF1 = 0\n"
                        + " CF2 = 2\n PF2 = 1\n NiterInv = -1\n TolInv = 0\n End PolyMap\n"));
        assertFalse(pm.test("NiterInverse") || pm.test("TolInverse"), "a loaded unusable value is set");
        assertEquals(4, pm.getI("NiterInverse"));
        assertEquals(1.0e-6, pm.getD("TolInverse"));
        assertTran(pm, false, 2.0, 0.5);
    }

    /**
     * Each unusable value a dump may record, {@code NiterInv = -1}, {@code TolInv = 0} and {@code
     * IterInv = 1} with no forward coefficients, loads with its attribute unset, while setting the
     * same value through {@code set} is refused with AST__ATTIN (polymap.c {@code astLoadPolyMap}
     * and the setters, since {@code 8dd310dd}, {@code 4aae11f8} and {@code 03c48a51}).
     */
    @Test
    void unusableIterationControlsInADumpLoadUnset() {
        String forward = " MPF1 = 1\n NCF1 = 2\n CF1 = 1\n PF1 = 0\n CF2 = 2\n PF2 = 1\n";
        String inverse = " MPI1 = 1\n NCI1 = 2\n CI1 = 1\n PI1 = 0\n CI2 = 2\n PI2 = 1\n";
        String[][] cases = {
            {"NiterInverse", "NiterInv = -1", "-1", forward},
            {"TolInverse", "TolInv = 0", "0", forward},
            {"IterInverse", "IterInv = 1", "1", inverse},
        };
        for (String[] c : cases) {
            PolyMap pm = assertInstanceOf(
                    PolyMap.class,
                    ChannelText.read(
                            " Begin PolyMap\n Nin = 1\n IsA Mapping\n" + c[3] + " " + c[1] + "\n End PolyMap\n"),
                    c[1]);
            assertFalse(pm.test(c[0]), c[1] + " is loaded unset");
            AstException e = assertThrows(AstException.class, () -> pm.set(c[0] + "=" + c[2]), c[0]);
            assertEquals(AstException.AST__ATTIN, e.getStatus(), c[0]);
            assertFalse(pm.test(c[0]), c[0] + " is still unset after the refused setting");
        }
    }
}
