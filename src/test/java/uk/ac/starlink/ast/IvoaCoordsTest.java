package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.internal.pal.Pal;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The readers of STC-X coordinate values: the tests of Rust {@code channel/xmlchan/ivoa/coords.rs},
 * and two that read corpus documents through {@code AstroCoordArea} with the values of their
 * {@code .native} files.
 *
 * <p>Expected values are those Rust's tests state: from the corpus's {@code .native}, {@code
 * .warnings} and {@code .error} files, whose lines each test's comment names, or worked out from the
 * C code where the comment says so. The documents are those of {@code ast_tester/fixtures/xml/ivoa/}
 * and {@code xml/rejected/} and those inline in Rust's tests.
 */
// The captured values are written as the .native files give them, with 17 significant digits, so
// that each can be found there.
@SuppressWarnings("FloatingPointLiteralPrecision")
class IvoaCoordsTest {

    private static final double BAD = AstObject.AST__BAD;

    /** Degrees to radians, as C's {@code AST__DD2R} gives it. */
    private static final double DD2R = 0.017453292519943295;

    private static XmlElement element(String text, String name) {
        return IvoaReaderTest.element(text, name);
    }

    private static String fixture(String name) {
        return IvoaReaderTest.fixture(name);
    }

    private static String inStc(String content) {
        return IvoaReaderTest.inStc(content);
    }

    /** The text of {@code ast_tester/fixtures/xml/rejected/<name>}. */
    private static String rejected(String name) {
        return Fixtures.read("xml/rejected/" + name);
    }

    /** The lines of {@code ast_tester/fixtures/xml/ivoa/<name>}. */
    private static List<String> lines(String name) {
        return Arrays.asList(fixture(name).split("\n"));
    }

    private static XmlChan chan() {
        return new XmlChan(null, null);
    }

    /** The defining points of {@code region} in its base Frame, each as an array of its axis values. */
    private static double[][] points(Region region) {
        double[][] ps = region.getPoints();
        int naxes = ps.length;
        int npoint = ps[0].length;
        double[][] result = new double[npoint][naxes];
        for (int i = 0; i < npoint; i++) {
            for (int j = 0; j < naxes; j++) {
                result[i][j] = ps[j][i];
            }
        }
        return result;
    }

    /** The Region {@code ancillary} holds under {@code key}. */
    private static Region regionAt(KeyMap ancillary, String key) {
        AstObject o = ancillary.mapGet0A(key);
        assertNotNull(o, "no " + key);
        return assertInstanceOf(Region.class, o);
    }

    /** The value a dump line {@code <name> = <value>} gives. */
    private static double nativeValue(String line) {
        String value = line.split("=", -1)[1];
        return Double.parseDouble(value.split("#", -1)[0].trim());
    }

    /** The bounds of {@code region}, its lower then its upper bound on each axis. */
    private static double[] bounds(Region region) {
        double[][] b = region.getRegionBounds();
        double[] out = new double[2 * b[0].length];
        for (int i = 0; i < b[0].length; i++) {
            out[i] = b[0][i];
            out[b[0].length + i] = b[1][i];
        }
        return out;
    }

    // teststc-eg1.native: the TimeFrame takes System "MJD" (line 62) and
    // TmOrg 51382.666666666664 (line 69) from the StartTime's ISOTime
    // 1999-07-23T16:00:00 (teststc-eg1.xml line 59), and the start is 0 from
    // that origin (X3 = 0 at line 113).
    @Test
    void eg1StartTimeSetsTheTimeOrigin() {
        XmlElement elem = element(fixture("teststc-eg1.xml"), "StartTime");
        XmlChan chan = chan();
        TimeFrame frm = new TimeFrame();
        frm.setUnit(1, "d");
        frm.setTimeScale("TT");
        double start = IvoaCoords.astronTimeReader(chan, elem, frm);
        assertEquals(0.0, start);
        assertEquals("MJD", frm.getSystem());
        assertEquals(51382.666666666664, frm.getTimeOriginValue());
        assertTrue(chan.warningTexts().isEmpty());
    }

