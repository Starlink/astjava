package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.XmlReadCases;

/**
 * Reading Objects through an XmlChan: the tests of Rust {@code tests/test_xmlchan.rs} ({@code
 * reading}, and {@code an_illegal_format_name_read_through_an_xmlchan_names_it} of {@code
 * attributes}) that need no XmlChan write, and checks of a source that splits markup across lines,
 * a SourceFile with CRLF line ends, a read after a failed read, the leftovers of a nested Object,
 * an IntraMap's function and a set {@code <bad>} value.
 *
 * <p>The documents are C's where C writes them: the one-line FrameSet is the text C writes for the
 * FrameSet of {@code testxmlchan.c}, and the corpus files are from {@code ast_tester/fixtures/xml/}.
 * Rust's {@code a_top_level_axis_is_refused_as_the_native_reader_refuses_it} becomes {@link
 * #aTopLevelAxisReadsAsCReadsIt}: Rust refuses only for want of a type to return the Object as, and
 * C reads it. Some tests compare with C's reads of the probe cases of {@code
 * probes/xmlchan_read_cases.txt} that hold their documents.
 */
class XmlChanReadTest {

    private static final String AST = XmlChan.AST__XMLNS;

    /** The one-line text the C library writes for the FrameSet of {@code testxmlchan.c}. */
    private static final String FRAMESET = "<FrameSet xmlns=\"http://www.starlink.ac.uk/ast/xml/\">"
            + "<_attribute name=\"Nframe\" value=\"2\"/><_attribute name=\"Currnt\" value=\"2\"/>"
            + "<_attribute name=\"Lnk2\" value=\"1\"/><Frame label=\"Frm1\">"
            + "<_attribute name=\"Title\" value=\"A new title\"/><_attribute name=\"Naxes\" value=\"2\"/>"
            + "<Axis label=\"Ax1\"/><Axis label=\"Ax2\"/></Frame><SkyFrame label=\"Frm2\">"
            + "<_attribute name=\"Naxes\" value=\"2\"/><SkyAxis label=\"Ax1\"/><SkyAxis label=\"Ax2\"/>"
            + "<_isa class=\"Frame\"/></SkyFrame><UnitMap label=\"Map2\">"
            + "<_attribute name=\"Nin\" value=\"2\"/><_isa class=\"Mapping\"/></UnitMap></FrameSet>";

    /** {@link #FRAMESET} with its Title marked as quoted. */
    private static final String QUOTED_FRAMESET =
            FRAMESET.replace("name=\"Title\" value", "name=\"Title\" quoted=\"true\" value");

