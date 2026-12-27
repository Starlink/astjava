package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.grf.LogGrf3D;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * A Plot3D as an object: a FrameSet that transforms as one, its three Plots, copies and casts. A
 * translation of tests of Rust {@code tests/test_plot3d.rs} and of {@code
 * a_plot3d_does_what_its_frameset_does} (Rust {@code tests/test_plot_forward.rs}); the values of
 * C are compared by {@link Plot3DConstructOracleTest} and {@link Plot3DAttrsOracleTest}.
 */
class Plot3DTest {

    private static final JsonNode DATA = ProbeData.load("plot3d_construct");

    private static double[] point(Mapping m, double[] at) {
        double[][] out = m.transform(new double[][] {{at[0]}, {at[1]}, {at[2]}}, 1, true);
        return new double[] {out[0][0], out[1][0], out[2][0]};
    }

    /**
     * Permuting the axes remaps the current Frame, and the inner Plots are brought up to date
     * before the remapping, as in C. With the sky axes of a cube swapped, the Plots' grids then find
     * no curves for the first axis, the error stops the remapping, and the Plot3D is left with its
     * axes permuted but its Mapping as it was.
     */
    @Test
    void permutingAxesUpdatesThePlotsBeforeTheRemap() {
        float[] gbox = Plot3DCases.UNIT_BOX;
        double[] bbox = {0.5, 0.5, 0.5, 100.5, 100.5, 100.5};
        Plot3D fresh = new Plot3D(Plot3DCases.frame("cube"), gbox, bbox);
        Plot3D p = (Plot3D) fresh.copy();
        AstException e = assertThrows(AstException.class, () -> p.permAxes(new int[] {2, 1, 3}));
        assertEquals(AstException.AST__INTER, e.getStatus());
        double[] at = {0.25, -0.5, 0.75};
        assertArrayEquals(point(fresh, at), point(p, at));
        assertEquals(fresh.getLabel(2), p.getLabel(1));
        assertEquals(fresh.getLabel(1), p.getLabel(2));
    }

    /** The pixel Frame cannot be removed, however it is named, and the Plot3D is left as it was. */
    @Test
    void thePixelFrameCannotBeRemoved() {
        Plot3D p = Plot3DCases.attrsStart("test1");
        List<String> before = Plot3DCases.dumps(p);
        AstException e = assertThrows(AstException.class, () -> p.removeFrame(p.pixFrame()));
        assertEquals(AstException.AST__PXFRRM, e.getStatus());
        assertEquals(before, Plot3DCases.dumps(p));
        p.setCurrent(p.pixFrame());
        e = assertThrows(AstException.class, () -> p.removeFrame(FrameSet.AST__CURRENT));
        assertTrue(e.getMsgText().contains("Cannot delete Frame number -1 "), e.getMsgText());
        assertEquals(5, p.getNframe());
    }

    /** Removing a Frame before the pixel Frame keeps the pixel Frame the same Frame. */
    @Test
    void thePixelFrameFollowsARemoval() {
        Plot3D p = Plot3DCases.attrsStart("test1");
        int pix = p.pixFrame();
        String domain = p.getFrame(pix).getDomain();
        p.removeFrame(1);
        assertEquals(pix - 1, p.pixFrame());
        assertEquals(domain, p.getFrame(p.pixFrame()).getDomain());
        assertThrows(AstException.class, () -> p.removeFrame(p.pixFrame()));
    }

    /**
     * The inner Plots follow a removal before the pixel Frame's index moves, as in C, so they look
     * for it one place too far on: where it is the last Frame, the removal fails after the Frame has
     * gone, and the index stays as it was.
     */
    @Test
    void aRemovalThatFailsLeavesThePixelFrameIndex() {
        Plot3D p = new Plot3D(Plot3DCases.frame("frame4"), new float[] {0f, 0f, 0f, 1f, 1f, 1f}, Plot3DCases.TEST1_BOX);
        int nframe = p.getNframe();
        int pix = p.pixFrame();
        AstException e = assertThrows(AstException.class, () -> p.removeFrame(2));
        assertEquals(AstException.AST__FRMIN, e.getStatus());
        assertEquals(nframe - 1, p.getNframe());
        assertEquals(pix, p.pixFrame());
    }

