package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * The escape sequences C's {@code astGetC} removes from a value: a translation of the tests of
 * Rust {@code src/attributes/mod.rs} for {@code strip_escapes}.
 */
class EscapesTest {

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    /** Rust {@code escapes_are_stripped_and_the_text_cut_as_c_cuts_it}. */
    @Test
    void escapesAreStrippedAndTheTextCutAsCCutsIt() {
        assertEquals("plain text", Escapes.strip("plain text"));
        assertEquals("xyz  w", Escapes.strip("x%^50+y%+z %% w%s70+"));
        String a30 = repeat('a', 30);
        assertEquals(a30 + repeat('b', 20), Escapes.strip(a30 + "%+" + repeat('b', 30)));
        // Without an escape sequence the value is whole, however long.
        assertEquals(repeat('a', 60), Escapes.strip(repeat('a', 60)));
    }

    /**
     * Rust {@code the_cut_does_not_split_a_character}: C cuts at 50 bytes; text that is not ASCII
     * is cut at the last whole character within them.
     */
    @Test
    void theCutDoesNotSplitACharacter() {
        assertEquals(repeat('a', 49), Escapes.strip(repeat('a', 49) + "é%+tail"));
        assertEquals("Déclinaison (°)", Escapes.strip("Déclinaison%+ (°)"));
    }

    /**
     * C reads the digits of an escape sequence with {@code sscanf}, which returns {@code EOF} when
     * only white space follows the escape character; C takes that as a match, so the escape
     * character and the character after it are an escape sequence (the Rust port does not).
     */
    @Test
    void anEscapeFollowedOnlyByWhiteSpaceIsAnEscapeAsInC() {
        assertEquals("ab", Escapes.strip("ab%^ "));
        assertEquals("ab\t", Escapes.strip("ab%^ \t"));
        // With text after the white space, sscanf fails to match and there is no escape.
        assertEquals("ab%^ x", Escapes.strip("ab%^ x"));
    }

    /**
     * A value made of escape sequences is stripped in time in proportion to its length, as C's
     * is: a value of 4 million characters, which a time in proportion to the square of the length
     * would take minutes to strip, is stripped within 10 s, as is one of escape characters that
     * start no sequence followed by one that does.
     */
    @Test
    void aLongValueOfEscapesIsStrippedInLinearTime() {
        String escapes = "%+";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 2_000_000; i++) {
            sb.append(escapes);
        }
        String value = sb.toString();
        assertEquals("", assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Escapes.strip(value)));
        StringBuilder sb2 = new StringBuilder();
        for (int i = 0; i < 1_000_000; i++) {
            sb2.append("%x%^ ");
        }
        String value2 = sb2.append("%+").toString();
        String got = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Escapes.strip(value2));
        assertEquals(50, got.length());
    }

    /** A Title made of escape sequences is read through {@code getC} in linear time. */
    @Test
    void aLongTitleOfEscapesReadsInLinearTime() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 2_000_000; i++) {
            sb.append("%+");
        }
        Frame frm = new Frame(1);
        frm.setTitle(sb.toString());
        assertEquals("", assertTimeoutPreemptively(Duration.ofSeconds(10), () -> frm.getC("Title")));
    }
}
