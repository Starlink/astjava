package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.HardenedXml;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Writing Objects through an XmlChan: the tests of Rust {@code tests/test_xmlchan.rs} that write
 * ({@code writing}, {@code native_and_quoted_xml_round_trip_through_a_channel} of {@code
 * testxmlchan}, and the three of {@code reading} that write), and checks of the IVOA format, of
 * XmlPrefix, of the characters an attribute value cannot hold as they are, and of text outside
 * ASCII.
 *
 * <p>Expected lines are C's: the corpus files of {@code ast_tester/fixtures/xml/}, and the cases of
 * {@code probes/xmlchan_write_probe.c}, which gives the lines C writes for an Object and what C
 * reads back from them, and of {@code probes/xmlchan_attrib_probe.c} ({@code write <setting>}).
 * Where Java departs from C's bytes the test asserts both what Java writes and what C writes:
 *
 * <ul>
 *   <li>a tab, line feed or carriage return in an attribute value is written as a character
 *       reference, where C writes it as it is (the carriage return as a line feed), so that the
 *       value reads back;
 *   <li>a value holding a character XML 1.0 forbids fails the write with AST__XMLWF before any
 *       line, where C writes the character;
 *   <li>a line is cut only where a line break is white space XML ignores, never inside a quoted
 *       value, a name or a character, where C cuts wherever the count runs out; where C's cut is at
 *       such a place, Java's is C's;
 *   <li>a line whose last piece ends where a cut falls is not read past its end, where C goes on
 *       into the next line, writing an empty line and repeating text;
 *   <li>an XmlPrefix of {@code xml} or {@code xmlns}, which Namespaces in XML reserves, is refused
 *       with AST__XMLNM, where C writes a document no conforming parser accepts, and one holding a
 *       letter outside ASCII is written, where C refuses it.
 * </ul>
 */
class XmlChanWriteTest {

    private static final String AST = XmlChan.AST__XMLNS;

    /** The cases of {@code probes/xmlchan_write_probe.c}. */
    private static final Map<String, String> WRITE_PROBE = ProbeOutput.load("xmlchan_write_probe");

    /** The cases of {@code probes/xmlchan_attrib_probe.c}. */
    private static final Map<String, String> ATTRIB_PROBE = ProbeOutput.load("xmlchan_attrib_probe");

    /** The Title of the probe case {@code frame-utf8-len10}: characters of two, three and four bytes in UTF-8. */
    static final String UTF8_TITLE =
            "\u00e9\u65e5\u672c\ud835\udd38 \u00e9\u00e9\u65e5\u672c\ud835\udd38\u00e9\u65e5\u672c\ud835\udd38"
                    + " \u00e9\u65e5\u672c\ud835\udd38\u00e9\u65e5\u672c\ud835\udd38";

    /** An XmlChan whose sink adds each line it receives to {@code lines}. */
    static XmlChan writing(List<String> lines) {
        return new XmlChan() {
            @Override
            protected void sink(String line) {
                lines.add(line);
            }
        };
    }

    /**
     * The lines an XmlChan writes for {@code obj}, after {@code configure} has set its attributes,
     * checking that the write writes one Object.
     */
    static List<String> writeLines(AstObject obj, Consumer<XmlChan> configure) throws IOException {
        List<String> lines = new ArrayList<>();
        XmlChan chan = writing(lines);
        configure.accept(chan);
        assertEquals(1, chan.write(obj));
        return lines;
    }