    /** Unlike a Plot, a Plot3D does not normalise the positions it gives in the current Frame. */
    @Test
    void transformDoesNotNormalise() {
        for (JsonNode c : DATA.get("CONSTRUCT_CASES")) {
            if ("skywrap".equals(c.get("id").asText())) {
                Plot3D p = Plot3DCases.build(c);
                double[] at = Plot3DCases.doubles(c.get("graphics").get(4));
                // The point is at RA 6.9, beyond 2 pi.
                double ra = point(p, at)[0];
                assertTrue(ra > 2 * Math.PI, "RA " + ra);
                assertEquals(point(new FrameSet(p), at)[0], ra);
                assertEquals(point(p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT), at)[0], ra);
                return;
            }
        }
        throw new AssertionError("no skywrap case");
    }

    /** A change made to one of the inner Plots stays on that Plot. */
    @Test
    void thePlanesAreThreePlots() {
        Plot3D p = Plot3DCases.attrsStart("null");
        p.plane(Plot3D.XZ).setAxisValue(AxisAttr.EDGE, 1, 1);
        assertEquals(1, p.plane(Plot3D.XZ).axisValue(AxisAttr.EDGE, 1));
        assertEquals(3, p.plane(Plot3D.XY).axisValue(AxisAttr.EDGE, 1));
        assertEquals(3, p.plane(Plot3D.YZ).axisValue(AxisAttr.EDGE, 1));
        AstException e = assertThrows(AstException.class, () -> p.plane(4));
        assertEquals(AstException.AST__INTER, e.getStatus());
    }

    /** A Plot3D is the FrameSet it holds: what reads the FrameSet gives the same through either. */
    @Test
    void aPlot3DDoesWhatItsFrameSetDoes() {
        Plot3D p = Plot3DCases.attrsStart("test1");
        FrameSet fs = new FrameSet(p);
        assertEquals(5, p.getNframe());
        assertEquals(3, p.getNin());
        assertEquals(3, p.getNout());
        for (int i = 1; i <= p.getNframe(); i++) {
            assertSame(fs.getFrame(i), p.getFrame(i));
        }
        for (String attr : new String[] {"Title", "Domain", "Label(1)", "Unit(3)", "Epoch", "Base", "Current"}) {
            assertEquals(fs.getC(attr), p.getC(attr), attr);
        }
        double[] a = {4.84, 0.022, 340.0};
        double[] b = {4.85, 0.023, 341.0};
        assertEquals(fs.distance(a, b), p.distance(a, b));
        assertArrayEquals(fs.offset(a, b, 0.001), p.offset(a, b, 0.001));
        assertEquals(fs.format(1, 4.84), p.format(1, 4.84));
        // An error on the FrameSet, whose current Frame has three axes, is the Plot3D's too.
        AstException e = assertThrows(AstException.class, () -> p.offset2(a, 0.1, 0.1, new double[3]));
        assertEquals(
                assertThrows(AstException.class, () -> fs.offset2(a, 0.1, 0.1, new double[3]))
                        .getStatus(),
                e.getStatus());

        AstObject simplified = p.simplify();
        assertInstanceOf(Plot3D.class, simplified);
        assertTrue(p.astEqual(p.copy()));
        assertFalse(p.astEqual(fs));
        assertFalse(fs.astEqual(p));
    }

    /** Two Plot3Ds differ if one of their Plots or their Norms do. */
    @Test
    void equalityComparesThePlotsAndNorm() {
        Plot3D p = Plot3DCases.attrsStart("null");
        Plot3D q = (Plot3D) p.copy();
        assertTrue(p.astEqual(q));
        q.setNorm(2, 3.0);
        assertFalse(p.astEqual(q));
        q.clearNorm(2);
        assertTrue(p.astEqual(q));
        q.plane(Plot3D.YZ).setCurrent(1);
        assertFalse(p.astEqual(q));
    }

    /** What C's {@code Cast} gives, plot3d.c's own rule for a Plot included. */
    @Test
    void casts() {
        Plot3D p = Plot3DCases.attrsStart("test1");
        Frame same = p.cast((Frame) p.copy());
        assertInstanceOf(Plot3D.class, same);
        assertNotSame(p, same);
        Frame plot = p.cast(new Plot(null, new float[] {0f, 0f, 1f, 1f}, new double[] {0, 0, 1, 1}));
        assertSame(Plot.class, plot.getClass());
        assertEquals(ChannelText.dump(p.plane(Plot3D.XY)), ChannelText.dump(plot));
        Frame fs = p.cast(new FrameSet(new Frame(1)));
        assertSame(FrameSet.class, fs.getClass());
        assertEquals(ChannelText.dump(new FrameSet(p).copy()), ChannelText.dump(fs));
    }

    /**
     * Each inner Plot of a new Plot3D dumps byte for byte as C's: the {@code PlotXY}, {@code PlotXZ}
     * and {@code PlotYZ} objects in the dumps of {@code fixtures/plot3d/expected}.
     */
    @Test
    void theInnerPlotsDumpAsInC() {
        Object[][] rows = {
            {"test1", Plot3DCases.frame("test1"), Plot3DCases.UNIT_BOX, Plot3DCases.TEST1_BOX},
            {"cube", Plot3DCases.frame("cube"), Plot3DCases.UNIT_BOX, new double[] {0.5, 0.5, 0.5, 100.5, 100.5, 100.5}
            },
            {"region_plot", Plot3DCases.frame("region"), new float[] {0f, 0f, 0f, 1f, 1f, 1f}, Plot3DCases.TEST1_BOX},
        };
        String[] keys = {" PlotXY =", " PlotXZ =", " PlotYZ ="};
        for (Object[] row : rows) {
            Plot3D p = new Plot3D((Frame) row[1], (float[]) row[2], (double[]) row[3]);
            List<String> c = CValues.lines(Fixtures.read("plot3d/expected/" + row[0] + ".dump"));
            for (int k = 0; k < 3; k++) {
                int from = c.indexOf(keys[k]) + 1;
                List<String> rest = c.subList(from, c.size());
                List<String> want = rest.subList(0, rest.indexOf(" End Plot") + 1);
                assertEquals(
                        String.join("\n", want) + "\n",
                        ChannelText.toCString(p.plane(Plot3DCases.PLANES[k])),
                        row[0] + keys[k]);
            }
        }
    }

    /** The changes made in turn to a copy and to its original. */
    private static List<Consumer<Plot3D>> changes() {
        return Arrays.asList(
                p -> p.setCurrent(3),
                p -> p.setTitle("changed"),
                p -> p.setRootCorner("UUL"),
                p -> p.setNorm(1, 5.0),
                p -> p.setAxisValue(AxisAttr.MINTICK, 2, 7),
                p -> p.setScalar(Scalar.TOL, 0.1),
                p -> p.setStyle(PlotAttrs.StyleAttr.COLOUR, PlotElement.GRID3, 4),
                p -> p.removeFrame(4),
                p -> p.plane(Plot3D.XZ).setTitle("changed"));
    }

    /** A change to a copy is not seen in its original, nor one to the original in the copy. */
    @Test
    void aCopyIsIndependent() {
        for (Consumer<Plot3D> change : changes()) {
            Plot3D p = Plot3DCases.attrsStart("test1");
            Plot3D copy = (Plot3D) p.copy();
            String norms = Arrays.toString(new double[] {p.getNorm(1)}) + p.getRootCorner() + p.pixFrame();
            List<String> before = Plot3DCases.dumps(p);
            assertEquals(before, Plot3DCases.dumps(copy));
            change.accept(copy);
            assertEquals(before, Plot3DCases.dumps(p));
            assertEquals(norms, Arrays.toString(new double[] {p.getNorm(1)}) + p.getRootCorner() + p.pixFrame());
            List<String> changed = Plot3DCases.dumps(copy);
            change.accept(p);
            assertEquals(changed, Plot3DCases.dumps(p));
            Plot3D again = (Plot3D) p.copy();
            change.accept(p);
            assertEquals(changed, Plot3DCases.dumps(again));
        }
    }

    /** A copy's faces measure text for the copy: its RootCorner does not turn the original's faces. */
    @Test
    void aCopysFacesBelongToIt() throws Exception {
        StringWriter first = new StringWriter();
        StringWriter second = new StringWriter();
        try (LogGrf3D a = new LogGrf3D(first);
                LogGrf3D b = new LogGrf3D(second)) {
            Plot3D p = new Plot3D(null, new float[] {0f, 0f, 0f, 1f, 1f, 1f}, new double[] {0, 0, 0, 10, 20, 30}, a);
            Plot3D copy = (Plot3D) p.copy();
            assertSame(a, copy.getGrf3D());
            copy.setGrf3D(b);
            copy.setRootCorner("UUU");
            assertSame(a, p.getGrf3D());
            float[] x = {0.25f, 0.5f};
            float[] y = {0.125f, 0.75f};
            p.plane(Plot3D.XY).grf().line(2, x, y);
            copy.plane(Plot3D.XY).grf().line(2, x, y);
            copy.plane(Plot3D.XZ).grf().mark(2, x, y, 3);
            copy.plane(Plot3D.YZ).grf().text("t", 0.25f, 0.5f, "CC", 0f, 1f);
        }
        assertEquals("G3DLine n=2 (0.250,0.125,0.000) (0.500,0.750,0.000)\n", first.toString());
        assertEquals(
                "G3DLine n=2 (0.250,0.125,1.000) (0.500,0.750,1.000)\n"
                        + "G3DMark type=3 norm=(0.000,1.000,0.000) n=2 (0.250,1.000,0.125) (0.500,1.000,0.750)\n"
                        + "G3DText \"t\" ref=(1.000,0.250,0.500) just=CC up=(0.000,0.000,1.000)"
                        + " norm=(1.000,0.000,0.000)\n",
                second.toString());
    }

    /** The faces measure text in their own two axes, at one scale and with M justification. */
    @Test
    void aFaceMeasuresInItsPlane() throws Exception {
        Plot3D p = Plot3DCases.attrsStart("null");
        for (int plane : Plot3DCases.PLANES) {
            Grf face = p.plane(plane).grf();
            assertArrayEquals(new float[] {1f, 1f}, face.scales());
            assertEquals(1, face.cap(Grf.GRF__SCALES, 1));
            assertEquals(1, face.cap(Grf.GRF__MJUST, 1));
            assertEquals(p.getGrf3D().cap(Grf.GRF__ESC, 1), face.cap(Grf.GRF__ESC, 1));
            float ch = p.getGrf3D().qch();
            assertArrayEquals(new float[] {ch, ch}, face.qch());
            float[][] box = face.txExt("abc", 0.5f, 0.25f, "CC", 0f, 1f);
            assertEquals(2, box.length);
            float cx = (box[0][0] + box[0][1] + box[0][2] + box[0][3]) / 4;
            assertEquals(0.5f, cx, 1e-6f);
            // The first corner is the bottom left and the third the top right, with the position between.
            assertTrue(box[0][0] < 0.5f || box[0][2] < 0.5f, Arrays.toString(box[0]));
            assertTrue(box[1][0] < 0.25f && box[1][2] > 0.25f, Arrays.toString(box[1]));
            assertNotEquals(box[0][0], box[0][1]);
        }
    }

    /**
     * A graphics module that measures text differently changes none of the inner Plots of the
     * construction cases, so what a Plot3D holds does not depend on the module it is made with.
     */
    @Test
    void theInnerPlotsDoNotDependOnTheModule() {
        for (JsonNode c : DATA.get("CONSTRUCT_CASES")) {
            Plot3D p = Plot3DCases.build(c);
            try (LogGrf3D log = new LogGrf3D(new StringWriter())) {
                log.setScale(20.0);
                Plot3D q = new Plot3D(
                        Plot3DCases.frame(c.get("id").asText()),
                        Plot3DCases.floats(c.get("graphbox")),
                        Plot3DCases.doubles(c.get("basebox")),
                        log);
                assertEquals(
                        Plot3DCases.dumps(p), Plot3DCases.dumps(q), c.get("id").asText());
            }
        }
    }

    /** The settings of a string reach the inner Plots, which are brought up to date once at its end. */
    @Test
    void settingsReachTheInnerPlots() {
        Plot3D p = Plot3DCases.attrsStart("test1");
        p.set("MinTick(2)=4,Tol=0.05,Title=Cube");
        assertEquals(4, p.plane(Plot3D.XY).axisValue(AxisAttr.MINTICK, 2));
        assertEquals(4, p.plane(Plot3D.YZ).axisValue(AxisAttr.MINTICK, 1));
        assertEquals(0.05, p.plane(Plot3D.XZ).scalar(Scalar.TOL));
        p.clear("MinTick(2),Tol");
        assertFalse(p.plane(Plot3D.XY).testAxisValue(AxisAttr.MINTICK, 2));
        assertFalse(p.plane(Plot3D.XZ).testScalar(Scalar.TOL));
    }

    /** The boxes must have a value for each corner's coordinates. */
    @Test
    void shortBoxesAreRefused() {
        List<Object[]> boxes = new ArrayList<>();
        boxes.add(new Object[] {new float[5], new double[6]});
        boxes.add(new Object[] {new float[6], new double[5]});
        for (Object[] b : boxes) {
            assertThrows(IllegalArgumentException.class, () -> new Plot3D(null, (float[]) b[0], (double[]) b[1]));
        }
    }
}
