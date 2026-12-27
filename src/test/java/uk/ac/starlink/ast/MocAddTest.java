package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/**
 * Mocs made from Regions and pixel masks: against C ({@code oracle/region_moc_add.json}, from
 * {@code tools/oracle_fixtures/region_moc_add_probe.c}), as Rust {@code
 * tests/test_region_moc_add_oracle.rs} does, and the parts of C {@code ast_tester/testmoc.c}, and
 * of Rust {@code tests/test_moc.rs}, that need both.
 */
class MocAddTest {

    private static final JsonNode DATA = ProbeData.load("region_moc_add");

    private static final double DEG = Math.PI / 180.0;

    private static final int NX = 20;
    private static final int NY = 15;

    /** The value of an attribute to leave unset. */
    private static final int NONE = -1;

    private static void assertStatus(int status, Executable call) {
        assertEquals(status, assertThrows(AstException.class, call).getStatus());
    }

    static SkyFrame sky(String system) {
        SkyFrame frame = new SkyFrame();
        frame.setSystem(system);
        return frame;
    }

    static Circle circle(double x, double y, double r) {
        return new Circle(sky("ICRS"), 1, new double[] {x, y}, new double[] {r}, null);
    }

    static Moc ordered(int maxOrder, int minOrder) {
        Moc moc = new Moc();
        if (maxOrder != NONE) {
            moc.setMaxOrder(maxOrder);
        }
        if (minOrder != NONE) {
            moc.setMinOrder(minOrder);
        }
        return moc;
    }

    private static <T extends Region> T negated(T region) {
        region.negate();
        return region;
    }

    private static FrameSet readHeader(String header) {
        FitsChan fc = new FitsChan();
        for (String card : header.split("\n", -1)) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        return (FrameSet) fc.read();
    }

    private static FrameSet wcs(boolean swapped) {
        String header = DATA.get("HEADER").textValue().trim();
        if (swapped) {
            header = header.replace("CTYPE1  = 'RA---TAN'", "CTYPE1  = 'DEC--TAN'")
                    .replace("CTYPE2  = 'DEC--TAN'", "CTYPE2  = 'RA---TAN'")
                    .replace("CRVAL1  = 30.0", "CRVAL1  = 20.0")
                    .replace("CRVAL2  = 20.0", "CRVAL2  = 30.0");
        }
        return readHeader(header);
    }

    /** Each case built as the probe builds it, in the probe's order. */
    private static Map<String, Moc> built() {
        int or = Moc.AST__OR;
        final Map<String, Moc> out = new LinkedHashMap<>();
        Moc c1 = ordered(7, NONE);
        c1.addRegion(or, circle(1.2, 0.3, 0.2));
        out.put("circle", c1);

        Moc c2 = (Moc) c1.copy();
        c2.addRegion(
                Moc.AST__XOR,
                new Polygon(sky("ICRS"), 3, new double[] {1.0, 1.5, 1.4}, new double[] {0.2, 0.1, 0.6}, null));
        out.put("circle_polygon_xor", c2);

        Moc m = (Moc) c1.copy();
        m.addRegion(Moc.AST__AND, negated(circle(1.3, 0.35, 0.1)));
        out.put("and_negated", m);

        Moc c4 = ordered(6, NONE);
        c4.addRegion(or, circle(0.5, 1.45, 0.2));
        out.put("pole", c4);

        m = ordered(6, NONE);
        m.addRegion(or, new Circle(sky("Galactic"), 1, new double[] {2.0, -0.5}, new double[] {0.3}, null));
        out.put("galactic", m);

        m = ordered(6, 3);
        m.addRegion(
                or,
                new Box(
                        new CmpFrame(new SpecFrame(), sky("ICRS")),
                        1,
                        new double[] {5000.0, 1.0, 0.2},
                        new double[] {5100.0, 1.1, 0.3},
                        null));
        out.put("cmpframe_box", m);

        m = ordered(5, 6);
        m.addRegion(or, circle(1.2, 0.3, 0.2));
        out.put("oversample", m);
        m = ordered(5, 5);
        m.addRegion(or, circle(1.2, 0.3, 0.2));
        out.put("equal_orders", m);
        m = ordered(5, 6);
        m.addRegion(or, negated(circle(1.2, 0.3, 0.2)));
        out.put("oversample_negated", m);

        m = ordered(5, NONE);
        m.addRegion(or, c2);
        out.put("moc_lower", m);
        m = ordered(9, NONE);
        m.addRegion(or, c1);
        m.addRegion(Moc.AST__XOR, negated((Moc) c4.copy()));
        out.put("moc_higher_negated", m);
        m = new Moc();
        m.addRegion(or, c2);
        out.put("moc_unset", m);
        m = (Moc) c1.copy();
        m.addRegion(Moc.AST__AND, new Moc());
        out.put("moc_and_empty", m);
        m = new Moc();
        m.addRegion(or, circle(4.0, -0.6, 0.05));
        out.put("auto_order", m);

        addMasks(out, c1);
        return out;
    }

