package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Reading ASDF as C's test program {@code testyamlchan.c} does, with its documents, values and
 * tolerances, and passing on what is read as a Native description. Each test is named for the function
 * of that program it follows.
 */
class YamlChanProgramTest {

    static final double DEG = Math.PI / 180.0;

    /** The start of the documents the program writes out itself, up to the first transform. */
    static final String HEAD = "#ASDF 1.0.0\n%YAML 1.1\n%TAG ! tag:stsci.edu:asdf/\n--- !core/asdf-1.1.0\n"
            + "wcs: !<tag:stsci.edu:gwcs/wcs-1.0.0>\n  name: ''\n  steps:\n"
            + "  - !<tag:stsci.edu:gwcs/step-1.0.0>\n    frame: !<tag:stsci.edu:gwcs/frame-1.0.0>\n"
            + "      name: pixel\n    transform: ";

    /** What follows that transform, up to the name of the second frame. */
    static final String TAIL =
            "  - !<tag:stsci.edu:gwcs/step-1.0.0>\n" + "    frame: !<tag:stsci.edu:gwcs/frame-1.0.0>\n      name: ";

    static Path fixture(String name) {
        return Fixtures.root().resolve("programs/testyamlchan").resolve(name);
    }

    /** The FrameSet that a YamlChan reads from the file {@code path}. */
    static FrameSet read(Path path) throws IOException {
        YamlChan chan = new YamlChan();
        chan.setSourceFile(path.toString());
        return (FrameSet) chan.read();
    }

    private static FrameSet readShift(String offset, String world) throws IOException {
        String text = HEAD + "!transform/shift-1.2.0\n      offset: " + offset + "\n" + TAIL + world + "\n...\n";
        return (FrameSet) new MemoryYamlChan(text).read();
    }

    /** Transforms the positions with C's coordinates, and checks each result within {@code tol} of C's. */
    static void assertSky(FrameSet fs, double[][] in, double[] lon, double[] lat, double tol) {
        double[][] out = fs.tran2(in[0].length, in[0], in[1], true);
        for (int i = 0; i < lon.length; i++) {
            assertEquals(0.0, Math.IEEEremainder(out[0][i] - lon[i], 2 * Math.PI), tol, "longitude " + i);
            assertEquals(lat[i], out[1][i], tol, "latitude " + i);
        }
    }

    static void assertImagingWcs(FrameSet fs) {
        double[][] in = {{-0.25, -2.0, -1.0, 0.1, 1.5, 1.0}, {0.0, 0.0, -2.5, -0.2, 2.5, 2.5}};
        double[] lon = {0.0964300052, 0.0964301088, 0.0964301532, 0.0964299927, 0.0964297983, 0.0964298276};
        double[] lat = {-1.2575438634, -1.25754399404, -1.25754387354, -1.25754383357, -1.25754377796, -1.25754381562};
        assertSky(fs, in, lon, lat, 1.0E-10);
    }

    @Test
    void imagingWcsRoundtrip() throws IOException {
        assertImagingWcs(read(fixture("imaging_wcs.asdf")));
    }

    static void assertFitswcsImaging(FrameSet fs) {
        double[][] in = {{0.0, 100.0, 2499.5, 1234.5, 4000.0, 4999.0}, {0.0, 4000.0, 2499.5, 678.25, 1000.0, 4999.0}};
        double[] lon = {
            4.704472459148153,
            4.704519279767015,
            4.706098502804541,
            4.705277294315075,
            4.707086403913128,
            4.707729398611457
        };
        double[] lat = {
            1.1511598141523738,
            1.1522259402330988,
            1.1518302230206918,
            1.151342819228696,
            1.1514327418783765,
            1.1524996269399377
        };
        assertSky(fs, in, lon, lat, 1.0E-9);
    }

    @Test
    void fitswcsImagingRoundtrip() throws IOException {
        assertFitswcsImaging(read(fixture("fitswcs_imaging.asdf")));
    }

