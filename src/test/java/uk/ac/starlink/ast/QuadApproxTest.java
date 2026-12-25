package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * {@link Mapping#quadApprox} against C's {@code astQuadApprox} where outputs are bad or infinite,
 * for a box of no width and for few points ({@code probes/quad_approx_probe}), and test 10 of
 * {@code testresample.c}. {@link TranGridOracleTest} has the fits Rust captured from C.
 */
class QuadApproxTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final Map<String, String> PROBE = ProbeOutput.load("quad_approx_probe");

    /** The PolyMap {@code 2 + 3x + 4y + 5xy + 6x^2 + 7y^2}. */
    private static PolyMap poly() {
        double[] rows = {
            2.0, 1.0, 0.0, 0.0,
            3.0, 1.0, 1.0, 0.0,
            4.0, 1.0, 0.0, 1.0,
            5.0, 1.0, 1.0, 1.0,
            6.0, 1.0, 2.0, 0.0,
            7.0, 1.0, 0.0, 2.0
        };
        return new PolyMap(2, 1, 6, rows, 0, null);
    }

    private static PermMap perm(int out1, int out2) {
        return new PermMap(2, new int[] {1, 2}, 2, new int[] {out1, out2}, new double[] {BAD});
    }

    private static double[][] fit(Mapping map, double x0, double x1, int nx, int ny) {
        return map.quadApprox(new double[] {x0, -1.0}, new double[] {x1, 2.0}, nx, ny);
    }

    private static double[][] fit(String name) {
        switch (name) {
            case "all_bad":
                return fit(perm(-1, -1), 0.0, 4.0, 5, 5);
            case "second_bad":
                return fit(perm(1, -1), 0.0, 4.0, 5, 5);
            case "first_bad":
                return fit(perm(-1, 2), 0.0, 4.0, 5, 5);
            case "no_width":
                return fit(new UnitMap(2), 3.0, 3.0, 5, 5);
            case "infinite":
                return fit(new ShiftMap(new double[] {Double.POSITIVE_INFINITY, 1.0}), 0.0, 4.0, 3, 3);
            case "three_points":
                return fit(poly(), 0.0, 4.0, 3, 3);
            case "one_point":
                return fit(poly(), 0.0, 4.0, 1, 1);
            case "no_points":
                return fit(poly(), 0.0, 4.0, 0, -5);
            case "reversed":
                return fit(poly(), 4.0, 0.0, 4, 6);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    /** The numbers after the first word of a line. A NaN, which C leaves in the fit, is bad here. */
    private static double[] numbers(String line) {
        String[] words = CValues.splitWhitespace(line);
        double[] v = new double[words.length - 1];
        for (int i = 0; i < v.length; i++) {
            v[i] = "nan".equals(words[i + 1]) ? BAD : Double.parseDouble(words[i + 1]);
        }
        return v;
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "all_bad",
                "second_bad",
                "first_bad",
                "no_width",
                "infinite",
                "three_points",
                "one_point",
                "no_points",
                "reversed"
            })
    void matchesTheCLibrary(String name) {
        String[] want = PROBE.get(name).split("\n", -1);
        double[][] got = fit(name);
        if ("returned 0 status 0".equals(want[0])) {
            assertNull(got);
        } else {
            assertEquals("returned 1 status 0", want[0]);
            assertNotNull(got);
            assertArrayEquals(numbers(want[1]), got[1], "rms");
            assertArrayEquals(numbers(want[2]), got[0], "fit");
        }
    }

    @Test
    void recoversTheCoefficientsOfAQuadratic() {
        double[][] got = poly().quadApprox(new double[] {-1.0, -1.0}, new double[] {1.0, 1.0}, 50, 50);
        assertArrayEquals(new double[] {2.0, 3.0, 4.0, 5.0, 6.0, 7.0}, got[0], 1.0e-6);
        assertTrue(got[1][0] <= 1.0e-6);
    }

    @Test
    void aShortBoundsArrayIsAnError() {
        double[] one = {0.0};
        double[] two = {1.0, 1.0};
        PolyMap map = poly();
        assertEquals(
                AstException.AST__DIMIN,
                assertThrows(AstException.class, () -> map.quadApprox(one, two, 5, 5))
                        .getStatus());
        assertEquals(
                AstException.AST__DIMIN,
                assertThrows(AstException.class, () -> map.quadApprox(two, one, 5, 5))
                        .getStatus());
    }

    @Test
    void moreThanAnArrayOfPointsIsAnError() {
        double[] lo = {0.0, 0.0};
        double[] hi = {1.0, 1.0};
        PolyMap map = poly();
        assertEquals(
                AstException.AST__EXSPIX,
                assertThrows(AstException.class, () -> map.quadApprox(lo, hi, 65536, 65537))
                        .getStatus());
    }
}
