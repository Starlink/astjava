package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/**
 * Reading STC-S (the reading tests of C's {@code teststcschan.c} and Rust's {@code
 * test_stcschan.rs}). The documents are those of the corpus with the names given.
 */
class StcsChanReadTest {

    private static final double DD2R = Math.PI / 180.0;

    private static AstObject area(String name) throws IOException {
        AstObject obj =
                StcsCorpusTest.reader(StcsCorpus.text(name), true, false, false).read();
        assertNotNull(obj, name);
        return obj;
    }

    /** C's {@code assertd}. */
    private static void assertClose(double want, double got) {
        assertEquals(want, got, Math.abs(0.5e-8 * (want + got)));
    }

    private static double[][] bounds(AstObject obj) {
        return ((Region) obj).getRegionBounds();
    }

    private static void assertStatus(int status, String message, MemoryStcsChan chan) {
        AstException e = assertThrows(AstException.class, chan::read);
        assertEquals(status, e.getStatus(), e.getMessage());
        assertTrue(e.getMessage().startsWith("astRead(StcsChan): " + message), e.getMessage());
    }

    // ------------------------------------------------------------------
    // C's tests
    // ------------------------------------------------------------------

    @Test
    void aTimeSpaceAndSpectralAreaHasFourAxes() throws IOException {
        MemoryStcsChan chan = StcsCorpusTest.reader(StcsCorpus.text("misspelt-keyword"), true, false, false);
        Prism obj = assertInstanceOf(Prism.class, chan.read());
        assertEquals(4, chan.warningTexts().size());
        assertEquals(4, obj.getNaxes());
        assertEquals("Modified Julian Date offset from 1900-01-01 ", obj.getLabel(1));
        assertEquals("Right ascension", obj.getLabel(2));
        assertEquals("Declination", obj.getLabel(3));
        assertEquals("Wavelength", obj.getLabel(4));
        assertEquals("d", obj.getUnit(1));
        assertEquals("Angstrom", obj.getUnit(4));
        double[][] b = bounds(obj);
        obj.set("Format(1)=iso.2");
        assertClose(Double.MAX_VALUE, b[1][0]);
        assertEquals("1900-01-01 00:00:00.00", obj.format(1, b[0][0]));
        assertClose(2.50080939227851, b[0][1]);
        assertClose(2.6967811201606, b[1][1]);
        assertClose(1.171115928088195, b[0][2]);
        assertClose(1.24091013301998, b[1][2]);
        assertClose(4000.0, b[0][3]);
        assertClose(7000.0, b[1][3]);
    }

    @Test
    void theAreaAndPropertiesOfAFullDescriptionAreCs() throws IOException {
        AstObject want = ChannelText.read(Fixtures.read("programs/teststcschan/stcschan-test1-doc3.ast"));
        assertTrue(area("stcs-ex1").astEqual(want));
        AstObject props = StcsCorpusTest.reader(StcsCorpus.text("stcs-ex1"), false, false, true)
                .read();
        assertEquals(
                CValues.lines(Fixtures.read("programs/teststcschan/stcschan-test1-doc3-props.ast")),
                CValues.lines(ChannelText.dump(props)));
        KeyMap all = assertInstanceOf(
                KeyMap.class,
                StcsCorpusTest.reader(StcsCorpus.text("stcs-ex1"), true, true, true)
                        .read());
        assertTrue(all.mapGet0A("AREA").astEqual(want));
        assertInstanceOf(Prism.class, all.mapGet0A("COORDS"));
        assertInstanceOf(KeyMap.class, all.mapGet0A("PROPS"));
    }

    @Test
    void aCompoundRegionHasCsBoundsAndInside() throws IOException {
        Region obj = (Region) area("compound-union");
        double[][] b = bounds(obj);
        assertClose(1.91424188686355, b[0][0]);
        assertClose(3.6708117195183, b[1][0]);
        assertClose(-1.04715070055065, b[0][1]);
        assertClose(0.523598775598299, b[1][1]);
        double[] x = {2.174188, 2.051477, 2.5302, 2.171585, 2.818546, 2.900912, 3.615757};
        double[] y = {-0.1689054, -0.1311494, -0.2462959, 0.05485025, -0.9324675, 0.3367061, 0.1548211};
        double[][] out = obj.tran2(7, x, y, true);
        for (int i = 0; i < 3; i++) {
            assertEquals(AstObject.AST__BAD, out[0][i], "position " + i);
        }
        for (int i = 3; i < 7; i++) {
            assertEquals(x[i], out[0][i]);
            assertEquals(y[i], out[1][i]);
        }
    }

