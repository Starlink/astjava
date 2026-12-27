package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.grf.LogGrf3D;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.FreshThread;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * What a Plot3D draws, against the logs C's {@code ast_tester/testplot3dlog.c} writes ({@code
 * plot3d/expected}), and against C's {@code plot3d_draw_probe.c} and {@code plot3d_box_probe.c}. A
 * translation of the drawing tests of Rust {@code tests/test_plot3d.rs}.
 */
class Plot3DDrawTest {

    private static final JsonNode CASES = ProbeData.load("plot3d_draw").get("CASES");

    private static final float[] UP = {0f, 0f, 1f};

    // ------------------------------------------------------------------
    // The rows of cases.txt
    // ------------------------------------------------------------------

    private static double[] triple(String text) {
        double[] v = Arrays.stream(text.split(",", -1))
                .mapToDouble(Double::parseDouble)
                .toArray();
        assertEquals(3, v.length, text);
        return v;
    }

    /** Calls a method C refuses, and gives the line C's program logs for it. */
    private static String refused(Executable call) {
        AstException e = assertThrows(AstException.class, call);
        return "ERR " + e.getStatus() + " " + e.getMsgText() + "\n";
    }

    private static String allRefused(Plot3D p) {
        double[] start = {0, 0, 0};
        double[] end = {1, 1, 1};
        return refused(p::boundingBox)
                + refused(() -> p.clip(FrameSet.AST__CURRENT, new double[2], new double[] {1, 1}))
                + refused(() -> p.curve(start, end))
                + refused(() -> p.genCurve(new UnitMap(3)))
                + refused(() -> p.gridLine(1, start, 1.0))
                + refused(() -> p.polyCurve(2, 3, new double[][] {{0, 1}, {0, 1}, {0, 1}}));
    }

    /** Does one action of a row, as {@code do_action} of {@code testplot3dlog.c} does. */
    static void act(Plot3D p, StringBuilder log, String action) {
        log.append("ACTION ").append(action).append('\n');
        String[] f = action.split(":", 2);
        switch (f[0]) {
            case "grid":
                p.grid();
                break;
            case "border":
                p.border();
                break;
            case "refused":
                log.append(allRefused(p));
                break;
            case "clearcurrent":
                p.clear("Current");
                break;
            case "outline":
                p.regionOutline((Region) Plot3DCases.readDump(f[1]));
                break;
            case "text":
                String[] t = f[1].split(":", -1);
                double[] v = triple(t[2]);
                float[] up = {(float) v[0], (float) v[1], (float) v[2]};
                p.text(t[0].replace('~', ' '), triple(t[1]), up, t[3]);
                break;
            case "mark":
                String[] m = f[1].split(":", -1);
                String[] at = m[1].split("/", -1);
                double[][] in = new double[3][at.length];
                for (int i = 0; i < at.length; i++) {
                    double[] pos = triple(at[i]);
                    for (int k = 0; k < 3; k++) {
                        in[k][i] = pos[k];
                    }
                }
                p.mark(at.length, 3, in, Integer.parseInt(m[0]));
                break;
            case "set":
                p.set(f[1]);
                break;
            case "clear":
                p.clear(f[1]);
                break;
            case "setcurrent":
                p.setCurrent(Integer.parseInt(f[1]));
                break;
            case "removeframe":
                p.removeFrame(Integer.parseInt(f[1]));
                break;
            default:
                throw new IllegalArgumentException(action);
        }
    }

    private static String firstDifference(String got, String want) {
        String[] g = got.split("\n", -1);
        String[] w = want.split("\n", -1);
        for (int i = 0; i < Math.min(g.length, w.length); i++) {
            if (!g[i].equals(w[i])) {
                return "line " + (i + 1) + ":\n  got " + g[i] + "\n  C   " + w[i];
            }
        }
        return g.length + " lines, C gives " + w.length;
    }