    /** An XmlChan reading {@code text}, a line at a time. */
    static XmlChan reading(String text) {
        return new XmlChan(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), null);
    }

    /** An XmlChan whose source gives {@code lines} in turn, each exactly as it is. */
    static XmlChan readingLines(List<String> lines) {
        Iterator<String> it = lines.iterator();
        return new XmlChan() {
            @Override
            protected String source() {
                return it.hasNext() ? it.next() : null;
            }
        };
    }

    /** One read of {@code text} through an XmlChan with Skip set to {@code skip}. */
    private static AstObject readXml(String text, boolean skip) throws IOException {
        XmlChan chan = reading(text);
        chan.setSkip(skip);
        return chan.read();
    }

    /** A ZoomMap of two axes and zoom {@code zoom}, in the AST namespace. */
    private static String zoomMap(String zoom) {
        return "<ZoomMap xmlns=\"" + AST + "\"><_attribute name=\"Nin\" value=\"2\"/>"
                + "<_isa class=\"Mapping\"/><_attribute name=\"Zoom\" value=\"" + zoom + "\"/></ZoomMap>";
    }

    /** A UnitMap of two axes, in the AST namespace. */
    private static String unitMap() {
        return "<UnitMap xmlns=\"" + AST + "\"><_attribute name=\"Nin\" value=\"2\"/>"
                + "<_isa class=\"Mapping\"/></UnitMap>";
    }

    /** The zoom factor of {@code obj}, which must be a ZoomMap. */
    private static double zoomOf(AstObject obj) {
        return assertInstanceOf(ZoomMap.class, obj).getZoom();
    }

    @Test
    void theCOneLineFramesetReadsToTheFrameset() throws IOException {
        assertEquals(FRAMESET + "\n", Fixtures.read("xml/frameset.plain.xml"));
        XmlChan chan = reading(FRAMESET);
        AstObject obj = chan.read();
        assertNull(chan.warnings());

        // As testxmlchan.c builds it.
        Frame frame = new Frame(2);
        frame.setTitle("A new title");
        FrameSet fs = new FrameSet(frame);
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), new SkyFrame());
        assertEquals(ChannelText.dump(fs), ChannelText.dump(obj));
        assertEquals(Fixtures.read("xml/frameset.native"), ChannelText.dump(obj));
    }

    /**
     * The message for an illegal XmlFmt names the class of the Channel reading. The document is the
     * one C writes for an XmlChan with XmlFormat QUOTED, the corpus's {@code xmlchan.plain.xml}.
     */
    @Test
    void anIllegalFormatNameReadThroughAnXmlChanNamesIt() {
        String text = Fixtures.read("xml/xmlchan.plain.xml");
        String illegal = text.replace("value=\"QUOTED\"", "value=\"FOO\"");
        assertNotEquals(text, illegal);
        AstException e = assertThrows(AstException.class, () -> readXml(illegal, false));
        assertEquals(AstException.AST__RDERR, e.getStatus());
        assertEquals(
                "astRead(XmlChan): Illegal value 'FOO' supplied for the XmlChan component 'XmlFmt'.", e.getMsgText());
    }

    @Test
    void theSecondObjectStartsMidLine() throws IOException {
        XmlChan chan = reading(zoomMap("1.5") + unitMap());
        assertEquals(1.5, zoomOf(chan.read()));
        assertInstanceOf(UnitMap.class, chan.read());
        assertNull(chan.read());
    }

    /**
     * A copy starts on a fresh line outside every element: it passes over the rest of the line the
     * read before it stopped in, where the ZoomMap of zoom 2.5 is, and the wrapper's end tag closes
     * nothing. The XmlChan copied keeps the rest of its line.
     */
    @Test
    void aCopyStartsOnAFreshLineOutsideTheWrapper() throws IOException {
        String ns = " xmlns=\"" + AST + "\"";
        String text = "<doc>\n" + zoomMap("1.5").replace(ns, "")
                + zoomMap("2.5").replace(ns, "") + "\n" + unitMap().replace(ns, "") + "\n</doc>\n";
        XmlChan chan = reading(text);
        chan.setSkip(true);
        assertEquals(1.5, zoomOf(chan.read()));
        XmlChan copy = (XmlChan) chan.copy();
        assertInstanceOf(UnitMap.class, copy.read());
        AstException e = assertThrows(AstException.class, copy::read, "the wrapper's end tag with nothing open");
        assertEquals(AstException.AST__XMLWF, e.getStatus());
        assertEquals(2.5, zoomOf(chan.read()));
    }

    @Test
    void skipOnePassesAForeignFirstElement() throws IOException {
        String text = "<foo/>" + zoomMap("2");
        assertEquals(2.0, zoomOf(readXml(text, true)));
        AstException e = assertThrows(AstException.class, () -> readXml(text, false), "Skip 0");
        assertEquals(AstException.AST__BADIN, e.getStatus());
    }

    @Test
    void formatDefaultFollowsTheDocument() throws IOException {
        XmlChan chan = reading(zoomMap("1.5"));
        chan.read();
        assertEquals("NATIVE", chan.getXmlFormat());

        assertNotEquals(FRAMESET, QUOTED_FRAMESET);
        chan = reading(QUOTED_FRAMESET);
        chan.read();
        assertEquals("QUOTED", chan.getXmlFormat());

        String ivoa = Fixtures.read("xml/rejected/ivoa-sibling-skip1.xml");
        chan = reading(ivoa);
        chan.setSkip(true);
        chan.setXmlFormat("NATIVE");
        assertInstanceOf(Frame.class, chan.read());
        chan.clear("XmlFormat");
        assertEquals("IVOA", chan.getXmlFormat());

        AstException e = assertThrows(AstException.class, () -> readXml(ivoa, true), "read as IVOA");
        assertEquals(AstException.AST__INTER, e.getStatus());
    }

    @Test
    void aFailedReadRestoresTheFormatDefault() throws IOException {
        XmlChan chan = reading(QUOTED_FRAMESET + "\n<Frame><_attribute name=\"Naxes\"/></Frame>\n");
        chan.read();
        assertEquals("QUOTED", chan.getXmlFormat());
        AstException e = assertThrows(AstException.class, chan::read, "no value");
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertEquals("QUOTED", chan.getXmlFormat());
    }

    @Test
    void attributeNamesMatchCaseInsensitively() throws IOException {
        String text = zoomMap("3").replace("name=\"Zoom\"", "name=\"ZOOM\"");
        assertNotEquals(zoomMap("3"), text);
        assertEquals(3.0, zoomOf(readXml(text, false)));
    }

    @Test
    void aDefaultAttributeIsNeverDecoded() throws IOException {
        String text = zoomMap("abc").replace("value=\"abc\"", "value=\"abc\" default=\"true\"");
        assertNotEquals(zoomMap("abc"), text);
        assertEquals(1.0, zoomOf(readXml(text, false)));
    }

    @Test
    void aQuotedNumberStillReadsAsANumber() throws IOException {
        String text = zoomMap("2.5").replace("name=\"Zoom\"", "name=\"Zoom\" quoted=\"true\"");
        assertNotEquals(zoomMap("2.5"), text);
        assertEquals(2.5, zoomOf(readXml(text, false)));
    }

    /**
     * A {@code quoted} mark on a value read as a number makes the document QUOTED, as Rust has it
     * ({@code channel/xmlchan/mod.rs:169-173}), where C notes the mark only on a string value a
     * loader reads ({@code ReadString}, xmlchan.c:7756-7762), so that C's XmlFormat stays NATIVE.
     */
    @Test
    void aQuotedMarkOnANumberMakesTheDocumentQuoted() throws IOException {
        XmlChan chan = reading(zoomMap("2").replace("name=\"Zoom\"", "name=\"Zoom\" quoted=\"true\"") + "\n");
        assertEquals(2.0, zoomOf(chan.read()));
        assertEquals("QUOTED", chan.getXmlFormat());
    }

    /**
     * A string value is read as it is written, whether or not it is marked as quoted, as C's {@code
     * ReadString} gives the attribute's value: white space around it and quotes are kept, where
     * the Native reader would trim the value and take a quoted value's quotes off.
     */
    @Test
    void aStringValueReadsTheSameQuotedOrNot() throws IOException {
        for (String title : new String[] {"  a  ", "&quot;a&quot;", " &quot;a&quot;&quot;b&quot; "}) {
            String plain = FRAMESET.replace("A new title", title);
            String quoted = plain.replace("name=\"Title\" value", "name=\"Title\" quoted=\"true\" value");
            assertNotEquals(plain, quoted);
            String want = XmlElement.removeEscapes(title);
            Frame fromPlain = ((FrameSet) readXml(plain, false)).getFrame(1);
            Frame fromQuoted = ((FrameSet) readXml(quoted, false)).getFrame(1);
            assertEquals(fromQuoted.getTitle(), fromPlain.getTitle(), title);
            assertEquals(want, fromPlain.getTitle(), title);
        }
    }

    @Test
    void theFiveEscapesDecode() throws IOException {
        String text = FRAMESET.replace("A new title", "Flux &lt; 1 &amp; &quot;Q&quot; &gt; &apos;U&apos;");
        String dump = ChannelText.dump(readXml(text, false));
        assertTrue(dump.contains("Title = \"Flux < 1 & \"\"Q\"\" > 'U'\""), dump);
    }

    /**
     * What a nested Object's class does not read is reported before what the outer Object's does,
     * as C's {@code ReadObject} runs {@code Remove} on a nested Object's element as soon as it is
     * loaded and {@code Read} runs it on the outer element after the load.
     */
    @Test
    void aLeftoverInANestedObjectIsReportedFirst() throws IOException {
        for (String name : new String[] {
            "obj-leftover-in-nested",
            "obj-leftover-in-nested-and-outer",
            "obj-leftover-in-outer",
            "obj-leftover-text-in-nested"
        }) {
            XmlChanReadErrorsTest.assertReadsAsC(name);
        }
    }

    /**
     * An IntraMap reads with the function registered with the XmlChan, and its purpose, author and
     * contact are used, so none is reported as not recognised. Without a function registered under
     * its name the read fails as C's does. The function's name here is used by no other test, so no
     * IntraMap made elsewhere in the process supplies it.
     */
    @Test
    void anIntraMapReadsWithTheFunctionRegisteredWithTheXmlChan() throws IOException {
        XmlChanReadErrorsTest.assertReadsAsC("obj-intramap-unregistered");

        String fname = "xmlchanreadtestidentity";
        String xml = "<IntraMap xmlns=\"" + AST + "\"><_attribute name=\"Nin\" value=\"1\"/>"
                + "<_isa class=\"Mapping\"/><_attribute name=\"Fname\" value=\"" + fname + "\"/>"
                + "<_attribute name=\"Iflag\" value=\"x\"/>"
                + "<_attribute name=\"Purp\" value=\"An identity\"/>"
                + "<_attribute name=\"Auth\" value=\"AST test suite\"/>"
                + "<_attribute name=\"Cntact\" value=\"starlink-ast\"/></IntraMap>";
        String nat = " Begin IntraMap\n Nin = 1\n IsA Mapping\n Fname = \"" + fname + "\"\n Iflag = \"x\"\n"
                + " Purp = \"An identity\"\n Auth = \"AST test suite\"\n Cntact = \"starlink-ast\"\n End IntraMap\n";

        Transformer identity = new FixtureIntraTransformers.Identity(true, true, "An identity");
        Channel natChan = ChannelText.reader(nat);
        natChan.registerIntra(fname, 1, 1, identity);
        AstObject want = natChan.read();
        XmlChan chan = reading(xml);
        chan.registerIntra(fname, 1, 1, identity);
        AstObject got = chan.read();
        assertInstanceOf(IntraMap.class, got);
        assertEquals(ChannelText.dump(want), ChannelText.dump(got));
    }

    /**
     * A set value of {@code <bad>} reads as AST__BAD, as the Native reader reads it. C reads it as
     * AST__BAD too, but leaves its element in the Object's element and then refuses it as not
     * recognised (the Rust port's quirk entry "A set {@code <bad>} double cannot be read back
     * through an XmlChan", which Java follows Rust in departing from).
     */
    @Test
    void aSetBadDoubleReadsAsBad() throws IOException {
        String text = "<KeyMap xmlns=\"" + AST + "\"><_attribute name=\"Key1\" value=\"D\"/>"
                + "<_attribute name=\"Typ1\" value=\"2\"/><_attribute name=\"Val1\" value=\"&lt;bad&gt;\"/></KeyMap>";
        KeyMap map = assertInstanceOf(KeyMap.class, readXml(text, false));
        assertEquals(AstObject.AST__BAD, map.mapGet0D("D"));
        AstObject nat = ChannelText.read(" Begin KeyMap\n Key1 = \"D\"\n Typ1 = 2\n Val1 = <bad>\n End KeyMap\n");
        assertEquals(ChannelText.dump(nat), ChannelText.dump(map));
    }

    /**
     * An Axis, a SkyAxis or a PointSet at the top level reads as C reads it, with the loader that
     * reads it inside another Object; the loader of a class reads only the values before the
     * class's {@code _isa} element, or all of them if it has none.
     */
    @Test
    void aTopLevelAxisReadsAsCReadsIt() throws IOException {
        for (String name :
                new String[] {"obj-axis-top", "obj-skyaxis-top", "obj-pointset-top", "obj-value-outside-its-class"}) {
            XmlChanReadErrorsTest.assertReadsAsC(name);
        }
    }

    /**
     * A read after an element written as an empty tag at the top level finds the end of the
     * source, where C's next read fails.
     */
    @Test
    void aReadAfterAnEmptyTopLevelElementFindsTheEnd() throws IOException {
        XmlChan chan = reading("<Axis/>\n");
        assertInstanceOf(Axis.class, chan.read());
        assertNull(chan.read());
    }

    @Test
    void fromFileReadsACorpusDocument() throws IOException {
        XmlChan chan = new XmlChan(null, null);
        chan.setSourceFile(Fixtures.root().resolve("xml/frameset.plain.xml").toString());
        assertEquals(Fixtures.read("xml/frameset.native"), ChannelText.dump(chan.read()));
    }

    // ------------------------------------------------------------------
    // The plan's Review Focus 1 and 2
    // ------------------------------------------------------------------

    /**
     * Lines join with nothing between them, so a start tag, an entity reference, an attribute and
     * an end tag split across lines are each read as one, as C reads them.
     */
    @Test
    void aSplitReferenceAndTagJoin() throws IOException {
        XmlReadCases.Case c = XmlTokenizerTest.CASES.get("obj-split-markup");
        assertEquals(6, c.lines.size());
        assertTrue(c.lines.contains(""));
        XmlChanReadErrorsTest.assertReadsAsC("obj-split-markup");
    }

    /**
     * A document read from a SourceFile with CRLF line ends, whose lines keep their carriage
     * returns, reads as the same document with LF line ends: the carriage return that ends each line
     * is part of the line end, and is dropped with it.
     */
    @Test
    void aCrlfSourceFileReadsAsTheLfFile(@TempDir Path dir) throws IOException {
        for (String setting : new String[] {"plain", "indent", "len60", "len60-indent", "full1"}) {
            String name = "frame-escapes." + setting + ".xml";
            String lf = Fixtures.read("xml/" + name);
            // Every setting but plain writes the document over several lines.
            assertEquals("plain".equals(setting), lf.indexOf('\n') == lf.length() - 1, name);
            Path crlf = dir.resolve(name);
            Files.write(crlf, lf.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8));

            XmlChan fromLf = new XmlChan(null, null);
            fromLf.setSourceFile(Fixtures.root().resolve("xml/" + name).toString());
            XmlChan fromCrlf = new XmlChan(null, null);
            fromCrlf.setSourceFile(crlf.toString());
            String want = ChannelText.dump(fromLf.read());
            assertEquals(Fixtures.read("xml/frame-escapes.native"), want, name);
            assertEquals(want, ChannelText.dump(fromCrlf.read()), name);
            assertNull(fromCrlf.read(), name);
        }
    }

    /**
     * One carriage return that ends a line is dropped, whatever the source; any other is read as a
     * line feed.
     */
    @Test
    void oneCarriageReturnEndingALineIsDropped() {
        assertEquals("ab", XmlChan.xmlLine("ab\r", false));
        assertEquals("ab\r", XmlChan.xmlLine("ab\r\r", false));
        assertEquals("a\rb", XmlChan.xmlLine("a\rb", false));
        assertEquals("", XmlChan.xmlLine("\r", true));
        assertEquals("", XmlChan.xmlLine("\uFEFF\r", true));
        assertEquals("\uFEFFa", XmlChan.xmlLine("\uFEFFa", false));
        assertEquals("a", XmlChan.xmlLine("\uFEFFa", true));
        assertEquals("\uFEFFa", XmlChan.xmlLine("\uFEFF\uFEFFa", true));
    }

    /**
     * A byte order mark, U+FEFF, that is the first character of the source is passed over (XML 1.0
     * §4.3.3, Appendix F), through the input stream and through a SourceFile, where C refuses it
     * ({@code std-bom}, {@link XmlChanReadErrorsTest#aByteOrderMarkStartingTheSourceIsPassedOver}).
     * One that starts a later document, or a later line, is character data outside every element,
     * refused as C refuses it.
     */
    @Test
    void aByteOrderMarkStartingTheSourceIsPassedOver(@TempDir Path dir) throws IOException {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] doc = (zoomMap("2") + "\n").getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[bom.length + doc.length];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        System.arraycopy(doc, 0, bytes, bom.length, doc.length);

        XmlChan fromStream = new XmlChan(new ByteArrayInputStream(bytes), null);
        assertEquals(2.0, zoomOf(fromStream.read()));
        assertNull(fromStream.read());

        Path file = dir.resolve("bom.xml");
        Files.write(file, bytes);
        XmlChan fromFile = new XmlChan(null, null);
        fromFile.setSourceFile(file.toString());
        assertEquals(2.0, zoomOf(fromFile.read()));
        assertNull(fromFile.read());

        String refused = "astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or "
                + "epilogue of an XML document: \"\uFEFF\".";
        for (String text : new String[] {
            "\uFEFF" + zoomMap("2") + "\uFEFF" + zoomMap("3"), "\uFEFF" + zoomMap("2") + "\n\uFEFF" + zoomMap("3")
        }) {
            XmlChan chan = reading(text);
            assertEquals(2.0, zoomOf(chan.read()));
            AstException e = assertThrows(AstException.class, chan::read, text);
            assertEquals(AstException.AST__XMLCM, e.getStatus());
            assertEquals(refused, e.getMsgText());
        }
    }

    /**
     * The source starts once, for an XmlChan and its copies, which share it: a copy made before any
     * read passes over the mark that starts it, and one made after does not. A SourceFile is a
     * source of its own, whose mark is passed over though the XmlChan has read another.
     */
    @Test
    void aByteOrderMarkIsPassedOverAtTheStartOfEachSource(@TempDir Path dir) throws IOException {
        String text = "\uFEFF" + zoomMap("2") + "\n\uFEFF" + zoomMap("3") + "\n";
        XmlChan chan = reading(text);
        XmlChan early = (XmlChan) chan.copy();
        assertEquals(2.0, zoomOf(early.read()));
        AstException e = assertThrows(AstException.class, ((XmlChan) chan.copy())::read);
        assertEquals(AstException.AST__XMLCM, e.getStatus());

        Path file = dir.resolve("bom.xml");
        Files.write(file, ("\uFEFF" + zoomMap("4") + "\n").getBytes(StandardCharsets.UTF_8));
        XmlChan two = reading(zoomMap("1") + "\n");
        assertEquals(1.0, zoomOf(two.read()));
        assertNull(two.read());
        two.setSourceFile(file.toString());
        assertEquals(4.0, zoomOf(two.read()));
    }

    /**
     * Text the source ends in is refused, not dropped, so that a Native dump given to an XmlChan is
     * refused rather than read as no Object; C drops it ({@code std-text-at-end}, {@link
     * XmlChanReadErrorsTest#textTheSourceEndsInIsRefused}).
     */
    @Test
    void aNativeDumpIsRefused() throws IOException {
        String dump = ChannelText.dump(new Frame(1));
        XmlChan chan = reading(dump);
        AstException e = assertThrows(AstException.class, chan::read);
        assertEquals(AstException.AST__XMLCM, e.getStatus());
        assertEquals(
                "astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or epilogue of"
                        + " an XML document: \"" + dump.replace("\n", "") + "\".",
                e.getMsgText());

        chan = reading(zoomMap("2") + "junk");
        assertEquals(2.0, zoomOf(chan.read()));
        e = assertThrows(AstException.class, chan::read);
        assertEquals(AstException.AST__XMLCM, e.getStatus());
    }

    /**
     * A failed read ends the document and restores the format default; the next read starts a new
     * document on the rest of the line, where an XML declaration may begin it again.
     */
    @Test
    void aReadAfterAFailedReadStartsANewDocument() throws IOException {
        XmlChan chan = reading(QUOTED_FRAMESET + "\n" + "<?xml version=\"1.0\"?><Nonesuch/><?xml version=\"1.0\"?>"
                + zoomMap("3") + "\n");
        assertEquals("A new title", ((FrameSet) chan.read()).getFrame(1).getTitle());
        assertEquals("QUOTED", chan.getXmlFormat());
        AstException e = assertThrows(AstException.class, chan::read);
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertEquals("astRead(XmlChan): Cannot interpret the input data: \"<Nonesuch/>\".", e.getMsgText());
        assertEquals("QUOTED", chan.getXmlFormat());
        assertEquals(3.0, zoomOf(chan.read()));
        assertEquals("NATIVE", chan.getXmlFormat());
        assertNull(chan.read());
    }
}
