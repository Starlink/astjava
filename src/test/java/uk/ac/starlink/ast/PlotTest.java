package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Kind;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotAttrs.StyleAttr;
import uk.ac.starlink.ast.grf.DefaultGrf;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Plots, checked against the C library: a translation of Rust {@code tests/test_plot.rs}. The
 * expected values are {@code oracle/plot_construct.json}, {@code oracle/plot_attrs.json} and
 * {@code oracle/plot_native.json}, converted from the output of {@code
 * probes/plot_construct_probe.c}, {@code probes/plot_attrs_probe.c} and {@code
 * probes/plot_native_probe.c} run against the C library at {@code 51123135}.
 *
 * <p>Divergences from the Rust:
 *
 * <ul>
 *   <li>Rust's {@code plot_forwards_the_frameset_methods_c_inherits} checks that a generated file
 *       forwards each Frame and Mapping method; a Java class inherits them (listed on {@code
 *       deferred/rust-tests.txt}).
 *   <li>The attribute scenarios read each attribute through the package-private accessors that give
 *       the stored value or the fixed default, as C's protected accessors do, where the public
 *       string interface gives, for an attribute that is not set and that a grid works out, the
 *       value a grid would use.
 * </ul>
 */
class PlotTest {

    private static final JsonNode CONSTRUCT = ProbeData.load("plot_construct");

    private static final JsonNode ATTRS = ProbeData.load("plot_attrs");

    private static final JsonNode NATIVE = ProbeData.load("plot_native");

