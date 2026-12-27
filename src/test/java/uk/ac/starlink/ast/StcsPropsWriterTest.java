package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The layout of the STC-S written (the unit tests of Rust's {@code stcschan/write.rs}). */
class StcsPropsWriterTest {

    private static List<String> written(KeyMap props, int length, int indent) throws IOException {
        MemoryStcsChan chan = new MemoryStcsChan();
        chan.setStcsLength(length);
        chan.setIndent(indent);
        StcsPropsWriter.write(chan, props);
        return chan.written;
    }

    private static void assertWritten(KeyMap props, int length, int indent, String... lines) throws IOException {
        assertEquals(Arrays.asList(lines), written(props, length, indent));
    }

    /** A KeyMap of the keys and values given in turn. */
    private static KeyMap keyMap(String... entries) {
        KeyMap map = new KeyMap();
        for (int i = 0; i < entries.length; i += 2) {
            map.mapPut0C(entries[i], entries[i + 1], null);
        }
        return map;
    }

    private static KeyMap withSpace(KeyMap space) {
        KeyMap props = new KeyMap();
        props.mapPut0A("SPACE_PROPS", space, null);
        return props;
    }

    private static KeyMap circle(String refpos) {
        return withSpace(keyMap("ID", "Circle", "FRAME", "ICRS", "REFPOS", refpos, "CENTRE", "10 20", "RADIUS", "1"));
    }

    @Test
    void thereIsOneLineIfIndentIsZero() throws IOException {
        assertWritten(circle("TOPOCENTER"), 70, 0, "Circle ICRS TOPOCENTER 10 20 1 ");
        assertWritten(circle("TOPOCENTER"), 10, 0, "Circle ICRS TOPOCENTER 10 20 1 ");
    }

    @Test
    void aLineHoldsStcsLengthCharacters() throws IOException {
        assertWritten(circle("TOPOCENTER"), 31, 1, "Circle ICRS TOPOCENTER 10 20 1 ");
        assertWritten(circle("TOPOCENTER"), 30, 1, "Circle ICRS TOPOCENTER 10 20 1");
        assertWritten(circle("TOPOCENTER"), 20, 1, "Circle ICRS ", "   TOPOCENTER 10 20 ", "   1 ");
    }

    @Test
    void aWordLongerThanALineIsNotMoved() throws IOException {
        assertWritten(circle("ABCDEFGHIJKLMNOPQRST"), 10, 1, "Circle ", "   ICRS ABCDEFGHIJKLMNOPQRST", "   10 20 1");
    }

    @Test
    void eachSubPhraseHasALineIfIndentIsNotZero() throws IOException {
        KeyMap props = circle("TOPOCENTER");
        props.mapPut0A(
                "TIME_PROPS",
                keyMap(
                        "ID", "TimeInterval",
                        "TIMESCALE", "TT",
                        "START", "1996-01-01T00:00:00",
                        "STOP", "1996-01-01T00:30:00"),
                null);
        String time = "TimeInterval TT 1996-01-01T00:00:00 1996-01-01T00:30:00 ";
        String space = "Circle ICRS TOPOCENTER 10 20 1 ";
        assertWritten(props, 70, 1, time, space);
        assertWritten(props, 70, 0, time + space);
    }

    @Test
    void eachRegionOfACompoundOneHasALineIfIndentIsNotZero() throws IOException {
        KeyMap union = keyMap("ID", "Union", "FRAME", "ICRS");
        union.mapPut0I("NREG", 2, null);
        union.mapPut0A("REGION1", keyMap("ID", "Circle", "CENTRE", "1 2", "RADIUS", "3"), null);
        union.mapPut0A("REGION2", keyMap("ID", "Box", "CENTRE", "4 5", "BSIZE", "6 7"), null);
        KeyMap props = withSpace(union);
        assertWritten(props, 70, 1, "Union ICRS ( ", "      Circle 1 2 3 ", "      Box 4 5 6 7 ", "   ) ");
        assertWritten(props, 70, 0, "Union ICRS ( Circle 1 2 3 Box 4 5 6 7 ) ");
    }

    private static void assertFails(int status, String message, KeyMap props) {
        AstException e = assertThrows(AstException.class, () -> written(props, 70, 0));
        assertEquals(status, e.getStatus());
        assertTrue(e.getMsgText().startsWith(message), e.getMessage());
    }

    @Test
    void aShapeMustBeKnownAndHaveItsProperties() {
        assertFails(
                AstException.AST__INTER,
                "astWrite(StcsChan): No Convex support yet",
                withSpace(keyMap("ID", "Convex")));
        assertFails(
                AstException.AST__INTER,
                "astWrite(StcsChan): Illegal 'spaceid' value",
                withSpace(keyMap("ID", "Blob")));
        assertFails(AstException.AST__MPKER, "", withSpace(keyMap("ID", "Circle", "CENTRE", "1 2")));
        assertFails(
                AstException.AST__INTER,
                "astWrite(StcsChan): The 'SPACE_PROPS' property is not a KeyMap",
                props("SPACE_PROPS", new SkyFrame()));
    }

    private static KeyMap props(String key, AstObject value) {
        KeyMap map = new KeyMap();
        map.mapPut0A(key, value, null);
        return map;
    }

    // ------------------------------------------------------------------
    // Numbers
    // ------------------------------------------------------------------

    @Test
    void aNumberTooLongIsWrittenWithTheDigitsOfADouble() {
        assertEquals("1.23e+03", StcsWriter.formatValue("%.3g", 1234.5));
        assertEquals("0.33333333333333331", StcsWriter.formatValue("%.300f", 1.0 / 3.0));
        assertEquals("1e+100", StcsWriter.formatValue("%.0f", 1.0E100));
        assertEquals("1.00000000000", StcsWriter.formatValue("%.11f", 1.0));
    }

    @Test
    void theFormatIsThatOfTheNumberThereAlready() {
        KeyMap three = keyMap("CENTRE", "10.25 -3e2 7.125");
        assertEquals("%.2f", StcsWriter.getFmt("CENTRE", three, 0, 7));
        assertEquals("%.1g", StcsWriter.getFmt("CENTRE", three, 1, 7));
        assertEquals("%.2f", StcsWriter.getFmt("CENTRE", three, 2, 7));
        KeyMap two = keyMap("CENTRE", "10.25 -3e2");
        assertEquals("%.2f", StcsWriter.getFmt("CENTRE", two, 1, 7));
        assertEquals("%.7g", StcsWriter.getFmt("RADIUS", two, 0, 7));
    }
}
