package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/**
 * The words of an STC-S description and the properties made of them (the unit tests of Rust's
 * {@code stcschan/words.rs} and {@code stcschan/read.rs}, and those of {@code
 * test_nesting_limits.rs} for STC-S).
 */
class StcsPropsTest {

    private static List<String> words(String text) throws IOException {
        StcsWords words = new StcsWords(new MemoryStcsChan(text));
        List<String> out = new ArrayList<>();
        for (String w = words.next(); !w.isEmpty(); w = words.next()) {
            out.add(w);
        }
        return out;
    }

    private static KeyMap props(String text) throws IOException {
        return StcsPropsReader.read(new MemoryStcsChan(text));
    }

    private static KeyMap sub(KeyMap props, String key) {
        return (KeyMap) props.mapGet0A(key);
    }

    private static void assertBad(String text, String message) {
        AstException e = assertThrows(AstException.class, () -> props(text), text);
        assertEquals(AstException.AST__BADIN, e.getStatus(), e.getMessage());
        assertEquals("astRead(StcsChan): " + message + " (AST__BADIN)", e.getMessage());
    }

    // ------------------------------------------------------------------
    // Words
    // ------------------------------------------------------------------

    @Test
    void wordsDoNotContinueFromLineToLine() throws IOException {
        assertEquals(Arrays.asList("Circle", "ICRS", "10", "20", "1"), words("Circle ICRS\n 10 20\n1"));
        assertEquals(Arrays.asList("Circle", "ICRS"), words("Circle\n\n   \nICRS"));
    }

    @Test
    void aParenthesisIsDividedFromAWord() throws IOException {
        assertEquals(
                Arrays.asList(
                        "Union", "ICRS", "(", "Circle", "1", "2", "3", ")", "(", "Not", "(", "Circle", "4", "5", "6",
                        ")", ")"),
                words("Union ICRS (Circle 1 2 3) ( Not (Circle 4 5 6) )"));
        assertEquals(Arrays.asList("Circle", "1", ")", "2"), words("Circle 1 ) 2"));
    }

    @Test
    void aWordOfMoreThanFiftyCharactersIsRefused() {
        String longWord = String.join("", Collections.nCopies(51, "a"));
        AstException e = assertThrows(AstException.class, () -> words(longWord));
        assertEquals(AstException.AST__BGWRD, e.getStatus());
        assertEquals(
                "astRead(StcsChan): Word is too long (51 characters): " + longWord.substring(1) + "... (AST__BGWRD)",
                e.getMessage());
        AstException e2 = assertThrows(AstException.class, () -> props("Circle ICRS 10 20 " + longWord));
        assertEquals(e.getMessage(), e2.getMessage());
    }

    @Test
    void theLastWordIsEmptyUntilTheTextMayEnd() throws IOException {
        StcsWords words = new StcsWords(new MemoryStcsChan("Circle"));
        assertEquals("Circle", words.next());
        assertEquals("", words.next());
        assertEquals("", words.next());
        words.setDone();
        assertNull(words.next());
    }

    private static String fragmentAfter(String text, int nword) throws IOException {
        StcsWords words = new StcsWords(new MemoryStcsChan(text));
        for (int i = 0; i < nword; i++) {
            words.next();
        }
        return words.fragment();
    }

    @Test
    void theFragmentIsTheLastTenWordsCutAtFiftyCharacters() throws IOException {
        assertEquals("", fragmentAfter("Circle ICRS", 0));
        assertEquals("Union (Circle", fragmentAfter("Union (Circle 1", 2));
        assertEquals("Union (Circle", fragmentAfter("Union (Circle 1", 3));
        assertEquals("Circle ICRS 10 20 1", fragmentAfter("Circle ICRS 10 20 1", 5));
        assertEquals(
                "w03 w04 w05 w06 w07 w08 w09 w10 w11 w12",
                fragmentAfter("w01 w02 w03 w04 w05 w06 w07 w08 w09 w10 w11 w12", 12));
        // With the space after the last word these are 50 characters, and then 51.
        String fifty = "aaaaaaaaa bbbbbbbbb ccccccccc ddddddddd eeeeeeeee";
        assertEquals(fifty, fragmentAfter(fifty, 5));
        assertEquals(fifty + "e...", fragmentAfter(fifty + "e", 5));
    }

    // ------------------------------------------------------------------
    // Properties
    // ------------------------------------------------------------------