    @Test
    void logsMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            List<Plot3DCases.Row> rows = Plot3DCases.rows();
            assertEquals(28, rows.size());
            for (Plot3DCases.Row row : rows) {
                StringBuilder log = new StringBuilder();
                LogGrf3D grf = new LogGrf3D(log);
                grf.setScale(row.mm);
                String error = "";
                try {
                    Plot3D p = row.build(grf);
                    for (String action : row.actions) {
                        act(p, log, action);
                    }
                } catch (AstException e) {
                    error = " (" + e.getMsgText() + ")";
                }
                String want = Fixtures.read("plot3d/expected/" + row.name + ".log");
                if (!error.isEmpty() || !log.toString().equals(want)) {
                    failures.add(row.name + error + ": " + firstDifference(log.toString(), want));
                }
            }
            assertEquals(Collections.emptyList(), failures);
        });
    }

    /** A box whose corners are given the other way round on an axis draws what C draws. */
    @Test
    void reversedBoxesDrawAsInC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            Map<String, String> logs = ProbeOutput.load("plot3d_box_probe");
            for (Map.Entry<String, String> c : logs.entrySet()) {
                String[] f = c.getKey().split(" ", -1);
                float[] box = new float[6];
                for (int k = 0; k < 6; k++) {
                    box[k] = Float.parseFloat(f[k]);
                }
                StringBuilder log = new StringBuilder();
                Plot3D p = new Plot3D(Plot3DCases.frame("test1"), box, Plot3DCases.TEST1_BOX, new LogGrf3D(log));
                p.set("RootCorner=" + f[6]);
                p.grid();
                p.border();
                if (!log.toString().equals(c.getValue())) {
                    failures.add(c.getKey() + ": " + firstDifference(log.toString(), c.getValue()));
                }
            }
            assertEquals(Collections.emptyList(), failures);
            assertEquals(8, logs.size());
        });
    }

    // ------------------------------------------------------------------
    // Errors
    // ------------------------------------------------------------------

    /** A Grf3D whose log is not looked at. */
    private static Grf3D unread() {
        return new LogGrf3D(new StringBuilder());
    }

    private static Plot3D probePlot(Grf3D grf) {
        return new Plot3D(Plot3DCases.frame("test1"), Plot3DCases.UNIT_BOX, Plot3DCases.TEST1_BOX, grf);
    }

    private static String outcome(Runnable call) {
        try {
            call.run();
            return "none";
        } catch (AstException e) {
            return e.getStatus() + " " + e.getMsgText();
        }
    }

    private static String wantedOutcome(JsonNode error) {
        if (error.isNull()) {
            return "none";
        }
        List<String> messages = new ArrayList<>();
        for (JsonNode m : error.get(1)) {
            messages.add(m.asText());
        }
        return Plot3DCases.status(error.get(0).get("variant").asText()) + " " + String.join("\n", messages);
    }

    private static void setUp(Plot3D p, String name) {
        switch (name) {
            case "text_zero_norm":
            case "mark_zero_norm":
                p.set("Norm(1)=0,Norm(2)=0,Norm(3)=0");
                break;
            case "border_2d_current":
                p.addFrame(
                        FrameSet.AST__CURRENT,
                        new PermMap(3, new int[] {1, 2, -1}, 2, new int[] {1, 2}, new double[] {1000.0}),
                        Plot3DCases.basic(2, "FLAT"));
                break;
            case "grid_after_clear_edge":
                p.plane(Plot3D.XY).clearAxisValue(AxisAttr.EDGE, 1);
                break;
            default:
                break;
        }
    }

    private static void draw(Plot3D p, String name, JsonNode positions) {
        double[][] in = new double[3][positions.size()];
        for (int i = 0; i < positions.size(); i++) {
            for (int k = 0; k < 3; k++) {
                in[k][i] = ProbeData.toDouble(positions.get(i).get(k));
            }
        }
        switch (name) {
            case "text_bad_position":
            case "text_zero_norm":
                p.text("Probe", new double[] {in[0][0], in[1][0], in[2][0]}, UP, "BL");
                break;
            case "mark_zero_norm":
            case "mark_all_bad":
                p.mark(positions.size(), 3, in, 2);
                break;
            case "border_2d_current":
            case "border_edges":
                p.border();
                break;
            case "grid_after_clear_edge":
                p.grid();
                break;
            case "outline_no_conversion":
                p.regionOutline(
                        new Box(Plot3DCases.basic(3, "NOWHERE"), 1, new double[3], new double[] {1.0, 1.0, 1.0}, null));
                break;
            default:
                throw new IllegalArgumentException(name);
        }
    }

    /**
     * What C reports and draws in cases the logs above do not have. C goes on to draw three edges of the
     * box after it refuses the 2-dimensional current Frame of {@code border_2d_current}; nothing is
     * drawn here after an error.
     */
    @Test
    void errorsMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            for (JsonNode c : CASES) {
                String name = c.get("name").asText();
                StringBuilder log = new StringBuilder();
                Plot3D p = probePlot(new LogGrf3D(log));
                String setup = outcome(() -> setUp(p, name));
                String drawn = outcome(() -> draw(p, name, c.get("positions")));
                StringBuilder want = new StringBuilder();
                for (JsonNode line : c.get("log")) {
                    want.append(line.asText()).append('\n');
                }
                if ("border_2d_current".equals(name)) {
                    assertEquals(3, c.get("log").size());
                    want.setLength(0);
                }
                String got = setup + " | " + drawn;
                String wanted = wantedOutcome(c.get("setup")) + " | " + wantedOutcome(c.get("error"));
                if (!got.equals(wanted)) {
                    failures.add(name + ":\n  got " + got + "\n  C   " + wanted);
                }
                if (!log.toString().equals(want.toString())) {
                    failures.add(name + ": " + firstDifference(log.toString(), want.toString()));
                }
            }
            assertEquals(Collections.emptyList(), failures);
            assertEquals(8, CASES.size());
        });
    }

    /** A Grf3D that passes each call to another, but fails in the {@code n}th call of {@code method}. */
    private static Grf3D failing(Grf3D to, String method, int n) {
        int[] calls = {0};
        return (Grf3D) Proxy.newProxyInstance(
                Thread.currentThread().getContextClassLoader(), new Class<?>[] {Grf3D.class}, (proxy, m, args) -> {
                    if (m.getName().equals(method) && ++calls[0] == n) {
                        throw new java.io.IOException("no paper");
                    }
                    return m.invoke(to, args);
                });
    }

    /** The number of calls of {@code line} that the first of the three Plots makes for a grid. */
    private static int linesOnFirstFace(String log) {
        int n = 0;
        for (String line : log.split("\n", -1)) {
            if (line.startsWith("G3DLine ")) {
                n++;
            }
        }
        return n;
    }

    /**
     * A grid that fails on the second Plot it draws leaves each Plot without tick values and with its
     * ForceExterior as they were, and the same Plot3D then draws the whole grid.
     */
    @Test
    void aFailedGridLeavesThePlotsAsTheyWere() {
        StringBuilder whole = new StringBuilder();
        Plot3D p = probePlot(new LogGrf3D(whole));
        p.grid();
        StringBuilder first = new StringBuilder();
        Plot3D alone = (Plot3D) p.copy();
        alone.setGrf3D(new LogGrf3D(first));
        Plot plot = alone.plane(alone.baseplot());
        plot.setScalar(Scalar.FORCEEXTERIOR, 1);
        plot.grid();
        int n = linesOnFirstFace(first.toString());
        assertTrue(n > 0 && n < linesOnFirstFace(whole.toString()));

        String before = ChannelText.dump(p);
        p.setGrf3D(failing(unread(), "line", n + 1));
        AstException e = assertThrows(AstException.class, p::grid);
        assertEquals(AstException.AST__GRFER, e.getStatus());
        for (int plane : Plot3DCases.PLANES) {
            assertFalse(p.plane(plane).testScalar(Scalar.FORCEEXTERIOR), "plane " + plane);
            assertArrayEquals(new double[3][0], p.plane(plane).majorTicks, "plane " + plane);
        }
        assertEquals(before, ChannelText.dump(p));

        StringBuilder again = new StringBuilder();
        p.setGrf3D(new LogGrf3D(again));
        p.grid();
        assertEquals(whole.toString(), again.toString());
    }

    /**
     * A Region that three Plots cannot show is refused with C's error, and leaves the Plot3D as it was.
     * C keeps the Region as the current Frame, and then refuses every setting and crashes in a grid.
     */
    @Test
    void aFailedOutlineLeavesThePlot3DAsItWas() {
        StringBuilder want = new StringBuilder();
        cube(want).grid();
        StringBuilder log = new StringBuilder();
        Plot3D p = cube(log);
        // An outline puts the base Frame back by setting it, as in C, and a set Base shows in a dump.
        p.setBase(p.getBase());
        String before = ChannelText.dump(p);
        Circle circle = new Circle(new SkyFrame(), 1, new double[] {0.0, 0.0}, new double[] {0.1}, null);
        AstException e = assertThrows(AstException.class, () -> p.regionOutline(circle));
        assertEquals(AstException.AST__3DFSET, e.getStatus());
        assertEquals(before, ChannelText.dump(p));
        assertEquals("", log.toString());
        p.set("Colour=2");
        p.clear("Colour");
        // A new setting can draw a hidden grid, whose attributes are logged.
        log.setLength(0);
        p.grid();
        assertEquals(want.toString(), log.toString());
    }

    private static Plot3D cube(StringBuilder log) {
        return Plot3DCases.rows().stream()
                .filter(r -> "cube".equals(r.name))
                .findFirst()
                .orElseThrow(IllegalArgumentException::new)
                .build(new LogGrf3D(log));
    }

    /** An error of the Grf3D gives C's message, and the graphics attributes are put back. */
    @Test
    void errorsOfTheGrf3DAreReported() throws Exception {
        double[] centre = {0.0, 0.0, 0.0};
        double[] at = new double[3];
        Plot3D made = probePlot(unread());
        double[][] out = made.transform(new double[][] {{0}, {0}, {0}}, 1, true);
        for (int i = 0; i < 3; i++) {
            at[i] = out[i][0];
            centre[i] = out[i][0];
        }
        Grf3D log = unread();
        Plot3D p = probePlot(log);
        p.set("Colour(Strings)=5,Colour(Markers)=5,Colour(Border)=5");
        double old = log.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__TEXT);

        p.setGrf3D(failing(log, "text", 1));
        AstException e = assertThrows(AstException.class, () -> p.text("a", at, UP, "BL"));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals(
                "astText(Plot3D): Graphics error in astG3DText. ",
                HardeningOracleTest.messages(e).get(0));
        assertEquals(old, log.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__TEXT));

        p.setGrf3D(failing(log, "mark", 1));
        e = assertThrows(
                AstException.class, () -> p.mark(1, 3, new double[][] {{centre[0]}, {centre[1]}, {centre[2]}}, 1));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals(
                "astMark(Plot3D): Graphics error in astG3DMark. ",
                HardeningOracleTest.messages(e).get(0));
        assertEquals(old, log.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__MARK));
    }

    @Test
    void positionsOfTheWrongSizeAreRefused() {
        Plot3D p = probePlot(unread());
        assertThrows(IllegalArgumentException.class, () -> p.text("a", new double[2], UP, "BL"));
        assertThrows(IllegalArgumentException.class, () -> p.text("a", new double[3], new float[2], "BL"));
        assertThrows(IllegalArgumentException.class, () -> p.mark(1, 3, new double[2][1], 1));
        assertThrows(IllegalArgumentException.class, () -> p.mark(2, 3, new double[3][1], 1));
        assertThrows(NullPointerException.class, () -> p.text(null, new double[3], UP, "BL"));
        AstException e = assertThrows(AstException.class, () -> p.mark(1, 2, new double[2][1], 1));
        assertEquals(AstException.AST__NCPIN, e.getStatus());
    }

    // ------------------------------------------------------------------
    // Every method of a Plot
    // ------------------------------------------------------------------

    /** The public methods of Plot, other than those of an attribute, that a Plot3D inherits as they are. */
    private static final Set<String> INHERITED = new TreeSet<>(Arrays.asList(
            // Draws with addFrame, border and removeFrame, which are the Plot3D's own.
            "regionOutline",
            // Go to the Grf of the Plot part, which refuses them: a Grf3D has no buffering.
            "bBuf",
            "eBuf"));

    /**
     * Each public method of a Plot is the Plot3D's own, is known to work through methods that are, or
     * gets or sets an attribute, which the typed accessors the Plot3D overrides do.
     */
    @Test
    void everyMethodOfAPlotIsDealtWith() {
        Set<String> own = new TreeSet<>();
        for (Method m : Plot3D.class.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers())) {
                own.add(m.getName() + Arrays.toString(m.getParameterTypes()));
            }
        }
        Set<String> unknown = new TreeSet<>();
        for (Method m : Plot.class.getDeclaredMethods()) {
            boolean attribute = m.getName().matches("[gs]et[A-Z].*");
            if (Modifier.isPublic(m.getModifiers())
                    && !m.isSynthetic()
                    && !attribute
                    && !own.contains(m.getName() + Arrays.toString(m.getParameterTypes()))) {
                unknown.add(m.getName());
            }
        }
        assertEquals(INHERITED, unknown);
        Plot3D p = probePlot(unread());
        assertEquals(
                AstException.AST__GRFER,
                assertThrows(AstException.class, p::bBuf).getStatus());
        assertEquals(
                AstException.AST__GRFER,
                assertThrows(AstException.class, p::eBuf).getStatus());
    }
}