    // Derived from C, not captured: 90 degrees from X is 0 radians from Y,
    // and 30 arcmin from Y is kept as it is in radians.
    @Test
    void posAngleReferenceAndUnits() {
        XmlChan chan = chan();
        XmlElement elem = element(inStc("<PosAngle>90</PosAngle>"), "PosAngle");
        assertEquals(0.0, IvoaCoords.posAngleReader(chan, elem));
        elem = element(inStc("<PosAngle unit=\"arcmin\" reference=\"north\">30</PosAngle>"), "PosAngle");
        assertEquals(30.0 * (DD2R / 60.0), IvoaCoords.posAngleReader(chan, elem));
        elem = element(inStc("<PosAngle reference=\"Z\">0</PosAngle>"), "PosAngle");
        assertEquals(0.0, IvoaCoords.posAngleReader(chan, elem));
        assertEquals(
                Collections.singletonList("astRead(XmlChan): Warning whilst reading a PosAngle element: contains "
                        + "unusable reference attribute \"Z\" (will assume \"Y\" instead)"),
                chan.warningTexts());
        XmlElement rad = element(inStc("<PosAngle unit=\"rad\">1</PosAngle>"), "PosAngle");
        AstException err = assertThrows(AstException.class, () -> IvoaCoords.posAngleReader(chan, rad));
        assertEquals(
                "astRead(XmlChan): Failed to read <PosAngle unit=\"rad\"> element: contains unusable angle units "
                        + "\"rad\"",
                err.getMsgText());
    }

