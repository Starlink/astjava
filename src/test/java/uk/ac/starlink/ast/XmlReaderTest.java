package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.XmlTokenizerTest.CASES;
import static uk.ac.starlink.ast.XmlTokenizerTest.FRAME;
import static uk.ac.starlink.ast.XmlTokenizerTest.FRAME_OPEN;
import static uk.ac.starlink.ast.XmlTokenizerTest.PROBE;
import static uk.ac.starlink.ast.XmlTokenizerTest.WRAPPER;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;
import uk.ac.starlink.ast.testsupport.XmlReadCases;

/**
 * XmlChan's element reader: the tests of Rust's {@code channel/xmlchan/tree.rs}, the refusals of
 * {@code probes/xmlchan_read_cases.txt} that are the reader's, with C's status and messages from
 * {@code probes/xmlchan_read_probe.c}, and the namespace rules of Namespaces in XML 1.0 (third
 * edition), each with what the probe shows C doing where C reads the document otherwise.
 */
class XmlReaderTest {

    private static final String AST = XmlChan.AST__XMLNS;

    /** The wrapper {@code w} as C quotes it once an element has been added to it. */
    private static final String WRAPPER_OPEN = "<w xmlns=\"" + AST + "\">";

    /** The test XmlChan makes: an element in no namespace or AST's, of a class C has a loader for. */
    private static final XmlReader.Usable AST_USABLE =
            e -> (e.namespace == null || AST.equals(e.namespace)) && NativeStream.hasLoader(e.name);

    /** The test of Rust's tests: a Frame in no namespace or AST's. */
    private static final XmlReader.Usable FRAME_USABLE =
            e -> "Frame".equals(e.name) && (e.namespace == null || AST.equals(e.namespace));

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** The reads of one source with one context, until one gives no element or fails. */
    private static final class Reads {
        final XmlReadContext ctx = new XmlReadContext();
        final List<XmlElement> elements = new ArrayList<>();
        AstException error;

        /** Reads once; whether an element was returned. */
        boolean next(XmlInput.LineSource src, boolean skip, XmlReader.Usable usable) throws IOException {
            try {
                XmlElement e = XmlReader.readUsableElement(ctx, src, skip, usable);
                if (e == null) {
                    return false;
                }
                elements.add(e);
                return true;
            } catch (AstException e) {
                error = e;
                return false;
            }
        }

        /** The name of each element read, then "None" or "Err(" and the status name of the failure ")". */
        List<String> names() {
            List<String> out = new ArrayList<>();
            for (XmlElement e : elements) {
                out.add(e.name);
            }
            out.add(error == null ? "None" : "Err(" + error.getStatusName() + ")");
            return out;
        }

        /** The failure's messages, or null. */
        List<String> messages() {
            return error == null ? null : HardeningOracleTest.messages(error);
        }
    }

    /** The lines of {@code text}, split at its line feeds. */
    private static List<String> lines(String text) {
        return Arrays.asList(text.split("\n", -1));
    }

    private static XmlInput.LineSource source(String text) {
        return XmlTokenizerTest.source(lines(text));
    }

    /** Every read of {@code text} with {@code skip} and {@code usable}, in a fresh context. */
    private static Reads readAll(String text, boolean skip, XmlReader.Usable usable) throws IOException {
        Reads r = new Reads();
        XmlInput.LineSource src = source(text);
        boolean more = true;
        while (more) {
            more = r.next(src, skip, usable);
        }
        return r;
    }

    /** The failure that ends the reads of {@code text}, with only {@code usableName} usable. */
    private static AstException firstError(String text, boolean skip, String usableName) throws IOException {
        Reads r = readAll(text, skip, e -> e.name.equals(usableName));
        assertNotNull(r.error, text);
        return r.error;
    }

    /** Every read of probe case {@code name}, each with the case's Skip and XmlChan's test. */
    private static Reads readCase(String name) throws IOException {
        XmlReadCases.Case c = CASES.get(name);
        assertNotNull(c, name);
        Reads r = new Reads();
        XmlInput.LineSource src = XmlTokenizerTest.source(c.lines);
        int i = 0;
        while (r.next(src, c.skips.get(Math.min(i, c.skips.size() - 1)) != 0, AST_USABLE)) {
            i++;
        }
        return r;
    }

    /** C's messages for probe case {@code name}, in order. */
    private static List<String> cMessages(String name) {
        List<String> out = new ArrayList<>();
        for (String line : ProbeOutput.errorCase(PROBE, name).split("\n", -1)) {
            if (line.startsWith("!  ")) {
                out.add(line.substring(3));
            }
        }
        return out;
    }

    /** C's status name for probe case {@code name}, or null if C did not fail. */
    private static String cStatus(String name) {
        for (String line : ProbeOutput.errorCase(PROBE, name).split("\n", -1)) {
            if (line.startsWith("status ")) {
                return line.substring(7);
            }
        }
        return null;
    }

    /** The class of each Object C read from probe case {@code name}, in order. */
    private static List<String> cReads(String name) {
        List<String> out = new ArrayList<>();
        for (String line : PROBE.get(name).split("\n", -1)) {
            if (line.startsWith("read ") && !"read none".equals(line)) {
                out.add(line.substring(5));
            }
        }
        return out;
    }

    /** Asserts that C reads a Frame from probe case {@code name}, and then nothing, without error. */
    private static void assertCReadsAFrame(String name) {
        assertEquals("Frame", cReads(name).get(0), name);
        assertTrue(PROBE.get(name).endsWith("read none\n"), name + ": " + PROBE.get(name));
    }

    /** Asserts that {@code e} has status {@code status} and the single message {@code message}. */
    private static void assertRefusal(String status, String message, AstException e) {
        assertNotNull(e);
        assertEquals(status, e.getStatusName());
        assertEquals(message, e.getMsgText());
    }

    /** The one element of a document holding it alone, read with {@code usable}. */
    private static XmlElement readOne(String text, boolean skip, XmlReader.Usable usable) throws IOException {
        Reads r = readAll(text, skip, usable);
        assertEquals(2, r.names().size(), text + " " + r.names());
        return r.elements.get(0);
    }

    // ------------------------------------------------------------------
    // Rust's tree.rs tests
    // ------------------------------------------------------------------

