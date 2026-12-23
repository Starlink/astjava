package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.XmlTokenizerTest.CASES;
import static uk.ac.starlink.ast.XmlTokenizerTest.FRAME;
import static uk.ac.starlink.ast.XmlTokenizerTest.PROBE;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;
import uk.ac.starlink.ast.testsupport.XmlReadCases;

/**
 * Every document of {@code probes/xmlchan_read_cases.txt} read through an XmlChan, as {@code
 * probes/xmlchan_read_probe.c} reads it through C's: each read with the case's Skip, until one
 * gives no Object or fails.
 *
 * <p>A {@code c-} case reads as C reads it: the same Objects, each with C's dump, and the same
 * failure, its status and every message in order. One substitution is allowed: for an end tag
 * whose name is not a qualified name, C quotes the element it closes as "(null)", having failed to
 * format its tag (a C bug), where Java quotes the tag. An {@code obj-} case, a well-formed
 * document from which an Object is made, reads as C reads it with no substitution.
 *
 * <p>A {@code std-} case is one where C departs from XML 1.0 or Namespaces in XML. Where the
 * element reader refuses the document, an XmlChan refuses it as the reader does, which the case's
 * test in {@link XmlTokenizerTest} or {@link XmlReaderTest} holds to the standard. Where the
 * reader reads it through, an XmlChan reads what the standard says the document holds, and treats
 * it as C treats well-formed XML.
 */
class XmlChanReadErrorsTest {

    /** The most reads of a case, as the probe makes them ({@code MAXREADS}). */
    private static final int MAXREADS = 8;

    /** The {@code c-} cases in which C quotes the start tag an end tag closes as "(null)". */
    private static final List<String> NULL_TAG = Arrays.asList(
            "c-end-tag-name-first",
            "c-end-tag-name-later",
            "c-end-tag-name-prefix",
            "c-end-tag-prefix-empty",
            "c-end-tag-name-empty",
            "c-end-tag-name-colons");

    /**
     * The {@code obj-} case in which an XmlChan reports a value element without a value where C
     * reports the {@code _isa} element without a class that follows it, a value element without a
     * value being an error wherever it is, as in the Rust port.
     */
    private static final String NO_VALUE_FIRST = "obj-isa-without-class-before-value-in-nested";

    /** The test an XmlChan makes of an element: in no namespace or AST's, of a class C has a loader for. */
    private static final XmlReader.Usable USABLE =
            e -> (e.namespace == null || XmlChan.AST__XMLNS.equals(e.namespace)) && NativeStream.hasLoader(e.name);

    /** What a read of a case gave: the Objects read, as the probe writes them, then the failure. */
    private static final class Outcome {
        /** "read <Class>" and the Object's dump for each Object read, then "read none" if a read gave none. */
        final List<String> readText = new ArrayList<>();

        /** The reads, as the probe writes them. */
        String reads() {
            return String.join("", readText);
        }

        /** The lines of the messages of the failure, in order. */
        final List<String> messages = new ArrayList<>();

        /** The status name of the failure, or null if there was none. */
        String status;
    }