    @Test
    void aPositionIntervalIsABoxAndKeepsItsFillFactor() throws IOException {
        for (String name : new String[] {"position-interval", "position-interval-fillfactor"}) {
            Box box = assertInstanceOf(Box.class, area(name));
            double[][] b = bounds(box);
            assertClose(10.0 * DD2R, b[0][0]);
            assertClose(20.0 * DD2R, b[0][1]);
            assertClose(30.0 * DD2R, b[1][0]);
            assertClose(40.0 * DD2R, b[1][1]);
            assertEquals(name.endsWith("fillfactor") ? 0.5 : 1.0, box.getFillFactor());
        }
    }

    @Test
    void theWholeSkyIsANegatedNullRegion() throws IOException {
        for (String name : new String[] {"allsky", "allsky-fillfactor", "union-allsky"}) {
            NullRegion all = assertInstanceOf(NullRegion.class, area(name), name);
            assertTrue(all.getNegated(), name);
            assertEquals("allsky-fillfactor".equals(name) ? 0.5 : 1.0, all.getFillFactor());
        }
        area("timeinterval-allsky");
    }

    @Test
    void theUnitOfASkyRegionIsAnAngle() throws IOException {
        for (String name : new String[] {"circle-unit-m", "position-interval-unit-m"}) {
            assertStatus(
                    AstException.AST__BADIN,
                    "Unsupported units (m) for a spherical co-ordinate system within an STC-S description.", // codespell:ignore
                    StcsCorpusTest.reader(StcsCorpus.text(name), true, false, false));
        }
        Circle circle = assertInstanceOf(Circle.class, area("circle-arcsec"));
        assertClose(DD2R / 3600.0, circle.circlePars()[1][0]);
    }

    // ------------------------------------------------------------------
    // What a read gives
    // ------------------------------------------------------------------

    @Test
    void askingForNothingIsAnErrorAfterTheRead() {
        assertStatus(
                AstException.AST__BADIN,
                "Unsupported or irrelevant word 'fred'",
                StcsCorpusTest.reader(StcsCorpus.text("fred-unknown-word"), false, false, false));
        assertStatus(
                AstException.AST__ATTIN,
                "The StcsArea, StcsCoords and StcsProps attributes indicate that nothing is to be returned"
                        + " (possible programming error).",
                StcsCorpusTest.reader(StcsCorpus.text("time-spectral"), false, false, false));
    }

    @Test
    void anEmptySourceGivesNothing() throws IOException {
        assertNull(StcsCorpusTest.reader("", true, false, false).read());
        KeyMap props = (KeyMap) StcsCorpusTest.reader("", false, false, true).read();
        assertEquals(0, props.mapSize());
    }

