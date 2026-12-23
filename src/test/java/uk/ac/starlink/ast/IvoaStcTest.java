package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The readers of the STC-X elements that make an Stc: the tests of Rust {@code
 * channel/xmlchan/ivoa/stc.rs}, and those of {@code mod ivoa} of Rust {@code tests/test_xmlchan.rs}
 * that read an Stc.
 *
 * <p>Expected values are C's, as Rust's tests state them; the documents are those inline in Rust's
 * tests and {@code ast_tester/fixtures/xml/ivoa/}.
 */
class IvoaStcTest {

    private static XmlElement element(String text, String name) {
        return IvoaReaderTest.element(text, name);
    }

    private static String fixture(String name) {
        return IvoaReaderTest.fixture(name);
    }

    private static XmlChan chan() {
        return new XmlChan(null, null);
    }

    /** The Native dump of the one Object read from {@code text}. */
    private static String readDump(String text) throws IOException {
        AstObject obj = XmlChanReadTest.reading(text).read();
        assertNotNull(obj);
        return ChannelText.dump(obj);
    }

    // ------------------------------------------------------------------
    // Rust ivoa/stc.rs
    // ------------------------------------------------------------------

    /**
     * {@code teststc-eg1.xml} is an StcResourceProfile of an Interval, which takes the Ident of the
     * AstroCoordArea's ID, and one AstroCoords KeyMap.
     */
    @Test
    void eg1IsAnStcResourceProfile() {
        XmlElement elem = element(fixture("teststc-eg1.xml"), "STCResourceProfile");
        AstObject obj = IvoaStc.stcMetadataReader(chan(), elem);
        StcResourceProfile stc = assertInstanceOf(StcResourceProfile.class, obj);
        assertEquals("Interval", stc.getStcRegion().astClass());
        assertEquals("AllSky-CXO", stc.getIdent());
        assertEquals(1, stc.getStcNCoord());
    }

    /**
     * {@code teststc-eg5.xml}'s observatory is a PointList in a geodetic Frame, whose longitude and
     * latitude become the ObsLon and ObsLat of the observation's time and spectral axes.
     */
    @Test
    void eg5ObservatoryPositionSetsObsLonAndLat() {
        XmlElement elem = element(fixture("teststc-eg5.xml"), "ObsDataLocation");
        AstObject obj = IvoaStc.obsDataLocationReader(chan(), elem);
        StcObsDataLocation stc = assertInstanceOf(StcObsDataLocation.class, obj);
        PointList pos = stc.getObs();
        assertNotNull(pos, "an observatory position");
        assertEquals("GEO_D-TIME", pos.getRegionFrame().getDomain());
        Frame frm = stc.getRegionFrame();
        double lon = Math.toRadians(248.4056);
        double lat = Math.toRadians(31.9586);
        // Rust's axes 2 and 3, counted from 0.
        for (int axis : new int[] {3, 4}) {
            Frame pfrm = frm.primaryFrame(axis, new int[1]);
            assertEquals(lon, pfrm.getObsLonValue(), 1e-12, "axis " + axis);
            assertEquals(lat, pfrm.getObsLatValue(), 1e-12, "axis " + axis);
        }
    }

    /** An element of none of the three kinds fails, after the warning of what it ignores. */
    @Test
    void noUsableContentFails() {
        String text = "<STCResourceProfile xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\">"
                + "<Foo/></STCResourceProfile>";
        XmlElement elem = element(text, "STCResourceProfile");
        AstException err = assertThrows(AstException.class, () -> IvoaStc.stcMetadataReader(chan(), elem));
        assertEquals(AstException.AST__BADIN, err.getStatus());
        assertEquals(
                "astRead(XmlChan): Failed to read <STCResourceProfile "
                        + "xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\"> element: no usable "
                        + "content found",
                err.getMsgText());
    }

    // ------------------------------------------------------------------
    // Rust tests/test_xmlchan.rs, mod ivoa
    // ------------------------------------------------------------------

