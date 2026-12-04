package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Mappings made or used with values they cannot handle must give the C library's result or its
 * error: a translation of the checks of C {@code ast_tester/testcorruptinput.c}'s {@code
 * test_mappings} that do not read a dump, and of the MathMap constructor tests of Rust {@code
 * tests/test_corruptinput.rs} ({@code mathmap_expression_errors_on_construction}, {@code
 * mathmap_constructor_counts} and {@code mathmap_variable_name_errors}).
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>Every dump {@code test_mappings} reads is replayed, with C's messages, by {@link
 *       HardeningOracleTest}.
 *   <li>The C test checks only the status; the MathMap messages here are those of the {@code
 *       constructor_messages} case of {@code probes/mathmap_probe.c}, which hold Rust's cases run
 *       through C, and are compared in full.
 *   <li>A MathMap of no outputs is refused with AST__BADNO, as the Rust port refuses it, where C
 *       gives AST__BADNI (docs/rust-c-differences.md, "The status of a MathMap with no outputs").
 * </ul>
 */
class MappingCorruptInputTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final Map<String, String> MATHMAP_PROBE = ProbeOutput.load("mathmap_probe");

    /**
     * The status line and messages the probe's {@code constructor_messages} case gives for the
     * part labelled {@code label}, without the line naming the routine that reported them.
     */
    private static String[] probe(String label) {
        String text = MATHMAP_PROBE.get("constructor_messages");
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].equals("-- " + label)) {
                assertTrue(lines[i + 1].startsWith("!! AST: Error in routine make"), lines[i + 1]);
                return new String[] {
                    lines[i + 2].substring(3), lines[i + 3].substring(3), lines[i + 4].substring("status ".length())
                };
            }
        }
        throw new IllegalStateException("no probe part " + label);
    }

    /** Checks that {@code e} has the status and the two messages C gives for the probe's {@code label}. */
    private static void assertProbe(String label, AstException e) {
        String[] want = probe(label);
        assertEquals(
                want[0] + "\n" + want[1],
                e.getMsgText().replaceAll(" +\n", "\n").replaceAll(" +$", ""),
                label);
        assertEquals(Integer.parseInt(want[2]), e.getStatus(), label);
    }

    private static AstException makeError(int nin, int nout, String[] fwd, String[] inv) {
        return assertThrows(AstException.class, () -> new MathMap(nin, nout, fwd, inv));
    }

    // ------------------------------------------------------------------
    // test_corruptinput.rs: MathMap constructor
    // ------------------------------------------------------------------

    /**
     * Rust {@code mathmap_expression_errors_on_construction}: an expression given to the
     * constructor that does not compile names the constructor's entry point and the function, with
     * no line about reading a dump. The constructor removes blanks, so {@code y=x x} reads as the
     * name {@code xx}.
     */
    @Test
    void mathMapExpressionErrorsOnConstruction() {
        String[] fwds = {"y=sqrt(q", "y=sqrt(x", "y=x+", "y=x)", "y=sin(x,x)", "y=max(x)", "y=x x", "=x", "y="};
        for (String fwd : fwds) {
            assertProbe(fwd, makeError(1, 1, new String[] {fwd}, new String[] {"x=y"}));
        }
    }

    /**
     * Rust {@code mathmap_constructor_counts}: the checks C's constructor makes on the numbers of
     * inputs, outputs and functions; the second line of a refused number of functions ends with a
     * space, as C writes it.
     */
    @Test
    void mathMapConstructorCounts() {
        String[] f = {"y=x"};
        String[] i = {"x=y"};
        assertProbe("nin_zero", makeError(0, 1, f, i));
        AstException e = makeError(1, 0, f, i);
        String[] want = probe("nout_zero");
        assertEquals(want[0] + "\n" + want[1], e.getMsgText());
        assertEquals(AstException.AST__BADNO, e.getStatus());
        assertProbe("too_few_forward", makeError(1, 2, f, i));
        assertProbe("too_few_inverse", makeError(2, 1, f, i));
        assertTrue(makeError(1, 2, f, i).getMsgText().endsWith("must be supplied. "));
    }

    /** Rust {@code mathmap_variable_name_errors}: a variable defined twice, and a left-hand side that is not a name. */
    @Test
    void mathMapVariableNameErrors() {
        assertProbe("duplicate", makeError(1, 1, new String[] {"y=x"}, new String[] {"y=y"}));
        assertProbe("invalid_name", makeError(1, 1, new String[] {"y=x"}, new String[] {"q+"}));
    }

    // ------------------------------------------------------------------
    // testcorruptinput.c test_mappings
    // ------------------------------------------------------------------

    /**
     * C's {@code test_mappings}: a full MatrixMap of 2^32 elements is refused with AST__TOOBG, and
     * a diagonal one of 65536 elements is made.
     */
    @Test
    void aMatrixMapOfMoreElementsThanAnIntCounts() {
        AstException e =
                assertThrows(AstException.class, () -> new MatrixMap(65536, 65536, MatrixMap.FULL, new double[] {1.0}));
        assertEquals(AstException.AST__TOOBG, e.getStatus(), e.getMsgText());
        assertEquals(65536, new MatrixMap(65536, 65536, MatrixMap.UNIT, null).getNin());
    }

    /**
     * C's {@code test_mappings}: a LutMap finds a table index from its input, which can be far
     * beyond the range of an int; inputs of 1e308 and -1e308 transform, with either interpolation.
     * C's test requires only that the call returns; the values are those C at {@code 51123135}
     * gives: linear interpolation extrapolates from the end of the table, to infinity for 1e308,
     * and the nearest entry is bad beyond the table.
     */
    @Test
    void aLutMapGivenInputsOf1e308() {
        LutMap lutmap = new LutMap(new double[] {1.0, 2.0, 4.0}, 0.0, 1.0);
        double[] far = {1.0e308, -1.0e308};
        assertArrayEquals(new double[] {Double.POSITIVE_INFINITY, -1.0e308}, lutmap.tran1(2, far, true));
        lutmap.set("LutInterp=1");
        assertArrayEquals(new double[] {AstObject.AST__BAD, AstObject.AST__BAD}, lutmap.tran1(2, far, true));
    }

    /**
     * C's {@code test_mappings}: a position that is not a number is outside the knots of a
     * SplineMap, so gives bad values on both axes.
     */
    @Test
    void aSplineMapGivenPositionsThatAreNotNumbers() {
        Mapping spline = (Mapping) ChannelText.read(" Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 1\n KY = 1\n"
                + " NX = 2\n NY = 2\n TX1 = 0\n TX2 = 0.5\n TX3 = 1\n TY1 = 0\n"
                + " TY2 = 0.5\n TY3 = 1\n CU1 = 0\n CU2 = 1\n CU3 = 2\n CU4 = 3\n"
                + " CV1 = 0\n CV2 = 1\n CV3 = 2\n CV4 = 3\n End SplineMap\n");
        double[][] out = spline.tran2(
                3,
                new double[] {Double.NaN, 0.25, Double.POSITIVE_INFINITY},
                new double[] {0.25, Double.NaN, Double.NEGATIVE_INFINITY},
                true);
        for (double[] axis : out) {
            for (double v : axis) {
                assertEquals(BAD, v);
            }
        }
    }

    /**
     * C's {@code test_mappings}: a projection that cannot use its parameter values reports
     * AST__WCSPA each time it is asked to transform a position, in either direction.
     */
    @Test
    void aProjectionWithUnusableParametersFailsEachTime() {
        Object[][] badprj = {
            {WcsMap.AST__AZP, "PV2_1=0,PV2_2=90"},
            {WcsMap.AST__ZPN, "PV2_0=0"},
            {WcsMap.AST__AIR, "PV2_1=-90"},
            {WcsMap.AST__CYP, "PV2_1=1,PV2_2=-1"},
            {WcsMap.AST__CEA, "PV2_1=45"},
            {WcsMap.AST__COP, "PV2_1=0,PV2_2=0"},
            {WcsMap.AST__COE, "PV2_1=0,PV2_2=0"},
            {WcsMap.AST__COD, "PV2_1=0,PV2_2=0"},
            {WcsMap.AST__COO, "PV2_1=0,PV2_2=0"}
        };
        for (Object[] p : badprj) {
            WcsMap wcsmap = new WcsMap(2, (Integer) p[0], 1, 2);
            wcsmap.set((String) p[1]);
            for (int j = 0; j < 4; j++) {
                boolean forward = j % 2 != 0;
                AstException e = assertThrows(
                        AstException.class,
                        () -> wcsmap.tran2(1, new double[] {0.1}, new double[] {0.2}, forward),
                        "use " + (j + 1) + " of " + p[1]);
                assertEquals(AstException.AST__WCSPA, e.getStatus(), "use " + (j + 1) + " of " + p[1]);
            }
        }
    }

    /**
     * C's {@code test_mappings}: a SwitchMap uses its route Mappings without asking which
     * transformations they define, so a RateMap route, which has no inverse, is asked for one. The
     * route reports AST__TRNND each time, whether or not the RateMap is inverted, and the SwitchMap
     * still transforms in the other direction.
     */
    @Test
    void aRateMapRouteReportsTheTransformationItDoesNotDefine() {
        for (int i = 0; i < 2; i++) {
            Mapping route = new RateMap(new ZoomMap(1, 2.0), 1, 1);
            if (i == 1) {
                route.invert();
            }
            SwitchMap switchmap = new SwitchMap(
                    new MathMap(1, 1, new String[] {"r=1"}, new String[] {"a"}),
                    new MathMap(1, 1, new String[] {"a"}, new String[] {"r=1"}),
                    new Mapping[] {route});
            boolean undefined = i == 1;
            for (int j = 0; j < 2; j++) {
                AstException e =
                        assertThrows(AstException.class, () -> switchmap.tran1(1, new double[] {0.1}, undefined));
                assertEquals(AstException.AST__TRNND, e.getStatus(), e.getMsgText());
            }
            assertEquals(1, switchmap.tran1(1, new double[] {0.1}, !undefined).length);
        }
    }
}
