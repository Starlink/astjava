package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.XmlTokenizerTest.CASES;
import static uk.ac.starlink.ast.XmlTokenizerTest.FRAME;
import static uk.ac.starlink.ast.XmlTokenizerTest.FRAME_OPEN;
import static uk.ac.starlink.ast.XmlTokenizerTest.PROBE;
import static uk.ac.starlink.ast.XmlTokenizerTest.assertRefusal;
import static uk.ac.starlink.ast.XmlTokenizerTest.placedTokens;
import static uk.ac.starlink.ast.XmlTokenizerTest.tokens;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * The refusals XmlChan's tokenizer shares with C: each {@code c-} case of {@code
 * probes/xmlchan_read_cases.txt} reaches one refusal site of C's reading, and the tokenizer,
 * reading the case with the enclosing tag C's message quotes, gives C's status and message, as
 * {@code probes/xmlchan_read_probe.c} records them; or the refusal is the element reader's, and the
 * tokenizer reads the case through.
 */
class XmlTokenizerErrorsTest {

    /**
     * The {@code c-} cases the element reader refuses: C's checks on where an item is, on Skip, on
     * which elements are wanted and on character data outside every element, and the names that are
     * XML names but not the qualified names Namespaces in XML requires.
     */
    static final Set<String> READER = new HashSet<>(Arrays.asList(
            "c-eof-in-element",
            "c-eof-in-element-quoted-values",
            "c-eof-in-element-declarations-reordered",
            "c-text-in-open-element",
            "c-pi-in-open-element",
            "c-comment-in-open-element",
            "c-cdata-in-open-element",
            "c-element-in-open-element",
            "c-cdata-outside",
            "c-element-outside",
            "c-xml-declaration-in-body",
            "c-end-tag-mismatched",
            "c-end-tag-unmatched",
            "c-root-repeated",
            "c-text-outside",
            "c-text-outside-space-reference",
            "c-element-name-empty",
            "c-attribute-name-empty",
            "c-element-name-colons",
            "c-attribute-name-colons",
            "c-namespace-prefix",
            "c-end-tag-prefix-empty",
            "c-end-tag-name-empty",
            "c-end-tag-name-colons"));

    /**
     * The {@code c-} cases of a document type declaration inside or after the root element, or after
     * another, which the tokenizer refuses as C does once the reader has told it where the
     * declaration is, whatever else is wrong in it.
     */
    static final Set<String> PLACED = new HashSet<>(Arrays.asList(
            "c-doctype-in-body",
            "c-doctype-repeated",
            "c-doctype-subset-in-body",
            "c-doctype-subset-repeated",
            "c-doctype-name-in-body",
            "c-doctype-name-repeated",
            "c-doctype-external-id-in-body",
            "c-doctype-external-id-repeated",
            "c-doctype-literal-gt-in-body",
            "c-doctype-literal-gt-repeated"));

    /**
     * The {@code c-} cases whose fault lies among the attributes of the Frame's first item, each read
     * with the Frame's tag as the reader passes it, the Frame having no items, which ends {@code />}:
     * C's message quotes it ending {@code >}, C having added the item to the Frame by then.
     */
    private static final Set<String> FIRST_ITEM_OF_FRAME =
            new HashSet<>(Arrays.asList("c-attribute-no-value-within", "c-eof-in-markup-within"));

    /** The tag C quotes as the element whose content it was reading, in the forms C's messages use. */
    private static final List<Pattern> ENCLOSING_TAG = Arrays.asList(
            Pattern.compile(" within element (<.*>)\\.$"), Pattern.compile(" content of element (<.*>)\\.$"));

    /** C's failure on a probe case: its messages in order and its status name. */
    private static final class CFailure {
        final List<String> messages = new ArrayList<>();
        String status;

        static CFailure of(String name) {
            CFailure f = new CFailure();
            for (String line : ProbeOutput.errorCase(PROBE, name).split("\n", -1)) {
                if (line.startsWith("!  ")) {
                    f.messages.add(line.substring(3));
                } else if (line.startsWith("status ")) {
                    f.status = line.substring(7);
                }
            }
            return f;
        }
    }