    @Test
    void rotateSequence3dRoundtrip() throws IOException {
        double[][] in = {{1.0, 0.0, 0.0}, {0.0, 1.0, 0.0}, {0.0, 0.0, 1.0}};
        double[][] want = {{1.0, 0.0, 0.0}, {0.0, 0.0, 1.0}, {0.0, -1.0, 0.0}};
        double[][] out = read(fixture("rotate_seq3d_cartesian.asdf")).tranP(3, 3, in, true, 3);
        for (int i = 0; i < 3; i++) {
            assertArrayEquals(want[i], out[i], 1.0E-10);
        }
    }

    @Test
    void ndarrayWithoutData() {
        String text = HEAD + "!transform/ortho_polynomial-1.0.0\n      polynomial_type: chebyshev\n"
                + "      coefficients: !core/ndarray-1.0.0\n        datatype: float64\n        shape: [4]\n"
                + "      domain:\n      - [0.0, 10.0]\n" + TAIL + "world\n...\n";
        AstException e = assertThrows(AstException.class, () -> new MemoryYamlChan(text).read());
        assertTrue(e.getMsgText().contains("has no 'data' entry"), e.getMsgText());
        assertFalse(e.getMsgText().contains("Expected type"), e.getMsgText());
    }

    @Test
    void timeEquinox() throws IOException {
        Frame sky = read(fixture("time_equinox.asdf")).getFrame(FrameSet.AST__CURRENT);
        assertEquals("FK5", sky.getSystem());
        assertEquals(2010.0, sky.getD("Equinox"), 0.01);
    }

    /** The equinox is 2000.0 in the format {@code jyear}. */
    @Test
    void jyearEquinox() throws IOException {
        assertEquals(2000.0, read(fixture("fk5_jyear_equinox.asdf")).getD("Equinox"), 1.0E-6);
    }

    /**
     * The two documents differ only in {@code polynomial_type}: at 0.3 the value is 9.18 for {@code
     * chebyshev}, and would be 9.635 for {@code legendre}, which is refused.
     */
    @Test
    void orthoPolynomialBasis() throws IOException {
        Mapping map = read(fixture("ortho_chebyshev.asdf")).getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        double[][] out = map.tranP(1, 2, new double[][] {{0.3}, {0.0}}, true, 1);
        assertEquals(9.18, out[0][0], 1.0E-10);

        AstException e = assertThrows(AstException.class, () -> read(fixture("ortho_legendre.asdf")));
        assertEquals(AstException.AST__BYAML, e.getStatus());
        assertTrue(e.getMsgText().contains("The 'legendre' polynomial_type"), e.getMsgText());
    }

    @Test
    void ndarray12() throws IOException {
        Mapping map = read(fixture("ndarray_1_2.asdf")).getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        double[][] out = map.tran2(2, new double[] {1.0, 1.0}, new double[] {1.0, 2.0}, true);
        assertArrayEquals(new double[] {7.0, 7.0}, out[0], 1.0E-10);
        assertArrayEquals(new double[] {10.0, 13.0}, out[1], 1.0E-10);
    }

    @Test
    void quantity() throws IOException {
        double[][] out = read(fixture("quantity.asdf")).tran2(1, new double[] {1.0}, new double[] {0.0}, true);
        assertEquals(49.2, out[0][0], 1.0E-9);
        assertEquals(100.6, out[1][0], 1.0E-9);
    }

    @Test
    void transforms1d() throws IOException {
        double[] out = read(fixture("transforms_1d.asdf")).tran1(1, new double[] {7.0}, true);
        assertEquals(18.0, out[0], 1.0E-9);
    }

    @Test
    void transforms2d() throws IOException {
        double c = Math.cos(30.0 * DEG);
        double s = Math.sin(30.0 * DEG);
        double expected = 1.5 * c - s + 2.0 * (1.5 * s + c) + 3.0;
        double[] out = read(fixture("transforms_2d.asdf")).tran1(1, new double[] {1.0}, true);
        assertEquals(expected, out[0], 1.0E-8);
    }

