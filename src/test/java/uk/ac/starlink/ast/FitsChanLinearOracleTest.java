package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_fitschan_linear_oracle.rs} and {@code
 * tests/test_fitschan_coupled_oracle.rs}: how a FITS-WCS write describes axes that are linear, nearly
 * linear or logarithmic in pixel coordinates, against C. {@code OtherAxes} (fitschan.c) uses a linear
 * description when {@code IsMapLinear} finds an axis linear, a {@code -LOG} one when {@code LogAxis}
 * finds it logarithmic, and {@code MakeIntWorld} then decides whether the result is linear enough to
 * write.
 *
 * <p>Each FrameSet maps a GRID Frame to another Frame with a MathMap, and is written with the NAXISi
 * keywords set. The value the write returns and the cards written are compared with those of the C probes
 * {@code tools/oracle_fixtures/fitschan_linear_probe.c}, with one axis, and {@code
 * fitschan_coupled_probe.c}, with two that each depend on both pixel axes.
 */
class FitsChanLinearOracleTest {

    /**
     * The keywords that describe the logarithm of an exponential axis: java.lang.Math gives another last bit than C's
     * libm for the exponential or the logarithm at some of the positions they are fitted to.
     */
    private static final Set<String> RUNTIME_MATH =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList("CDELT1", "PC1_1", "PC1_2")));

    private static String[] strings(JsonNode node) {
        return FitsHeaders.strings(node).toArray(new String[0]);
    }

    /** The value the write returns, and the cards written. */
    private static List<String> written(MathMap map, int... naxis) {
        Frame grid = new Frame(naxis.length);
        grid.setDomain("GRID");
        Frame wcs = new Frame(naxis.length);
        wcs.setDomain("X");
        FrameSet fs = new FrameSet(grid);
        fs.addFrame(FrameSet.AST__BASE, map, wcs);
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        for (int i = 0; i < naxis.length; i++) {
            fc.putFits("NAXIS" + (i + 1) + "  = " + naxis[i], false);
        }
        List<String> out = new ArrayList<>();
        out.add("wrote " + fc.write(fs));
        out.addAll(FitsHeaders.foundCards(fc));
        return out;
    }

    private static void compare(List<String> failed, String name, List<String> got, JsonNode ret, JsonNode cards) {
        List<String> want = new ArrayList<>();
        want.add("wrote " + ret.asInt());
        want.addAll(FitsHeaders.strings(cards));
        Set<String> libm = name.startsWith("exp") ? RUNTIME_MATH : Collections.<String>emptySet();
        if (!FitsHeaders.cardsMatchC(got, want, libm)) {
            failed.add(name + ":\n--- Java\n" + String.join("\n", got) + "\n--- C\n" + String.join("\n", want));
        }
    }

    @Test
    void axisDescriptionsMatchC() {
        List<String> failed = new ArrayList<>();
        JsonNode cases = ProbeData.load("fitschan_linear").get("CASES");
        for (JsonNode c : cases) {
            MathMap map = new MathMap(1, 1, new String[] {c.get(1).asText()}, new String[] {
                c.get(2).asText()
            });
            compare(failed, c.get(0).asText(), written(map, c.get(3).asInt()), c.get(4), c.get(5));
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
    }

    /**
     * An axis that depends on both pixel axes. {@code IsMapLinear} cannot split it off the Mapping, so holds the
     * other output at its value where {@code astMapBox} finds the tested output lowest, and widens the bounds of
     * the output when they are equal, as they are for the images of one pixel. The box of each output over the
     * image is also compared. Only an axis that is not found linear is tried as a logarithmic one, so the
     * exponential cases, written as {@code -LOG}, show the answer {@code IsMapLinear} gives.
     */
    @Test
    void coupledAxesMatchC() {
        List<String> failed = new ArrayList<>();
        JsonNode cases = ProbeData.load("fitschan_coupled").get("CASES");
        for (JsonNode c : cases) {
            String name = c.get(0).asText();
            MathMap map = new MathMap(2, 2, strings(c.get(1)), strings(c.get(2)));
            int nx = c.get(3).asInt();
            int ny = c.get(4).asInt();
            assertEquals(2, c.get(5).size(), name);
            for (int iout = 0; iout < 2; iout++) {
                double[] xl = new double[2];
                double[] xu = new double[2];
                double[] box = map.mapBox(new double[] {1.0, 1.0}, new double[] {nx, ny}, true, iout + 1, xl, xu);
                double[] want = new double[6];
                for (int i = 0; i < want.length; i++) {
                    want[i] = ProbeData.toDouble(c.get(5).get(iout).get(i));
                }
                assertArrayEquals(
                        want,
                        new double[] {box[0], box[1], xl[0], xl[1], xu[0], xu[1]},
                        name + " box of " + (iout + 1));
            }
            compare(failed, name, written(map, nx, ny), c.get(6), c.get(7));
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
    }
}
