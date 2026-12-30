package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Attributes set, read, tested and cleared by name from strings, against the C library: a
 * translation of Rust {@code tests/test_attr_strings.rs}, whose cases come from the Rust
 * repository's {@code tools/oracle_fixtures/attr_strings_probe.c}, converted to {@code
 * oracle/attr_strings.json}. Each case starts from the Native text C wrote for the object (for a
 * FitsChan, the header's cards), applies C's {@code astSet}, {@code astSetC}, {@code astGetC},
 * {@code astTest} and {@code astClear} to it, and compares each value, or each error's status and
 * every message, and the object's dump afterwards.
 *
 * <p>Divergences from the Rust:
 *
 * <ul>
 *   <li>{@code plot_gap0} gets a used value whose grid fails. C's grid returns before clearing the
 *       LogTicks and LogLabel it set while it worked, so C's Plot keeps them; the grid here, as
 *       Rust's, puts them back, so the dump at the end of that case differs ({@code
 *       DUMP_EXCLUDED}).
 *   <li>Rust's {@code NO_RUST_VALUE_EXCLUDED} operations (Nobject, RefCount, and the Mapping flags
 *       of a Frame) are compared here, as this library has them as C does.
 * </ul>
 */
class AttrStringsOracleTest {

    /**
     * Cases whose dump at the end is not compared with C's, each with its reason; their operations
     * are still compared. {@code excludedDumpsStillDiffer} fails when one starts to match.
     */
    private static final Map<String, String> DUMP_EXCLUDED = Collections.singletonMap(
            "plot_gap0",
            "a get of a used value whose grid fails: C's grid returns before clearing the LogTicks and LogLabel it"
                    + " set while it worked, so C's Plot keeps them; the grid here puts them back");

