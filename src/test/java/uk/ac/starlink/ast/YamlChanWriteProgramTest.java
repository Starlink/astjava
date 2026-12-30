package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Writing ASDF as C's test program {@code testyamlchan.c} does, with its Objects, values and tolerances.
 * Each test is named for the function of that program it follows.
 */
class YamlChanWriteProgramTest {

    private static final double[] ROTATION = {0.6, -0.8, 0.8, 0.6};

    // ------------------------------------------------------------------
    // Building Objects
    // ------------------------------------------------------------------

    private static CmpMap series(Mapping a, Mapping b) {
        return new CmpMap(a, b, true);
    }

    private static CmpMap parallel(Mapping a, Mapping b) {
        return new CmpMap(a, b, false);
    }

    private static ShiftMap shift(double... offsets) {
        return new ShiftMap(offsets);
    }

    private static ZoomMap zoom(int naxes, double factor) {
        return new ZoomMap(naxes, factor);
    }

    private static MatrixMap matrix2(double... elements) {
        return new MatrixMap(2, 2, 0, elements);
    }

    private static <T extends Mapping> T inverted(T map) {
        map.invert();
        return map;
    }

    private static Frame domain(int naxes, String domain) {
        Frame frame = new Frame(naxes);
        frame.setDomain(domain);
        return frame;
    }

    private static SkyFrame sky(String system) {
        SkyFrame frame = new SkyFrame();
        frame.setSystem(system);
        return frame;
    }

    private static FrameSet joined(Frame base, Mapping map, Frame current) {
        FrameSet fs = new FrameSet(base);
        fs.addFrame(FrameSet.AST__BASE, map, current);
        return fs;
    }

    private static FrameSet plain(Mapping map) {
        return YamlWriteCases.plain(map);
    }

    private static Mapping baseToCurrent(FrameSet fs) {
        return fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
    }

    // ------------------------------------------------------------------
    // Writing and comparing
    // ------------------------------------------------------------------

    private static MemoryYamlChan asdf() {
        MemoryYamlChan chan = new MemoryYamlChan();
        chan.setYamlEncoding("ASDF");
        return chan;
    }

    private static String written(AstObject obj) throws IOException {
        MemoryYamlChan chan = asdf();
        assertEquals(1, chan.write(obj));
        return chan.text();
    }

    private static void assertNotWritten(AstObject obj) throws IOException {
        MemoryYamlChan chan = asdf();
        assertEquals(0, chan.write(obj));
        assertEquals("", chan.text());
    }

    private static FrameSet read(String text) throws IOException {
        return (FrameSet) new MemoryYamlChan(text).read();
    }

