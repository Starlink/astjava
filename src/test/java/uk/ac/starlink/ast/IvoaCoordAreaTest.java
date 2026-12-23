package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * The reader of the STC-X {@code AstroCoordArea}: the tests of Rust {@code
 * channel/xmlchan/ivoa/coord_area.rs}, and the documents of {@code probes/stcx_refpos_probe.c}.
 *
 * <p>Expected values are those Rust's tests state, from the corpus's {@code .native} files, whose
 * lines each test's comment names, or from the C code where Rust's comment says so. The documents are those of
 * {@code ast_tester/fixtures/xml/ivoa/}, the one inline in Rust's test and those of {@code
 * probes/stcx_refpos_probe.c}.
 */
// The captured values are written as the .native files give them, with 17 significant digits, so
// that each can be found there.
@SuppressWarnings("FloatingPointLiteralPrecision")
class IvoaCoordAreaTest {

    private static final double BAD = AstObject.AST__BAD;

    /** Degrees to radians. */
    private static final double DD2R = 0.017453292519943295;

    /** The STCResourceProfile of {@code probes/stcx_refpos_probe.c}'s doc_fmt, its position {@code pos}. */
    private static String probeDocument(String pos) {
        return "<STCResourceProfile xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\">"
                + "<AstroCoordSystem ID=\"SYS\">"
                + "<SpaceFrame><Name>Space</Name><FK5><Equinox>J2000.0</Equinox></FK5>"
                + "<TOPOCENTER/><SPHERICAL coord_naxes=\"2\"/></SpaceFrame>"
                + "<SpectralFrame><Name>Freq</Name><TOPOCENTER/></SpectralFrame>"
                + "</AstroCoordSystem>"
                + "<AstroCoordArea ID=\"AREA\" coord_system_id=\"SYS\">"
                + "<PositionInterval unit=\"deg\"><Coord2VecInterval>"
                + "<LoLimit2Vec>" + pos + "</LoLimit2Vec><HiLimit2Vec>" + pos + "</HiLimit2Vec>"
                + "</Coord2VecInterval></PositionInterval>"
                + "<SpectralInterval unit=\"GHz\"><LoLimit>1</LoLimit><HiLimit>2</HiLimit>"
                + "</SpectralInterval></AstroCoordArea></STCResourceProfile>";
    }

    private static XmlElement element(String text, String name) {
        return IvoaReaderTest.element(text, name);
    }

    private static String fixture(String name) {
        return IvoaReaderTest.fixture(name);
    }

    private static XmlChan chan() {
        return new XmlChan(null, null);
    }

    /** No uncertainties. */
    private static Region[] noUncs() {
        return new Region[4];
    }

    /** The Epoch of {@code frame} as a Julian epoch, with 16 significant digits. */
    private static String epoch(Frame frame) {
        return CFormat.format("%.16g", Pal.epj(frame.getEpochMjd()));
    }

    /** The SpecFrame on axis {@code axis} of {@code frame}. */
    private static SpecFrame specOf(Frame frame, int axis) {
        return assertInstanceOf(SpecFrame.class, frame.primaryFrame(axis, new int[1]));
    }

