package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A FITS header may hold only printable ASCII characters (FITS Standard 4.0, section 4.1.1). A
 * FitsChan refuses to make a card holding any other character, from a setter or from an Object
 * whose description would put one in a card, but stores any card it reads, as the C library does
 * and as {@code astropy.io.fits} does. This is the Rust port's rule, not C's, which stores any
 * card it is given or makes: a translation of Rust {@code tests/test_fits_characters.rs}, with the
 * same rule checked for each encoding a write can use, and for the list of cards a write
 * replaced, which each FitsChan keeps for itself.
 *
 * <p>As in C, a card ends at a NUL and the control characters that end a line, such as a carriage
 * return, are not part of it.
 */
class FitsCharactersTest {

    private static void assertRefused(AstException e, String shown) {
        assertEquals(AstException.AST__BDFTS, e.getStatus(), e.getMsgText());
        assertTrue(e.getMsgText().contains("printable ASCII"), e.getMsgText());
        assertTrue(e.getMsgText().contains(shown), e.getMsgText());
    }

    private static boolean isPrintableAscii(String s) {
        for (int k = 0; k < s.length(); k++) {
            if (s.charAt(k) < ' ' || s.charAt(k) > '~') {
                return false;
            }
        }
        return true;
    }

    /** The cards of {@code fc} and its current card, as {@code findFits} lists them. */
    private static String state(FitsChan fc) {
        int card = fc.getCard();
        String cards = String.join("\n", FitsHeaders.foundCards(fc));
        fc.setCard(card);
        return "card " + card + "\n" + cards;
    }

    /**
     * The error shows the text as Rust's {@code str::escape_debug} shows it, with a backslash
     * before each quote and backslash and the control characters escaped, and the character as
     * Rust's {@code char} Debug form shows it.
     */
    @Test
    void theRefusedTextIsShownWithItsQuotesAndControlCharactersEscaped() {
        FitsChan fc = new FitsChan();
        AstException e =
                assertThrows(AstException.class, () -> fc.setFits("OBJECT", "it's \"q\" \\\t\u00e9", null, false));
        assertRefused(e, "\"it\\'s \\\"q\\\" \\\\\\t\u00e9\" holds '\\t' (U+0009)");
    }

    /**
     * A card read is stored whatever it holds, and written back as it is. As in C, whose {@code
     * isprint} takes a byte outside ASCII to be non-printing, such a character at the end of a
     * card is cut with the trailing blanks.
     */
    @Test
    void aCardHoldingACharacterThatIsNotPrintableAsciiIsStored() {
        FitsChan fc = new FitsChan();
        fc.putFits("OBJECT  = 'r\u00e9sum\u00e9'", false);
        fc.putFits("COMMENT r\u00e9sum\u00e9 au lait", false);
        fc.putFits("HISTORY tab\there", false);
        fc.putFits("COMMENT r\u00e9sum\u00e9", false);
        assertEquals(4, fc.getNcard());
        assertEquals("r\u00e9sum\u00e9", fc.getFitsS("OBJECT"));
        assertTrue(fc.warningTexts().isEmpty(), fc.warningTexts().toString());
        String header = fc.toHeader();
        assertTrue(header.contains("'r\u00e9sum\u00e9"), header);
        assertTrue(header.contains("COMMENT r\u00e9sum\u00e9 au lait"), header);
        assertTrue(header.contains("HISTORY tab\there"), header);
        assertTrue(header.contains("COMMENT r\u00e9sum  "), header);
    }