    private static double[] doubles(JsonNode a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ProbeData.toDouble(a.get(i));
        }
        return out;
    }

    private static float[] floats(JsonNode a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) ProbeData.toDouble(a.get(i));
        }
        return out;
    }

    /** The FrameSet of the header fixture {@code car1.head}. */
    static FrameSet car1() {
        return FitsHeaders.readFrameSet(FitsHeaders.fixture("wcsconv/inputs/car1.head"));
    }

    /** The Frame a construction case id names, built as the probe builds it. */
    private static Frame frame(String id) {
        switch (id) {
            case "basic2":
                return new Frame(2);
            case "basic2_perm":
                Frame perm = new Frame(2);
                perm.setDomain("PIX");
                perm.permAxes(new int[] {2, 1});
                return perm;
            case "basic3":
                Frame cube = new Frame(3);
                cube.setDomain("CUBE");
                return cube;
            case "sky":
                return new SkyFrame();
            case "sky_spec":
                return new CmpFrame(new SkyFrame(), new SpecFrame());
            case "fs_cube":
                Frame cubeBase = new Frame(3);
                cubeBase.setDomain("CUBE");
                FrameSet cubeSet = new FrameSet(cubeBase);
                Frame world = new Frame(3);
                world.setDomain("WORLD");
                cubeSet.addFrame(FrameSet.AST__BASE, new ZoomMap(3, 2.0), world);
                return cubeSet;
            case "fs_sky_spec":
                FrameSet skySpec = new FrameSet(new CmpFrame(new SkyFrame(), new SpecFrame()));
                Frame world3 = new Frame(3);
                world3.setDomain("WORLD");
                skySpec.addFrame(FrameSet.AST__BASE, new UnitMap(3), world3);
                return skySpec;
            case "car1":
                return car1();
            case "plot_of_sky":
                return new Plot(new SkyFrame(), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 1, 1});
            default:
                throw new IllegalArgumentException("unknown frame id " + id);
        }
    }

    private static Plot build(JsonNode c) {
        String id = c.get("id").asText();
        Frame f = "null".equals(id) ? null : frame(id);
        return new Plot(f, floats(c.get("graphbox")), doubles(c.get("basebox")));
    }

    @Test
    void plotConstructionMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int n = 0;
        for (JsonNode c : CONSTRUCT.get("CONSTRUCT_CASES")) {
            String what = "case " + n++ + " (" + c.get("id").asText() + ")";
            Plot plot = build(c);
            List<String> domains = new ArrayList<>();
            for (int i = 1; i <= plot.getNframe(); i++) {
                domains.add(plot.getFrame(i).getDomain());
            }
            List<String> wantDomains = new ArrayList<>();
            for (JsonNode d : c.get("domains")) {
                wantDomains.add(d.asText());
            }
            Frame graphics = plot.getFrame(1);
            String got = plot.getNframe() + " " + plot.getBase() + " " + plot.getCurrent() + " " + domains + " "
                    + java.util.Arrays.toString(new double[] {plot.xlo, plot.ylo, plot.xhi, plot.yhi}) + " "
                    + plot.xrev + plot.yrev + " " + graphics.getDirection(1) + graphics.getDirection(2);
            String want = c.get("nframe").asInt() + " " + c.get("base").asInt() + " "
                    + c.get("current").asInt() + " "
                    + wantDomains + " " + java.util.Arrays.toString(doubles(c.get("bounds"))) + " "
                    + c.get("reversed").get(0).asBoolean()
                    + c.get("reversed").get(1).asBoolean() + " "
                    + c.get("directions").get(0).asBoolean()
                    + c.get("directions").get(1).asBoolean();
            if (!got.equals(want)) {
                failures.add(what + ": got " + got + ", C gives " + want);
                continue;
            }
            for (int p = 0; p < 5; p++) {
                double[] g = doubles(c.get("graphics").get(p));
                double[] fwd = FitsHeaders.tran(plot, g, true);
                double[] wantFwd = doubles(c.get("forward").get(p));
                if (!CValues.cValuesEq(fwd, wantFwd)) {
                    failures.add(what + " point " + p + ": forward " + java.util.Arrays.toString(fwd) + ", C gives "
                            + java.util.Arrays.toString(wantFwd));
                    continue;
                }
                double[] back = FitsHeaders.tran(plot, wantFwd, false);
                double[] wantBack = doubles(c.get("inverse").get(p));
                if (!CValues.cValuesEq(back, wantBack)) {
                    failures.add(what + " point " + p + ": inverse " + java.util.Arrays.toString(back) + ", C gives "
                            + java.util.Arrays.toString(wantBack));
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void plotRejectsABadBox() {
        Frame frame = new Frame(2);
        for (JsonNode pair : CONSTRUCT.get("BAD_BOX_CASES")) {
            AstException e = assertThrows(
                    AstException.class,
                    () -> new Plot(frame, floats(pair.get(0)), doubles(pair.get(1))),
                    pair.toString());
            assertEquals(AstException.AST__BADBX, e.getStatus(), pair.toString());
        }
    }

    @Test
    void aOneDimensionalBaseFrameIsRejected() {
        AstException e = assertThrows(
                AstException.class,
                () -> new Plot(new Frame(1), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 1, 1}));
        assertEquals(AstException.AST__NAXIN, e.getStatus());
    }

    /** A Plot is a FrameSet to code that treats FrameSets specially: finding a sky Frame searches its Frames. */
    @Test
    void aPlotIsSearchedAsAFrameSet() {
        JsonNode cases = CONSTRUCT.get("CONSTRUCT_CASES");
        JsonNode car1 = null;
        for (JsonNode c : cases) {
            if ("car1".equals(c.get("id").asText())) {
                car1 = c;
            }
        }
        Plot plot = build(car1);
        assertNotNull(plot.findFrame(new SkyFrame(), ""), "a sky Frame is found in the Plot");
        assertInstanceOf(FrameSet.class, plot);
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /** The Plot an attributes scenario id names, built as the probe builds it. */
    private static Plot attrsPlot(String id) {
        float[] g = {0.1f, 0.1f, 0.9f, 0.9f};
        double[] skyBox = {0.0, -0.5, 1.0, 0.5};
        switch (id) {
            case "basic2":
                return new Plot(new Frame(2), g, new double[] {0.0, 0.0, 100.0, 50.0});
            case "basic2_pos":
                return new Plot(new Frame(2), g, new double[] {1.0, 2.0, 100.0, 50.0});
            case "basic2_neg":
                return new Plot(new Frame(2), g, new double[] {-100.0, -50.0, -1.0, -2.0});
            case "basic2_rev":
                return new Plot(
                        new Frame(2), new float[] {0.9f, 0.1f, 0.1f, 0.9f}, new double[] {1.0, 2.0, 100.0, 50.0});
            case "sky":
                return new Plot(new SkyFrame(), g, skyBox);
            case "sky_gal":
                SkyFrame gal = new SkyFrame();
                gal.set("System=Galactic");
                return new Plot(gal, g, skyBox);
            case "sky_azel":
                SkyFrame azel = new SkyFrame();
                azel.set("System=AzEl");
                return new Plot(azel, g, skyBox);
            case "sky_spec":
                return new Plot(new CmpFrame(new SpecFrame(), new SkyFrame()), g, new double[] {1.0, 1.0, 2.0, 2.0});
            case "car1":
                return new Plot(car1(), g, new double[] {0.0, 0.0, 2962.0, 562.0});
            default:
                throw new IllegalArgumentException("unknown frame id " + id);
        }
    }

    private static Scalar scalarNamed(String lower) {
        for (Scalar s : Scalar.values()) {
            if (s.lower.equals(lower)) {
                return s;
            }
        }
        return null;
    }

    private static AxisAttr axisAttrNamed(String lower) {
        for (AxisAttr a : AxisAttr.values()) {
            if (a.lower.equals(lower)) {
                return a;
            }
        }
        throw new IllegalArgumentException("no attribute " + lower);
    }

    private static final String[] EDGE_OF_CODE = {"left", "top", "right", "bottom"};

    private static final String[] LABELLINGS = {"exterior", "interior"};

    private static final String[] TEXT_GAP_TYPES = {"box", "plot"};

    /** An attribute's set state and value, as the probe prints them: the value as {@code I(1)}, {@code D(0.5)} or {@code S(left)}. */
    private static String[] query(Plot plot, String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        int open = lower.indexOf('(');
        Scalar s = open < 0 ? scalarNamed(lower) : null;
        boolean set;
        Kind kind;
        double value;
        String text = null;
        if (s != null) {
            set = plot.testScalar(s);
            kind = s.kind;
            value = plot.scalar(s);
            if (s == Scalar.LABELLING) {
                text = LABELLINGS[(int) value];
            } else if (s == Scalar.TEXTGAPTYPE) {
                text = TEXT_GAP_TYPES[(int) value];
            }
        } else {
            AxisAttr a = axisAttrNamed(lower.substring(0, open));
            int axis = Integer.parseInt(lower.substring(open + 1, lower.length() - 1));
            set = plot.testAxisValue(a, axis);
            kind = a.kind;
            value = plot.axisValue(a, axis);
            if (a == AxisAttr.EDGE) {
                text = EDGE_OF_CODE[(int) value];
            } else if (a == AxisAttr.LOGPLOT) {
                value = value != 0 ? 1 : 0;
            }
        }
        if (text != null) {
            return new String[] {Boolean.toString(set), "S", text};
        }
        switch (kind) {
            case FLAG:
            case INT:
                return new String[] {Boolean.toString(set), "I", Integer.toString((int) value)};
            case DOUBLE:
                return new String[] {Boolean.toString(set), "D", Double.toString(value)};
            default:
                throw new IllegalStateException("kind " + kind);
        }
    }

    private static boolean sameValue(String[] got, JsonNode want) {
        String variant = want.get("variant").asText();
        if (!got[1].equals(variant)) {
            return false;
        }
        switch (variant) {
            case "D":
                return CValues.cValueEq(Double.parseDouble(got[2]), ProbeData.toDouble(want.get("value")));
            case "I":
                return Integer.parseInt(got[2]) == want.get("value").asInt();
            case "S":
                return got[2].equals(want.get("value").asText());
            default:
                throw new IllegalStateException("unexpected value " + want);
        }
    }

    @Test
    void plotAttributesMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int n = 0;
        for (JsonNode sc : ATTRS.get("SCENARIOS")) {
            String what = "scenario " + n++ + " (" + sc.get("id").asText() + " \""
                    + sc.get("set").asText() + "\" clear \"" + sc.get("clear").asText() + "\")";
            Plot plot = attrsPlot(sc.get("id").asText());
            AstException error = null;
            try {
                if (!sc.get("set").asText().isEmpty()) {
                    plot.set(sc.get("set").asText());
                }
                if (!sc.get("clear").asText().isEmpty()) {
                    plot.clear(sc.get("clear").asText());
                }
            } catch (AstException e) {
                error = e;
            }
            JsonNode want = sc.get("attrs");
            if (want.isNull()) {
                if (error == null) {
                    failures.add(what + ": C rejects it, Java accepts it");
                }
                continue;
            }
            if (error != null) {
                failures.add(what + ": " + error);
                continue;
            }
            for (JsonNode a : want) {
                String name = a.get(0).asText();
                String[] got = query(plot, name);
                boolean setOk = a.get(1).isNull() || a.get(1).asBoolean() == Boolean.parseBoolean(got[0]);
                if (!setOk || !sameValue(got, a.get(2))) {
                    failures.add(what + ": " + name + " got (" + got[0] + ", " + got[1] + "(" + got[2] + ")), C gives ("
                            + a.get(1) + ", " + a.get(2) + ")");
                }
            }
            double[][] points = {{0.15, 0.2}, {0.5, 0.5}, {0.85, 0.8}};
            JsonNode forward = sc.get("forward");
            for (int k = 0; k < forward.size(); k++) {
                double[] out = FitsHeaders.tran(plot, points[k], true);
                double[] wantOut = doubles(forward.get(k));
                if (!CValues.cValuesEq(out, wantOut)) {
                    failures.add(what + ": point " + k + " goes to " + java.util.Arrays.toString(out) + ", C gives "
                            + java.util.Arrays.toString(wantOut));
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static PlotElement elementNamed(String label) {
        for (int i = 0; i < PlotElement.NPID; i++) {
            if (PlotElement.at(i).label().equalsIgnoreCase(label)) {
                return PlotElement.at(i);
            }
        }
        for (PlotElement e : new PlotElement[] {
            PlotElement.AXES, PlotElement.NUMLAB, PlotElement.TEXTLAB, PlotElement.GRID, PlotElement.TICKS
        }) {
            if (e.label().equalsIgnoreCase(label)) {
                return e;
            }
        }
        throw new IllegalArgumentException("no element " + label);
    }

    private static StyleAttr styleAttrNamed(String name) {
        for (StyleAttr a : StyleAttr.values()) {
            if (a.cName.equalsIgnoreCase(name)) {
                return a;
            }
        }
        throw new IllegalArgumentException("no style attribute " + name);
    }

    @Test
    void plotStylesMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int n = 0;
        for (JsonNode sc : ATTRS.get("STYLE_SCENARIOS")) {
            String what = "style scenario " + n++ + " (\"" + sc.get("set").asText() + "\" clear \""
                    + sc.get("clear").asText() + "\")";
            Plot plot = attrsPlot("basic2");
            AstException error = null;
            try {
                if (!sc.get("set").asText().isEmpty()) {
                    plot.set(sc.get("set").asText());
                }
                if (!sc.get("clear").asText().isEmpty()) {
                    plot.clear(sc.get("clear").asText());
                }
            } catch (AstException e) {
                error = e;
            }
            JsonNode want = sc.get("attrs");
            if (want.isNull()) {
                if (error == null) {
                    failures.add(what + ": C rejects it, Java accepts it");
                }
                continue;
            }
            if (error != null) {
                failures.add(what + ": " + error);
                continue;
            }
            for (JsonNode a : want) {
                StyleAttr attr = styleAttrNamed(a.get(0).asText());
                PlotElement element = elementNamed(a.get(1).asText());
                boolean set = plot.testStyle(attr, element);
                double value = plot.styleValue(attr, element);
                JsonNode v = a.get(3);
                boolean ok = set == a.get(2).asBoolean()
                        && ("I".equals(v.get("variant").asText())
                                ? (int) value == v.get("value").asInt()
                                : value == ProbeData.toDouble(v.get("value")));
                if (!ok) {
                    failures.add(what + ": " + attr.cName + "(" + element.label() + ") got (" + set + ", " + value
                            + "), C gives (" + a.get(2) + ", " + v + ")");
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    // ------------------------------------------------------------------
    // Native dumps
    // ------------------------------------------------------------------

    private static Plot dumpCasePlot(JsonNode c) {
        String id = c.get("plot").asText();
        Plot plot;
        if (id.startsWith("construct:")) {
            int k = Integer.parseInt(id.substring("construct:".length()));
            plot = build(CONSTRUCT.get("CONSTRUCT_CASES").get(k));
        } else {
            plot = attrsPlot(id);
        }
        if (!c.get("set").asText().isEmpty()) {
            plot.set(c.get("set").asText());
        }
        return plot;
    }

    private static Plot readPlot(String dump) {
        AstObject obj = ChannelText.read(dump);
        assertInstanceOf(Plot.class, obj, "read a " + obj.astClass());
        return (Plot) obj;
    }

    @Test
    void plotDumpsMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int n = 0;
        for (JsonNode c : NATIVE.get("DUMP_CASES")) {
            String got = ChannelText.dump(dumpCasePlot(c));
            if (!got.equals(c.get("dump").asText())) {
                failures.add("case " + n + " (" + c.get("plot").asText() + " \""
                        + c.get("set").asText() + "\"):\n--- C\n"
                        + c.get("dump").asText() + "--- Java\n" + got);
            }
            n++;
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** testplotattr.c: a Plot attribute that was never assigned is unset, so the dump carries no ForceExterior at all. */
    @Test
    void aNewPlotHasNoAttributeSet() {
        Frame frame = new Frame(2);
        frame.setDomain("PIXEL");
        Plot plot = new Plot(frame, new float[] {0f, 0f, 1f, 1f}, new double[] {0.5, 0.5, 100.5, 100.5});
        assertFalse(plot.test("ForceExterior"));
        assertEquals(0, plot.getI("ForceExterior"));
        assertFalse(ChannelText.toCString(plot).contains("FrcExt"));
        plot.setI("ForceExterior", 1);
        assertTrue(plot.test("ForceExterior") && plot.getI("ForceExterior") == 1);
        plot.clear("ForceExterior");
        assertFalse(plot.test("ForceExterior"));
        assertFalse(plot.test("TickAll") || plot.test("Border") || plot.test("Invisible") || plot.test("Clip"));
    }

    @Test
    void plotDumpsRoundTrip() {
        List<String[]> dumps = new ArrayList<>();
        for (JsonNode c : NATIVE.get("DUMP_CASES")) {
            dumps.add(new String[] {c.get("plot").asText(), c.get("dump").asText()});
        }
        for (JsonNode c : NATIVE.get("LOAD_CASES")) {
            dumps.add(new String[] {c.get("what").asText(), c.get("dump").asText()});
        }
        List<String> failures = new ArrayList<>();
        for (String[] d : dumps) {
            String got = ChannelText.dump(readPlot(d[1]));
            if (!got.equals(d[1])) {
                failures.add(d[0] + ":\n--- C\n" + d[1] + "--- Java\n" + got);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static final double[][] CLIP_POINTS = {{0.15, 0.2}, {0.5, 0.5}, {0.85, 0.8}};

    @Test
    void clippedTransformMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : NATIVE.get("LOAD_CASES")) {
            String what = c.get("what").asText();
            Plot plot = readPlot(c.get("dump").asText());
            int remove = c.get("remove").asInt();
            if (remove != 0) {
                plot.removeFrame(remove);
                String got = ChannelText.dump(plot);
                if (!got.equals(c.get("removed_dump").asText())) {
                    failures.add(what + ": after removing Frame " + remove + ":\n--- C\n"
                            + c.get("removed_dump").asText() + "--- Java\n" + got);
                }
            }
            for (int k = 0; k < 3; k++) {
                double[] out = FitsHeaders.tran(plot, CLIP_POINTS[k], true);
                double[] want = doubles(c.get("forward").get(k));
                if (!CValues.cValuesEq(out, want)) {
                    failures.add(what + ": point " + k + " goes to " + java.util.Arrays.toString(out) + ", C gives "
                            + java.util.Arrays.toString(want));
                }
            }
            // Inverted, the clipping Frame of a Plot clipped in its current Frame is the base Frame
            // of a backward transform.
            Plot inverted = (Plot) plot.copy();
            inverted.invert();
            for (int k = 0; k < 3; k++) {
                double[] out = FitsHeaders.tran(inverted, CLIP_POINTS[k], false);
                double[] want = doubles(c.get("inverted_backward").get(k));
                if (!CValues.cValuesEq(out, want)) {
                    failures.add(what + ": inverted, point " + k + " goes back to " + java.util.Arrays.toString(out)
                            + ", C gives " + java.util.Arrays.toString(want));
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** The single-point helpers reach a Plot's own transform, which normalises and clips, as C's astTran2 does. */
    @Test
    void tran2ThroughAPlotNormalisesAndClipsAsCDoes() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : NATIVE.get("LOAD_CASES")) {
            Plot plot = readPlot(c.get("dump").asText());
            int remove = c.get("remove").asInt();
            if (remove != 0) {
                plot.removeFrame(remove);
            }
            if (plot.getNout() != 2) {
                continue;
            }
            double[][] out = plot.tran2(3, new double[] {0.15, 0.5, 0.85}, new double[] {0.2, 0.5, 0.8}, true);
            for (int k = 0; k < 3; k++) {
                double[] got = {out[0][k], out[1][k]};
                double[] want = doubles(c.get("forward").get(k));
                if (!CValues.cValuesEq(got, want)) {
                    failures.add(c.get("what").asText() + ": point " + k + " goes to " + java.util.Arrays.toString(got)
                            + ", C gives " + java.util.Arrays.toString(want));
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * A copy of a Plot and a simplified Plot are Plots, and a Plot equals a Plot but not the FrameSet
     * of its Frames, as in C.
     */
    @Test
    void aCopyAndASimplifiedPlotArePlotsAndEqualOnlyAPlot() {
        Plot plot = new Plot(new SkyFrame(), new float[] {0.0f, 0.0f, 1.0f, 1.0f}, new double[] {0.0, -1.0, 8.0, 1.0});
        assertEquals("Plot", plot.copy().astClass());
        assertEquals("Plot", plot.simplify().astClass());
        assertTrue(plot.astEqual((Plot) plot.copy()));
        FrameSet inner = (FrameSet) plot.cast(new FrameSet(new Frame(2)));
        assertEquals("FrameSet", inner.astClass());
        assertFalse(plot.astEqual(inner));
        assertFalse(inner.astEqual(plot));
    }

    /**
     * A Plot with more than three inputs, here one of a 4-D Frame used in the inverse direction,
     * rejects a fourth axis for Plot's per-axis attributes, which C holds for three axes only.
     */
    @Test
    void aFourthAxisOfAPlotAttributeIsRejected() {
        Plot plot = new Plot(new Frame(4), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 1, 1});
        plot.invert();
        assertEquals(4, plot.getNin());
        assertEquals(
                AstException.AST__AXIIN,
                assertThrows(AstException.class, () -> plot.getD("LabelAt(4)")).getStatus());
        assertThrows(AstException.class, () -> plot.setD("Gap(4)", 1.0));
        assertEquals(AstObject.AST__BAD, plot.axisValue(AxisAttr.LABELAT, 3), "a third axis is accepted");
        // The current Frame of the inverted Plot is its graphics Frame, which has no third axis, so
        // C's GetLabelUnits, which asks for the primary Frame of the axis, fails as it does here;
        // the Rust port, whose primary_frame has no error, dumps the Plot.
        AstException e = assertThrows(AstException.class, () -> ChannelText.dump(plot));
        assertEquals(AstException.AST__AXIIN, e.getStatus());
    }

    /** Frames are added to a Plot, and its base and current Frames chosen, through the Plot itself. */
    @Test
    void framesAreAddedAndSelectedThroughThePlot() {
        Plot plot = new Plot(new Frame(2), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 1, 1});
        Frame extra = new Frame(2);
        extra.setDomain("EXTRA");
        plot.addFrame(FrameSet.AST__CURRENT, new UnitMap(2), extra);
        assertEquals(3, plot.getNframe());
        assertEquals(3, plot.getCurrent());
        assertEquals("EXTRA", plot.getDomain());
        plot.setCurrent(2);
        assertEquals(2, plot.getCurrent());
        plot.setBase(3);
        assertEquals(3, plot.getBase());
        assertEquals(
                AstException.AST__FRMIN,
                assertThrows(AstException.class, () -> plot.setBase(4)).getStatus());
    }

    /** A Plot names its class as C does in messages about the Frame it is. */
    @Test
    void aPlotIsNamedAsAPlotInMessages() {
        Plot plot = new Plot(new Frame(3), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 1, 1});
        AstException e = assertThrows(
                AstException.class,
                () -> new Ellipse(plot, 1, new double[] {0, 0}, new double[] {1, 1}, new double[] {0}, null));
        assertTrue(e.getMsgText().contains("The supplied Plot has 3 axes"), e.getMsgText());
    }

    /** LabelUnits defaults to false for a celestial axis held in a FrameSet inside the Plot's current Frame. */
    @Test
    void labelUnitsFindsASkyAxisInsideAFrameSet() {
        FrameSet inner = new FrameSet(new SkyFrame());
        CmpFrame frame = new CmpFrame(inner, new SpecFrame());
        Plot plot = new Plot(frame, new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0, 0, 1, 1});
        // Through the typed accessor: the public one, for an attribute that is not set, works out
        // the value a grid would use.
        assertEquals(0, plot.axisValue(AxisAttr.LABELUNITS, 1));
        assertEquals(0, plot.axisValue(AxisAttr.LABELUNITS, 2));
    }

    /** A LogPlot value other than 0 or 1 read from a dump is kept, and dumped again, as C keeps it. */
    @Test
    void aLoadedLogPlotKeepsItsValue() {
        Plot plot = new Plot(new Frame(2), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {1, 1, 10, 10});
        String text = ChannelText.dump(plot);
        assertTrue(text.contains("#   LgPlt1 = 0 \t"), text);
        text = text.replace("#   LgPlt1 = 0 \t", "    LgPlt1 = 5 \t");
        Plot loaded = readPlot(text);
        assertTrue(loaded.getLogPlot(1));
        assertTrue(ChannelText.dump(loaded).contains("    LgPlt1 = 5 \t"));
        loaded.setLogPlot(1, true);
        assertTrue(ChannelText.dump(loaded).contains("    LgPlt1 = 5 \t"));
    }

    /**
     * A clipping Frame given in a dump as AST__CURRENT (-1) or AST__BASE (0), which {@code astClip}
     * never stores, is refused, as C's loader refuses any index that is not one of the Plot's Frames.
     */
    @Test
    void aClippingFrameOfCurrentOrBaseIsRefused() {
        String[][] cases = {
            {"sky clipped in the current Frame", "ClpFrm = 2 \t", "ClpFrm = -1 \t", "-1"},
            {"basic2 clipped in the base Frame", "ClpFrm = 1 \t", "ClpFrm = 0 \t", "0"}
        };
        for (String[] c : cases) {
            String dump = null;
            for (JsonNode load : NATIVE.get("LOAD_CASES")) {
                if (load.get("what").asText().equals(c[0])) {
                    dump = load.get("dump").asText();
                }
            }
            assertNotNull(dump, c[0]);
            assertTrue(dump.contains(c[1]), c[0]);
            String text = dump.replace(c[1], c[2]);
            AstException e = assertThrows(AstException.class, () -> ChannelText.read(text), c[0]);
            assertEquals(AstException.AST__LDERR, e.getStatus(), c[0]);
            assertEquals(
                    "astLoadPlot(Plot): Invalid clipping Frame index (" + c[3]
                            + ") read for a Plot containing 2 Frames.",
                    e.getMsgText().split("\n", -1)[0],
                    c[0]);
        }
    }

    // ------------------------------------------------------------------
    // Tests with no Rust counterpart
    // ------------------------------------------------------------------

    /**
     * A Plot read from a Channel draws through a DefaultGrf until another is set, as a constructed
     * Plot does; jniast leaves such a Plot without one.
     */
    @Test
    void aPlotReadFromAChannelDrawsThroughADefaultGrf() {
        Plot made = new Plot(new Frame(2), new Rectangle2D.Double(0, 0, 100, 80), new double[] {0, 0, 1, 1});
        assertInstanceOf(DefaultGrf.class, made.getGrf());
        Plot read = readPlot(ChannelText.dump(made));
        assertInstanceOf(DefaultGrf.class, read.getGrf());
        Grf other = new DefaultGrf(new java.awt.font.FontRenderContext(null, false, false));
        read.setGrf(other);
        assertSame(other, read.getGrf());
        Plot copy = (Plot) read.copy();
        assertSame(other, copy.getGrf(), "a copy draws through the Grf of the original");
    }

    /** The graphics box of a Rectangle2D with gaps, as jniast makes it: y runs down the screen. */
    @Test
    void aRectangleWithGapsGivesAReversedYAxis() {
        Plot plot = new Plot(
                new Frame(2), new Rectangle2D.Double(10, 20, 100, 80), new double[] {0, 0, 1, 1}, 5, 15, 8, 12);
        assertArrayEquals(new double[] {15, 32, 95, 92}, new double[] {plot.xlo, plot.ylo, plot.xhi, plot.yhi}, 1e-12);
        assertFalse(plot.xrev);
        assertTrue(plot.yrev);
        assertTrue(plot.getFrame(1).getDirection(1));
        assertFalse(plot.getFrame(1).getDirection(2));
        assertThrows(
                AstException.class,
                () -> new Plot(
                        new Frame(2), new Rectangle2D.Double(0, 0, 10, 10), new double[] {0, 0, 1, 1}, 5, 5, 0, 0));
        assertThrows(
                AstException.class,
                () -> new Plot(
                        new Frame(2), new Rectangle2D.Double(0, 0, 10, 10), new double[] {0, 0, 1, 1}, -1, 0, 0, 0));
    }

    /** A null Frame gives a default 2-D Frame, as the Javadoc of jniast's constructor says. */
    @Test
    void aNullFrameGivesADefaultFrame() {
        Plot plot = new Plot(null, new Rectangle2D.Double(0, 0, 100, 100), new double[] {0, 0, 1, 1});
        assertEquals(2, plot.getNaxes());
        assertEquals("", plot.getDomain());
    }

    /** Review focus 5: a degenerate or non-finite graphics box or base box is refused as C refuses it. */
    @Test
    void aDegenerateBoxIsRefused() {
        Frame frame = new Frame(2);
        double[] ok = {0, 0, 1, 1};
        float[] okg = {0f, 0f, 1f, 1f};
        String zero = "astInitPlot(Plot): The plotting area has zero size in the graphics world coordinate system.";
        String bad =
                "astInitPlot(Plot): The plotting area has undefined limits in the graphics world coordinate system.";
        assertBox(zero, frame, new float[] {0f, 0f, 0f, 1f}, ok);
        assertBox(zero, frame, new float[] {0f, 0f, 1f, 0f}, ok);
        assertBox(bad, frame, new float[] {Float.NaN, 0f, 1f, 1f}, ok);
        assertBox(bad, frame, new float[] {0f, 0f, Float.POSITIVE_INFINITY, 1f}, ok);
        assertBox(bad, frame, new float[] {0f, 0f, 1f, Float.NEGATIVE_INFINITY}, ok);
        String horizontal = "astInitPlot(Plot): The limits of the horizontal axis of the Plot are undefined or bad.";
        String vertical = "astInitPlot(Plot): The limits of the vertical axis of the Plot are undefined or bad.";
        assertBox(horizontal, frame, okg, new double[] {Double.NaN, 0, 1, 1});
        assertBox(horizontal, frame, okg, new double[] {0, 0, Double.POSITIVE_INFINITY, 1});
        assertBox(horizontal, frame, okg, new double[] {0, 0, AstObject.AST__BAD, 1});
        assertBox(vertical, frame, okg, new double[] {0, Double.NaN, 1, 1});
        assertBox(vertical, frame, okg, new double[] {0, 0, 1, Double.NEGATIVE_INFINITY});
        // Through the Rectangle2D constructors too.
        AstException e = assertThrows(
                AstException.class,
                () -> new Plot(frame, new Rectangle2D.Double(Double.NaN, 0, 10, 10), ok),
                "a NaN rectangle");
        assertEquals(AstException.AST__BADBX, e.getStatus());
        e = assertThrows(
                AstException.class,
                () -> new Plot(frame, new Rectangle2D.Double(0, 0, 10, 10), new double[] {0, 0, 1, Double.NaN}));
        assertEquals(AstException.AST__BADBX, e.getStatus());
    }

    private static void assertBox(String message, Frame frame, float[] graphbox, double[] basebox) {
        AstException e = assertThrows(AstException.class, () -> new Plot(frame, graphbox, basebox));
        assertEquals(AstException.AST__BADBX, e.getStatus());
        assertEquals(message, e.getMsgText());
    }

    /** An exception a Grf throws reaches the caller as an AstException naming the Grf call, with the Grf's exception as its cause. */
    @Test
    void aGrfExceptionBecomesAnAstExceptionWithItAsTheCause() {
        Plot plot = new Plot(new Frame(2), new float[] {0f, 0f, 1f, 1f}, new double[] {0, 0, 1, 1});
        Exception cause = new java.io.IOException("the device has gone");
        AstException e = plot.grfError("astGLine", "astGridLine", cause);
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals("astGridLine(Plot): Graphics error in astGLine. ", e.getMsgText());
        assertSame(cause, e.getCause());
    }

    /** The C-style and jniast constructors make the same Plot from the same boxes. */
    @Test
    void theConstructorsAgree() {
        Plot a = new Plot(new Frame(2), new float[] {10f, 100f, 110f, 20f}, new double[] {0, 0, 1, 1});
        Plot b = new Plot(new Frame(2), new Rectangle2D.Double(10, 20, 100, 80), new double[] {0, 0, 1, 1});
        assertEquals(ChannelText.dump(a), ChannelText.dump(b));
    }

    /** Setting attributes through the names C reads, and reading them back as strings C writes. */
    @Test
    void attributesAreReadAndWrittenAsStrings() {
        Plot plot = new Plot(new Frame(2), new float[] {0f, 0f, 1f, 1f}, new double[] {0, 0, 1, 1});
        plot.set("Tol=0.5, Grid=1, Colour(Grid1)=3, Width(Axes)=2.5, Edge(1)=top, Labelling=int");
        assertEquals("0.5", plot.getC("Tol"));
        assertTrue(plot.getGrid());
        assertEquals(3, plot.getColour("Grid1"));
        assertEquals(2.5, plot.getWidth("Axis2"), 0.0);
        assertEquals("top", plot.getEdge(1));
        assertEquals("interior", plot.getLabelling());
        assertEquals(1, plot.getColour("Grid2") == 1 ? 1 : 0, "an element of the group left alone");
        plot.setColour("Axes", 4);
        assertEquals(4, plot.getColour("Axis1"));
        assertTrue(plot.test("Colour(Axes)"));
        assertFalse(plot.test("Colour(Title)"));
        plot.clear("Colour");
        assertFalse(plot.test("Colour(Axes)"));
        AstException e = assertThrows(AstException.class, () -> plot.set("Colour(Gri)=3"));
        assertEquals(AstException.AST__OPT, e.getStatus());
        assertEquals("astSet(Plot): Option 'gri' is ambiguous in 'Colour'.", e.getMsgText());
        assertThrows(IndexOutOfBoundsException.class, () -> plot.getGap(3));
        assertNull(null);
    }

    /** A FrameSet merged into a Plot goes into it as into a FrameSet (Rust {@code add_frameset_merges_into_the_plots_frameset}). */
    @Test
    void aFrameSetMergesIntoAPlot() {
        Plot plot = new Plot(new Frame(2), new float[] {0, 0, 1, 1}, new double[] {0, 0, 10, 10});
        FrameSet other = new FrameSet(new Frame(2));
        other.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 2.0), new Frame(2));
        plot.addFrame(FrameSet.AST__CURRENT, new UnitMap(2), other);
        assertEquals(4, plot.getNframe());
        assertEquals(4, plot.getCurrent());
        // The UnitMap joins the anchor to the merged current Frame.
        double[][] out = plot.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT)
                .tran2(1, new double[] {0.5}, new double[] {0.25}, true);
        assertArrayEquals(new double[] {5.0, 2.5}, new double[] {out[0][0], out[1][0]});
    }
}
