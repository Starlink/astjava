package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.FreshThread;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The attributes of a Plot3D set, got, tested and cleared by name, against C ({@code
 * oracle/plot3d_attr_strings.json}, from {@code
 * tools/oracle_fixtures/plot3d_attr_strings_probe.c}): the outcome of each operation, and the
 * Plot3D's dump after each case. A translation of the attribute-string tests of Rust {@code
 * tests/test_plot3d.rs}.
 */
class Plot3DStringsOracleTest {

    private static final JsonNode CASES = ProbeData.load("plot3d_attr_strings").get("CASES");

    /**
     * The case whose dump differs from C's: the invisible grid that brings one of the three Plots up
     * to date fails, and C's grid returns without clearing the LogTicks and LogLabel it set while it
     * worked, which the Plot keeps; the grid here puts them back.
     */
    private static final String DUMP_DIFFERS = "update_fails";

    /** Whether an operation reads a value that a grid of the Plot3D itself works out. */
    private static boolean readsAGridsValue(String name, JsonNode op) {
        String attribute = op.get("value").asText();
        return "drawn_defaults".equals(name) && attribute.indexOf('_') < 0 && !attribute.contains("(4)");
    }

    private static String[] pair(JsonNode n) {
        return new String[] {n.get(0).asText(), n.get(1).asText()};
    }

    /** What an operation gives, as {@link #wanted} writes what C gives. */
    private static String apply(Plot3D p, JsonNode op) {
        JsonNode v = op.get("value");
        String variant = op.get("variant").asText();
        try {
            switch (variant) {
                case "Set":
                    p.set(v.asText());
                    return "done";
                case "SetC":
                    p.setC(pair(v)[0], pair(v)[1]);
                    return "done";
                case "Get":
                    return "value " + p.getC(v.asText());
                case "Test":
                    return "flag " + p.test(v.asText());
                case "Clear":
                    p.clear(v.asText());
                    return "done";
                case "PlaneGet":
                    return "value "
                            + p.plane(Plot3DCases.PLANES[v.get(0).asInt()]).getC(pair(v)[1]);
                case "PlaneTest":
                    return "flag "
                            + p.plane(Plot3DCases.PLANES[v.get(0).asInt()]).test(pair(v)[1]);
                default:
                    throw new IllegalArgumentException("unknown operation " + variant);
            }
        } catch (AstException e) {
            return "error " + e.getStatus() + " " + e.getMsgText();
        }
    }

    private static String wanted(JsonNode out) {
        JsonNode v = out.get("value");
        String variant = out.get("variant").asText();
        switch (variant) {
            case "Done":
                return "done";
            case "Value":
                return "value " + v.asText();
            case "Flag":
                return "flag " + v.asBoolean();
            case "Err":
                List<String> messages = new ArrayList<>();
                for (JsonNode m : v.get(1)) {
                    messages.add(m.asText());
                }
                return "error " + Plot3DCases.status(v.get(0).get("variant").asText()) + " "
                        + String.join("\n", messages);
            default:
                throw new IllegalArgumentException("unknown outcome " + variant);
        }
    }

    @Test
    void attributeStringsMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : CASES) {
                String name = c.get("name").asText();
                Plot3D p = Plot3DCases.attrsStart(c.get("object").asText());
                for (JsonNode pair : c.get("ops")) {
                    n++;
                    String got = apply(p, pair.get(0));
                    String want = wanted(pair.get(1));
                    if (!got.equals(want) && !readsAGridsValue(name, pair.get(0))) {
                        failures.add(name + ": " + pair.get(0) + ":\n  got " + got + "\n  C   " + want);
                    }
                }
                boolean same = ChannelText.toCString(p).equals(c.get("dump").asText());
                if (same == DUMP_DIFFERS.equals(name)) {
                    failures.add(name + ": the dump " + (same ? "matches C's now" : "differs from C's"));
                }
            }
            assertEquals(Collections.emptyList(), failures);
            assertEquals(9, CASES.size());
            assertEquals(362, n);
        });
    }

    /** C's {@code testplot3dattr.c}: a plane's suffix, in either spelling, reaches that Plot and no other. */
    @Test
    void suffixesReachThePlotsTheyName() {
        Plot3D p = new Plot3D(
                new Frame(3), new float[] {0f, 0f, 0f, 1f, 1f, 1f}, new double[] {0.5, 0.5, 0.5, 10.5, 10.5, 10.5});
        p.set("Colour_XZ(Border)=3");
        assertEquals(3, p.plane(Plot3D.XZ).getI("Colour(Border)"));
        assertFalse(p.plane(Plot3D.YZ).test("Colour(Border)"));
        assertFalse(p.plane(Plot3D.XY).test("Colour(Border)"));
        p.clear("Colour_ZX(Border)");
        for (int plane : Plot3DCases.PLANES) {
            assertFalse(p.plane(plane).test("Colour(Border)"), "plane " + plane);
        }
        p.set("Width_YZ(Border)=2");
        assertEquals("2", p.getC("Width_YZ(Border)"));
        assertEquals("1", p.getC("Width_XZ(Border)"));
        assertTrue(p.test("Width_ZY(Border)"));
        assertFalse(p.test("Width_XZ(Border)"));
    }

    /** A name before a suffix has at most 49 letters, and the name passed on is cut to 49 characters. */
    @Test
    void namesAreReadAsCReadsThem() {
        Plot3D p = Plot3DCases.attrsStart("null");
        String long49 = String.join("", Collections.nCopies(49, "x"));
        AstException e = assertThrows(AstException.class, () -> p.getC(long49 + "_xy"));
        assertTrue(e.getMsgText().contains("\"" + long49 + "\""), e.getMsgText());
        e = assertThrows(AstException.class, () -> p.getC(long49 + "x_xy"));
        assertTrue(e.getMsgText().contains("\"" + long49 + "x_xy\""), e.getMsgText());
        String digits = String.join("", Collections.nCopies(60, "1"));
        e = assertThrows(AstException.class, () -> p.getC("fred_xy(" + digits + ")"));
        assertTrue(e.getMsgText().contains("\"fred(" + digits.substring(0, 44) + "\""), e.getMsgText());
        assertNotEquals("", p.getC("Title_XY"));
    }
}
