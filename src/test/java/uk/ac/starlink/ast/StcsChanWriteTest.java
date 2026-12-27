package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/**
 * Writing STC-S (the writing tests of C's {@code teststcschan.c} and Rust's {@code
 * test_stcschan.rs}). The lines expected are those the C library writes, without the spaces they end
 * with, which is how the C test compares them, unless a test says otherwise.
 */
class StcsChanWriteTest {

    private static final double DD2R = Math.PI / 180.0;

    /** A channel at ReportLevel 3, as in the C test, with the given Indent. */
    private static MemoryStcsChan writer(int indent) {
        MemoryStcsChan chan = new MemoryStcsChan();
        chan.setReportLevel(3);
        chan.setIndent(indent);
        return chan;
    }

    private static List<String> lines(MemoryStcsChan chan) {
        return chan.written.stream().map(s -> s.replaceAll(" +$", "")).collect(Collectors.toList());
    }

    private static void assertWrites(AstObject obj, int indent, int length, String... expected) throws IOException {
        MemoryStcsChan chan = writer(indent);
        chan.setStcsLength(length);
        assertEquals(1, chan.write(obj));
        assertEquals(Arrays.asList(expected), lines(chan));
    }

    private static void assertWrites(AstObject obj, String... expected) throws IOException {
        assertWrites(obj, 0, 70, expected);
    }

    /** Checks that nothing is written of {@code obj}, and the warnings given. */
    private static void assertRefuses(int count, AstObject obj, String... warnings) throws IOException {
        MemoryStcsChan chan = writer(0);
        assertEquals(count, chan.write(obj));
        assertEquals(Collections.emptyList(), chan.written);
        assertEquals(Arrays.asList(warnings), chan.warningTexts());
    }

    private static AstObject read(String text, boolean coords, boolean props) throws IOException {
        AstObject obj = StcsCorpusTest.reader(text, true, coords, props).read();
        assertNotNull(obj, text);
        return obj;
    }

    private static AstObject readAll(String text) throws IOException {
        return read(text, true, true);
    }

    private static SkyFrame icrs() {
        SkyFrame frame = new SkyFrame();
        frame.setSystem("ICRS");
        return frame;
    }

    /** A Circle of radius one degree about (10, 20) degrees. */
    private static Circle circle() {
        return new Circle(icrs(), 1, new double[] {10.0 * DD2R, 20.0 * DD2R}, new double[] {DD2R}, null);
    }

    private static NullRegion wholeSky() {
        NullRegion region = new NullRegion(icrs(), null);
        region.setNegated(true);
        return region;
    }

    // ------------------------------------------------------------------
    // C's tests
    /**
     * The Error of a time that is a limit is the half-width of its uncertainty, one day here. C, which
     * centres the uncertainty at the middle of the range of time, gives one that is not a number for
     * StartTime and refuses StopTime.
     */
    @Test
    void theErrorOfALimitInTimeIsKept() throws IOException {
        for (String text : new String[] {
            "StartTime TT 1996-01-01 unit d Error 1",
            "StopTime TT 1996-01-01 unit d Error 1",
            "StopTime TT 1996-01-01 Time 1995-01-01 unit d Error 1"
        }) {
            KeyMap all = (KeyMap) StcsCorpusTest.reader(text, true, true, true).read();
            for (String key : new String[] {"AREA", "COORDS"}) {
                Region region = (Region) all.mapGet0A(key);
                if (region != null) {
                    double[][] unc = region.getUnc(false).getRegionBounds();
                    assertEquals(1.0, 0.5 * (unc[1][0] - unc[0][0]), 1e-12, text + " " + key);
                }
            }
            MemoryStcsChan chan = new MemoryStcsChan();
            assertEquals(1, chan.write(all.mapGet0A("AREA")), text);
            String written = String.join(" ", chan.written);
            assertTrue(written.contains(" Error 86400"), written);
        }
    }

    // ------------------------------------------------------------------

