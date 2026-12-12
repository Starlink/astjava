package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The dispatch of IVOA (STC-X) elements, the reports of their readers and the helpers they share:
 * the tests of Rust {@code channel/xmlchan/ivoa/mod.rs}, and those of {@code mod ivoa} of Rust
 * {@code tests/test_xmlchan.rs} that need no reader.
 *
 * <p>Expected messages are C's formats, as Rust's tests state them; the documents are those inline
 * in Rust's tests and {@code ast_tester/fixtures/xml/ivoa/}.
 */
class IvoaReaderTest {

    /** The STC-X 1.20 namespaces the teststc documents declare. */
    private static final String[] V1_20_URIS = {
        "http://www.ivoa.net/xml/STC/stc-v1.20.xsd",
        "http://www.ivoa.net/xml/STC/STCcoords/v1.20",
        "http://www.ivoa.net/xml/STC/STCregion/v1.20",
    };

    /** The ten element names that make an Object. */
    private static final String[] READERS = {
        "STCResourceProfile",
        "SearchLocation",
        "CatalogEntryLocation",
        "ObservationLocation",
        "ObsDataLocation",
        "AstroCoordSystem",
        "TimeFrame",
        "SpaceFrame",
        "SpectralFrame",
        "RedshiftFrame",
    };

    /** The names, minima and maxima of C's {@code Position2DReader} (xmlchan.c:6634-6652). */
    private static final String[] POSITION2D_NAMES = {
        "Name", "Error2|Error2PA", "Value2", "Resolution2|Resolution2PA", "Size2|Size2PA", "PixSize2|PixSize2PA",
    };

    private static final int[] POSITION2D_MIN = {1, 0, 0, 0, 0, 0};
    private static final int[] POSITION2D_MAX = {1, 2, 1, 2, 2, 2};