    @Test
    void theWarningsAreOfTheLastRead() throws IOException {
        MemoryStcsChan chan = new MemoryStcsChan("Circle ICRS GEOCENTER 10 20 1");
        assertNotNull(chan.read());
        assertEquals(
                Collections.singletonList("AST only supports topocentric sky frames, so 'TOPOCENTER' will be used in"
                        + " place of 'GEOCENTER'."),
                chan.warningTexts());
        assertNull(chan.read());
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    @Test
    void aStreamIsRead() throws IOException {
        StcsChan chan =
                new StcsChan(new ByteArrayInputStream("Circle ICRS\n 10 20 1".getBytes(StandardCharsets.UTF_8)), null);
        assertInstanceOf(Circle.class, chan.read());
    }

    /** A name in an error list of the probe, joined as a Java error's message joins them. */
    private static String joined(JsonNode messages) {
        List<String> out = new ArrayList<>();
        for (JsonNode m : messages) {
            out.add(m.asText());
        }
        return String.join("\n", out);
    }

    @Test
    void everyReadIsWhatCReads() throws IOException {
        JsonNode cases = ProbeData.load("stcschan_read").get("CASES");
        assertTrue(cases.size() > 15);
        for (JsonNode c : cases) {
            String name = c.get(0).asText();
            MemoryStcsChan chan = new MemoryStcsChan(c.get(2).asText());
            chan.set(c.get(1).asText());
            try {
                AstObject obj = chan.read();
                assertEquals(0, c.get(4).asInt(), name + ": C reported an error");
                assertEquals(c.get(3).asText(), obj == null ? "" : obj.getC("Class"), name);
            } catch (AstException e) {
                assertEquals(c.get(4).asInt(), e.getStatus(), name + ": " + e.getMessage());
                assertEquals(joined(c.get(5)) + " (AST__BADIN)", e.getMessage(), name);
            }
            assertEquals(joined(c.get(6)), String.join("\n", chan.warningTexts()), name);
        }
    }

    /** The descriptions that {@code stcs_two_documents_probe.c} cuts after each word. */
    private static final String[] CUT = {
        "TimeInterval fillfactor 0.5 TT GEOCENTER 1996-01-01T00:00:00 1996-01-02T00:00:00 "
                + "Time MJD 50083.5 unit s Error 1 Resolution 2 PixSize 3 "
                + "Circle fillfactor 0.9 ICRS BARYCENTER SPHER2 10 20 1 Position 10 20 unit deg "
                + "Error 0.1 0.2 Resolution 0.1 Size 1 2 PixSize 0.1 "
                + "SpectralInterval fillfactor 0.8 LSRK 4000 7000 Spectral 5000 unit Angstrom "
                + "Error 1 Resolution 2 PixSize 3 "
                + "RedshiftInterval fillfactor 0.7 HELIOCENTER VELOCITY OPTICAL 200 400 Redshift 300 "
                + "unit km/s Error 1 Resolution 2 PixSize 3",
        "StartTime TT 1996-01-01 Union FK5 ( Circle 10 20 1 Not ( Box 11 21 1 1 ) ) "
                + "Spectral BARYCENTER 5 unit GHz Redshift BARYCENTER 0.1",
        "Position ICRS 10 20 Redshift 0.1",
    };

    /** A description that ends too soon is read, or refused, as C does. */
    @Test
    void aDescriptionMayEndWhereCLetsIt() throws IOException {
        Map<String, String> probe = ProbeOutput.load("stcs_two_documents_probe");
        for (int i = 0; i < CUT.length; i++) {
            List<String> words = Arrays.asList(CUT[i].split(" ", -1));
            for (String line : probe.get("cut_" + (i + 1)).split("\n", -1)) {
                if (line.isEmpty()) {
                    continue;
                }
                String[] f = line.split(" ", -1);
                String text = String.join(" ", words.subList(0, Integer.parseInt(f[1])));
                String got;
                try {
                    AstObject obj = new MemoryStcsChan(text).read();
                    got = (obj == null ? "-" : obj.getC("Class")) + " 0";
                } catch (AstException e) {
                    got = "- " + e.getStatus();
                }
                assertEquals(f[2] + " " + f[3], got, text);
            }
        }
    }

    /** What is left of a source after each read, against {@code stcs_two_documents_probe.c}. */
    @Test
    void aSecondDescriptionIsReadAsCReadsIt() throws IOException {
        Map<String, String> probe = ProbeOutput.load("stcs_two_documents_probe");
        String c1 = "Circle ICRS 11 21 2";
        String c2 = "Circle ICRS 12 22 3";
        String red = "Redshift VELOCITY OPTICAL 200";
        String[][] cases = {
            {"circles", "Circle ICRS 10 20 1", c1},
            {"times", "Time TT 1996-01-01", "Time TT 1997-01-01"},
            {"redshift_then_circles", red, c1, c2},
            {"redshift_then_short_line", red, "Circle", "ICRS 11 21 2", c2},
            {"redshift_and_circle_on_a_line", red + " " + c1, c2},
            {"circle_after_an_error", "Circle ICRS 10 fred", c1},
            {"blank_lines", "", "  ", "Circle ICRS 10 20 1", ""},
            {"gap", "Circle ICRS 1 2 3", null, "Circle ICRS 4 5 6"},
            {"two_gaps", "Circle ICRS 1 2 3", null, null, "Circle ICRS 4 5 6"},
            {"three_gaps", "Circle ICRS 1 2 3", null, null, null, "Circle ICRS 4 5 6"},
            {"gap_then_redshift", "Circle ICRS 1 2 3", null, "RedshiftInterval 1 2"},
            {"gap_first", null, "Circle ICRS 1 2 3"},
            {"time_gap_redshift", "Time TT 1996-01-01", null, "Redshift 0.1"},
            {"redshift_gap_circle", "Redshift 0.1", null, "Circle ICRS 1 2 3"},
        };
        assertEquals(probe.size(), cases.length + CUT.length);
        for (String[] c : cases) {
            String[] lines = Arrays.copyOfRange(c, 1, c.length);
            int[] given = {0};
            StcsChan chan = new StcsChan() {
                @Override
                protected String source() {
                    return given[0] < lines.length ? lines[given[0]++] : null;
                }
            };
            StringBuilder got = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                String what;
                try {
                    AstObject obj = chan.read();
                    what = (obj == null ? "-" : obj.getC("Class")) + " 0";
                } catch (AstException e) {
                    what = "- " + e.getStatus();
                }
                got.append("read ").append(what).append(' ').append(given[0]).append('\n');
            }
            assertEquals(probe.get(c[0]), got.toString(), c[0]);
        }
    }

