package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.FreshThread;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Dumps of a Plot3D and what is read back from them, against C: {@code
 * fixtures/plot3d/expected/*.dump}, which {@code ast_tester/testplot3dlog.c} writes for each row of
 * {@code cases.txt}, and {@code oracle/plot3d_native.json}, from {@code
 * tools/oracle_fixtures/plot3d_native_probe.c}. A translation of the dump tests of Rust {@code
 * tests/test_plot3d.rs}.
 */
class Plot3DDumpTest {

    private static final double[] BASE = {0.5, 0.5, 0.5, 10.5, 10.5, 10.5};

    private static Plot3D unit() {
        return new Plot3D(new Frame(3), new float[] {0f, 0f, 0f, 1f, 1f, 1f}, BASE);
    }

    private static Plot3D readPlot3D(String dump) {
        return (Plot3D) ChannelText.read(dump);
    }

    private static String expected(String name) {
        return Fixtures.read("plot3d/expected/" + name + ".dump");
    }

    /** Each row's Plot3D is dumped as C dumps it, and its dump reads back equal to it. */
    @Test
    void dumpsOfTheFixtureRowsMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            for (Plot3DCases.Row row : Plot3DCases.rows()) {
                Plot3D p = row.build();
                String want = expected(row.name);
                if (!ChannelText.toCString(p).equals(want)) {
                    failures.add(row.name + ": the dump differs");
                } else if (!p.astEqual(readPlot3D(want))) {
                    failures.add(row.name + ": the copy is not equal");
                }
            }
            assertEquals(Collections.emptyList(), failures);
            assertEquals(28, Plot3DCases.rows().size());
        });
    }

    /** What C writes is read, and written again as the same text. */
    @Test
    void dumpsOfCReadBack() {
        List<String> failures = new ArrayList<>();
        for (Plot3DCases.Row row : Plot3DCases.rows()) {
            String want = expected(row.name);
            Plot3D p = readPlot3D(want);
            String again = ChannelText.toCString(p);
            if (!again.equals(want) || !p.astEqual(readPlot3D(again))) {
                failures.add(row.name);
            }
        }
        assertEquals(Collections.emptyList(), failures);
    }

    private static String full(Plot3D p, int full) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Channel ch = new Channel(null, out);
        ch.setComment(true);
        ch.setFull(full);
        try {
            ch.write(p);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** The comments, and the defaults of what is not set, which a Channel shows at Full 0 and 1. */
    @Test
    void commentsAndDefaultsMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : ProbeData.load("plot3d_native").get("CASES")) {
                Plot3D p = Plot3DCases.build(c);
                if (!c.get("set").asText().isEmpty()) {
                    p.set(c.get("set").asText());
                }
                String got = full(p, c.get("full").asInt());
                String want = c.get("dump").asText();
                if ((!want.isEmpty() && !got.equals(want))
                        || !FixtureFullDumpOracleTest.fnv1a(got)
                                .equals(c.get("hash").bigIntegerValue())) {
                    failures.add("case " + n + " (" + c.get("id").asText() + " \""
                            + c.get("set").asText() + "\" Full=" + c.get("full") + ")");
                }
                n++;
            }
            assertEquals(Collections.emptyList(), failures);
            assertEquals(36, n);
        });
    }

    /** Through an XmlChan and a YamlChan a Plot3D comes back equal, and with the same description. */
    @Test
    void xmlAndYamlRoundTrip() throws IOException {
        for (String name : new String[] {"test1", "planes", "rootcorner5", "norm", "cube", "region_plot"}) {
            Plot3D p = readPlot3D(expected(name));
            ByteArrayOutputStream xml = new ByteArrayOutputStream();
            new XmlChan(null, xml).write(p);
            AstObject back = new XmlChan(new ByteArrayInputStream(xml.toByteArray()), null).read();
            assertTrue(p.astEqual(back), name + ": XML");
            assertEquals(expected(name), ChannelText.toCString(back), name + ": XML");

            YamlChan yaml = new MemoryYamlChan(YamlNativeOracleTest.writeNative(p, 0));
            yaml.setYamlEncoding("NATIVE");
            back = yaml.read();
            assertTrue(p.astEqual(back), name + ": YAML");
            assertEquals(expected(name), ChannelText.toCString(back), name + ": YAML");
        }
    }

    /** C's {@code testplot3dattr.c}: a Norm that is set is read back, and one that is not leaves no item. */
    @Test
    void normSurvivesADump() {
        Plot3D p = unit();
        p.setNorm(2, 0.5);
        Plot3D copy = readPlot3D(ChannelText.toCString(p));
        assertTrue(p.astEqual(copy));
        assertTrue(copy.testNorm(2));
        assertEquals(0.5, copy.getNorm(2));
        assertFalse(copy.testNorm(1));
        p.setNorm(1, 1.0);
        p.clearNorm(1);
        String dump = ChannelText.toCString(p);
        assertFalse(dump.contains("\n Norm1 ="), dump);
        copy = readPlot3D(dump);
        assertFalse(copy.testNorm(1));
        assertTrue(copy.testNorm(2));
        Plot3D other = unit();
        other.setNorm(3, 0.0);
        assertFalse(unit().astEqual(other));
    }

    /**
     * A dump does not hold the graphics box: it is found again from the three Plots, whichever corners
     * it was given by and wherever the root corner has moved the faces.
     */
    @Test
    void graphicsBoxSurvivesADump() {
        float[][] boxes = {{0f, -1f, 2f, 1f, 3f, 5f}, {1f, -1f, 2f, 0f, 3f, 5f}, {1f, 3f, 5f, 0f, -1f, 2f}};
        for (float[] box : boxes) {
            for (String corner : new String[] {"LLL", "ULL", "LUL", "UUL", "LLU", "ULU", "LUU", "UUU"}) {
                Plot3D p = new Plot3D(new Frame(3), box, new double[] {0.5, 0.5, 0.5, 10.5, 20.5, 30.5});
                p.setRootCorner(corner);
                double[] want = {box[0], box[1], box[2], box[3], box[4], box[5]};
                assertArrayEquals(want, p.graphicsBox());
                Plot3D copy = readPlot3D(ChannelText.toCString(p));
                assertArrayEquals(want, copy.graphicsBox(), corner + " of a box from " + box[0] + "," + box[1]);
                assertEquals(corner, copy.getRootCorner());
            }
        }
    }

    /** What the Plot part of a dump has set is set again in the three Plots. */
    @Test
    void loadingPassesThePlotAttributesOn() {
        JsonNode c = ProbeData.load("plot3d_construct").get("COPY_ATTR");
        Plot3D p = readPlot3D(c.get("dump").asText());
        assertEquals(c.get("part_tol").asDouble(), p.scalar(PlotAttrs.Scalar.TOL));
        for (int k = 0; k < 3; k++) {
            Plot plot = p.plane(Plot3DCases.PLANES[k]);
            assertTrue(plot.testScalar(PlotAttrs.Scalar.TOL));
            assertEquals(c.get("tol").get(k).asDouble(), plot.scalar(PlotAttrs.Scalar.TOL));
        }
    }

    /** A RootCorner is read in either case and with white space after it, but not before it. */
    @Test
    void rootCornerIsReadAsCMatchesIt() {
        String want = expected("rootcorner5");
        String item = " RootCn = \"ULU\"\n";
        assertTrue(want.contains(item));
        for (String text : new String[] {"ulu", "ULU  ", "uLu\t"}) {
            Plot3D p = readPlot3D(want.replace(item, " RootCn = \"" + text + "\"\n"));
            assertEquals("ULU", p.getRootCorner());
            assertEquals(want, ChannelText.toCString(p));
        }
        AstException e = assertThrows(AstException.class, () -> readPlot3D(want.replace(item, " RootCn = \" ULU\"\n")));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertEquals(
                "astRead(Plot3D): Corrupt Plot3D contains invalid RootCorner attribute value ( ULU).",
                HardeningOracleTest.messages(e).get(0));
    }

    /** A pixel Frame that the Plot3D does not have is refused; C reads its index without a check. */
    @Test
    void aPixelFrameThatIsNotThereIsRefused() {
        String want = expected("test1");
        String item = " PixFrm = 2\n";
        assertTrue(want.contains(item));
        for (String pix : new String[] {"0", "-1", "9", ""}) {
            String dump = want.replace(item, pix.isEmpty() ? "" : " PixFrm = " + pix + "\n");
            AstException e = assertThrows(AstException.class, () -> readPlot3D(dump), pix);
            assertEquals(AstException.AST__LDERR, e.getStatus());
            assertEquals(
                    "astLoad(Plot3D): Corrupt Plot3D specifies an invalid pixel Frame index ("
                            + (pix.isEmpty() ? "-99" : pix) + ").",
                    HardeningOracleTest.messages(e).get(0));
        }
    }

    /** A Plot3D read from a dump can be changed as one that was made can. */
    @Test
    void aLoadedPlot3DFollowsItsFrames() {
        Plot3D made = Plot3DCases.attrsStart("test1");
        Plot3D read = readPlot3D(ChannelText.toCString(made));
        for (Plot3D p : new Plot3D[] {made, read}) {
            p.setCurrent(2);
            p.set("Colour(Axis3)=2,RootCorner=UUL");
        }
        assertEquals(ChannelText.toCString(made), ChannelText.toCString(read));
        assertTrue(made.astEqual(read));
    }
}