    /**
     * A keyword name holding such a character is warned of, as C's {@code CheckFitsName} warns of
     * any illegal character, and the card is stored. Here the character takes two of the first 9
     * columns, so column 9 is not the '=' and the card is a commentary card; C's {@code SetFitsCom},
     * which {@code PutFits} hands it to, reads the keyword name again, dropping the character as
     * {@code isprint} takes its bytes to be non-printing, so the card is stored as {@code ABC} and
     * the name read again is legal. A scratch C program of {@code astPutFits} and {@code
     * astFindFits} at {@code 51123135} found the card {@code "ABC      = 1"} after one ASTWARN block,
     * and {@code CheckFitsName} called twice, for {@code "ABC\xc3\x89"} and then {@code "ABC"},
     * with the one warning.
     */
    @Test
    void aKeywordNameHoldingSuchACharacterIsWarnedOfAndStored() {
        FitsChan fc = new FitsChan();
        fc.putFits("ABC\u00c9    = 1", false);
        String warning = "The FITS keyword name ('ABC\u00c9') contains an illegal character ('\u00c9').";
        assertEquals(Arrays.asList(warning), fc.warningTexts());
        assertEquals(5, fc.getNcard(), "the ASTWARN block of four cards, then the card");
        fc.setCard(5);
        assertEquals(padTo80("ABC      = 1"), fc.findFits("%f", false));
    }

    /**
     * The keyword name {@code CheckFitsName} checks is the first 8 columns of the card, which are
     * bytes, after the non-printing characters that end the card are dropped. A scratch C program
     * of {@code astPutFits} at {@code 51123135} found, for {@code ABC\xc3\xa9 = 1}, {@code
     * AB\xc3\xa9  = 'x'} and {@code A\xc3\xa9 B = 1}, Ncard 5 and two warnings quoting the name
     * {@code 'ABC\xc3\xa9 ='}, {@code 'AB\xc3\xa9  ='} and {@code 'A\xc3\xa9 B ='}, the second
     * {@code Warn}, from {@code SetFitsCom}, storing no cards as its block is already there; and,
     * for {@code ABC\xc3\xa9} and {@code ABC\x01}, Ncard 1 and no warning, the name being {@code
     * ABC}. C names the first byte of the character, where Java names the character.
     */
    @Test
    void theNameWarnedOfIsTheFirstEightColumnsOfThePrintingText() {
        String[][] cases = {{"ABCé = 1", "ABCé ="}, {"ABé  = 'x'", "ABé  ="}, {"Aé B = 1", "Aé B ="}};
        for (String[] c : cases) {
            FitsChan fc = new FitsChan();
            fc.putFits(c[0], false);
            String warning = "The FITS keyword name ('" + c[1] + "') contains an illegal character ('é').";
            assertEquals(Arrays.asList(warning, warning), fc.warningTexts(), c[0]);
            assertEquals(5, fc.getNcard(), c[0]);
        }
        for (String card : new String[] {"ABCé", "ABC\u0001"}) {
            FitsChan fc = new FitsChan();
            fc.putFits(card, false);
            assertTrue(fc.warningTexts().isEmpty(), fc.warningTexts().toString());
            assertEquals(1, fc.getNcard(), card);
            fc.setCard(1);
            assertEquals(padTo80("ABC"), fc.findFits("%f", false));
        }
    }

    /**
     * A character outside the Basic Multilingual Plane is named whole, as for any other character
     * outside ASCII, not by the first of the two {@code char}s Java holds it in. A scratch C program
     * of {@code astPutFits} at {@code 51123135} found, for {@code ABC\xf0\x9f\x98\x80 = 1}, one
     * warning quoting {@code 'ABC\xf0\x9f\x98\x80'} and the card {@code ABC = 1}, as the setter
     * drops the bytes that end the name, and for {@code ABC\xf0\x9f\x98\x80= 1}, whose column 9
     * is a space, two warnings quoting {@code 'ABC\xf0\x9f\x98\x80='} and one ASTWARN block; each
     * time Ncard 5. C names the first byte, where Java names the character.
     */
    @Test
    void aCharacterOutsideTheBmpIsNamedWhole() {
        String emoji = new String(Character.toChars(0x1F600));
        FitsChan fc = new FitsChan();
        fc.putFits("ABC" + emoji + " = 1", false);
        assertEquals(
                Arrays.asList(
                        "The FITS keyword name ('ABC" + emoji + "') contains an illegal character ('" + emoji + "')."),
                fc.warningTexts());
        assertEquals(5, fc.getNcard());
        fc.setCard(5);
        assertEquals(padTo80("ABC     =                    1"), fc.findFits("%f", false));

        FitsChan fc2 = new FitsChan();
        fc2.putFits("ABC" + emoji + "= 1", false);
        String warning = "The FITS keyword name ('ABC" + emoji + "=') contains an illegal character ('" + emoji + "').";
        assertEquals(Arrays.asList(warning, warning), fc2.warningTexts());
        assertEquals(5, fc2.getNcard());
    }