    /**
     * C's outcome of probe case {@code name}. Each message starts {@code "!  "}, or is a lone
     * {@code "!"} if it is white space, which the probe's output does not keep at the end of a
     * line; the lines of a message holding newlines follow it without the {@code "!"}, and each is
     * kept as a line of its own, as {@link HardeningOracleTest#messages} splits Java's. A status the
     * probe does not name is given as its number.
     */
    private static Outcome cOutcome(String name) {
        Outcome out = new Outcome();
        for (String line : ProbeOutput.errorCase(PROBE, name).split("\n", -1)) {
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("!  ") || "!".equals(line)) {
                out.messages.add(line.length() > 3 ? line.substring(3) : "");
            } else if (line.startsWith("status ")) {
                String status = line.substring(7);
                out.status = status.matches("[0-9]+") ? AstException.statusName(Integer.parseInt(status)) : status;
            } else if (!out.messages.isEmpty()) {
                out.messages.add(line);
            } else {
                out.readText.add(line + "\n");
            }
        }
        return out;
    }

    /** "read <Class>" and the dump of {@code obj}, as the probe writes them. */
    private static String readLines(AstObject obj) {
        return "read " + obj.astClass() + "\n" + ProbeOutput.trimLines(ChannelText.dump(obj));
    }

    /** Whether read {@code i} of case {@code c} is made with Skip set. */
    private static boolean skip(XmlReadCases.Case c, int i) {
        return c.skips.get(Math.min(i, c.skips.size() - 1)) != 0;
    }

    /**
     * Checks that what an XmlChan reads from probe case {@code name} is what C reads: the same
     * Objects, each with C's dump, then the same status and messages, or none.
     */
    static void assertReadsAsC(String name) throws IOException {
        assertTrue(CASES.containsKey(name), name);
        assertSameOutcome(name, cOutcome(name), javaOutcome(CASES.get(name)));
    }

    private static void assertSameOutcome(String name, Outcome want, Outcome got) {
        assertEquals(want.reads(), got.reads(), name);
        assertEquals(want.status, got.status, name);
        assertEquals(want.messages, got.messages, name);
    }

    /** What an XmlChan reads from case {@code c}, its source giving the case's lines as they are. */
    private static Outcome javaOutcome(XmlReadCases.Case c) throws IOException {
        XmlChan chan = XmlChanReadTest.readingLines(c.lines);
        if (c.format != null) {
            chan.setXmlFormat(c.format);
        }
        Outcome out = new Outcome();
        for (int i = 0; i < MAXREADS; i++) {
            chan.setSkip(skip(c, i));
            AstObject obj;
            try {
                obj = chan.read();
            } catch (AstException e) {
                // The probe's output keeps no white space at the end of a line.
                for (String m : HardeningOracleTest.messages(e)) {
                    out.messages.add(ProbeOutput.trimLines(m));
                }
                out.status = e.getStatusName();
                break;
            }
            if (obj == null) {
                out.readText.add("read none\n");
                break;
            }
            out.readText.add(readLines(obj));
        }
        return out;
    }

    /**
     * The elements the element reader reads from case {@code c} with an XmlChan's test, its lines as
     * an XmlChan's line source gives them ({@link XmlChan#xmlLine}), before the failure that ends its
     * reads, or null if it reads to the end.
     */
    private static AstException readerFailure(XmlReadCases.Case c, List<String> names) throws IOException {
        XmlReadContext ctx = new XmlReadContext();
        List<String> lines = new ArrayList<>();
        for (String line : c.lines) {
            lines.add(XmlChan.xmlLine(line, lines.isEmpty()));
        }
        XmlInput.LineSource src = XmlTokenizerTest.source(lines);
        for (int i = 0; i < MAXREADS; i++) {
            try {
                XmlElement e = XmlReader.readUsableElement(ctx, src, skip(c, i), USABLE);
                if (e == null) {
                    return null;
                }
                names.add(e.name);
            } catch (AstException e) {
                return e;
            }
        }
        return null;
    }

    /** The reads of a single Object, as the probe writes them. */
    private static String readsOf(AstObject obj) {
        return readLines(obj) + "read none\n";
    }

    /** A Frame of one axis with Title {@code title}, or none set if it is null. */
    private static Frame frame(String title) {
        Frame f = new Frame(1);
        if (title != null) {
            f.setTitle(title);
        }
        return f;
    }

    /**
     * The {@code std-} cases the element reader reads through, each with what an XmlChan reads from
     * it: the Objects, as the probe writes them, or the failure, its status name then the lines of
     * its message. The case of each is in {@link XmlTokenizerTest} or {@link XmlReaderTest}, or for
     * an XmlChan's line source in {@link XmlChanReadTest}; null stands for C's own outcome, where C
     * reads the document as the standard does.
     */
    private static Map<String, String[]> readThrough() {
        String frame = readsOf(frame(null));
        Map<String, String[]> m = new LinkedHashMap<>();
        m.put("std-gt-in-value", new String[] {readsOf(frame("a>b"))});
        m.put("std-space-around-equals", new String[] {frame});
        m.put("std-end-tag-space", new String[] {frame});
        // The element is well formed, and no loader reads it.
        m.put("std-non-ascii-name", new String[] {
            "",
            "AST__BADIN",
            "astRead(XmlChan): The following tag was not recognised as valid input within a Frame: <Axé/>"
        });
        m.put("std-numeric-reference", new String[] {readsOf(frame("AB"))});
        // The carriage return that ends the first line is part of its line end, which joins the
        // lines with nothing between them, where C reads it as a line feed between "c" and "d".
        m.put("std-line-ends", new String[] {
            "",
            "AST__BADIN",
            "astRead(XmlChan): The following character data was not recognised as valid input within a Frame: a",
            "b",
            "cd"
        });
        m.put("std-attribute-value-white-space", new String[] {readsOf(frame("a b\tc"))});
        m.put("std-doctype-without-subset", null);
        m.put("std-comment-dash-arrow", new String[] {frame});
        m.put("std-comment-arrow", new String[] {frame});
        m.put("std-doctype-literal-gt", new String[] {frame});
        m.put("std-reference-in-namespace", new String[] {frame});
        // C takes the declaration for the default namespace's, and so finds the Frame foreign.
        m.put("std-non-ascii-prefix-declared", new String[] {frame});
        // An XmlChan's line source passes over the byte order mark, which C refuses.
        m.put("std-bom", new String[] {frame});
        // The carriage return that ends the first line is part of its line end, where C reads it
        // as a line feed in the Title and as a carriage return in the namespace URI.
        m.put("std-cr-line-end-in-value", new String[] {readsOf(frame("abcd"))});
        m.put("std-cr-line-end-in-namespace", new String[] {frame});
        return m;
    }

    @Test
    void everyProbeCaseReadsAsCOrAsTheStandardSays() throws IOException {
        Map<String, String[]> readThrough = readThrough();
        // The Frame of one axis these documents describe is the one C reads from a document with no
        // departure from the standard.
        assertEquals(
                readsOf(frame(null)), cOutcome("std-doctype-without-subset").reads());
        int c = 0;
        int obj = 0;
        int refused = 0;
        int read = 0;
        for (XmlReadCases.Case cs : CASES.values()) {
            String name = cs.name;
            Outcome got = javaOutcome(cs);
            if (name.startsWith("c-")) {
                Outcome want = cOutcome(name);
                assertNotNull(want.status, name);
                if (NULL_TAG.contains(name)) {
                    assertTrue(want.messages.get(1).contains("\"(null)\""), name);
                    want.messages.set(1, want.messages.get(1).replace("\"(null)\"", "\"" + FRAME + "\""));
                }
                for (String m : want.messages) {
                    assertFalse(m.contains("(null)"), name + ": " + m);
                }
                assertSameOutcome(name, want, got);
                c++;
            } else if (name.startsWith("obj-")) {
                if (!NO_VALUE_FIRST.equals(name)) {
                    assertSameOutcome(name, cOutcome(name), got);
                }
                obj++;
            } else if (!name.startsWith("std-")) {
                throw new IllegalStateException("A case that is not c-, obj- or std-: " + name);
            } else if (readThrough.containsKey(name)) {
                String[] want = readThrough.get(name);
                if (want == null) {
                    Outcome cWant = cOutcome(name);
                    assertEquals(cWant.reads(), got.reads(), name);
                    assertEquals(cWant.status, got.status, name);
                    assertEquals(cWant.messages, got.messages, name);
                } else {
                    assertEquals(want[0], got.reads(), name);
                    assertEquals(want.length > 1 ? want[1] : null, got.status, name);
                    assertEquals(
                            want.length > 1
                                    ? Arrays.asList(want).subList(2, want.length)
                                    : Collections.<String>emptyList(),
                            got.messages,
                            name);
                }
                assertNull(readerFailure(cs, new ArrayList<>()), name);
                read++;
            } else {
                List<String> names = new ArrayList<>();
                AstException e = readerFailure(cs, names);
                assertNotNull(e, name + ": the reader reads it through");
                assertEquals(names, classesRead(got.reads()), name);
                assertEquals(e.getStatusName(), got.status, name);
                assertEquals(HardeningOracleTest.messages(e), got.messages, name);
                refused++;
            }
        }
        assertEquals(78, c);
        assertEquals(21, obj);
        assertEquals(16, read);
        assertEquals(68, read + refused);
    }

    @Test
    void aValueWithoutAValueInANestedObjectIsReportedBeforeAnIsaWithoutAClass() throws IOException {
        Outcome want = cOutcome(NO_VALUE_FIRST);
        assertEquals("", want.reads());
        assertEquals("AST__BADIN", want.status);
        assertEquals(
                Arrays.asList("astRead(XmlChan): The tag <_isa/> does not include a \"class\" attribute."),
                want.messages);
        Outcome got = javaOutcome(CASES.get(NO_VALUE_FIRST));
        assertEquals("", got.reads());
        assertEquals("AST__BADIN", got.status);
        assertEquals(
                Arrays.asList("astRead(XmlChan): No value for attribute \"naxes\" within element"
                        + " \"<_attribute name=\"Naxes\"/>\"."),
                got.messages);
    }

    /**
     * A carriage return that ends a source line is part of the line end, which a read drops as it
     * joins the lines ({@code std-line-ends}); C reads it as a line feed, as {@code CleanText}
     * normalises the character data.
     */
    @Test
    void aCarriageReturnEndingALineIsPartOfTheLineEnd() throws IOException {
        String within = "astRead(XmlChan): The following character data was not recognised as valid input within"
                + " a Frame: a";
        Outcome want = cOutcome("std-line-ends");
        assertEquals("AST__BADIN", want.status);
        assertEquals(Arrays.asList(within, "b", "c", "d"), want.messages);
        Outcome got = javaOutcome(CASES.get("std-line-ends"));
        assertEquals("AST__BADIN", got.status);
        assertEquals(Arrays.asList(within, "b", "cd"), got.messages);
    }

    /**
     * A carriage return that ends a source line inside a value is part of the line end, as each
     * line of a SourceFile with CRLF line ends has one: a Title cut there reads {@code abcd} ({@code
     * std-cr-line-end-in-value}), and a namespace URI cut there is AST's ({@code
     * std-cr-line-end-in-namespace}). C reads it as the text's next character, which {@code
     * CleanText} makes a line feed in the Title, and which it keeps in the URI, refusing the Frame
     * as in a namespace other than AST's.
     */
    @Test
    void aCarriageReturnEndingALineInsideAValueIsPartOfTheLineEnd() throws IOException {
        Outcome cTitle = cOutcome("std-cr-line-end-in-value");
        assertNull(cTitle.status);
        assertEquals(readsOf(frame("ab\ncd")), cTitle.reads());
        Outcome title = javaOutcome(CASES.get("std-cr-line-end-in-value"));
        assertEquals(readsOf(frame("abcd")), title.reads());
        assertNull(title.status);

        Outcome cUri = cOutcome("std-cr-line-end-in-namespace");
        assertEquals("", cUri.reads());
        assertEquals("AST__BADIN", cUri.status);
        assertEquals(
                Arrays.asList("astRead(XmlChan): Cannot interpret the input data: \"<Frame"
                        + " xmlns=\"http://www.starlink.ac.uk/ast/\rxml/\">\"."),
                cUri.messages);
        Outcome uri = javaOutcome(CASES.get("std-cr-line-end-in-namespace"));
        assertEquals(readsOf(frame(null)), uri.reads());
        assertNull(uri.status);
    }

    /**
     * A byte order mark that starts the source is passed over, as XML 1.0 §4.3.3 has it ({@code
     * std-bom}), where C refuses it as character data outside every element.
     */
    @Test
    void aByteOrderMarkStartingTheSourceIsPassedOver() throws IOException {
        Outcome want = cOutcome("std-bom");
        assertEquals("", want.reads());
        assertEquals("AST__XMLCM", want.status);
        assertEquals(
                Arrays.asList("astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue"
                        + " or epilogue of an XML document: \"\uFEFF\"."),
                want.messages);
        Outcome got = javaOutcome(CASES.get("std-bom"));
        assertEquals(readsOf(frame(null)), got.reads());
        assertNull(got.status);
    }

    /**
     * Text the source ends in is refused by the read that reaches it ({@code std-text-at-end}),
     * where C reads nothing and gives no error.
     */
    @Test
    void textTheSourceEndsInIsRefused() throws IOException {
        Outcome want = cOutcome("std-text-at-end");
        assertEquals(readsOf(frame(null)), want.reads());
        assertNull(want.status);
        Outcome got = javaOutcome(CASES.get("std-text-at-end"));
        assertEquals(readLines(frame(null)), got.reads());
        assertEquals("AST__XMLCM", got.status);
        assertEquals(
                Arrays.asList("astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue"
                        + " or epilogue of an XML document: \"junk\"."),
                got.messages);
    }

    /** The classes of the Objects in reads written as the probe writes them. */
    private static List<String> classesRead(String reads) {
        List<String> out = new ArrayList<>();
        for (String line : reads.split("\n", -1)) {
            if (line.startsWith("read ") && !"read none".equals(line)) {
                out.add(line.substring(5));
            }
        }
        return out;
    }
}
