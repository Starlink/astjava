package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import uk.ac.starlink.ast.testsupport.ProbeOutput;
import uk.ac.starlink.ast.testsupport.XmlReadCases;

/**
 * XmlChan's tokenizer against XML 1.0 (fifth edition): the tokens the standard gives for each
 * {@code std-} case of {@code probes/xmlchan_read_cases.txt}, a place where C's reading departs
 * from the standard, each in a test of its own with what {@code probes/xmlchan_read_probe.c} shows
 * C doing instead; and the reading of each kind of item.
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
    // The std- cases
    // ------------------------------------------------------------------

    /**
     * A test of each {@code std-} case of the cases file, named by the case, which runs the case's
     * check from {@link #stdChecks} and fails if there is none or if the check reads either Java's
     * tokens or refusal of the case or C's outcome of it from the probe not at all; and a test that
     * each check is of a case in the file.
     */
    @TestFactory
    List<DynamicTest> eachStdCaseHasItsOwnTest() {
        Map<String, StdCheck> checks = stdChecks();
        Set<String> unknown = new TreeSet<>(checks.keySet());
        List<DynamicTest> tests = new ArrayList<>();
        for (String name : CASES.keySet()) {
            if (name.startsWith("std-")) {
                unknown.remove(name);
                StdCheck check = checks.get(name);
                tests.add(DynamicTest.dynamicTest(name, () -> runCheck(name, check)));
            }
        }
        tests.add(DynamicTest.dynamicTest(
                "every check is of a std- case", () -> assertEquals(Collections.emptySet(), unknown)));
        return tests;
    }

    /** Runs {@code check}, the check of case {@code name}, which must read Java's side of the case and C's. */
    private static void runCheck(String name, StdCheck check) throws IOException {
        assertNotNull(check, "no check of " + name);
        StdCase c = new StdCase(name);
        check.run(c);
        assertTrue(c.javaRead, name + ": the check reads the case through no tokenizer");
        assertTrue(c.cRead, name + ": the check reads none of C's outcome");
    }

    /** A check of one {@code std-} case, which reads the case through {@code c}. */
    @FunctionalInterface
    private interface StdCheck {
        void run(StdCase c) throws IOException;
    }

    /** One {@code std-} case as its check reads it, noting whether it has read Java's side and C's. */
    private static final class StdCase {
        private final String name;
        private boolean javaRead;
        private boolean cRead;

        StdCase(String name) {
            this.name = name;
        }

        /** The case's source lines. */
        List<String> lines() {
            javaRead = true;
            return CASES.get(name).lines;
        }

        /** The case's tokens, read with {@code enclosing} as the tag of any element open. */
        List<XmlToken> tokens(String enclosing) throws IOException {
            javaRead = true;
            return XmlTokenizerTest.tokens(name, enclosing);
        }

        /** The refusal of the case read with {@code enclosing} as the tag of any element open. */
        AstException refusal(String enclosing) {
            javaRead = true;
            return XmlTokenizerTest.refusal(name, enclosing);
        }

        /** C's output for the case. */
        String probe() {
            cRead = true;
            return PROBE.get(name);
        }

        /** Asserts that C reads an Object of class {@code cls} from the case, without error. */
        void assertCReads(String cls) {
            cRead = true;
            XmlTokenizerTest.assertCReads(name, cls);
        }

        /** Asserts that C fails on the case with status {@code status}. */
        void assertCRefuses(String status) {
            cRead = true;
            XmlTokenizerTest.assertCRefuses(name, status);
        }

        /** Asserts that C's output for the case holds {@code text}. */
        void assertCShows(String text) {
            cRead = true;
            XmlTokenizerTest.assertCShows(name, text);
        }
    }

    /** Adds {@code check} to {@code checks} as the check of case {@code name}, which must have none. */
    private static void add(Map<String, StdCheck> checks, String name, StdCheck check) {
        if (checks.put(name, check) != null) {
            throw new IllegalStateException("Two checks of " + name);
        }
    }

    /** The check of each {@code std-} case, by name. */
    private static Map<String, StdCheck> stdChecks() {
        Map<String, StdCheck> m = new HashMap<>();
        // Accepted, where C refuses.
        add(m, "std-gt-in-value", XmlTokenizerTest::aGreaterThanInAnAttributeValueIsAccepted);
        add(m, "std-space-around-equals", XmlTokenizerTest::whiteSpaceAroundEqualsIsAccepted);
        add(m, "std-end-tag-space", XmlTokenizerTest::anEndTagMayEndInWhiteSpace);
        add(m, "std-non-ascii-name", XmlTokenizerTest::aNonAsciiNameIsAccepted);
        add(m, "std-doctype-literal-gt", XmlTokenizerTest::aSystemLiteralMayHoldAGreaterThan);
        add(m, "std-comment-dash-arrow", XmlTokenizerTest::aCommentStartingWithADashIsAccepted);
        add(m, "std-comment-arrow", XmlTokenizerTest::aCommentStartingWithAGreaterThanIsAccepted);

        // Refused, where C accepts.
        add(m, "std-no-space-between-attributes", XmlTokenizerTest::attributesWithoutWhiteSpaceBetweenAreRefused);
        add(m, "std-slash-in-attribute-name", XmlTokenizerTest::aSlashInAnAttributeNameIsRefused);
        add(m, "std-text-before-quote", XmlTokenizerTest::textBetweenEqualsAndTheQuoteIsRefused);
        add(m, "std-lt-in-value", XmlTokenizerTest::aLessThanInAnAttributeValueIsRefused);
        add(m, "std-repeated-attribute", XmlTokenizerTest::aRepeatedAttributeIsRefused);
        add(m, "std-forbidden-character-in-value", XmlTokenizerTest::aForbiddenCharacterInAValueIsRefused);
        add(m, "std-forbidden-character-in-comment", XmlTokenizerTest::aForbiddenCharacterInACommentIsRefused);
        add(m, "std-reference-to-forbidden-character", XmlTokenizerTest::aReferenceToAForbiddenCharacterIsRefused);
        add(m, "std-unknown-entity", XmlTokenizerTest::anUnknownEntityIsRefused);
        add(m, "std-bare-ampersand", XmlTokenizerTest::aBareAmpersandIsRefused);
        add(m, "std-cdata-end-in-text", XmlTokenizerTest::aCdataEndInCharacterDataIsRefused);
        add(m, "std-pi-target-not-name", XmlTokenizerTest::aPiTargetThatIsNotANameIsRefused);
        add(m, "std-pi-target-empty", XmlTokenizerTest::anEmptyPiTargetIsRefused);
        add(m, "std-xml-declaration-without-version", XmlTokenizerTest::anXmlDeclarationWithoutAVersionIsRefused);
        add(m, "std-comment-ending-in-dash", XmlTokenizerTest::aCommentEndingInADashIsRefused);
        add(m, "std-comment-double-dash-skipped", XmlTokenizerTest::aDoubleDashInACommentIsRefusedWhereCSkipsIt);
        add(m, "std-pi-target-xml-skipped", XmlTokenizerTest::aPiTargetXmlIsRefusedWhereCSkipsIt);
        add(m, "std-slash-in-element-name", XmlTokenizerTest::aSlashInAnElementNameIsRefused);
        add(m, "std-space-before-empty-end", XmlTokenizerTest::whiteSpaceBetweenTheSlashAndGreaterThanIsRefused);
        add(m, "std-doctype-name", XmlTokenizerTest::aDoctypeNameThatIsNotANameIsRefused);
        // A document type declaration's external identifier that is not one.
        add(m, "std-doctype-external-id", aDoctypeExternalIdentifierThatIsNotOneIsRefused("<!DOCTYPE Frame j..."));
        add(
                m,
                "std-doctype-system-without-space",
                aDoctypeExternalIdentifierThatIsNotOneIsRefused("<!DOCTYPE Frame SYSTEM\"..."));
        add(
                m,
                "std-doctype-public-without-system",
                aDoctypeExternalIdentifierThatIsNotOneIsRefused("<!DOCTYPE Frame PUBLIC \"-//a//b\">..."));
        add(
                m,
                "std-doctype-pubid-char",
                aDoctypeExternalIdentifierThatIsNotOneIsRefused("<!DOCTYPE Frame PUBLIC \"a{..."));
        add(
                m,
                "std-doctype-system-lower-case",
                aDoctypeExternalIdentifierThatIsNotOneIsRefused("<!DOCTYPE Frame s..."));
        add(
                m,
                "std-doctype-public-without-space",
                aDoctypeExternalIdentifierThatIsNotOneIsRefused("<!DOCTYPE Frame PUBLIC\"..."));
        add(m, "std-cr-in-refused-markup", XmlTokenizerTest::aCarriageReturnInRefusedMarkupIsQuotedAsALineFeed);

        // Read with other values.
        add(m, "std-numeric-reference", XmlTokenizerTest::numericReferencesAreDecoded);
        add(m, "std-line-ends", XmlTokenizerTest::lineEndsAreNormalised);
        add(
                m,
                "std-attribute-value-white-space",
                XmlTokenizerTest::attributeValueWhiteSpaceIsNormalisedButReferencesKept);
        add(m, "std-reference-in-namespace", XmlTokenizerTest::referencesInANamespaceDeclarationAreDecoded);
        add(m, "std-doctype-without-subset", XmlTokenizerTest::aDoctypeWithoutInternalSubsetIsSkipped);
        add(m, "std-cr-line-end-in-value", XmlTokenizerTest::aCarriageReturnEndingALineOfAValueIsWhiteSpace);
        add(m, "std-cr-line-end-in-namespace", XmlTokenizerTest::aCarriageReturnEndingALineOfAUriIsWhiteSpace);

        // Passed to the reader, as written.
        add(m, "std-doctype-with-subset", XmlTokenizerTest::aDoctypeWithAnInternalSubsetIsPassedToTheReader);
        add(m, "std-doctype-qname-colons", aDoctypeNameIsPassedToTheReaderAsWritten("a:b:c"));
        add(m, "std-doctype-qname-leading-colon", aDoctypeNameIsPassedToTheReaderAsWritten(":a"));
        add(m, "std-doctype-qname-trailing-colon", aDoctypeNameIsPassedToTheReaderAsWritten("a:"));
        add(m, "std-cdata-outside-skip1", XmlTokenizerTest::aCdataSectionOutsideEveryElementIsPassedToTheReader);
        add(m, "std-text-at-end", XmlTokenizerTest::textAtTheEndIsPassedToTheReader);
        add(m, "std-bom", XmlTokenizerTest::aByteOrderMarkIsPassedToTheReader);
        // Names and namespace declarations, whose namespace rules are the reader's.
        String naxes = "START _attribute name=Naxes value=1 /";
        String naxesIn = "START Frame xmlns=http://www.starlink.ac.uk/ast/xml/";
        String xml = "http://www.w3.org/XML/1998/namespace";
        String xmlns = "http://www.w3.org/2000/xmlns/";
        add(
                m,
                "std-unbound-prefix",
                passedToTheReader(null, "START p:Frame", "START p:_attribute name=Naxes value=1 /", "END p:Frame"));
        add(
                m,
                "std-empty-prefixed-uri",
                passedToTheReader(null, "START p:w xmlns:p=", "START Frame", naxes, "END Frame", "END p:w"));
        add(
                m,
                "std-leading-colon",
                passedToTheReader(null, "START Frame", "START _attribute :name=Naxes value=1 /", "END Frame"));
        add(
                m,
                "std-empty-declared-prefix",
                passedToTheReader(null, "START Frame xmlns:=http://www.starlink.ac.uk/ast/xml/", naxes, "END Frame"));
        add(
                m,
                "std-attribute-repeated-by-namespace",
                passedToTheReader(
                        null,
                        "START Frame xmlns:a=urn:x xmlns:b=urn:x",
                        "START _attribute name=Naxes value=1 a:v=1 b:v=2 /",
                        "END Frame"));
        add(
                m,
                "std-xmlns-prefix-declared",
                passedToTheReader(null, "START Frame xmlns:xmlns=urn:x", naxes, "END Frame"));
        add(m, "std-xml-prefix-rebound", passedToTheReader(null, "START Frame xmlns:xml=urn:x", naxes, "END Frame"));
        add(
                m,
                "std-pi-target-colon",
                passedToTheReader(null, "TEXT [ ]", "PI a:b [y]", "START Frame", naxes, "END Frame"));
        add(
                m,
                "std-unbound-attribute-prefix",
                passedToTheReader(null, "START Frame", "START _attribute name=Naxes value=1 p:x=1 /", "END Frame"));
        add(
                m,
                "std-xml-prefix-undeclared",
                passedToTheReader(
                        null, "START xml:Frame", "START xml:_attribute name=Naxes value=1 /", "END xml:Frame"));
        add(
                m,
                "std-xmlns-element-prefix",
                passedToTheReader(
                        null, "START xmlns:Frame", "START xmlns:_attribute name=Naxes value=1 /", "END xmlns:Frame"));
        add(m, "std-xml-namespace-bound", passedToTheReader(null, "START Frame xmlns:p=" + xml, naxes, "END Frame"));
        add(
                m,
                "std-xmlns-namespace-bound",
                passedToTheReader(null, "START Frame xmlns:p=" + xmlns, naxes, "END Frame"));
        add(
                m,
                "std-xml-namespace-default",
                passedToTheReader(null, "START w xmlns=" + xml, naxesIn, naxes, "END Frame", "END w"));
        add(
                m,
                "std-xmlns-namespace-default",
                passedToTheReader(null, "START w xmlns=" + xmlns, naxesIn, naxes, "END Frame", "END w"));
        add(m, "std-xml-prefix-empty-uri", passedToTheReader(null, "START Frame xmlns:xml=", naxes, "END Frame"));
        add(m, "std-default-namespace-white-space", passedToTheReader(null, "START Frame xmlns= ", naxes, "END Frame"));
        // C takes the prefix outside ASCII for the default namespace's.
        add(
                m,
                "std-non-ascii-prefix-declared",
                passedToTheReader("AST__BADIN", "START Frame xmlns:é=urn:x", naxes, "END Frame"));
        add(
                m,
                "std-pi-target-colon-in-wrapper",
                passedToTheReader(null, "START w", "PI a:b []", "START Frame", naxes, "END Frame", "END w"));
        // C reads the PI as an item of the Frame that no loader reads.
        add(
                m,
                "std-pi-target-colon-within",
                passedToTheReader("AST__BADIN", "START Frame", naxes, "PI a:b []", "END Frame"));
        return m;
    }

    // ------------------------------------------------------------------
    // Accepted, where C refuses
    // ------------------------------------------------------------------

    private static void aGreaterThanInAnAttributeValueIsAccepted(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=a>b /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCRefuses("AST__XMLWF");
    }

    private static void whiteSpaceAroundEqualsIsAccepted(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCShows("The illegal XML attribute name \"name \" was encountered.");
        c.assertCRefuses("AST__XMLNM");
    }

    private static void anEndTagMayEndInWhiteSpace(StdCase c) throws IOException {
        List<XmlToken> tokens = c.tokens(FRAME);
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "END Frame"), describe(tokens));
        assertEquals("</Frame >", tokens.get(2).raw);
        c.assertCRefuses("AST__XMLWF");
    }

    private static void aNonAsciiNameIsAccepted(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame", "START _attribute name=Naxes value=1 /", "START Axé", "END Axé", "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCRefuses("AST__XMLNM");
    }

    private static void aSystemLiteralMayHoldAGreaterThan(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]",
                        "DOCTYPE Frame",
                        "START Frame",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCRefuses("AST__XMLCM");
    }

    private static void aCommentStartingWithADashIsAccepted(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]",
                        "COMMENT [->]",
                        "START Frame",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCRefuses("AST__XMLCM");
    }

    private static void aCommentStartingWithAGreaterThanIsAccepted(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]", "COMMENT [>]", "START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(c.tokens(FRAME)));
        assertEquals("crashed\n", c.probe());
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

    // ------------------------------------------------------------------
    // Refused, where C accepts
    // ------------------------------------------------------------------

    private static void attributesWithoutWhiteSpaceBetweenAreRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<_attribute name=\"Naxes\"v...\" encountered within element "
                        + FRAME_OPEN + ".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void aSlashInAnAttributeNameIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<_attribute na/...\" encountered within element " + FRAME_OPEN
                        + ".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void textBetweenEqualsAndTheQuoteIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"name\" in XML tag \"<_attribute name=j...\".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void aLessThanInAnAttributeValueIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a<...\".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
        c.assertCShows("Title = \"a<b\"");
    }

    private static void aRepeatedAttributeIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Repeated attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a\" value=\"b\"...\".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
        c.assertCShows("Title = \"b\"");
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

    private static void aForbiddenCharacterInAValueIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal character U+0001 encountered within element " + FRAME_OPEN + ".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
        c.assertCShows("Title = \"a\u0001b\"");
    }

    private static void aForbiddenCharacterInACommentIsRefused(StdCase c) {
        assertRefusal("AST__XMLWF", "astRead(XmlChan): Illegal character U+FFFF encountered.", c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void aReferenceToAForbiddenCharacterIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a&#1;...\".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
        c.assertCShows("Title = \"a&#1;b\"");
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

    private static void anUnknownEntityIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"&nbsp;...\".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
        c.assertCShows("Title = \"&nbsp;\"");
    }

    private static void aBareAmpersandIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"value\" in XML tag "
                        + "\"<_attribute name=\"Title\" value=\"a & ...\".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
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

    private static void aCdataEndInCharacterDataIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML character data \"]]>\" encountered within element " + WRAPPER + ".",
                c.refusal(WRAPPER));
        c.assertCReads("Frame");
    }

    private static void aPiTargetThatIsNotANameIsRefused(StdCase c) {
        assertRefusal("AST__XMLPT", "astRead(XmlChan): Illegal XML PI target \"1x\" encountered.", c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void anEmptyPiTargetIsRefused(StdCase c) {
        assertRefusal("AST__XMLPT", "astRead(XmlChan): Illegal XML PI target \"\" encountered.", c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void anXmlDeclarationWithoutAVersionIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML declaration \"<?xml encoding=\"UTF-8\"?>\" encountered.",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void aCommentEndingInADashIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLCM", "astRead(XmlChan): Illegal XML comment \"<!--a---...\" encountered.", c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void aDoubleDashInACommentIsRefusedWhereCSkipsIt(StdCase c) {
        assertRefusal(
                "AST__XMLCM",
                "InitXmlCom(xml): Illegal XML comment supplied \"a--b\" - comments may not contain the string \"--\".",
                c.refusal(WRAPPER));
        c.assertCReads("Frame");
    }

    private static void aPiTargetXmlIsRefusedWhereCSkipsIt(StdCase c) {
        assertRefusal("AST__XMLPT", "InitXmlPI(xml): Illegal XML PI target \"XML\" supplied.", c.refusal(WRAPPER));
        c.assertCReads("Frame");
    }

    private static void aSlashInAnElementNameIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<Ax/i...\" encountered within element " + FRAME + ".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void whiteSpaceBetweenTheSlashAndGreaterThanIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal XML tag \"<_attribute name=\"Naxes\" value=\"1\"/ ...\" encountered "
                        + "within element " + FRAME_OPEN + ".",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    private static void aDoctypeNameThatIsNotANameIsRefused(StdCase c) {
        assertRefusal(
                "AST__XMLNM",
                "astRead(XmlChan): The illegal XML DOCTYPE name \"1Frame\" was encountered.",
                c.refusal(FRAME));
        c.assertCReads("Frame");
    }

    /**
     * A document type declaration whose text after the name is neither an external identifier, as
     * XML 1.0 §2.8 [75] ExternalID has one, nor the end or the internal subset, is refused, quoted
     * through {@code read}, where C reads past it.
     */
    private static StdCheck aDoctypeExternalIdentifierThatIsNotOneIsRefused(String read) {
        return c -> {
            assertRefusal(
                    "AST__XMLWF", "astRead(XmlChan): Illegal XML tag \"" + read + "\" encountered.", c.refusal(FRAME));
            c.assertCReads("Frame");
        };
    }

    private static void aCarriageReturnInRefusedMarkupIsQuotedAsALineFeed(StdCase c) {
        assertRefusal(
                "AST__XMLWF", "astRead(XmlChan): Illegal XML tag \"<Frame\nnaxes>...\" encountered.", c.refusal(FRAME));
        c.assertCShows("astRead(XmlChan): Illegal XML tag \"<Frame\rnaxes>...\" encountered.");
        c.assertCRefuses("AST__XMLWF");
    }

    // ------------------------------------------------------------------
    // Read with other values
    // ------------------------------------------------------------------

    private static void numericReferencesAreDecoded(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=AB /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCShows("Title = \"&#65;&#x42;\"");
    }

    @Test
    void numericReferencesInCharacterDataAreDecoded() throws IOException {
        assertEquals(Arrays.asList("TEXT [𐀀é]"), read("&#x10000;&#233;"));
    }

    /**
     * The tokenizer normalises the line ends in the lines it is given, as C's {@code CleanText}
     * normalises character data. An XmlChan's line source first takes off the carriage return that
     * ends the first line of {@code std-line-ends}, as part of the line end, so that an XmlChan reads
     * {@code cd} where C reads {@code c}, a line feed and {@code d} ({@link
     * XmlChanReadErrorsTest#aCarriageReturnEndingALineIsPartOfTheLineEnd}).
     */
    private static void lineEndsAreNormalised(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "TEXT [a\nb\nc\nd]", "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCShows("within a Frame: a\nb\nc\nd\n");
    }

    private static void attributeValueWhiteSpaceIsNormalisedButReferencesKept(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=a b\tc /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCShows("Title = \"a\tb&#9;c\"");
    }

    @Test
    void lineEndsInAnAttributeValueAreSpaces() throws IOException {
        assertEquals(Arrays.asList("START a v=x y z /"), read("<a v='x\r\ny\nz'/>"));
    }

    private static void referencesInANamespaceDeclarationAreDecoded(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame xmlns=http://www.starlink.ac.uk/ast/xml/",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCShows("Cannot interpret the input data");
        c.assertCRefuses("AST__BADIN");
    }

    private static void aDoctypeWithoutInternalSubsetIsSkipped(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "TEXT [ ]",
                        "DOCTYPE Frame",
                        "START Frame",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        // C reads past it too.
        c.assertCReads("Frame");
    }

    /**
     * A carriage return that ends a line inside an attribute value is a line end, which the value's
     * normalisation makes a space; an XmlChan's line source first takes it off, as part of the line
     * end ({@link XmlChanReadErrorsTest#aCarriageReturnEndingALineInsideAValueIsPartOfTheLineEnd}).
     * C reads it as a line feed in the value.
     */
    private static void aCarriageReturnEndingALineOfAValueIsWhiteSpace(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame",
                        "START _attribute name=Title value=ab cd /",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCReads("Frame");
        c.assertCShows("Title = \"ab\ncd\"");
    }

    /**
     * The same in a namespace declaration, which is an attribute to the tokenizer. C keeps the
     * carriage return in the URI, and so refuses the Frame as in a namespace other than AST's.
     */
    private static void aCarriageReturnEndingALineOfAUriIsWhiteSpace(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList(
                        "START Frame xmlns=http://www.starlink.ac.uk/ast/ xml/",
                        "START _attribute name=Naxes value=1 /",
                        "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCShows("Cannot interpret the input data: \"<Frame xmlns=\"http://www.starlink.ac.uk/ast/\rxml/\">\"");
        c.assertCRefuses("AST__BADIN");
    }

    // ------------------------------------------------------------------
    // Passed to the reader
    // ------------------------------------------------------------------

    /**
     * A document type declaration with an internal subset where one may be is passed to the reader,
     * which refuses it, where C reads it; the declaration ends where C ends it. The tokenizer reads no
     * further than the declaration here: the reader refuses it before the Title's reference to an
     * entity it declares.
     */
    private static void aDoctypeWithAnInternalSubsetIsPassedToTheReader(StdCase c) throws IOException {
        XmlInput in = new XmlInput();
        XmlInput.LineSource src = source(c.lines());
        List<XmlToken> tokens = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            tokens.add(XmlTokenizer.next(in, src, null, XmlTokenizer.DoctypePlace.ALLOWED));
        }
        assertEquals(Arrays.asList("TEXT [ ]", "DOCTYPE Frame [<!ENTITY t \"T\">]]"), describe(tokens));
        assertEquals("<!DOCTYPE Frame [<!ENTITY t \"T\">]>", tokens.get(1).raw);
        c.assertCReads("Frame");
        c.assertCShows("Title = \"&t;\"");
    }

    /**
     * A document type declaration's internal subset ends at the first {@code ]} outside quotes, and
     * its name only at white space or {@code >}, as C ends them.
     */
    @Test
    void aDoctypeWithAnInternalSubsetEndsWhereCEndsIt() throws IOException {
        List<XmlToken> tokens = tokens(Arrays.asList(" <!DOCTYPE Frame [<!ENTITY t \"T\">]  >", "<Frame/>"), FRAME);
        assertEquals(
                Arrays.asList("TEXT [ ]", "DOCTYPE Frame [<!ENTITY t \"T\">]  ]", "START Frame /"), describe(tokens));
        assertEquals("<!DOCTYPE Frame [<!ENTITY t \"T\">]  >", tokens.get(1).raw);
        assertEquals(Arrays.asList("DOCTYPE a [\"]\" ]]", "START Frame /"), read("<!DOCTYPE a [\"]\" ]><Frame/>"));
        assertEquals(
                Arrays.asList("DOCTYPE a [<!ENTITY t \"T\"]", "TEXT []>]", "START Frame /"),
                read("<!DOCTYPE a[<!ENTITY t \"T\">]><Frame/>"));
    }

    /** A document type declaration's name, an XML name, is passed to the reader, which checks it is a qualified name. */
    private static StdCheck aDoctypeNameIsPassedToTheReaderAsWritten(String name) {
        return passedToTheReader(
                null,
                "TEXT [ ]",
                "DOCTYPE " + name,
                "START Frame",
                "START _attribute name=Naxes value=1 /",
                "END Frame");
    }

    /**
     * A document whose names or namespace declarations break a rule that is the reader's, passed to
     * it as {@code want} describes, from which C reads a Frame or, if {@code cStatus} is not null,
     * fails with that status.
     */
    private static StdCheck passedToTheReader(String cStatus, String... want) {
        return c -> {
            assertEquals(Arrays.asList(want), describe(c.tokens(FRAME)));
            if (cStatus == null) {
                c.assertCReads("Frame");
            } else {
                c.assertCRefuses(cStatus);
            }
        };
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

    private static void aCdataSectionOutsideEveryElementIsPassedToTheReader(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList("CDATA [x]", "START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCReads("Frame");
    }

    /** Text after the document's element is passed to the reader, which refuses it as C does after reading the Frame. */
    private static void textAtTheEndIsPassedToTheReader(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList("START Frame", "START _attribute name=Naxes value=1 /", "END Frame", "TEXT [junk]"),
                describe(c.tokens(FRAME)));
        c.assertCReads("Frame");
    }

    /**
     * A byte order mark is character data to the tokenizer, passed to the reader, which refuses it
     * outside every element as C does; an XmlChan's line source passes over one that starts the
     * source ({@link XmlChanReadErrorsTest}).
     */
    private static void aByteOrderMarkIsPassedToTheReader(StdCase c) throws IOException {
        assertEquals(
                Arrays.asList("TEXT [﻿]", "START Frame", "START _attribute name=Naxes value=1 /", "END Frame"),
                describe(c.tokens(FRAME)));
        c.assertCRefuses("AST__XMLCM");
    }
}