    private static List<JsonNode> cases(String... prefixes) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode c : ProbeData.load("attr_strings").get("CASES")) {
            String name = c.get("name").asText();
            for (String p : prefixes) {
                if (name.startsWith(p)) {
                    out.add(c);
                    break;
                }
            }
        }
        return out;
    }

    /** What an operation gave, written as the table writes C's outcome. */
    static String outcome(JsonNode out) {
        String variant = out.get("variant").asText();
        switch (variant) {
            case "Done":
                return "Done";
            case "Value":
                return "Value(" + out.get("value").asText() + ")";
            case "Flag":
                return "Flag(" + out.get("value").asBoolean() + ")";
            case "Err": {
                JsonNode v = out.get("value");
                List<String> msgs = new ArrayList<>();
                for (JsonNode m : v.get(1)) {
                    msgs.add(m.asText());
                }
                return "Err(AST__" + v.get(0).get("variant").asText().toUpperCase(Locale.ROOT) + ", " + msgs + ")";
            }
            default:
                throw new IllegalStateException("unknown outcome " + variant);
        }
    }

    private static String error(AstException e) {
        return "Err(" + e.getStatusName() + ", " + HardeningOracleTest.messages(e) + ")";
    }

    /** Applies operation {@code op} to {@code obj}, giving its outcome as {@link #outcome} writes C's. */
    static String apply(AstObject obj, JsonNode op) {
        String variant = op.get("variant").asText();
        JsonNode v = op.get("value");
        try {
            switch (variant) {
                case "Set":
                    obj.set(v.asText());
                    return "Done";
                case "SetC":
                    obj.setC(v.get(0).asText(), v.get(1).asText());
                    return "Done";
                case "Get":
                    return "Value(" + obj.getC(v.asText()) + ")";
                case "Test":
                    return "Flag(" + obj.test(v.asText()) + ")";
                case "Clear":
                    obj.clear(v.asText());
                    return "Done";
                default:
                    throw new IllegalStateException("unknown operation " + variant);
            }
        } catch (AstException e) {
            return error(e);
        }
    }

    /**
     * The cases whose dump holds values that pass through {@code java.lang.Math}, each with the
     * reason: their numbers are compared to {@link #DRIFT_TOL}, the rest of the text exactly.
     */
    private static final Map<String, String> DUMP_DRIFT = dumpDrift();

    /**
     * The relative tolerance of the numbers of a {@link #DUMP_DRIFT} case. Changing a SkyFrame's
     * System through a FrameSet and back re-expresses its SkyRef twice, each time through a few
     * {@code sin}, {@code cos}, {@code atan2} and {@code asin} results, each within 2 ulp in either
     * library, and a 3x3 rotation of relative error at most 3 ulp, without cancellation: about 18
     * ulp in all, below 1e-14.
     */
    private static final double DRIFT_TOL = 1.0e-14;

    private static Map<String, String> dumpDrift() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("fs_aitoff", "the SkyRef re-expressed in ICRS and back to GALACTIC");
        m.put("plot_frameset", "the SkyRef re-expressed in ICRS and back to GALACTIC");
        m.put("plot_cgi_aitoff", "the SkyRef re-expressed in ICRS and back to GALACTIC");
        return m;
    }

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?");

    /** Whether the dumps are the same, or, for a {@link #DUMP_DRIFT} case, the same but for numbers within the tolerance. */
    private static boolean sameDump(String name, String c, String java) {
        if (c.equals(java)) {
            return true;
        }
        if (!DUMP_DRIFT.containsKey(name)) {
            return false;
        }
        String[] cl = c.split("\n", -1);
        String[] jl = java.split("\n", -1);
        if (cl.length != jl.length) {
            return false;
        }
        for (int i = 0; i < cl.length; i++) {
            if (cl[i].equals(jl[i])) {
                continue;
            }
            if (!NUMBER.matcher(cl[i])
                    .replaceAll("#")
                    .equals(NUMBER.matcher(jl[i]).replaceAll("#"))) {
                return false;
            }
            Matcher mc = NUMBER.matcher(cl[i]);
            Matcher mj = NUMBER.matcher(jl[i]);
            while (mc.find() && mj.find()) {
                double a = Double.parseDouble(mc.group());
                double b = Double.parseDouble(mj.group());
                if (Math.abs(a - b) > DRIFT_TOL * Math.abs(a)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The object of case {@code c}: read from its Native text, or a FitsChan of its cards. */
    private static AstObject object(JsonNode c) {
        String text = c.get("object").asText();
        if (c.get("fitschan").asBoolean()) {
            FitsChan fc = new FitsChan();
            String[] cards = text.split("\n", -1);
            int ncard = text.endsWith("\n") ? cards.length - 1 : cards.length;
            for (int i = 0; i < ncard; i++) {
                fc.putFits(cards[i], false);
            }
            fc.clear("Card");
            return fc;
        }
        AstObject obj = ChannelText.read(text);
        assertEquals(text, ChannelText.dump(obj), c.get("name").asText() + ": the object does not write as C wrote it");
        return obj;
    }

    /** Replays every case whose name starts with one of {@code prefixes}, failing with each difference from C. */
    private static void assertCasesMatchC(String... prefixes) {
        List<JsonNode> cs = cases(prefixes);
        assertFalse(cs.isEmpty(), "no case");
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cs) {
            String name = c.get("name").asText();
            AstObject obj = object(c);
            int i = 0;
            for (JsonNode pair : c.get("ops")) {
                String want = outcome(pair.get(1));
                String got = apply(obj, pair.get(0));
                if (!want.equals(got)) {
                    failures.add(name + " op " + i + " " + pair.get(0) + ":\n      C: " + want + "\n   Java: " + got);
                }
                i++;
            }
            if (!c.get("fitschan").asBoolean() && !DUMP_EXCLUDED.containsKey(name)) {
                String dump = ChannelText.dump(obj);
                if (!sameDump(name, c.get("dump").asText(), dump)) {
                    failures.add(
                            name + ": dump differs\n--- C\n" + c.get("dump").asText() + "--- Java\n" + dump);
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " differences from C:\n" + String.join("\n", failures));
    }

    @Test
    void objectAndMappingNamesMatchTheCLibrary() {
        assertCasesMatchC("frame2_", "frame1_object");
    }

    @Test
    void frameNamesMatchTheCLibrary() {
        assertCasesMatchC("frame_");
    }

    @Test
    void skyFrameNamesMatchTheCLibrary() {
        assertCasesMatchC("sky_");
    }

    @Test
    void spectralNamesMatchTheCLibrary() {
        assertCasesMatchC("spec_", "dsb_");
    }

    @Test
    void timeAndCompoundNamesMatchTheCLibrary() {
        assertCasesMatchC("time_", "cmp_");
    }

    @Test
    void frameSetNamesMatchTheCLibrary() {
        assertCasesMatchC("fs_");
    }

    @Test
    void plotNamesMatchTheCLibrary() {
        assertCasesMatchC("plot_");
    }

    @Test
    void fitsChanNamesMatchTheCLibrary() {
        assertCasesMatchC("fc_");
    }

    /**
     * Rust {@code an_unreadable_axis_value_without_an_index_is_an_error}: C's attribute functions
     * call each other without end for a Top, Bottom or Direction given without an index and with a
     * value that is not a number, on a Frame class of one axis that takes those names without an
     * index (a C quirk), so there is no C outcome to compare with; this library, as the Rust port,
     * reports the Axis object's error. Through a CmpFrame the error is the CmpFrame's own.
     */
    @Test
    void anUnreadableAxisValueWithoutAnIndexIsAnError() {
        SpecFrame spec = new SpecFrame();
        spec.set("System=FREQ");
        for (String setting : new String[] {"Top=high", "Bottom=low", "Direction=x"}) {
            AstException e = assertThrows(AstException.class, () -> spec.set(setting), setting);
            assertEquals(AstException.AST__BADAT, e.getStatus(), setting);
            assertEquals(
                    "astSet: The attribute setting \"" + setting.toLowerCase(Locale.ROOT) + "\" is invalid for a Axis.",
                    e.getMsgText());
        }
        spec.set("Top=5");
        assertEquals("5", spec.getC("Top"));
        CmpFrame cmp = new CmpFrame(spec, new SkyFrame());
        AstException e = assertThrows(AstException.class, () -> cmp.set("Top(1)=high"));
        assertEquals(
                "astSet: The attribute setting \"top(1)=high\" is invalid for the given CmpFrame.", e.getMsgText());
    }

    /**
     * Rust {@code units_that_are_not_ascii_do_not_panic}: text that is not ASCII, where a unit is
     * read, gives an error or a value, never any other exception. A Unit of {@code é} is accepted
     * unless there is a Label that is set, which is changed to suit the new Unit and so reads it.
     * C reads such a Unit through {@code isalpha} of a {@code char} that is negative, which is
     * undefined.
     */
    @Test
    void unitsThatAreNotAsciiGiveAnErrorOrAValue() {
        SpecFrame spec = new SpecFrame();
        spec.set("System=FREQ");
        for (String setting : new String[] {"RestFreq=1 \u00e9", "SpecOrigin=1 \u00e9", "RestFreq=1 m\u00e9"}) {
            assertThrows(AstException.class, () -> spec.set(setting), setting);
        }
        DSBSpecFrame dsb = new DSBSpecFrame();
        dsb.set("System=FREQ");
        assertThrows(AstException.class, () -> dsb.set("IF=1 \u00e9"));
        TimeFrame time = new TimeFrame();
        time.set("System=MJD");
        assertThrows(AstException.class, () -> time.set("TimeOrigin=1 \u00e9"));
        String[] units = {
            "\u00e9Hz",
            "km\u00e9/s",
            "\u00e9**2",
            "log(\u00e9)",
            "\u03bcm",
            "\u00c5",
            "\u00b0",
            "\u00e9 \u00e9",
            "(\u00e9)",
            "\u00e9^\u00e9",
            "sqrt(\u00e9)",
            "exp(\u00e9",
            "1\u00e9Hz",
            "\u00e9*m",
            "m/\u00e9",
            "\u00c5\u00c5",
            "10**\u00e9"
        };
        for (Frame frame : new Frame[] {spec, dsb, time}) {
            frame.set("Unit(1)=\u00e9");
            assertEquals("\u00e9", frame.getC("Unit(1)"));
            frame.clear("Unit(1)");
            frame.set("Label(1)=\u00e9");
            AstException e = assertThrows(AstException.class, () -> frame.set("Unit(1)=\u00e9"));
            assertEquals("Illegal character '\u00e9' found.", e.getMsgText().split("\n", 2)[0]);
            for (String unit : units) {
                for (Runnable r : new Runnable[] {
                    () -> frame.set("Unit(1)=" + unit),
                    () -> frame.getC("Unit(1)"),
                    () -> frame.getC("NormUnit(1)"),
                    () -> frame.getC("Label(1)")
                }) {
                    assertTrue(doneOrAstError(r), unit);
                }
            }
        }
        SpecFrame spec2 = new SpecFrame();
        spec2.set("System=FREQ");
        for (String unit :
                new String[] {"\u03bcm", "\u00c5", "kH\u00e9", "\u00e9**2", "log(\u00e9)", "\u00e9/\u00e9"}) {
            for (String attr : new String[] {"RestFreq", "SpecOrigin"}) {
                assertTrue(doneOrAstError(() -> spec2.set(attr + "=1 " + unit)), attr + " " + unit);
            }
        }
    }

    /** Runs {@code r}, giving true whether it finishes or throws an AstException; any other exception passes on. */
    private static boolean doneOrAstError(Runnable r) {
        try {
            r.run();
            return true;
        } catch (AstException e) {
            return e.getStatus() != 0;
        }
    }

    /**
     * Rust {@code unicode_units_convert}: a spectral axis in micrometres written with Greek mu
     * converts to one in Angstroms written with the Angstrom sign or A with ring above as one in
     * {@code um} converts to one in {@code Angstrom}, a departure from C, which knows only the
     * ASCII spellings.
     */
    @Test
    void unicodeUnitsConvert() {
        SpecFrame micro = new SpecFrame();
        micro.set("System=WAVE");
        micro.set("Unit=\u03bcm,Label=\u03bb (\u03bcm)");
        assertEquals("\u03bcm", micro.getC("Unit"));
        for (String angstrom : new String[] {"\u00c5", "\u212b"}) {
            SpecFrame ang = new SpecFrame();
            ang.set("System=WAVE");
            ang.setC("Unit", angstrom);
            FrameSet fs = micro.convert(ang, "");
            assertNotNull(fs, angstrom);
            double out = fs.tran1(1, new double[] {1.5}, true)[0];
            assertEquals(15000.0, out, 1.0e-8, angstrom);
        }
    }

    /**
     * A dump keeps the integer an attribute was given, also one with no meaning of its own, as {@code
     * PolyTan=5}. The text is what C's {@code astToString} gives. Rust's {@code
     * integer_settings_are_the_typed_values} and {@code typed_values_are_the_integers_of_c} are about its
     * enums; {@link #fitsChanNamesMatchTheCLibrary} compares the integers with C's.
     */
    @Test
    void aDumpKeepsTheIntegerOfASetting() {
        FitsChan fc = new FitsChan();
        fc.set("PolyTan=5,ForceTab=4,ReportLevel=7,SipOK=6,IgnoreBadAlt=3");
        String text = ChannelText.toCString(fc);
        String want = "Begin FitsChan\nRpLev = 7\nIsA Channel\nCard = 0\nFrcTab = 4\nIgBdAl = 3\n"
                + "PolyTan = 5\nSipOK = 6\nEnd FitsChan\n";
        assertEquals(want, text.replaceAll("(?m)^ +", ""));
        AstObject back = ChannelText.read(text);
        String[][] values = {
            {"PolyTan", "5"}, {"ForceTab", "4"}, {"SipOK", "6"}, {"IgnoreBadAlt", "3"}, {"ReportLevel", "7"}
        };
        for (String[] value : values) {
            assertEquals(value[1], back.getC(value[0]), value[0]);
            assertTrue(back.test(value[0]), value[0]);
        }
        assertFalse(back.test("SipReplace"));
    }

    /** The excluded dumps still differ from C's. */
    @Test
    void excludedDumpsStillDiffer() {
        for (JsonNode c : ProbeData.load("attr_strings").get("CASES")) {
            String name = c.get("name").asText();
            if (DUMP_EXCLUDED.containsKey(name)) {
                AstObject obj = object(c);
                for (JsonNode pair : c.get("ops")) {
                    apply(obj, pair.get(0));
                }
                assertNotEquals(
                        c.get("dump").asText(),
                        ChannelText.dump(obj),
                        name + " now matches C; remove it from DUMP_EXCLUDED (" + DUMP_EXCLUDED.get(name) + ")");
            }
        }
    }

    /**
     * A setting without '=' is refused by the Object C passes it to at last: the current Frame of a
     * FrameSet and the Frame of a Region, with a message of its own from a CmpFrame. The messages are
     * those C at {@code b8c42f7b} gives for {@code astSet} with each of these settings.
     */
    @Test
    void aSettingWithoutAValueIsRefusedByTheObjectItReaches() {
        CmpFrame cmp = new CmpFrame(new Frame(2), new Frame(1));
        AstObject[] objects = {
            new Frame(3),
            new FrameSet(new Frame(3)),
            cmp,
            new FrameSet(cmp),
            new SkyFrame(),
            new FrameSet(new SkyFrame()),
            new Box(new Frame(2), 1, new double[] {0, 0}, new double[] {1, 1}, null),
            new CmpFrame(new SkyFrame(), new Frame(1))
        };
        String[] by = {
            "a Frame",
            "a Frame",
            "the given CmpFrame",
            "the given CmpFrame",
            "a SkyFrame",
            "a SkyFrame",
            "a Frame",
            "the given CmpFrame"
        };
        for (int i = 0; i < objects.length; i++) {
            AstObject obj = objects[i];
            for (String setting : new String[] {"norm(1)", "fred", "label(9)", "gap(3)"}) {
                AstException e = assertThrows(AstException.class, () -> obj.set(setting));
                assertEquals(AstException.AST__BADAT, e.getStatus());
                assertEquals(
                        "astSet: The attribute setting \"" + setting + "\" is invalid for " + by[i] + ".",
                        e.getMsgText());
            }
        }
    }

    /** Every case but the Plot ones is replayed by a test above. */
    @Test
    void everyCaseIsReplayed() {
        String[] prefixes = {
            "frame2_", "frame1_object", "frame_", "sky_", "spec_", "dsb_", "time_", "cmp_", "fs_", "fc_"
        };
        int n = 0;
        for (JsonNode c : ProbeData.load("attr_strings").get("CASES")) {
            String name = c.get("name").asText();
            boolean replayed = false;
            for (String p : prefixes) {
                replayed |= name.startsWith(p);
            }
            assertTrue(replayed || name.startsWith("plot_"), "no test replays the case " + name);
            n += replayed ? 1 : 0;
        }
        assertEquals(47, n);
    }
}
