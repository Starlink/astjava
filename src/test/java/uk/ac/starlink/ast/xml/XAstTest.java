package uk.ac.starlink.ast.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Channel;
import uk.ac.starlink.ast.Frame;
import uk.ac.starlink.ast.FrameSet;
import uk.ac.starlink.ast.PcdMap;
import uk.ac.starlink.ast.SkyFrame;
import uk.ac.starlink.ast.XmlChan;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * jniast's {@code xml.XAstTest} (its five tests, with the JDK's DOM and transformer code in place
 * of starjava's {@code DOMUtils} and {@code SourceReader}), and the helpers' failures, DOCTYPE and
 * namespace handling.
 */
class XAstTest {

    private static final String AST = XmlChan.AST__XMLNS;

    private static final String ATTRIBUTE = "_attribute";
    private static final String NAME = "name";
    private static final String VALUE = "value";
    private static final String DEFAULT = "default";

    private FrameSet fset;
    private XAstReader xr;
    private XAstWriter xw;

    private static final String CONFUSING_ID = "<test>test &lt; &quotone&quot <![CDATA[&&<<>>]]> test 'two' </test>";

    @BeforeEach
    void setUp() {
        xr = new XAstReader();
        xw = new XAstWriter();
        Frame frm = new Frame(2);
        fset = new FrameSet(frm);
        fset.addFrame(1, new PcdMap(1e-5, new double[2]), new SkyFrame());
        frm.setDomain("INITIAL");
        fset.setID(CONFUSING_ID);
    }

    /** A parser hardened as the package's own are. */
    private static DocumentBuilder builder() {
        return SecureXml.newDocumentBuilder();
    }

    @Test
    void testReadWriteElement() throws IOException {
        Element el = xw.makeElement(fset);
        AstObject obj = xr.makeAst(el);
        assertEquals(CONFUSING_ID, obj.getID());
        assertEquals(fset, obj);
        obj.setID("something else");
        assertNotEquals(fset, obj);

        Element el2 = xw.makeElement(fset);
        AstObject obj2 = xr.makeAst(el2);
        assertEquals(fset, obj2);
    }

    @Test
    void testReadWriteSource() throws IOException {
        Source xsrc = xw.makeSource(fset);
        AstObject obj = xr.makeAst(xsrc);
        assertEquals(CONFUSING_ID, obj.getID());
        assertEquals(fset, obj);
        obj.setID("something else");
        assertNotEquals(fset, obj);
    }