    /** The tag C's message {@code message} quotes as the enclosing element, or null. */
    private static String enclosing(String message) {
        for (Pattern p : ENCLOSING_TAG) {
            Matcher m = p.matcher(message);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }

    /**
     * Each {@code c-} case that is neither the reader's nor placed has C's status and first message,
     * read with the enclosing tag C's message quotes, or, for {@link #FIRST_ITEM_OF_FRAME}, with the
     * tag the reader passes, which the tokenizer quotes as C does.
     */
    @Test
    void eachCRefusalHasCsStatusAndText() {
        int checked = 0;
        for (String name : CASES.keySet()) {
            if (!name.startsWith("c-") || READER.contains(name) || PLACED.contains(name)) {
                continue;
            }
            CFailure want = CFailure.of(name);
            assertFalse(want.messages.isEmpty(), name);
            String tag = enclosing(want.messages.get(0));
            if (FIRST_ITEM_OF_FRAME.contains(name)) {
                assertEquals(FRAME_OPEN, tag, name);
                tag = FRAME;
            }
            String enclosingTag = tag == null ? FRAME : tag;
            AstException e = assertThrows(AstException.class, () -> tokens(name, enclosingTag), name);
            assertEquals(want.status, e.getStatusName(), name);
            assertEquals(want.messages.get(0), HardeningOracleTest.messages(e).get(0), name);
            checked++;
        }
        assertEquals(44, checked);
    }

    /**
     * Each case of {@link #PLACED}, and each refusal C makes inside a document type declaration in
     * an element, has C's status and text once the tokenizer is told where the declaration is.
     */
    @Test
    void eachMisplacedDoctypeHasCsStatusAndText() {
        List<String> names = new ArrayList<>(PLACED);
        names.add("c-doctype-keyword-within");
        names.add("c-doctype-long-within");
        for (String name : names) {
            CFailure want = CFailure.of(name);
            assertFalse(want.messages.isEmpty(), name);
            String tag = enclosing(want.messages.get(0));
            AstException e = assertThrows(
                    AstException.class, () -> placedTokens(CASES.get(name).lines, tag == null ? FRAME : tag), name);
            assertEquals(want.status, e.getStatusName(), name);
            assertEquals(want.messages, HardeningOracleTest.messages(e), name);
        }
    }

    @Test
    void theReadersRefusalsAreReadThrough() {
        for (String name : READER) {
            assertTrue(CASES.containsKey(name), name);
            assertFalse(CFailure.of(name).messages.isEmpty(), name);
            assertDoesNotThrow(() -> tokens(name, FRAME), name);
        }
    }

    @Test
    void everyCaseHasProbeOutput() {
        assertEquals(new HashSet<>(CASES.keySet()), PROBE.keySet());
    }

    @Test
    void anIllegalEndTagNameIsAlsoReportedAsNotClosingTheElement() {
        AstException e =
                assertThrows(AstException.class, () -> tokens(Collections.singletonList("<Frame></1Frame>"), FRAME));
        assertEquals("AST__XMLWF", e.getStatusName());
        assertEquals(
                Arrays.asList(
                        "astRead(XmlChan): The illegal XML element name \"1Frame\" was encountered.",
                        "astRead(XmlChan): Start tag \"" + FRAME + "\" closed by end tag \"</1Frame>\"."),
                HardeningOracleTest.messages(e));
        // C's second message quotes a tag it can no longer format.
        assertEquals(
                "astRead(XmlChan): Start tag \"(null)\" closed by end tag \"</1Frame>\".",
                CFailure.of("c-end-tag-name-first").messages.get(1));
        e = assertThrows(AstException.class, () -> tokens(Collections.singletonList("</1Frame>"), FRAME));
        assertEquals(CFailure.of("c-end-tag-name-outside").messages, HardeningOracleTest.messages(e));
    }

    @Test
    void aFaultAmongTheAttributesQuotesTheEnclosingTagAsHoldingAnItem() {
        // C quotes the enclosing tag as it formats an element with no items, ending "/>", while
        // it reads a start tag's name, and ending ">" once it has added the new element to the
        // enclosing one, after the name.
        assertCsFirstMessage("c-attribute-no-value-short-within", FRAME);
        assertCsFirstMessage("c-eof-after-name-within", FRAME);
        assertCsFirstMessage("c-eof-in-name-within", FRAME);
        assertTrue(
                CFailure.of("c-attribute-no-value-short-within").messages.get(0).endsWith(FRAME_OPEN + "."));
        assertTrue(CFailure.of("c-eof-after-name-within").messages.get(0).endsWith(FRAME_OPEN + "."));
        assertTrue(CFailure.of("c-eof-in-name-within").messages.get(0).endsWith(FRAME + "."));
    }

    @Test
    void aValueWithNoAttributeNameIsReportedWithAnEmptyName() {
        // C passes a null name to its message here.
        assertRefusal(
                "AST__XMLWF",
                "astRead(XmlChan): Illegal value for attribute \"\" in XML tag \"<Frame =>...\".",
                assertThrows(AstException.class, () -> tokens(Collections.singletonList("<Frame =>"), FRAME)));
    }

    @Test
    void aCommentCCrashesOnHasJavasRefusal() {
        // C writes through a null pointer at the "-->" ending "<!-->".
        assertRefusal(
                "AST__XMLCM",
                "astRead(XmlChan): Illegal XML comment \"<!-->--x...\" encountered.",
                assertThrows(AstException.class, () -> tokens(Collections.singletonList(" <!-->--x-->"), FRAME)));
    }

    @Test
    void cCountsBytesWhereItCutsAMarkupStart() {
        // Each "\u00e9" is two bytes of UTF-8. C keeps ten bytes of "<![" and what follows, the
        // last the first byte of the fourth "\u00e9", and fifteen of "<!D" and what follows, the
        // last the first byte of the sixth; each message adds the byte after them.
        assertCsFirstMessage("c-bang-bracket-bytes", null);
        assertCsFirstMessage("c-doctype-long-bytes", null);
        assertTrue(CFailure.of("c-bang-bracket-bytes").messages.get(0).contains("\"<![\u00e9\u00e9\u00e9\u00e9...\""));
        assertTrue(CFailure.of("c-doctype-long-bytes")
                .messages
                .get(0)
                .contains("\"<!DX\u00e9\u00e9\u00e9\u00e9\u00e9\u00e9...\""));
    }

    /**
     * Asserts that case {@code name}, read with {@code enclosing} as the tag of any element open,
     * fails with C's status and first message.
     */
    private static void assertCsFirstMessage(String name, String enclosing) {
        CFailure want = CFailure.of(name);
        AstException e = assertThrows(AstException.class, () -> tokens(name, enclosing), name);
        assertEquals(want.status, e.getStatusName(), name);
        assertEquals(want.messages.get(0), HardeningOracleTest.messages(e).get(0), name);
    }
}