    /**
     * Markup inside a wrapper left open by a read with Skip set is an error for the next read when
     * Skip is then cleared, and is passed over when it is not.
     */
    @Test
    void markupInsideAnOpenWrapperWithSkipClearedIsBadin() throws IOException {
        XmlReader.Usable a = e -> "a".equals(e.name);
        // C quotes the wrapper as holding the element it refuses, which it adds to the wrapper
        // first, as c-element-in-open-element shows.
        String[][] cases = {
            {" x &amp; y ", WRAPPER},
            {"<b/>", WRAPPER_OPEN},
            {"<![CDATA[x]]>", WRAPPER},
            {"<!--x-->", WRAPPER},
            {"<?p x?>", WRAPPER}
        };
        for (String[] c : cases) {
            String text = "<w><a/>" + c[0] + "<a/></w>";
            XmlReadContext ctx = new XmlReadContext();
            XmlInput.LineSource src = source(text);
            assertEquals("a", XmlReader.readUsableElement(ctx, src, true, a).name);
            AstException e =
                    assertThrows(AstException.class, () -> XmlReader.readUsableElement(ctx, src, false, a), c[0]);
            assertRefusal(
                    "AST__BADIN",
                    "astRead(XmlChan): Cannot interpret the input data \"" + c[0] + "\" within element " + c[1] + ".",
                    e);
            assertEquals(Arrays.asList("a", "a", "None"), readAll(text, true, a).names(), c[0]);
        }
        // White space is not an error.
        XmlReadContext ctx = new XmlReadContext();
        XmlInput.LineSource src = source("<w><a/> \n <a/></w>");
        assertEquals("a", XmlReader.readUsableElement(ctx, src, true, a).name);
        assertEquals("a", XmlReader.readUsableElement(ctx, src, false, a).name);
    }

    @Test
    void oneElementPerReadLeavesTheRestOfTheLine() throws IOException {
        int[] reads = new int[1];
        Iterator<String> it = Collections.singletonList("<a/><b/>").iterator();
        XmlInput.LineSource src = () -> {
            reads[0]++;
            return it.hasNext() ? it.next() : null;
        };
        XmlReadContext ctx = new XmlReadContext();
        XmlReader.Usable ab = e -> "a".equals(e.name) || "b".equals(e.name);
        assertEquals("a", XmlReader.readUsableElement(ctx, src, false, ab).name);
        assertEquals(1, reads[0]);
        assertEquals("b", XmlReader.readUsableElement(ctx, src, false, ab).name);
        assertEquals(1, reads[0]);
        assertNull(XmlReader.readUsableElement(ctx, src, false, ab));
    }

    @Test
    void linesJoinWithNothingBetween() throws IOException {
        XmlElement a = readOne("<a v=\"x\ny\"/>", false, e -> "a".equals(e.name));
        assertEquals(1, a.attrs.size());
        assertEquals(Arrays.asList("v", "xy", "xy"), Arrays.asList(a.attrs.get(0)));
    }

    @Test
    void aTagSplitAcrossSourceLinesIsOneTag() throws IOException {
        assertEquals(
                Arrays.asList("Frame", "None"),
                readAll("<Fra\nme/>", false, FRAME_USABLE).names());
    }

    @Test
    void emptyLinesAreSkipped() throws IOException {
        assertEquals(
                Arrays.asList("a", "None"),
                readAll("\n\n<a\n\n/>\n\n", false, e -> "a".equals(e.name)).names());
    }

    @Test
    void aWrapperOpenedInOneReadClosesInTheNext() throws IOException {
        Reads r =
                readAll("<w xmlns:p=\"u\"><p:a/><p:a/></w>", true, e -> "a".equals(e.name) && "u".equals(e.namespace));
        assertEquals(Arrays.asList("a", "a", "None"), r.names());
        for (XmlElement a : r.elements) {
            assertEquals("u", a.namespace);
            assertEquals("p", a.prefix);
        }
        assertTrue(r.ctx.open.isEmpty());
    }

    @Test
    void anUnusableElementAtSkipZeroIsBadin() throws IOException {
        assertRefusal(
                "AST__BADIN",
                "astRead(XmlChan): Cannot interpret the input data: \"<foo/>\".",
                firstError("<foo/><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>", false, "Frame"));
        assertRefusal(
                "AST__BADIN",
                "astRead(XmlChan): Cannot interpret the input data: "
                        + "\"<stc:Foo xmlns:stc=\"http://www.ivoa.net/xml/STC/stc-v1.30.xsd\"/>\".",
                firstError(
                        "<stc:Foo xmlns:stc=\"http://www.ivoa.net/xml/STC/stc-v1.30.xsd\"/><Frame/>", false, "Frame"));
        // With Skip set the same document gives its Frame.
        assertEquals(
                Arrays.asList("Frame", "None"),
                readAll("<foo/><Frame/>", true, FRAME_USABLE).names());
    }

    @Test
    void textBeforeAnElementIsXmlcmAtBothSkips() throws IOException {
        for (boolean skip : new boolean[] {false, true}) {
            assertRefusal(
                    "AST__XMLCM",
                    "astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or "
                            + "epilogue of an XML document: \"hello\".",
                    firstError("hello<Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>", skip, "Frame"));
        }
    }

    /**
     * Rust's {@code text_at_the_end_of_the_source_is_dropped}: text the source ends in is refused
     * by the read that reaches it, with C's message for character data outside every element, as
     * XML 1.0 §2.1 {@code [1] document} and {@code [27] Misc} allow only white space there. C, which
     * acts on character data only at the {@code <} after it, and Rust drop it, the read giving
     * nothing ({@code std-text-at-end}).
     */
    @Test
    void textAtTheEndOfTheSourceIsRefused() throws IOException {
        Reads r = readAll("<a/>junk", false, e -> "a".equals(e.name));
        assertEquals(Arrays.asList("a", "Err(AST__XMLCM)"), r.names());
        assertEquals(
                Arrays.asList("astXmlAddCharData(xml): Illegal attempt to add non-white character data to the "
                        + "prologue or epilogue of an XML document: \"junk\"."),
                r.messages());
        // White space the source ends in is read past.
        assertEquals(
                Arrays.asList("a", "None"),
                readAll("<a/> \t\n", false, e -> "a".equals(e.name)).names());

        Reads c = readCase("std-text-at-end");
        assertEquals(Arrays.asList("Frame", "Err(AST__XMLCM)"), c.names());
        assertEquals(
                Arrays.asList("astXmlAddCharData(xml): Illegal attempt to add non-white character data to the "
                        + "prologue or epilogue of an XML document: \"junk\"."),
                c.messages());
        assertCReadsAFrame("std-text-at-end");
    }

    /**
     * A byte order mark is character data to the reader, which refuses it outside every element as
     * C does ({@code std-bom}); it is an XmlChan's line source that passes over one that starts the
     * source, as XML 1.0 §4.3.3 has it.
     */
    @Test
    void aByteOrderMarkIsCharacterDataToTheReader() throws IOException {
        Reads r = readCase("std-bom");
        assertEquals(Arrays.asList("Err(AST__XMLCM)"), r.names());
        assertEquals(cMessages("std-bom"), r.messages());
        assertEquals("AST__XMLCM", cStatus("std-bom"));
    }