    @Test
    void aShapeIsNamedInAnyCase() {
        assertEquals(StcsPropsReader.Shape.CIRCLE, StcsPropsReader.Shape.of("circle"));
        assertEquals(StcsPropsReader.Shape.POSITION_INTERVAL, StcsPropsReader.Shape.of("POSITIONINTERVAL"));
        assertEquals(StcsPropsReader.Shape.CONVEX, StcsPropsReader.Shape.of("Convex"));
        assertNull(StcsPropsReader.Shape.of("fred"));
        assertNull(StcsPropsReader.Shape.of(""));
    }

    @Test
    void aPositionIntervalHasBothLimits() throws IOException {
        KeyMap sp = sub(props("PositionInterval ICRS 10 20 30 40"), "SPACE_PROPS");
        assertEquals("10 20", sp.mapGet0C("LOLIMIT"));
        assertEquals("30 40", sp.mapGet0C("HILIMIT"));
        assertArrayEquals(new double[] {10.0, 20.0}, sp.mapGet1D("DLOLIMIT"));
        assertArrayEquals(new double[] {30.0, 40.0}, sp.mapGet1D("DHILIMIT"));
    }

    @Test
    void theFillFactorAndUnitAreKept() throws IOException {
        KeyMap sp = sub(props("Circle fillfactor 0.5 ICRS 10 20 1 unit arcsec"), "SPACE_PROPS");
        assertEquals("0.5", sp.mapGet0C("FILLFACTOR"));
        assertEquals("arcsec", sp.mapGet0C("UNIT"));
        assertEquals("10 20", sp.mapGet0C("CENTRE"));
        assertEquals("1", sp.mapGet0C("RADIUS"));
        assertArrayEquals(new double[] {10.0, 20.0}, sp.mapGet1D("DCENTRE"));
    }

    @Test
    void keywordsAreInAnyCaseAndKeptAsWritten() throws IOException {
        KeyMap props = props("tIMEiNTERVAL TT GEOCENTER 1996-01-01T00:00:00 1996-01-01T00:30:00");
        KeyMap tp = sub(props, "TIME_PROPS");
        assertEquals("tIMEiNTERVAL", tp.mapGet0C("ID"));
        assertEquals("TT", tp.mapGet0C("TIMESCALE"));
        assertEquals("GEOCENTER", tp.mapGet0C("REFPOS"));
        assertEquals("1996-01-01T00:00:00", tp.mapGet0C("START"));
        assertEquals("1996-01-01T00:30:00", tp.mapGet0C("STOP"));
        assertEquals(50083.0, tp.mapGet0D("MJDSTART"));
        assertEquals(50083.0 + 0.5 / 24.0, tp.mapGet0D("MJDSTOP"), 1e-9);
        assertFalse(props.mapHasKey("SPACE_PROPS"));
    }

    @Test
    void whatIsOutOfPlaceIsRefused() {
        assertBad(
                "Circle ICRS 10 20 1 unit ARCSEC",
                "Unsupported units (ARCSEC) for the space sub-phrase within an STC-S description: "
                        + "'Circle ICRS 10 20 1 unit ARCSEC'.");
        assertBad(
                "Circle ICRS 10 20 1 fred",
                "Unsupported or irrelevant word 'fred' found in STC-S space sub-phrase: "
                        + "'Circle ICRS 10 20 1 fred'.");
        assertBad("fred", "Unsupported or irrelevant word 'fred' found in STC-S (null) sub-phrase: 'fred'.");
        assertBad(
                "Circle ICRS 10 twenty 1",
                "Expected another 'centre' value for a Circle, but found 'twenty' in an STC-S description: "
                        + "'Circle ICRS 10 twenty'.");
        assertBad(
                "Circle fillfactor half ICRS 10 20 1",
                "Expected a numerical filling factor, but found 'half' in the space sub-phrase of STC-S "
                        + "description: 'Circle fillfactor half'.");
        assertBad(
                "Circle ICRS LSRK 10 20 1",
                "Illegal reference position 'LSRK' found in the space sub-phrase of STC-S description: "
                        + "'Circle ICRS LSRK'.");
        assertBad(
                "Convex ICRS 1 2 3 4",
                "A Convex was found within an STC-S description ('Convex' regions are not yet supported by AST): "
                        + "Convex ICRS 1");
        assertBad(
                "Union ICRS (Circle 1 2 3)",
                "Less than two CoordinateAreas found within a 'Union' element in an STC-S description: "
                        + "'Union ICRS (Circle 1 2 3)'.");
        assertBad(
                "Circle ICRS 1 2 3 Error 1 2 3 4 5 6 7",
                "Too many (more than 6) numerical values found for the Error property of the space sub-phrase "
                        + "within an STC-S description: '2 3 Error 1 2 3 4 5 6 7'.");
        assertBad(
                "Box ICRS CART3 1 2 3 4 5 6 unit deg deg",
                "Incorrect number of units string (2) supplied for the space sub-phrase within an STC-S "
                        + "description: 'CART3 1 2 3 4 5 6 unit deg deg'.");
    }