    @Test
    void aV120RootWithAV130ChildNamespaceIsReadByTheRootVersion() throws IOException {
        String eg4 = fixture("teststc-eg4.xml");
        String mixed = eg4.replace(
                "xmlns:reg=\"http://www.ivoa.net/xml/STC/STCregion/v1.20\"",
                "xmlns:reg=\"http://www.ivoa.net/xml/STC/stc-v1.30.xsd\"");
        assertNotEquals(eg4, mixed);
        // The usable element, the SearchLocation, is in the V1.20 default namespace; the V1.30
        // namespace is only on the reg: elements inside it. The root's version alone decides, so
        // the document is read, and as the namespace of a nested element plays no part in reading
        // it, it reads as eg4 does.
        AstObject obj = XmlChanReadTest.reading(mixed).read();
        assertInstanceOf(StcSearchLocation.class, obj);
        assertEquals(readDump(eg4), ChannelText.dump(obj));
    }

    @Test
    void aSecondReadOnTheChannelLeavesNoWarnings() throws IOException {
        XmlChan chan = XmlChanReadTest.reading(fixture("teststc-eg1.xml"));
        AstObject obj = chan.read();
        assertInstanceOf(StcResourceProfile.class, obj);
        KeyMap warnings = chan.warnings();
        assertNotNull(warnings, "warnings");
        assertEquals(5, warnings.mapSize());
        assertNull(chan.read());
        assertNull(chan.warnings());
    }

    @Test
    void anStcResourceProfileWithoutAnAstroCoordSystemFailsAsCFails() {
        String eg1 = fixture("teststc-eg1.xml");
        int start = eg1.indexOf("\t<AstroCoordSystem");
        String close = "</AstroCoordSystem>\n";
        int end = eg1.indexOf(close) + close.length();
        String text = eg1.substring(0, start) + eg1.substring(end);
        AstException err = assertThrows(
                AstException.class, () -> XmlChanReadTest.reading(text).read());
        assertEquals(AstException.AST__BADIN, err.getStatus());
        // The message C gives for this document, its opening tag cut at 197 bytes.
        assertEquals(
                "astRead(XmlChan): Failed to read <STCResourceProfile "
                        + "xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\" "
                        + "xmlns:crd=\"http://www.ivoa.net/xml/STC/STCcoords/v1.20\" "
                        + "xmlns:reg=\"http://www.ivoa.net/xml/STC/STCregion/v1.20\" xmlns:xsi=\"http... "
                        + "element: does not contain a usable AstroCoordSystem",
                err.getMsgText());
    }

    /**
     * {@code jniast-m81kpno.xml} with graphical escape sequences in the {@code <Name>} of its TimeFrames
     * and of its SpectralFrame, whose Titles the readers
     * copy to the Regions they make: C's dump of the Object read gives each Title as written.
     */
    @Test
    void aTitleKeepsItsEscapeSequences() throws IOException {
        String text = fixture("jniast-m81kpno.xml")
                .replace("<Name>Time</Name>", "<Name>T%^50+2</Name>")
                .replace("<Name>Wavelength</Name>", "<Name>H%^50+2</Name>");
        List<String> titles = new ArrayList<>();
        for (String line : readDump(text).split("\n", -1)) {
            if (line.contains(" Title = ") && !line.contains("compound")) {
                titles.add(line.split("\"", -1)[1]);
            }
        }
        assertEquals(
                Arrays.asList(
                        "Equatorial",
                        "T%^50+2",
                        "H%^50+2",
                        "Equatorial",
                        "Equatorial",
                        "Equatorial",
                        "Equatorial",
                        "T%^50+2",
                        "H%^50+2",
                        "GeoLongLatAlt",
                        "T%^50+2"),
                titles);
    }

    /** The coordinate system, of a TimeFrame and a SpaceFrame, of {@code stcx_reader_values.c}. */
    private static final String VALUES_HEAD = "<SearchLocation xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\">"
            + "<AstroCoordSystem ID=\"SYS\">"
            + "<TimeFrame><Name>Time</Name><TimeScale>TT</TimeScale><TOPOCENTER/></TimeFrame>"
            + "<SpaceFrame><Name>Space</Name><ICRS/><TOPOCENTER/><SPHERICAL/></SpaceFrame>"
            + "</AstroCoordSystem>";