    /**
     * A CDATA section outside every element is refused at both Skips, as XML 1.0 §2.1 [1] document
     * allows none there; C passes over one at Skip 1. A usable element with no namespace takes the
     * AST namespace, which its content inherits.
     */
    @Test
    void cdataBeforeAnElementIsBadinAtBothSkips() throws IOException {
        String frame = "<Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>";
        for (boolean skip : new boolean[] {false, true}) {
            assertRefusal(
                    "AST__BADIN",
                    "astRead(XmlChan): Cannot interpret the input data: \"<![CDATA[x]]>\".",
                    firstError("<![CDATA[x]]>" + frame, skip, "Frame"));
        }
        assertEquals(
                cMessages("c-cdata-outside"),
                readCase("std-cdata-outside-skip1").messages());
        assertCReadsAFrame("std-cdata-outside-skip1");

        XmlElement f = readOne(frame, true, FRAME_USABLE);
        assertEquals(AST, f.namespace);
        assertEquals(1, f.declarations.size());
        assertEquals(Arrays.asList(null, AST, AST), Arrays.asList(f.declarations.get(0)));
        assertEquals(1, f.items.size());
        XmlElement.Item item = f.items.get(0);
        assertEquals(XmlElement.Item.Kind.ELEMENT, item.kind);
        assertEquals("_attribute", item.element.name);
        assertEquals(AST, item.element.namespace);
        assertEquals(2, item.element.attrs.size());
        assertEquals(Arrays.asList("name", "Naxes", "Naxes"), Arrays.asList(item.element.attrs.get(0)));
        assertEquals(Arrays.asList("value", "1", "1"), Arrays.asList(item.element.attrs.get(1)));
    }

    @Test
    void aDeclarationAndDoctypeBeforeTheElementPassAtSkipZero() throws IOException {
        assertEquals(
                Arrays.asList("a", "None"),
                readAll("<?xml version=\"1.0\"?><!DOCTYPE a><!--c--><?pi x?><a/>", false, e -> "a".equals(e.name))
                        .names());
    }