    /** The text of {@link #writeLines}: each line followed by a newline, as a corpus file holds it. */
    static String writeXml(AstObject obj, Consumer<XmlChan> configure) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String line : writeLines(obj, configure)) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    /** The Object of the Native text of the corpus file {@code <name>.native}. */
    static AstObject nativeObject(String name) {
        return ChannelText.read(Fixtures.read("xml/" + name + ".native"));
    }

    /** The Object an XmlChan reads from {@code lines}, given in turn by its source. */
    private static AstObject readLines(List<String> lines) throws IOException {
        AstObject obj = XmlChanReadTest.readingLines(lines).read();
        assertNotNull(obj, "no Object");
        return obj;
    }

    /** The Object a default XmlChan reads from {@code text}. */
    private static AstObject readXml(String text) throws IOException {
        AstObject obj = XmlChanReadTest.reading(text).read();
        assertNotNull(obj, "no Object");
        return obj;
    }

    /** The text of the write probe's case {@code name}. */
    private static String probeCase(String name) {
        String text = WRITE_PROBE.get(name);
        assertNotNull(text, "no probe case " + name);
        return text;
    }

    /** The bytes the probe's escaped text {@code s} stands for: {@code \\} and {@code \xHH} escapes, ASCII otherwise. */
    private static byte[] unescape(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && s.charAt(i + 1) == 'x') {
                out.write(Integer.parseInt(s.substring(i + 2, i + 4), 16));
                i += 4;
            } else if (c == '\\') {
                out.write(s.charAt(i + 1));
                i += 2;
            } else {
                out.write(c);
                i++;
            }
        }
        return out.toByteArray();
    }

    /** The bytes as UTF-8, or null if they are not UTF-8. */
    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** The bytes as UTF-8, which they must be. */
    private static String utf8(byte[] bytes) {
        String s = decode(bytes);
        assertNotNull(s, () -> "not UTF-8: " + Arrays.toString(bytes));
        return s;
    }

    /** Whether the bytes are UTF-8. */
    private static boolean isUtf8(byte[] bytes) {
        return decode(bytes) != null;
    }

    /** The lines C writes in the probe's case {@code name}, each as its bytes. */
    private static List<byte[]> cLineBytes(String name) {
        List<byte[]> out = new ArrayList<>();
        for (String line : probeCase(name).split("\n", -1)) {
            if (line.startsWith("line ")) {
                int open = line.indexOf(": [");
                assertTrue(open > 0 && line.endsWith("]"), line);
                out.add(unescape(line.substring(open + 3, line.length() - 1)));
            }
        }
        return out;
    }

    /** The lines C writes in the probe's case {@code name}, each of which must be UTF-8. */
    private static List<String> cLines(String name) {
        List<String> out = new ArrayList<>();
        for (byte[] line : cLineBytes(name)) {
            out.add(utf8(line));
        }
        return out;
    }

    /** What C reads back in the probe's case {@code name}: its lines after the lines written, unescaped. */
    private static String cReadBack(String name) {
        StringBuilder sb = new StringBuilder();
        for (String line : probeCase(name).split("\n", -1)) {
            if (!line.isEmpty() && !line.startsWith("line ") && !line.startsWith("attributes:")) {
                sb.append(utf8(unescape(line))).append('\n');
            }
        }
        return sb.toString();
    }

    /** The UTF-8 bytes of {@code lines} joined. */
    private static byte[] joinedBytes(List<byte[]> lines) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] line : lines) {
            out.write(line, 0, line.length);
        }
        return out.toByteArray();
    }

    /** {@code lines} joined with nothing between them, as a read joins them. */
    private static String joined(List<String> lines) {
        return String.join("", lines);
    }

    /** A Frame of {@code naxes} axes with Title {@code title}. */
    private static Frame frame(int naxes, String title) {
        Frame f = new Frame(naxes);
        f.setTitle(title);
        return f;
    }

    /** A KeyMap whose entry {@code Text} is {@code text}. */
    private static KeyMap keyMap(String text) {
        KeyMap map = new KeyMap();
        map.mapPut0C("Text", text, null);
        return map;
    }

    /** The FrameSet of {@code testxmlchan.c}, as the probe makes it. */
    private static FrameSet testFrameSet() {
        FrameSet fs = new FrameSet(frame(2, "A new title"));
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), new SkyFrame());
        return fs;
    }

    // ------------------------------------------------------------------
    // Where a line is cut
    // ------------------------------------------------------------------

    /**
     * The UTF-8 bytes of {@code lines} as the lines of a file, each followed by a line feed, with
     * a line feed also before byte {@code at} of line {@code line}; none if {@code line} is
     * negative.
     */
    static byte[] fileBytes(List<String> lines, int line, int at) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < lines.size(); i++) {
            byte[] bytes = lines.get(i).getBytes(StandardCharsets.UTF_8);
            if (i == line) {
                out.write(bytes, 0, at);
                out.write('\n');
                out.write(bytes, at, bytes.length - at);
            } else {
                out.write(bytes, 0, bytes.length);
            }
            out.write('\n');
        }
        return out.toByteArray();
    }

    /**
     * Whether a line feed before byte {@code at} of line {@code line} of {@code whole}, read as a
     * file, leaves what a hardened XML parser reads from it, {@code tree}, unchanged: the place is
     * one where a line break is white space XML ignores.
     */
    private static boolean allowed(List<String> whole, int line, int at, String tree) {
        return tree.equals(HardenedXml.tree(fileBytes(whole, line, at)));
    }

    /**
     * Asserts that {@code lines}, written with an XmlLength, are {@code whole}, the lines written
     * with none, each cut into pieces, none empty, only where a line break is white space XML
     * ignores: a line feed at each cut leaves what a hardened XML parser reads from the lines of
     * {@code whole} as a file unchanged, as do line feeds at all of them. Gives the pieces of each
     * line of {@code whole}.
     */
    static List<List<String>> assertCutWhereXmlIgnoresALineBreak(List<String> whole, List<String> lines) {
        String tree = HardenedXml.tree(fileBytes(whole, -1, 0));
        assertNotNull(tree, "the text is not XML");
        List<List<String>> out = new ArrayList<>();
        int j = 0;
        for (int i = 0; i < whole.size(); i++) {
            String line = whole.get(i);
            List<String> pieces = new ArrayList<>();
            StringBuilder joined = new StringBuilder();
            while (joined.length() < line.length()) {
                assertTrue(j < lines.size(), "the pieces end inside line " + (i + 1));
                String piece = lines.get(j++);
                assertFalse(piece.isEmpty(), "an empty piece of line " + (i + 1));
                pieces.add(piece);
                joined.append(piece);
                int at = joined.toString().getBytes(StandardCharsets.UTF_8).length;
                if (joined.length() < line.length()) {
                    assertTrue(
                            allowed(whole, i, at, tree),
                            "the cut before byte " + at + " of line " + (i + 1) + ": " + pieces);
                }
            }
            assertEquals(line, joined.toString(), "the pieces of line " + (i + 1));
            out.add(pieces);
        }
        assertEquals(lines.size(), j, "pieces after the last line");
        assertEquals(tree, HardenedXml.tree(fileBytes(lines, -1, 0)), "the pieces as lines of a file");
        return out;
    }

    /**
     * Asserts that {@code lines}, Java's lines written with an XmlLength, are cut where XML ignores
     * a line break, as {@link #assertCutWhereXmlIgnoresALineBreak} has it, and are C's, {@code c},
     * where C cuts only at places the writer's rule allows ({@link XmlWriter#allowedCuts}): C's
     * pieces of each line of {@code whole}, the lines written with no XmlLength, taken in turn for
     * as long as they join to it, are Java's up to the first cut C makes at a place the rule does
     * not allow, and all of them where C makes no such cut. Gives the number of C's cuts at places
     * the rule does not allow, among C's pieces that join to the lines of {@code whole}.
     */
    private static int assertCsCutsWhereXmlIgnoresALineBreak(List<String> whole, List<byte[]> c, List<String> lines) {
        List<List<String>> java = assertCutWhereXmlIgnoresALineBreak(whole, lines);
        int departures = 0;
        int k = 0;
        for (int i = 0; i < whole.size(); i++) {
            byte[] line = whole.get(i).getBytes(StandardCharsets.UTF_8);
            byte[] cuts = XmlWriter.allowedCuts(line);
            List<byte[]> pieces = new ArrayList<>();
            int length = 0;
            while (length < line.length && k < c.size()) {
                pieces.add(c.get(k));
                length += c.get(k++).length;
            }
            if (!Arrays.equals(line, joinedBytes(pieces))) {
                // C's pieces no longer join to the lines.
                break;
            }
            boolean same = true;
            int at = 0;
            for (int p = 0; p < pieces.size(); p++) {
                at += pieces.get(p).length;
                boolean cutAllowed = p == pieces.size() - 1 || cuts[at] != XmlWriter.NO_CUT;
                if (!cutAllowed) {
                    departures++;
                }
                same &= cutAllowed;
                if (same) {
                    assertTrue(p < java.get(i).size(), "line " + (i + 1) + ": " + java.get(i));
                    assertEquals(utf8(pieces.get(p)), java.get(i).get(p), "line " + (i + 1) + ", piece " + (p + 1));
                }
            }
            if (same) {
                assertEquals(pieces.size(), java.get(i).size(), "line " + (i + 1) + ": " + java.get(i));
            }
        }
        return departures;
    }

    // ------------------------------------------------------------------
    // Rust's tests of reading that write
    // ------------------------------------------------------------------

    /**
     * An IntraMap written through an XmlChan reads back with its purpose, author and contact
     * address used, so none is reported as not recognised.
     */
    @Test
    void anIntramapReadsBackThroughAnXmlchan() throws IOException {
        Transformer identity = new FixtureIntraTransformers.Identity(true, true, "An identity written as XML");
        IntraMap obj = new IntraMap(identity, 1, 1);
        List<String> lines = writeLines(obj, c -> {});
        XmlChan chan = XmlChanReadTest.readingLines(lines);
        AstObject back = chan.read();
        assertInstanceOf(IntraMap.class, back);
        assertNull(chan.warnings());
        assertEquals(ChannelText.dump(obj), ChannelText.dump(back));
    }

    /** A PolyMap whose IterInv is unset, written at Full 1, holds IterInv as a default; reading it leaves IterInv unset. */
    @Test
    void aDefaultIterinvStaysUnsetOnReadingAFullDump() throws IOException {
        PolyMap obj = new PolyMap(1, 1, 1, new double[] {2.0, 1, 1}, 0, null);
        String text = writeXml(obj, c -> c.setFull(1));
        assertTrue(text.contains("name=\"IterInv\""), text);
        String dump = ChannelText.dump(readXml(text));
        assertFalse(dump.contains("IterInv"), dump);
    }

    /**
     * {@code <bad>} is written escaped, as the corpus's {@code interval-bad.full1.xml} holds it in
     * the default values of unset attributes, and reads as AST__BAD.
     */
    @Test
    void badIsEscapedInTheXmlAndReadsAsBadValue() throws IOException {
        String text = "<KeyMap xmlns=\"" + AST + "\"><_attribute name=\"Key1\" value=\"D\"/>"
                + "<_attribute name=\"Typ1\" value=\"2\"/>"
                + "<_attribute name=\"Val1\" value=\"&lt;bad&gt;\"/></KeyMap>";
        KeyMap km = assertInstanceOf(KeyMap.class, readXml(text));
        assertEquals(AstObject.AST__BAD, km.mapGet0D("D"));

        String full1 = Fixtures.read("xml/interval-bad.full1.xml");
        boolean held = false;
        for (String line : full1.split("\n", -1)) {
            held |= line.contains("value=\"&lt;bad&gt;\"") && line.contains("default=\"true\"");
        }
        assertTrue(held, full1);
    }

    // ------------------------------------------------------------------
    // Rust's tests of writing
    // ------------------------------------------------------------------

    @Test
    void writeReturnsOne() throws IOException {
        List<String> lines = new ArrayList<>();
        XmlChan chan = writing(lines);
        assertEquals(1, chan.write(nativeObject("zoommap")));
        assertNull(chan.warnings());
        assertEquals(Fixtures.read("xml/zoommap.plain.xml"), String.join("\n", lines) + "\n");
    }

    @Test
    void theDefaultWriteIsOneLineWithTheNamespace() throws IOException {
        List<String> lines = writeLines(nativeObject("frameset"), c -> {});
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).startsWith("<FrameSet xmlns=\"" + AST + "\">"), lines.get(0));
    }

    /**
     * A value holding spaces is not cut at them: C ({@code frame-words-len20}) cuts inside the
     * namespace URI and the Title, where a parser reading the lines as a file reads a space in each
     * value, and Java's lines are C's up to that cut and are cut only where XML ignores a line
     * break, so that a line can be longer than the limit; each line longer holds one attribute.
     */
    @Test
    void aTitleWithSpacesSurvivesXmlLengthSplitting() throws IOException {
        String title = "A new title with several words inside it";
        Frame obj = frame(2, title);
        List<String> lines = writeLines(obj, c -> c.setXmlLength(20));
        List<String> whole = writeLines(obj, c -> {});
        assertTrue(assertCsCutsWhereXmlIgnoresALineBreak(whole, cLineBytes("frame-words-len20"), lines) >= 2);
        assertTrue(lines.contains(" value=\"" + title + "\""), lines.toString());
        for (String line : lines) {
            if (line.length() > 20) {
                assertEquals(line.indexOf('='), line.lastIndexOf('='), line);
            }
        }
        AstObject back = readLines(lines);
        assertTrue(ChannelText.dump(back).contains("Title = \"" + title + "\""), ChannelText.dump(back));
        assertEquals(ChannelText.dump(obj), ChannelText.dump(back));
        assertEquals("read Frame, Title [" + title + "]\n", cReadBack("frame-words-len20"));
    }

    /**
     * C's lines of {@code frame-words-len20}, cut inside the namespace URI and inside the Title,
     * read back to the Frame, with C's Title, when each ends in a carriage return and a line feed:
     * through a SourceFile, through the input stream, and from a source giving each line with its
     * carriage return. The carriage return is part of the line end; read as a line feed it would be
     * white space inside both values.
     */
    @Test
    void lineCutsWithCrlfLineEndsReadBack(@TempDir Path dir) throws IOException {
        String title = "A new title with several words inside it";
        assertEquals("read Frame, Title [" + title + "]\n", cReadBack("frame-words-len20"));
        String want = ChannelText.dump(frame(2, title));
        List<String> lines = cLines("frame-words-len20");
        assertEquals(" xmlns=\"http://www", lines.get(1));
        assertEquals(" several words", lines.get(8));
        String crlf = String.join("\r\n", lines) + "\r\n";

        Path file = dir.resolve("frame.xml");
        Files.write(file, crlf.getBytes(StandardCharsets.UTF_8));
        XmlChan fromFile = new XmlChan(null, null);
        fromFile.setSourceFile(file.toString());
        assertEquals(want, ChannelText.dump(fromFile.read()));
        assertNull(fromFile.read());

        assertEquals(want, ChannelText.dump(readXml(crlf)));

        List<String> withCr = new ArrayList<>();
        for (String line : lines) {
            withCr.add(line + "\r");
        }
        assertEquals(want, ChannelText.dump(readLines(withCr)));
    }

    /**
     * At XmlLength 10 the FrameSet is cut into lines, none empty, which read back to the FrameSet:
     * C's ({@code frameset-len10}) up to C's first cut inside a name, {@code <FrameS} and {@code
     * et}, and then cut only where XML ignores a line break, each name and value whole.
     */
    @Test
    void aShortXmlLengthTerminatesAndRejoins() throws IOException {
        AstObject obj = nativeObject("frameset");
        List<String> lines = writeLines(obj, c -> c.setXmlLength(10));
        List<String> c = cLines("frameset-len10");
        assertEquals(Arrays.asList("<FrameS", "et"), c.subList(0, 2));
        assertEquals("<FrameSet", lines.get(0));
        assertTrue(assertCsCutsWhereXmlIgnoresALineBreak(writeLines(obj, ch -> {}), cLineBytes("frameset-len10"), lines)
                > 0);
        assertEquals(Fixtures.read("xml/frameset.native"), ChannelText.dump(readLines(lines)));
    }

    /**
     * A run of closing tags with no space or quote is cut after its last {@code >}: C's lines
     * ({@code cmpmap-len21}), which are those Rust traces by hand through C's rule, and Java's
     * after C's second line, which C cuts inside the namespace URI. Each of C's cuts after the URI
     * is where XML ignores a line break; Java's pieces from the URI on start elsewhere, and so are
     * cut elsewhere, but where C cuts after the last {@code >} of {@code "/></UnitMap>"} Java does
     * too.
     */
    @Test
    void aRunWithNoSpaceOrQuoteBreaksAfterTheLastGt() throws IOException {
        CmpMap obj = new CmpMap(new UnitMap(1), new UnitMap(1), true);
        List<String> lines = writeLines(obj, c -> c.setXmlLength(21));
        List<String> expected = Arrays.asList(
                "<CmpMap",
                " xmlns=\"http://www.",
                "starlink.ac.uk/ast/",
                "xml/\"><_attribute",
                " name=\"Nin\"",
                " value=\"1\"/><_isa",
                " class=\"Mapping\"",
                "/><UnitMap",
                " label=\"MapA\"",
                "><_attribute",
                " name=\"Nin\"",
                " value=\"1\"/><_isa",
                " class=\"Mapping\"",
                "/></UnitMap>",
                "<UnitMap",
                " label=\"MapB\"",
                "><_attribute",
                " name=\"Nin\"",
                " value=\"1\"/><_isa",
                " class=\"Mapping\"",
                "/></UnitMap>",
                "</CmpMap>");
        assertEquals(expected, cLines("cmpmap-len21"));
        assertEquals(
                2, assertCsCutsWhereXmlIgnoresALineBreak(writeLines(obj, c -> {}), cLineBytes("cmpmap-len21"), lines));
        assertEquals(expected.get(0), lines.get(0));
        assertEquals(" xmlns=\"http://www.starlink.ac.uk/ast/xml/\"", lines.get(1));
        assertTrue(lines.contains("/></UnitMap>"), lines.toString());
        assertEquals(ChannelText.dump(obj), ChannelText.dump(readLines(lines)));
    }

    /**
     * A quote C has open where it cuts a line is still open at the start of the next: C's fifth
     * line ({@code frame-words-len30}) is cut at the last space inside the Title, so the sixth
     * starts inside it; C's lines are those Rust traces by hand through C's rule. Java cuts neither
     * the namespace URI nor the Title, and its lines are C's up to the cut inside the URI.
     */
    @Test
    void aQuoteOpenAtABreakCarriesToTheNextPiece() throws IOException {
        Frame obj = frame(1, "A title of several words");
        List<String> lines = writeLines(obj, c -> c.setXmlLength(30));
        List<String> expected = Arrays.asList(
                "<Frame",
                " xmlns=\"http://www.starlink.",
                "ac.uk/ast/xml/\"><_attribute",
                " name=\"Title\"",
                " value=\"A title of several",
                " words\"",
                "/><_attribute name=\"Naxes\"",
                " value=\"1\"/><Axis label=\"Ax1\"",
                "/></Frame>");
        assertEquals(expected, cLines("frame-words-len30"));
        assertEquals(
                2,
                assertCsCutsWhereXmlIgnoresALineBreak(
                        writeLines(obj, c -> {}), cLineBytes("frame-words-len30"), lines));
        assertTrue(lines.contains(" value=\"A title of several words\""), lines.toString());
        assertTrue(ChannelText.dump(readLines(lines)).contains("Title = \"A title of several words\""));
    }

    @Test
    void xmlPrefixNamesEveryElement() throws IOException {
        List<String> lines = writeLines(nativeObject("frameset"), c -> {
            c.setXmlPrefix("ast");
            c.setXmlIndent(true);
        });
        assertEquals("<ast:FrameSet xmlns:ast=\"" + AST + "\">", lines.get(0));
        for (String line : lines) {
            String t = line.trim();
            assertTrue(t.startsWith("<ast:") || t.startsWith("</ast:"), line);
        }
        assertEquals(Fixtures.read("xml/frameset.native"), ChannelText.dump(readLines(lines)));
    }

    @Test
    void theFiveSpecialCharactersAreEscaped() throws IOException {
        String text = writeXml(nativeObject("frame-escapes"), c -> {});
        for (String escape : new String[] {"&lt;", "&gt;", "&amp;", "&quot;", "&apos;"}) {
            assertTrue(text.contains(escape), escape + ": " + text);
        }
        assertEquals(Fixtures.read("xml/frame-escapes.native"), ChannelText.dump(readXml(text)));
    }

    /**
     * Rust's {@code native_and_quoted_xml_round_trip_through_a_channel}, its port of {@code
     * testxmlchan.c}, whose own translation is {@code XmlChanCTest.testxmlchan}: the FrameSet,
     * written at Indent 1 with comments in each format, reads back to the same Channel dump.
     */
    @Test
    void nativeAndQuotedXmlRoundTripThroughAChannel() throws IOException {
        FrameSet obj = testFrameSet();
        String first = ChannelText.dump(obj);
        for (String format : new String[] {"NATIVE", "QUOTED"}) {
            List<String> lines = writeLines(obj, c -> {
                c.setIndent(1);
                c.setComment(true);
                c.setXmlLength(500);
                c.setXmlFormat(format);
            });
            for (String line : lines) {
                assertTrue(!line.isEmpty() && line.length() < 499, format + ": " + line);
            }
            assertEquals(first, ChannelText.dump(readLines(lines)), format);
        }
    }

    // ------------------------------------------------------------------
    // The IVOA format, Indent and XmlPrefix
    // ------------------------------------------------------------------

    /** C writes in the IVOA format as in NATIVE ({@code frameset-ivoa}). */
    @Test
    void aWriteInTheIvoaFormatIsNative() throws IOException {
        List<String> lines = writeLines(testFrameSet(), c -> c.setXmlFormat("IVOA"));
        assertEquals(cLines("frameset-ivoa"), lines);
        assertEquals(Fixtures.read("xml/frameset.plain.xml"), lines.get(0) + "\n");
        assertEquals(1, lines.size());
    }

    /** Any Indent but 0 lays the text out over indented lines, a negative one too ({@code frameset-indent-negative}). */
    @Test
    void aNegativeIndentLaysTheTextOut() throws IOException {
        List<String> lines = writeLines(testFrameSet(), c -> c.setIndent(-1));
        assertEquals(cLines("frameset-indent-negative"), lines);
    }

    /** The lines of the attribute probe's case {@code write <setting>}: what C writes, or its messages and status. */
    private static String prefixCase(String setting) {
        String text = ATTRIB_PROBE.get("write " + setting);
        assertNotNull(text, "no probe case write " + setting);
        return text;
    }

    /** The lines {@code obj} writes to an XmlChan given {@code setting}, or the failure's message and status. */
    private static String prefixWrite(String setting, AstObject obj, List<String> lines) throws IOException {
        XmlChan chan = writing(lines);
        chan.set(setting);
        try {
            chan.write(obj);
            return String.join("\n", lines) + "\n";
        } catch (AstException e) {
            return "!  " + e.getMsgText() + "\nstatus " + e.getStatus() + "\n";
        }
    }

    /**
     * A prefix that is not an XML name fails the write with C's AST__XMLNM message from {@code
     * InitXmlElement}, before any line: one starting with a digit, one holding a colon, and the
     * single space {@code astSet} stores for an empty value.
     */
    @Test
    void aPrefixThatIsNotANameIsXmlnm() throws IOException {
        ZoomMap zoom = new ZoomMap(1, 2.0);
        assertEquals(prefixCase("XmlPrefix=ast"), prefixWrite("XmlPrefix=ast", zoom, new ArrayList<>()));
        for (String setting : new String[] {"XmlPrefix=1ast", "XmlPrefix=a:b", "XmlPrefix="}) {
            List<String> lines = new ArrayList<>();
            String c = prefixCase(setting);
            assertTrue(c.contains("status " + AstException.AST__XMLNM), c);
            assertEquals(ProbeOutput.errorCase(ATTRIB_PROBE, "write " + setting), prefixWrite(setting, zoom, lines));
            assertTrue(lines.isEmpty(), lines.toString());
        }
    }

    /**
     * An XmlPrefix of {@code xml} or {@code xmlns} is refused with AST__XMLNM, as Namespaces in XML
     * 1.0 section 3 (Reserved Prefixes and Namespace Names) requires: {@code xmlns} must not be
     * declared, and {@code xml} must not be bound to any other namespace. C writes both, and the
     * reader refuses what it writes.
     */
    @Test
    void aReservedPrefixIsRefused() throws IOException {
        ZoomMap zoom = new ZoomMap(1, 2.0);
        String[][] cases = {
            {
                "xmlns",
                "The XML namespace prefix \"xmlns\" cannot be declared.",
                "The XML namespace prefix \"xmlns\" cannot be used in the element name \"xmlns:ZoomMap\"."
            },
            {
                "xml",
                "The XML namespace prefix \"xml\" cannot be bound to \"" + AST + "\".",
                "The XML namespace prefix \"xml\" cannot be bound to \"" + AST + "\"."
            },
        };
        for (String[] c : cases) {
            List<String> lines = new ArrayList<>();
            String cWrites = prefixCase("XmlPrefix=" + c[0]);
            assertTrue(cWrites.startsWith("<" + c[0] + ":ZoomMap xmlns:" + c[0] + "=\"" + AST + "\">"), cWrites);
            XmlChan chan = writing(lines);
            chan.setXmlPrefix(c[0]);
            AstException e = assertThrows(AstException.class, () -> chan.write(zoom));
            assertEquals(AstException.AST__XMLNM, e.getStatus());
            assertEquals("InitXmlElement: " + c[1], e.getMsgText());
            assertTrue(lines.isEmpty(), lines.toString());
            AstException r = assertThrows(AstException.class, () -> readXml(cWrites));
            assertEquals(AstException.AST__XMLNM, r.getStatus());
            assertEquals("astRead(XmlChan): " + c[2], r.getMsgText());
        }
    }

    /**
     * An XmlPrefix with a letter outside ASCII is an XML name, so it is written, and reads back;
     * C's {@code CheckName} refuses it.
     */
    @Test
    void aPrefixOutsideAsciiIsWritten() throws IOException {
        ZoomMap zoom = new ZoomMap(1, 2.0);
        String c = prefixCase("XmlPrefix=\u00e9");
        assertTrue(c.contains("InitXmlElement: The illegal XML element name \"\u00e9\" was encountered."), c);
        assertTrue(c.contains("status " + AstException.AST__XMLNM), c);
        List<String> lines = writeLines(zoom, ch -> ch.setXmlPrefix("\u00e9"));
        String cAst = prefixCase("XmlPrefix=ast");
        assertEquals(
                cAst.replace("<ast:", "<\u00e9:").replace("</ast:", "</\u00e9:").replace("xmlns:ast=", "xmlns:\u00e9="),
                String.join("\n", lines) + "\n");
        assertEquals(ChannelText.dump(zoom), ChannelText.dump(readLines(lines)));
    }

    // ------------------------------------------------------------------
    // Characters an attribute value cannot hold as they are
    // ------------------------------------------------------------------

    /**
     * A tab, line feed and carriage return in a value are written as character references, on
     * the one line, and read back exactly. C ({@code keymap-white-space})
     * writes them as they are, the carriage return as a line feed, and cuts the line at each line
     * feed, so it reads back {@code a}, tab, {@code bcd}; a conforming parser would read each as a
     * space.
     */
    @Test
    void tabLineFeedAndCarriageReturnInAValueAreWrittenAsReferences() throws IOException {
        String text = "a\tb\nc\rd";
        List<String> lines = writeLines(keyMap(text), c -> {});
        assertEquals(1, lines.size(), lines.toString());
        String line = lines.get(0);
        assertTrue(line.contains(" value=\"a&#9;b&#10;c&#13;d\""), line);
        KeyMap back = assertInstanceOf(KeyMap.class, readLines(lines));
        assertEquals(text, back.mapGet0C("Text"));

        List<String> c = cLines("keymap-white-space");
        assertEquals(3, c.size(), c.toString());
        assertEquals(
                String.join("\n", c),
                line.replace("&#9;", "\t").replace("&#10;", "\n").replace("&#13;", "\n"));
        assertEquals("read KeyMap, Text [a\tbcd]\n", cReadBack("keymap-white-space"));
    }

    /**
     * A Title holding the five characters XML escapes, a tab and a line feed reads back exactly; so
     * does a KeyMap entry, which C ({@code keymap-special}) writes as it writes Java's line but for
     * the tab and line feed, and reads back without the line feed.
     */
    @Test
    void specialCharactersReadBackExactly() throws IOException {
        String text = "<a> & \"b\" 'c'\tx\ny";
        List<String> lines = writeLines(frame(1, text), c -> {});
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(
                lines.get(0).contains(" value=\"&lt;a&gt; &amp; &quot;b&quot; &apos;c&apos;&#9;x&#10;y\""),
                lines.get(0));
        Frame back = assertInstanceOf(Frame.class, readLines(lines));
        assertEquals(text, back.getTitle());

        List<String> keyMapLines = writeLines(keyMap(text), c -> {});
        assertEquals(1, keyMapLines.size(), keyMapLines.toString());
        KeyMap map = assertInstanceOf(KeyMap.class, readLines(keyMapLines));
        assertEquals(text, map.mapGet0C("Text"));
        List<String> c = cLines("keymap-special");
        assertEquals(
                String.join("\n", c), keyMapLines.get(0).replace("&#9;", "\t").replace("&#10;", "\n"));
        assertEquals("read KeyMap, Text [<a> & \"b\" 'c'\txy]\n", cReadBack("keymap-special"));
    }

    /**
     * A value holding a character XML 1.0 forbids, U+0001, fails the write with AST__XMLWF naming
     * the item, and the sink receives no line. C ({@code frame-forbidden}) writes the character as
     * it is, making a document no conforming parser accepts.
     */
    @Test
    void aForbiddenCharacterFailsTheWriteBeforeAnyLine() throws IOException {
        List<String> lines = new ArrayList<>();
        XmlChan chan = writing(lines);
        AstException e = assertThrows(AstException.class, () -> chan.write(frame(1, "a\u0001b")));
        assertEquals(AstException.AST__XMLWF, e.getStatus());
        assertEquals(
                "astWrite(XmlChan): Illegal character U+0001 encountered in the value of \"Title\".", e.getMsgText());
        assertTrue(lines.isEmpty(), lines.toString());

        List<String> c = cLines("frame-forbidden");
        assertEquals(1, c.size());
        assertTrue(c.get(0).contains(" value=\"a\u0001b\""), c.get(0));
        assertEquals("read Frame, Title [a\u0001b]\n", cReadBack("frame-forbidden"));
    }

    /** U+FFFE and an unpaired surrogate, which XML 1.0 forbids too, fail the write; U+FFFD and a pair do not. */
    @Test
    void everyCharacterXmlForbidsFailsTheWrite() throws IOException {
        String[][] forbidden = {
            {"\u0000", "U+0000"},
            {"\u001f", "U+001F"},
            {"\ufffe", "U+FFFE"},
            {"\uffff", "U+FFFF"},
            {"\ud835", "U+D835"},
            {"\udd38", "U+DD38"},
            {"x\udd38\ud835", "U+DD38"}
        };
        for (String[] f : forbidden) {
            List<String> lines = new ArrayList<>();
            AstException e =
                    assertThrows(AstException.class, () -> writing(lines).write(keyMap("a" + f[0])), f[1]);
            assertEquals(AstException.AST__XMLWF, e.getStatus(), f[1]);
            assertEquals(
                    "astWrite(XmlChan): Illegal character " + f[1] + " encountered in the value of \"Val1\".",
                    e.getMsgText());
            assertTrue(lines.isEmpty(), f[1]);
        }
        for (String allowed : new String[] {"\ufffd", "\ud835\udd38", "\u007f\u0085"}) {
            List<String> lines = writeLines(keyMap(allowed), c -> {});
            KeyMap back = assertInstanceOf(KeyMap.class, readLines(lines));
            assertEquals(allowed, back.mapGet0C("Text"));
        }
    }

    /** A write that fails on a forbidden character does not create its SinkFile. */
    @Test
    void aForbiddenCharacterCreatesNoSinkFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("out.xml");
        XmlChan chan = new XmlChan(null, null);
        chan.set("SinkFile=" + file);
        assertThrows(AstException.class, () -> chan.write(frame(1, "a\u0001b")));
        assertFalse(Files.exists(file));
        assertEquals(1, chan.write(frame(1, "ab")));
        chan.clear("SinkFile");
        assertEquals(writeXml(frame(1, "ab"), c -> {}), new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------
    // Text outside ASCII and the end of a line
    // ------------------------------------------------------------------

    /**
     * XmlLength counts UTF-8 bytes, as C's does, and no line is cut inside a character, nor inside
     * the value that holds it: C ({@code frame-utf8-len10}) cuts inside at least four characters of
     * the Title, so that its lines with line ends between them are not UTF-8, and Java's lines are
     * C's up to C's first cut inside the namespace URI; every line of Java's is whole characters,
     * the Title is on one, and the lines join to C's text and read back to the Title.
     */
    @Test
    void xmlLengthCountsUtf8BytesAndNeverCutsACharacter() throws IOException {
        Frame obj = frame(1, UTF8_TITLE);
        List<String> lines = writeLines(obj, c -> c.setXmlLength(10));
        List<byte[]> c = cLineBytes("frame-utf8-len10");
        List<byte[]> java = new ArrayList<>();
        for (String line : lines) {
            byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
            assertEquals(line, utf8(bytes));
            java.add(bytes);
        }
        assertTrue(Arrays.equals(joinedBytes(c), joinedBytes(java)));
        assertTrue(assertCsCutsWhereXmlIgnoresALineBreak(writeLines(obj, ch -> {}), c, lines) >= 4);
        assertTrue(lines.contains(" value=\"" + UTF8_TITLE + "\""), lines.toString());
        int cutInside = 0;
        for (byte[] line : c) {
            if (!isUtf8(line)) {
                cutInside++;
            }
        }
        assertTrue(cutInside >= 4, "C cuts inside " + cutInside + " lines");

        Frame back = assertInstanceOf(Frame.class, readLines(lines));
        assertEquals(UTF8_TITLE, back.getTitle());
        assertEquals("read Frame, Title [" + UTF8_TITLE + "]\n", cReadBack("frame-utf8-len10"));
    }

    /**
     * C's lines of {@code frame-utf8-len10}, cut inside characters, read back to the Frame with C's
     * Title from a SourceFile and from the input stream, each line ended by a line feed or by a
     * carriage return and a line feed, and from the input stream with each line ended by a carriage
     * return: each line cut inside a character leaves its start to the next line, whatever line end
     * follows the cut.
     */
    @Test
    void cLinesCutInsideACharacterReadBack(@TempDir Path dir) throws IOException {
        List<byte[]> c = cLineBytes("frame-utf8-len10");
        int cut = 0;
        for (byte[] line : c) {
            if (!isUtf8(line)) {
                cut++;
            }
        }
        assertTrue(cut >= 4, "C cuts inside " + cut + " lines");
        assertEquals("read Frame, Title [" + UTF8_TITLE + "]\n", cReadBack("frame-utf8-len10"));

        for (String[] end : new String[][] {{"\n", "LF"}, {"\r\n", "CR LF"}, {"\r", "CR"}}) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            for (byte[] line : c) {
                text.write(line, 0, line.length);
                byte[] lineEnd = end[0].getBytes(StandardCharsets.US_ASCII);
                text.write(lineEnd, 0, lineEnd.length);
            }
            if (end[0].endsWith("\n")) {
                Path file = dir.resolve("frame.xml");
                Files.write(file, text.toByteArray());
                XmlChan fromFile = new XmlChan(null, null);
                fromFile.setSourceFile(file.toString());
                assertEquals(
                        UTF8_TITLE,
                        assertInstanceOf(Frame.class, fromFile.read()).getTitle(),
                        end[1]);
                assertNull(fromFile.read(), end[1]);
            }

            XmlChan fromStream = new XmlChan(new ByteArrayInputStream(text.toByteArray()), null);
            assertEquals(
                    UTF8_TITLE, assertInstanceOf(Frame.class, fromStream.read()).getTitle(), end[1]);
            assertNull(fromStream.read(), end[1]);
        }
    }

    /**
     * At Indent 1 and XmlLength 12 the last piece of the line {@code "   </UnitMap>"} ends where
     * the cut falls, after {@code "  "}, as C's does ({@code frameset-indent-len12}). Java writes
     * the next line, {@code </FrameSet>}, as it is, cutting no name; C reads on past the end of the
     * line into the next, writing an empty line and {@code t>} first, and then refuses to read what
     * it wrote. Up to there Java's pieces of each line are C's where C cuts only where XML ignores
     * a line break; C also cuts inside names, as after {@code <_attribu}, and values.
     */
    @Test
    void aLineWhosePieceEndsAtACutIsNotReadPastItsEnd() throws IOException {
        AstObject obj = testFrameSet();
        List<String> lines = writeLines(obj, c -> {
            c.setIndent(1);
            c.setXmlLength(12);
        });
        List<String> c = cLines("frameset-indent-len12");
        int at = c.indexOf(" </UnitMap>");
        assertTrue(at > 0, c.toString());
        assertEquals("  ", c.get(at - 1));
        assertEquals(Arrays.asList("", "t>", "</FrameSe", "t>"), c.subList(at + 1, c.size()));
        List<String> whole = writeLines(obj, ch -> ch.setIndent(1));
        assertEquals(Arrays.asList("   </UnitMap>", "</FrameSet>"), whole.subList(whole.size() - 2, whole.size()));
        assertTrue(assertCsCutsWhereXmlIgnoresALineBreak(whole, cLineBytes("frameset-indent-len12"), lines) > 0);
        assertEquals(Arrays.asList("  ", " </UnitMap>", "</FrameSet>"), lines.subList(lines.size() - 3, lines.size()));
        assertEquals(ChannelText.dump(obj), ChannelText.dump(readLines(lines)));
        assertEquals(joined(whole), joined(lines));
        assertNotEquals(joined(whole), joined(c));
        String back = cReadBack("frameset-indent-len12");
        assertTrue(
                back.endsWith("!  astRead(XmlChan): The following character data was not recognised as valid "
                        + "input within a FrameSet: t>\nstatus AST__BADIN\n"),
                back);
    }

    /**
     * Written on one line at XmlLength 7, 12 and 24, the FrameSet's last piece ends where a cut
     * falls at the end of the text, so the text ends there: no line is empty, the lines join to the
     * text and read back. There C reads past the end of the buffer holding the text, which
     * AddressSanitizer reports as a heap-buffer-overflow in {@code OutputText} (xmlchan.c:6100), so
     * what C writes is not defined.
     *
     * <p>A cut is due once the bytes counted on a piece reach XmlLength - 2 (xmlchan.c:6139), and
     * the byte at a cut, which starts the next piece, is not counted (:6180 then :6100). So a last
     * piece after a cut that holds more than XmlLength - 2 bytes ends at a cut, not where the
     * writer runs out of text; the test checks that it does.
     */
    @Test
    void aOneLineTextWhosePieceEndsAtACutEndsThere() throws IOException {
        AstObject obj = testFrameSet();
        List<String> whole = writeLines(obj, c -> {});
        assertEquals(1, whole.size());
        for (int length : new int[] {7, 12, 24}) {
            List<String> lines = writeLines(obj, c -> c.setXmlLength(length));
            int last = lines.get(lines.size() - 1).getBytes(StandardCharsets.UTF_8).length;
            assertTrue(lines.size() > 1 && last > length - 2, "XmlLength " + length + ": no cut at the end: " + lines);
            assertFalse(lines.contains(""), "XmlLength " + length + ": " + lines);
            assertEquals(whole.get(0), joined(lines), "XmlLength " + length);
            assertCutWhereXmlIgnoresALineBreak(whole, lines);
            assertEquals(ChannelText.dump(obj), ChannelText.dump(readLines(lines)), "XmlLength " + length);
        }
    }
}