    /**
     * The first element named {@code name} in {@code text}, read as an XmlChan reads it, searching inside the elements
     * around it.
     */
    static XmlElement element(String text, String name) {
        try {
            XmlElement e = XmlReader.readUsableElement(
                    new XmlReadContext(),
                    XmlTokenizerTest.source(Arrays.asList(text.split("\n", -1))),
                    true,
                    x -> x.name.equals(name));
            assertNotNull(e, name);
            return e;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * {@code content} inside a wrapper declaring the STC-X 1.20 namespace as the default, so that its elements are in
     * it but declare nothing.
     */
    static String inStc(String content) {
        return "<w xmlns=\"" + V1_20_URIS[0] + "\">" + content + "</w>";
    }

    /** The text of {@code ast_tester/fixtures/xml/ivoa/<name>}. */
    static String fixture(String name) {
        return Fixtures.read("xml/ivoa/" + name);
    }

    /**
     * The text of {@code ast_tester/fixtures/xml/ivoa/<name>}, a document that uses the prefix {@code
     * reg} without declaring it, with the declaration the other documents of the corpus make added to
     * its root element.
     *
     * <p>C takes an element whose prefix is not declared as in no namespace and reads it; the Java
     * reader refuses such a document, as Namespaces in XML 1.0 §5 (NSC Prefix Declared) requires
     * ({@code docs/rust-c-differences.md}, "An unbound prefix"). The readers find the elements by
     * their local names, so the namespace the prefix is bound to does not change what they read.
     */
    static String declaringReg(String name) {
        return declaringReg(fixture(name), name);
    }

    /**
     * {@code doc}, an STCResourceProfile document named {@code name} that uses the prefix {@code
     * reg} without declaring it, with the declaration added to its root element, as {@link
     * #declaringReg(String)} adds it.
     */
    static String declaringReg(String doc, String name) {
        String root = "<STCResourceProfile ";
        assertTrue(doc.startsWith(root), name);
        return root + "xmlns:reg=\"http://www.ivoa.net/xml/STC/STCregion/v1.20\" " + doc.substring(root.length());
    }

    private static XmlChan chan() {
        return new XmlChan(null, null);
    }

    @Test
    void stcxVersionOfTheThreeV120UrisAndTheLooseMatch() {
        for (String uri : V1_20_URIS) {
            assertEquals(IvoaReader.StcxVersion.V1_20, IvoaReader.stcxVersion(uri), uri);
        }
        // Any other URI holding one of C's four substrings is read as C reads it, by the V1.20
        // readers.
        for (String uri :
                new String[] {"urn:STC", "urn:stc", "urn:IVOA", "urn:ivoa", "http://www.ivoa.net/xml/STC/stc-v1.33.xsd"
                }) {
            assertEquals(IvoaReader.StcxVersion.V1_20, IvoaReader.stcxVersion(uri), uri);
        }
    }

    @Test
    void stcxVersionOfTheV130Schema() {
        assertEquals(IvoaReader.StcxVersion.V1_30, IvoaReader.stcxVersion("http://www.ivoa.net/xml/STC/stc-v1.30.xsd"));
    }

    @Test
    void stcxVersionOfTheAstNamespaceIsNone() {
        assertNull(IvoaReader.stcxVersion(XmlChan.AST__XMLNS));
        assertNull(IvoaReader.stcxVersion("http://example.org/Ivoa/Stc"));
    }

    @Test
    void findIvoaClassNamesTheTenReaderElementsAndNoOther() {
        for (String name : READERS) {
            XmlElement elem = element(inStc("<" + name + "/>"), name);
            IvoaReader.IvoaClass cls = IvoaReader.findIvoaClass(elem);
            assertTrue(cls.ivoa, name);
            assertEquals(IvoaReader.StcxVersion.V1_20, cls.version, name);
            IvoaReader.Reader reader = cls.reader;
            assertNotNull(reader, name + " has a reader");
            // An empty element lacks the sub-elements its reader needs.
            AstException err = assertThrows(AstException.class, () -> reader.read(chan(), elem), name);
            assertEquals(AstException.AST__BADIN, err.getStatus(), name + ": " + err.getMsgText());
            // The same name outside an IVOA namespace is not IVOA.
            XmlElement plain = element("<" + name + "/>", name);
            IvoaReader.IvoaClass plainCls = IvoaReader.findIvoaClass(plain);
            assertTrue(!plainCls.ivoa && plainCls.version == null && plainCls.reader == null, name);
        }
        // Names are compared exactly.
        for (String name : new String[] {"AstroCoords", "Frame", "stcresourceprofile", "Foo"}) {
            XmlElement elem = element(inStc("<" + name + "/>"), name);
            IvoaReader.IvoaClass cls = IvoaReader.findIvoaClass(elem);
            assertTrue(cls.ivoa, name);
            assertNull(cls.reader, name);
        }
    }

    @Test
    void reportWarningAddsTheTextWithTheArticle() {
        XmlChan chan = chan();
        XmlElement position = element(inStc("<Position2D/>"), "Position2D");
        XmlElement error = element(inStc("<Error2/>"), "Error2");
        chan.report(position, IvoaReader.Severity.WARNING, "msg");
        chan.report(error, IvoaReader.Severity.WARNING, "msg");
        assertEquals(
                Arrays.asList(
                        "astRead(XmlChan): Warning whilst reading a Position2D element: msg",
                        "astRead(XmlChan): Warning whilst reading an Error2 element: msg"),
                chan.warningTexts());
    }

    @Test
    void reportWarningWithStrictFailsWithTheOpeningTag() {
        XmlChan chan = chan();
        chan.setStrict(true);
        XmlElement elem = element(inStc("<Position2D unit=\"deg\"><Name>x</Name></Position2D>"), "Position2D");
        AstException err =
                assertThrows(AstException.class, () -> chan.report(elem, IvoaReader.Severity.WARNING, "msg"));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals("astRead(XmlChan): Failed to read <Position2D unit=\"deg\"> element: msg", err.getMsgText());
        assertTrue(chan.warningTexts().isEmpty());
    }

    @Test
    void reportFailureFailsWhetherOrNotStrict() {
        XmlElement elem = element(inStc("<Circle/>"), "Circle");
        for (boolean strict : new boolean[] {false, true}) {
            XmlChan chan = chan();
            chan.setStrict(strict);
            AstException err =
                    assertThrows(AstException.class, () -> chan.report(elem, IvoaReader.Severity.FAILURE, "msg"));
            assertEquals(AstException.AST__BADIN, err.getStatus());
            assertEquals("astRead(XmlChan): Failed to read <Circle/> element: msg", err.getMsgText());
            assertTrue(chan.warningTexts().isEmpty());
        }
    }

    /**
     * C's {@code Report} tests Strict before it calls {@code AddWarning}, so with Strict set a
     * warning is an error whatever the ReportLevel; without Strict, {@code AddWarning} keeps nothing
     * at ReportLevel 0.
     */
    @Test
    void reportWarningAtReportLevel0AddsNothingButStillFailsWhenStrict() {
        XmlElement elem = element(inStc("<Circle/>"), "Circle");
        XmlChan chan = chan();
        chan.setReportLevel(0);
        chan.report(elem, IvoaReader.Severity.WARNING, "msg");
        assertTrue(chan.warningTexts().isEmpty());
        chan.setStrict(true);
        AstException err =
                assertThrows(AstException.class, () -> chan.report(elem, IvoaReader.Severity.WARNING, "msg"));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertTrue(chan.warningTexts().isEmpty());
    }

    @Test
    void aTagLongerThan200BytesIsCutInAReport() {
        String unit = repeat('x', 300);
        XmlElement elem = element(inStc("<Circle unit=\"" + unit + "\"/>"), "Circle");
        XmlChan chan = chan();
        AstException err =
                assertThrows(AstException.class, () -> chan.report(elem, IvoaReader.Severity.FAILURE, "msg"));
        String tag = "<Circle unit=\"" + unit.substring(0, 197 - "<Circle unit=\"".length()) + "...";
        assertEquals(200, tag.length());
        assertEquals("astRead(XmlChan): Failed to read " + tag + " element: msg", err.getMsgText());
    }

    @Test
    void scanGivesNoWarningForTwoSizesAndReportQuotesThePosition2dText() {
        XmlElement elem = element(fixture("teststc-eg1.xml"), "Position2D");
        XmlChan chan = chan();
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, POSITION2D_NAMES, POSITION2D_MIN, POSITION2D_MAX);
        List<Integer> counts = new ArrayList<>();
        for (int j = 0; j < 6; j++) {
            counts.add(scan.count(j));
        }
        assertEquals(Arrays.asList(1, 1, 0, 1, 2, 0), counts);
        assertTrue(chan.warningTexts().isEmpty());
        // Source lines are joined with nothing between them.
        assertEquals("\t\t\t\t4000 4000\t\t\t", scan.get(4).get(1).text());
        // C: xmlchan.c:6824-6828, the warning Position2DReader gives for the second Size.
        if (scan.count(4) > 1) {
            chan.report(
                    elem,
                    IvoaReader.Severity.WARNING,
                    "contains more than one <Size> element. AST can only use the first");
        }
        assertEquals(
                Collections.singletonList(
                        "astRead(XmlChan): Warning whilst reading a Position2D element: contains more "
                                + "than one <Size> element. AST can only use the first"),
                chan.warningTexts());
    }

    @Test
    void scanReportsUnknownContentAndCountsAsCDoes() {
        XmlElement elem = element(
                inStc("<Position2D><!-- c --><Name>a</Name> text <Foo>long content of foo</Foo>"
                        + "<Value2/><Value2/><Error2PA/></Position2D>"),
                "Position2D");
        XmlChan chan = chan();
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, POSITION2D_NAMES, POSITION2D_MIN, POSITION2D_MAX);
        assertEquals(1, scan.count(1));
        assertEquals(2, scan.count(2));
        String w = "astRead(XmlChan): Warning whilst reading a Position2D element: ";
        assertEquals(
                Arrays.asList(
                        w + "contains the following which is being ignored: \" text \"",
                        w + "contains the following which is being ignored: \"<Foo>long content of foo</Foo>\"",
                        w + "contains 2 <Value2> elements but no more than 1 is allowed (only the first will be used)"),
                chan.warningTexts());
        // A name at the start of a set is matched only where strstr first finds it.
        XmlElement p = element(inStc("<P><Error2/></P>"), "P");
        IvoaScan pScan =
                IvoaReader.scanIvoaElement(chan, p, new String[] {"Error2PA|Error2"}, new int[] {0}, new int[] {1});
        assertEquals(0, pScan.count(0));
        // Too few is a failure.
        XmlElement empty = element(inStc("<Position2D/>"), "Position2D");
        AstException err = assertThrows(
                AstException.class,
                () -> IvoaReader.scanIvoaElement(chan, empty, POSITION2D_NAMES, POSITION2D_MIN, POSITION2D_MAX));
        assertEquals(
                "astRead(XmlChan): Failed to read <Position2D/> element: contains 0 <Name> "
                        + "elements but at least 1 is needed",
                err.getMsgText());
    }

