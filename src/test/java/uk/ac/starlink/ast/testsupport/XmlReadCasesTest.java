package uk.ac.starlink.ast.testsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.Test;

class XmlReadCasesTest {

    private static Map<String, XmlReadCases.Case> parse(String text) {
        return XmlReadCases.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void casesHaveTheirLinesAndSettings() {
        Map<String, XmlReadCases.Case> cases =
                parse("# a comment\n== a\n<x>\n# another\n</x>\n== b skip=1,0 format=quoted\n<y/>\n");
        assertEquals(Arrays.asList("a", "b"), Arrays.asList(cases.keySet().toArray()));
        XmlReadCases.Case a = cases.get("a");
        assertEquals(Arrays.asList("<x>", "</x>"), a.lines);
        assertEquals(Collections.singletonList(0), a.skips);
        assertNull(a.format);
        XmlReadCases.Case b = cases.get("b");
        assertEquals(Arrays.asList(1, 0), b.skips);
        assertEquals("quoted", b.format);
    }

    @Test
    void escapesStandForTheirCharacters() {
        XmlReadCases.Case c =
                parse("== e\na\\tb\\rc\\\\d\\x01\\xC3\\xA9\\x23é\n").get("e");
        assertEquals(Collections.singletonList("a\tb\rc\\d\u0001é#é"), c.lines);
    }

    @Test
    void malformedFilesAreRefused() {
        assertThrows(IllegalStateException.class, () -> parse("== a\n== a\n"));
        assertThrows(IllegalStateException.class, () -> parse("== a nope=1\n"));
        assertThrows(IllegalStateException.class, () -> parse("== a\n\\q\n"));
    }

    /** A bad escape is refused naming the case and giving the line, a {@code \\x} whose digits are not hexadecimal among them. */
    @Test
    void aBadEscapeNamesTheCaseAndLine() {
        for (String line : new String[] {"a\\xZZb", "a\\x4", "a\\x4g", "a\\q"}) {
            IllegalStateException e = assertThrows(IllegalStateException.class, () -> parse("== e\n" + line + "\n"));
            assertEquals("Bad escape in case e: " + line, e.getMessage());
        }
    }

    @Test
    void theCommittedFileHasCases() {
        Map<String, XmlReadCases.Case> cases = XmlReadCases.load();
        assertTrue(cases.keySet().stream()
                .allMatch(n -> n.startsWith("c-") || n.startsWith("std-") || n.startsWith("obj-")));
    }
}