    @Test
    void aCompoundRegionIsIndented() throws IOException {
        assertWrites(
                readAll(StcsCorpus.text("compound-with-time")),
                1,
                70,
                "TimeInterval TT geocenter 1996-01-01T00:00:00 1996-01-01T00:30:00",
                "   Time MJD 50814.0 Error 1.2 Resolution 0.8 PixSize 1024.0",
                "Union ICRS GEOCENTER (",
                "      Circle 180 10 20",
                "      Circle 190 10 20",
                "      Intersection (",
                "         Circle 120 -10 20",
                "         Difference (",
                "            Circle 130 -10 20",
                "            Circle 115 -10 10",
                "         )",
                "      )",
                "   )",
                "   Position 179.0 -11.5 Error 0.000889 0.000889 Resolution 0.001778",
                "   Size 0.000333 0.000278 PixSize 0.000083 0.000083",
                "Spectral BARYCENTER 1420.4 unit MHz Resolution 10.0",
                "RedshiftInterval BARYCENTER VELOCITY OPTICAL 200 2300 Redshift 300",
                "   Resolution 0.7 PixSize 0.3");
    }

    @Test
    void anEllipseIsSplitAtStcsLength() throws IOException {
        Circle unc = new Circle(icrs(), 1, new double[] {0.0, 1.3}, new double[] {0.01}, null);
        Ellipse ellipse =
                new Ellipse(icrs(), 1, new double[] {1.3, 0.5}, new double[] {0.3, 0.1}, new double[] {1.0}, unc);
        assertWrites(
                ellipse,
                1,
                60,
                "Ellipse ICRS TOPOCENTER 74.48451 28.64789 17.18873 5.729578",
                "   57.29578 Error 0.5729514 0.5726735");
    }

    @Test
    void everySubPhraseIsWritten() throws IOException {
        assertWrites(
                readAll(StcsCorpus.text("stcs-ex1")),
                1,
                60,
                "TimeInterval TT GEoCENTER 1996-01-01T00:00:00",
                "   1996-01-01T00:30:00 Time MJD 50814.0 Error 1.2",
                "   Resolution 0.8 PixSize 1024.0",
                "Circle ICRS GEOCENTER 179.0 -11.5 0.5 Position 179.0 -11.5",
                "   Error 0.000889 0.000889 Resolution 0.001778 Size 0.000333",
                "   0.000278 PixSize 0.000083 0.000083",
                "Spectral BARYCENTER 1420.4 unit MHz Resolution 10.0",
                "RedshiftInterval BARYCENTER VELOCITY OPTICAL 200 2300",
                "   Redshift 300 Resolution 0.7 PixSize 0.3");
    }

    @Test
    void aBoxAndAnIntervalAreWrittenAsAPositionInterval() throws IOException {
        double[] p1 = {10.0 * DD2R, 20.0 * DD2R};
        double[] p2 = {30.0 * DD2R, 40.0 * DD2R};
        for (Region region : new Region[] {new Box(icrs(), 1, p1, p2, null), new Interval(icrs(), p1, p2, null)}) {
            assertWrites(region, "PositionInterval ICRS TOPOCENTER 10 20 30 40");
        }
        Box back = assertInstanceOf(Box.class, read("PositionInterval ICRS TOPOCENTER 10 20 30 40", false, false));
        double[][] bounds = back.getRegionBounds();
        for (int i = 0; i < 2; i++) {
            assertEquals(p1[i], bounds[0][i], 1.0E-8 * p1[i]);
            assertEquals(p2[i], bounds[1][i], 1.0E-8 * p2[i]);
        }
    }

    @Test
    void theWholeSkyIsAllSky() throws IOException {
        for (AstObject region : new AstObject[] {read("AllSky ICRS", false, false), wholeSky()}) {
            MemoryStcsChan chan = writer(0);
            assertEquals(1, chan.write(region));
            assertEquals(Collections.singletonList("AllSky ICRS TOPOCENTER "), chan.written);
            assertEquals(Collections.emptyList(), chan.warningTexts());
        }
        assertWrites(read("AllSky fillfactor 0.5 ICRS", false, false), "AllSky fillfactor 0.5 ICRS TOPOCENTER");
        assertWrites(
                new CmpRegion(wholeSky(), circle(), CmpRegion.AST__OR),
                "Union ICRS TOPOCENTER ( AllSky Circle 10 20 1 )");
    }

