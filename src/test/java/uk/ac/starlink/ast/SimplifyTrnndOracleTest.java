package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * A simplification that meets an undefined transformation leaves the Mapping it was simplifying as
 * it was, as C's {@code astSimplify} does (mapping.c {@code astSimplify_} clears {@code AST__TRNND}
 * and returns the Mapping it was given), and a swap of a WinMap and a MatrixMap that cannot be
 * made leaves the pair as it is, as C's {@code MatWin} and {@code WinMat} do. Translation of the
 * cases of Rust {@code tests/test_mapping.rs} that compare with C's dumps: those in {@code
 * tests/simplify_trnnd_oracle/} are copied, from Rust commit c767069a, to {@code
 * src/test/resources/simplify_trnnd_oracle/} (its README names them) or, for the two MatrixMap
 * cases, written out here.
 */
class SimplifyTrnndOracleTest {

    /** A 2x2 MatrixMap whose matrix is singular, so it has no inverse. */
    private static MatrixMap singularMatrix() {
        return new MatrixMap(2, 2, new double[][] {{1.0, 1.0}, {1.0, 1.0}});
    }

    /** A WinMap with non-zero shifts and scales other than one. */
    private static WinMap shiftingWinmap() {
        return new WinMap(
                2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {1.0, 2.0}, new double[] {3.0, 5.0});
    }

    /**
     * Swapping the WinMap past the MatrixMap needs the inverse the matrix lacks (matrixmap.c {@code
     * MatWin}), so the swap is not made: the simplification raises no error, and gives a Mapping
     * of the same components, recorded as simplified.
     */
    @Test
    void aSwapPastASingularMatrixIsNotMade() {
        CmpMap map = new CmpMap(singularMatrix(), shiftingWinmap(), true);
        String want = ChannelText.text(
                " Begin CmpMap \t# Compound Mapping",
                "    Nin = 2 \t# Number of input coordinates",
                "    IsSimp = 1 \t# Mapping has been simplified",
                "    Inv = 0 \t# Inverse transformation not defined",
                " IsA Mapping \t# Mapping between coordinate systems",
                "    MapA = \t# First component Mapping",
                "       Begin MatrixMap \t# Matrix transformation",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          M0 = 1 \t# Forward matrix value",
                "          M1 = 1 \t# Forward matrix value",
                "          M2 = 1 \t# Forward matrix value",
                "          M3 = 1 \t# Forward matrix value",
                "          Form = \"Full\" \t# Matrix storage form",
                "       End MatrixMap",
                "    MapB = \t# Second component Mapping",
                "       Begin WinMap \t# Map one window on to another",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          Sft1 = 1 \t# Shift for axis 1",
                "          Scl1 = 2 \t# Scale factor for axis 1",
                "          Sft2 = 2 \t# Shift for axis 2",
                "          Scl2 = 3 \t# Scale factor for axis 2",
                "       End WinMap",
                " End CmpMap");
        assertEquals(want, ChannelText.dump(map.simplify()));
    }

    /**
     * The same swap that cannot be made, after a merge that can: the ZoomMap merges into the
     * MatrixMap and the WinMap is left beside it.
     */
    @Test
    void aSwapThatCannotBeMadeKeepsTheMergesBeforeIt() {
        CmpMap inner = new CmpMap(singularMatrix(), shiftingWinmap(), true);
        CmpMap map = new CmpMap(new ZoomMap(2, 3.0), inner, true);
        String want = ChannelText.text(
                " Begin CmpMap \t# Compound Mapping",
                "    Nin = 2 \t# Number of input coordinates",
                "    IsSimp = 1 \t# Mapping has been simplified",
                "    Inv = 0 \t# Inverse transformation not defined",
                " IsA Mapping \t# Mapping between coordinate systems",
                "    MapA = \t# First component Mapping",
                "       Begin MatrixMap \t# Matrix transformation",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          M0 = 3 \t# Forward matrix value",
                "          M1 = 3 \t# Forward matrix value",
                "          M2 = 3 \t# Forward matrix value",
                "          M3 = 3 \t# Forward matrix value",
                "          Form = \"Full\" \t# Matrix storage form",
                "       End MatrixMap",
                "    MapB = \t# Second component Mapping",
                "       Begin WinMap \t# Map one window on to another",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          Sft1 = 1 \t# Shift for axis 1",
                "          Scl1 = 2 \t# Scale factor for axis 1",
                "          Sft2 = 2 \t# Shift for axis 2",
                "          Scl2 = 3 \t# Scale factor for axis 2",
                "       End WinMap",
                " End CmpMap");
        assertEquals(want, ChannelText.dump(map.simplify()));
    }

