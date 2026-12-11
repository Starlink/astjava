package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * The readers of the STC-X Regions: the tests of Rust {@code channel/xmlchan/ivoa/regions.rs}.
 *
 * <p>Expected values are those Rust's tests state: from the corpus's {@code .native} files, whose
 * lines each test's comment names, or worked out from the C code where the comment says so. The
 * documents are those of {@code ast_tester/fixtures/xml/ivoa/} and those inline in Rust's tests.
 */
// The captured values are written as the .native files give them, with 17 significant digits, so
// that each can be found there.
@SuppressWarnings("FloatingPointLiteralPrecision")
class IvoaRegionsTest {

    private static final double BAD = AstObject.AST__BAD;

    private static XmlElement element(String text, String name) {
        return IvoaReaderTest.element(text, name);
    }

    private static String fixture(String name) {
        return IvoaReaderTest.fixture(name);
    }

    /**
     * The text of {@code ast_tester/fixtures/xml/ivoa/<name>}, a document that uses the prefix {@code
     * reg} without declaring it, with the declaration the other documents of the corpus make added to
     * its root element.
     *
     * <p>C takes an element whose prefix is not declared as in no namespace and reads it; the Java
     * reader refuses such a document, as Namespaces in XML 1.0 §5 (NSC Prefix Declared) requires
     * ({@code docs/rust-c-differences.md}, "An unbound prefix"). The readers find the elements by
     * their local names, so the namespace the prefix is bound to does not change what they read.
     */
    private static String declaringReg(String name) {
        String doc = fixture(name);
        String root = "<STCResourceProfile ";
        assertTrue(doc.startsWith(root), name);
        return root + "xmlns:reg=\"http://www.ivoa.net/xml/STC/STCregion/v1.20\" " + doc.substring(root.length());
    }