    @Test
    void corruptAsdf() {
        String[][] cases = {
            {"corrupt_rotate3d_no_phi.asdf", "Failed to find property 'phi'"},
            {"corrupt_wcs_step_not_object.asdf", "KeyMap key \"steps\""},
            {"corrupt_time_as_number.asdf", "The format of the Time object 'equinox' is not supported"}
        };
        for (String[] c : cases) {
            AstException e = assertThrows(AstException.class, () -> read(fixture(c[0])), c[0]);
            assertTrue(e.getMsgText().contains(c[1]), e.getMsgText());
        }
    }

    /** The first WcsMap in the CmpMaps that make up {@code map}, or null. */
    static WcsMap findWcsMap(Mapping map) {
        if (map instanceof CmpMap) {
            WcsMap first = findWcsMap(((CmpMap) map).getMap1());
            return first == null ? findWcsMap(((CmpMap) map).getMap2()) : first;
        }
        return map instanceof WcsMap ? (WcsMap) map : null;
    }

    @Test
    void zenithalPerspectiveFixture() throws IOException {
        FrameSet fs = read(fixture("zenithal_perspective.asdf"));
        WcsMap map = findWcsMap(fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT));
        assertNotNull(map);
        assertEquals(WcsMap.AST__AZP, map.getI("WcsType"));
        assertEquals(2.0, map.getD("PV2_1"), 1.0E-12);
        assertEquals(30.0, map.getD("PV2_2"), 1.0E-12);
    }

    @Test
    void hexNumber() throws IOException {
        String[] texts = {"0x1.8p0", "0x1.8", "0x10", "0x1e"};
        double[] expect = {1.5, 1.5, 16.0, 30.0};
        for (int i = 0; i < texts.length; i++) {
            double[] out = readShift(texts[i], "world").tran1(1, new double[] {0.0}, true);
            assertEquals(expect[i], out[0], texts[i]);
        }
    }

    @Test
    void quotedSpecial() throws IOException {
        String[][] cases = {{"'.nan'", ".NAN"}, {"\".inf\"", ".INF"}, {"'-.Inf'", "-.INF"}};
        for (String[] c : cases) {
            assertEquals(c[1], readShift("1.0", c[0]).getDomain());
        }
    }

    @Test
    void readClassNames() {
        String[] names = {"class-truncated-transform", "class-truncated-reference-frame", "class-longer-transform"};
        for (String name : names) {
            Path path = Fixtures.root().resolve("yaml/rejected/" + name + ".asdf");
            AstException e = assertThrows(AstException.class, () -> read(path), name);
            assertTrue(e.getMsgText().contains("which is not of the required class"), e.getMsgText());
        }
    }

    /**
     * The wcs of an ASDF file, whose binary blocks follow it, goes through a Native description to
     * another program, which gets the same positions from it.
     */
    @Test
    void anAsdfWcsReachesAnotherProgramAsAFrameSet() throws IOException {
        byte[] blocks = new byte[1 << 20];
        new Random(1).nextBytes(blocks);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(Files.readAllBytes(fixture("imaging_wcs.asdf")));
        file.write(blocks);
        FrameSet fs = (FrameSet) new YamlChan(new ByteArrayInputStream(file.toByteArray()), null).read();

        ByteArrayOutputStream text = new ByteArrayOutputStream();
        assertEquals(1, new Channel(null, text).write(fs));
        FrameSet received = (FrameSet) new Channel(new ByteArrayInputStream(text.toByteArray()), null).read();
        assertEquals(new String(text.toByteArray(), StandardCharsets.UTF_8), ChannelText.dump(received));

        assertImagingWcs(received);
        double[] x = new double[25];
        double[] y = new double[25];
        for (int row = 0; row < 5; row++) {
            for (int column = 0; column < 5; column++) {
                x[5 * row + column] = 100.0 * column;
                y[5 * row + column] = 100.0 * row;
            }
        }
        double[][] here = fs.tran2(25, x, y, true);
        double[][] there = received.tran2(25, x, y, true);
        assertArrayEquals(here[0], there[0]);
        assertArrayEquals(here[1], there[1]);
    }
}
