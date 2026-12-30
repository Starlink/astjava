package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_mathmap_nan_oracle.rs}: what every MathMap function and
 * operator gives for an infinite, NaN or bad argument, against the C library, from {@code
 * oracle/mathmap_nan.json} (C probe {@code mathmap_nan_probe.c}).
 *
 * <p>A NaN is a bad value in an expression, whether it is a coordinate or the result of an
 * operation that has no value, such as the difference of two infinities: any operation on it gives
 * a bad value, except those that can have a value when an argument is bad, and {@code isbad} of it
 * is true. An infinity is a good value.
 *
 * <p>Each expression is evaluated through both entries of the MathMap, {@link
 * Mapping#transformInto} and {@link Mapping#transformIntoNan}, with the inputs and outputs of the
 * second holding NaN for a bad value.
 */
class MathMapNanOracleTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final Duration LIMIT = Duration.ofSeconds(20);

    private static double nanForBad(double v) {
        return v == BAD ? Double.NaN : v;
    }

    /** The bits of {@code v}, those of every NaN being the same. */
    private static long bits(double v) {
        return Double.doubleToLongBits(v);
    }

    @Test
    void everyOperatorGivesCsValueForInfiniteNanAndBadArguments() {
        JsonNode data = ProbeData.load("mathmap_nan");
        List<String> problems = new ArrayList<>();
        int compared = 0;
        for (String name : new String[] {"ONE", "TWO", "BITWISE"}) {
            JsonNode group = data.get(name);
            int nin = group.get("inputs").size();
            int n = group.get("inputs").get(0).size();
            double[][] in = new double[nin][n];
            double[][] nanIn = new double[nin][n];
            for (int j = 0; j < nin; j++) {
                for (int i = 0; i < n; i++) {
                    in[j][i] = ProbeData.toDouble(group.get("inputs").get(j).get(i));
                    nanIn[j][i] = nanForBad(in[j][i]);
                }
            }
            String[] inv = Arrays.copyOf(new String[] {"x", "y"}, nin);
            for (JsonNode c : group.get("values")) {
                String expr = c.get(0).asText();
                double[][] out = new double[1][n];
                double[][] nanOut = new double[1][n];
                // Each entry has a MathMap of its own, as each use takes random numbers. The time is
                // bounded, as a function that draws them until one will do may not end.
                assertTimeoutPreemptively(
                        LIMIT,
                        () -> {
                            seeded(nin, expr, inv).transformInto(in, n, true, out);
                            seeded(nin, expr, inv).transformIntoNan(nanIn, n, true, nanOut);
                        },
                        expr);
                for (int i = 0; i < n; i++) {
                    double want = ProbeData.toDouble(c.get(1).get(i));
                    StringBuilder at = new StringBuilder(expr).append(" at");
                    for (double[] axis : in) {
                        at.append(' ').append(axis[i]);
                    }
                    if (bits(out[0][i]) != bits(want)) {
                        problems.add(at + ": " + out[0][i] + ", C gives " + want);
                    }
                    if (bits(nanOut[0][i]) != bits(nanForBad(want))) {
                        problems.add(at + " on the NaN path: " + nanOut[0][i] + ", C gives " + want);
                    }
                    compared++;
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.size() + " differ:\n" + String.join("\n", problems));
        assertTrue(compared > 1000, "only " + compared + " values compared");
    }

    private static MathMap seeded(int nin, String expr, String[] inv) {
        MathMap map = new MathMap(nin, 1, new String[] {"z = " + expr}, inv);
        map.setSeed(1);
        return map;
    }
}
