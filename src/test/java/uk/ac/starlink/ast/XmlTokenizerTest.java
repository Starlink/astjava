package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;
import uk.ac.starlink.ast.testsupport.XmlReadCases;

/**
 * XmlChan's tokenizer against XML 1.0 (fifth edition): the tokens the standard gives for each
 * {@code std-} case of {@code probes/xmlchan_read_cases.txt}, a place where C's reading departs
 * from the standard, each with what {@code probes/xmlchan_read_probe.c} shows C doing instead; and
 * the reading of each kind of item.
 *
 * <p>A case whose fault lies in an element is read with that element's tag as C formats it as the
 * enclosing tag, as the reader passes it. Namespaces are the reader's: a name is a qualified name
 * as written, and a namespace declaration an attribute like any other.
 */
class XmlTokenizerTest {

    static final Map<String, String> PROBE = ProbeOutput.load("xmlchan_read_probe");

    static final Map<String, XmlReadCases.Case> CASES = XmlReadCases.load();

    /** The tag C quotes for a Frame read with no items, as the reader passes it. */
    static final String FRAME = "<Frame xmlns=\"http://www.starlink.ac.uk/ast/xml/\"/>";

    /** The same Frame's tag once C has added an item to it. */
    static final String FRAME_OPEN = "<Frame xmlns=\"http://www.starlink.ac.uk/ast/xml/\">";

    /** The tag C quotes for the wrapper {@code w} of a case read at Skip 1. */
    static final String WRAPPER = "<w xmlns=\"http://www.starlink.ac.uk/ast/xml/\"/>";

    /** The {@code std-} cases the tests of this class read. */
    private static final List<String> STD_CASES = Arrays.asList(
            "std-gt-in-value",
            "std-space-around-equals",
            "std-end-tag-space",
            "std-non-ascii-name",
            "std-no-space-between-attributes",
            "std-slash-in-attribute-name",
            "std-text-before-quote",
            "std-lt-in-value",
            "std-repeated-attribute",
            "std-forbidden-character-in-value",
            "std-forbidden-character-in-comment",
            "std-reference-to-forbidden-character",
            "std-unknown-entity",
            "std-bare-ampersand",
            "std-numeric-reference",
            "std-line-ends",
            "std-attribute-value-white-space",
            "std-doctype-without-subset",
            "std-doctype-with-subset",
            "std-unbound-prefix",
            "std-empty-prefixed-uri",
            "std-cdata-outside-skip1",
            "std-cdata-end-in-text",
            "std-pi-target-not-name",
            "std-pi-target-colon",
            "std-pi-target-empty",
            "std-xml-declaration-without-version",
            "std-comment-ending-in-dash",
            "std-comment-dash-arrow",
            "std-comment-arrow",
            "std-comment-double-dash-skipped",
            "std-pi-target-xml-skipped",
            "std-slash-in-element-name",
            "std-space-before-empty-end",
            "std-leading-colon",
            "std-empty-declared-prefix",
            "std-reference-in-namespace",
            "std-doctype-literal-gt",
            "std-doctype-name",
            "std-doctype-qname-colons",
            "std-doctype-qname-leading-colon",
            "std-doctype-qname-trailing-colon",
            "std-doctype-external-id",
            "std-doctype-system-without-space",
            "std-doctype-public-without-system",
            "std-doctype-pubid-char",
            "std-cr-in-refused-markup",
            "std-attribute-repeated-by-namespace",
            "std-xmlns-prefix-declared",
            "std-xml-prefix-rebound",
            "std-unbound-attribute-prefix",
            "std-xml-prefix-undeclared",
            "std-xmlns-element-prefix",
            "std-xml-namespace-bound",
            "std-xmlns-namespace-bound",
            "std-xml-namespace-default",
            "std-xmlns-namespace-default",
            "std-xml-prefix-empty-uri",
            "std-default-namespace-white-space",
            "std-non-ascii-prefix-declared",
            "std-pi-target-colon-in-wrapper",
            "std-pi-target-colon-within",
            "std-text-at-end",
            "std-bom");

    // ------------------------------------------------------------------
    // Helpers shared with XmlTokenizerErrorsTest
    // ------------------------------------------------------------------

    /** A source giving {@code lines} in turn, then null. */
    static XmlInput.LineSource source(List<String> lines) {
        Iterator<String> it = lines.iterator();
        return () -> it.hasNext() ? it.next() : null;
    }