    /**
     * The setter a value card is handed to reads its keyword name again, dropping a character
     * outside ASCII that ends it, as {@code isprint} takes its bytes to be non-printing, and then
     * the blanks. A scratch C program of {@code astPutFits} and {@code astFindFits} at {@code
     * 51123135} found {@code "ABCDEF  =                    1"} for {@code ABCDEF\xc3\xa9= 1} and
     * {@code "ABCDE   =                    2"} for {@code ABCDE\xc3\xa9 = 2}, each after one
     * ASTWARN block, and {@code astGetFitsF} found {@code ABCDEF}; {@code CheckFitsName} warned
     * once for each, the name read again being legal.
     */
    @Test
    void aCharacterOutsideAsciiEndingTheKeywordNameIsDropped() {
        FitsChan fc = new FitsChan();
        fc.putFits("ABCDEF\u00e9= 1", false);
        assertEquals(5, fc.getNcard(), "the ASTWARN block of four cards, then the card");
        fc.setCard(5);
        assertEquals(padTo80("ABCDEF  =                    1"), fc.findFits("%f", false));
        assertEquals(1.0, fc.getFitsF("ABCDEF"));
        assertEquals(1, fc.warningTexts().size(), fc.warningTexts().toString());

        FitsChan fc2 = new FitsChan();
        fc2.putFits("ABCDE\u00e9 = 2", false);
        fc2.setCard(5);
        assertEquals(padTo80("ABCDE   =                    2"), fc2.findFits("%f", false));
        assertEquals(1, fc2.warningTexts().size(), fc2.warningTexts().toString());
    }

    /**
     * A column of a card is a byte of its UTF-8 form, as it is in C and in the Rust port. A
     * character of two bytes after seven characters of name spans column 8, so the keyword name
     * ends before it and column 9 holds its second byte, not an '=': the card is a commentary card
     * named CDELT2, and a read that needs the value of CDELT2 fails with C's error for the same bytes
     * (from the fuzz regression input {@code fitschan_read_write/a-character-across-column-8}).
     */
    @Test
    void aCharacterAcrossColumnEightEndsTheKeywordName() {
        FitsChan fc = new FitsChan();
        for (String card : new String[] {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CROTA2  =                  0.0",
            "CRPIX1  =              180.500",
            "CDELT2 é=              0.01000"
        }) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        AstException e = assertThrows(AstException.class, fc::read);
        assertEquals(AstException.AST__FTCNV, e.getStatus(), e.getMsgText());
        assertEquals("astRead(FitsChan): Cannot convert FITS keyword 'CDELT2' to floating point.", e.getMsgText());
    }

    /**
     * The setter a value card is handed to reads its keyword name again, dropping the ASCII control
     * characters that end it and then the blanks, so C stores {@code CD2_2  \x01= 1} as {@code
     * CD2_2} (a C probe of {@code astPutFits} and {@code astFindFits}). The name read again is legal,
     * so the illegal character of {@code CD2_2\x01\x01\x01} is warned of once, by the first read.
     */
    @Test
    void aControlCharacterEndingTheKeywordNameIsDropped() {
        FitsChan fc = new FitsChan();
        fc.putFits("CD2_2  \u0001=                    1", false);
        assertEquals(1, fc.getNcard());
        fc.setCard(1);
        assertEquals(padTo80("CD2_2   =                    1"), fc.findFits("%f", false));
        assertEquals(1.0, fc.getFitsF("CD2_2"));
        assertEquals(Arrays.asList(), fc.warningTexts());

        FitsChan fc3 = new FitsChan();
        fc3.putFits("CD2_2\u0001\u0001\u0001=                    3", false);
        fc3.setCard(1);
        assertEquals(padTo80("CD2_2   =                    3"), fc3.findFits("CD2_2", false));
        assertEquals(
                Arrays.asList("The FITS keyword name ('CD2_2\u0001\u0001\u0001') contains an illegal non-printing"
                        + " character (ascii value 1)."),
                fc3.warningTexts());
    }