    /** The probe's double array. */
    private static double[] doubles() {
        double[] d = new double[NX * NY];
        for (int iy = 0; iy < NY; iy++) {
            for (int ix = 0; ix < NX; ix++) {
                double x = ix;
                double y = iy;
                d[ix + iy * NX] = (x - 8.0) * (x - 8.0) / 16.0 + (y - 6.0) * (y - 6.0) / 9.0;
            }
        }
        d[3 + 4 * NX] = -999.0;
        d[9 + 6 * NX] = -999.0;
        return d;
    }

    private static void addMasks(Map<String, Moc> out, Moc c1) {
        int[] dims = {NX, NY};
        int or = Moc.AST__OR;
        double[] d = doubles();
        float[] f = new float[NX * NY];
        int[] n = new int[NX * NY];
        for (int iy = 0; iy < NY; iy++) {
            for (int ix = 0; ix < NX; ix++) {
                f[ix + iy * NX] = (float) (0.3 * ix - 0.2 * iy);
                n[ix + iy * NX] = (ix + 2 * iy) % 5;
            }
        }
        FrameSet fs = wcs(false);

        Moc m = new Moc();
        m.addPixelMaskD(or, fs, 4.0, Polygon.AST__GT, false, 0.0, d, dims);
        out.put("mask_gt_d_auto", m);
        m = ordered(11, 8);
        m.addPixelMaskD(or, fs, 3.0, Polygon.AST__LE, true, -999.0, d, dims);
        out.put("mask_le_d_bad", m);
        m = ordered(13, 12);
        m.addPixelMaskI(or, fs, 2, Polygon.AST__EQ, false, 0, n, dims);
        out.put("mask_eq_i", (Moc) m.copy());
        m.addPixelMaskI(Moc.AST__AND, fs, 0, Polygon.AST__NE, false, 0, n, dims);
        out.put("mask_eq_i_and_ne", m);
        m = ordered(10, 9);
        m.addPixelMaskF(Moc.AST__XOR, fs, 1.0f, Polygon.AST__LT, false, 0.0f, f, dims);
        out.put("mask_lt_f_xor", m);
        m = ordered(11, 8);
        m.addPixelMaskD(or, wcs(true), 5.0, Polygon.AST__GE, false, 0.0, d, dims);
        out.put("mask_ge_d_swapped", m);
        m = (Moc) c1.copy();
        m.addPixelMaskD(Moc.AST__AND, fs, 1.0e9, Polygon.AST__GT, false, 0.0, d, dims);
        out.put("mask_and_none", m);
    }