    /**
     * The tokens of {@code lines}, read with {@code enclosing} as the tag of any element open, each
     * document type declaration read as one in its place, where only the reader would refuse it.
     */
    static List<XmlToken> tokens(List<String> lines, String enclosing) throws IOException {
        return tokens(lines, enclosing, false);
    }

    /**
     * The tokens of {@code lines}, read with {@code enclosing} as the tag of any element open, each
     * document type declaration placed as the reader places it: in the body inside an element, after
     * another, and otherwise where one may be.
     */
    static List<XmlToken> placedTokens(List<String> lines, String enclosing) throws IOException {
        return tokens(lines, enclosing, true);
    }

    private static List<XmlToken> tokens(List<String> lines, String enclosing, boolean placed) throws IOException {
        XmlInput in = new XmlInput();
        XmlInput.LineSource src = source(lines);
        List<XmlToken> out = new ArrayList<>();
        int depth = 0;
        boolean doctype = false;
        while (true) {
            XmlTokenizer.DoctypePlace place = XmlTokenizer.DoctypePlace.ALLOWED;
            if (placed && depth > 0) {
                place = XmlTokenizer.DoctypePlace.IN_BODY;
            } else if (placed && doctype) {
                place = XmlTokenizer.DoctypePlace.REPEATED;
            }
            XmlToken t = XmlTokenizer.next(in, src, depth > 0 ? enclosing : null, place);
            if (t == null) {
                return out;
            }
            out.add(t);
            if (t.kind == XmlToken.Kind.START && !t.empty) {
                depth++;
            } else if (t.kind == XmlToken.Kind.END) {
                depth = Math.max(0, depth - 1);
            } else if (t.kind == XmlToken.Kind.DOCTYPE) {
                doctype = true;
            }
        }
    }

    /** The tokens of case {@code name}, read with {@code enclosing} as the tag of any element open. */
    static List<XmlToken> tokens(String name, String enclosing) throws IOException {
        XmlReadCases.Case c = CASES.get(name);
        if (c == null) {
            throw new IllegalArgumentException("no case " + name);
        }
        return tokens(c.lines, enclosing);
    }

    /** The tokens of a document given as one line, read outside every element. */
    private static List<String> read(String... lines) throws IOException {
        return describe(tokens(Arrays.asList(lines), FRAME));
    }

    /** The refusal of case {@code name} read with {@code enclosing} as the tag of any element open. */
    static AstException refusal(String name, String enclosing) {
        return assertThrows(AstException.class, () -> tokens(name, enclosing), name);
    }

    /** One line per token, naming its kind and giving what it holds. */
    static List<String> describe(List<XmlToken> tokens) {
        List<String> out = new ArrayList<>();
        for (XmlToken t : tokens) {
            StringBuilder sb = new StringBuilder(t.kind.toString());
            if (t.name != null) {
                sb.append(' ').append(t.name);
            }
            for (String[] a : t.attributes) {
                sb.append(' ').append(a[0]).append('=').append(a[1]);
            }
            if (t.empty) {
                sb.append(" /");
            }
            if (t.text != null) {
                sb.append(" [").append(t.text).append(']');
            }
            out.add(sb.toString());
        }
        return out;
    }

    /** Asserts that {@code e} has status {@code status} and the single message {@code message}. */
    static void assertRefusal(String status, String message, AstException e) {
        assertEquals(status, e.getStatusName());
        assertEquals(message, e.getMsgText());
    }

    /** Asserts that C reads an Object of class {@code cls} from case {@code name}, without error. */
    private static void assertCReads(String name, String cls) {
        String text = PROBE.get(name);
        assertTrue(text.startsWith("read " + cls + "\n"), name + ": " + text);
        assertTrue(text.endsWith("read none\n"), name + ": " + text);
    }

    /** Asserts that C fails on case {@code name} with status {@code status}. */
    private static void assertCRefuses(String name, String status) {
        assertTrue(PROBE.get(name).endsWith("status " + status + "\n"), name + ": " + PROBE.get(name));
    }

    /** Asserts that C's output for case {@code name} holds {@code text}. */
    private static void assertCShows(String name, String text) {
        assertTrue(PROBE.get(name).contains(text), name + ": " + PROBE.get(name));
    }

    // ------------------------------------------------------------------
    // The source
    // ------------------------------------------------------------------