    // teststc-eg1.native: C simplifies the Prism of the AllSky, the
    // TimeInterval and the SpectralInterval to an Interval (line 89) with
    // the Ident "AllSky-CXO" (line 90), the fill factor 0.02 (line 107) and
    // the points of lines 111-115: no limits on the sky axes, the time from
    // 0 with no upper limit, and the energy from 0.12 to 10. Its Frame keeps
    // the Ident "ICRS-TT-CXO" (line 23) and has the Epoch 1999.556924480934
    // (line 28), which the CmpFrame given takes too, with the TimeOrigin
    // 51382.666666666664 (line 69) on its time axis.
    @Test
    void eg1AstroCoordAreaIsAPrismWithTheNativeBounds() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(doc, "AstroCoordSystem"));
        Region region =
                IvoaCoordArea.astroCoordAreaReader(chan, element(doc, "AstroCoordArea"), frm, noUncs(), new KeyMap[0]);
        assertInstanceOf(Interval.class, region);
        assertEquals(4, region.getNaxes());
        assertEquals("AllSky-CXO", region.getIdent());
        assertEquals(0.02, region.getFillFactor());
        double[][] ps = region.getPoints();
        double[][] want = {{BAD, BAD}, {BAD, BAD}, {0.0, BAD}, {0.12, 10.0}};
        for (int axis = 0; axis < 4; axis++) {
            assertEquals(2, ps[axis].length);
            assertEquals(want[axis][0], ps[axis][0], "axis " + axis);
            assertEquals(want[axis][1], ps[axis][1], "axis " + axis);
        }
        Frame cfrm = region.getRegionFrame();
        assertEquals("ICRS-TT-CXO", cfrm.getIdent());
        assertEquals("1999.556924480934", epoch(cfrm));
        assertEquals("1999.556924480934", epoch(frm));
        TimeFrame time = assertInstanceOf(TimeFrame.class, frm.primaryFrame(3, new int[1]));
        assertEquals(51382.666666666664, time.getTimeOrigin());
        assertEquals("1999.556924480934", epoch(time));
        assertTrue(chan.warningTexts().isEmpty());
    }

    // Derived from the C code, not captured: without an element the Region
    // is a NullRegion in the Frame.
    @Test
    void noAstroCoordAreaIsANullRegion() {
        Region region = IvoaCoordArea.astroCoordAreaReader(chan(), null, new Frame(2), noUncs(), new KeyMap[0]);
        assertInstanceOf(NullRegion.class, region);
        assertFalse(region.getNegated());
    }

    // Derived from the C code, not captured: specframe.c reads a number
    // alone as GHz and a number with units through the units, and a
    // CmpFrame passes the setting to its SpecFrame component, while a
    // Frame with no SpecFrame refuses it.
    @Test
    void aRestFreqSettingReadsBackAndReachesTheSpecFrame() {
        SpecFrame spec = new SpecFrame();
        IvoaCoordArea.setAttrib(spec, "restfreq= 1.5 ");
        assertEquals(1.5e9, spec.restFreqValue());
        CmpFrame cmp = new CmpFrame(new SkyFrame(), new SpecFrame());
        IvoaCoordArea.setAttrib(cmp, "restfreq= 1420 MHz");
        assertEquals(1.42e9, specOf(cmp, 3).restFreqValue(), 1.0);
        AstException e =
                assertThrows(AstException.class, () -> IvoaCoordArea.setAttrib(new SkyFrame(), "restfreq= 1420 MHz"));
        assertEquals(AstException.AST__BADAT, e.getStatus());
        assertEquals("astSet: The attribute setting \"restfreq= 1420 MHz\" is invalid for a SkyFrame.", e.getMsgText());
    }

    // Derived from the C code, not captured: the reference position is
    // formatted with 17 digits in an FK5 SkyFrame and read back by one, and
    // text that is not read to its end is an invalid value.
    @Test
    void aReferencePositionReadsBackThroughItsText() {
        SkyFrame fk5 = new SkyFrame();
        fk5.set("System=FK5");
        fk5.setDigits(17);
        SpecFrame spec = new SpecFrame();
        IvoaCoordArea.setAttrib(spec, "refra=" + fk5.format(1, 1.25));
        IvoaCoordArea.setAttrib(spec, "refdec=" + fk5.format(2, -0.5));
        assertEquals(1.25, spec.refRaValue(), 1e-12);
        assertEquals(-0.5, spec.refDecValue(), 1e-12);
        AstException e = assertThrows(AstException.class, () -> IvoaCoordArea.setAttrib(spec, "refra=1:2:3 x"));
        assertEquals(AstException.AST__ATTIN, e.getStatus());
        assertEquals("astSetAttrib(SpecFrame): Invalid reference right ascension \"1:2:3 x\".", e.getMsgText());
    }

    // Derived from the C code, not captured: `epoch= MJD <time>` reads back
    // to the time.
    @Test
    void anEpochSettingReadsBackToTheTime() {
        SkyFrame sky = new SkyFrame();
        IvoaCoordArea.setAttrib(sky, "epoch= MJD " + IvoaCoordArea.fmtG(51382.666666666664));
        assertEquals(51382.666666666664, sky.getEpochMjd());
    }

    // Derived from the C code, not captured: a single sky position at RA
    // 150 degrees (2.6 rad) and Dec -70 degrees (-1.2 rad), which C formats
    // on axes 2 and -1 (xmlchan.c:964 and :969, the arguments swapped) and
    // fails on, is the reference position of the spectral Region and of the
    // SpecFrame given, as its value formatted with 17 digits in an FK5
    // SkyFrame and read back.
    @Test
    void aSingleSkyPositionFarFromTheOriginIsTheReferencePosition() {
        String text = "<AstroCoordArea xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\">"
                + "<PositionInterval unit=\"deg\"><Coord2VecInterval>"
                + "<LoLimit2Vec>150 -70</LoLimit2Vec><HiLimit2Vec>150 -70</HiLimit2Vec>"
                + "</Coord2VecInterval></PositionInterval>"
                + "<SpectralInterval unit=\"GHz\"><LoLimit>1</LoLimit><HiLimit>2</HiLimit>"
                + "</SpectralInterval></AstroCoordArea>";
        XmlElement elem = element(text, "AstroCoordArea");
        CmpFrame frm = new CmpFrame(fk5(), new SpecFrame());
        Region region = IvoaCoordArea.astroCoordAreaReader(chan(), elem, frm, noUncs(), new KeyMap[0]);
        assertReferencePosition(150.0 * DD2R, -70.0 * DD2R, region, frm);
    }

    // probes/stcx_refpos_probe.c's documents, read with the reference
    // position formatted on its own axes (as the test above): the position
    // read back is the reference position of the Region's base and current
    // Frames, and the coordinate system's SpecFrame takes the position
    // itself. C fails on the first two positions and gives the Regions a
    // wrong position on the others, as probes/stcx_refpos_probe.out records.
    @Test
    void aSingleSkyPositionOfTheProbeIsTheReferencePosition() {
        double[][] positions = {{150, -70}, {30, -70}, {30, 40}, {80, 70}};
        for (double[] p : positions) {
            String pos = CFormat.format("%g", p[0]) + " " + CFormat.format("%g", p[1]);
            String doc = probeDocument(pos);
            XmlChan chan = chan();
            Frame frm = IvoaFrames.astroCoordSystemReader(chan, element(doc, "AstroCoordSystem"));
            Region region = IvoaCoordArea.astroCoordAreaReader(
                    chan, element(doc, "AstroCoordArea"), frm, noUncs(), new KeyMap[0]);
            // At the positions where C's read fails the Box is asserted as Rust's corrected astFormat
            // arguments give it, while the probe records C's swapped ones.
            assertInstanceOf(Box.class, region, pos);
            assertReferencePosition(p[0] * DD2R, p[1] * DD2R, region, frm);
            SpecFrame base = specOf(region.getRegFS().getFrame(FrameSet.AST__BASE), 3);
            assertEquals(read(1, p[0] * DD2R), base.refRaValue(), 1e-12, pos);
            assertEquals(read(2, p[1] * DD2R), base.refDecValue(), 1e-12, pos);
        }
    }

    /** An FK5 SkyFrame. */
    private static SkyFrame fk5() {
        SkyFrame sky = new SkyFrame();
        sky.set("System=FK5");
        return sky;
    }

    /** {@code v} formatted on axis {@code axis} of an FK5 SkyFrame with 17 digits, and read back by one. */
    private static double read(int axis, double v) {
        SkyFrame fk5 = fk5();
        fk5.setDigits(17);
        double[] out = new double[1];
        fk5().unformat(axis, fk5.format(axis, v), out);
        return out[0];
    }

    /**
     * Asserts that the SpecFrame on axis 3 of {@code region}'s Frame has the reference position
     * {@code (ra, dec)} read back, and that of {@code frm} the position itself.
     */
    private static void assertReferencePosition(double ra, double dec, Region region, Frame frm) {
        SpecFrame rspec = specOf(region.getRegionFrame(), 3);
        assertEquals(read(1, ra), rspec.refRaValue(), 1e-12);
        assertEquals(read(2, dec), rspec.refDecValue(), 1e-12);
        SpecFrame fspec = specOf(frm, 3);
        assertEquals(ra, fspec.refRaValue(), 1e-12);
        assertEquals(dec, fspec.refDecValue(), 1e-12);
    }
}
