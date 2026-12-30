package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_unit_mapper.rs}: scale factors derived from unit strings,
 * against the C library, from {@code oracle/unit_mapper.json} (C probe {@code
 * unit_mapper_probe.c}).
 *
 * <p>C's {@code UNIT_CASES} are the Mappings {@code astConvert} finds between two one-axis
 * Frames with ActiveUnit set, which differ only in Unit; frame.c {@code SubFrame} takes the
 * Mapping between them from {@code astUnitMapper}, and simplifying a lone UnitMap or ZoomMap
 * leaves its scale factor as it is. The cases are checked both on {@link Units#unitMapper} and
 * through {@code convert}, whose Mapping is simplified as C's is (frame.c {@code ConvertX}).
 *
 * <p>C's {@code INVALID_CASES} are what {@code astConvert} does with units strings that hold no units
 * or cannot be parsed: the first message C reports, or none if it finds no conversion.
 *
 * <p>C's {@code ZOOM_CASES} are chains of ZoomMaps, each perhaps inverted, nested as the probe
 * nests them, {@code ((z1 z2) z3)}, and simplified.
 *
 * <p>C's {@code SPEC_CASES} are the Mappings {@code astConvert} finds between two SpecFrames of one
 * System that differ only in Unit (specframe.c {@code MakeSpecMapping}).
 */
class UnitMapperTest {

    private static double[] doubles(JsonNode n) {
        double[] v = new double[n.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = ProbeData.toDouble(n.get(i));
        }
        return v;
    }

    /** A one-axis Frame with the given Unit and ActiveUnit set. */
    private static Frame activeFrame(String unit) {
        Frame f = new Frame(1);
        f.setUnit(1, unit);
        f.setActiveUnit(true);
        return f;
    }

    /** The units Mapping from {@link Units#unitMapper}. */
    private static Mapping byUnitMapper(String from, String to) {
        return Units.unitMapper(from, to);
    }

    /** The base-to-current Mapping of the conversion between two Frames differing only in Unit. */
    private static Mapping byConvert(String from, String to) {
        FrameSet fs = activeFrame(from).convert(activeFrame(to), "");
        return fs == null ? null : fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
    }

    @Test
    void unitMappingsMatchTheCLibrary() {
        checkUnitCases(UnitMapperTest::byUnitMapper);
    }

    @Test
    void unitConversionsMatchTheCLibrary() {
        checkUnitCases(UnitMapperTest::byConvert);
    }

    private static void checkUnitCases(BiFunction<String, String, Mapping> route) {
        JsonNode data = ProbeData.load("unit_mapper");
        double[] values = doubles(data.get("VALUES"));
        JsonNode cases = data.get("UNIT_CASES");
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases) {
            String from = c.get(0).asText();
            String to = c.get(1).asText();
            double[] wantFwd = doubles(c.get(2).get(0));
            double[] wantInv = doubles(c.get(2).get(1));
            Mapping map = route.apply(from, to);
            if (map == null) {
                failures.add(from + " -> " + to + ": no Mapping");
                continue;
            }
            double[] fwd = map.tran1(values.length, values, true);
            double[] inv = map.tran1(values.length, values, false);
            if (!Arrays.equals(fwd, wantFwd) || !Arrays.equals(inv, wantInv)) {
                failures.add(from + " -> " + to + ": forward " + Arrays.toString(fwd) + " inverse "
                        + Arrays.toString(inv) + ", C gives forward " + Arrays.toString(wantFwd) + " inverse "
                        + Arrays.toString(wantInv));
            }
        }
        assertEquals(70, cases.size());
        assertTrue(failures.isEmpty(), failures.size() + " cases differ from C:\n" + String.join("\n", failures));
    }

    /**
     * A units string that cannot be parsed, or that holds only parentheses, is an error with C's
     * message, and not merely units with no conversion.
     */
    @Test
    void invalidUnitsAreReportedAsTheCLibraryDoes() {
        JsonNode cases = ProbeData.load("unit_mapper").get("INVALID_CASES");
        List<String> failures = new ArrayList<>();
        int errors = 0;
        for (JsonNode c : cases) {
            String from = c.get(0).asText();
            String to = c.get(1).asText();
            String want = c.get(2).isNull() ? null : c.get(2).asText();
            String got = null;
            try {
                if (byConvert(from, to) != null) {
                    failures.add("\"" + from + "\" -> \"" + to + "\" has a conversion");
                }
            } catch (AstException e) {
                assertEquals(AstException.AST__BADUN, e.getStatus(), from + " -> " + to);
                got = e.getMsgText().split("\n", 2)[0];
                errors++;
            }
            if (!Objects.equals(want, got)) {
                failures.add("\"" + from + "\" -> \"" + to + "\": " + got + ", C gives " + want);
            }
        }
        assertEquals(158, cases.size());
        assertTrue(errors > 100, errors + " errors");
        assertTrue(failures.isEmpty(), failures.size() + " cases differ from C:\n" + String.join("\n", failures));
    }

    /** A SpecFrame with the given System and Unit. */
    private static SpecFrame specFrame(String system, String unit) {
        SpecFrame f = new SpecFrame();
        f.setSystem(system);
        f.setUnit(1, unit);
        return f;
    }

    @Test
    void specFrameUnitChangesMatchTheCLibrary() {
        JsonNode data = ProbeData.load("unit_mapper");
        double[] values = doubles(data.get("VALUES"));
        List<String> failures = new ArrayList<>();
        int ran = 0;
        for (JsonNode c : data.get("SPEC_CASES")) {
            ran++;
            String system = c.get(0).asText();
            String from = c.get(1).asText();
            String to = c.get(2).asText();
            FrameSet fs = specFrame(system, from).convert(specFrame(system, to), "");
            if (fs == null) {
                failures.add(system + " " + from + " -> " + to + ": no Mapping");
                continue;
            }
            Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
            double[] wantFwd = doubles(c.get(3).get(0));
            double[] wantInv = doubles(c.get(3).get(1));
            double[] fwd = map.tran1(values.length, values, true);
            double[] inv = map.tran1(values.length, values, false);
            if (!Arrays.equals(fwd, wantFwd) || !Arrays.equals(inv, wantInv)) {
                failures.add(system + " " + from + " -> " + to + ": forward " + Arrays.toString(fwd) + " inverse "
                        + Arrays.toString(inv) + ", C gives forward " + Arrays.toString(wantFwd) + " inverse "
                        + Arrays.toString(wantInv));
            }
        }
        assertEquals(24, ran);
        assertTrue(failures.isEmpty(), failures.size() + " cases differ from C:\n" + String.join("\n", failures));
    }

    @Test
    void zoomMapChainsSimplifyAsTheCLibraryDoes() {
        JsonNode data = ProbeData.load("unit_mapper");
        double[] values = doubles(data.get("VALUES"));
        List<String> failures = new ArrayList<>();
        for (JsonNode c : data.get("ZOOM_CASES")) {
            double[] factors = doubles(c.get(0));
            JsonNode inverted = c.get(1);
            Mapping chain = null;
            for (int i = 0; i < factors.length; i++) {
                ZoomMap z = new ZoomMap(1, factors[i]);
                if (inverted.get(i).asBoolean()) {
                    z.invert();
                }
                chain = chain == null ? z : new CmpMap(chain, z, true);
            }
            Mapping simplified = chain.simplify();
            double[] wantFwd = doubles(c.get(2).get(0));
            double[] wantInv = doubles(c.get(2).get(1));
            double[] fwd = simplified.tran1(values.length, values, true);
            double[] inv = simplified.tran1(values.length, values, false);
            if (!Arrays.equals(fwd, wantFwd) || !Arrays.equals(inv, wantInv)) {
                failures.add(Arrays.toString(factors) + " inverted " + inverted + ": forward " + Arrays.toString(fwd)
                        + " inverse " + Arrays.toString(inv) + ", C gives forward " + Arrays.toString(wantFwd)
                        + " inverse " + Arrays.toString(wantInv));
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " cases differ from C:\n" + String.join("\n", failures));
    }
}