    /** The Region read from the {@code time} document of {@code docs/c-library-bugs/stcx_reader_values.c}. */
    private static Region timeRegion(String position, String unit, String value) throws IOException {
        String text = VALUES_HEAD + "<AstroCoords coord_system_id=\"SYS\">" + position + "<Time unit=\"" + unit
                + "\"><Name>t</Name><TimeInstant>" + value + "</TimeInstant></Time></AstroCoords>"
                + "<AstroCoordArea ID=\"AREA\" coord_system_id=\"SYS\"><Region><AllSky/></Region></AstroCoordArea>"
                + "</SearchLocation>";
        return assertInstanceOf(Region.class, XmlChanReadTest.reading(text).read());
    }

    /**
     * An {@code MJDTime} or {@code JDTime} is taken in the unit of the {@code Time} that holds it, as
     * C takes it, so in seconds it is not the date it says; an {@code ISOTime} is not affected. The
     * Epochs are those C's {@code stcx_reader_values time} prints.
     */
    @Test
    void anMjdTimeIsTakenInTheUnitOfItsTime() throws IOException {
        String pos = "<Position2D unit=\"deg\"><Name>RA,Dec</Name><Value2>10 20</Value2></Position2D>";
        String mjd = "<MJDTime>53005</MJDTime>";
        String jd = "<JDTime>2453005.5</JDTime>";
        String iso = "<ISOTime>2004-01-01T00:00:00</ISOTime>";
        assertEquals(2003.9986, timeRegion(pos, "d", mjd).getEpoch(), 5e-5);
        assertEquals(2003.9986, timeRegion(pos, "d", jd).getEpoch(), 5e-5);
        assertEquals(2003.9986, timeRegion(pos, "d", iso).getEpoch(), 5e-5);
        assertEquals(1858.8788, timeRegion(pos, "s", mjd).getEpoch(), 5e-5);
        assertEquals(-4712.0288, timeRegion(pos, "s", jd).getEpoch(), 5e-5);
        assertEquals(2003.9986, timeRegion(pos, "s", iso).getEpoch(), 5e-5);
    }

    /**
     * A name on an axis after the first, with none on the first, is read, where C crashes ({@code
     * stcx_reader_values name}): the axes with no name have a blank one.
     */
    @Test
    void aNameOnALaterAxisOnlyIsRead() throws IOException {
        Stc stc = assertInstanceOf(Stc.class, timeRegion("", "d", "<MJDTime>53005</MJDTime>"));
        String[] names = stc.getStcCoord(1).getName();
        assertEquals(Arrays.asList("", "", "t"), Arrays.asList(names));
    }

    /**
     * A {@code Polygon} of four edges of constant longitude and latitude is read as a Box between its
     * least and greatest longitudes, as C reads it, so one across longitude zero given as 359 to 1 is
     * the rest of the band; given as -1 to 1 it is the Polygon. The values are those C's {@code
     * stcx_reader_values polygon} prints.
     */
    @Test
    void aPolygonAcrossLongitudeZeroIsABoxOfTheRestOfTheBand() throws IOException {
        double deg = Math.PI / 180.0;
        for (String west : new String[] {"359", "-1"}) {
            String text = VALUES_HEAD.replaceFirst("<TimeFrame>.*</TimeFrame>", "")
                    + "<AstroCoordArea ID=\"AREA\" coord_system_id=\"SYS\"><Region>"
                    + "<Polygon xmlns=\"http://www.ivoa.net/xml/STC/STCregion/v1.20\" unit=\"deg\">"
                    + "<Vertex><Position>" + west + " 0</Position></Vertex>"
                    + "<Vertex><Position>1 0</Position><SmallCircle/></Vertex>"
                    + "<Vertex><Position>1 2</Position></Vertex>"
                    + "<Vertex><Position>" + west + " 2</Position><SmallCircle/></Vertex>"
                    + "</Polygon></Region></AstroCoordArea></SearchLocation>";
            Region region =
                    assertInstanceOf(Region.class, XmlChanReadTest.reading(text).read());
            double[][] out = region.tran2(2, new double[] {0.0, 180.0 * deg}, new double[] {deg, deg}, true);
            assertEquals("-1".equals(west), out[0][0] != AstObject.AST__BAD, west + " holds (0,1)");
            assertEquals("359".equals(west), out[0][1] != AstObject.AST__BAD, west + " holds (180,1)");
        }
    }
}