    private static String inStc(String content) {
        return IvoaReaderTest.inStc(content);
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

    private static void assertPoints(double[][] want, Region region) {
        double[][] got = points(region);
        assertEquals(want.length, got.length, Arrays.deepToString(got));
        for (int i = 0; i < want.length; i++) {
            assertArrayEquals(want[i], got[i], Arrays.deepToString(got));
        }
    }

    /** The centre of a Circle, in its base Frame. */
    private static double[] centre(Region circle) {
        return points(circle)[0];
    }

    /** The radius of a Circle, the distance in its base Frame from its centre to its point on the circumference. */
    private static double radius(Region circle) {
        double[][] p = points(circle);
        return circle.baseFrame().distance(p[0], p[1]);
    }

    /** A Frame of {@code naxes} axes with no units set. */
    private static Frame plainFrame(int naxes) {
        return new Frame(naxes);
    }

    /** Whether {@code got} is {@code want} within the rounding of the elementary functions. */
    // Rust test_inputs.rs corpus_value_eq.
    private static void assertCorpusValue(double want, double got) {
        assertEquals(want, got, 1.0e-14 + 1.0e-13 * Math.abs(want));
    }

    // teststc-eg1.native, the TimeFrame: System "MJD" at line 62, TmOrg
    // 51382.666666666664 at line 69, Epoch 1999.556924480934 at line 61;
    // the Interval's time axis is 0 from that origin with no upper limit
    // (X3 = 0 at line 113, no X7).
    @Test
    void eg1TimeIntervalBounds() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        TimeFrame frm = IvoaFrames.timeFrameReader(chan, element(doc, "TimeFrame"));
        XmlElement elem = element(doc, "TimeInterval");
        Region region = IvoaRegions.timeIntervalReader(chan, elem, frm);
        assertInstanceOf(Interval.class, region);
        assertPoints(new double[][] {{0.0}, {BAD}}, region);
        assertEquals("MJD", frm.getSystem());
        assertEquals(51382.666666666664, frm.getTimeOrigin());
        assertEquals("1999.556924480934", CFormat.format("%.16g", Pal.epj(frm.getEpochMjd())));
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg1.native: the SpecFrame takes System "ENER" (line 76) and
    // Unit "keV" (line 79), and the Interval's spectral axis runs from 0.12
    // (X4, line 114) to 10 (X8, line 115).
    @Test
    void eg1SpectralIntervalBounds() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        SpecFrame frm = IvoaFrames.spectralFrameReader(chan, element(doc, "SpectralFrame"));
        XmlElement elem = element(doc, "SpectralInterval");
        Region region = IvoaRegions.spectralIntervalReader(chan, elem, frm);
        assertInstanceOf(Interval.class, region);
        assertPoints(new double[][] {{0.12}, {10.0}}, region);
        assertEquals("ENER", frm.getSystem());
        assertEquals("keV", frm.getUnit(1));
        assertEquals("keV", region.getUnit(1));
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // jniast-m81kpno.native: C simplifies the Interval to a Box whose corner
    // is the upper limits, 2.6108067866647069 and 1.2097800324747003
    // (lines 162-163), and whose centre, the midpoint of the limits, is
    // 2.5985894819007465 and 1.2054167093447146 (lines 160-161).
    @Test
    void m81PositionIntervalAndCoord2VecInterval() {
        String doc = fixture("jniast-m81kpno.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        // The SpaceFrame's own warning (of the height it ignores) is not
        // the reader's.
        int warned = chan.warningTexts().size();
        XmlElement elem = element(doc, "PositionInterval");
        Region region = IvoaRegions.positionIntervalReader(chan, elem, frm);
        assertInstanceOf(Interval.class, region);
        double[][] p = points(region);
        assertArrayEquals(new double[] {2.6108067866647069, 1.2097800324747003}, p[1]);
        assertArrayEquals(
                new double[] {2.5985894819007465, 1.2054167093447146},
                new double[] {0.5 * (p[0][0] + p[1][0]), 0.5 * (p[0][1] + p[1][1])});
        assertEquals(warned, chan.warningTexts().size());
    }

    // teststc-eg2.native: the redshift SpecFrame is System "VOPT" (line 99)
    // with Unit "km/s" (line 102), and the Interval's redshift axis has no
    // lower limit (no X5) and the upper limit 10000 (X10, line 145).
    @Test
    void eg2RedshiftInterval() {
        String doc = fixture("teststc-eg2.xml");
        XmlChan chan = chan();
        SpecFrame frm = IvoaFrames.redshiftFrameReader(chan, element(doc, "RedshiftFrame"));
        XmlElement elem = element(doc, "RedshiftInterval");
        Region region = IvoaRegions.redshiftIntervalReader(chan, elem, frm);
        assertInstanceOf(Interval.class, region);
        assertPoints(new double[][] {{BAD}, {10000.0}}, region);
        assertEquals("VOPT", frm.getSystem());
        assertEquals("km/s", frm.getUnit(1));
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg4.native: the Circle's centre is 2.5987952562195566,
    // 1.2060225131280815 and its point on the circumference
    // 2.6965053717930951, 1.2049976384016876 (lines 153-156).
    @Test
    void aCircleFromTheRowThatHoldsOne() {
        String doc = fixture("teststc-eg4.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        XmlElement elem = element(doc, "Region");
        Region region = IvoaRegions.stcRegionReader(chan, elem, frm);
        assertInstanceOf(Circle.class, region);
        // The point on the circumference comes from spherical trigonometry,
        // so it is held to the captured dump within libm rounding.
        double[][] want = {
            {2.5987952562195566, 1.2060225131280815},
            {2.6965053717930951, 1.2049976384016876}
        };
        double[][] got = points(region);
        assertEquals(want.length, got.length, Arrays.deepToString(got));
        for (int i = 0; i < want.length; i++) {
            assertEquals(want[i].length, got[i].length, Arrays.deepToString(got));
            for (int j = 0; j < want[i].length; j++) {
                assertCorpusValue(want[i][j], got[i][j]);
            }
        }
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg7.xml's Circle has unit="deg deg", which the unit mapper
    // reads whole, as deg^2, and maps to rad through
    // `rad = sqrt(0.00030461741978670857 * deg^2)`. The values are those
    // of C's `astUnitMapper("deg deg", "rad")` applied out of place: 90 ->
    // 0.16557647109660167 and 2 -> 0.024682682989768698. C applies it in
    // place, where its MathMap at 25a8d20c gives the same values. The
    // document is read with its reg prefix declared (declaringReg).
    @Test
    void aDegDegCircleTakesTheOutOfPlaceUnitMapping() {
        String doc = declaringReg("teststc-eg7.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        XmlElement elem = element(doc, "Region");
        Region region = IvoaRegions.stcRegionReader(chan, elem, frm);
        assertInstanceOf(Circle.class, region);
        assertArrayEquals(new double[] {0.0, 0.16557647109660167}, centre(region));
        double radius = radius(region);
        assertEquals(0.024682682989768698, radius, 1e-15, "radius " + radius);
    }

    // The CoordScalarInterval elements of teststc-eg5.xml (lines 98-101)
    // are inside a PixelSpace, which no reader reads, so the values are
    // derived from the C code, not captured: an Interval from the LoLimit
    // to the HiLimit, in a copy of the Frame with the unit given, which the
    // Frame takes as it has none.
    @Test
    void aCoordScalarIntervalFromEg5() {
        String doc = fixture("teststc-eg5.xml");
        XmlChan chan = chan();
        Frame frm = plainFrame(1);
        XmlElement elem = element(doc, "CoordScalarInterval");
        Region region = IvoaRegions.coordScalarIntervalReader(chan, elem, "pixel", frm);
        assertInstanceOf(Interval.class, region);
        assertEquals(1, region.getNaxes());
        assertPoints(new double[][] {{1.0}, {1024.0}}, region);
        assertEquals("pixel", frm.getUnit(1));
        assertEquals("pixel", region.getUnit(1));
    }

    // teststc-eg10.native: the Box of teststc-eg10.xml (lines 12-15), of
    // centre 143 42 and size 1 1 degrees, is a Polygon in the SkyFrame
    // (line 46) with the vertices, in radians, 2.4870941840919194
    // 0.72431163957764677, 2.4870941840919194 0.74176493209759009,
    // 2.5045474766118629 0.74176493209759009 and 2.5045474766118629
    // 0.72431163957764677 (lines 67-74). The document is read with its reg
    // prefix declared (declaringReg).
    @Test
    void eg10BoxCenterAndSize() {
        String doc = declaringReg("teststc-eg10.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        XmlElement elem = element(doc, "Box");
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        assertInstanceOf(Polygon.class, region);
        assertPoints(
                new double[][] {
                    {2.4870941840919194, 0.72431163957764677},
                    {2.4870941840919194, 0.74176493209759009},
                    {2.5045474766118629, 0.74176493209759009},
                    {2.5045474766118629, 0.72431163957764677}
                },
                region);
        // Outside a SkyFrame the vertices go round the other way, and stay
        // in the units given (derived from the C code, not captured).
        Frame plain = plainFrame(2);
        region = IvoaRegions.boxReader(chan, elem, plain);
        assertPoints(new double[][] {{143.5, 41.5}, {143.5, 42.5}, {142.5, 42.5}, {142.5, 41.5}}, region);
        assertEquals("deg", plain.getUnit(1));
        assertEquals("deg", plain.getUnit(2));
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // teststc-eg2.native: the Polygon of teststc-eg2.xml (lines 89-104), of
    // four vertices whose second and fourth have a SmallCircle, so that its
    // edges keep the longitude and latitude constant in turn, is a Box,
    // which C simplifies into the Interval of the Region (line 112) whose
    // sky axes run from 1.5707963267948966 0.34906585039886595 (X1 and X2,
    // lines 137-138) to 4.7123889803846897 1.2217304763960306 (X6 and X7,
    // lines 141-142): 90 to 270 degrees and 20 to 70 degrees.
    @Test
    void aPolygonFromTheRowThatHoldsOne() {
        String doc = fixture("teststc-eg2.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        int warned = chan.warningTexts().size();
        XmlElement elem = element(doc, "Polygon");
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        assertInstanceOf(Box.class, region);
        double[][] bounds = region.getRegionBounds();
        assertArrayEquals(new double[] {1.5707963267948966, 0.34906585039886595}, bounds[0]);
        assertArrayEquals(new double[] {4.7123889803846897, 1.2217304763960306}, bounds[1]);
        assertEquals(warned, chan.warningTexts().size());
    }

    // Derived from the C code, not captured: a Vertex gives its Position
    // and the count of its SmallCircle, and a Pole in the SmallCircle is
    // warned of on the SmallCircle, as AST does not support poles.
    @Test
    void ungatedVertexPoleWarns() {
        String text =
                inStc("<Vertex><Position>1 2</Position><SmallCircle><Pole>0 0 1</Pole></SmallCircle>" + "</Vertex>");
        XmlElement elem = element(text, "Vertex");
        XmlChan chan = chan();
        assertArrayEquals(new double[] {1, 1.0, 2.0}, IvoaRegions.vertexReader(chan, elem));
        assertEquals(
                Collections.singletonList("astRead(XmlChan): Warning whilst reading a SmallCircle element: contains a "
                        + "<Pole> tag (poles are not supported by AST)"),
                chan.warningTexts());
    }

    // Derived from the C code, not captured: outside a SkyFrame, three
    // vertices make a Polygon through them in a copy of the Frame with the
    // units given, which the Frame takes as it has none, and four vertices
    // on edges of constant axis value make a Box.
    @Test
    void ungatedPolygonAndBoxOutsideASkyFrame() {
        String text = inStc("<Polygon unit=\"m\"><Vertex><Position>0 0</Position></Vertex>"
                + "<Vertex><Position>1 0</Position></Vertex><Vertex><Position>0 1</Position>"
                + "</Vertex></Polygon>");
        XmlElement elem = element(text, "Polygon");
        XmlChan chan = chan();
        Frame frm = plainFrame(2);
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        assertInstanceOf(Polygon.class, region);
        assertPoints(new double[][] {{0.0, 0.0}, {1.0, 0.0}, {0.0, 1.0}}, region);
        assertEquals("m", region.getUnit(1));
        assertEquals("m", frm.getUnit(2));
        text = inStc("<Polygon unit=\"m\"><Vertex><Position>0 0</Position></Vertex>"
                + "<Vertex><Position>2 0</Position></Vertex><Vertex><Position>2 1</Position>"
                + "</Vertex><Vertex><Position>0 1</Position></Vertex></Polygon>");
        elem = element(text, "Polygon");
        region = IvoaRegions.polygonReader(chan, elem, frm);
        assertInstanceOf(Box.class, region);
        double[][] bounds = region.getRegionBounds();
        assertArrayEquals(new double[] {0.0, 0.0}, bounds[0]);
        assertArrayEquals(new double[] {2.0, 1.0}, bounds[1]);
        assertEquals(Collections.emptyList(), chan.warningTexts());
    }

    // Derived from the C code, not captured: the radii and centre in the
    // units given, and a position angle of 30 degrees from the first axis
    // (the default reference X) is 60 degrees from the second.
    @Test
    void ungatedEllipse() {
        String text = inStc("<Ellipse unit=\"m\" fill_factor=\"0.5\"><Center>1 2</Center><Radius>4</Radius>"
                + "<MinorRadius>3</MinorRadius><PosAngle>30</PosAngle></Ellipse>");
        XmlElement elem = element(text, "Ellipse");
        XmlChan chan = chan();
        Frame frm = plainFrame(2);
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        Ellipse ellipse = assertInstanceOf(Ellipse.class, region);
        double[] pars = ellipse.baseEllipsePars();
        assertArrayEquals(new double[] {1.0, 2.0}, new double[] {pars[0], pars[1]});
        assertTrue(Math.abs(pars[2] - 4.0) < 1e-12 && Math.abs(pars[3] - 3.0) < 1e-12, Arrays.toString(pars));
        double expected = Math.PI / 2 - 30.0 * 0.017_453_292_519_943_295;
        assertEquals(expected, pars[4], 1e-12);
        assertEquals(0.5, region.getFillFactor());
        assertEquals("m", frm.getUnit(1));
    }

    // teststc-eg1.native: the AllSky of teststc-eg1.xml (line 64) leaves the
    // sky axes of the Interval of the Region (line 89) without limits (no X1,
    // X2, X5 or X6 among the points of lines 111-115), so it is everywhere
    // in the SkyFrame, and gives it the fill factor 0.02 (line 107).
    @Test
    void anAllSkyFromTheRowThatHoldsOne() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        XmlElement elem = element(doc, "AllSky");
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        assertInstanceOf(NullRegion.class, region);
        assertTrue(region.getNegated());
        assertEquals(0.02, region.getFillFactor());
        assertTrue(region.pointInRegion(new double[] {1.0, 0.5}));
    }

    // Derived from the C code, not captured: a Sphere is a Circle in a
    // 3-D Frame, its radius converted from the radius_unit to the unit of
    // the centre; in a Frame without 3 axes it is an internal error.
    @Test
    void ungatedSphere() {
        String text =
                inStc("<Sphere unit=\"m\" radius_unit=\"km\"><Center>1 2 3</Center>" + "<Radius>0.5</Radius></Sphere>");
        XmlElement elem = element(text, "Sphere");
        XmlChan chan = chan();
        Frame frm = plainFrame(3);
        Region region = IvoaRegions.sphereReader(chan, elem, frm);
        assertInstanceOf(Circle.class, region);
        assertEquals(3, region.getNaxes());
        assertArrayEquals(new double[] {1.0, 2.0, 3.0}, centre(region));
        assertEquals(500.0, radius(region), 1e-9);
        assertEquals("m", frm.getUnit(3));
        AstException err = assertThrows(AstException.class, () -> IvoaRegions.sphereReader(chan, elem, plainFrame(2)));
        assertEquals(AstException.AST__INTER, err.getStatus());
        assertEquals(
                "SphereReader(XmlChan): Supplied Frame does not have 3 axes (internal AST programming error ).",
                err.getMsgText());
    }

    // Derived from the C code, not captured: the Constraint's vector is the
    // north pole and its offset the cosine of the radius, so the Circle is
    // centred on the pole with a radius of 60 degrees; the unit is warned
    // of.
    @Test
    void ungatedConvexWithOneConstraint() {
        String doc = fixture("teststc-eg1.xml");
        XmlChan chan = chan();
        SkyFrame frm = IvoaFrames.spaceFrameReader(chan, element(doc, "SpaceFrame"));
        String text = inStc("<Convex unit=\"deg\"><Constraint><Vector>0 0 1</Vector><Offset>0.5</Offset>"
                + "</Constraint></Convex>");
        XmlElement elem = element(text, "Convex");
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        assertInstanceOf(Circle.class, region);
        assertArrayEquals(new double[] {0.0, Math.PI / 2}, centre(region));
        assertEquals(Math.acos(0.5), radius(region), 1e-12);
        assertEquals(
                Collections.singletonList("astRead(XmlChan): Warning whilst reading a Convex element: "
                        + "contains unnecessary unit attribute"),
                chan.warningTexts());
    }

    // Derived from the C code, not captured: Union and Intersection nest
    // their members from the left in OR and AND CmpRegions, and Negation
    // negates its one member.
    @Test
    void ungatedUnionIntersectionNegationNest() {
        String text = inStc("<Union><Intersection>" + circle(0) + circle(1) + "</Intersection><Negation>" + circle(5)
                + "</Negation>" + circle(9) + "</Union>");
        XmlElement elem = element(text, "Union");
        XmlChan chan = chan();
        Frame frm = plainFrame(2);
        Region region = IvoaRegions.regionReader(chan, elem, frm);
        CmpRegion outer = assertInstanceOf(CmpRegion.class, region);
        assertEquals(CmpRegion.AST__OR, outer.getOperator());
        assertInstanceOf(Circle.class, outer.getRegion2());
        CmpRegion inner = assertInstanceOf(CmpRegion.class, outer.getRegion1());
        assertEquals(CmpRegion.AST__OR, inner.getOperator());
        CmpRegion intersection = assertInstanceOf(CmpRegion.class, inner.getRegion1());
        assertEquals(CmpRegion.AST__AND, intersection.getOperator());
        assertTrue(inner.getRegion2().getNegated());
        assertTrue(region.pointInRegion(new double[] {0.5, 0.0}));
        assertTrue(region.pointInRegion(new double[] {3.0, 0.0}));
        assertFalse(region.pointInRegion(new double[] {5.0, 0.0}));
        // An Intersection needs two members.
        String one = inStc("<Intersection>" + circle(0) + "</Intersection>");
        XmlElement single = element(one, "Intersection");
        AstException err = assertThrows(AstException.class, () -> IvoaRegions.regionReader(chan, single, frm));
        assertEquals(
                "astRead(XmlChan): Failed to read <Intersection> element: contains 1 "
                        + "<Intersection|Union|Negation|AllSky|Circle|Ellipse|Polygon|Convex|Box> element "
                        + "but at least 2 are needed",
                err.getMsgText());
    }

    /** A Circle element of radius 1 m centred on {@code (x, 0)}. */
    private static String circle(int x) {
        return "<Circle unit=\"m\"><Center>" + x + " 0</Center><Radius>1</Radius></Circle>";
    }

    // Derived from the C code, not captured: the limits on three axes, a
    // missing limit left bad, and only the first axis given the unit, in
    // the copy of the Frame and in the Frame, as C sets it.
    @Test
    void ungatedCoord3VecInterval() {
        String text = inStc("<PositionInterval unit=\"m\"><Coord3VecInterval><LoLimit3Vec>1 2 3</LoLimit3Vec>"
                + "</Coord3VecInterval></PositionInterval>");
        XmlElement elem = element(text, "PositionInterval");
        XmlChan chan = chan();
        Frame frm = plainFrame(3);
        Region region = IvoaRegions.positionIntervalReader(chan, elem, frm);
        assertInstanceOf(Interval.class, region);
        assertPoints(new double[][] {{1.0, 2.0, 3.0}, {BAD, BAD, BAD}}, region);
        assertEquals("m", frm.getUnit(1));
        assertFalse(frm.testUnit(2));
        assertEquals("m", region.getUnit(1));
        assertFalse(region.testUnit(3));
    }
}