    @Test
    void findElementWarnsOfASecondOnce() {
        XmlElement elem = element(inStc("<S><E>1</E><E>2</E><E>3</E></S>"), "S");
        XmlChan chan = chan();
        XmlElement found = IvoaReader.findElement(chan, elem, "E");
        assertNotNull(found);
        assertEquals("1", found.text());
        assertEquals(
                Collections.singletonList(
                        "astRead(XmlChan): Warning whilst reading a S element: contains more than one "
                                + "E element. The second and subsequent such elements will be ignored"),
                chan.warningTexts());
        assertNull(IvoaReader.findElement(chan, elem, "F"));
        assertEquals(3, elem.childElements().size());
    }

    @Test
    void elementValuesReadAsCReadsThem() {
        XmlChan chan = chan();
        XmlElement r = element(inStc("<R> 2.5 </R>"), "R");
        assertEquals(2.5, IvoaReader.elemValueD(chan, r, 0.0));
        for (String bad : new String[] {"<R>2.5x</R>", "<R/>", "<R>1<!--c--></R>"}) {
            XmlElement elem = element(inStc(bad), "R");
            AstException err = assertThrows(AstException.class, () -> IvoaReader.elemValueD(chan, elem, 0.0), bad);
            assertTrue(err.getMsgText().endsWith("element: does not contain a floating point value"), bad);
        }

        XmlElement c = element(inStc("<C> 1 2 <!--c--> 3 </C>"), "C");
        double[] vals = new double[2];
        assertEquals(2, IvoaReader.elemListD(chan, c, vals));
        assertArrayEquals(new double[] {1.0, 2.0}, vals);
        assertEquals(
                Collections.singletonList("astRead(XmlChan): Warning whilst reading a C element: contains more than 2 "
                        + "values - extra values will be ignored"),
                chan.warningTexts());
        XmlElement text = element(inStc("<C>1 a</C>"), "C");
        AstException err = assertThrows(AstException.class, () -> IvoaReader.elemListD(chan, text, vals));
        assertEquals("astRead(XmlChan): Failed to read <C> element: contains a non-numerical value", err.getMsgText());
    }