    /**
     * {@code putCards} cuts the header every 80 columns, a column being a byte of its UTF-8 form, as
     * C's {@code astPutCards} cuts it every 80 bytes: a first card holding {@code café} is 79
     * characters, and the second card is read whole (the cards a C probe of {@code astPutCards}
     * stores).
     */
    @Test
    void putCardsCutsTheHeaderEvery80Bytes() {
        String first = "OBJECT  = 'café'";
        String second = "EQUINOX =               2000.0";
        StringBuilder header = new StringBuilder(first);
        while (header.length() < 79) {
            header.append(' ');
        }
        header.append(padTo80(second));
        FitsChan fc = new FitsChan();
        fc.putCards(header.toString());
        assertEquals(2, fc.getNcard());
        fc.setCard(1);
        StringBuilder object = new StringBuilder("OBJECT  = 'café   '");
        while (object.length() < 79) {
            object.append(' ');
        }
        assertEquals(object.toString(), fc.findFits("OBJECT", false));
        assertEquals(2000.0, fc.getFitsF("EQUINOX"));
    }

    /**
     * A character whose bytes straddle column 80 is cut in two by {@code putCards}, and each part,
     * which is not a character, becomes U+FFFD. The first card then ends with it, and drops it as
     * C drops its lone byte, so is C's card. The second starts with it: C reads its lone byte as one
     * column, a keyword name it warns of and then drops, and so stores the blank-named card {@code
     * = 'abc'}, after one ASTWARN block (a scratch C program of {@code astPutCards} and {@code
     * astFindFits} at {@code 51123135}); here U+FFFD takes three columns, so the '=' is in column
     * 11, and the card is the blank-named commentary card holding the rest, after an ASTWARN block
     * that names the character.
     */
    @Test
    void putCardsReplacesACharacterAcrossColumn80ByAReplacementCharacter() {
        StringBuilder first = new StringBuilder("COMMENT ");
        while (first.length() < 79) {
            first.append('x');
        }
        FitsChan fc = new FitsChan();
        fc.putCards(first + "\u00e9       = 'abc'");
        assertEquals(6, fc.getNcard());
        fc.setCard(1);
        assertEquals(padTo80(first.toString()), fc.findFits("%f", false));
        assertEquals(
                Arrays.asList("The FITS keyword name ('\ufffd') contains an illegal character ('\ufffd')."),
                fc.warningTexts());
        fc.setCard(6);
        assertEquals(padTo80("          = 'abc'"), fc.findFits("%f", false));
    }