    private static FrameSet writtenAndRead(FrameSet fs) throws IOException {
        return read(written(fs));
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    private static void assertContains(String text, String... parts) {
        for (String part : parts) {
            assertTrue(text.contains(part), part + " is not in\n" + text);
        }
    }

    private static void assertLacks(String text, String... parts) {
        for (String part : parts) {
            assertFalse(text.contains(part), part + " is in\n" + text);
        }
    }

    private static double[][] tran(Mapping map, double[][] in, boolean forward) {
        return map.tranP(in[0].length, in.length, in, forward, forward ? map.getNout() : map.getNin());
    }

    private static void assertClose(double[][] want, double[][] got, double tol) {
        assertEquals(want.length, got.length);
        for (int i = 0; i < want.length; i++) {
            assertArrayEquals(want[i], got[i], tol, "axis " + (i + 1));
        }
    }

    /** C's {@code check_same_tran}: three points of two axes. */
    private static void assertSameTran(Mapping map, Mapping map2, boolean inverse, double tol) {
        double[][] in = {{0.1, 1.0, 3.0}, {0.5, -0.2, 1.2}};
        double[][] out = tran(map, in, true);
        assertClose(out, tran(map2, in, true), tol);
        if (inverse) {
            assertClose(tran(map, out, false), tran(map2, out, false), tol);
        }
    }

    /** C's {@code check_written_fs}: three points, in each direction the FrameSet defines. */
    private static void assertWrittenFs(FrameSet fs) throws IOException {
        Mapping map = baseToCurrent(fs);
        Mapping map2 = baseToCurrent(writtenAndRead(fs));
        for (boolean forward : new boolean[] {true, false}) {
            if (forward ? map.getTranForward() : map.getTranInverse()) {
                double[][] in = new double[forward ? map.getNin() : map.getNout()][3];
                for (int i = 0; i < in.length; i++) {
                    for (int j = 0; j < 3; j++) {
                        in[i][j] = 0.1 + 0.4 * j + 0.13 * i;
                    }
                }
                double[][] want = tran(map, in, forward);
                double[][] got = tran(map2, in, forward);
                for (int i = 0; i < want.length; i++) {
                    for (int j = 0; j < 3; j++) {
                        double w = want[i][j];
                        double tol = w == AstObject.AST__BAD ? 0.0 : 1.0E-9 * (1.0 + Math.abs(w));
                        assertEquals(w, got[i][j], tol, "forward " + forward + " axis " + (i + 1));
                    }
                }
            }
        }
    }

    /** C's {@code roundtrip_check}: forward on a grid of five values on each axis. */
    private static String assertRoundTrip(Mapping map, double[] lbnd, double[] ubnd) throws IOException {
        int nin = lbnd.length;
        double[][] in = new double[nin][nin == 1 ? 5 : 25];
        for (int k = 0; k < in[0].length; k++) {
            int[] step = nin == 1 ? new int[] {k} : new int[] {k / 5, k % 5};
            for (int i = 0; i < nin; i++) {
                in[i][k] = lbnd[i] + (ubnd[i] - lbnd[i]) * step[i] / 4.0;
            }
        }
        FrameSet fs = plain(map);
        String text = written(fs);
        double[][] want = tran(fs, in, true);
        for (double[] axis : want) {
            for (double v : axis) {
                assertNotEquals(AstObject.AST__BAD, v);
            }
        }
        assertClose(want, tran(read(text), in, true), 1.0E-10);
        return text;
    }

    /** C's {@code check_equal_transforms}. */
    private static void assertEqualTransforms(FrameSet fs, FrameSet fs2) {
        double[][] in = {{-25.0, -200.0, -100.0, 10.0, 150.0, 100.0}, {0.0, 0.0, -250.0, -20.0, 250.0, 250.0}};
        double[][] out = tran(fs, in, true);
        double[][] out2 = tran(fs2, in, true);
        assertClose(out, out2, 1.0E-12);
        assertClose(tran(fs, out, false), tran(fs, out2, false), 1.0E-8);
    }

    private static FrameSet nativeFixture(String name) {
        return (FrameSet) ChannelText.read(Fixtures.read("programs/testyamlchan/" + name));
    }

    // ------------------------------------------------------------------
    // Files written and read back
    // ------------------------------------------------------------------

    /** The document goes from one file to another, as a program that copies a WCS has it. */
    @Test
    void asdfHeader(@TempDir Path dir) throws IOException {
        Path out = dir.resolve("asdf_header_test.asdf");
        YamlChan chan = new YamlChan();
        chan.setSourceFile(YamlChanProgramTest.fixture("imaging_wcs.asdf").toString());
        chan.setSinkFile(out.toString());
        assertEquals(1, chan.write(chan.read()));
        chan.clear("SinkFile");
        assertEquals(
                Arrays.asList(
                        "#ASDF 1.0.0",
                        "#ASDF_STANDARD 1.5.0",
                        "%YAML 1.1",
                        "%TAG ! tag:stsci.edu:asdf/",
                        "--- !core/asdf-1.1.0"),
                Files.readAllLines(out, StandardCharsets.UTF_8).subList(0, 5));
    }

    @Test
    void imagingWcsRoundtrip() throws IOException {
        FrameSet fs = YamlChanProgramTest.read(YamlChanProgramTest.fixture("imaging_wcs.asdf"));
        MemoryYamlChan chan = new MemoryYamlChan(written(fs));
        YamlChanProgramTest.assertImagingWcs((FrameSet) chan.read());
        assertEquals("ASDF", chan.getYamlEncoding());
    }

    private static void assertTansipWcs(FrameSet fs) {
        double[][] in = {{-25.0, -200.0, -100.0, 10.0, 150.0, 100.0}, {0.0, 0.0, -250.0, -20.0, 250.0, 250.0}};
        double[][] want = {
            {
                0.7408749950008373,
                0.7397105172925298,
                0.7404083214098485,
                0.7411104249728614,
                0.7420090246546116,
                0.741675898352057
            },
            {
                0.7658201704375505,
                0.7658040776691578,
                0.7646142651379874,
                0.7657273765608887,
                0.7670347808637439,
                0.7670304352978341
            }
        };
        double[][] out = tran(fs, in, true);
        assertClose(want, out, 1.0E-12);
        assertClose(in, tran(fs, out, false), 1.0E-8);
    }

    @Test
    void tansipWcsRoundtrip() throws IOException {
        FrameSet fs = nativeFixture("tanSipWcs.txt");
        assertTansipWcs(fs);
        assertTansipWcs(writtenAndRead(fs));
    }

    @Test
    void lsstWcsRoundtrip() throws IOException {
        FrameSet fs = nativeFixture("lsst_wcs.txt");
        assertEqualTransforms(fs, writtenAndRead(fs));
    }

    @Test
    void sphmapRoundtrip() throws IOException {
        double s = 1.0 / Math.sqrt(3.0);
        double[][] in = {{1.0, 0.0, s}, {0.0, 1.0, s}, {0.0, 0.0, s}};
        FrameSet fs = joined(domain(3, "CART3D"), new SphMap(), domain(2, "SPH"));
        double[][] want = tran(fs, in, true);
        FrameSet fs2 = writtenAndRead(fs);
        assertClose(want, tran(fs2, in, true), 1.0E-10);
        assertClose(want, tran(writtenAndRead(fs2), in, true), 1.0E-10);
    }

    private static MathMap division() {
        MathMap map = new MathMap(2, 1, new String[] {"q=p/r"}, new String[] {"p", "r"});
        map.setSimpFI(false);
        map.setSimpIF(false);
        return map;
    }

    @Test
    void divideRoundtrip() throws IOException {
        int[] ones = {1, 1, 1};
        PermMap fork = new PermMap(3, null, 6, new int[] {1, 2, 3, 1, 2, 3}, null);
        PermMap mapa = new PermMap(3, new int[] {1, 2, 3}, 3, new int[] {1, 2, 3}, null);
        PermMap mapb = new PermMap(3, ones, 3, ones, null);
        PermMap interleave = new PermMap(6, new int[] {1, 3, 5, 2, 4, 6}, 6, new int[] {1, 4, 2, 5, 3, 6}, null);
        Mapping map = series(
                series(series(fork, parallel(mapa, mapb)), interleave),
                parallel(parallel(division(), division()), division()));
        FrameSet fs = joined(domain(3, "PIXEL"), map, domain(3, "PROJ"));
        double[][] in = {{1.0, 2.0, 4.0, 8.0}, {3.0, 6.0, 5.0, 4.0}, {2.0, 8.0, 1.0, 4.0}};
        double[][] want = {{1.0, 1.0, 1.0, 1.0}, {3.0, 3.0, 1.25, 0.5}, {2.0, 4.0, 0.25, 0.5}};
        for (int i = 0; i < 3; i++) {
            assertClose(want, tran(fs, in, true), 1.0E-10);
            fs = writtenAndRead(fs);
        }
    }

    @Test
    void affineRoundtrip() throws IOException {
        FrameSet fs = plain(series(matrix2(ROTATION), shift(100.0, -50.0)));
        assertEqualTransforms(fs, writtenAndRead(fs));
    }

    private static ChebyMap cheby(int naxes, double[] coeffs, double[] lbnd, double[] ubnd) {
        return new ChebyMap(
                naxes, naxes, coeffs.length / (2 + naxes), coeffs, 0, new double[0], lbnd, ubnd, null, null);
    }

    @Test
    void chebymapRoundtrips() throws IOException {
        double[] lb1 = {10.0};
        double[] ub1 = {0.0};
        String text = assertRoundTrip(cheby(1, new double[] {1.0, 1.0, 1.0, 0.25, 1.0, 3.0}, lb1, ub1), lb1, ub1);
        assertContains(text, "chebyshev");
        double[] lb2 = {10.0, -1.0};
        double[] ub2 = {0.0, 1.0};
        double[] c2 = {1.0, 1.0, 1.0, 0.0, 0.25, 1.0, 3.0, 0.0, 1.0, 2.0, 0.0, 1.0};
        assertRoundTrip(cheby(2, c2, lb2, ub2), lb2, ub2);
        double[] lb3 = {-2.0, 3.0};
        double[] ub3 = {2.0, 5.0};
        double[] c3 = {1.0, 1.0, 1.0, 0.0, 0.1, 1.0, 1.0, 1.0, 7.0, 2.0, 0.0, 0.0};
        assertRoundTrip(cheby(2, c3, lb3, ub3), lb3, ub3);
    }

    @Test
    void constantPolynomial() throws IOException {
        PolyMap map = new PolyMap(1, 1, 1, new double[] {7.0, 1.0, 0.0}, 0, new double[0]);
        String text = assertRoundTrip(map, new double[] {0.0}, new double[] {4.0});
        assertContains(text, "data: [7.0, 0.0]\n");
    }

    @Test
    void earthlocation() throws IOException {
        SkyFrame azel = sky("AZEL");
        azel.set("ObsLat=19.8, ObsLon=-155.5, ObsAlt=4200, Epoch=2020.5");
        Frame back =
                writtenAndRead(joined(domain(2, "PIXEL"), new UnitMap(2), azel)).getFrame(FrameSet.AST__CURRENT);
        assertInstanceOf(SkyFrame.class, back);
        assertEquals("AZEL", back.getSystem());
        assertTrue(back.test("ObsLat") && back.test("ObsLon"));
    }

    @Test
    void fitswcsImagingRoundtrip() throws IOException {
        FrameSet fs = YamlChanProgramTest.read(YamlChanProgramTest.fixture("fitswcs_imaging.asdf"));
        for (int i = 0; i < 2; i++) {
            String text = written(fs);
            assertContains(text, "gwcs/fitswcs_imaging-");
            fs = read(text);
            YamlChanProgramTest.assertFitswcsImaging(fs);
        }
    }

    @Test
    void fitswcsImagingHandbuilt() throws IOException {
        double ra = 270.0 * YamlChanProgramTest.DEG;
        double dec = 64.6023730065 * YamlChanProgramTest.DEG;
        double ca = Math.cos(ra);
        double sa = Math.sin(ra);
        double cd = Math.cos(dec);
        double sd = Math.sin(dec);
        double[] rotation = {ca * sd, -sa, ca * cd, sa * sd, ca, sa * cd, -cd, 0.0, sd};
        double cdelt = 1.5277777777777777e-05;
        Mapping map = shift(-12099.5, 88700.5);
        for (Mapping part : new Mapping[] {
            matrix2(1.0, 0.0, -0.0, 1.0),
            new MatrixMap(2, 2, 1, new double[] {cdelt, cdelt}),
            zoom(2, YamlChanProgramTest.DEG),
            inverted(new WcsMap(2, WcsMap.AST__TAN, 1, 2)),
            inverted(new SphMap()),
            new MatrixMap(3, 3, 0, rotation),
            new SphMap()
        }) {
            map = series(map, part);
        }
        FrameSet fs = joined(domain(2, "PIXEL"), map, sky("ICRS"));
        YamlChanProgramTest.assertFitswcsImaging(fs);
        String text = written(fs);
        assertLacks(text, "fitswcs_imaging");
        YamlChanProgramTest.assertFitswcsImaging(read(text));
    }

    private static FrameSet projection(int type, String attributes) {
        WcsMap map = new WcsMap(2, type, 1, 2);
        map.set(attributes);
        map.invert();
        return plain(map);
    }

    @Test
    void zenithalPerspectiveRoundtrip() throws IOException {
        String text = written(projection(WcsMap.AST__AZP, "PV2_1=2.0, PV2_2=30.0"));
        assertContains(text, "!transform/zenithal_perspective-1.3.0", "mu: 2.0", "gamma: 30.0");
        assertLacks(text, "slant_zenithal_perspective");
        WcsMap map = YamlChanProgramTest.findWcsMap(baseToCurrent(read(text)));
        assertNotNull(map);
        assertEquals(WcsMap.AST__AZP, map.getI("WcsType"));
        assertEquals(2.0, map.getD("PV2_1"), 1.0E-12);
        assertEquals(30.0, map.getD("PV2_2"), 1.0E-12);
        text = written(projection(WcsMap.AST__SZP, "PV2_1=2.0, PV2_2=10.0, PV2_3=60.0"));
        assertContains(text, "!transform/slant_zenithal_perspective-");
    }

    @Test
    void permmapCycleRoundtrip() throws IOException {
        assertWrittenFs(plain(new PermMap(3, new int[] {3, 1, 2}, 3, new int[] {2, 3, 1}, null)));
    }

    // ------------------------------------------------------------------
    // What ASDF cannot hold
    // ------------------------------------------------------------------

    /** A MathMap of two inputs and outputs. */
    private static MathMap mathMap() {
        return new MathMap(2, 2, new String[] {"y1 = x1 + x2", "y2 = x2"}, new String[] {"x1 = y1 - y2", "x2 = y2"});
    }

    @Test
    void writeUnsupportedFrame() throws IOException {
        SpecFrame wave = new SpecFrame();
        wave.setSystem("WAVELEN");
        assertNotWritten(wave);
    }

    @Test
    void writeUnwritableSteps() throws IOException {
        assertNotWritten(joined(new Frame(2), mathMap(), sky("ICRS")));
        assertNotWritten(joined(sky("ICRS"), mathMap(), sky("ICRS")));
        assertNotWritten(plain(mathMap()));
    }

    @Test
    void writeSkyframeNoAsdf() throws IOException {
        for (String system : new String[] {"HELIOECLIPTIC", "UNKNOWN"}) {
            assertNotWritten(sky(system));
            assertNotWritten(joined(sky(system), new UnitMap(2), domain(2, "PIXEL")));
            assertNotWritten(joined(domain(2, "PIXEL"), new UnitMap(2), sky(system)));
        }
    }

    @Test
    void writePolymapEmptyOutput() throws IOException {
        for (double out : new double[] {1.0, 2.0}) {
            double[] coeffs = {1.0, out, 1.0, 0.0, 2.0, out, 0.0, 1.0};
            assertNotWritten(new PolyMap(2, 2, 2, coeffs, 0, new double[0]));
        }
    }

    @Test
    void writeMatrixmapBadElement() throws IOException {
        MatrixMap map = inverted(new MatrixMap(2, 2, 1, new double[] {2.0, 0.0}));
        assertNotWritten(plain(map));
        assertNotWritten(plain(series(map, shift(1.0, 2.0))));
    }

    @Test
    void writeMatrixmapSingularInverted() throws IOException {
        for (double[] elements : new double[][] {{1.0, 2.0, 2.0, 4.0}, {1.0, 2.0, 3.0, 4.0}}) {
            MatrixMap map = inverted(matrix2(elements));
            for (Mapping whole : new Mapping[] {map, series(map, shift(3.0, 5.0))}) {
                if (elements[2] == 2.0) {
                    assertNotWritten(whole);
                    assertNotWritten(plain(whole));
                } else {
                    written(whole);
                    assertSameTran(whole, baseToCurrent(writtenAndRead(plain(whole))), true, 1.0E-12);
                }
            }
        }
    }

    @Test
    void writeCmpmapPatternError() throws IOException {
        MatrixMap map = new MatrixMap(2, 3, 0, new double[] {1.0, 2.0, 3.0, 4.0, 5.0, 6.0});
        assertNotWritten(parallel(map, shift(3.0, 5.0)));
    }

    // ------------------------------------------------------------------
    // Divides
    // ------------------------------------------------------------------

    /**
     * A divide of {@code a} by {@code b}, as C's {@code divide_of} makes it: with {@code a}, {@code b} or
     * the CmpMap of both used in the direction that its own Invert does not show if {@code hide} is 1, 2
     * or 3.
     */
    private static CmpMap divideOf(Mapping a, Mapping b, int hide) {
        Mapping[] hidden = {null, a, b};
        if (hide == 1 || hide == 2) {
            hidden[hide].invert();
        }
        CmpMap both = parallel(a, b);
        if (hide == 1 || hide == 2) {
            hidden[hide].invert();
        }
        PermMap fork = new PermMap(2, null, 4, new int[] {1, 2, 1, 2}, null);
        int[] perm = {1, 3, 2, 4};
        if (hide == 3) {
            both.invert();
        }
        CmpMap start = series(fork, both);
        if (hide == 3) {
            both.invert();
        }
        return series(series(start, new PermMap(4, perm, 4, perm, null)), parallel(division(), division()));
    }

    /** Two LutMaps in parallel. */
    private static CmpMap lutPair() {
        double[] lut = {1.0, 2.0, 4.0};
        return parallel(new LutMap(lut, 1.0, 1.0), new LutMap(lut, 1.0, 1.0));
    }

    @Test
    void writeDivideUnwritableOperand() throws IOException {
        assertNotWritten(plain(divideOf(lutPair(), shift(3.0, 5.0), 0)));
        assertNotWritten(plain(divideOf(zoom(2, 2.0), lutPair(), 0)));
    }

    @Test
    void writeDivideUnwritableInverse() throws IOException {
        TranMap map = new TranMap(divideOf(zoom(2, 2.0), shift(3.0, 5.0), 0), inverted(lutPair()));
        assertNotWritten(map);
        assertNotWritten(plain(map));
    }

    @Test
    void writeDivideHiddenInversion() throws IOException {
        for (int hide = 1; hide <= 3; hide++) {
            CmpMap map = divideOf(zoom(2, 2.0), shift(3.0, 5.0), hide);
            String text = written(plain(map));
            assertContains(text, "transform/divide-");
            assertSameTran(map, baseToCurrent(read(text)), false, 1.0E-12);
        }
    }

    @Test
    void writeDivideInverted() throws IOException {
        FrameSet back = writtenAndRead(plain(divideOf(zoom(2, 2.0), shift(3.0, 5.0), 0)));
        Mapping map = inverted(baseToCurrent(back));
        assertNotWritten(map);
        assertNotWritten(joined(domain(2, "WORLD"), map, domain(2, "PIXEL")));
    }

    @Test
    void writeDividePermuted() throws IOException {
        int[][][] perms = {{{2, 1, 1, 2}, {1, 3, 2, 4}}, {{1, 2, 1, 2}, {1, 2, 3, 4}}};
        for (int[][] perm : perms) {
            PermMap fork = new PermMap(2, null, 4, perm[0], null);
            PermMap interleave = new PermMap(4, perm[1], 4, perm[1], null);
            Mapping map = series(
                    series(series(fork, parallel(zoom(2, 2.0), shift(3.0, 5.0))), interleave),
                    parallel(division(), division()));
            MemoryYamlChan chan = asdf();
            chan.write(map);
            assertLacks(chan.text(), "transform/divide-");
        }
    }

    // ------------------------------------------------------------------
    // Affines, rotations and shared Mappings
    // ------------------------------------------------------------------

    @Test
    void writeParallelAffine() throws IOException {
        CmpMap map = parallel(matrix2(ROTATION), shift(1.0, -2.0));
        assertWrittenFs(plain(map));
        assertWrittenFs(plain(parallel(parallel(map, zoom(1, 2.0)), shift(3.0))));
    }

    @Test
    void writeAffineAfterInvertedWrite() throws IOException {
        CmpMap map = series(matrix2(ROTATION), shift(100.0, -50.0));
        map.invert();
        assertContains(written(map), "compose");
        map.invert();
        String text = written(map);
        assertContains(text, "affine");
        assertLacks(text, "compose");
    }

    /** C's {@code shift_matrix}: an affine when it is inverted. */
    private static CmpMap shiftMatrix() {
        return series(shift(1.0, 2.0), matrix2(ROTATION));
    }

    /** C's {@code holding_affine}, which may invert back the CmpMap that the one given holds. */
    private static CmpMap holdingAffine(CmpMap affine, boolean reset) {
        CmpMap held = inverted(parallel(affine, new UnitMap(1)));
        CmpMap result = series(held, zoom(3, 2.0));
        if (reset) {
            held.invert();
        }
        return result;
    }

    @Test
    void writeComponentAffine() throws IOException {
        CmpMap reset = holdingAffine(shiftMatrix(), true);
        AstObject[] maps = {holdingAffine(shiftMatrix(), false), reset, ChannelText.read(ChannelText.dump(reset))};
        for (AstObject map : maps) {
            String text = written(map);
            assertContains(text, "affine");
            assertLacks(text, "shift-");
        }
        CmpMap affine = shiftMatrix();
        written(holdingAffine(affine, false));
        affine.invert();
        String text = written(affine);
        assertContains(text, "affine");
        assertLacks(text, "compose");
    }

    /** A rotation of the sphere about its third axis. */
    private static CmpMap skyRotation() {
        MatrixMap matrix = new MatrixMap(3, 3, 0, new double[] {0.0, 1.0, 0.0, -1.0, 0.0, 0.0, 0.0, 0.0, 1.0});
        return series(series(inverted(new SphMap()), matrix), new SphMap());
    }

    @Test
    void writeIdentCmpmap() throws IOException {
        CmpMap rotation = skyRotation();
        CmpMap map = series(rotation, zoom(2, 2.0));
        map.setIdent("outer");
        assertContains(written(map), "rotate3d");
        rotation = skyRotation();
        rotation.setIdent("rotation");
        assertContains(written(series(rotation, zoom(2, 2.0))), "rotate3d");

        map = series(series(matrix2(ROTATION), shift(1.0, 2.0)), zoom(2, 2.0));
        map.setIdent("outer");
        String text = written(map);
        assertContains(text, "affine");
        assertLacks(text, "shift-");

        // The affine is held by both.
        CmpMap affine = inverted(shiftMatrix());
        CmpMap kept = series(affine, zoom(2, 2.0));
        kept.setIdent("keep");
        affine.invert();
        CmpMap other = series(affine, zoom(2, 3.0));
        String first = written(kept);
        written(other);
        assertEquals(first, written(kept));
    }

    @Test
    void writeWholeCmpmapName() throws IOException {
        for (boolean preserve : new boolean[] {false, true}) {
            CmpMap[] maps = {series(matrix2(ROTATION), shift(1.0, 2.0)), skyRotation()};
            String[] tags = {"!transform/affine-", "!transform/rotate3d-"};
            for (int i = 0; i < maps.length; i++) {
                maps[i].set(preserve ? "Ident=whole" : "ID=whole");
                MemoryYamlChan chan = asdf();
                chan.setPreserveName(preserve);
                assertEquals(1, chan.write(maps[i]));
                assertEquals(1, count(chan.text(), tags[i]), chan.text());
                assertEquals(1, count(chan.text(), "name: whole\n"), chan.text());
            }
        }
        CmpMap map = series(matrix2(ROTATION), shift(1.0, 2.0));
        map.setIdent("whole");
        MemoryYamlChan chan = asdf();
        chan.setPreserveName(true);
        chan.write(plain(map));
        MemoryYamlChan reader = new MemoryYamlChan(chan.text());
        reader.setPreserveName(true);
        assertContains(ChannelText.dump(reader.read()), "Ident = \"whole\"");
    }

    @Test
    void writeRepeatedMapping() throws IOException {
        MatrixMap diagonal = inverted(new MatrixMap(2, 2, 1, new double[] {2.0, 3.0}));
        CmpMap inner = series(diagonal, matrix2(ROTATION));
        diagonal.invert();
        String text = written(series(diagonal, series(inner, shift(1.0, 2.0))));
        assertEquals(1, count(text, "[2.0, 0.0]"), text);
        assertEquals(1, count(text, "[0.5, 0.0]"), text);
    }

    @Test
    void writeKeepsInvert() throws IOException {
        for (Mapping map : new Mapping[] {
            series(shiftMatrix(), zoom(2, 2.0)),
            series(new TranMap(zoom(2, 2.0), shift(1.0, 2.0)), matrix2(ROTATION)),
            skyRotation()
        }) {
            String before = ChannelText.dump(map);
            written(map);
            assertEquals(before, ChannelText.dump(map));
        }
    }

    // ------------------------------------------------------------------
    // PermMaps and ZoomMaps
    // ------------------------------------------------------------------

    @Test
    void writePermmapInverted() throws IOException {
        PermMap map = inverted(new PermMap(3, new int[] {2, 1, 2}, 2, new int[] {2, 1}, null));
        String text = written(plain(map));
        assertContains(
                text,
                "      n_inputs: 2\n      mapping: [1, 0, 1]\n",
                "        n_inputs: 3\n        mapping: [1, 0]\n");
        assertSameTran(map, baseToCurrent(read(text)), false, 0.0);
    }

    @Test
    void writePermmapBadOutput() throws IOException {
        PermMap map = new PermMap(2, new int[] {1, 0}, 1, new int[] {-1}, null);
        assertContains(written(plain(map)), "    transform: !transform/constant-");
    }

    @Test
    void writeRemapAxesOneOutput() throws IOException {
        assertContains(written(new PermMap(2, new int[] {0, 1}, 1, new int[] {2}, null)), "mapping: [1]\n");
    }

    @Test
    void writePermmapConstants() throws IOException {
        double[] constants = {7.5, -1.25};
        PermMap[] maps = {
            new PermMap(2, new int[] {3, 1}, 3, new int[] {2, -1, 1}, constants),
            new PermMap(2, new int[] {2, 4}, 4, new int[] {-2, 1, -1, 2}, constants),
            new PermMap(2, new int[] {3, 4}, 4, new int[] {-1, -2, 1, 2}, constants),
            new PermMap(2, new int[] {1, 2}, 4, new int[] {1, 2, -2, -1}, constants),
            new PermMap(2, null, 3, new int[] {2, 1, -1}, constants),
            new PermMap(1, new int[] {2}, 3, new int[] {-1, 1, -2}, constants),
            new PermMap(3, new int[] {-2, 2, -1}, 2, new int[] {-1, 2}, constants),
            new PermMap(2, new int[] {-1, -2}, 2, new int[] {-2, -1}, constants),
            new PermMap(1, new int[] {1}, 2, new int[] {1, 3}, constants),
            new PermMap(3, new int[] {-2, -2, -2}, 1, new int[] {-1}, constants),
            new PermMap(2, new int[] {9, 1}, 3, new int[] {2, -1, 1}, constants),
            inverted(new PermMap(2, new int[] {2, 4}, 4, new int[] {-2, 1, -1, 2}, constants)),
            inverted(new PermMap(3, new int[] {-2, 2, -1}, 2, new int[] {-1, 2}, constants))
        };
        for (PermMap map : maps) {
            Mapping back = baseToCurrent(writtenAndRead(plain(map)));
            assertEquals(map.getNin(), back.getNin());
            assertEquals(map.getNout(), back.getNout());
            for (boolean forward : new boolean[] {true, false}) {
                double[][] in = new double[forward ? map.getNin() : map.getNout()][3];
                for (int i = 0; i < in.length; i++) {
                    for (int j = 0; j < 3; j++) {
                        in[i][j] = 0.5 * (3 * i + j) - 1.75;
                    }
                }
                assertClose(tran(map, in, forward), tran(back, in, forward), 0.0);
            }
        }
        assertNotWritten(new PermMap(0, null, 2, new int[] {-2, -1}, constants));
    }

    @Test
    void writeZoommapInverted() throws IOException {
        for (int naxes : new int[] {1, 2, 3}) {
            ZoomMap map = inverted(zoom(naxes, 4.0));
            for (AstObject obj : new AstObject[] {map, plain(map)}) {
                String text = written(obj);
                assertContains(text, "factor: 0.25\n");
                assertLacks(text, "factor: 4.0\n");
            }
            Mapping back = baseToCurrent(writtenAndRead(plain(map)));
            double[][] in = new double[naxes][];
            for (int i = 0; i < naxes; i++) {
                in[i] = new double[] {0.5, -1.0, 3.0};
            }
            assertClose(tran(map, in, true), tran(back, in, true), 0.0);
            assertClose(tran(map, in, false), tran(back, in, false), 0.0);
        }
    }

    @Test
    void writeZoommapAngleName() throws IOException {
        assertContains(written(inverted(zoom(1, 180.0 / Math.PI + 5.0E-9))), "name: AST__DD2R\n");
        assertContains(written(inverted(zoom(1, Math.PI / 180.0 + 5.0E-13))), "name: AST__DR2D\n");
    }

    // ------------------------------------------------------------------
    // Steps
    // ------------------------------------------------------------------

    @Test
    void writeIdentityStep() throws IOException {
        FrameSet fs = joined(sky("ICRS"), new UnitMap(2), sky("ICRS"));
        String text = written(fs);
        assertContains(text, "!transform/identity-");
        FrameSet back = read(text);
        assertEquals(2, back.getNframe());
        assertSameTran(baseToCurrent(fs), baseToCurrent(back), true, 1.0E-12);
    }

    @Test
    void writeMergedScaling() throws IOException {
        CmpMap affine = series(matrix2(ROTATION), shift(1.0, -2.0));
        CmpMap affine2 = series(matrix2(2.0, 0.0, 0.0, 2.0), shift(1.0, -2.0));
        for (Mapping map : new Mapping[] {
            zoom(2, 3.0),
            new TranMap(zoom(2, 3.0), zoom(2, 0.5)),
            parallel(new TranMap(zoom(1, 3.0), zoom(1, 0.5)), zoom(1, 4.0)),
            new TranMap(affine, affine2),
            new TranMap(zoom(2, 3.0), series(zoom(2, 0.5), shift(1.0, -2.0)))
        }) {
            assertWrittenFs(joined(sky("ICRS"), map, domain(2, "PIXEL")));
        }
    }

    @Test
    void writeConversionInverse() throws IOException {
        TranMap degrees = new TranMap(zoom(2, 180.0 / Math.PI), zoom(2, 0.5));
        assertWrittenFs(joined(sky("ICRS"), degrees, domain(2, "WORLD")));
        assertWrittenFs(plain(series(shift(0.1, 0.2), new TranMap(new UnitMap(2), zoom(2, 0.5)))));
    }

    @Test
    void writeComposeOneLeft() throws IOException {
        CmpMap map = series(new UnitMap(2), zoom(2, 3.0));
        map.setIdent("named");
        MemoryYamlChan chan = asdf();
        chan.setPreserveName(true);
        assertEquals(1, chan.write(plain(map)));
        assertEquals(1, count(chan.text(), "name: named"), chan.text());
        assertEquals(2, count(chan.text(), "!transform/scale-"), chan.text());
        assertWrittenFs(plain(new TranMap(map, zoom(2, 0.25))));
    }

    @Test
    void writeFramesetPaths() throws IOException {
        FrameSet tree = new FrameSet(domain(2, "ROOT"));
        tree.addFrame(1, shift(1.0, 2.0), domain(2, "LEFT"));
        tree.addFrame(1, zoom(2, 3.0), domain(2, "MIDDLE"));
        tree.addFrame(3, matrix2(ROTATION), domain(2, "RIGHT"));
        for (int[] ends : new int[][] {{2, 4}, {4, 2}}) {
            tree.setBase(ends[0]);
            tree.setCurrent(ends[1]);
            assertWrittenFs(tree);
        }
        FrameSet merged =
                joined(domain(2, "PIXEL"), shift(1.0, 2.0), joined(domain(2, "B1"), zoom(2, 3.0), domain(2, "B2")));
        merged.setBase(1);
        merged.setCurrent(2);
        assertWrittenFs(merged);
    }

    private static FrameSet pixelToSky(int projection, SkyFrame sky) {
        return joined(domain(2, "PIXEL"), inverted(new WcsMap(2, projection, 1, 2)), sky);
    }

    @Test
    void writeSkyframePermuted() throws IOException {
        SkyFrame sky = sky("ICRS");
        sky.permAxes(new int[] {2, 1});
        assertWrittenFs(pixelToSky(WcsMap.AST__TAN, sky));
    }

    @Test
    void writeHealpix() throws IOException {
        assertWrittenFs(pixelToSky(WcsMap.AST__HPX, sky("ICRS")));
        assertWrittenFs(pixelToSky(WcsMap.AST__XPH, sky("ICRS")));
    }

    @Test
    void writeEcliptic() throws IOException {
        SkyFrame sky = sky("ECLIPTIC");
        sky.set("Equinox=2010");
        FrameSet fs = pixelToSky(WcsMap.AST__TAN, sky);
        assertWrittenFs(fs);
        Frame back = writtenAndRead(fs).getFrame(FrameSet.AST__CURRENT);
        assertInstanceOf(SkyFrame.class, back);
        assertEquals("ECLIPTIC", back.getSystem());
        assertEquals(2010.0, back.getD("Equinox"), 1.0E-9);
    }

    @Test
    void writeWcsmapAxes() throws IOException {
        assertWrittenFs(joined(domain(2, "PIXEL"), inverted(new WcsMap(2, WcsMap.AST__TAN, 2, 1)), sky("ICRS")));
        assertWrittenFs(plain(inverted(new WcsMap(3, WcsMap.AST__TAN, 2, 3))));
        assertWrittenFs(plain(inverted(new WcsMap(3, WcsMap.AST__TAN, 3, 1))));
    }

    // ------------------------------------------------------------------
    // Frames
    // ------------------------------------------------------------------

    @Test
    void writeFrameManyAxes() throws IOException {
        for (int naxes : new int[] {11, 15}) {
            Frame frame = domain(naxes, "PIXEL");
            Frame world = domain(naxes, "WORLD");
            double[] offsets = new double[naxes];
            for (int i = 1; i <= naxes; i++) {
                for (Frame f : new Frame[] {frame, world}) {
                    f.setSymbol(i, "s" + i);
                    f.setUnit(i, "m");
                    f.setLabel(i, "l" + i);
                }
                offsets[i - 1] = i;
            }
            FrameSet fs = joined(frame, shift(offsets), world);
            assertAllAxes(written(frame), naxes, 1);
            assertAllAxes(written(fs), naxes, 2);
            FrameSet back = writtenAndRead(fs);
            assertEquals(2, back.getNframe());
            double[][] in = new double[naxes][1];
            for (int i = 1; i <= naxes; i++) {
                for (int iframe = 1; iframe <= 2; iframe++) {
                    Frame f = back.getFrame(iframe);
                    assertEquals("s" + i, f.getSymbol(i));
                    assertEquals("l" + i, f.getLabel(i));
                    assertEquals("m", f.getUnit(i));
                }
                in[i - 1][0] = 0.5 * (i - 1);
            }
            double[][] out = tran(back, in, false);
            for (int i = 0; i < naxes; i++) {
                assertEquals(in[i][0] - offsets[i], out[i][0], 1.0E-12);
            }
        }
    }

    private static void assertAllAxes(String text, int naxes, int copies) {
        for (int i = 1; i <= naxes; i++) {
            String symbol = (i == 1 ? "[s" : " s") + i + (i < naxes ? "," : "]");
            assertEquals(copies, count(text, symbol), text);
            assertEquals(copies, count(text, "'l" + i + "'"), text);
        }
        assertEquals(copies * naxes, count(text, "!unit/unit-1.0.0 m"), text);
    }

    @Test
    void writeFrameDefaultAxes() throws IOException {
        Frame frame = domain(3, "PIX");
        frame.setSymbol(2, "b");
        frame.setLabel(2, "Bee");
        Frame back =
                writtenAndRead(joined(domain(3, "GRID"), new UnitMap(3), frame)).getFrame(FrameSet.AST__CURRENT);
        for (int axis = 1; axis <= 3; axis++) {
            assertEquals(frame.getSymbol(axis), back.getSymbol(axis));
            assertEquals(frame.getLabel(axis), back.getLabel(axis));
        }
    }

    @Test
    void writeOneElementSequences() throws IOException {
        Frame frame = domain(1, "PIXEL");
        frame.setSymbol(1, "p");
        frame.setUnit(1, "m");
        frame.setLabel(1, "Pee");
        String text = written(new FrameSet(frame));
        assertContains(
                text,
                "  steps:\n  - !<tag:stsci.edu:gwcs/step-",
                "axes_names: [p]",
                "unit: [!unit/unit-1.0.0 m]",
                "axis_physical_types: ['Pee']");
        FrameSet back = read(text);
        assertEquals(1, back.getNframe());
        assertEquals(1, back.getNaxes());
        assertEquals("p", back.getSymbol(1));
        assertEquals("m", back.getUnit(1));
        assertEquals("Pee", back.getLabel(1));
    }

    @Test
    void writeOneFrame() throws IOException {
        FrameSet[] framesets = {
            new FrameSet(domain(2, "PIXEL")),
            new FrameSet(domain(3, "PIXEL")),
            joined(domain(3, "PIXEL"), new UnitMap(3), domain(3, "CUBE"))
        };
        for (FrameSet fs : framesets) {
            FrameSet back = writtenAndRead(fs);
            assertEquals(fs.getNframe(), back.getNframe());
            assertEquals(fs.getNaxes(), back.getNaxes());
            assertEquals(fs.getDomain(), back.getDomain());
        }
    }

    // ------------------------------------------------------------------
    // The text
    // ------------------------------------------------------------------

    private static final Pattern WHOLE_LINE = Pattern.compile("[ #%].*|---.*|\\.\\.\\.|[A-Za-z_]+:( .*)?");

    private static void assertWholeLines(String text) {
        for (String line : text.substring(0, text.length() - 1).split("\n", -1)) {
            Matcher m = WHOLE_LINE.matcher(line);
            assertTrue(m.matches(), "a fragment: " + line);
        }
    }

    /** The reader's limit, which C does not have, refuses the document of the chain. */
    @Test
    void writeLongDocument() throws IOException {
        for (int n : new int[] {1641, 1642, 5000}) {
            double[] coeffs = new double[3 * n];
            for (int i = 0; i < n; i++) {
                coeffs[3 * i] = 1.5 * i + 0.25;
                coeffs[3 * i + 1] = 1.0;
                coeffs[3 * i + 2] = i;
            }
            FrameSet fs = plain(new PolyMap(1, 1, n, coeffs, 0, new double[0]));
            String text = written(fs);
            assertWholeLines(text);
            double[][] in = {{-0.5, 0.25, 0.75}};
            double[] out = tran(fs, in, true)[0];
            double[] back = tran(read(text), in, true)[0];
            for (int i = 0; i < 3; i++) {
                assertEquals(out[i], back[i], 1.0E-12 * (Math.abs(out[i]) + 1.0));
            }
        }
        String text = written(plain(YamlWriteCases.chain(120)));
        assertWholeLines(text);
        AstException e = assertThrows(AstException.class, () -> read(text));
        assertEquals(AstException.AST__YAML, e.getStatus());
    }

    /** A document of one step, whose transform is {@code transform}. */
    private static String step(String transform) {
        return YamlChanProgramTest.HEAD + transform + "\n" + YamlChanProgramTest.TAIL + "world\n...\n";
    }

    private static void assertNumber(double value, String shiftText, String matrixText) throws IOException {
        double[][] in1 = {{0.0, 1.0, -2.0}};
        double[][] in2 = {{0.0, 1.0, -2.0}, {0.5, -0.5, 3.0}};
        FrameSet fs = plain(shift(value));
        String text = written(fs);
        assertContains(text, "offset: " + shiftText + "\n");
        assertClose(tran(fs, in1, true), tran(read(text), in1, true), 0.0);
        fs = plain(matrix2(value, 1.0, -1.0, 2.0));
        text = written(fs);
        assertContains(text, "- [" + matrixText + ", 1.0]\n");
        assertClose(tran(fs, in2, true), tran(read(text), in2, true), 0.0);
    }

    @Test
    void numberText() throws IOException {
        double bad = AstObject.AST__BAD;
        assertNumber(bad, ".nan", ".nan");
        assertNumber(Double.NaN, ".nan", ".nan");
        assertNumber(Double.POSITIVE_INFINITY, ".inf", ".nan");
        assertNumber(Double.NEGATIVE_INFINITY, "-.inf", ".nan");
        assertNumber(1.0E20, "1.0e+20", "1.0e+20");
        assertNumber(1.0E-20, "1.0e-20", "1.0e-20");
        assertNumber(1.5E20, "1.5e+20", "1.5e+20");
        assertNumber(-0.0, "0.0", "0.0");
        assertNumber(3.0, "3.0", "3.0");

        // The spellings of the Python asdf package.
        String affine = "!transform/affine-1.2.0\n      matrix:\n      - [1.0e+20, 1.0e-20]\n"
                + "      - [-0.0, 3.0]\n      translation: [.nan, .inf]";
        double inf = Double.POSITIVE_INFINITY;
        double[][] out = tran(read(step(affine)), new double[][] {{0.0, 1.0}, {0.0, 0.0}}, true);
        assertClose(new double[][] {{bad, bad}, {inf, inf}}, out, 0.0);
        String[] spellings = {
            ".nan", ".NaN", ".NAN", ".inf", ".Inf", ".INF", "+.inf", "-.inf", "-.Inf", "-.INF", "1e+20", "2E-3"
        };
        double[] values = {bad, bad, bad, inf, inf, inf, inf, -inf, -inf, -inf, 1.0E20, 2.0E-3};
        for (int i = 0; i < spellings.length; i++) {
            FrameSet fs = read(step("!transform/shift-1.2.0\n      offset: " + spellings[i]));
            assertEquals(values[i], fs.tran1(1, new double[1], true)[0], spellings[i]);
        }
    }

    // ------------------------------------------------------------------
    // Beyond the program
    // ------------------------------------------------------------------

    /**
     * What a {@code divide} or {@code fitswcs_imaging} was read as is written as it is after a change,
     * not as it was read. A {@code divide} followed by a ZoomMap is simplified to what ASDF cannot hold,
     * and an inverted one has no equivalent.
     */
    @Test
    void aChangedFrameSetIsWrittenAsItIs() throws IOException {
        FrameSet divide = read(Fixtures.read("yaml/divide.asdf"));
        assertContains(written(divide), "transform/divide-");
        FrameSet remapped = (FrameSet) divide.copy();
        remapped.remapFrame(FrameSet.AST__CURRENT, zoom(divide.getNout(), 2.0));
        assertNotWritten(remapped);
        divide.invert();
        assertNotWritten(divide);

        FrameSet imaging = read(Fixtures.read("yaml/fitswcs_imaging.asdf"));
        double[][] in = new double[2][25];
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 5; col++) {
                in[0][5 * row + col] = 1000.0 * col;
                in[1][5 * row + col] = 1000.0 * row;
            }
        }
        double[][] sky = tran(imaging, in, true);
        remapped = (FrameSet) imaging.copy();
        remapped.remapFrame(FrameSet.AST__CURRENT, zoom(2, 2.0));
        double[][] twice = tran(remapped, in, true);
        assertEquals(2.0 * sky[0][3], twice[0][3], 1.0E-12);
        String text = written(remapped);
        assertClose(twice, tran(read(text), in, true), 1.0E-12);
        imaging.invert();
        text = written(imaging);
        // The last place of a sky position is 1e-9 of a pixel.
        assertClose(tran(imaging, sky, true), tran(read(text), sky, true), 1.0E-7);
    }

    @Test
    void aProjectionWithAnUnwritableInverseIsNotWritten() throws IOException {
        for (WcsMap wcs : new WcsMap[] {new WcsMap(2, WcsMap.AST__TAN, 1, 2), new WcsMap(2, WcsMap.AST__TAN, 2, 1)}) {
            TranMap map = new TranMap(wcs, lutPair());
            assertNotWritten(map);
            assertNotWritten(plain(map));
        }
    }

    /** C tests the axes of the matrix before inverting it (docs/c-library-bugs.md). */
    @Test
    void aMatrixInvertedAfterItsCmpMapWasMadeIsNoAffineUnlessTwoByTwo() throws IOException {
        for (MatrixMap matrix : new MatrixMap[] {
            new MatrixMap(3, 2, new double[][] {{1, 2, 3}, {4, 5, 6}}),
            new MatrixMap(1, 2, new double[][] {{2.5}, {0.5}})
        }) {
            CmpMap map = new CmpMap(matrix, new ShiftMap(new double[] {0.1, 10.0}), true);
            assertNotWritten(map);
            matrix.invert();
            assertNotWritten(map);
        }
        MatrixMap square = new MatrixMap(2, 2, new double[][] {{1, 2}, {3, 4}});
        CmpMap map = new CmpMap(square, new ShiftMap(new double[] {0.1, 10.0}), true);
        String text = written(map);
        square.invert();
        assertEquals(text, written(map));
    }

    @Test
    void mappingsWithinAnInvertedCmpMapKeepTheirNames() throws IOException {
        ShiftMap offset = shift(1.5);
        offset.setID("offset");
        ZoomMap scale = zoom(1, 4.0);
        scale.setID("platescale");
        CmpMap inner = new CmpMap(offset, scale, true);
        inner.setID("detector");
        ShiftMap reference = shift(-7.0);
        reference.setID("reference");
        CmpMap outer = new CmpMap(inner, reference, true);
        outer.setID("pipeline");
        outer.invert();
        String text = written(outer);
        for (String name : new String[] {"pipeline", "offset", "platescale", "reference"}) {
            assertContains(text, "name: " + name + "\n");
        }
        assertEquals("offset", offset.getID());
        assertFalse(inner.getInvert());
    }

    /** C writes both directions of such a TranMap as the second (docs/c-library-bugs.md). */
    @Test
    void aTranMapOfOneMappingTwiceIsWrittenInBothItsDirections() throws IOException {
        ShiftMap shift = shift(1.5);
        TranMap map = new TranMap(shift, shift);
        String text = written(map);
        assertContains(text, "\n  inverse: !transform/shift-1.2.0\n    offset: -1.5\n  offset: 1.5\n");
        assertWrittenFs(plain(map));
    }

    @Test
    void aSinkFileThatCannotBeCreatedFailsTheWrite() {
        YamlChan chan = new YamlChan();
        chan.setSinkFile("/nonexistent-directory/out.asdf");
        AstException e = assertThrows(AstException.class, () -> chan.write(zoom(1, 2.0)));
        assertEquals(AstException.AST__WRERR, e.getStatus());
        assertTrue(
                e.getMsgText()
                        .startsWith("astWrite(YamlChan): Failed to open output SinkFile "
                                + "'/nonexistent-directory/out.asdf' - "),
                e.getMsgText());
    }
}