    @Test
    void attributeValuesReadAsCReadsThem() {
        XmlChan chan = chan();
        XmlElement elem =
                element(inStc("<A d=\" 1.5 \" e=\"2.5x\" i=\"3\" j=\"4.5\" t=\"ye\" f=\"0\" u=\"maybe\"/>"), "A");
        assertEquals(1.5, IvoaReader.attrValueD(chan, elem, "d", 9.0));
        assertEquals(9.0, IvoaReader.attrValueD(chan, elem, "x", 9.0));
        // A number at the start of a bad value is still returned.
        assertEquals(2.5, IvoaReader.attrValueD(chan, elem, "e", 9.0));
        assertEquals(3, IvoaReader.attrValueI(chan, elem, "i", 9));
        assertEquals(4, IvoaReader.attrValueI(chan, elem, "j", 9));
        assertTrue(IvoaReader.attrValueB(chan, elem, "t", false));
        assertFalse(IvoaReader.attrValueB(chan, elem, "f", true));
        assertTrue(IvoaReader.attrValueB(chan, elem, "u", true));
        String w = "astRead(XmlChan): Warning whilst reading an A element: contains a bad";
        assertEquals(
                Arrays.asList(w + " <e> value: \"2.5x\"", w + " <j> value: \"4.5\"", w + " <u> value: \"maybe\""),
                chan.warningTexts());
    }