    @Test
    void testToXmlChan() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        XmlChan xc = new XmlChan(null, bos);
        xc.write(fset);
        byte[] buf = bos.toByteArray();
        AstObject obj = xr.makeAst(new StreamSource(new ByteArrayInputStream(buf)));
        assertEquals(CONFUSING_ID, obj.getID());
        assertEquals(fset, obj);
        obj.setID("something else");
        assertNotEquals(fset, obj);
    }

    @Test
    void testFromXmlChan() throws IOException, TransformerException {
        Source xsrc = xw.makeSource(fset);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Transformer transformer = SecureXml.newTransformer();
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "3");
        transformer.transform(xsrc, new StreamResult(bos));
        byte[] buf = bos.toByteArray();
        XmlChan xc = new XmlChan(new ByteArrayInputStream(buf), null);
        AstObject obj = xc.read();
        assertEquals(CONFUSING_ID, obj.getID());
        assertEquals(fset, obj);
        obj.setID("something else");
        assertNotEquals(fset, obj);
    }

    @Test
    void testDefault() throws IOException {
        double discoVal = 23.0;
        Document doc = builder().newDocument();
        Element pcdEl = doc.createElement("PcdMap");
        Element discoEl = doc.createElement(ATTRIBUTE);
        discoEl.setAttribute(NAME, "Disco");
        discoEl.setAttribute(VALUE, Double.toString(discoVal));
        // C's PcdMap loader refuses a description with no number of inputs
        // (mapping.c astCheckLoadedCoords), so the element gives it, before the Mapping part ends.
        Element nin = doc.createElement(ATTRIBUTE);
        nin.setAttribute(NAME, "Nin");
        nin.setAttribute(VALUE, "2");
        pcdEl.appendChild(nin);
        Element isa = doc.createElement("_isa");
        isa.setAttribute("class", "Mapping");
        pcdEl.appendChild(isa);
        pcdEl.appendChild(discoEl);
        doc.appendChild(pcdEl);

        PcdMap pcd1 = (PcdMap) xr.makeAst(pcdEl);
        assertEquals(discoVal, pcd1.getDisco());

        discoEl.setAttribute(DEFAULT, "true");
        PcdMap pcd2 = (PcdMap) xr.makeAst(pcdEl);
        assertNotEquals(discoVal, pcd2.getDisco());
    }

    /** The writer's XmlChan is the writer's own, and its attributes shape the XML. */
    @Test
    void theWritersXmlChanSetsTheLayout() throws IOException {
        xw.getXmlChan().setXmlPrefix("ast");
        Element el = xw.makeElement(new Frame(1));
        assertEquals("ast:Frame", el.getNodeName());
        assertEquals(AST, el.getNamespaceURI());
        assertInstanceOf(Frame.class, xr.makeAst(el));
    }

    /** A DOCTYPE whose DTD is a missing local file is read past, never fetched. */
    @Test
    void aDoctypeNeverFetchesItsDtd() throws IOException {
        String text = "<?xml version=\"1.0\"?>\n<!DOCTYPE Frame SYSTEM \"file:///nonexistent/ast-no-such.dtd\">\n"
                + "<Frame xmlns=\"" + AST + "\"/>";
        AstObject obj = xr.makeAst(new StreamSource(new StringReader(text)));
        assertNotNull(obj);
        assertInstanceOf(Frame.class, obj);
    }

    /**
     * An unparsable Source is an IOException, read by the parser or, for a SAXSource, by the
     * transformer, and neither writes anything to standard error.
     */
    @Test
    void anUnparsableSourceIsAnIOException() {
        String err = standardError(() -> {
            IOException e =
                    assertThrows(IOException.class, () -> xr.makeAst(new StreamSource(new StringReader("<a><b>"))));
            assertInstanceOf(SAXException.class, e.getCause());
            e = assertThrows(
                    IOException.class, () -> xr.makeAst(new SAXSource(new InputSource(new StringReader("<a><b>")))));
            assertInstanceOf(TransformerException.class, e.getCause());
        });
        assertEquals("", err);
    }

    /**
     * An external entity is never fetched: a document that refers to one, a file that would give
     * the Frame its two axes, is an IOException through a StreamSource and through a SAXSource, the
     * one the JDK's parser reads and the other its transformer, and nothing reaches standard error.
     * The JDK's parser left to its defaults reads the file, and hardened as the package hardens it
     * refuses the document.
     */
    @Test
    void anExternalEntityIsNeverFetched(@TempDir Path dir)
            throws IOException, ParserConfigurationException, SAXException {
        Path file = dir.resolve("entity.xml");
        Files.write(file, "<_attribute name=\"Naxes\" value=\"2\"/>".getBytes(StandardCharsets.UTF_8));
        String text = "<?xml version=\"1.0\"?>\n<!DOCTYPE Frame [<!ENTITY x SYSTEM \"" + file.toUri() + "\">]>\n"
                + "<Frame xmlns=\"" + AST + "\">&x;</Frame>";
        // The JDK's parser left to its defaults, unhardened, is the control.
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Element read = factory.newDocumentBuilder()
                .parse(new InputSource(new StringReader(text)))
                .getDocumentElement();
        assertEquals("2", ((Element) read.getFirstChild()).getAttribute(VALUE));
        assertThrows(SAXException.class, () -> builder().parse(new InputSource(new StringReader(text))));

        String err = standardError(() -> {
            IOException e = assertThrows(IOException.class, () -> xr.makeAst(new StreamSource(new StringReader(text))));
            assertInstanceOf(SAXException.class, e.getCause());
            e = assertThrows(
                    IOException.class, () -> xr.makeAst(new SAXSource(new InputSource(new StringReader(text)))));
            assertInstanceOf(TransformerException.class, e.getCause());
        });
        assertEquals("", err);
    }

    /** What {@code r} writes to standard error. */
    // Java 8 has no PrintStream constructor taking a Charset; the saved standard error is
    // restored, not closed.
    @SuppressWarnings({"JdkObsolete", "PMD.CloseResource"})
    private static String standardError(Runnable r) {
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream saved = System.err;
        try (PrintStream capture = new PrintStream(err, true, StandardCharsets.UTF_8.name())) {
            // MODERN-JAVA(10): new PrintStream(err, true, StandardCharsets.UTF_8)
            System.setErr(capture);
            r.run();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        } finally {
            System.setErr(saved);
        }
        return new String(err.toByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    void aSourceThatIsNotAnElementOrDocumentIsIllegal() {
        Document doc = builder().newDocument();
        Source text = new DOMSource(doc.createTextNode("hello"));
        assertThrows(IllegalArgumentException.class, () -> xr.makeAst(text));
    }

    /** A Document is read from its document element. */
    @Test
    void aDocumentSourceReadsItsDocumentElement() throws IOException, SAXException {
        Document doc = builder().parse(new InputSource(new StringReader("<Frame xmlns=\"" + AST + "\"/>")));
        assertInstanceOf(Frame.class, xr.makeAst(new DOMSource(doc)));
    }

    /** An element whose prefix is declared on an ancestor reads, as the copy is declared on its own. */
    @Test
    void anElementWithAnInheritedPrefixReads() throws IOException, SAXException {
        String text = "<wrap xmlns:a=\"" + AST
                + "\"><a:Frame><a:_attribute name=\"ID\" value=\"inner\"/><a:_isa class=\"Object\"/></a:Frame></wrap>";
        Document doc = builder().parse(new InputSource(new StringReader(text)));
        Element frame = (Element) doc.getDocumentElement().getFirstChild();
        assertEquals("a:Frame", frame.getNodeName());
        AstObject obj = xr.makeAst(frame);
        assertInstanceOf(Frame.class, obj);
        assertEquals("inner", obj.getID());
    }

    /** An element inside a default namespace declared on an ancestor, or on its own, reads. */
    @Test
    void aNestedDefaultNamespaceElementReads() throws IOException, SAXException {
        String text = "<wrap xmlns=\"" + AST
                + "\"><Frame><_attribute name=\"ID\" value=\"inner\"/><_isa class=\"Object\"/></Frame></wrap>";
        Document doc = builder().parse(new InputSource(new StringReader(text)));
        Element frame = (Element) doc.getDocumentElement().getFirstChild();
        AstObject obj = xr.makeAst(frame);
        assertInstanceOf(Frame.class, obj);
        assertEquals("inner", obj.getID());

        String own = "<wrap xmlns=\"urn:other\"><Frame xmlns=\"" + AST
                + "\"><_attribute name=\"ID\" value=\"own\"/><_isa class=\"Object\"/></Frame></wrap>";
        Document doc2 = builder().parse(new InputSource(new StringReader(own)));
        assertEquals(
                "own",
                xr.makeAst((Element) doc2.getDocumentElement().getFirstChild()).getID());
    }

    /** A read that fails in the XmlChan is its AstException. */
    @Test
    void anElementThatIsNoAstObjectIsAnAstException() {
        Document doc = builder().newDocument();
        Element el = doc.createElement("NoSuchClass");
        doc.appendChild(el);
        assertThrows(AstException.class, () -> xr.makeAst(el));
    }

    @Test
    void nonAsciiTextSurvives() throws IOException {
        fset.setID("na\u00efve");
        Source src = xw.makeSource(fset);
        assertEquals("na\u00efve", xr.makeAst(src).getID());
    }

    /**
     * An STC-X document given as a DOM element reads as STC-X, although the copy the reader
     * serialises is declared in the AST namespace: its dump through a default Channel is the
     * corpus's {@code ivoa/teststc-eg1.native}, each line within libm rounding of C's.
     */
    @Test
    void xastReaderReadsAnStcElement() throws IOException, SAXException {
        Document doc = builder().parse(new InputSource(new StringReader(Fixtures.read("xml/ivoa/teststc-eg1.xml"))));
        AstObject obj = new XAstReader().makeAst(doc.getDocumentElement());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new Channel(null, out).write(obj);
        List<String> got = CValues.lines(new String(out.toByteArray(), StandardCharsets.UTF_8));
        List<String> want = CValues.lines(Fixtures.read("xml/ivoa/teststc-eg1.native"));
        assertEquals(want.size(), got.size(), String.join("\n", got));
        for (int i = 0; i < want.size(); i++) {
            assertTrue(
                    CValues.nativeStringsWithinLibmRounding(got.get(i), want.get(i)),
                    "line " + (i + 1) + ": " + got.get(i) + " expected " + want.get(i));
        }
    }
}