    @Test
    void aNegatedRegionIsWrittenAsNot() throws IOException {
        Circle circle = circle();
        circle.setNegated(true);
        assertWrites(circle, "Not ICRS TOPOCENTER ( Circle 10 20 1 )");
    }

    @Test
    void whatStcsCannotDescribeIsRefused() throws IOException {
        assertRefuses(
                0,
                new NullRegion(icrs(), null),
                "The supplied NullRegion cannot be written out since STC-S does not support NullRegion regions.");
        double[] lbnd = {AstObject.AST__BAD, 20.0 * DD2R};
        double[] ubnd = {30.0 * DD2R, 40.0 * DD2R};
        assertRefuses(0, new Interval(icrs(), lbnd, ubnd, null), "Spatial axis 1 has an undefined lower limit.");
        assertRefuses(
                0,
                read(StcsCorpus.text("timeinterval-allsky"), false, false),
                "Spatial axis 1 has an undefined lower limit.",
                "Spatial axis 1 has an undefined upper limit.");
    }

    // ------------------------------------------------------------------
    // What may be written
    // ------------------------------------------------------------------

    @Test
    void anObjectThatIsNotARegionIsCountedAsWritten() throws IOException {
        assertRefuses(
                1,
                icrs(),
                "Failed to write out a SkyFrame through a StcsChan. The StcsChan class cannot be used to write out a"
                        + " SkyFrame.");
        String nothing = "The supplied KeyMap does not contains anything that can be written out through a StcsChan.";
        assertRefuses(1, new KeyMap(), nothing);
        KeyMap map = new KeyMap();
        map.mapPut0A("AREA", icrs(), null);
        assertRefuses(
                1,
                map,
                "The supplied KeyMap contains a SkyFrame called 'AREA'. But 'AREA' should be a Region (programming"
                        + " error).",
                nothing);
    }

    @Test
    void aWarningIsAnErrorIfStrict() {
        MemoryStcsChan chan = writer(0);
        chan.setStrict(true);
        AstException e = assertThrows(AstException.class, () -> chan.write(icrs()));
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertTrue(e.getMsgText().startsWith("astWrite(StcsChan): Failed to write out a SkyFrame"), e.getMessage());
    }

    @Test
    void whatIsWrittenIsNotChanged() throws IOException {
        Circle circle = circle();
        circle.setNegated(true);
        KeyMap all = (KeyMap) readAll(StcsCorpus.text("compound-with-time"));
        for (AstObject obj : new AstObject[] {circle, all, all.mapGet0A("PROPS")}) {
            String before = ChannelText.dump(obj);
            assertEquals(1, writer(0).write(obj));
            assertEquals(before, ChannelText.dump(obj));
        }
    }

    /** C clears KeyError in the KeyMap of the space sub-phrase and those in it. */
    @Test
    void keyErrorIsNotChanged() throws IOException {
        KeyMap props = (KeyMap) StcsCorpusTest.reader("Union ICRS ( Circle 1 2 3 Circle 4 5 6 )", false, false, true)
                .read();
        KeyMap space = (KeyMap) props.mapGet0A("SPACE_PROPS");
        KeyMap first = (KeyMap) space.mapGet0A("REGION1");
        space.clearKeyError();
        first.setKeyError(true);
        assertWrites(props, "Union ICRS ( Circle 1 2 3 Circle 4 5 6 )");
        assertTrue(first.getKeyError());
        assertFalse(space.testAttrib("keyerror"));
    }