    /** C compares the word that is not there with the units it knows, and crashes. */
    @Test
    void aRedshiftUnitAtTheEndOfTheTextIsAnError() {
        assertBad(
                "RedshiftInterval 1 2 unit",
                "Unsupported units ((null)) for the redshift sub-phrase within an STC-S description: "
                        + "'RedshiftInterval 1 2 unit'.");
    }

    @Test
    void aSpectralReferencePositionIsForSpectra() throws IOException {
        KeyMap sp = sub(props("Spectral LSRK 1420.4 unit MHz"), "SPECTRAL_PROPS");
        assertEquals("LSRK", sp.mapGet0C("REFPOS"));
        assertEquals("1420.4", sp.mapGet0C("SPECTRAL"));
        assertEquals("MHz", sp.mapGet0C("UNIT"));
    }

    @Test
    void eachRegionOfACompoundOneHasAKeyMap() throws IOException {
        KeyMap sp = sub(props("Union ICRS (Circle 180 10 20 Not (Polygon 1 2 3 4 5 6) Box 1 2 3 4)"), "SPACE_PROPS");
        assertEquals("Union", sp.mapGet0C("ID"));
        assertEquals(3, sp.mapGet0I("NREG"));
        assertEquals("180 10", sub(sp, "REGION1").mapGet0C("CENTRE"));
        assertEquals("20", sub(sp, "REGION1").mapGet0C("RADIUS"));
        KeyMap not = sub(sp, "REGION2");
        assertEquals("Not", not.mapGet0C("ID"));
        assertEquals(1, not.mapGet0I("NREG"));
        KeyMap polygon = sub(not, "REGION1");
        assertEquals("1 2 3 4 5 6", polygon.mapGet0C("VERTICES"));
        assertArrayEquals(new double[] {1.0, 2.0, 3.0, 4.0, 5.0, 6.0}, polygon.mapGet1D("DVERTICES"));
        KeyMap box = sub(sp, "REGION3");
        assertEquals("1 2", box.mapGet0C("CENTRE"));
        assertEquals("3 4", box.mapGet0C("BSIZE"));
        assertArrayEquals(new double[] {3.0, 4.0}, box.mapGet1D("DBSIZE"));
    }

    @Test
    void anAxisMayHaveItsOwnUnit() throws IOException {
        KeyMap sp = sub(props("Box ICRS CART3 1 2 3 4 5 6 unit deg deg m"), "SPACE_PROPS");
        assertEquals("CART3", sp.mapGet0C("FLAVOR"));
        assertEquals("CART3", sp.mapGet0C("FLAVOUR"));
        assertEquals("deg deg m", sp.mapGet0C("UNIT"));
        assertArrayEquals(new double[] {1.0, 2.0, 3.0}, sp.mapGet1D("DCENTRE"));
    }

