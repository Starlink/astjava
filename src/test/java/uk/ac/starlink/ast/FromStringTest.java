package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * {@code AstObject.fromString}, C's {@code astFromString}, against {@code
 * probes/from_string_probe.c}, and the round trip of C's {@code ast_tester/testobject.c}.
 */
class FromStringTest {

    private static final Map<String, String> PROBE = ProbeOutput.load("from_string_probe");

    private static final String ZOOM = " Begin ZoomMap\n    Nin = 2\n IsA Mapping\n    Zoom = 5\n End ZoomMap\n";
    private static final String UNIT = " Begin UnitMap\n    Nin = 1\n IsA Mapping\n End UnitMap\n";

    private static void assertRead(String name, String text) {
        String got;
        try {
            AstObject obj = AstObject.fromString(text);
            got = "status 0\n" + (obj == null ? "none\n" : obj.toString());
        } catch (AstException e) {
            got = "status " + e.getStatus() + "\nnone\n";
        }
        assertEquals(PROBE.get(name), got.replaceAll(" +\n", "\n"), name);
    }

    @Test
    void textIsReadAsC() {
        assertRead("object", ZOOM);
        assertRead("first of two", ZOOM + UNIT);
        assertRead("text before", "a line that is not part of an Object\n" + UNIT);
        assertRead("empty", "");
        assertRead("no object", "nothing here\n");
        assertRead("cut short", " Begin ZoomMap\n    Nin = 2\n IsA Mapping\n");
        assertRead("unknown class", " Begin NoSuchMap\n End NoSuchMap\n");
        assertEquals(7, PROBE.size(), "probe cases");
    }

    /** C's {@code TestCheckToString}, with a title that is not ASCII. */
    @Test
    void anObjectSurvivesTheRoundTrip() {
        SkyFrame galactic = new SkyFrame();
        galactic.set("System=GALACTIC, Title=Étoile");
        FrameSet fs = new SkyFrame().convert(galactic, "");
        String text = fs.toString();
        AstObject back = AstObject.fromString(text);
        assertEquals(fs, back);
        assertEquals(text, back.toString());
    }

    @Test
    void nullTextIsRefused() {
        assertThrows(NullPointerException.class, () -> AstObject.fromString(null));
    }
}