    @Test
    void aLongMessageIsCutAt199Bytes() {
        String value = repeat('v', 300);
        XmlElement elem = element(inStc("<A d=\"" + value + "\"/>"), "A");
        XmlChan chan = chan();
        IvoaReader.attrValueD(chan, elem, "d", 0.0);
        String msg = IvoaReader.cBuffer("contains a bad <d> value: \"" + value + "\"", 200);
        assertEquals(199, msg.length());
        assertEquals(
                Collections.singletonList("astRead(XmlChan): Warning whilst reading an A element: " + msg),
                chan.warningTexts());
    }

    @Test
    void fillAndLimsSetsTheFillFactorAndOpensTheRegion() {
        XmlChan chan = chan();
        XmlElement elem = element(inStc("<I fill_factor=\"0.5\" lo_include=\"false\"/>"), "I");
        NullRegion region = new NullRegion(new Frame(1), null);
        IvoaReader.fillAndLims(chan, elem, region);
        assertEquals(0.5, region.getFillFactor());
        assertFalse(region.getClosed());

        XmlElement hi = element(inStc("<I hi_include=\"no\"/>"), "I");
        NullRegion closed = new NullRegion(new Frame(1), null);
        IvoaReader.fillAndLims(chan, hi, closed);
        assertFalse(closed.testFillFactor());
        assertTrue(closed.getClosed());
        assertTrue(chan.warningTexts().isEmpty());
    }

    @Test
    void itemsFormatAsCFormatsThem() {
        XmlElement elem = element(inStc("<P a=\"&lt;\">x &amp; y<Q/><![CDATA[c]]><!--m--><?t d?></P>"), "P");
        assertEquals(
                "<P a=\"&lt;\">x &amp; y<Q/><![CDATA[c]]><!--m--><?t d?></P>",
                XmlElement.Item.of(elem).format());
        assertEquals(5, elem.nitem());
        assertTrue(elem.item(0).isBlack());
        assertNull(elem.text());
        assertEquals("<", elem.attribute("a"));
    }

    // ------------------------------------------------------------------
    // Rust tests/test_xmlchan.rs, mod ivoa
    // ------------------------------------------------------------------

    /** The default namespace of the teststc documents. */
    private static final String V1_20 = "xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\"";

    /** The message of the refusal of an STC-X 1.30 document. */
    private static final String REFUSAL = "astRead(XmlChan): The document's namespace "
            + "\"http://www.ivoa.net/xml/STC/stc-v1.30.xsd\" is STC-X 1.30; XmlChan reads only the "
            + "V1.20 draft of STC-X.";

    @Test
    void aV130DocumentIsRefusedWithOneMessageAtSkip0And1() {
        String eg4 = fixture("teststc-eg4.xml");
        String v130 = eg4.replace(V1_20, "xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.30.xsd\"");
        assertNotEquals(eg4, v130);
        for (boolean skip : new boolean[] {false, true}) {
            XmlChan chan = XmlChanReadTest.reading(v130);
            chan.setSkip(skip);
            AstException err = assertThrows(AstException.class, chan::read, "Skip " + skip);
            assertEquals(AstException.AST__BADIN, err.getStatus(), "Skip " + skip);
            assertEquals(REFUSAL, err.getMsgText(), "Skip " + skip);
        }
    }

    @Test
    void aNativeDocumentReadAsIvoaIsStillAnInternalError() {
        XmlChan chan = XmlChanReadTest.reading("<Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>");
        chan.setXmlFormat("IVOA");
        AstException err = assertThrows(AstException.class, chan::read);
        assertEquals(AstException.AST__INTER, err.getStatus());
        assertEquals(
                "astRead(XmlChan): MakeAstFromIVOA does not support IVOA class \"Frame\" "
                        + "(internal AST programming error).",
                err.getMsgText());
    }

    /** {@code n} copies of {@code c}. */
    // MODERN-JAVA(11): String.repeat
    private static String repeat(char c, int n) {
        char[] chars = new char[n];
        Arrays.fill(chars, c);
        return new String(chars);
    }
}