    private static String padTo80(String s) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < 80) {
            b.append(' ');
        }
        return b.toString();
    }

    @Test
    void aCardEndsAtANulOrAtTheControlCharactersEndingALine() {
        FitsChan fc = new FitsChan();
        fc.putFits("OBJECT  = 'M31'\r\n", false);
        fc.putFits("EQUINOX =               2000.0\0r\u00e9sum\u00e9", false);
        assertEquals(2, fc.getNcard());
        assertTrue(isPrintableAscii(fc.toHeader().replace("\n", "")), fc.toHeader());
    }

    @Test
    void aValueCommentOrNameGivenToASetterMustBePrintableAscii() {
        FitsChan fc = new FitsChan();
        assertRefused(
                assertThrows(AstException.class, () -> fc.setFits("OBJECT", "r\u00e9sum\u00e9", null, false)),
                "U+00E9");
        assertRefused(
                assertThrows(AstException.class, () -> fc.setFitsContinue("OBJECT", "r\u00e9sum\u00e9", null, false)),
                "U+00E9");
        assertRefused(
                assertThrows(AstException.class, () -> fc.setFits("OBJECT", "M31", "r\u00e9sum\u00e9", false)),
                "U+00E9");
        assertRefused(assertThrows(AstException.class, () -> fc.setFits("ABC\u00c9", 1.0, null, false)), "U+00C9");
        assertEquals(0, fc.getNcard());
    }

    private static final String HEADER = String.join(
            "\n",
            "NAXIS   =                    2",
            "NAXIS1  =                  100",
            "NAXIS2  =                  100",
            "OBSERVER= 'Andr\u00e9'",
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CRVAL1  =                 10.0",
            "CRVAL2  =                 20.0",
            "CRPIX1  =                 50.0",
            "CRPIX2  =                 50.0",
            "CDELT1  =               -0.001",
            "CDELT2  =                0.001",
            "COMMENT Observed from Cerro Tololo, r\u00e9sum\u00e9 in hand",
            "");

    /** A header or source holding such a character reads, with every card, and its WCS is read. */
    @Test
    void aHeaderOrSourceHoldingACharacterThatIsNotPrintableAsciiIsRead() {
        FitsChan fc = FitsChan.fromHeader(HEADER);
        assertEquals(13, fc.getNcard());
        assertInstanceOf(FrameSet.class, fc.read());

        FitsChan src = new FitsChan(Arrays.asList(HEADER.split("\n")).iterator());
        assertEquals(13, src.getNcard());
        assertInstanceOf(FrameSet.class, src.read());
    }

    @Test
    void anObjectWhoseDescriptionIsNotPrintableAsciiIsNotWritten() {
        Frame frame = new Frame(2);
        frame.setTitle("Flux in \u00b5Jy");
        FitsChan fc = new FitsChan();
        fc.setEncoding("NATIVE");
        assertRefused(assertThrows(AstException.class, () -> fc.write(frame)), "U+00B5");
        assertEquals(0, fc.getNcard());
    }

    /**
     * A setter checks the text as the card would hold it: a commentary card keeps the whole of its
     * text, while the comment of a card with a value loses the white space at each end.
     */
    @Test
    void aCommentIsCheckedAsTheCardWouldHoldIt() {
        FitsChan fc = new FitsChan();
        StringBuilder a71 = new StringBuilder();
        for (int k = 0; k < 71; k++) {
            a71.append('a');
        }
        assertRefused(assertThrows(AstException.class, () -> fc.setFitsCM(a71 + "\u00a0", false)), "U+00A0");
        assertRefused(assertThrows(AstException.class, () -> fc.setFitsCM("\u2003note", false)), "U+2003");
        assertRefused(assertThrows(AstException.class, () -> fc.setFitsCM("note\t", false)), "U+0009");
        assertEquals(0, fc.getNcard());

        fc.setFits("CRVAL1", 1.0, "\u2003deg\t\u00a0", false);
        String header = fc.toHeader();
        assertTrue(isPrintableAscii(header.replace("\n", "")), header);
        assertTrue(header.contains("/ deg "), header);
    }

    /** A FitsChan read from a dump holds the cards the dump describes, whatever they hold, as in C. */
    @Test
    void aFitsChanDumpWhoseCardsAreNotPrintableAsciiIsRead() {
        for (String field : new String[] {"Cm1 = \"r\u00e9sum\u00e9\"", "Cm1 = \"a\tb\"", "Cm1 = \"deg\""}) {
            String dump = " Begin FitsChan\n Card = 1\n Nm1 = \"CRVAL1\"\n " + field
                    + "\n Ty1 = \"floating point\"\n Dt1 = 1.5\n End FitsChan\n";
            AstObject obj = ChannelText.read(dump);
            assertInstanceOf(FitsChan.class, obj, field);
            assertEquals(1, ((FitsChan) obj).getNcard(), field);
        }
    }

    // ------------------------------------------------------------------
    // The rule for each encoding a write can use
    // ------------------------------------------------------------------

    /** A two-axis linear FrameSet whose current Frame has {@code attr} set to {@code value}. */
    private static FrameSet linear(String attr, String value) {
        Frame pixel = new Frame(2);
        pixel.setDomain("GRID");
        Frame wcs = new Frame(2);
        wcs.setDomain("WORLD");
        wcs.setC(attr, value);
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 2.0), wcs);
        return fs;
    }

    /**
     * A Frame whose Title, Label or Unit holds {@code \u00b5}, written through each encoding: a write
     * whose cards would hold it fails with {@code AST__BDFTS} and leaves the FitsChan as it was,
     * cards and current card; a write that does not put the text in a card writes only printable
     * ASCII. NATIVE writes all three, and the foreign encodings that describe these axes write the
     * Label (as the CTYPE comment) and the Unit (as CUNIT).
     */
    @Test
    void aWriteOfANonAsciiTitleFailsAndLeavesTheChanUnchanged() {
        String[] encodings = {
            "NATIVE", "FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++", "FITS-CLASS", "DSS"
        };
        String[][] attrs = {{"Title", "Flux in \u00b5Jy"}, {"Label(1)", "\u00b5 axis"}, {"Unit(1)", "\u00b5m"}};
        List<String> refused = new ArrayList<>();
        for (String encoding : encodings) {
            for (String[] attr : attrs) {
                FitsChan fc = FitsHeaders.chan("NAXIS1  =                  100 / mine", "OBJECT  = 'M31'");
                fc.setEncoding(encoding);
                fc.setCard(2);
                String before = state(fc);
                String what = encoding + " " + attr[0];
                try {
                    fc.write(linear(attr[0], attr[1]));
                } catch (AstException e) {
                    assertRefused(e, "U+00B5");
                    assertEquals(before, state(fc), what);
                    refused.add(what);
                    continue;
                }
                for (String card : FitsHeaders.foundCards(fc)) {
                    assertTrue(isPrintableAscii(card), what + ": " + card);
                }
            }
        }
        for (String what : new String[] {
            "NATIVE Title",
            "NATIVE Label(1)",
            "NATIVE Unit(1)",
            "FITS-WCS Label(1)",
            "FITS-WCS Unit(1)",
            "FITS-PC Label(1)",
            "FITS-PC Unit(1)"
        }) {
            assertTrue(refused.contains(what), what + " was written; refused were " + refused);
        }
    }

    /**
     * A write refused for a Unit holding {@code \u00b5} puts back a card it had replaced before the
     * refusal: the FITS-WCS and FITS-PC writers replace {@code CUNIT1} and {@code CTYPE1}, keeping
     * their comments, and NATIVE adds its own cards; each write is refused and leaves the cards and
     * the current card as they were.
     */
    @Test
    void aRefusedWritePutsBackTheCardsItReplaced() {
        for (String encoding : new String[] {"FITS-WCS", "FITS-PC", "NATIVE"}) {
            FitsChan fc = FitsHeaders.chan(
                    "NAXIS1  =                  100 / mine", "CUNIT1  = 'm' / my unit", "CTYPE1  = 'OLD' / old type");
            fc.setEncoding(encoding);
            fc.setCard(2);
            String before = state(fc);
            AstException e = assertThrows(AstException.class, () -> fc.write(linear("Unit(1)", "\u00b5m")), encoding);
            assertRefused(e, "U+00B5");
            assertEquals(before, state(fc), encoding);
        }
    }

    /**
     * A comment read leniently stays with its card; a write that replaces the card with an equal
     * value keeps that comment, as C's {@code SetValue} keeps it, so the card it would make holds
     * the character, and the write is refused, as the Rust port refuses it. A write of another value
     * replaces the comment and succeeds.
     */
    @Test
    void aCommentReadLenientlyIsKeptByAWriteOfAnEqualValue() {
        String[] header = {
            "NAXIS   =                    1",
            "NAXIS1  =                  100",
            "CTYPE1  = 'XPOS    '",
            "CRPIX1  =                 50.0 / r\u00e9sum\u00e9",
            "CRVAL1  =                 10.0",
            "CDELT1  =                  1.0"
        };
        FrameSet same = FitsHeaders.readFrameSet(FitsHeaders.chan(header));
        FitsChan fc = FitsHeaders.chan(header);
        fc.setEncoding("FITS-WCS");
        String before = state(fc);
        AstException e = assertThrows(AstException.class, () -> fc.write(same));
        assertRefused(e, "U+00E9");
        assertEquals(before, state(fc));

        String[] shifted = header.clone();
        shifted[3] = "CRPIX1  =                 51.0";
        FrameSet other = FitsHeaders.readFrameSet(FitsHeaders.chan(shifted));
        assertEquals(1, fc.write(other));
        fc.clear("Card");
        String crpix = fc.findFits("CRPIX1", false);
        assertTrue(crpix != null && crpix.contains("51") && isPrintableAscii(crpix), crpix);
    }

    /** A header holding such text in its values and comments is read, and the text kept. */
    @Test
    void aHeaderHoldingNonAsciiTextIsRead() {
        FitsChan fc = FitsChan.fromHeader(String.join(
                "\n",
                "NAXIS   =                    1",
                "NAXIS1  =                  100",
                "OBJECT  = 'Flux in \u00b5Jy'",
                "CTYPE1  = 'XPOS    '           / \u00b5 axis",
                "CNAME1  = '\u00b5 position'",
                "CRVAL1  =                 10.0 / in \u00b5m",
                "CRPIX1  =                 50.0",
                "CDELT1  =                  1.0",
                ""));
        FrameSet fs = assertInstanceOf(FrameSet.class, fc.read());
        assertEquals("\u00b5 position", fs.getC("Label(1)"));
        assertTrue(fc.toHeader().contains("OBJECT  = 'Flux in \u00b5Jy'"), fc.toHeader());
    }

    // ------------------------------------------------------------------
    // The cards a write replaced
    // ------------------------------------------------------------------

    /**
     * Two FitsChans written alternately in one thread each keep their own list of the cards a
     * write replaced: a failed write into either puts back only its own cards. C keeps one list for
     * every FitsChan in a thread; the Rust port keeps one for each FitsChan. The first half, through
     * the public methods, would pass with one list for every FitsChan too, as each write empties the
     * list at its end; the second, which drives two card lists through the steps of a write, is the
     * half that tells the two apart.
     */
    @Test
    void eachFitsChanKeepsItsOwnReplacedCards() {
        FitsChan sky = FitsHeaders.chan(
                "NAXIS   = 2",
                "NAXIS1  = 100",
                "NAXIS2  = 200",
                "CRPIX1  = 50",
                "CRPIX2  = 100",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CTYPE1  = 'RA---TPN'",
                "CTYPE2  = 'DEC--TPN'",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "PV1_1   = 1.0",
                "PV2_1   = 1.0");
        FrameSet tpn = FitsHeaders.readFrameSet(sky);
        FitsChan one = FitsHeaders.chan("NAXIS1  = 100", "CRVAL1  = 5 / one", "NAXIS2  = 200");
        FitsChan two = FitsHeaders.chan("NAXIS1  = 100", "CRPIX2  = 7.5 / two", "NAXIS2  = 200");
        one.setEncoding("FITS-PC");
        two.setEncoding("FITS-PC");
        String oneBefore = state(one);
        String twoBefore = state(two);
        for (int k = 0; k < 2; k++) {
            assertEquals(0, one.write(tpn));
            assertEquals(0, two.write(tpn));
        }
        assertEquals(oneBefore, state(one));
        assertEquals(twoBefore, state(two));

        // Within the writes of two lists in turn, each list puts back only the cards it replaced,
        // where C's list for the thread would put a card of one into the other.
        FitsCardList a = FitsHeaders.chan("CRVAL1  = 5 / a").cards();
        FitsCardList b = FitsHeaders.chan("CRPIX2  = 7.5 / b").cards();
        a.beginMarkingNew();
        b.beginMarkingNew();
        a.setValueAsWriter("CRVAL1", FitsCard.Value.ofFloat(10.0), "new", 10);
        b.setValueAsWriter("CRPIX2", FitsCard.Value.ofFloat(50.0), "new", 10);
        a.fixNew(FitsCardList.NewScope.WRITE, true);
        a.fixNew(FitsCardList.NewScope.VERSION, true);
        a.endMarkingNew();
        assertEquals(1, a.len());
        assertEquals("CRVAL1", a.cards().get(0).keyword);
        assertEquals("a", a.cards().get(0).comment);
        b.fixNew(FitsCardList.NewScope.WRITE, true);
        b.fixNew(FitsCardList.NewScope.VERSION, true);
        b.endMarkingNew();
        assertEquals(1, b.len());
        assertEquals("CRPIX2", b.cards().get(0).keyword);
        assertEquals("b", b.cards().get(0).comment);
    }
}
