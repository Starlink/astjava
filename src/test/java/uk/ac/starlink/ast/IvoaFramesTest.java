package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.internal.pal.Pal;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The readers of the STC-X coordinate system: the tests of Rust {@code
 * channel/xmlchan/ivoa/frames.rs}.
 *
 * <p>Expected values are those Rust's tests state, from the corpus's {@code .native}, {@code
 * .warnings} and {@code .error} files, whose lines each test's comment names; the documents are
 * those of {@code ast_tester/fixtures/xml/ivoa/} and {@code xml/rejected/} and the one inline in
 * Rust's test.
 */
class IvoaFramesTest {

    private static XmlElement element(String text, String name) {
        return IvoaReaderTest.element(text, name);
    }

    private static String fixture(String name) {
        return IvoaReaderTest.fixture(name);
    }

    /** The lines of {@code ast_tester/fixtures/xml/ivoa/<name>}. */
    private static List<String> lines(String name) {
        return Arrays.asList(fixture(name).split("\n", -1));
    }

    /** The text of {@code ast_tester/fixtures/xml/rejected/<name>}. */
    private static String rejected(String name) {
        return Fixtures.read("xml/rejected/" + name);
    }

    private static XmlChan chan() {
        return new XmlChan(null, null);
    }

    // teststc-eg1.native, the TimeFrame (FrameB of the inner CmpFrame):
    // Title "Time" at line 59, Unit "d" at line 65, TmScl "TT" at line 68.
    @Test
    void eg1TimeFrameIsTt() {
        XmlElement elem = element(fixture("teststc-eg1.xml"), "TimeFrame");
        XmlChan chan = chan();
        TimeFrame frame = IvoaFrames.timeFrameReader(chan, elem);
        assertEquals("TT", frame.getTimeScale());
        assertEquals("Time", frame.getTitle());
        assertEquals("d", frame.getUnit(1));
        // The System is left to the AstronTime reader.
        assertFalse(frame.testSystem());
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg1.native, the SkyFrame (FrameA of the inner CmpFrame):
    // Title "Space" at line 45, Naxes 2 at line 46, System "ICRS" at line 48.
    @Test
    void eg1SpaceFrameIsIcrsSpherical() {
        XmlElement elem = element(fixture("teststc-eg1.xml"), "SpaceFrame");
        XmlChan chan = chan();
        SkyFrame frame = IvoaFrames.spaceFrameReader(chan, elem);
        assertEquals("ICRS", frame.getSystem());
        assertEquals(2, frame.getNaxes());
        assertEquals("Space", frame.getTitle());
        assertFalse(frame.testDomain());
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg2.native, the SkyFrame of the first AstroCoordSystem:
    // Title "PosEq" at line 52, System "FK4" at line 55, Eqnox 1950
    // (Besselian) at line 63; the document gives `<Equinox>B1950.0`.
    @Test
    void eg2SpaceFrameIsFk4WithItsEquinox() {
        XmlElement elem = element(fixture("teststc-eg2.xml"), "SpaceFrame");
        XmlChan chan = chan();
        SkyFrame frame = IvoaFrames.spaceFrameReader(chan, elem);
        assertEquals("FK4", frame.getSystem());
        assertEquals(Pal.epb2d(1950.0), frame.getEquinoxMjd());
        assertEquals("PosEq", frame.getTitle());
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg1.native, the SpecFrame (FrameB of the outer CmpFrame):
    // SoR "Topocentric" at line 82; its System "ENER" at line 76 and Unit
    // "keV" at line 79 come from `<crd:Spectral unit="keV">` through
    // SpecSys. The Title is the document's `<Name>Energy</Name>`.
    @Test
    void eg1SpectralFrameSystemAndUnit() {
        String text = fixture("teststc-eg1.xml");
        XmlElement elem = element(text, "SpectralFrame");
        XmlChan chan = chan();
        SpecFrame frame = IvoaFrames.spectralFrameReader(chan, elem);
        assertEquals("Topocentric", frame.getStdOfRest());
        assertEquals("Energy", frame.getTitle());
        assertFalse(frame.testSystem());
        XmlElement spectral = element(text, "Spectral");
        String unit = spectral.attribute("unit");
        assertEquals("keV", unit);
        assertEquals("ENER", IvoaFrames.specSys(chan, spectral, unit));
        AstException err = assertThrows(AstException.class, () -> IvoaFrames.specSys(chan, spectral, "deg"));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertTrue(err.getMsgText().endsWith("element: contains unsupported spectral units \"deg\""), err.getMsgText());
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg2.native, the SpecFrame of the RedshiftFrame (FrameB of the
    // outer CmpFrame): Title "DopplerVelocity" at line 95, Domain
    // "REDSHIFT" at line 97, System "VOPT" at line 99, Unit "km/s" at line
    // 102, SoR "Barycentric" at line 105. The unit comes from
    // `<crd:Redshift unit="km" vel_time_unit="s">` through RedshiftSys.
    @Test
    void eg2RedshiftFrameDopplerDefinition() {
        String text = fixture("teststc-eg2.xml");
        XmlElement elem = element(text, "RedshiftFrame");
        XmlChan chan = chan();
        SpecFrame frame = IvoaFrames.redshiftFrameReader(chan, elem);
        assertEquals("VOPT", frame.getSystem());
        assertEquals("REDSHIFT", frame.getDomain());
        assertEquals("Barycentric", frame.getStdOfRest());
        assertEquals("DopplerVelocity", frame.getTitle());
        XmlElement redshift = element(text, "Redshift");
        String[] unit = new String[1];
        assertEquals("VRAD", IvoaFrames.redshiftSys(chan, redshift, unit));
        assertEquals("km/s", unit[0]);
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // jniast-m81kpno.native, the SkyFrame of the observatory location
    // (FrameA from line 471): Title "GeoLongLatAlt" at line 472, Domain
    // "GEO_D" at line 474, System "Unknown" at line 475, Labels at lines
    // 478 and 483; the warning is line 2 of jniast-m81kpno.warnings.
    @Test
    void m81GeoDSpaceFrameIgnoresItsHeight() {
        XmlElement elem = element(fixture("jniast-m81kpno.xml"), "SpaceFrame");
        XmlChan chan = chan();
        SkyFrame frame = IvoaFrames.spaceFrameReader(chan, elem);
        assertEquals("GeoLongLatAlt", frame.getTitle());
        assertEquals("GEO_D", frame.getDomain());
        assertEquals("Unknown", frame.getSystem());
        assertEquals("Geodetic longitude", frame.getLabel(1));
        assertEquals("Geodetic latitude", frame.getLabel(2));
        assertEquals(Collections.singletonList(lines("jniast-m81kpno.warnings").get(1)), chan.warningTexts());
    }

    // teststc-eg1.native, the CmpFrame from line 22: Ident "ICRS-TT-CXO" at
    // line 23, Naxes 4 at line 26, Domain "SKY-TIME-SPECTRUM" at line 27,
    // Lbl1 and Lbl2 at lines 29-30; FrameA the CmpFrame of the SkyFrame
    // (line 44, Title "Space") and the TimeFrame (line 58, Title "Time"),
    // FrameB the SpecFrame (line 73).
    @Test
    void eg1AstroCoordSystemIsThe4AxisCmpFrame() {
        XmlElement elem = element(fixture("teststc-eg1.xml"), "AstroCoordSystem");
        XmlChan chan = chan();
        Frame frame = IvoaFrames.astroCoordSystemReader(chan, elem);
        assertEquals(4, frame.getNaxes());
        assertEquals("ICRS-TT-CXO", frame.getIdent());
        assertEquals("SKY-TIME-SPECTRUM", frame.getDomain());
        assertEquals("Right ascension", frame.getLabel(1));
        assertEquals("Declination", frame.getLabel(2));
        Frame[] outer = assertInstanceOf(CmpFrame.class, frame).decompose();
        Frame[] inner = assertInstanceOf(CmpFrame.class, outer[0]).decompose();
        assertEquals("Space", assertInstanceOf(SkyFrame.class, inner[0]).getTitle());
        assertEquals("Time", assertInstanceOf(TimeFrame.class, inner[1]).getTitle());
        assertInstanceOf(SpecFrame.class, outer[1]);
        assertEquals(Collections.emptyList(), chan.warningTexts());
        // The reader of the dispatch table makes the same Object.
        AstObject object = IvoaReader.findIvoaClass(elem).reader.read(chan, elem);
        assertInstanceOf(CmpFrame.class, object);
    }

    // rejected/stc-long-timescale.error: the TimeScale of 300 characters is
    // reported in a buffer of 80 bytes, so the message is cut at 79.
    @Test
    void aTimeFrameWithA300CharacterTimeScaleFailsAsBadin() {
        XmlElement elem = element(rejected("stc-long-timescale.xml"), "TimeFrame");
        XmlChan chan = chan();
        AstException err = assertThrows(AstException.class, () -> IvoaFrames.timeFrameReader(chan, elem));
        String[] expected = rejected("stc-long-timescale.error").split("\n", -1);
        assertEquals("AST__BADIN", expected[0]);
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals(expected[1], err.getMsgText());
    }

    @Test
    void anAstroCoordSystemWithNoFramesFails() {
        XmlElement elem = element(
                "<w xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\"><AstroCoordSystem ID=\"X\"/></w>",
                "AstroCoordSystem");
        XmlChan chan = chan();
        AstException err = assertThrows(AstException.class, () -> IvoaFrames.astroCoordSystemReader(chan, elem));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals(
                "astRead(XmlChan): Failed to read <AstroCoordSystem ID=\"X\"/> element: contains no usable coordinate"
                        + " axes",
                err.getMsgText());
    }
}