    /** The FNV-1a hash of ASCII text. */
    private static long fnv(String text) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) {
            h = (h ^ text.charAt(i)) * 0x100000001b3L;
        }
        return h;
    }

    @Test
    void addedMocsMatchC() {
        Map<String, Moc> got = built();
        JsonNode cases = DATA.get("CASES");
        assertEquals(cases.size(), got.size());
        for (JsonNode c : cases) {
            String name = c.get(0).textValue();
            Moc moc = got.get(name);
            assertEquals(c.get(1).intValue(), moc.getMaxOrder(), name + ": MaxOrder");
            String dump = ChannelText.dump(moc);
            String want = c.get(5).textValue();
            if (!want.isEmpty()) {
                assertEquals(want, dump, name + ": dump");
            }
            assertEquals(c.get(2).intValue(), moc.getMocLength(), name + ": MocLength");
            assertEquals(ProbeData.toDouble(c.get(3)), moc.getMocArea(), name + ": MocArea");
            assertEquals(c.get(4).bigIntegerValue().longValue(), fnv(dump), name + ": hash of the dump");
        }
    }

    @Test
    void errorsMatchC() {
        Circle plain = new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0}, null);
        assertStatus(DATA.get("NO_SKY").intValue(), () -> new Moc().addRegion(Moc.AST__OR, plain));
        Circle c = circle(1.2, 0.3, 0.2);
        Moc moc = ordered(0, NONE);
        moc.addRegion(Moc.AST__OR, c);
        moc.addPixelMaskD(Moc.AST__OR, wcs(false), 4.0, Polygon.AST__GT, false, 0.0, doubles(), new int[] {NX, NY});
        assertStatus(AstException.AST__BDPAR, () -> moc.addRegion(4, c));
        assertThrows(NullPointerException.class, () -> moc.addRegion(Moc.AST__OR, null));
    }

    // ------------------------------------------------------------------
    // From testmoc.c
    // ------------------------------------------------------------------

    /** The Moc's NUNIQ data read into a new Moc gives the same Moc. */
    private static void checkData(Moc moc) {
        assertSame(moc, dataOf(moc));
    }

    private static Moc dataOf(Moc moc) {
        Moc out = new Moc();
        addData(out, Moc.AST__OR, moc);
        return out;
    }

    private static void addData(Moc to, int cmode, Moc from) {
        Object data = from.getMocData();
        if (data instanceof int[]) {
            to.addMocData(cmode, false, -1, (int[]) data);
        } else {
            to.addMocData(cmode, false, -1, (long[]) data);
        }
    }

    private static void assertSame(Moc a, Moc b) {
        assertEquals(5, a.overlap(b));
        assertTrue(a.astEqual(b));
    }

    /** A 100 by 100 image of the distance from its centre. */
    private static float[] distances() {
        float[] data = new float[10000];
        for (int j = 0; j < 100; j++) {
            for (int i = 0; i < 100; i++) {
                double dx = i + 1.0 - 50.5;
                double dy = j + 1.0 - 50.5;
                data[i + 100 * j] = (float) Math.sqrt(dx * dx + dy * dy);
            }
        }
        return data;
    }

    /** The FrameSet of a cube whose axes, in the order given, are {@code R}A, {@code D}ec and {@code V}elocity. */
    private static FrameSet cube(String axes, double pixels) {
        StringBuilder header = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            int n = i + 1;
            switch (axes.charAt(i)) {
                case 'R':
                    header.append(axis(n, "RA---TAN", 35.0, (pixels + 1.0) / 2.0, -0.01));
                    break;
                case 'D':
                    header.append(axis(n, "DEC--TAN", 55.0, (pixels + 1.0) / 2.0, 0.01));
                    break;
                default:
                    header.append(axis(n, "VRAD", -22.9, 1.0, 1.27))
                            .append("CUNIT")
                            .append(n)
                            .append("  = 'km/s'\n");
                    break;
            }
        }
        return readHeader(header.toString().trim());
    }

    private static String axis(int n, String ctype, double crval, double crpix, double cdelt) {
        return "CTYPE" + n + "  = '" + ctype + "'\nCRVAL" + n + "  = " + crval + "\nCRPIX" + n + "  = " + crpix
                + "\nCDELT" + n + "  = " + cdelt + "\n";
    }

    @Test
    void smallCircle() {
        Moc moc = ordered(18, 11);
        assertEquals("ICRS", moc.getC("System"));
        moc.addRegion(Moc.AST__OR, circle(1.0, 1.0, 0.0002));
        assertEquals(1.485, moc.getMocArea(), 1.0e-3);
        checkData(moc);
    }

    @Test
    void largerCircle() {
        double res = 824.5167;
        final double[] centre = {3.1415927, 0.75};
        Moc moc = ordered(8, 4);
        Circle circle = circle(centre[0], centre[1], 0.5);
        moc.addRegion(Moc.AST__OR, circle);
        assertEquals(res, moc.getMaxRes(), 1.0e-4);
        double[][] bounds = moc.getRegionBounds();
        assertArrayEquals(new double[] {2.4235144, 0.2499916}, bounds[0], 1.0e-6);
        assertArrayEquals(new double[] {3.8596708, 1.2504847}, bounds[1], 1.0e-6);
        double[][] mesh = moc.getRegionMesh(true);
        assertEquals(868, mesh[0].length);
        SkyFrame sf = sky("ICRS");
        for (int i = 0; i < mesh[0].length; i++) {
            assertEquals(0.5, sf.distance(centre, new double[] {mesh[0][i], mesh[1][i]}), 0.7 * DEG * res / 3600.0);
        }
        assertEquals(4, moc.getMocType());
        assertEquals(832, moc.getMocLength());
        assertEquals(832, moc.getMocHeader().getFitsI("NAXIS2"));
        checkData(moc);
        assertTrue(moc.astEqual(moc.copy()));

        assertEquals(5, moc.overlap(circle));
        assertEquals(4, moc.overlap(circle(3.1415927, 0.5, 0.5)));
        assertEquals(1, moc.overlap(circle(3.1415927, -0.5, 0.5)));
        Circle smaller = circle(3.1415927, 0.75, 0.3);
        assertEquals(3, moc.overlap(smaller));
        assertEquals(2, smaller.overlap(moc));
    }

    @Test
    void annulus() {
        Moc moc = ordered(8, 4);
        Circle outer = circle(0.0, 1.57, 0.3);
        moc.addRegion(Moc.AST__OR, outer);
        Circle inner = negated(circle(0.0, 1.57, 0.2));
        moc.addRegion(Moc.AST__AND, inner);
        assertEquals(1.826e6, moc.getMocArea(), 0.001e6);

        Moc moc2 = ordered(8, 4);
        moc2.addRegion(Moc.AST__OR, outer);
        Moc moc3 = ordered(8, 4);
        moc3.addRegion(Moc.AST__OR, inner);
        addData(moc2, Moc.AST__AND, moc3);
        assertSame(moc, moc2);
    }

    @Test
    void pixelMask() {
        Moc moc = new Moc();
        moc.addPixelMaskF(
                Moc.AST__OR, cube("RDV", 100), 10.0f, Polygon.AST__LT, false, 0.0f, distances(), new int[] {100, 100});
        assertEquals("ICRS", moc.getC("System"));
        assertEquals(12.883, moc.getMaxRes(), 1.0e-3);
        double[][] mesh = moc.getRegionMesh(true);
        assertEquals(294, mesh[0].length);
        SkyFrame sf = sky("ICRS");
        double[] centre = {35.0 * DEG, 55.0 * DEG};
        for (int i = 0; i < mesh[0].length; i++) {
            assertEquals(1.745e-3, sf.distance(centre, new double[] {mesh[0][i], mesh[1][i]}), DEG * 0.01);
        }
    }

    @Test
    void mocsOfMocsAndCells() {
        Moc moc = ordered(8, 4);
        moc.addRegion(Moc.AST__OR, circle(0.0, 1.57, 0.3));
        Moc moc2 = new Moc();
        moc2.addRegion(Moc.AST__OR, moc);
        assertSame(moc, moc2);

        Circle outside = negated(circle(0.0, 1.57, 0.2));
        moc2 = ordered(9, 4);
        moc2.addRegion(Moc.AST__OR, outside);
        moc.addRegion(Moc.AST__AND, moc2);
        assertEquals(1.843466e6, moc.getMocArea(), 1.0);
        moc2 = ordered(7, 4);
        moc2.addRegion(Moc.AST__OR, outside);
        moc.addRegion(Moc.AST__AND, moc2);
        assertEquals(1.803054e6, moc.getMocArea(), 1.0);

        Moc moc3 = ordered(moc.getMaxOrder(), NONE);
        for (int i = 0; i < moc.getMocLength(); i++) {
            long[] cell = moc.getCell(i);
            assertTrue(moc.testCell((int) cell[0], cell[1], false), "cell " + i);
            moc3.addCell(Moc.AST__OR, (int) cell[0], cell[1]);
        }
        assertSame(moc, moc3);
        assertFalse(moc.testCell(8, 123456, false));
    }

    static void assertCells(String expected, Moc moc) {
        Moc want = ordered(moc.getMaxOrder(), NONE);
        want.addMocString(Moc.AST__OR, false, -1, expected);
        assertTrue(moc.astEqual(want), () -> expected + " expected, not " + moc.getMocString(false));
    }

    @Test
    void orderZeroIsSearchedAtTheCentresOfItsCells() {
        double lat = Math.asin(2.0 / 3.0);
        Moc moc = ordered(0, NONE);
        moc.addRegion(Moc.AST__OR, circle(45.0 * DEG, lat, 30.0 * DEG));
        assertCells("0/0", moc);
        moc = ordered(0, NONE);
        moc.addRegion(Moc.AST__OR, circle(0.0, 90.0 * DEG, 100.0 * DEG));
        assertCells("0/0-7", moc);

        FrameSet wcs =
                readHeader((axis(1, "RA---TAN", 45.0, 10.5, -0.1) + axis(2, "DEC--TAN", lat / DEG, 10.5, 0.1)).trim());
        float[] data = new float[400];
        Arrays.fill(data, 1.0f);
        moc = ordered(0, NONE);
        moc.addPixelMaskF(Moc.AST__OR, wcs, 0.0f, Polygon.AST__GT, false, 0.0f, data, new int[] {20, 20});
        assertCells("0/0", moc);
    }

    @Test
    void anOversampledNegationIsWithinTheSky() {
        Moc over = ordered(5, 6);
        over.addRegion(Moc.AST__OR, negated(circle(1.2, 0.3, 0.2)));
        double arcmin = 180.0 * 60.0 / Math.PI;
        assertTrue(over.getMocArea() <= 4.0 * Math.PI * arcmin * arcmin);
    }

    @Test
    void aSkyFrameThatCannotBeConvertedIsRefused() {
        SkyFrame unknown = sky("Unknown");
        Circle circle = new Circle(unknown, 0, new double[] {0.2, 0.3}, new double[] {0.2, 0.32}, null);
        Moc moc = ordered(8, NONE);
        moc.addCell(Moc.AST__OR, 2, 7);
        final Moc before = (Moc) moc.copy();
        AstException e = assertThrows(AstException.class, () -> moc.addRegion(Moc.AST__OR, circle));
        assertEquals(AstException.AST__NOCNV, e.getStatus());
        assertTrue(e.getMessage().contains("(System=Unknown) to ICRS."), e.getMessage());

        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        FrameSet wcs = new FrameSet(grid);
        wcs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 0.001), unknown);
        e = assertThrows(
                AstException.class,
                () -> moc.addPixelMaskF(
                        Moc.AST__OR, wcs, 0.0f, Polygon.AST__GT, false, 0.0f, new float[] {1, 1, 1, 1}, new int[] {2, 2
                        }));
        assertEquals(AstException.AST__NOCNV, e.getStatus());
        assertTrue(e.getMessage().contains("(System=Unknown) to ICRS."), e.getMessage());
        assertTrue(moc.astEqual(before));

        Moc fresh = new Moc();
        assertThrows(AstException.class, () -> fresh.addRegion(Moc.AST__OR, circle));
        assertFalse(fresh.test("MaxOrder"), "MaxOrder was set by a search that failed");
    }

    // ------------------------------------------------------------------
    // What the documentation of each says
    // ------------------------------------------------------------------

    @Test
    void theRegionIsUnchanged() {
        Circle c = negated(circle(1.2, 0.3, 0.2));
        c.setMeshSize(20);
        c.setClosed(false);
        final String before = ChannelText.dump(c);
        ordered(8, NONE).addRegion(Moc.AST__OR, c);
        assertEquals(before, ChannelText.dump(c));
        assertEquals(20, c.getMeshSize());
        assertTrue(c.getNegated());
        assertFalse(c.getClosed());
    }

    @Test
    void aRegionTooSmallForAnyOrderIsRefused() {
        Moc moc = new Moc();
        assertStatus(AstException.AST__INVAR, () -> moc.addRegion(Moc.AST__OR, circle(1.0, 0.5, 1.0e-7)));
        assertFalse(moc.test("MaxOrder"));
        assertEquals(0, moc.getMocLength());
    }

    /** The highest order there is, whose cells are 0.4 milli-arc-seconds wide. */
    @Test
    void aSmallCircleIsFoundAtTheHighestOrder() {
        Moc moc = ordered(27, NONE);
        moc.addRegion(Moc.AST__OR, circle(6.2831853, -1.2, 1.0e-7));
        double arcmin = 180.0 * 60.0 / Math.PI;
        double area = Math.PI * 1.0e-14 * arcmin * arcmin;
        assertEquals(area, moc.getMocArea(), 0.05 * area);
    }

    /** C's NegateRanges leaves no ranges as they are, so the complement of no cells is no cells. */
    @Test
    void aCircleOfTheWholeSkyGivesAnEmptyMoc() {
        Moc moc = ordered(4, NONE);
        moc.addRegion(Moc.AST__OR, circle(0.0, 0.0, Math.PI));
        assertEquals(0, moc.getMocLength());
    }

    @Test
    void aMocCanBeAddedToItself() {
        Moc moc = ordered(6, NONE);
        moc.addRegion(Moc.AST__OR, circle(1.0, 0.5, 0.2));
        final Moc before = (Moc) moc.copy();
        moc.addRegion(Moc.AST__AND, moc);
        assertTrue(moc.astEqual(before));
        moc.addRegion(Moc.AST__OR, moc);
        assertTrue(moc.astEqual(before));
        moc.addRegion(Moc.AST__XOR, moc);
        assertEquals(0, moc.getMocLength());
    }

    @Test
    void theSkyAxesOfACubeCanBeAnyOfItsAxes() {
        float[] data = new float[400];
        Arrays.fill(data, 1.0f);
        data[1] = 0.0f;
        for (String[] pair : new String[][] {{"RDV", "VRD", "RVD"}, {"DRV", "VDR", "DVR"}}) {
            Moc want = new Moc();
            want.addPixelMaskF(
                    Moc.AST__OR, cube(pair[0], 20), 0.5f, Polygon.AST__GT, false, 0.0f, data, new int[] {20, 20});
            assertEquals(14, want.getMaxOrder());
            assertNotEquals(0, want.getMocLength());
            for (String axes : pair) {
                Moc moc = new Moc();
                moc.addPixelMaskF(
                        Moc.AST__OR, cube(axes, 20), 0.5f, Polygon.AST__GT, false, 0.0f, data, new int[] {20, 20});
                assertTrue(moc.astEqual(want), axes);
            }
        }
    }

    private static Moc mask(Number value, int oper, Number bad, Object array) {
        Moc moc = ordered(13, 12);
        moc.addPixelMask(Moc.AST__OR, wcs(false), value, oper, bad != null, bad, array, new int[] {4, 2});
        return moc;
    }

    @Test
    void theTypedFormsAndTheGenericFormAgree() {
        int[] dims = {4, 2};
        FrameSet wcs = wcs(false);
        int[] v = {1, 7, 3, 9, 7, 7, 2, 5};
        byte[] b = new byte[8];
        short[] s = new short[8];
        long[] l = new long[8];
        float[] f = new float[8];
        double[] d = new double[8];
        for (int i = 0; i < 8; i++) {
            b[i] = (byte) v[i];
            s[i] = (short) v[i];
            l[i] = v[i];
            f[i] = v[i];
            d[i] = v[i];
        }
        int or = Moc.AST__OR;
        int ge = Polygon.AST__GE;
        Moc want = ordered(13, 12);
        want.addPixelMaskI(or, wcs, 3, ge, true, 7, v, dims);
        assertNotEquals(0, want.getMocLength());
        Moc[] typed = new Moc[5];
        for (int i = 0; i < 5; i++) {
            typed[i] = ordered(13, 12);
        }
        typed[0].addPixelMaskB(or, wcs, (byte) 3, ge, true, (byte) 7, b, dims);
        typed[1].addPixelMaskS(or, wcs, (short) 3, ge, true, (short) 7, s, dims);
        typed[2].addPixelMaskL(or, wcs, 3L, ge, true, 7L, l, dims);
        typed[3].addPixelMaskF(or, wcs, 3.0f, ge, true, 7.0f, f, dims);
        typed[4].addPixelMaskD(or, wcs, 3.0, ge, true, 7.0, d, dims);
        for (Moc moc : typed) {
            assertTrue(moc.astEqual(want));
        }
        assertTrue(mask((byte) 3, ge, (byte) 7, b).astEqual(want));
        assertTrue(mask((short) 3, ge, (short) 7, s).astEqual(want));
        assertTrue(mask(3, ge, 7, v).astEqual(want));
        assertTrue(mask(3L, ge, 7L, l).astEqual(want));
        assertTrue(mask(3.0f, ge, 7.0f, f).astEqual(want));
        assertTrue(mask(3.0, ge, 7.0, d).astEqual(want));
        assertFalse(mask(3, ge, null, v).astEqual(want));
        assertThrows(IllegalArgumentException.class, () -> mask(3, ge, 7, d));
        assertThrows(IllegalArgumentException.class, () -> mask(3.0, ge, 7, d));
        assertThrows(IllegalArgumentException.class, () -> mask(3, ge, 7, "text"));
    }

    @Test
    void pixelsAreComparedInTheirOwnType() {
        long big = 1L << 53;
        long[] l = {big, big + 1, big, big, big, big, big, big};
        Moc one = mask(big, Polygon.AST__GT, null, l);
        assertNotEquals(0, one.getMocLength());
        assertTrue(one.astEqual(mask(1, Polygon.AST__EQ, null, new int[] {0, 1, 0, 0, 0, 0, 0, 0})));

        double nan = Double.NaN;
        double[] d = {nan, 1.0, nan, 1.0, 1.0, 1.0, 1.0, 1.0};
        for (int oper :
                new int[] {Polygon.AST__LT, Polygon.AST__LE, Polygon.AST__EQ, Polygon.AST__GE, Polygon.AST__GT}) {
            assertEquals(0, mask(nan, oper, null, d).getMocLength(), "oper " + oper);
        }
        Moc all = mask(0, Polygon.AST__EQ, null, new int[8]);
        assertTrue(mask(nan, Polygon.AST__NE, null, d).astEqual(all));
        // A bad value of NaN is equal to no pixel.
        assertTrue(mask(5.0, Polygon.AST__NE, nan, d).astEqual(all));
    }

    @Test
    void aMaskIsCheckedBeforeItIsUsed() {
        FrameSet wcs = wcs(false);
        Moc moc = new Moc();
        int or = Moc.AST__OR;
        int gt = Polygon.AST__GT;
        assertStatus(
                AstException.AST__INVAR,
                () -> moc.addPixelMaskI(or, wcs, 0, gt, false, 0, new int[10], new int[] {0, 5}));
        assertStatus(
                AstException.AST__INVAR,
                () -> moc.addPixelMaskI(or, wcs, 0, gt, false, 0, new int[9], new int[] {2, 5}));
        assertStatus(
                AstException.AST__INVAR,
                () -> moc.addPixelMaskI(or, wcs, 0, gt, false, 0, new int[9], new int[] {65536, 65536}));
        assertStatus(
                AstException.AST__DIMIN, () -> moc.addPixelMaskI(or, wcs, 0, gt, false, 0, new int[9], new int[] {2}));
        assertStatus(
                AstException.AST__OPRIN,
                () -> moc.addPixelMaskI(or, wcs, 0, 1, false, 0, new int[10], new int[] {2, 5}));
        assertStatus(
                AstException.AST__BDPAR,
                () -> moc.addPixelMaskI(0, wcs, 0, gt, false, 0, new int[10], new int[] {2, 5}));
        FrameSet plain = new FrameSet(new Frame(2));
        assertStatus(
                AstException.AST__NOSKY,
                () -> moc.addPixelMaskI(or, plain, 0, gt, false, 0, new int[10], new int[] {2, 5}));
        assertFalse(moc.test("MaxOrder"));
        assertEquals(0, moc.getMocLength());
    }

    /**
     * testmoc.c {@code checkStcsFigure}: the figure of the STC-S paper has the same cells whether or
     * not every cell is tested, and the number C finds at MaxOrder 12.
     */
    @Test
    void theFigureOfTheStcsPaper() throws IOException {
        Region figure = (Region) StcsCorpusTest.reader(StcsCorpus.text("adass2010-figure1"), true, false, false)
                .read();
        Moc every = ordered(10, 10);
        every.addRegion(Moc.AST__OR, figure);
        assertTrue(every.getMocLength() >= 1000);
        Moc moc = ordered(10, NONE);
        moc.addRegion(Moc.AST__OR, figure);
        assertEquals(every.getMocString(false), moc.getMocString(false));
        moc = ordered(12, NONE);
        moc.addRegion(Moc.AST__OR, figure);
        assertEquals(37009, moc.getMocLength());
    }
}