    /**
     * A swap that needs the product with an inverted singular MatrixMap, which has no forward
     * transformation, is not made, so the pair is left as it is, as C leaves it.
     */
    @Test
    void aSwapPastAnInvertedSingularMatrixIsNotMade() {
        MatrixMap inverted = singularMatrix();
        inverted.invert();
        CmpMap map = new CmpMap(shiftingWinmap(), inverted, true);
        boolean[] series = new boolean[1];
        boolean[] inverts = new boolean[2];
        Mapping[] parts = assertInstanceOf(CmpMap.class, map.simplify()).decompose(series, inverts);
        assertTrue(series[0]);
        assertInstanceOf(WinMap.class, parts[0]);
        assertFalse(inverts[0]);
        assertInstanceOf(MatrixMap.class, parts[1]);
        assertTrue(inverts[1]);
    }

    /** The dump C writes, from {@code src/test/resources/simplify_trnnd_oracle/<name>.ast}. */
    private static String oracle(String name) throws IOException {
        String res = "/simplify_trnnd_oracle/" + name + ".ast";
        try (InputStream in = SimplifyTrnndOracleTest.class.getResourceAsStream(res)) {
            if (in == null) {
                throw new IOException("no resource " + res);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n = in.read(buf); n >= 0; n = in.read(buf)) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** A MathMap of one input and one output with no forward transformation. */
    private static MathMap noForward() {
        return new MathMap(1, 1, new String[] {"y"}, new String[] {"x=y"});
    }

    /** A PermMap whose first output is the constant 3 and whose second copies its first input. */
    private static PermMap constantThenCopy() {
        return new PermMap(2, new int[] {2, 0}, 2, new int[] {-1, 1}, new double[] {3.0});
    }

    /**
     * The PermMap of {@link #constantThenCopy} followed by a parallel CmpMap whose first component
     * lacks a forward transformation: swapping them transforms the constant through that
     * component, which raises {@code AST__TRNND}.
     */
    private static CmpMap failingSeries() {
        return new CmpMap(constantThenCopy(), new CmpMap(noForward(), new UnitMap(1), false), true);
    }

    /**
     * Simplifying the series of {@link #failingSeries} meets the undefined transformation, so C
     * clears the error and returns the Mapping it was given: the outer CmpMap carries no {@code
     * IsSimp}, while the parallel CmpMap, simplified before the merge failed, does. Translation of
     * Rust {@code simplify_clears_an_undefined_transformation_error}, whose dump is C's.
     */
    @Test
    void simplifyClearsAnUndefinedTransformationError() {
        assertFalse(noForward().getTranForward());
        CmpMap map = failingSeries();
        Mapping simplified = map.simplify();
        assertSame(map, simplified);
        String want = ChannelText.text(
                " Begin CmpMap \t# Compound Mapping",
                "    Nin = 2 \t# Number of input coordinates",
                "    Fwd = 0 \t# Forward transformation not defined",
                " IsA Mapping \t# Mapping between coordinate systems",
                "    MapA = \t# First component Mapping",
                "       Begin PermMap \t# Coordinate permutation",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          Out1 = -1 \t# Output coordinate 1 = constant no. 1",
                "          Out2 = 1 \t# Output coordinate 2 = input coordinate 1",
                "          In1 = 2 \t# Input coordinate 1 = output coordinate 2",
                "          In2 = 0 \t# Input coordinate 2 is \"bad\"",
                "          Nconst = 1 \t# Number of constants",
                "          Con1 = 3 \t# Constant number 1",
                "       End PermMap",
                "    MapB = \t# Second component Mapping",
                "       Begin CmpMap \t# Compound Mapping",
                "          Nin = 2 \t# Number of input coordinates",
                "          IsSimp = 1 \t# Mapping has been simplified",
                "          Fwd = 0 \t# Forward transformation not defined",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          Series = 0 \t# Component Mappings applied in parallel",
                "          MapA = \t# First component Mapping",
                "             Begin MathMap \t# Transformation using mathematical functions",
                "                Nin = 1 \t# Number of input coordinates",
                "                Fwd = 0 \t# Forward transformation not defined",
                "             IsA Mapping \t# Mapping between coordinate systems",
                "                Fwd1 = \"y\" \t# Forward function 1",
                "                Inv1 = \"x=y\" \t# Inverse function 1",
                "             End MathMap",
                "          MapB = \t# Second component Mapping",
                "             Begin UnitMap \t# Unit (null) Mapping",
                "                Nin = 1 \t# Number of input coordinates",
                "             IsA Mapping \t# Mapping between coordinate systems",
                "             End UnitMap",
                "       End CmpMap",
                " End CmpMap");
        assertEquals(want, ChannelText.dump(simplified));
    }

    /**
     * A component whose own simplification fails is not recorded as simplified, while the CmpMap
     * holding it, which simplifies without change, is. Translation of Rust {@code
     * a_component_whose_simplification_fails_is_not_recorded_as_simplified} ({@code
     * nested_failure.ast}).
     */
    @Test
    void aComponentWhoseSimplificationFailsIsNotRecordedAsSimplified() throws IOException {
        CmpMap map = new CmpMap(failingSeries(), new UnitMap(1), false);
        assertEquals(oracle("nested_failure"), ChannelText.dump(map.simplify()));
    }

    /**
     * A pair of parallel CmpMaps whose merged series fails to simplify is left unsimplified, and
     * the merge goes on with the other pair, as C's {@code astSimplify} clears the error wherever
     * it is called. Translation of Rust {@code a_failing_pair_does_not_stop_the_merge} ({@code
     * failing_pair.ast}).
     */
    @Test
    void aFailingPairDoesNotStopTheMerge() throws IOException {
        CmpMap p1 = new CmpMap(constantThenCopy(), new ZoomMap(1, 2.0), false);
        CmpMap inner = new CmpMap(noForward(), new UnitMap(1), false);
        CmpMap p2 = new CmpMap(inner, new ZoomMap(1, 0.5), false);
        CmpMap map = new CmpMap(p1, p2, true);
        assertEquals(oracle("failing_pair"), ChannelText.dump(map.simplify()));
    }

    /**
     * When a component simplifies to something new and a later merge fails, the records its
     * simplification left on its own components are kept, as C writes them on the component
     * itself. Translation of Rust {@code records_from_a_changed_component_survive_a_later_failure}
     * ({@code nested_change_then_failure.ast}).
     */
    @Test
    void recordsFromAChangedComponentSurviveALaterFailure() throws IOException {
        CmpMap a = new CmpMap(noForward(), new ZoomMap(1, 2.0), true);
        CmpMap b = new CmpMap(new ZoomMap(1, 2.0), new ZoomMap(1, 0.5), true);
        CmpMap par = new CmpMap(a, b, false);
        CmpMap map = new CmpMap(constantThenCopy(), par, true);
        assertEquals(oracle("nested_change_then_failure"), ChannelText.dump(map.simplify()));
    }
}
