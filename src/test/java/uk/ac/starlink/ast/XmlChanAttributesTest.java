package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Tests of XmlChan's attributes, its Native dump and load and its copy: translations of Rust
 * {@code tests/test_xmlchan.rs} {@code attributes} and the XmlChan tests of {@code
 * channel/mod.rs}, and the cases of {@code xmlchan_attrib_probe.c}, which gives C's values.
 */
class XmlChanAttributesTest {

    private static final Map<String, String> PROBE = ProbeOutput.load("xmlchan_attrib_probe");

    /** The messages C's errors are reported with, which follow the {@code !} lines of a case. */
    private static List<String> cMessages(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            if (line.startsWith("!  ")) {
                out.add(line.substring(3));
            }
        }
        return out;
    }

    /** A case's text without C's error reports, as the test makes it, with each status number removed. */
    private static String cText(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (!line.startsWith("!") && !line.isEmpty()) {
                sb.append(line.replaceAll("status \\d+", "status")).append('\n');
            }
        }
        return sb.toString();
    }

    /** The message of {@code e} without the status name jniast appends. */
    private static String message(AstException e) {
        return e.getMessage().replaceAll(" \\(AST__[A-Z0-9_]+\\)$", "");
    }

    /** The first line of {@code text}. */
    private static String firstLine(String text) {
        int nl = text.indexOf('\n');
        return nl < 0 ? text : text.substring(0, nl);
    }

    /** The lines of the probe's {@code report}: the value of {@code attr} and whether it is set. */
    private static void report(XmlChan chan, String attr, StringBuilder sb) {
        sb.append(String.format("get %s: [%s]\ntest %s: %d\n", attr, chan.getC(attr), attr, chan.test(attr) ? 1 : 0));
    }

    /** The Native text of {@code obj} written through a Channel, as {@code astShow} writes it. */
    private static String dump(AstObject obj) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new Channel(null, out).write(obj);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** The first Object read from {@code text} through a Channel. */
    private static AstObject read(String text) throws IOException {
        return new Channel(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), null).read();
    }

    private static XmlChan chan() {
        return new XmlChan(null, null);
    }

    /** The probe's {@code set}: the setting, then the attribute, then its clearing. */
    private static void checkSetting(String setting, String attr) {
        XmlChan chan = chan();
        List<String> messages = new ArrayList<>();
        StringBuilder sb = new StringBuilder(String.format("== set %s\n", setting));
        try {
            chan.set(setting);
        } catch (AstException e) {
            sb.append("status\n");
            messages.add(message(e));
        }
        report(chan, attr, sb);
        sb.append(String.format("== clear after %s\n", setting));
        chan.clear(attr);
        report(chan, attr, sb);
        String c = PROBE.get("set " + setting);
        String cleared = PROBE.get("clear after " + setting);
        assertEquals(
                cText("== set " + setting + "\n" + c + "== clear after " + setting + "\n" + cleared), sb.toString());
        assertEquals(cMessages(c), messages);
    }

    @Test
    void defaultsMatchTheCClass() {
        XmlChan chan = chan();
        assertEquals("NATIVE", chan.getXmlFormat());
        assertEquals(0, chan.getXmlLength());
        assertEquals("", chan.getXmlPrefix());
        assertFalse(chan.getComment());
        assertEquals(-1, chan.getFull());
        assertEquals(0, chan.getIndent());
        assertFalse(chan.test("XmlFormat") || chan.test("XmlLength") || chan.test("XmlPrefix"));
        assertNull(chan.warnings());
        StringBuilder sb = new StringBuilder("== defaults\n");
        for (String attr : new String[] {"XmlFormat", "XmlLength", "XmlPrefix", "Comment", "Full", "Indent"}) {
            report(chan, attr, sb);
        }
        assertEquals(PROBE.get("defaults"), sb.substring(sb.indexOf("\n") + 1));
    }

    @Test
    void setTestClearCycle() {
        XmlChan chan = chan();

        chan.setXmlFormat("quoted");
        assertTrue(chan.test("XmlFormat"));
        assertEquals("QUOTED", chan.getXmlFormat());
        chan.clear("XmlFormat");
        assertFalse(chan.test("XmlFormat"));
        assertEquals("NATIVE", chan.getXmlFormat());

        chan.setXmlLength(72);
        assertTrue(chan.test("XmlLength"));
        assertEquals(72, chan.getXmlLength());
        chan.clear("XmlLength");
        assertFalse(chan.test("XmlLength"));
        assertEquals(0, chan.getXmlLength());

        chan.setXmlPrefix("ast");
        assertTrue(chan.test("XmlPrefix"));
        assertEquals("ast", chan.getXmlPrefix());
        chan.clear("XmlPrefix");
        assertFalse(chan.test("XmlPrefix"));
        assertEquals("", chan.getXmlPrefix());
    }

    @Test
    void negativeLengthIsStoredAsZero() {
        XmlChan chan = chan();
        chan.setXmlLength(-5);
        assertEquals(0, chan.getXmlLength());
        assertTrue(chan.test("XmlLength"));
    }

    @Test
    void everyProbeSettingGivesCsValues() {
        String[][] settings = {
            {"XmlFormat=quoted", "XmlFormat"},
            {"XmlFormat=Ivoa", "XmlFormat"},
            {"XmlFormat=NATIVE", "XmlFormat"},
            {"XmlFormat=Q", "XmlFormat"},
            {"XmlFormat=QUOTEDX", "XmlFormat"},
            {"XmlFormat=", "XmlFormat"},
            {"XmlFormat=junk", "XmlFormat"},
            {"XmlLength=-5", "XmlLength"},
            {"XmlLength=72", "XmlLength"},
            {"XmlLength=72x", "XmlLength"},
            {"XmlPrefix=ast", "XmlPrefix"},
            {"XmlPrefix=", "XmlPrefix"},
            {"Comment=1", "Comment"},
            {"Full=1", "Full"},
            {"Indent=2", "Indent"},
        };
        for (String[] s : settings) {
            checkSetting(s[0], s[1]);
        }
    }

    @Test
    void anUnknownFormatFailsWithCsBadatText() {
        XmlChan chan = chan();
        AstException e = assertThrows(AstException.class, () -> chan.setXmlFormat("junk"));
        assertEquals(AstException.AST__BADAT, e.getStatus());
        assertEquals("astSet(XmlChan): Unknown XML format 'junk' requested for a XmlChan.", message(e));
        assertFalse(chan.test("XmlFormat"));
    }

    @Test
    void xmlIndentIsIndent() {
        XmlChan chan = chan();
        assertFalse(chan.getXmlIndent());
        chan.setXmlIndent(true);
        assertEquals("1", chan.getC("Indent"));
        assertTrue(chan.test("Indent"));
        assertTrue(chan.getXmlIndent());
        chan.set("Indent=5");
        assertTrue(chan.getXmlIndent());
        chan.setXmlIndent(false);
        assertEquals("0", chan.getC("Indent"));
        assertTrue(chan.test("Indent"));
        assertFalse(chan.getXmlIndent());
    }

    @Test
    void xmlIndentIsNotAnAttribute() {
        XmlChan chan = chan();
        String c = PROBE.get("XmlIndent");
        List<String> messages = cMessages(c);
        assertEquals(3, messages.size());
        assertEquals(messages.get(0), message(assertThrows(AstException.class, () -> chan.getC("XmlIndent"))));
        assertEquals(messages.get(1), message(assertThrows(AstException.class, () -> chan.test("XmlIndent"))));
        assertEquals(messages.get(2), message(assertThrows(AstException.class, () -> chan.set("XmlIndent=1"))));
    }

    @Test
    void dumpsAsTheCCorpusInputs() throws IOException {
        assertEquals(Fixtures.read("xml/xmlchan-default.native"), dump(chan()));
        XmlChan chan = chan();
        chan.setXmlLength(60);
        chan.setXmlFormat("quoted");
        chan.setXmlPrefix("ast");
        assertEquals(Fixtures.read("xml/xmlchan.native"), dump(chan));
    }

    @Test
    void dumpsAsTheProbeShows() throws IOException {
        assertEquals(PROBE.get("show default"), ProbeOutput.trimLines(dump(chan())));
        XmlChan chan = chan();
        chan.set("XmlLength=60,XmlFormat=quoted,XmlPrefix=ast");
        assertEquals(PROBE.get("show set"), ProbeOutput.trimLines(dump(chan)));
        chan.set("Comment=1,Full=1,Indent=2");
        assertEquals(PROBE.get("show set comment"), ProbeOutput.trimLines(dump(chan)));
    }

    @Test
    void loadsTheDumpBackAndUnknownLeavesTheFormatUnset() throws IOException {
        String text = Fixtures.read("xml/xmlchan.native");
        XmlChan chan = assertInstanceOf(XmlChan.class, read(text));
        assertTrue(chan.test("XmlLength") && chan.test("XmlFormat") && chan.test("XmlPrefix"));
        assertEquals(60, chan.getXmlLength());
        assertEquals("QUOTED", chan.getXmlFormat());
        assertEquals("ast", chan.getXmlPrefix());

        String unknown = text.replace("XmlFmt = \"QUOTED\"", "XmlFmt = \"UNKNOWN\"");
        assertNotEquals(text, unknown);
        chan = assertInstanceOf(XmlChan.class, read(unknown));
        assertFalse(chan.test("XmlFormat"));
        assertEquals("NATIVE", chan.getXmlFormat());
        assertEquals(60, chan.getXmlLength());
        assertEquals("ast", chan.getXmlPrefix());
    }

    @Test
    void unknownIsCaseSensitive() throws IOException {
        String text = Fixtures.read("xml/xmlchan.native").replace("XmlFmt = \"QUOTED\"", "XmlFmt = \"unknown\"");
        AstException e = assertThrows(AstException.class, () -> read(text));
        assertEquals(AstException.AST__RDERR, e.getStatus());
    }

    @Test
    void aLoadedDefaultDumpIsUnset() throws IOException {
        XmlChan chan = assertInstanceOf(XmlChan.class, read(Fixtures.read("xml/xmlchan-default.native")));
        assertFalse(chan.test("XmlLength") || chan.test("XmlFormat") || chan.test("XmlPrefix"));
        assertEquals("NATIVE", chan.getXmlFormat());
        assertEquals(XmlChan.Format.NATIVE, chan.formatDefault);
    }

    @Test
    void aLowercaseFormatNameLoads() throws IOException {
        String text = Fixtures.read("xml/xmlchan.native");
        String lower = text.replace("XmlFmt = \"QUOTED\"", "XmlFmt = \"quoted\"");
        assertNotEquals(text, lower);
        XmlChan chan = assertInstanceOf(XmlChan.class, read(lower));
        assertTrue(chan.test("XmlFormat"));
        assertEquals("QUOTED", chan.getXmlFormat());
    }

    @Test
    void anIllegalFormatNameFailsTheRead() {
        String text = Fixtures.read("xml/xmlchan.native");
        String illegal = text.replace("XmlFmt = \"QUOTED\"", "XmlFmt = \"FOO\"");
        assertNotEquals(text, illegal);
        AstException e = assertThrows(AstException.class, () -> read(illegal));
        assertEquals(AstException.AST__RDERR, e.getStatus());
        assertEquals(
                "astRead(Channel): Illegal value 'FOO' supplied for the XmlChan component 'XmlFmt'.",
                firstLine(message(e)));
    }

    @Test
    void aCopyKeepsTheFormatDefault() {
        XmlChan chan = chan();
        chan.formatDefault = XmlChan.Format.QUOTED;
        XmlChan copy = (XmlChan) chan.copy();
        assertEquals(XmlChan.Format.QUOTED, copy.formatDefault);
        assertEquals(XmlChan.Format.QUOTED, copy.format());
        assertEquals("QUOTED", copy.getXmlFormat());
        assertFalse(copy.test("XmlFormat"));
    }

    @Test
    void aCopyKeepsTheSetAttributes() {
        XmlChan chan = chan();
        chan.set("XmlFormat=ivoa,XmlLength=7,XmlPrefix=x");
        XmlChan copy = (XmlChan) chan.copy();
        StringBuilder sb = new StringBuilder();
        for (String attr : new String[] {"XmlFormat", "XmlLength", "XmlPrefix"}) {
            report(copy, attr, sb);
        }
        assertEquals(PROBE.get("copy"), sb.toString());
    }

    @Test
    void xmlchanDefaultsAreTheCDefaults() {
        Channel chan = chan();
        assertFalse(chan.getComment());
        assertEquals(-1, chan.getFull());
        assertEquals(0, chan.getIndent());
        assertFalse(chan.getSkip());
        assertFalse(chan.test("Comment"));
    }

    @Test
    void aSetCommentOverridesTheClassDefault() {
        Channel chan = chan();
        chan.setComment(true);
        assertTrue(chan.getComment());
        chan.clear("Comment");
        assertFalse(chan.getComment());
        assertTrue(new Channel(null, null).getComment());
    }
}
