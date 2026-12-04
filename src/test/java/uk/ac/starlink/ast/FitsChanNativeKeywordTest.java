package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of Rust {@code tests/test_fitschan_native_keyword.rs}: reading Objects held in the
 * keyword-card form of the NATIVE encoding ({@code BEGAST_xx}, {@code ENDAST_xx} and data-keyword
 * cards).
 *
 * <p>{@code native_read_consumes_its_cards} is translated for {@code specflux.head} and {@code
 * timeplot.head}. A NATIVE read through a FitsChan goes through the Channel's reader, so its
 * errors and warnings are a Channel's.
 */
class FitsChanNativeKeywordTest {

    private static FitsChan header(String name) {
        return FitsChan.fromHeader(Fixtures.read("wcsconv/inputs/" + name));
    }

    @Test
    void specfluxLoads() {
        AstObject obj = header("specflux.head").read();
        assertNotNull(obj, "specflux.head: read returned null");
    }

    @Test
    void polcoLoads() {
        assertNotNull(header("polco.head").read(), "polco.head: read returned null");
    }

    @Test
    void polco2Loads() {
        assertNotNull(header("polco2.head").read(), "polco2.head: read returned null");
    }

    @Test
    void timeplotLoads() {
        AstObject obj = header("timeplot.head").read();
        assertNotNull(obj, "timeplot.head: read returned null");
        assertEquals("CmpFrame", obj.astClass());
    }

    /**
     * A successful NATIVE read consumes the cards it read, as C's {@code Read} does by calling
     * {@code FixUsed} with {@code remove} set for the NATIVE encoding (fitschan.c:26144), and the AST
     * banner comment blocks go with them ({@code ComBlock}). The header has one blank line, a card
     * the read does not use, which C leaves (Ncard 1 after the read, from a probe of the C library).
     */
    @Test
    void nativeReadConsumesItsCards() {
        for (String name : new String[] {"specflux.head", "timeplot.head"}) {
            FitsChan fc = header(name);
            assertTrue(fc.getNcard() > 0, name + ": no cards to start with");
            assertNotNull(fc.read(), name + ": read returned null");
            assertEquals(1, fc.getNcard(), name + ": cards left after a NATIVE read");
        }
    }

    /**
     * A header in the keyword-card NATIVE encoding holding {@code cards}, each the text of one
     * card, between the BEGAST and ENDAST cards of {@code cls}.
     */
    private static String nativeHeader(String cls, String... cards) {
        StringBuilder header = new StringBuilder("BEGAST_A= '").append(cls).append("'\n");
        for (String card : cards) {
            header.append(card).append('\n');
        }
        return header.append("ENDAST_A= '").append(cls).append("'\n").toString();
    }

    /**
     * The error reading the first Object of the NATIVE header of {@code cls} and {@code cards},
     * with its FitsChan context made a Channel's, and the error reading {@code dump} from a
     * Channel.
     */
    private static String[] fitsAndChannelErrors(String cls, String[] cards, String dump) {
        FitsChan fc = FitsChan.fromHeader(nativeHeader(cls, cards));
        String fitsErr = assertThrows(AstException.class, fc::read).getMsgText();
        String chanErr =
                assertThrows(AstException.class, () -> ChannelText.read(dump)).getMsgText();
        return new String[] {
            fitsErr.replace("from a FitsChan", "from a Channel").replace("astRead(FitsChan)", "astRead(Channel)"),
            chanErr
        };
    }

    /**
     * A value the loader cannot read as an integer fails a NATIVE read of a FitsChan as it fails a
     * Channel: the value is checked as text, and the message is C's.
     */
    @Test
    void aFractionalIntegerValueFailsTheReadAsInAChannel() {
        String[] e = fitsAndChannelErrors(
                "UnitMap",
                new String[] {"NIN_A   =                  2.5", "ISA_A   = 'Mapping'"},
                " Begin UnitMap\n    Nin = 2.5\n IsA Mapping\n End UnitMap\n");
        assertTrue(e[0].contains("cannot be read as an integer"), e[0]);
        assertEquals(e[1], e[0]);
    }

    @Test
    void aStringAxisCountFailsTheReadAsInAChannel() {
        String[] e = fitsAndChannelErrors(
                "Frame", new String[] {"NAXES_A = 'abc'"}, " Begin Frame\n    Naxes = \"abc\"\n End Frame\n");
        assertTrue(e[0].contains("cannot be read as an integer"), e[0]);
        assertEquals(e[1], e[0]);
    }

    /** An item no loader reads is reported in the FitsChan's warnings, as a Channel reports it. */
    @Test
    void anUnreadItemIsAWarningAsInAChannel() throws IOException {
        FitsChan fc = FitsChan.fromHeader(nativeHeader(
                "UnitMap", "NIN_A   =                    2", "FOO_A   =                    1", "ISA_A   = 'Mapping'"));
        assertInstanceOf(UnitMap.class, fc.read());
        Channel ch = ChannelText.reader(" Begin UnitMap\n    Nin = 2\n    Foo = 1\n IsA Mapping\n End UnitMap\n");
        assertInstanceOf(UnitMap.class, ch.read());
        assertEquals(ch.warningTexts(), fc.warningTexts());
        assertEquals(1, fc.warningTexts().size(), fc.warningTexts().toString());
    }
}
