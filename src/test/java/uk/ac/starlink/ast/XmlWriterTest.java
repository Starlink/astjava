package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The cutting of a line of XML into pieces no longer than XmlLength, {@link XmlWriter#outputText}:
 * the tests of Rust {@code channel/xmlchan/write.rs}, and of the places where the port departs from
 * C, which cuts inside quoted values, names and characters, by cutting only where XML ignores a
 * line break.
 *
 * <p>The FrameSet's text is the start of what C writes for the FrameSet of {@code testxmlchan.c},
 * whose cuts at XmlLength 60 and 10 are those of the corpus's {@code frameset.len60.xml} and of the
 * probe case {@code frameset-len10} of {@code probes/xmlchan_write_probe.c}; {@code
 * XmlChanWriteTest} compares the cuts of each probe case with C's.
 */
class XmlWriterTest {

    /** The pieces {@link XmlWriter#outputText} passes for {@code text} at {@code mxlen}. */
    private static List<String> pieces(String text, int mxlen) throws IOException {
        List<String> out = new ArrayList<>();
        XmlWriter.outputText(text, mxlen, out::add);
        return out;
    }

    @Test
    void noLimitPassesTheTextWhole() throws IOException {
        assertEquals(Arrays.asList("<a b=\"c d\"/>"), pieces("<a b=\"c d\"/>", 0));
        assertEquals(Arrays.asList(""), pieces("", 0));
    }

    @Test
    void aCutFallsAfterAClosingQuoteOrBeforeASpace() throws IOException {
        String text =
                "<FrameSet xmlns=\"http://www.starlink.ac.uk/ast/xml/\">" + "<_attribute name=\"Nframe\" value=\"2\"/>";
        List<String> got = pieces(text, 60);
        assertEquals(
                Arrays.asList(
                        "<FrameSet xmlns=\"http://www.starlink.ac.uk/ast/xml/\"",
                        "><_attribute name=\"Nframe\" value=\"2\"/>"),
                got);
        assertEquals(text, String.join("", got));
        // C's first line of the FrameSet at XmlLength 60.
        assertTrue(Fixtures.read("xml/frameset.len60.xml").startsWith(got.get(0) + "\n"));
    }

    /**
     * At XmlLength 10 C cuts the name {@code FrameSet} after {@code <FrameS}, where the count runs
     * out with no space, quote or {@code >} on the piece; the cut falls at the first place after it
     * where XML ignores a line break, before the space, and the next piece holds the whole of the
     * namespace URI, which C cuts too.
     */
    @Test
    void aShortLimitTerminatesAndKeepsEveryByte() throws IOException {
        String text = "<FrameSet xmlns=\"http://www.starlink.ac.uk/ast/xml/\"><Frame label=\"Frm1\"/>";
        List<String> got = pieces(text, 10);
        assertEquals(text, String.join("", got));
        assertEquals(
                Arrays.asList(
                        "<FrameSet",
                        " xmlns=\"http://www.starlink.ac.uk/ast/xml/\"",
                        "><Frame",
                        " label=\"Frm1\"",
                        "/>"),
                got);
    }

    /**
     * A cut C would make inside a quoted value, before a space in it, falls at the last place on the
     * piece where XML ignores a line break, here before the attribute; the attribute, longer than
     * the limit, is then a piece of its own, and C's next cut, after its closing quote, is made.
     */
    @Test
    void aCutInsideAValueFallsBeforeIt() throws IOException {
        assertEquals(Arrays.asList("<a", " b=\"x y z w v\"", "/>"), pieces("<a b=\"x y z w v\"/>", 12));
    }

    /**
     * No cut falls inside a character, nor inside the value holding it: each attribute whose value
     * holds characters of several bytes is a piece of its own, longer than the limit.
     *
     * <p>Rust's {@code a_cut_inside_a_character_falls_after_it} (write.rs:455), with other text:
     * Rust cuts {@code ééééé} at XmlLength 5 into {@code é}, {@code éé} and {@code éé}, moving each
     * cut that falls inside a character to after it, where the writer here leaves that text whole,
     * as it has no place where XML ignores a line break. The characters are put in a quoted value
     * here, beside a value whose space is no place for a cut either.
     */
    @Test
    void aCutNeverFallsInsideACharacter() throws IOException {
        String text = "<a b=\"\u00e9\u00e9\u00e9\u00e9\u00e9\" c=\"\u00e9 \u00e9\"/>";
        assertEquals(
                Arrays.asList("<a", " b=\"\u00e9\u00e9\u00e9\u00e9\u00e9\"", " c=\"\u00e9 \u00e9\"", "/>"),
                pieces(text, 5));
        assertEquals(10, "\u00e9\u00e9\u00e9\u00e9\u00e9".getBytes(StandardCharsets.UTF_8).length);
    }

    /**
     * A line with no place where XML ignores a line break before its end is not cut, however long,
     * and no piece is empty, where C's rule at XmlLength 3 makes an empty piece and then cuts the
     * name after each character; at XmlLength 1 each place where XML ignores a line break is a cut.
     */
    @Test
    void aLineWithNoPlaceToCutIsWhole() throws IOException {
        assertEquals(Arrays.asList("<abcdefghij/>"), pieces("<abcdefghij/>", 3));
        assertEquals(Arrays.asList("<abcdefghij", " k=\"l\"", "/>"), pieces("<abcdefghij k=\"l\"/>", 1));
    }

    /**
     * A comment is not a quoted value, whatever quotes it holds: C's rule reads the apostrophe as
     * opening a quote, and so cuts between the {@code --} and {@code >} that end the comment and
     * inside the value {@code c d}; the cuts fall in the comment before white space, after the
     * comment and after a closing quote.
     */
    @Test
    void aQuoteInACommentOpensNoValue() throws IOException {
        assertEquals(
                Arrays.asList("<!--it's", " a", " comment-->", "<a b=\"c d\"", " e=\"f\"/>"),
                pieces("<!--it's a comment--><a b=\"c d\" e=\"f\"/>", 12));
    }
}