    @Test
    void linesAreJoinedWithNothingBetweenAndEmptyLinesSkipped() throws IOException {
        XmlInput in = new XmlInput();
        XmlInput.LineSource src = source(Arrays.asList("ab", "", "c"));
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.next(src)) >= 0) {
            sb.append((char) c);
        }
        assertEquals("abc", sb.toString());
        assertEquals(-1, in.peek(src));
    }

    @Test
    void aLineIsReadOnlyWhenTheOneHeldIsUsedUp() throws IOException {
        int[] reads = new int[1];
        Iterator<String> it = Arrays.asList("<a/><b/>", "<c/>").iterator();
        XmlInput.LineSource src = () -> {
            reads[0]++;
            return it.hasNext() ? it.next() : null;
        };
        XmlInput in = new XmlInput();
        assertEquals("a", XmlTokenizer.next(in, src, null, XmlTokenizer.DoctypePlace.ALLOWED).name);
        assertEquals("b", XmlTokenizer.next(in, src, null, XmlTokenizer.DoctypePlace.ALLOWED).name);
        assertEquals(1, reads[0]);
        assertEquals("c", XmlTokenizer.next(in, src, null, XmlTokenizer.DoctypePlace.ALLOWED).name);
        assertEquals(2, reads[0]);
        assertNull(XmlTokenizer.next(in, src, null, XmlTokenizer.DoctypePlace.ALLOWED));
    }

    @Test
    void carriageReturnsBecomeLineFeeds() throws IOException {
        XmlInput in = new XmlInput();
        XmlInput.LineSource src = source(Arrays.asList("a\r\nb\rc\r", "\nd"));
        StringBuilder sb = new StringBuilder();
        assertEquals('a', in.peek(src));
        int c;
        while ((c = in.next(src)) >= 0) {
            sb.append((char) c);
        }
        assertEquals("a\nb\nc\nd", sb.toString());
    }

    // ------------------------------------------------------------------
    // The kinds of item
    // ------------------------------------------------------------------

    @Test
    void eachKindOfItemIsRead() throws IOException {
        assertEquals(
                Arrays.asList(
                        "DECLARATION xml [version=\"1.0\" encoding='UTF-8' standalone=\"yes\"]",
                        "TEXT [ ]",
                        "COMMENT [ c ]",
                        "DOCTYPE Frame",
                        "START Frame xmlns=urn:x a=1",
                        "TEXT [x<&>'\"]",
                        "CDATA [<&]]",
                        "PI p [data ?]",
                        "START b c='\" /",
                        "END Frame"),
                read(
                        "<?xml version=\"1.0\" encoding='UTF-8' standalone=\"yes\"?> <!-- c -->",
                        "<!DOCTYPE Frame PUBLIC \"-//a//b\" 'x.dtd'><Frame xmlns='urn:x' a=\"1\">",
                        "x&lt;&amp;&gt;&apos;&quot;<![CDATA[<&]]]>",
                        "<?p  data ??><b c=\"'&quot;\"/></Frame>"));
    }

    @Test
    void eachTokenKeepsTheItemAsWritten() throws IOException {
        List<XmlToken> tokens = tokens(Arrays.asList("<a  x = '1'\t/>t&amp;<!--c--></a >"), FRAME);
        List<String> raw = new ArrayList<>();
        for (XmlToken t : tokens) {
            raw.add(t.raw);
        }
        assertEquals(Arrays.asList("<a  x = '1'\t/>", "t&amp;", "<!--c-->", "</a >"), raw);
    }

    @Test
    void aNameMayHoldAnyNameCharacter() throws IOException {
        assertEquals(Arrays.asList("START :a-b.c_d·𐀀 /"), read("<:a-b.c_d·𐀀/>"));
    }

    // ------------------------------------------------------------------
    // Accepted, where C refuses
    // ------------------------------------------------------------------

    @Test
    void aGreaterThanInAnAttributeValueIsAccepted() throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=a>b /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-gt-in-value", FRAME)));
        assertCRefuses("std-gt-in-value", "AST__XMLWF");
    }

    @Test
    void whiteSpaceAroundEqualsIsAccepted() throws IOException {
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(tokens("std-space-around-equals", FRAME)));
        assertCShows("std-space-around-equals", "The illegal XML attribute name \"name \" was encountered.");
        assertCRefuses("std-space-around-equals", "AST__XMLNM");
    }

    @Test
    void anEndTagMayEndInWhiteSpace() throws IOException {
        List<XmlToken> tokens = tokens("std-end-tag-space", FRAME);
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "END Frame"), describe(tokens));
        assertEquals("</Frame >", tokens.get(2).raw);
        assertCRefuses("std-end-tag-space", "AST__XMLWF");
    }

    @Test
    void aNonAsciiNameIsAccepted() throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame", "START _attribute name=Naxes value=1 /", "START Axé", "END Axé", "END Frame"),
                describe(tokens("std-non-ascii-name", FRAME)));
        assertCRefuses("std-non-ascii-name", "AST__XMLNM");
    }

    /**
     * A document type declaration the reader places inside an element or after another is refused
     * from its {@code <!D} for where it is, with C's text, which quotes it as C ends it.
     */
    @Test
    void aMisplacedDoctypeIsRefusedForWhereItIs() {
        for (String name : Arrays.asList("c-doctype-in-body", "c-doctype-repeated")) {
            AstException e = assertThrows(AstException.class, () -> placedTokens(CASES.get(name).lines, FRAME), name);
            assertCRefuses(name, e.getStatusName());
            assertCShows(name, "\n!  " + e.getMsgText() + "\n");
        }
        // Read where one may be, the reader refuses them.
        assertDoesNotThrow(() -> tokens("c-doctype-in-body", FRAME));
        assertDoesNotThrow(() -> tokens("c-doctype-repeated", FRAME));
    }

    @Test
    void aSystemLiteralMayHoldAGreaterThan() throws IOException {
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]",
                        "DOCTYPE Frame",
                        "START Frame",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-doctype-literal-gt", FRAME)));
        assertCRefuses("std-doctype-literal-gt", "AST__XMLCM");
    }

    @Test
    void commentsStartingWithADashOrAGreaterThanAreAccepted() throws IOException {
        List<String> rest = Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "END Frame");
        List<String> want = new ArrayList<>(Arrays.asList("TEXT [ ]", "COMMENT [->]"));
        want.addAll(rest);
        assertEquals(want, describe(tokens("std-comment-dash-arrow", FRAME)));
        assertCRefuses("std-comment-dash-arrow", "AST__XMLCM");
        want.set(1, "COMMENT [>]");
        assertEquals(want, describe(tokens("std-comment-arrow", FRAME)));
        assertEquals("crashed\n", PROBE.get("std-comment-arrow"));
    }

    // ------------------------------------------------------------------
    // Refused, where C accepts
    // ------------------------------------------------------------------

    @Test
    void attributesWithoutWhiteSpaceBetweenAreRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<_attribute name=\"Naxes\"v...\" encountered within element "
                        + FRAME_OPEN + ".",
                refusal("std-no-space-between-attributes", FRAME));
        assertCReads("std-no-space-between-attributes", "Frame");
    }

    @Test
    void aSlashInAnAttributeNameIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<_attribute na/...\" encountered within element " + FRAME_OPEN
                        + ".",
                refusal("std-slash-in-attribute-name", FRAME));
        assertCReads("std-slash-in-attribute-name", "Frame");
    }

    @Test
    void textBetweenEqualsAndTheQuoteIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"name\" in XML tag \"<_attribute name=j...\".",
                refusal("std-text-before-quote", FRAME));
        assertCReads("std-text-before-quote", "Frame");
    }

    @Test
    void aLessThanInAnAttributeValueIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a<...\".",
                refusal("std-lt-in-value", FRAME));
        assertCReads("std-lt-in-value", "Frame");
        assertCShows("std-lt-in-value", "Title = \"a<b\"");
    }

    @Test
    void aRepeatedAttributeIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Repeated attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a\" value=\"b\"...\".",
                refusal("std-repeated-attribute", FRAME));
        assertCReads("std-repeated-attribute", "Frame");
        assertCShows("std-repeated-attribute", "Title = \"b\"");
    }

    /**
     * The repeat refused is the first attribute that repeats an earlier one, however many the tag
     * has: here {@code b}, although {@code a} is repeated after it, and then {@code a5} after
     * 20,000 others.
     */
    @Test
    void theFirstRepeatedAttributeIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Repeated attribute \"b\" in XML tag \"<x a=\"1\" b=\"1\" b=\"2\"...\".",
                assertThrows(AstException.class, () -> read("<x a=\"1\" b=\"1\" b=\"2\" a=\"2\"/>")));
        StringBuilder tag = new StringBuilder("<x");
        for (int i = 0; i < 20000; i++) {
            tag.append(" a").append(i).append("=\"\"");
        }
        tag.append(" a5=\"\"");
        String want = "astRead(XmlChan): Repeated attribute \"a5\" in XML tag \"" + tag + "...\".";
        assertRefusal("AST__XMLWF", want, assertThrows(AstException.class, () -> read(tag + "/>")));
    }

    @Test
    void aForbiddenCharacterIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal character U+0001 encountered within element " + FRAME_OPEN + ".",
                refusal("std-forbidden-character-in-value", FRAME));
        assertCReads("std-forbidden-character-in-value", "Frame");
        assertCShows("std-forbidden-character-in-value", "Title = \"a\u0001b\"");
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal character U+FFFF encountered.",
                refusal("std-forbidden-character-in-comment", FRAME));
        assertCReads("std-forbidden-character-in-comment", "Frame");
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a&#1;...\".",
                refusal("std-reference-to-forbidden-character", FRAME));
        assertCReads("std-reference-to-forbidden-character", "Frame");
        assertCShows("std-reference-to-forbidden-character", "Title = \"a&#1;b\"");
    }

    @Test
    void aForbiddenCharacterInCharacterDataIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal character U+001F encountered within element " + FRAME + ".",
                assertThrows(AstException.class, () -> read("<Frame>a\u001fb</Frame>")));
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal character U+D800 encountered.",
                assertThrows(AstException.class, () -> read("a\ud800b")));
    }

    @Test
    void anUnknownEntityOrABareAmpersandIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"&nbsp;...\".",
                refusal("std-unknown-entity", FRAME));
        assertCReads("std-unknown-entity", "Frame");
        assertCShows("std-unknown-entity", "Title = \"&nbsp;\"");
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a & ...\".",
                refusal("std-bare-ampersand", FRAME));
        assertCReads("std-bare-ampersand", "Frame");
    }

    @Test
    void aBadReferenceInCharacterDataIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML reference \"&nbsp;\" encountered within element " + FRAME + ".",
                assertThrows(AstException.class, () -> read("<Frame>a&nbsp;b</Frame>")));
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML reference \"&#xD800;\" encountered.",
                assertThrows(AstException.class, () -> read("&#xD800;")));
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML reference \"&#X\" encountered.",
                assertThrows(AstException.class, () -> read("&#X41;")));
    }

    /**
     * A document type declaration with an internal subset where one may be is passed to the reader,
     * which refuses it (std-doctype-with-subset, which C reads); the declaration ends where C ends
     * it.
     */
    @Test
    void aDoctypeWithAnInternalSubsetIsPassedToTheReader() throws IOException {
        List<XmlToken> tokens = tokens(Arrays.asList(" <!DOCTYPE Frame [<!ENTITY t \"T\">]  >", "<Frame/>"), FRAME);
        assertEquals(
                Arrays.asList("TEXT [ ]", "DOCTYPE Frame [<!ENTITY t \"T\">]  ]", "START Frame /"), describe(tokens));
        assertEquals("<!DOCTYPE Frame [<!ENTITY t \"T\">]  >", tokens.get(1).raw);
        // C does not end the subset at a ']' in quotes, and ends the name only at white space or '>'.
        assertEquals(Arrays.asList("DOCTYPE a [\"]\" ]]", "START Frame /"), read("<!DOCTYPE a [\"]\" ]><Frame/>"));
        assertEquals(
                Arrays.asList("DOCTYPE a [<!ENTITY t \"T\"]", "TEXT []>]", "START Frame /"),
                read("<!DOCTYPE a[<!ENTITY t \"T\">]><Frame/>"));
        assertCReads("std-doctype-with-subset", "Frame");
        assertCShows("std-doctype-with-subset", "Title = \"&t;\"");
    }

    /**
     * A subset after a literal holding {@code >}, where C ends the declaration before the subset, has
     * no end C gives, and is refused as the tokenizer reads it.
     */
    @Test
    void aSubsetAfterALiteralCEndsInIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Unsupported internal subset found in XML DOCTYPE tag "
                        + "\"<!DOCTYPE Frame SYSTEM \"a>b\" [\".",
                assertThrows(
                        AstException.class,
                        () -> read(" <!DOCTYPE Frame SYSTEM \"a>b\" [<!ENTITY t \"T\">]><Frame/>")));
    }

    @Test
    void aCdataEndInCharacterDataIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML character data \"]]>\" encountered within element " + WRAPPER + ".",
                refusal("std-cdata-end-in-text", WRAPPER));
        assertCReads("std-cdata-end-in-text", "Frame");
    }

    @Test
    void aPiTargetThatIsNotANameIsRefused() {
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"1x\" encountered.",
                refusal("std-pi-target-not-name", FRAME));
        assertCReads("std-pi-target-not-name", "Frame");
        assertRefusal(
                "AST__XMLPT",
                "astRead(XmlChan): Illegal XML PI target \"\" encountered.",
                refusal("std-pi-target-empty", FRAME));
        assertCReads("std-pi-target-empty", "Frame");
    }

    @Test
    void anXmlDeclarationWithoutAVersionIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML declaration \"<?xml encoding=\"UTF-8\"?>\" encountered.",
                refusal("std-xml-declaration-without-version", FRAME));
        assertCReads("std-xml-declaration-without-version", "Frame");
    }

    @Test
    void aCommentEndingInADashIsRefused() {
        assertRefusal(
                "AST__XMLCM",
                "astRead(XmlChan): Illegal XML comment \"<!--a---...\" encountered.",
                refusal("std-comment-ending-in-dash", FRAME));
        assertCReads("std-comment-ending-in-dash", "Frame");
    }

    @Test
    void aDoubleDashInACommentIsRefusedWhereCSkipsIt() {
        assertRefusal(
                "AST__XMLCM",
                "InitXmlCom(xml): Illegal XML comment supplied \"a--b\" - comments may not contain the string \"--\".",
                refusal("std-comment-double-dash-skipped", WRAPPER));
        assertCReads("std-comment-double-dash-skipped", "Frame");
    }

    @Test
    void aPiTargetXmlIsRefusedWhereCSkipsIt() {
        assertRefusal(
                "AST__XMLPT",
                "InitXmlPI(xml): Illegal XML PI target \"XML\" supplied.",
                refusal("std-pi-target-xml-skipped", WRAPPER));
        assertCReads("std-pi-target-xml-skipped", "Frame");
    }

    @Test
    void aSlashInAnElementNameIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<Ax/i...\" encountered within element " + FRAME + ".",
                refusal("std-slash-in-element-name", FRAME));
        assertCReads("std-slash-in-element-name", "Frame");
    }

    @Test
    void whiteSpaceBetweenTheSlashAndGreaterThanIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<_attribute name=\"Naxes\" value=\"1\"/ ...\" encountered "
                        + "within element " + FRAME_OPEN + ".",
                refusal("std-space-before-empty-end", FRAME));
        assertCReads("std-space-before-empty-end", "Frame");
    }

    @Test
    void aDoctypeNameThatIsNotANameIsRefused() {
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The illegal XML DOCTYPE name \"1Frame\" was encountered.",
                refusal("std-doctype-name", FRAME));
        assertCReads("std-doctype-name", "Frame");
    }

    @Test
    void aDoctypeExternalIdentifierThatIsNotOneIsRefused() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<!DOCTYPE Frame j...\" encountered.",
                refusal("std-doctype-external-id", FRAME));
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<!DOCTYPE Frame SYSTEM\"...\" encountered.",
                refusal("std-doctype-system-without-space", FRAME));
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<!DOCTYPE Frame PUBLIC \"-//a//b\">...\" encountered.",
                refusal("std-doctype-public-without-system", FRAME));
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<!DOCTYPE Frame PUBLIC \"a{...\" encountered.",
                refusal("std-doctype-pubid-char", FRAME));
        for (String name : Arrays.asList(
                "std-doctype-external-id",
                "std-doctype-system-without-space",
                "std-doctype-public-without-system",
                "std-doctype-pubid-char")) {
            assertCReads(name, "Frame");
        }
    }

    @Test
    void aCarriageReturnInRefusedMarkupIsQuotedAsALineFeed() {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<Frame\nnaxes>...\" encountered.",
                refusal("std-cr-in-refused-markup", FRAME));
        assertCShows(
                "std-cr-in-refused-markup", "astRead(XmlChan): Illegal XML tag \"<Frame\rnaxes>...\" encountered.");
        assertCRefuses("std-cr-in-refused-markup", "AST__XMLWF");
    }

    // ------------------------------------------------------------------
    // Read with other values
    // ------------------------------------------------------------------

    @Test
    void numericReferencesAreDecoded() throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=AB /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-numeric-reference", FRAME)));
        assertCShows("std-numeric-reference", "Title = \"&#65;&#x42;\"");
        assertEquals(Arrays.asList("TEXT [𐀀é]"), read("&#x10000;&#233;"));
    }

    @Test
    void lineEndsAreNormalised() throws IOException {
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "TEXT [a\nb\nc\nd]", "END Frame"),
                describe(tokens("std-line-ends", FRAME)));
        // C's CleanText normalises character data alike.
        assertCShows("std-line-ends", "within a Frame: a\nb\nc\nd\n");
    }

    @Test
    void attributeValueWhiteSpaceIsNormalisedButReferencesKept() throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=a b\tc /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-attribute-value-white-space", FRAME)));
        assertCShows("std-attribute-value-white-space", "Title = \"a\tb&#9;c\"");
        assertEquals(Arrays.asList("START a v=x y z /"), read("<a v='x\r\ny\nz'/>"));
    }

    @Test
    void referencesInANamespaceDeclarationAreDecoded() throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame xmlns=http://www.starlink.ac.uk/ast/xml/",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-reference-in-namespace", FRAME)));
        assertCShows("std-reference-in-namespace", "Cannot interpret the input data");
        assertCRefuses("std-reference-in-namespace", "AST__BADIN");
    }

    @Test
    void aDoctypeWithoutInternalSubsetIsSkipped() throws IOException {
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]",
                        "DOCTYPE Frame",
                        "START Frame",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-doctype-without-subset", FRAME)));
        // C reads past it too.
        assertCReads("std-doctype-without-subset", "Frame");
    }

    // ------------------------------------------------------------------
    // Passed to the reader
    // ------------------------------------------------------------------

    /** A document type declaration's name, an XML name, is passed to the reader, which checks it is a qualified name. */
    @Test
    void aDoctypeNameIsPassedToTheReaderAsWritten() throws IOException {
        String[][] cases = {
            {"std-doctype-qname-colons", "a:b:c"},
            {"std-doctype-qname-leading-colon", ":a"},
            {"std-doctype-qname-trailing-colon", "a:"}
        };
        for (String[] c : cases) {
            assertEquals(
                    Arrays.asList(
                            "TEXT [ ]",
                            "DOCTYPE " + c[1],
                            "START Frame",
                            "START _attribute name=Naxes value=1 /",
                            "END Frame"),
                    describe(tokens(c[0], FRAME)),
                    c[0]);
            assertCReads(c[0], "Frame");
        }
    }

    /** Each attribute's value is passed as written as well as decoded, for messages that quote it as C does. */
    @Test
    void attributeValuesArePassedAsWrittenToo() throws IOException {
        List<String[]> attributes = tokens(Arrays.asList("<w xmlns=\"a'b&amp;c&#38;d\" x='&#65;\t\"'/>"), FRAME)
                .get(0)
                .attributes;
        assertEquals(Arrays.asList("xmlns", "a'b&c&d", "a'b&amp;c&#38;d"), Arrays.asList(attributes.get(0)));
        assertEquals(Arrays.asList("x", "A \"", "&#65;\t\""), Arrays.asList(attributes.get(1)));
    }

    @Test
    void namesAndNamespaceDeclarationsArePassedToTheReaderAsWritten() throws IOException {
        assertEquals(
                Arrays.asList("START p:Frame", "START p:_attribute name=Naxes value=1 /", "END p:Frame"),
                describe(tokens("std-unbound-prefix", FRAME)));
        assertEquals(
                Arrays.asList(
                        "START p:w xmlns:p=",
                        "START Frame",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame",
                        "END p:w"),
                describe(tokens("std-empty-prefixed-uri", FRAME)));
        assertEquals(
                Arrays.asList("START Frame", "START _attribute :name=Naxes value=1 /", "END Frame"),
                describe(tokens("std-leading-colon", FRAME)));
        assertEquals(
                Arrays.asList(
                        "START Frame xmlns:=http://www.starlink.ac.uk/ast/xml/",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(tokens("std-empty-declared-prefix", FRAME)));
        assertEquals(
                Arrays.asList(
                        "START Frame xmlns:a=urn:x xmlns:b=urn:x",
                        "START _attribute name=Naxes value=1 a:v=1 b:v=2 /",
                        "END Frame"),
                describe(tokens("std-attribute-repeated-by-namespace", FRAME)));
        assertEquals(
                Arrays.asList("START Frame xmlns:xmlns=urn:x", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(tokens("std-xmlns-prefix-declared", FRAME)));
        assertEquals(
                Arrays.asList("START Frame xmlns:xml=urn:x", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(tokens("std-xml-prefix-rebound", FRAME)));
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]", "PI a:b [y]", "START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(tokens("std-pi-target-colon", FRAME)));
        for (String name : Arrays.asList(
                "std-unbound-prefix",
                "std-empty-prefixed-uri",
                "std-leading-colon",
                "std-empty-declared-prefix",
                "std-attribute-repeated-by-namespace",
                "std-xmlns-prefix-declared",
                "std-xml-prefix-rebound",
                "std-pi-target-colon")) {
            assertCReads(name, "Frame");
        }
    }

    /**
     * The namespace rules of the cases that follow are the reader's, so each document is passed to
     * it as written; C reads a Frame from each but two, refusing the Frame whose prefix outside ASCII
     * it takes for the default namespace's, and the Frame holding a PI as an item no loader reads.
     */
    @Test
    void reservedNamesAndFurtherNamespaceDeclarationsArePassedToTheReader() throws IOException {
        String xml = "http://www.w3.org/XML/1998/namespace";
        String xmlns = "http://www.w3.org/2000/xmlns/";
        String naxes = "START _attribute name=Naxes value=1 /";
        String[][] cases = {
            {"std-unbound-attribute-prefix", "START Frame", "START _attribute name=Naxes value=1 p:x=1 /", "END Frame"},
            {
                "std-xml-prefix-undeclared",
                "START xml:Frame",
                "START xml:_attribute name=Naxes value=1 /",
                "END xml:Frame"
            },
            {
                "std-xmlns-element-prefix",
                "START xmlns:Frame",
                "START xmlns:_attribute name=Naxes value=1 /",
                "END xmlns:Frame"
            },
            {"std-xml-namespace-bound", "START Frame xmlns:p=" + xml, naxes, "END Frame"},
            {"std-xmlns-namespace-bound", "START Frame xmlns:p=" + xmlns, naxes, "END Frame"},
            {
                "std-xml-namespace-default",
                "START w xmlns=" + xml,
                "START Frame xmlns=http://www.starlink.ac.uk/ast/xml/",
                naxes,
                "END Frame",
                "END w"
            },
            {
                "std-xmlns-namespace-default",
                "START w xmlns=" + xmlns,
                "START Frame xmlns=http://www.starlink.ac.uk/ast/xml/",
                naxes,
                "END Frame",
                "END w"
            },
            {"std-xml-prefix-empty-uri", "START Frame xmlns:xml=", naxes, "END Frame"},
            {"std-default-namespace-white-space", "START Frame xmlns= ", naxes, "END Frame"},
            {"std-non-ascii-prefix-declared", "START Frame xmlns:é=urn:x", naxes, "END Frame"},
            {"std-pi-target-colon-in-wrapper", "START w", "PI a:b []", "START Frame", naxes, "END Frame", "END w"},
            {"std-pi-target-colon-within", "START Frame", naxes, "PI a:b []", "END Frame"}
        };
        for (String[] c : cases) {
            assertEquals(Arrays.asList(c).subList(1, c.length), describe(tokens(c[0], FRAME)), c[0]);
            if ("std-non-ascii-prefix-declared".equals(c[0]) || "std-pi-target-colon-within".equals(c[0])) {
                assertCRefuses(c[0], "AST__BADIN");
            } else {
                assertCReads(c[0], "Frame");
            }
        }
    }

    @Test
    void aCdataSectionOutsideEveryElementIsPassedToTheReader() throws IOException {
        assertEquals(
                Arrays.asList("CDATA [x]", "START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(tokens("std-cdata-outside-skip1", FRAME)));
        assertCReads("std-cdata-outside-skip1", "Frame");
    }

    @Test
    void everyStdCaseHasATest() {
        Set<String> inFile = new TreeSet<>();
        for (String name : CASES.keySet()) {
            if (name.startsWith("std-")) {
                inFile.add(name);
            }
        }
        assertEquals(inFile, new TreeSet<>(STD_CASES));
        assertEquals(STD_CASES.size(), new TreeSet<>(STD_CASES).size());
    }
}