    // teststc-eg1.native, the AstroCoords KeyMap (lines 217-333): the Name
    // vector "Position", "Position", "Time", "Energy" (lines 258-261) and
    // the Error, Resolution and Size Boxes (keys 1, 3 and 4), no PixSize or
    // Value. The dump holds the Regions only after they are moved to the
    // area's centre, which eg1AncillaryRegionsAreRecentredOnTheArea pins;
    // before that, derived from the C code, the Error Box is centred on the
    // origin with half-widths of 0.5 arcsec on the sky, 0.00005 s as days
    // and, from the Error of 0.1 keV, 0.05 keV, to the rounding of
    // simplifying the Prism of the three into a Box. The warnings are those
    // of teststc-eg1.warnings, in its order.
    @Test
    void eg1AstroCoordsKeyMapHasTheAxisNamesAndAncillaryRegions() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(doc, "AstroCoordSystem"));
        Region[] uncs = new Region[4];
        KeyMap[] ancs = new KeyMap[1];
        assertTrue(IvoaCoords.astroCoordsReader(chan, element(doc, "AstroCoords"), frm, uncs, ancs));
        assertNotNull(uncs[0]);
        assertNotNull(uncs[1]);
        assertNotNull(uncs[2]);
        assertNull(uncs[3]);
        KeyMap ancillary = ancs[0];
        assertNotNull(ancillary, "ancillary KeyMap");
        assertArrayEquals(
                new String[] {"Position", "Position", "Time", "Energy"}, ancillary.mapGet1C(Stc.AST__STCNAME, 100));
        for (String key : new String[] {Stc.AST__STCERROR, Stc.AST__STCRES, Stc.AST__STCSIZE}) {
            assertTrue(ancillary.mapHasKey(key), key);
        }
        for (String key : new String[] {Stc.AST__STCPIXSZ, Stc.AST__STCVALUE}) {
            assertFalse(ancillary.mapHasKey(key), key);
        }
        Region error = regionAt(ancillary, Stc.AST__STCERROR);
        assertInstanceOf(Box.class, error);
        double sky = 0.5 * DD2R / 3600.0;
        double[][] expected = {{0.0, 0.0, 0.0, 0.0}, {sky, sky, 0.00005 / 86400.0, 0.05}};
        double[][] got = points(error);
        assertEquals(2, got.length);
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 4; j++) {
                double w = expected[i][j];
                assertTrue(Math.abs(got[i][j] - w) <= 1e-12 * Math.max(Math.abs(w), 1e-6), Arrays.deepToString(got));
            }
        }
        assertEquals(lines("teststc-eg1.warnings"), chan.warningTexts());
    }

    // teststc-eg1.native: moved to the centre of the area's Interval, the
    // Error Box of the AstroCoords KeyMap is centred at 5.06 keV, between
    // the area's 0.12 and 10, with the corner of lines 244-251.
    @Test
    void eg1AncillaryRegionsAreRecentredOnTheArea() {
        String doc = fixture("teststc-eg1.xml");
        List<String> nat = lines("teststc-eg1.native");
        XmlChan chan = chan();
        Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(doc, "AstroCoordSystem"));
        Region[] uncs = new Region[4];
        KeyMap[] ancs = new KeyMap[1];
        IvoaCoords.astroCoordsReader(chan, element(doc, "AstroCoords"), frm, uncs, ancs);
        assertNotNull(ancs[0], "ancillary KeyMap");
        Region region = IvoaCoordArea.astroCoordAreaReader(chan, element(doc, "AstroCoordArea"), frm, uncs, ancs);
        IvoaCoords.reCentreAnc(region, ancs);
        Region error = regionAt(ancs[0], Stc.AST__STCERROR);
        double[] x = new double[8];
        for (int i = 0; i < 8; i++) {
            x[i] = nativeValue(nat.get(243 + i));
        }
        double[][] got = points(error);
        assertEquals(2, got.length, "teststc-eg1.native lines 244-251");
        assertArrayEquals(Arrays.copyOfRange(x, 0, 4), got[0], "teststc-eg1.native lines 244-247");
        assertArrayEquals(Arrays.copyOfRange(x, 4, 8), got[1], "teststc-eg1.native lines 248-251");
    }

    // Not one of Rust's tests: teststc-eg1.native, the uncertainty of the
    // area's Interval (lines 117-212), made from the Error Regions of the
    // AstroCoords given to the area's intervals: its TimeFrame has the
    // TimeOrigin 51382.666666666664 (line 181) the area's StartTime gives
    // the time Frame, and its points are those of lines 202-209.
    @Test
    void eg1AreaUncertaintyTakesTheTimeOrigin() {
        String doc = fixture("teststc-eg1.xml");
        List<String> nat = lines("teststc-eg1.native");
        XmlChan chan = chan();
        Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(doc, "AstroCoordSystem"));
        Region[] uncs = new Region[4];
        KeyMap[] ancs = new KeyMap[1];
        IvoaCoords.astroCoordsReader(chan, element(doc, "AstroCoords"), frm, uncs, ancs);
        Region region = IvoaCoordArea.astroCoordAreaReader(chan, element(doc, "AstroCoordArea"), frm, uncs, ancs);
        assertInstanceOf(Interval.class, region);
        Region unc = region.getUncFrm(FrameSet.AST__BASE);
        assertInstanceOf(Box.class, unc);
        TimeFrame time = assertInstanceOf(TimeFrame.class, unc.regFrame().primaryFrame(3, new int[1]));
        assertTrue(time.testTimeOrigin());
        assertEquals(nativeValue(nat.get(180)), time.getTimeOriginValue(), "teststc-eg1.native line 181");
        double[] x = new double[8];
        for (int i = 0; i < 8; i++) {
            x[i] = nativeValue(nat.get(201 + i));
        }
        double[][] got = points(unc);
        assertArrayEquals(Arrays.copyOfRange(x, 0, 4), got[0], "teststc-eg1.native lines 202-205");
        assertArrayEquals(Arrays.copyOfRange(x, 4, 8), got[1], "teststc-eg1.native lines 206-209");
    }

    // Not one of Rust's tests: teststc-eg3.xml lines 105-108, a
    // SpectralInterval of the one wavelength 5000 Angstrom, gives the
    // redshift Frame the rest frequency 599584916000000 Hz
    // (teststc-eg3.native line 106). The first AstroCoords (lines 50-62)
    // names the sky and redshift axes (lines 158-162) and gives no values,
    // its references being ignored with the warnings of lines 3-7 of
    // teststc-eg3.warnings; lines 2-9 are the warnings of the three readers,
    // the first and last two those of the ET time scales.
    @Test
    void eg3SpectralValueIsTheRestFrequencyOfTheRedshiftFrame() {
        String doc = fixture("teststc-eg3.xml");
        List<String> nat = lines("teststc-eg3.native");
        XmlChan chan = chan();
        Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(doc, "AstroCoordSystem"));
        Region[] uncs = new Region[4];
        KeyMap[] ancs = new KeyMap[1];
        assertFalse(IvoaCoords.astroCoordsReader(chan, element(doc, "AstroCoords"), frm, uncs, ancs));
        assertNotNull(ancs[0], "ancillary KeyMap");
        assertArrayEquals(
                new String[] {"RA,Dec", "RA,Dec", "", "", "Vrad(barycenter)"}, ancs[0].mapGet1C(Stc.AST__STCNAME, 100));
        Region region = IvoaCoordArea.astroCoordAreaReader(chan, element(doc, "AstroCoordArea"), frm, uncs, ancs);
        IvoaCoords.reCentreAnc(region, ancs);
        SpecFrame red = assertInstanceOf(SpecFrame.class, frm.primaryFrame(5, new int[1]));
        assertTrue(red.testRestFreq());
        assertEquals(nativeValue(nat.get(105)), red.restFreqValue(), "teststc-eg3.native line 106");
        List<String> warnings = lines("teststc-eg3.warnings");
        assertEquals(warnings.subList(1, 9), chan.warningTexts());
    }

    // teststc-eg1.native line 1 of teststc-eg1.warnings: of the two Size2
    // elements (teststc-eg1.xml lines 40-45) the first, 1000 arcsec, gives
    // the Size Box, of half-width 500 arcsec, and the second is warned of.
    // The Error2 of 1 arcsec is the uncertainty, a Box of half-width 0.5
    // arcsec. Both half-widths are derived from the C code: the dump holds
    // them only mapped into the area's Frame.
    @Test
    void eg1Position2dWithTwoSizesUsesTheFirstAndWarns() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        XmlElement el = IvoaCoords.makePos2d(chan, element(doc, "Position2D"));
        double[] pos = new double[2];
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.position2dReader(chan, el, frm, pos, ancillary);
        assertArrayEquals(new double[] {BAD, BAD}, pos);
        assertEquals("Position", ancillary[0].mapGet0C(Stc.AST__STCNAME));
        assertInstanceOf(Box.class, unc);
        assertNear(points(unc)[1], 0.5 * DD2R / 3600.0);
        Region size = regionAt(ancillary[0], Stc.AST__STCSIZE);
        assertNear(points(size)[1], 500.0 * DD2R / 3600.0);
        assertFalse(ancillary[0].mapHasKey(Stc.AST__STCVALUE));
        assertEquals(Collections.singletonList(lines("teststc-eg1.warnings").get(0)), chan.warningTexts());
    }

    /** Asserts that each of {@code got} is {@code want} to a relative 1e-15. */
    private static void assertNear(double[] got, double want) {
        for (double g : got) {
            assertTrue(Math.abs((g - want) / want) < 1e-15, Arrays.toString(got));
        }
    }

    // jniast-m81kpno.xml lines 46-53: the one Time element with a
    // TimeInstant, an ISOTime of 2004-07-15T08:23:56 TT with unit="s".
    // jniast-m81kpno.native: the TimeFrame takes the Unit "s" (line 66) and
    // TmOrg 53201.349953703699 (line 70), the value is 0 from that origin
    // (X3 of the Value PointList, line 432), and the Epoch it gives is the
    // Julian epoch 2004.5362079498975 (line 27).
    @Test
    void m81TimeIsoToMjd() {
        String doc = fixture("jniast-m81kpno.xml");
        List<String> nat = lines("jniast-m81kpno.native");
        XmlChan chan = chan();
        TimeFrame frm = IvoaFrames.timeFrameReader(chan, element(doc, "TimeFrame"));
        double[] epoch = new double[1];
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.timeReader(chan, element(doc, "Time"), frm, epoch, ancillary);
        assertNull(unc);
        assertEquals("s", frm.getUnit(1));
        assertEquals(nativeValue(nat.get(69)), frm.getTimeOriginValue());
        assertEquals(nativeValue(nat.get(26)), Pal.epj(epoch[0]));
        Region value = regionAt(ancillary[0], Stc.AST__STCVALUE);
        assertArrayEquals(new double[][] {{0.0}, {0.0}}, points(value));
        assertTrue(ancillary[0].mapHasKey(Stc.AST__STCPIXSZ));
        assertEquals("Time", ancillary[0].mapGet0C(Stc.AST__STCNAME));
        assertTrue(chan.warningTexts().isEmpty());
    }

    // Derived from the C code, not captured: TimeReader takes the Title of
    // the TimeFrame with the protected astGetTitle (:11432), which keeps
    // the graphical escape sequences, and gives it to the Regions it makes.
    @Test
    void theTitleOfATimeRegionKeepsItsEscapeSequences() {
        String doc = fixture("jniast-m81kpno.xml").replace("<Name>Time</Name>", "<Name>T%^50+2</Name>");
        XmlChan chan = chan();
        TimeFrame frm = IvoaFrames.timeFrameReader(chan, element(doc, "TimeFrame"));
        KeyMap[] ancillary = new KeyMap[1];
        IvoaCoords.timeReader(chan, element(doc, "Time"), frm, new double[1], ancillary);
        Region value = regionAt(ancillary[0], Stc.AST__STCVALUE);
        assertEquals("T%^50+2", value.getRegionFrame().rawTitle());
    }

    // teststc-eg2.xml lines 79-82: a StartTime of JDTime 2440000.
    // teststc-eg2.native: the TimeFrame takes System "JD" (line 69) and
    // TmOrg 2440000 (line 76), and the start is 0 from that origin.
    @Test
    void aJdTimeFromTheRowThatHoldsOne() {
        String doc = fixture("teststc-eg2.xml");
        List<String> nat = lines("teststc-eg2.native");
        XmlChan chan = chan();
        TimeFrame frm = IvoaFrames.timeFrameReader(chan, element(doc, "TimeFrame"));
        double start = IvoaCoords.astronTimeReader(chan, element(doc, "StartTime"), frm);
        assertEquals(0.0, start);
        assertTrue(nat.get(68).contains("System = \"JD\""));
        assertEquals("JD", frm.getSystem());
        assertEquals(nativeValue(nat.get(75)), frm.getTimeOriginValue());
    }

    // Derived from the C code, not captured: an MJDTime of 51544.5 is the
    // TimeOrigin of a TimeFrame with none, a TimeOffset of 12 in hours is
    // 12 in the hours the TimeFrame then takes, and a time with no offset
    // is 0 from the origin.
    @Test
    void ungatedAstronTimeMjdAndOffsetForms() {
        XmlChan chan = chan();
        String text =
                inStc("<StartTime><MJDTime>51544.5</MJDTime>" + "<TimeOffset unit=\"h\">12</TimeOffset></StartTime>");
        TimeFrame frm = new TimeFrame();
        frm.setTimeScale("TT");
        double t = IvoaCoords.astronTimeReader(chan, element(text, "StartTime"), frm);
        assertEquals(12.0, t);
        assertEquals("MJD", frm.getSystem());
        assertEquals(51544.5, frm.getTimeOriginValue());
        assertEquals("h", frm.getUnit(1));

        text = inStc("<StopTime><MJDTime>51545</MJDTime></StopTime>");
        TimeFrame frm2 = new TimeFrame();
        t = IvoaCoords.astronTimeReader(chan, element(text, "StopTime"), frm2);
        assertEquals(0.0, t);
        assertEquals(51545.0, frm2.getTimeOriginValue());
        assertTrue(chan.warningTexts().isEmpty());
    }

    // teststc-eg2.xml lines 58-62: the Redshift holds a ValueRef and an
    // ErrorRef, which are ignored with the warnings of lines 6 and 7 of
    // teststc-eg2.warnings, so it gives no value and no uncertainty; the
    // name is "Vrad(barycenter)" (teststc-eg2.native line 161), and the
    // optical velocity Frame (line 99) takes the units "km/s" (line 102).
    @Test
    void eg2RedshiftValue() {
        String doc = fixture("teststc-eg2.xml");
        List<String> nat = lines("teststc-eg2.native");
        XmlChan chan = chan();
        SpecFrame frm = IvoaFrames.redshiftFrameReader(chan, element(doc, "RedshiftFrame"));
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.redshiftReader(chan, element(doc, "Redshift"), frm, ancillary);
        assertNull(unc);
        assertFalse(ancillary[0].mapHasKey(Stc.AST__STCVALUE));
        assertFalse(ancillary[0].mapHasKey(Stc.AST__STCERROR));
        assertTrue(nat.get(160).contains("\"Vrad(barycenter)\""));
        assertEquals("Vrad(barycenter)", ancillary[0].mapGet0C(Stc.AST__STCNAME));
        assertTrue(nat.get(98).contains("System = \"VOPT\""));
        assertEquals("VOPT", frm.getSystem());
        assertTrue(nat.get(101).contains("Unit = \"km/s\""));
        assertEquals("km/s", frm.getUnit(1));
        assertEquals(lines("teststc-eg2.warnings").subList(5, 7), chan.warningTexts());
    }

    // Derived from the C code, not captured: in an optical velocity Frame
    // a Redshift in km/s keeps the optical System, the Value of 300 is an
    // Interval at 300 km/s, and the Error of 10 an Interval of 5 either
    // side of zero, which is the uncertainty.
    @Test
    void redshiftValueAndErrorFromTheCCode() {
        XmlChan chan = chan();
        String text = inStc("<RedshiftFrame><DopplerDefinition>OPTICAL</DopplerDefinition><BARYCENTER/>"
                + "</RedshiftFrame><Redshift unit=\"km\" vel_time_unit=\"s\"><Name>z</Name>"
                + "<Value>300</Value><Error>10</Error></Redshift>");
        SpecFrame frm = IvoaFrames.redshiftFrameReader(chan, element(text, "RedshiftFrame"));
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.redshiftReader(chan, element(text, "Redshift"), frm, ancillary);
        assertEquals("VOPT", frm.getSystem());
        assertEquals("km/s", frm.getUnit(1));
        Region value = regionAt(ancillary[0], Stc.AST__STCVALUE);
        assertArrayEquals(new double[] {300.0, 300.0}, bounds(value));
        assertNotNull(unc, "an uncertainty");
        assertArrayEquals(new double[] {-5.0, 5.0}, bounds(unc));
        assertTrue(chan.warningTexts().isEmpty());
    }

    // teststc-eg1.xml lines 47-54: the Spectral in keV gives the SpecFrame,
    // which has no System, the System "ENER" and Unit "keV"
    // (teststc-eg1.native lines 76 and 79); the Error of 0.1 is the
    // uncertainty, 0.05 either side of zero, the first Resolution and Size
    // are used, and the second of each is warned of (teststc-eg1.warnings
    // lines 4 and 5). There is no Value, so no rest frequency.
    @Test
    void eg1SpectralValueWithUnit() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        SpecFrame frm = IvoaFrames.spectralFrameReader(chan, element(doc, "SpectralFrame"));
        double[] rf = new double[1];
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.spectralReader(chan, element(doc, "Spectral"), frm, rf, ancillary);
        assertEquals(BAD, rf[0]);
        assertEquals("ENER", frm.getSystem());
        assertEquals("keV", frm.getUnit(1));
        assertNotNull(unc, "an uncertainty");
        assertArrayEquals(new double[] {-0.05, 0.05}, bounds(unc));
        assertArrayEquals(new double[] {-0.01, 0.01}, bounds(regionAt(ancillary[0], Stc.AST__STCRES)));
        assertArrayEquals(new double[] {-1.0, 1.0}, bounds(regionAt(ancillary[0], Stc.AST__STCSIZE)));
        assertFalse(ancillary[0].mapHasKey(Stc.AST__STCVALUE));
        assertEquals("Energy", ancillary[0].mapGet0C(Stc.AST__STCNAME));
        assertEquals(lines("teststc-eg1.warnings").subList(3, 5), chan.warningTexts());
    }

    // jniast-m81kpno.xml lines 67-72: a Spectral Value of 4600 Angstrom is
    // an Interval at 4600 (X4 of the Value PointList, jniast-m81kpno.native
    // line 433). Derived from the C code, not captured: the rest frequency
    // is the speed of light over 4600 Angstrom, in Hz.
    @Test
    void aSpectralValueGivesTheRestFrequencyInHz() {
        String doc = fixture("jniast-m81kpno.xml");
        List<String> nat = lines("jniast-m81kpno.native");
        XmlChan chan = chan();
        SpecFrame frm = IvoaFrames.spectralFrameReader(chan, element(doc, "SpectralFrame"));
        double[] rf = new double[1];
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.spectralReader(chan, element(doc, "Spectral"), frm, rf, ancillary);
        assertNull(unc);
        double v = nativeValue(nat.get(432));
        assertArrayEquals(new double[] {v, v}, bounds(regionAt(ancillary[0], Stc.AST__STCVALUE)));
        double expected = 299792458.0 / 4600.0e-10;
        assertTrue(Math.abs((rf[0] - expected) / expected) < 1e-15, Double.toString(rf[0]));
    }

    // jniast-m81kpno.xml lines 21-24: the Position3D of the observatory, in
    // "deg deg m", becomes a Position2D in "deg deg" holding its Name and
    // the first two values of its Value3, each formatted with 17 digits.
    // Read in the geodetic SkyFrame, the value is the position of
    // jniast-m81kpno.native lines 504-505.
    @Test
    void aPosition3dBecomesAPosition2d() {
        String doc = fixture("jniast-m81kpno.xml");
        List<String> nat = lines("jniast-m81kpno.native");
        XmlChan chan = chan();
        XmlElement el = IvoaCoords.makePos2d(chan, element(doc, "Position3D"));
        assertEquals("Position2D", el.name);
        assertEquals("deg deg", el.attribute("unit"));
        List<String> texts = new ArrayList<>();
        for (XmlElement c : el.childElements()) {
            texts.add(c.name + "=" + c.text());
        }
        assertEquals(Arrays.asList("Name=LongLatElev", "Value2=248.40559999999999 31.958600000000001"), texts);
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        double[] pos = new double[2];
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.position2dReader(chan, el, frm, pos, ancillary);
        assertNull(unc);
        double[] expected = {nativeValue(nat.get(503)), nativeValue(nat.get(504))};
        assertArrayEquals(expected, pos);
        Region value = regionAt(ancillary[0], Stc.AST__STCVALUE);
        assertInstanceOf(PointList.class, value);
        assertArrayEquals(new double[][] {expected}, points(value));
    }

    // rejected/stc-long-time.error: the StartTime's ISOTime of 300
    // characters is not a time C can read, and the message holds the text
    // cut to its 200-byte buffer.
    @Test
    void aTimeOf300CharactersFailsAsBadin() {
        String doc = rejected("stc-long-time.xml");
        String[] expected = rejected("stc-long-time.error").split("\n", -1);
        XmlChan chan = chan();
        TimeFrame frm = IvoaFrames.timeFrameReader(chan, element(doc, "TimeFrame"));
        XmlElement start = element(doc, "StartTime");
        AstException err = assertThrows(AstException.class, () -> IvoaCoords.astronTimeReader(chan, start, frm));
        assertEquals("AST__BADIN", expected[0]);
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals(expected[1], err.getMsgText());
    }

    // rejected/stc-long-unit.error: the Spectral unit of 300 characters
    // names no spectral system, and the message holds the opening tag cut
    // as C cuts it and the unit cut to its 200-byte buffer.
    @Test
    void aSpectralUnitOf300CharactersFailsAsBadin() {
        String doc = rejected("stc-long-unit.xml");
        String[] expected = rejected("stc-long-unit.error").split("\n", -1);
        XmlChan chan = chan();
        SpecFrame frm = IvoaFrames.spectralFrameReader(chan, element(doc, "SpectralFrame"));
        XmlElement spectral = element(doc, "Spectral");
        AstException err = assertThrows(
                AstException.class, () -> IvoaCoords.spectralReader(chan, spectral, frm, new double[1], new KeyMap[1]));
        assertEquals("AST__BADIN", expected[0]);
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals(expected[1], err.getMsgText());
    }

    // Derived from the C code, not captured: a Size2PA is an Ellipse of half
    // its sizes, at the angle of its PosAngle measured from the first axis,
    // 90 degrees from the second.
    @Test
    void aSize2paIsAnEllipse() {
        XmlChan chan = chan();
        String text = inStc("<Position2D unit=\"deg\"><Name>P</Name><Size2PA><Size>2 1</Size>"
                + "<PosAngle>0</PosAngle></Size2PA></Position2D>");
        SkyFrame frm = new SkyFrame();
        frm.setSystem("ICRS");
        XmlElement el = IvoaCoords.makePos2d(chan, element(text, "Position2D"));
        KeyMap[] ancillary = new KeyMap[1];
        Region unc = IvoaCoords.position2dReader(chan, el, frm, new double[2], ancillary);
        assertNull(unc);
        Ellipse ellipse = assertInstanceOf(Ellipse.class, regionAt(ancillary[0], Stc.AST__STCSIZE));
        double[] pars = ellipse.baseEllipsePars();
        assertTrue(Math.abs(pars[2] - DD2R) < 1e-15 && Math.abs(pars[3] - 0.5 * DD2R) < 1e-15, Arrays.toString(pars));
        assertTrue(Math.abs(pars[4] - Math.PI / 2) < 1e-15, Arrays.toString(pars));
    }

    // C dereferences the missing PosAngle of an Error2PA; the port fails as
    // the scan of a required element fails (Rust's
    // docs/issues/c-library-quirks.md).
    @Test
    void anError2paWithoutAPosAngleFails() {
        XmlChan chan = chan();
        XmlElement elem = element(inStc("<Error2PA><Size>1 1</Size></Error2PA>"), "Error2PA");
        double[] hw = {BAD, BAD};
        AstException err = assertThrows(AstException.class, () -> IvoaCoords.error2paReader(chan, elem, hw));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals(
                "astRead(XmlChan): Failed to read <Error2PA> element: contains 0 <PosAngle> elements but at least 1 "
                        + "is needed",
                err.getMsgText());
        assertArrayEquals(new double[] {1.0, 1.0}, hw);
    }

    // C passes the NULL value of a Name holding no character data to
    // strlen; the port stores no name for it (Rust's
    // docs/issues/c-library-quirks.md).
    @Test
    void aNameWithNoCharacterDataGivesNoName() {
        XmlChan chan = chan();
        String text = inStc("<Position2D unit=\"deg\"><Name/><Size2>2 2</Size2></Position2D>");
        SkyFrame frm = new SkyFrame();
        frm.setSystem("ICRS");
        XmlElement el = IvoaCoords.makePos2d(chan, element(text, "Position2D"));
        KeyMap[] ancillary = new KeyMap[1];
        IvoaCoords.position2dReader(chan, el, frm, new double[2], ancillary);
        assertFalse(ancillary[0].mapHasKey(Stc.AST__STCNAME));
        assertTrue(ancillary[0].mapHasKey(Stc.AST__STCSIZE));
    }

    // An Error2 of one value leaves the second half-width bad, where C reads
    // an unset value, so its Box cannot be made (Rust's
    // docs/issues/c-library-quirks.md). The message is C's astInitBox one.
    @Test
    void anError2OfOneValueFails() {
        XmlChan chan = chan();
        SkyFrame frm = new SkyFrame();
        frm.setSystem("ICRS");
        String text = inStc("<Position2D unit=\"deg\"><Name>P</Name><Error2>2</Error2></Position2D>");
        XmlElement el = IvoaCoords.makePos2d(chan, element(text, "Position2D"));
        AstException err = assertThrows(
                AstException.class, () -> IvoaCoords.position2dReader(chan, el, frm, new double[2], new KeyMap[1]));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals("astInitBox(Box): The value of axis 2 is undefined at point 2 of the box.", err.getMsgText());
    }

    // C reads the unset position when there is no Position2D, for the
    // reference position of the spectral Frame; the port gives it none
    // (Rust's docs/issues/c-library-quirks.md). Derived from the C code, not
    // captured: a Time value is the Epoch of the Frame and its components.
    @Test
    void aSpectralAxisWithNoPosition2dGetsNoReferencePosition() {
        XmlChan chan = chan();
        String text = inStc("<AstroCoordSystem><TimeFrame><Name>T</Name><TimeScale>TT</TimeScale>"
                + "<TOPOCENTER/></TimeFrame><SpaceFrame><Name>S</Name><ICRS/><TOPOCENTER/>"
                + "<SPHERICAL coord_naxes=\"2\"/></SpaceFrame><SpectralFrame><Name>E</Name>"
                + "<TOPOCENTER/></SpectralFrame></AstroCoordSystem>"
                + "<AstroCoords><Time unit=\"d\"><Name>T</Name><TimeInstant><MJDTime>51544.5"
                + "</MJDTime></TimeInstant></Time><Spectral unit=\"keV\"><Name>E</Name>"
                + "<Value>1</Value></Spectral></AstroCoords>");
        Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(text, "AstroCoordSystem"));
        Region[] uncs = new Region[4];
        KeyMap[] ancs = new KeyMap[1];
        assertFalse(IvoaCoords.astroCoordsReader(chan, element(text, "AstroCoords"), frm, uncs, ancs));
        KeyMap ancillary = ancs[0];
        assertNotNull(ancillary, "ancillary KeyMap");
        assertArrayEquals(new String[] {"", "", "T", "E"}, ancillary.mapGet1C(Stc.AST__STCNAME, 100));
        assertTrue(ancillary.mapHasKey(Stc.AST__STCVALUE));
        SpecFrame spec = assertInstanceOf(SpecFrame.class, frm.primaryFrame(4, new int[1]));
        assertFalse(spec.testRefRA());
        assertFalse(spec.testRefDec());
        TimeFrame time = assertInstanceOf(TimeFrame.class, frm.primaryFrame(3, new int[1]));
        double mjd = IvoaCoords.makeMjd(time, 0.0);
        assertEquals(mjd, frm.getEpochMjd());
        assertEquals(mjd, spec.getEpochMjd());
    }

    // C names the axis in the System and TimeOrigin it gives an ancillary
    // Region; a TimeFrame that is not part of a CmpFrame takes them without
    // the axis index (frame.c SetAttrib :10709, TestAttrib :11833).
    @Test
    void aLoneTimeFrameTakesTheSystemAndTimeOrigin() {
        TimeFrame areaFrm = new TimeFrame();
        areaFrm.setSystem("MJD");
        areaFrm.setTimeOrigin(51544.0);
        Region region = new Interval(areaFrm, new double[] {1.0}, new double[] {3.0}, null);
        TimeFrame ancFrm = new TimeFrame();
        Region error = new Interval(ancFrm, new double[] {-0.5}, new double[] {0.5}, null);
        KeyMap ancillary = new KeyMap();
        ancillary.mapPut0A(Stc.AST__STCERROR, error, null);
        KeyMap[] ancs = {ancillary};
        IvoaCoords.reCentreAnc(region, ancs);
        Region got = regionAt(ancs[0], Stc.AST__STCERROR);
        TimeFrame time = assertInstanceOf(TimeFrame.class, got.regFrame());
        assertTrue(time.testSystem() && time.testTimeOrigin());
        assertEquals(51544.0, time.getTimeOriginValue());
        assertArrayEquals(new double[] {1.5, 2.5}, bounds(got));
    }
}