    @Test
    void aStreamIsWritten() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StcsChan chan = new StcsChan(new ByteArrayInputStream(new byte[0]), out);
        assertEquals(1, chan.write(circle()));
        assertEquals("Circle ICRS TOPOCENTER 10 20 1 \n", new String(out.toByteArray(), StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------
    // Values
    // ------------------------------------------------------------------

    @Test
    void theAngleOfAnEllipseIsLessThanATurn() throws IOException {
        Ellipse ellipse = new Ellipse(
                icrs(), 1, new double[] {1.3, 0.5}, new double[] {0.3, 0.1}, new double[] {1.0E12 * DD2R}, null);
        assertWrites(ellipse, "Ellipse ICRS TOPOCENTER 74.48451 28.64789 17.18873 5.729578 279.9999");
    }

    private static Interval timeInterval(String format) {
        TimeFrame frame = new TimeFrame();
        frame.setSystem("MJD");
        frame.setTimeOrigin(50000.0);
        frame.setTimeScale("TT");
        if (format != null) {
            frame.setFormat(1, format);
        }
        return new Interval(frame, new double[] {0.5}, new double[] {1.0}, null);
    }

    @Test
    void timesAreWrittenAsAbsoluteTimes() throws IOException {
        assertWrites(timeInterval(null), "TimeInterval TT TOPOCENTER 1995-10-10T12:00:32.2 1995-10-11T00:00:32.2");
        // C writes 1858-11-17T12:00:00 1858-11-18T00:00:00, the times since the TimeOrigin; these are
        // the times it writes without the Format, to the second.
        assertWrites(timeInterval("iso.0T"), "TimeInterval TT TOPOCENTER 1995-10-10T12:00:32 1995-10-11T00:00:32");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Time TT TOPOCENTER JD 2450000",
                "Time TT TOPOCENTER MJD 50000",
                "Time TT TOPOCENTER JD 2450000.25",
                "Time TT TOPOCENTER MJD 50000.125"
            })
    void aJulianDateKeepsItsDecimalPlaces(String text) throws IOException {
        assertWrites(readAll(text), text);
    }

    @Test
    void aRedshiftWithoutADopplerDefinitionIsAWavelength() throws IOException {
        AstObject redshift = readAll("Redshift TOPOCENTER 0.5");
        MemoryStcsChan chan = writer(0);
        AstException e = assertThrows(AstException.class, () -> chan.write(redshift));
        assertEquals(AstException.AST__BADUN, e.getStatus());
        assertTrue(
                e.getMsgText()
                        .startsWith("astMatch(SpecFrame): Inappropriate units (km/s) specified for a wavelength axis."),
                e.getMessage());
        assertEquals(Collections.emptyList(), chan.written);
        assertWrites(
                readAll("Redshift TOPOCENTER 0.5 Resolution 0.1"),
                "Redshift TOPOCENTER VELOCITY OPTICAL -299787.45800039015 Resolution 0.1");
    }

    /** The last of several numbers is written with the format of the first, as in C. */
    @Test
    void theLastNumberHasTheFormatOfTheFirst() throws IOException {
        assertWrites(readAll("Circle ICRS 10.25 20.1e0 1"), "Circle ICRS TOPOCENTER 10.25 20.10 1");
        assertWrites(readAll("Circle ICRS 20.1e0 10.25 1"), "Circle ICRS TOPOCENTER 20.1 10.2 1");
    }

    /**
     * Units or a type that no System has give a warning, and nothing is written. C goes on to use the
     * System of the sub-phrase before, or crashes if there is none.
     */
    @Test
    void nothingIsWrittenOfUnitsWithoutASystem() throws IOException {
        KeyMap all = (KeyMap) readAll("Spectral TOPOCENTER 1420.4 unit MHz Resolution 10.0");
        KeyMap spectral = (KeyMap) ((KeyMap) all.mapGet0A("PROPS")).mapGet0A("SPECTRAL_PROPS");
        spectral.mapPut0C("UNIT", "furlong", null);
        assertRefuses(0, all, "Illegal STC-S units 'furlong' found in supplied KeyMap");
        assertRefuses(
                0,
                readAll("RedshiftInterval REDSHIFT RADIO 0.5 0.6 Resolution 0.1"),
                "Unsupported combination of DopplerDef='RADIO' and Type='REDSHIFT' found in supplied KeyMap");
    }
}
