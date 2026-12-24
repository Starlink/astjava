package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * The KeyMap of associated data an Object may carry ({@link AstObject#assocKeyMap}), against C.
 *
 * <p>The cases of {@code oracle/assoc_keymap.json} are those of the Rust port's {@code
 * test_assoc_keymap_oracle.rs}, captured from C: each holds the dump of an Object that carries a
 * KeyMap, and what C gives when the Object is written again, copied, inverted, simplified, split,
 * compared, or written by an XmlChan or a FitsChan. Those of {@code probes/assoc_keymap_probe.c}
 * hold those the Rust port leaves out: a Frame cast into an ancestor class, and the KeyMap of an
 * Axis, of the points of a Region and one that is a Table, all of which C keeps.
 */
class AssocKeyMapTest {

    private static final JsonNode CASES = ProbeData.load("assoc_keymap").get("CASES");

    private static final Map<String, String> PROBE = ProbeOutput.load("assoc_keymap_probe");

    /** A dump C did not write: it holds an empty KeyMap, which C never writes. */
    private static final String EDITED = "frame_empty_keymap";

    /** What this library gives for the case {@code name} on the Object {@code obj}. */
    private static String result(String name, AstObject obj) throws IOException {
        if (name.endsWith("_reread") || EDITED.equals(name) || "ident_and_keymap".equals(name)) {
            return ChannelText.dump(obj);
        }
        if (name.contains("_simplify")) {
            return ChannelText.dump(((Mapping) obj).simplify());
        }
        switch (name) {
            case "frame_copy":
                return ChannelText.dump(obj.copy());
            case "zoom_invert":
                ((Mapping) obj).invert();
                return ChannelText.dump(obj);
            case "equal_with_and_without":
                return Boolean.toString(obj.equalTo(new ZoomMap(1, 2.0)));
            case "mapsplit_component":
            case "mapsplit_whole":
                return ChannelText.dump(((Mapping) obj).mapSplit(new int[] {1}, new int[2]));
            case "xmlchan_write":
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                new XmlChan(null, out).write(obj);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            case "fitschan_native_write":
                return nativeCards(obj);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    private static String nativeCards(AstObject obj) throws IOException {
        FitsChan fc = new FitsChan();
        fc.setEncoding("NATIVE");
        fc.write(obj);
        StringBuilder sb = new StringBuilder();
        fc.clear("Card");
        for (String card = fc.findFits("%f", true); card != null; card = fc.findFits("%f", true)) {
            sb.append(card).append('\n');
        }
        return sb.toString();
    }

    @Test
    void everyCaseMatchesC() throws IOException {
        assertEquals(27, CASES.size());
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            assertEquals(
                    c.get(2).textValue(), result(name, ChannelText.read(c.get(1).textValue())), name);
        }
    }

    /** Every dump C wrote is what this library writes for the Object it holds. */
    @Test
    void everyDumpReadsBackToItself() {
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue();
            String dump = c.get(1).textValue();
            if (!EDITED.equals(name)) {
                assertEquals(dump, ChannelText.dump(ChannelText.read(dump)), name);
            }
        }
    }

    private static AstObject probeInput(String name) {
        return ChannelText.read(PROBE.get(name + "_in"));
    }

    private static void checkProbe(String name, AstObject result) {
        assertEquals(PROBE.get(name), ChannelText.dump(result).replaceAll("[ \t]+\n", "\n"), name);
    }

    /** The KeyMap of an Axis, and one that is a Table, are kept, as in C. */
    @Test
    void partsKeepTheirsAsInC() {
        checkProbe("frame_axis", probeInput("frame_axis"));
        checkProbe("frame_axis_copy", probeInput("frame_axis").copy());
        checkProbe("table", probeInput("table"));
    }

    /**
     * The KeyMap of a Region's PointSet, which only an edited dump can have, is dropped, where C
     * keeps it: a Region holds the coordinates of its points alone.
     */
    @Test
    void thatOfTheRegionsPointsIsDropped() {
        String c = PROBE.get("region_points");
        int start = c.indexOf("          KeyMap =");
        int end = c.indexOf("          Npoint =");
        assertTrue(start > 0 && end > start, c);
        String dump = ChannelText.dump(probeInput("region_points")).replaceAll("[ \t]+\n", "\n");
        assertEquals(c.substring(0, start) + c.substring(end), dump);
    }

    /** A Frame cast into the class of one of its ancestors takes the KeyMap with it (C's {@code astCastCopy}). */
    @Test
    void aCastKeepsItAsInC() {
        Frame plain = new Frame(2);
        checkProbe("cast_skyframe", ((Frame) probeInput("cast_skyframe")).cast(plain));
        checkProbe("cast_dsbspecframe", ((Frame) probeInput("cast_dsbspecframe")).cast(new SpecFrame()));
        checkProbe(
                "cast_specfluxframe",
                ((Frame) probeInput("cast_specfluxframe")).cast(new CmpFrame(new Frame(1), new Frame(1))));
        checkProbe("cast_plot", ((Frame) probeInput("cast_plot")).cast(new FrameSet(plain)));
    }

    @Test
    void itIsMadeWhenFirstAskedFor() {
        ZoomMap map = new ZoomMap(1, 2.0);
        assertFalse(map.hasAssocKeyMap());
        KeyMap km = map.assocKeyMap();
        assertTrue(map.hasAssocKeyMap());
        assertEquals(0, km.mapSize());
        assertSame(km, map.assocKeyMap());
    }

    @Test
    void aCopyHasItsOwnKeyMap() {
        ZoomMap map = new ZoomMap(1, 2.0);
        map.assocKeyMap().mapPut0I("answer", 42, null);
        ZoomMap copy = (ZoomMap) map.copy();
        assertNotSame(map.assocKeyMap(), copy.assocKeyMap());
        copy.assocKeyMap().mapPut0I("other", 1, null);
        copy.assocKeyMap().mapPut0I("answer", 7, null);
        assertEquals(1, map.assocKeyMap().mapSize());
        assertEquals(42, map.assocKeyMap().mapGet0I("answer").intValue());
        Frame cast = ((Frame) probeInput("cast_skyframe")).cast(new Frame(2));
        cast.assocKeyMap().mapPut0I("answer", 7, null);
        assertEquals(7, cast.assocKeyMap().mapGet0I("answer").intValue());
        assertFalse(new ZoomMap(1, 2.0).copy().hasAssocKeyMap());
    }

    @Test
    void anEmptyKeyMapIsNotWritten() {
        ZoomMap map = new ZoomMap(1, 2.0);
        String plain = ChannelText.dump(map);
        assertEquals(0, map.assocKeyMap().mapSize());
        assertEquals(plain, ChannelText.dump(map));
    }

    @Test
    void equalityIgnoresTheKeyMap() {
        ZoomMap map = new ZoomMap(1, 2.0);
        ZoomMap with = new ZoomMap(1, 2.0);
        with.assocKeyMap().mapPut0I("answer", 42, null);
        assertTrue(map.equalTo(with));
        assertTrue(with.equalTo(map));
    }
}