    @Test
    void aFullDescriptionGivesEverySubPhrase() throws IOException {
        KeyMap props = props("TimeInterVal TT GEoCENTER\n"
                + "1996-01-01T00:00:00 1996-01-01T00:30:00\n"
                + "Time MJD 50814.0 Error 1.2\n"
                + "Resolution 0.8 PixSize 1024.0\n"
                + "Circle ICRS GEOCENTER 179.0 -11.5 0.5\n"
                + "Position 179.0 -11.5 Error 0.000889\n"
                + "Resolution 0.001778 Size 0.000333 0.000278\n"
                + "PixSIZE 0.000083 0.000083\n"
                + "Spectral BARYCENTER 1420.4 unit MHz\n"
                + "Resolution 10.0\n"
                + "RedshiftInterval BARYCENTER VELOCITY OPTICAL\n"
                + "200.0 2300.0 Redshift 300.0\n"
                + "Resolution 0.7 PixSize 0.3");
        assertFalse(props.mapHasKey("VELOCITY_PROPS"));
        assertHolds(
                sub(props, "TIME_PROPS"),
                "ID=TimeInterVal TIMESCALE=TT REFPOS=GEoCENTER START=1996-01-01T00:00:00 STOP=1996-01-01T00:30:00"
                        + " TIME=MJD_50814.0 ERROR=1.2 RESOLUTION=0.8 PIXSIZE=1024.0");
        assertEquals(50814.0, sub(props, "TIME_PROPS").mapGet0D("MJDTIME"));
        KeyMap sp = sub(props, "SPACE_PROPS");
        assertHolds(
                sp,
                "ID=Circle FRAME=ICRS REFPOS=GEOCENTER CENTRE=179.0_-11.5 RADIUS=0.5 POSITION=179.0_-11.5"
                        + " ERROR=0.000889 RESOLUTION=0.001778 SIZE=0.000333_0.000278 PIXSIZE=0.000083_0.000083");
        assertFalse(sp.mapHasKey("FLAVOR"));
        assertArrayEquals(new double[] {179.0, -11.5}, sp.mapGet1D("DPOSITION"));
        assertArrayEquals(new double[] {0.000333, 0.000278}, sp.mapGet1D("DSIZE"));
        assertHolds(
                sub(props, "SPECTRAL_PROPS"), "ID=Spectral REFPOS=BARYCENTER SPECTRAL=1420.4 UNIT=MHz RESOLUTION=10.0");
        assertHolds(
                sub(props, "REDSHIFT_PROPS"),
                "ID=RedshiftInterval REFPOS=BARYCENTER TYPE=VELOCITY DOPPLERDEF=OPTICAL LOLIMIT=200.0"
                        + " HILIMIT=2300.0 REDSHIFT=300.0 RESOLUTION=0.7 PIXSIZE=0.3");
    }

    /** Checks entries given as {@code KEY=value}, an underscore standing for a space in a value. */
    private static void assertHolds(KeyMap map, String entries) {
        for (String entry : entries.split(" ", -1)) {
            int eq = entry.indexOf('=');
            String key = entry.substring(0, eq);
            assertEquals(entry.substring(eq + 1).replace('_', ' '), map.mapGet0C(key), key);
        }
    }

    // ------------------------------------------------------------------
    // Limits, and text that ends too soon
    // ------------------------------------------------------------------

    /** A Circle inside {@code depth} regions of kind {@code compound}, each but a Not with another Circle. */
    static String nested(String compound, int depth) {
        String circle = "Circle 10 20 1";
        String close = "Not".equals(compound) ? " )" : " " + circle + " )";
        return compound + " ICRS ( "
                + String.join("", Collections.nCopies(depth - 1, compound + " ( ")) + circle
                + String.join("", Collections.nCopies(depth, close));
    }

    @Test
    void regionsMayBeNestedAHundredDeep() throws IOException {
        for (String compound : new String[] {"Not", "Union", "Intersection", "Difference"}) {
            assertNotNull(props(nested(compound, StcsPropsReader.MAX_NESTING)), compound);
            for (int depth : new int[] {StcsPropsReader.MAX_NESTING + 1, 100_000}) {
                AstException e = assertThrows(AstException.class, () -> props(nested(compound, depth)), compound);
                assertEquals(AstException.AST__BADIN, e.getStatus());
                assertTrue(e.getMessage().contains("nested more than 100 deep"), e.getMessage());
            }
        }
    }

    @Test
    void aDescriptionMayEndAfterAnyWord() throws IOException {
        int read = 0;
        int refused = 0;
        for (StcsCorpus.Row row : StcsCorpus.rows()) {
            List<String> words = words(StcsCorpus.text(row.name));
            for (int n = 0; n <= words.size(); n++) {
                String text = String.join(" ", words.subList(0, n));
                try {
                    assertNotNull(props(text), text);
                    read++;
                } catch (AstException e) {
                    assertEquals(AstException.AST__BADIN, e.getStatus(), text + ": " + e.getMessage());
                    refused++;
                }
            }
        }
        assertTrue(read > 100 && refused > 100, read + " read and " + refused + " refused");
    }
}