    // ------------------------------------------------------------------
    // Incomplete and malformed text: C's test4, whose messages are given here in full
    // ------------------------------------------------------------------

    private static MemoryStcsChan all(String text) {
        return StcsCorpusTest.reader(text, true, true, true);
    }

    /** The redshift sub-phrase is the last one, so the text may end after {@code unit}. */
    @Test
    void aRedshiftUnitAtTheEndOfTheTextIsAnError() throws IOException {
        for (String text : new String[] {"RedshiftInterval 1 2 unit", "Redshift TOPOCENTER 0.5 unit"}) {
            assertStatus(
                    AstException.AST__BADIN,
                    "Unsupported units () for the redshift sub-phrase within an STC-S description: '" + text + "'.",
                    all(text));
        }
        assertNotNull(all("Redshift TOPOCENTER REDSHIFT OPTICAL 0.5 unit Hz").read());
        AstObject valid =
                all("Circle ICRS 1 2 3 Redshift VELOCITY OPTICAL 200 unit m").read();
        KeyMap props = (KeyMap) ((KeyMap) valid).mapGet0A("PROPS");
        assertEquals("m", ((KeyMap) props.mapGet0A("REDSHIFT_PROPS")).mapGet0C("UNIT"));
    }

    /** The text may end after the type too, and then there is no Doppler definition. */
    @Test
    void aRedshiftTypeMayEndTheText() throws IOException {
        String[][] texts = {
            {"Redshift VELOCITY", "VELOCITY"},
            {"Redshift TOPOCENTER REDSHIFT", "REDSHIFT"},
            {"RedshiftInterval VELOCITY", "VELOCITY"}
        };
        for (String[] text : texts) {
            assertNotNull(all(text[0]).read(), text[0]);
            KeyMap props =
                    (KeyMap) StcsCorpusTest.reader(text[0], false, false, true).read();
            KeyMap redshift = (KeyMap) props.mapGet0A("REDSHIFT_PROPS");
            assertEquals(text[1], redshift.mapGet0C("TYPE"), text[0]);
            assertFalse(redshift.mapHasKey("DOPPLERDEF"), text[0]);
        }
    }

    @Test
    void anUnsupportedFlavourIsAnError() {
        String[][] texts = {
            {"Circle ICRS SPHER3 10 20 30 1", "SPHER3"},
            {"Circle ICRS UNITSPHER 10 20 1", "UNITSPHER"},
            {"AllSky SPHER3", "SPHER3"}
        };
        for (String[] text : texts) {
            assertStatus(
                    AstException.AST__BADIN,
                    "Unsupported space 'Flavor' (" + text[1] + ") found in STC-S description.",
                    all(text[0]));
        }
    }