    @Test
    void malformedMarkupIsXmlwf() throws IOException {
        // The end of the source inside markup is the tokenizer's refusal, with C's text.
        Reads r = readCase("c-eof-in-markup");
        assertEquals(cStatus("c-eof-in-markup"), r.error.getStatusName());
        assertEquals(cMessages("c-eof-in-markup"), r.messages());
        // The usable element has taken the AST namespace, and has no content.
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Start tag \"<a xmlns=\"" + AST + "\"/>\" closed by end tag \"</b>\".",
                firstError("<a></b>", false, "a"));
    }

    @Test
    void textSplitAtReferencesIsOneDecodedItem() throws IOException {
        XmlElement a = readOne("<a> x &amp;\n&#65;&lt; </a>", false, e -> "a".equals(e.name));
        assertEquals(1, a.items.size());
        assertEquals(XmlElement.Item.Kind.TEXT, a.items.get(0).kind);
        assertEquals(" x &A< ", a.items.get(0).text);
    }

    @Test
    void endOfInputInsideAnOpenElementIsXmlwf() throws IOException {
        String expected = "astRead(XmlChan): End of XML input text reached whilst reading the content of element "
                + WRAPPER + ".";
        // Left open by the read that returned a.
        Reads r = readAll("<w><a/>", true, e -> "a".equals(e.name));
        assertEquals(Arrays.asList("a", "Err(AST__XMLWF)"), r.names());
        assertEquals(expected, r.error.getMsgText());
        // Being searched by the read that meets the end.
        assertRefusal("AST__XMLWF", expected, firstError("<w><b/>", true, "a"));
        // The attributes are quoted with the tag.
        assertEquals(
                "astRead(XmlChan): End of XML input text reached whilst reading the content of element <w xmlns=\""
                        + AST + "\" x=\"1\"/>.",
                firstError("<w x=\"1\"><b/>", true, "a").getMsgText());
    }

    @Test
    void markupErrorsQuoteTheMarkupAsWritten() throws IOException {
        String[][] cases = {
            {
                "<Frame><!DOCTYPE  a ></Frame>",
                "0",
                "astRead(XmlChan): An DOCTYPE tag \"<!DOCTYPE  a >\" was encountered within the body of the document."
            },
            {
                "<w><?xml version=\"1.0\" ?></w><Frame/>",
                "1",
                "astRead(XmlChan): An XML declaration \"<?xml version=\"1.0\" ?>\" was encountered within the body "
                        + "of the document."
            },
            {"<w></b>", "1", "astRead(XmlChan): Start tag \"" + WRAPPER + "\" closed by end tag \"</b>\"."},
            {"</b>", "1", "astRead(XmlChan): Unmatched end tag \"</b>\" encountered."}
        };
        for (String[] c : cases) {
            assertRefusal("AST__XMLWF", c[2], firstError(c[0], "1".equals(c[1]), "Frame"));
        }
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): An DOCTYPE tag \"<!DOCTYPE  a  [ <!ENTITY x 'y'> ] >\" was encountered within the "
                        + "body of the document.",
                firstError("<w><!DOCTYPE  a  [ <!ENTITY x 'y'> ] ></w><Frame/>", true, "Frame"));
    }

    /**
     * The outcome of each read of {@code text} with Frame and UnitMap usable, the message of the
     * failure that ends them last, if any.
     */
    private static List<String> readObjects(String text, boolean skip) throws IOException {
        Reads r = readAll(text, skip, e -> "Frame".equals(e.name) || "UnitMap".equals(e.name));
        // A read that gives no element ends the document.
        assertTrue(r.ctx.open.isEmpty(), text);
        List<String> out = new ArrayList<>(r.names());
        out.add(r.error == null ? null : r.error.getMsgText());
        return out;
    }

    /** The names {@code names} and then {@code message}. */
    private static List<String> outcome(String message, String... names) {
        List<String> out = new ArrayList<>(Arrays.asList(names));
        out.add(message);
        return out;
    }

    private static final String MULTIPLE_ROOTS = "astRead(XmlChan): Multiple root elements encountered.";
    private static final String MULTIPLE_DOCTYPES = "astRead(XmlChan): Multiple DOCTYPE tags encountered.";
    private static final String DECLARATION_IN_BODY = "astRead(XmlChan): An XML declaration "
            + "\"<?xml version=\"1.0\"?>\" was encountered within the body of the document.";

    @Test
    void aSecondRootElementIsXmlwf() throws IOException {
        // A wrapper from inside which an element was returned stays the root.
        for (String text : new String[] {
            "<w><Frame></Frame></w><UnitMap></UnitMap>",
            "<w><Frame></Frame></w><v><UnitMap></UnitMap></v>",
            "<w><Frame/></w><UnitMap/>"
        }) {
            assertEquals(outcome(MULTIPLE_ROOTS, "Frame", "Err(AST__XMLWF)"), readObjects(text, true), text);
        }
        // A returned top-level element, or a wrapper searched without result, leaves the document.
        assertEquals(outcome(null, "Frame", "UnitMap", "None"), readObjects("<Frame/><UnitMap/>", false));
        assertEquals(
                outcome(null, "Frame", "UnitMap", "None"), readObjects("<Frame></Frame><UnitMap></UnitMap>", false));
        assertEquals(outcome(null, "Frame", "None"), readObjects("<w><b/></w><Frame/>", true));
        // C's refusal.
        Reads r = readCase("c-root-repeated");
        assertEquals(cReads("c-root-repeated"), r.names().subList(0, 1));
        assertEquals(cStatus("c-root-repeated"), r.error.getStatusName());
        assertEquals(cMessages("c-root-repeated"), r.messages());
    }

    @Test
    void aDocumentTypeDeclarationFollowsThePrologueRules() throws IOException {
        assertEquals(
                outcome(MULTIPLE_DOCTYPES, "Err(AST__XMLWF)"),
                readObjects("<?xml version=\"1.0\"?><!DOCTYPE x><!DOCTYPE y><Frame/>", false));
        assertEquals(
                outcome(MULTIPLE_DOCTYPES, "Frame", "Err(AST__XMLWF)"),
                readObjects("<?xml version=\"1.0\"?><!DOCTYPE x><Frame/><!DOCTYPE y><UnitMap/>", false));
        assertEquals(
                outcome(null, "Frame", "UnitMap", "None"),
                readObjects("<?xml version=\"1.0\"?><Frame/><!DOCTYPE x><UnitMap/>", false));
        assertEquals(
                outcome(
                        "astRead(XmlChan): An DOCTYPE tag \"<!DOCTYPE x>\" was encountered within the body of the "
                                + "document.",
                        "Frame",
                        "Err(AST__XMLWF)"),
                readObjects("<w><Frame></Frame></w><!DOCTYPE x>", true));
        assertEquals(
                outcome(null, "Frame", "None"),
                readObjects("<?xml version=\"1.0\"?><w><b></b></w><!DOCTYPE x><Frame/>", true));
        // C crashes on these, reading the document type of a prologue that does not exist.
        assertEquals(outcome(null, "Frame", "None"), readObjects("<!DOCTYPE x><Frame/>", false));
        assertEquals(outcome(null, "Frame", "None"), readObjects("<!--c--><Frame/>", false));
    }

    /**
     * A document type declaration with an internal subset inside or after the root element, or after
     * another, is refused for where it is, as C refuses it once it has read the subset through.
     */
    @Test
    void aDoctypeWithASubsetInTheBodyIsRefusedForWhereItIs() throws IOException {
        Reads r = readCase("c-doctype-subset-in-body");
        assertEquals(cStatus("c-doctype-subset-in-body"), r.error.getStatusName());
        assertEquals(cMessages("c-doctype-subset-in-body"), r.messages());
        // In an element searched at Skip 1, and after a wrapper from inside which an element was returned.
        String raw = "<!DOCTYPE Frame [<!ENTITY t \"T\">]>";
        for (String text : new String[] {"<w>" + raw + "</w>", "<w><Frame/></w>" + raw}) {
            AstException e = readAll(text, true, FRAME_USABLE).error;
            assertEquals(cStatus("c-doctype-subset-in-body"), e.getStatusName(), text);
            assertEquals(cMessages("c-doctype-subset-in-body"), HardeningOracleTest.messages(e), text);
        }
    }

    /**
     * A document type declaration inside an element or after a kept root is refused for where it is
     * whatever else is wrong in it: a name that is not a name, an external identifier that is not
     * one, a subset after a literal holding {@code >}, at which C ends the declaration. In its place
     * each is refused as the tokenizer refuses it there.
     */
    @Test
    void aMisplacedDoctypeIsRefusedForWhereItIsWhateverIsWrongInIt() throws IOException {
        String[][] cases = {
            {"c-doctype-name-in-body", "<!DOCTYPE 1Frame>"},
            {"c-doctype-external-id-in-body", "<!DOCTYPE Frame junk>"},
            {"c-doctype-literal-gt-in-body", "<!DOCTYPE Frame SYSTEM \"a>b\" [<!ENTITY t \"T\">]>"}
        };
        for (String[] c : cases) {
            for (String text : new String[] {"<w>" + c[1] + "</w>", "<w><Frame/></w>" + c[1]}) {
                AstException e = readAll(text, true, FRAME_USABLE).error;
                assertEquals(cStatus(c[0]), e.getStatusName(), text);
                assertEquals(cMessages(c[0]), HardeningOracleTest.messages(e), text);
            }
        }
        for (String name : Arrays.asList(
                "std-doctype-name",
                "std-doctype-external-id",
                "std-doctype-system-without-space",
                "std-doctype-public-without-system",
                "std-doctype-pubid-char",
                "std-doctype-system-lower-case",
                "std-doctype-public-without-space")) {
            AstException want = XmlTokenizerTest.refusal(name, FRAME);
            AstException got = readCase(name).error;
            assertEquals(want.getStatusName(), got.getStatusName(), name);
            assertEquals(HardeningOracleTest.messages(want), HardeningOracleTest.messages(got), name);
        }
    }

    /** A document type declaration with an internal subset after another is refused as a second one. */
    @Test
    void aDoctypeWithASubsetAfterAnotherIsRefusedAsASecond() throws IOException {
        Reads r = readCase("c-doctype-subset-repeated");
        assertEquals(cStatus("c-doctype-subset-repeated"), r.error.getStatusName());
        assertEquals(cMessages("c-doctype-subset-repeated"), r.messages());
    }

    /**
     * A document type declaration with an internal subset where one may be is refused, as its
     * declarations would have to be applied; C keeps the subset and applies none of them.
     */
    @Test
    void aDoctypeWithASubsetInThePrologueIsRefused() throws IOException {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Unsupported internal subset found in XML DOCTYPE tag "
                        + "\"<!DOCTYPE Frame [<!ENTITY t \"T\">]>\".",
                readCase("std-doctype-with-subset").error);
        assertCReadsAFrame("std-doctype-with-subset");
    }

    /**
     * A document type declaration's name is a qualified name (Namespaces in XML 1.0 §5 [16]), which C
     * does not check; it is checked after where the declaration is, and before its internal subset.
     */
    @Test
    void aDoctypeNameThatIsNotAQualifiedNameIsRefused() throws IOException {
        String[][] cases = {
            {"std-doctype-qname-colons", "a:b:c"},
            {"std-doctype-qname-leading-colon", ":a"},
            {"std-doctype-qname-trailing-colon", "a:"}
        };
        for (String[] c : cases) {
            assertRefusal(
                    "AST__XMLNM",
                    "astRead(XmlChan): The illegal XML DOCTYPE name \"" + c[1] + "\" was encountered.",
                    readCase(c[0]).error);
            assertCReadsAFrame(c[0]);
        }
        assertEquals(
                Collections.singletonList(
                        cMessages("c-doctype-in-body").get(0).replace("<!DOCTYPE Frame>", "<!DOCTYPE a:b:c>")),
                HardeningOracleTest.messages(readAll("<Frame><!DOCTYPE a:b:c></Frame>", false, FRAME_USABLE).error));
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The illegal XML DOCTYPE name \"a:b:c\" was encountered.",
                readAll(" <!DOCTYPE a:b:c [<!ENTITY t \"T\">]><Frame/>", false, FRAME_USABLE).error);
        assertEquals(outcome(null, "Frame", "None"), readObjects(" <!DOCTYPE p:Frame><Frame/>", false));
    }

    @Test
    void anXmlDeclarationMustStartTheDocument() throws IOException {
        Object[][] cases = {
            {"<?xml version=\"1.0\"?><Frame/><?xml version=\"1.0\"?><UnitMap/>", false, true, "Frame"},
            {"<Frame/><?xml version=\"1.0\"?><UnitMap/>", false, false, "Frame", "UnitMap"},
            {"<Frame/> <?xml version=\"1.0\"?><UnitMap/>", false, true, "Frame"},
            {"<?xml version=\"1.0\"?><?xml version=\"1.0\"?><Frame/>", false, true},
            {" <?xml version=\"1.0\"?><Frame/>", false, true},
            {"<w><Frame></Frame></w><?xml version=\"1.0\"?>", true, true, "Frame"},
            {"<?xml version=\"1.0\"?><w></w><?xml version=\"1.0\"?><Frame/>", true, true},
            {"<?xml version=\"1.0\"?><!--c--><?pi x?><Frame/><!--d--><UnitMap/>", false, false, "Frame", "UnitMap"},
            // C crashes on this one, adding the comment to a prologue that does not exist.
            {"<!--c--><?xml version=\"1.0\"?><Frame/>", false, true}
        };
        for (Object[] c : cases) {
            String text = (String) c[0];
            boolean refused = (Boolean) c[2];
            List<String> names = new ArrayList<>();
            for (int i = 3; i < c.length; i++) {
                names.add((String) c[i]);
            }
            names.add(refused ? "Err(AST__XMLWF)" : "None");
            assertEquals(
                    outcome(refused ? DECLARATION_IN_BODY : null, names.toArray(new String[0])),
                    readObjects(text, (Boolean) c[1]),
                    text);
        }
    }

    @Test
    void dataTheSourceEndsInIsNotContent() throws IOException {
        // The tag is that of an element with no content.
        for (String text : new String[] {"<Frame>abc", "<Frame> "}) {
            assertRefusal(
                    "AST__XMLWF",
                    "astRead(XmlChan): End of XML input text reached whilst reading the content of element " + FRAME
                            + ".",
                    firstError(text, false, "Frame"));
        }
    }

    @Test
    void aDiscardedDocumentKeepsTheRestOfTheLine() throws IOException {
        // A failed read discards the document; the next read goes on along the line.
        XmlReadContext ctx = new XmlReadContext();
        XmlInput.LineSource src = source("<a/><b/>");
        XmlReader.Usable b = e -> "b".equals(e.name);
        assertThrows(AstException.class, () -> XmlReader.readUsableElement(ctx, src, false, b));
        assertEquals("b", XmlReader.readUsableElement(ctx, src, false, b).name);
        // So does an explicit discard after a read that leaves elements open.
        XmlReadContext ctx2 = new XmlReadContext();
        XmlInput.LineSource src2 = source("<w><a/><b/></w>");
        XmlReader.Usable ab = e -> "a".equals(e.name) || "b".equals(e.name);
        assertEquals("a", XmlReader.readUsableElement(ctx2, src2, true, ab).name);
        ctx2.discardDocument();
        assertTrue(ctx2.open.isEmpty());
        assertFalse(ctx2.rootKept || ctx2.prolog || ctx2.doctype || ctx2.epilogue);
        assertEquals("b", XmlReader.readUsableElement(ctx2, src2, true, ab).name);
    }

    /**
     * A start tag is quoted as C's {@code FormatTag} writes it: namespace URIs as written, and
     * attribute values with the five predefined entities replaced and then escaped again
     * (c-eof-in-element-quoted-values).
     */
    @Test
    void namespaceUrisAreQuotedAsWritten() throws IOException {
        assertEquals(
                "astRead(XmlChan): End of XML input text reached whilst reading the content of element "
                        + "<w xmlns=\"a'b\"/>.",
                firstError("<w xmlns=\"a'b\"><b/>", true, "a").getMsgText());
        assertEquals(
                "astRead(XmlChan): End of XML input text reached whilst reading the content of element <p:b/>.",
                firstError("<w xmlns:p=\"a&amp;b\"><p:b>", true, "a").getMsgText());
        Reads r = readCase("c-eof-in-element-quoted-values");
        assertEquals(cStatus("c-eof-in-element-quoted-values"), r.error.getStatusName());
        assertEquals(cMessages("c-eof-in-element-quoted-values"), r.messages());
        // The URIs as written in Java's own refusals too.
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The XML namespace prefix \"xml\" cannot be bound to \"urn:&#120;\".",
                firstError("<Frame xmlns:xml=\"urn:&#120;\"/>", false, "Frame"));
    }

    /**
     * A start tag is quoted with the default namespace's declaration first, then the prefixes'
     * declarations, then the attributes, each in the order written, as C's {@code FormatTag} writes
     * it, whatever order the tag gives them in ({@code c-eof-in-element-declarations-reordered}).
     */
    @Test
    void aTagIsQuotedWithItsDeclarationsFirst() throws IOException {
        String want = "astRead(XmlChan): End of XML input text reached whilst reading the content of element "
                + "<w xmlns=\"urn:d\" xmlns:p=\"urn:p\" a=\"1\"/>.";
        assertEquals(Collections.singletonList(want), cMessages("c-eof-in-element-declarations-reordered"));
        Reads r = readCase("c-eof-in-element-declarations-reordered");
        assertEquals(cStatus("c-eof-in-element-declarations-reordered"), r.error.getStatusName());
        assertEquals(Collections.singletonList(want), r.messages());
    }

    /**
     * A namespace declaration that binds a prefix to an empty URI is refused (Namespaces in XML 1.0
     * §5, NSC No Prefix Undeclaring). C keeps the empty URI as the prefix's namespace, which is
     * neither none nor AST's, and Rust does too; an empty default namespace is no namespace.
     */
    @Test
    void aPrefixBoundToABlankUriIsRefused() throws IOException {
        String message = "astRead(XmlChan): An empty string was supplied instead of an XML namespace URI for the "
                + "prefix \"p\".";
        assertRefusal("AST__XMLNM", message, readAll("<w xmlns:p=\"\"><p:Frame/></w>", true, FRAME_USABLE).error);
        assertRefusal("AST__XMLNM", message, firstError("<w xmlns:p=\"\"><p:b>", true, "Frame"));
        assertRefusal("AST__XMLNM", message, readCase("std-empty-prefixed-uri").error);
        assertCReadsAFrame("std-empty-prefixed-uri");
        // An empty default namespace is no namespace.
        assertEquals(
                Arrays.asList("Frame", "None"),
                readAll("<w xmlns=\"\"><Frame></Frame></w>", true, FRAME_USABLE).names());
    }

    /**
     * A prefix that no declaration in scope binds is refused (Namespaces in XML 1.0 §5, NSC Prefix
     * Declared), before the element is offered to the test. C and Rust give the element no
     * namespace, so that C reads {@code <p:Frame>} as a Frame.
     */
    @Test
    void anUnboundPrefixIsRefused() throws IOException {
        String message = "astRead(XmlChan): The undeclared XML element prefix name \"p\" was encountered.";
        List<String> seen = new ArrayList<>();
        Reads r = readAll("<p:Frame></p:Frame>", false, e -> {
            seen.add(e.name);
            return FRAME_USABLE.test(e);
        });
        assertRefusal("AST__XMLNM", message, r.error);
        assertTrue(seen.isEmpty());
        assertRefusal("AST__XMLNM", message, firstError("<p:b>", true, "Frame"));
        assertRefusal("AST__XMLNM", message, readCase("std-unbound-prefix").error);
        assertCReadsAFrame("std-unbound-prefix");
    }

    @Test
    void aFreshContextIsEmpty() throws IOException {
        XmlReadContext ctx = new XmlReadContext();
        XmlInput.LineSource src = source("<w><a/><a/></w>\n<c/>");
        XmlReader.Usable usable = e -> "a".equals(e.name) || "c".equals(e.name);
        assertNotNull(XmlReader.readUsableElement(ctx, src, true, usable));
        assertEquals(1, ctx.open.size());
        assertTrue(ctx.rootKept);
        XmlReadContext copy = ctx.fresh();
        assertTrue(copy.open.isEmpty());
        assertFalse(copy.rootKept || copy.prolog || copy.doctype || copy.epilogue);
        // The copy starts on a new line of the source, not the rest of the one held.
        assertEquals("c", XmlReader.readUsableElement(copy, src, false, usable).name);
        assertEquals(1, ctx.open.size());
    }

    // ------------------------------------------------------------------
    // The probe's refusals that are the reader's
    // ------------------------------------------------------------------

    /**
     * Each {@code c-} case the tokenizer reads through, or refuses only when told where a document
     * type declaration is, is refused in a read with C's status and messages, after the Objects C
     * reads before it. For an end tag whose name C's {@code CheckPrefName} refuses, C quotes the
     * enclosing tag as "(null)", having failed to format it; the reader quotes the tag.
     */
    @Test
    void eachCRefusalTheTokenizerReadsThroughIsTheReaders() throws IOException {
        List<String> nullTag = Arrays.asList("c-end-tag-prefix-empty", "c-end-tag-name-empty", "c-end-tag-name-colons");
        assertEquals(24, XmlTokenizerErrorsTest.READER.size());
        assertEquals(10, XmlTokenizerErrorsTest.PLACED.size());
        List<String> names = new ArrayList<>(XmlTokenizerErrorsTest.READER);
        names.addAll(XmlTokenizerErrorsTest.PLACED);
        for (String name : names) {
            Reads r = readCase(name);
            List<String> classes = new ArrayList<>();
            for (XmlElement e : r.elements) {
                classes.add(e.name);
            }
            assertEquals(cReads(name), classes, name);
            assertNotNull(r.error, name);
            assertEquals(cStatus(name), r.error.getStatusName(), name);
            List<String> want = new ArrayList<>(cMessages(name));
            if (nullTag.contains(name)) {
                assertTrue(want.get(1).contains("\"(null)\""), name);
                want.set(1, want.get(1).replace("\"(null)\"", "\"" + FRAME + "\""));
            }
            assertEquals(want, r.messages(), name);
        }
    }

    /**
     * A name with two colons is not a qualified name; C refuses its part after the first colon, as
     * c-element-name-colons and c-attribute-name-colons show inside an element, wherever the name
     * is.
     */
    @Test
    void aNameWithTwoColonsIsRefusedWithCsText() throws IOException {
        for (String text : new String[] {"<a:b:c/>", "<Frame><a:b:c/></Frame>", "<w><a:b:c x=\"1\"/></w>"}) {
            AstException e = readAll(text, true, FRAME_USABLE).error;
            assertEquals(cStatus("c-element-name-colons"), e.getStatusName(), text);
            assertEquals(cMessages("c-element-name-colons"), HardeningOracleTest.messages(e), text);
        }
        AstException e = readAll("<Frame a:b:c=\"1\"/>", false, FRAME_USABLE).error;
        assertEquals(cStatus("c-attribute-name-colons"), e.getStatusName());
        assertEquals(cMessages("c-attribute-name-colons"), HardeningOracleTest.messages(e));
    }

    /**
     * An end tag whose name has two colons is refused as C's {@code CheckPrefName} refuses it, for
     * its part after the prefix, and then as closing the element open ({@code
     * c-end-tag-name-colons}), where C quotes that element's tag as "(null)", having failed to
     * format it; outside every element, as closing none.
     */
    @Test
    void anEndTagNameWithTwoColonsIsRefusedWithCsText() throws IOException {
        List<String> want = cMessages("c-end-tag-name-colons");
        assertEquals(
                Arrays.asList(
                        "astRead(XmlChan): The illegal XML element name \"b:c\" was encountered.",
                        "astRead(XmlChan): Start tag \"(null)\" closed by end tag \"</a:b:c>\"."),
                want);
        Reads r = readCase("c-end-tag-name-colons");
        assertEquals(cStatus("c-end-tag-name-colons"), r.error.getStatusName());
        assertEquals(Arrays.asList(want.get(0), want.get(1).replace("\"(null)\"", "\"" + FRAME + "\"")), r.messages());
        AstException e = readAll("</a:b:c>", false, FRAME_USABLE).error;
        assertEquals("AST__XMLWF", e.getStatusName());
        assertEquals(
                Arrays.asList(want.get(0), "astRead(XmlChan): Unmatched end tag \"</a:b:c>\" encountered."),
                HardeningOracleTest.messages(e));
    }

    // ------------------------------------------------------------------
    // The probe's std- cases that are the reader's
    // ------------------------------------------------------------------

    @Test
    void aNameStartingWithAColonIsRefused() throws IOException {
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The illegal XML attribute name \":name\" was encountered.",
                readCase("std-leading-colon").error);
        assertCReadsAFrame("std-leading-colon");
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The illegal XML element name \":Frame\" was encountered.",
                readAll("<:Frame/>", false, FRAME_USABLE).error);
    }

    @Test
    void aDeclarationOfAnEmptyPrefixIsRefused() throws IOException {
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): An empty string was supplied instead of an XML namespace prefix name.",
                readCase("std-empty-declared-prefix").error);
        assertCReadsAFrame("std-empty-declared-prefix");
    }

    @Test
    void attributesWithOneNamespaceAndLocalNameAreRefused() throws IOException {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Attributes \"a:v\" and \"b:v\" have the same namespace and local name in XML "
                        + "tag \"<_attribute name=\"Naxes\" value=\"1\" a:v=\"1\" b:v=\"2\"/>\".",
                readCase("std-attribute-repeated-by-namespace").error);
        assertCReadsAFrame("std-attribute-repeated-by-namespace");

        // The attribute refused is the first with the namespace and local name of one before it,
        // named with that one, however many attributes the tag has.
        StringBuilder tag = new StringBuilder("<a xmlns:p=\"urn:x\" xmlns:q=\"urn:x\"");
        for (int i = 0; i < 20000; i++) {
            tag.append(" p:v").append(i).append("=\"\"");
        }
        tag.append(" q:v6=\"\" q:v5=\"\"/>");
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Attributes \"p:v6\" and \"q:v6\" have the same namespace and local name in XML "
                        + "tag \"" + tag + "\".",
                firstError(tag.toString(), false, "a"));
    }

    @Test
    void aDeclarationOfThePrefixXmlnsIsRefused() throws IOException {
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The XML namespace prefix \"xmlns\" cannot be declared.",
                readCase("std-xmlns-prefix-declared").error);
        assertCReadsAFrame("std-xmlns-prefix-declared");
    }

    @Test
    void thePrefixXmlBoundToAnotherNamespaceIsRefused() throws IOException {
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The XML namespace prefix \"xml\" cannot be bound to \"urn:x\".",
                readCase("std-xml-prefix-rebound").error);
        assertCReadsAFrame("std-xml-prefix-rebound");
    }

    @Test
    void aPiTargetWithAColonIsRefusedAnywhere() throws IOException {
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"a:b\" encountered.",
                readCase("std-pi-target-colon").error);
        assertCReadsAFrame("std-pi-target-colon");
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"a:b\" encountered within element " + FRAME + ".",
                readAll("<Frame><?a:b?></Frame>", false, FRAME_USABLE).error);
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"a:b\" encountered within element " + WRAPPER + ".",
                readAll("<w><?a:b?><Frame/></w>", true, FRAME_USABLE).error);
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"a:b\" encountered within element " + WRAPPER + ".",
                readCase("std-pi-target-colon-in-wrapper").error);
        assertCReadsAFrame("std-pi-target-colon-in-wrapper");
        // C refuses the PI in the Frame only as an item no loader reads.
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"a:b\" encountered within element " + FRAME_OPEN + ".",
                readCase("std-pi-target-colon-within").error);
        assertEquals("AST__BADIN", cStatus("std-pi-target-colon-within"));
        assertEquals(
                Collections.singletonList("astRead(XmlChan): The following processing instruction was not recognised "
                        + "as valid input within a Frame: <?a:b?>"),
                cMessages("std-pi-target-colon-within"));
    }

    // ------------------------------------------------------------------
    // Further namespace rules, where C reads the document otherwise
    // ------------------------------------------------------------------

    /** NSC Prefix Declared applies to attributes too; C keeps the attribute with its prefix. */
    @Test
    void anUnboundAttributePrefixIsRefused() throws IOException {
        String message = "astRead(XmlChan): The undeclared XML attribute prefix name \"p\" was encountered.";
        assertRefusal("AST__XMLNM", message, readAll("<Frame p:x=\"1\"/>", false, FRAME_USABLE).error);
        assertRefusal("AST__XMLNM", message, readCase("std-unbound-attribute-prefix").error);
        assertCReadsAFrame("std-unbound-attribute-prefix");
    }

    /**
     * The prefix {@code xml} is bound to its namespace without a declaration (Namespaces in XML 1.0
     * §3): an attribute may use it, and an element using it is in that namespace, where C, finding
     * no declaration, gives it none.
     */
    @Test
    void thePrefixXmlIsBoundWithoutADeclaration() throws IOException {
        XmlElement f = readOne("<Frame xml:lang=\"en\"/>", false, FRAME_USABLE);
        assertEquals(Arrays.asList("xml:lang", "en", "en"), Arrays.asList(f.attrs.get(0)));
        List<String> seen = new ArrayList<>();
        Reads r = readAll("<xml:Frame/>", false, e -> {
            seen.add(e.namespace);
            return FRAME_USABLE.test(e);
        });
        assertEquals(Collections.singletonList("http://www.w3.org/XML/1998/namespace"), seen);
        assertEquals("AST__BADIN", r.error.getStatusName());
        assertEquals(
                Arrays.asList("Frame", "None"),
                readAll("<Frame xmlns:xml=\"http://www.w3.org/XML/1998/namespace\"/>", false, FRAME_USABLE)
                        .names());
        assertRefusal(
                "AST__BADIN",
                "astRead(XmlChan): Cannot interpret the input data: \"<xml:Frame>\".",
                readCase("std-xml-prefix-undeclared").error);
        assertCReadsAFrame("std-xml-prefix-undeclared");
    }

    /** The reserved prefixes and namespaces of Namespaces in XML 1.0 §3, which C does not check. */
    @Test
    void reservedPrefixesAndNamespacesAreRefused() throws IOException {
        String xml = "http://www.w3.org/XML/1998/namespace";
        String xmlns = "http://www.w3.org/2000/xmlns/";
        String[][] cases = {
            {
                "<xmlns:Frame/>",
                "astRead(XmlChan): The XML namespace prefix \"xmlns\" cannot be used in the element name "
                        + "\"xmlns:Frame\"."
            },
            {
                "<Frame xmlns:p=\"" + xml + "\"/>",
                "astRead(XmlChan): The XML namespace \"" + xml + "\" cannot be bound to the prefix \"p\"."
            },
            {
                "<Frame xmlns:p=\"" + xmlns + "\"/>",
                "astRead(XmlChan): The XML namespace \"" + xmlns + "\" cannot be bound to the prefix \"p\"."
            },
            {
                "<Frame xmlns=\"" + xml + "\"/>",
                "astRead(XmlChan): The XML namespace \"" + xml + "\" cannot be declared as the default namespace."
            },
            {
                "<Frame xmlns=\"" + xmlns + "\"/>",
                "astRead(XmlChan): The XML namespace \"" + xmlns + "\" cannot be declared as the default namespace."
            },
            {"<Frame xmlns:xml=\"\"/>", "astRead(XmlChan): The XML namespace prefix \"xml\" cannot be bound to \"\"."}
        };
        for (String[] c : cases) {
            assertRefusal("AST__XMLNM", c[1], readAll(c[0], false, FRAME_USABLE).error);
        }
        // The probe's cases, each of which C reads a Frame from: the six above in the same order,
        // the default namespaces declared on a wrapper read at Skip 1.
        String[] names = {
            "std-xmlns-element-prefix",
            "std-xml-namespace-bound",
            "std-xmlns-namespace-bound",
            "std-xml-namespace-default",
            "std-xmlns-namespace-default",
            "std-xml-prefix-empty-uri"
        };
        for (int i = 0; i < names.length; i++) {
            assertRefusal("AST__XMLNM", cases[i][1], readCase(names[i]).error);
            assertCReadsAFrame(names[i]);
        }
    }

    /**
     * Only an empty default namespace declaration undeclares the default namespace (Namespaces in
     * XML 1.0 §6.2); C takes any value {@code astChrLen} finds blank to undeclare it, and so reads
     * a Frame here.
     */
    @Test
    void aDefaultNamespaceOfWhiteSpaceIsANamespace() throws IOException {
        List<String> seen = new ArrayList<>();
        Reads r = readAll("<Frame xmlns=\" \"/>", false, e -> {
            seen.add(e.namespace);
            return FRAME_USABLE.test(e);
        });
        assertEquals(Collections.singletonList(" "), seen);
        assertRefusal(
                "AST__BADIN", "astRead(XmlChan): Cannot interpret the input data: \"<Frame xmlns=\" \"/>\".", r.error);
        assertRefusal(
                "AST__BADIN",
                "astRead(XmlChan): Cannot interpret the input data: \"<Frame xmlns=\" \">\".",
                readCase("std-default-namespace-white-space").error);
        assertCReadsAFrame("std-default-namespace-white-space");
    }

    /**
     * A prefix outside ASCII is a prefix; C takes a declaration whose prefix {@code astChrLen} finds
     * blank as one of the default namespace, and so refuses this Frame as foreign.
     */
    @Test
    void aPrefixOutsideAsciiIsDeclared() throws IOException {
        XmlElement f = readOne("<Frame xmlns:é=\"urn:x\"/>", false, FRAME_USABLE);
        assertEquals(AST, f.namespace);
        assertEquals(2, f.declarations.size());
        assertEquals(Arrays.asList("é", "urn:x", "urn:x"), Arrays.asList(f.declarations.get(0)));
        assertEquals(Arrays.asList(null, AST, AST), Arrays.asList(f.declarations.get(1)));
        assertEquals(
                Arrays.asList("Frame", "None"),
                readCase("std-non-ascii-prefix-declared").names());
        assertEquals("AST__BADIN", cStatus("std-non-ascii-prefix-declared"));
        assertEquals(
                Collections.singletonList(
                        "astRead(XmlChan): Cannot interpret the input data: \"<Frame xmlns:é=\"urn:x\">\"."),
                cMessages("std-non-ascii-prefix-declared"));
    }

    /**
     * Character data outside every element may only be white space as written (XML 1.0 §2.1 [1]
     * document, [27] Misc), so a reference to a space is refused there, as C refuses it; the
     * message quotes the text with C's five entities replaced, as C's does.
     */
    @Test
    void textOutsideEveryElementIsQuotedAsCQuotesIt() throws IOException {
        for (String name : Arrays.asList("c-text-outside", "c-text-outside-space-reference")) {
            for (boolean skip : new boolean[] {false, true}) {
                AstException e = readAll(String.join("\n", CASES.get(name).lines), skip, FRAME_USABLE).error;
                assertEquals(cStatus(name), e.getStatusName(), name);
                assertEquals(cMessages(name), HardeningOracleTest.messages(e), name);
            }
        }
    }

    // ------------------------------------------------------------------
    // The nesting limit
    // ------------------------------------------------------------------

    @Test
    void elementsNestedDeeperThanTheLimitAreRefused() throws IOException {
        String message =
                "astRead(XmlChan): Elements nested more than " + XmlReader.MAX_XML_NESTING + " deep cannot be read.";
        assertEquals(NativeStream.MAX_NATIVE_NESTING + 1, XmlReader.MAX_XML_NESTING);
        // Wrappers searched for a Frame.
        assertEquals(
                Arrays.asList("Frame", "Err(AST__XMLWF)"),
                readAll(repeat("<w>", XmlReader.MAX_XML_NESTING - 1) + "<Frame/>", true, FRAME_USABLE)
                        .names());
        assertRefusal(
                "AST__LDERR",
                message,
                readAll(repeat("<w>", XmlReader.MAX_XML_NESTING) + "<Frame/>", true, FRAME_USABLE).error);
        // Elements inside a wanted one.
        String inner = repeat("<b>", XmlReader.MAX_XML_NESTING - 1) + repeat("</b>", XmlReader.MAX_XML_NESTING - 1);
        assertEquals(
                Arrays.asList("Frame", "None"),
                readAll("<Frame>" + inner + "</Frame>", false, FRAME_USABLE).names());
        assertRefusal("AST__LDERR", message, readAll("<Frame><b>" + inner + "</b></Frame>", false, FRAME_USABLE).error);
        // Elements inside a wanted one inside wrappers.
        assertRefusal("AST__LDERR", message, readAll("<w><Frame>" + inner + "</Frame></w>", true, FRAME_USABLE).error);
    }

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(s);
        }
        return sb.toString();
    }
}