    /** A property followed by something that is not a value, with and without an earlier sub-phrase. */
    @Test
    void aPropertyWithNoValueIsAnError() {
        String within = " for the space sub-phrase within an STC-S description: ";
        String[][] props = {
            {"unit", "Unsupported units (%s)" + within},
            {"Error", "Expected a numerical error value but found 'Error %s'" + within},
            {"Resolution", "Expected a numerical resolution value but found 'Resolution %s'" + within},
            {"Size", "Expected a numerical size value but found 'Size %s'" + within},
            {"PixSize", "Expected a numerical pixel size but found 'PixSize %s'" + within},
            {"Position", "Expected another axis value for a space Position, but found '%s' in an STC-S description: "}
        };
        String longWord = String.join("", Collections.nCopies(60, "x"));
        for (String start : new String[] {"", "Time TT 1996-01-01T00:00:00 unit s "}) {
            for (String[] prop : props) {
                String text = start + "Circle ICRS 10 20 1 " + prop[0];
                assertStatus(AstException.AST__BADIN, prop[1].replace("%s", ""), all(text));
                assertStatus(AstException.AST__BADIN, prop[1].replace("%s", "fred"), all(text + " fred"));
                assertStatus(
                        AstException.AST__BGWRD,
                        "Word is too long (60 characters): " + longWord.substring(0, 50) + "...",
                        all(text + " " + longWord));
            }
        }
    }

    /** A message quotes up to 50 characters of the text, here a little shorter and longer than that. */
    @Test
    void aMessageQuotesUpToFiftyCharacters() {
        String start = "TimeInterval TT GEOCENTER 1996-01-01T00:00:00 ";
        for (int n = 1; n < 10; n++) {
            String text = start + String.join("", Collections.nCopies(n, "x"));
            AstException e = assertThrows(AstException.class, all(text)::read);
            assertEquals(AstException.AST__BADIN, e.getStatus(), text);
            String quoted = n < 4 ? "'" + text + "'" : "'" + start + "xxxx...'";
            assertTrue(e.getMsgText().contains(quoted), e.getMessage());
        }
    }

    /** With Strict set a warning is an error, here that of a space sub-phrase that names no frame. */
    @Test
    void aSpaceFrameThatIsNotGivenIsAnErrorWhenStrict() {
        MemoryStcsChan strict = new MemoryStcsChan("Circle CART2 1 2 3");
        strict.setStrict(true);
        AstException e = assertThrows(AstException.class, strict::read);
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertTrue(e.getMsgText().contains("Space frame defaulting to 'UNKNOWNFrame'"), e.getMessage());
    }

    // ------------------------------------------------------------------
    // Where C reads memory it has not set
    // ------------------------------------------------------------------

    /** C takes the mean of the second axis's value and one it has not set. */
    @Test
    void anAxisWithoutAnUpperErrorKeepsItsLowerOne() throws IOException {
        Region three = (Region) StcsCorpusTest.reader("Circle CART2 10 20 1 Error 0.1 0.2 0.3", true, false, false)
                .read();
        Region two = (Region) StcsCorpusTest.reader("Circle CART2 10 20 1 Error 0.2 0.2", true, false, false)
                .read();
        assertArrayEquals(
                two.getUnc(true).getRegionBounds()[1], three.getUnc(true).getRegionBounds()[1], 1e-14);
        assertFalse(two.getNegated());
    }

    /** A compound region is read to the depth the properties are; each Difference holds three copies of its parts. */
    @Test
    void nestedRegionsAreMade() throws IOException {
        for (String compound : new String[] {"Not", "Union", "Intersection"}) {
            String text = StcsPropsTest.nested(compound, StcsPropsReader.MAX_NESTING);
            assertInstanceOf(
                    Region.class,
                    StcsCorpusTest.reader(text, true, false, false).read(),
                    compound);
        }
    }
}
