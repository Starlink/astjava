package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.FreshThread;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * What a new Plot3D holds, and what each change of its Frames makes of it, against C ({@code
 * oracle/plot3d_construct.json}, from {@code tools/oracle_fixtures/plot3d_construct_probe.c}): the
 * state of the Plot3D and of its three Plots, and points transformed through it. A translation of
 * {@code plot3d_construction_matches_the_c_library}, {@code
 * plot3d_frameset_changes_match_the_c_library} and the tests of refusals of Rust {@code
 * tests/test_plot3d.rs}.
 */
class Plot3DConstructOracleTest {

    private static final JsonNode DATA = ProbeData.load("plot3d_construct");

    private static final String[] EDGE_NAMES = {"left", "top", "right", "bottom"};

    /** An attribute of a Plot as the captures give it: null when it is not set. */
    private static String axisFlags(Plot p, AxisAttr a) {
        List<Object> out = new ArrayList<>();
        for (int axis = 1; axis <= 2; axis++) {
            out.add(p.testAxisValue(a, axis) ? p.axisValue(a, axis) != 0 : null);
        }
        return out.toString();
    }

    private static Object flag(Plot p, Scalar s) {
        return p.testScalar(s) ? p.scalar(s) != 0 : null;
    }

    private static String edges(Plot p) {
        List<String> out = new ArrayList<>();
        for (int axis = 1; axis <= 2; axis++) {
            out.add(p.testAxisValue(AxisAttr.EDGE, axis) ? EDGE_NAMES[(int) p.axisValue(AxisAttr.EDGE, axis)] : null);
        }
        return out.toString();
    }

    /** The elements of a JSON array as {@code List.toString} shows them. */
    private static String shown(JsonNode arr) {
        List<Object> out = new ArrayList<>();
        for (JsonNode n : arr) {
            out.add(n.isNull() ? null : n.isTextual() ? n.asText() : n.asBoolean());
        }
        return out.toString();
    }

    private static Object shownFlag(JsonNode n) {
        return n.isNull() ? null : n.asBoolean();
    }

    private static void differ(List<String> failures, String what, Object got, Object want) {
        if (!String.valueOf(got).equals(String.valueOf(want))) {
            failures.add(what + ": got " + got + ", C gives " + want);
        }
    }

    private static void differ(List<String> failures, String what, double[] got, double[] want) {
        if (!CValues.cValuesEq(got, want)) {
            failures.add(what + ": got " + Arrays.toString(got) + ", C gives " + Arrays.toString(want));
        }
    }

    private static void innerDifferences(List<String> f, String at, Plot p, JsonNode want) {
        differ(
                f,
                at + "bounds",
                Arrays.toString(new double[] {p.xlo, p.ylo, p.xhi, p.yhi}),
                Arrays.toString(Plot3DCases.doubles(want.get("bounds"))));
        differ(f, at + "reversed", Arrays.asList(p.xrev, p.yrev), shown(want.get("reversed")));
        differ(f, at + "plot box", Arrays.toString(p.bbox), Arrays.toString(Plot3DCases.doubles(want.get("plot_box"))));
        Frame cur = p.getFrame(FrameSet.AST__CURRENT);
        differ(
                f,
                at + "Frames",
                Arrays.asList(
                        p.getNframe(), p.getBase(), p.getCurrent(), cur.getDomain(), cur.astClass(), cur.getNaxes()),
                Arrays.asList(
                        want.get("nframe").asInt(),
                        want.get("base").asInt(),
                        want.get("current").asInt(),
                        want.get("current_domain").asText(),
                        want.get("current_class").asText(),
                        want.get("current_naxes").asInt()));
        differ(f, at + "edges", edges(p), shown(want.get("edge")));
        differ(f, at + "NumLab", axisFlags(p, AxisAttr.NUMLAB), shown(want.get("num_lab")));
        differ(f, at + "TextLab", axisFlags(p, AxisAttr.TEXTLAB), shown(want.get("text_lab")));
        differ(f, at + "LabelUnits", axisFlags(p, AxisAttr.LABELUNITS), shown(want.get("label_units")));
        differ(f, at + "DrawAxes", axisFlags(p, AxisAttr.DRAWAXES), shown(want.get("draw_axes")));
        differ(f, at + "DrawTitle", flag(p, Scalar.DRAWTITLE), shownFlag(want.get("draw_title")));
        differ(f, at + "Border", flag(p, Scalar.BORDER), shownFlag(want.get("border")));
        differ(f, at + "Grf", flag(p, Scalar.GRF), shownFlag(want.get("grf")));
        differ(f, at + "units", Arrays.asList(cur.getUnit(1), cur.getUnit(2)), shown(want.get("units")));
        differ(f, at + "labels", Arrays.asList(cur.getLabel(1), cur.getLabel(2)), shown(want.get("labels")));
        differ(f, at + "title", cur.getTitle(), want.get("title").asText());
        differ(f, at + "Digits", cur.getDigits(), want.get("digits").asInt());
        differ(f, at + "Epoch", cur.getEpochMjd(), ProbeData.toDouble(want.get("epoch")));
        double[][] centre = p.transform(new double[][] {{0.5 * (p.xlo + p.xhi)}, {0.5 * (p.ylo + p.yhi)}}, 1, true);
        differ(f, at + "centre", new double[] {centre[0][0], centre[1][0]}, Plot3DCases.doubles(want.get("centre")));
    }

    /** Point {@code at} transformed through the Plot3D. */
    private static double[] through(Plot3D p, double[] at, boolean forward) {
        double[][] in = new double[at.length][];
        for (int i = 0; i < at.length; i++) {
            in[i] = new double[] {at[i]};
        }
        double[][] out = p.transform(in, 1, forward);
        double[] result = new double[out.length];
        for (int i = 0; i < out.length; i++) {
            result[i] = out[i][0];
        }
        return result;
    }

    private static String ints(int[][] rows) {
        return Arrays.deepToString(rows);
    }

    private static String ints(JsonNode rows) {
        List<String> out = new ArrayList<>();
        for (JsonNode row : rows) {
            List<Integer> r = new ArrayList<>();
            for (JsonNode n : row) {
                r.add(n.asInt());
            }
            out.add(r.toString());
        }
        return out.toString();
    }

    /** How the Plot3D differs from the state C gives. */
    private static void stateDifferences(List<String> f, String at, Plot3D p, JsonNode c) {
        List<String> domains = new ArrayList<>();
        for (int i = 1; i <= p.getNframe(); i++) {
            domains.add(p.getFrame(i).getDomain());
        }
        differ(
                f,
                at + "Frames",
                Arrays.asList(p.getNframe(), p.getBase(), p.getCurrent(), p.pixFrame()),
                Arrays.asList(
                        c.get("nframe").asInt(),
                        c.get("base").asInt(),
                        c.get("current").asInt(),
                        c.get("pix_frame").asInt()));
        differ(f, at + "Domains", domains, shown(c.get("domains")));
        differ(
                f,
                at + "graphics box",
                Arrays.toString(p.graphicsBox()),
                Arrays.toString(Plot3DCases.doubles(c.get("gbox"))));
        differ(
                f,
                at + "bounds",
                Arrays.toString(new double[] {p.xlo, p.ylo, p.xhi, p.yhi}),
                Arrays.toString(Plot3DCases.doubles(c.get("part_bounds"))));
        differ(f, at + "Grf", flag(p, Scalar.GRF), shownFlag(c.get("part_grf")));
        differ(f, at + "base plane", p.baseplot(), c.get("base_plot").asInt());
        differ(f, at + "axis planes", ints(p.axisPlots()), ints(c.get("axis_plot")));
        differ(f, at + "axis indices", ints(p.axisIndices()), ints(c.get("axis_index")));
        differ(
                f,
                at + "RootCorner set",
                p.testRootCorner(),
                c.get("root_corner_set").asBoolean());
        for (int k = 0; k < 3; k++) {
            innerDifferences(
                    f,
                    at + "Plot " + Plot3DCases.PLANES[k] + ": ",
                    p.plane(Plot3DCases.PLANES[k]),
                    c.get("planes").get(k));
        }
        for (int i = 0; i < c.get("graphics").size(); i++) {
            double[] fwd = Plot3DCases.doubles(c.get("forward").get(i));
            differ(
                    f,
                    at + "point " + i + " forward",
                    through(p, Plot3DCases.doubles(c.get("graphics").get(i)), true),
                    fwd);
            double[] want = Plot3DCases.doubles(c.get("inverse").get(i));
            double[] got = through(p, fwd, false);
            if (!inverseEq(p, fwd, got, want)) {
                f.add(at + "point " + i + " inverse: got " + Arrays.toString(got) + ", C gives "
                        + Arrays.toString(want));
            }
        }
    }

    /**
     * Whether graphics coordinates agree with C's, allowing for the elementary functions of two
     * platforms to round differently on the way. A sky position goes through direction cosines, of
     * order one, so a rounding is worth one in the last place of the larger of 1 and the world
     * coordinate the calculation starts from. The inverse transformation magnifies it, by the small
     * angle between pixels on the sky, so the limit on each coordinate is how far it moves when each
     * world coordinate moves by that much, up or down.
     */
    private static boolean inverseEq(Plot3D p, double[] world, double[] got, double[] want) {
        double[] limit = new double[want.length];
        for (int axis = 0; axis < world.length; axis++) {
            double step = Math.ulp(Math.max(1.0, Math.abs(world[axis])));
            double[] up = world.clone();
            up[axis] += step;
            double[] down = world.clone();
            down[axis] -= step;
            double[] above = through(p, up, false);
            double[] below = through(p, down, false);
            for (int i = 0; i < limit.length; i++) {
                limit[i] += Math.max(Math.abs(above[i] - got[i]), Math.abs(below[i] - got[i]));
            }
        }
        for (int i = 0; i < want.length; i++) {
            boolean near = Math.abs(got[i] - want[i]) <= limit[i];
            if (!near && !CValues.cValueEq(got[i], want[i])) {
                return false;
            }
        }
        return true;
    }

    private static Plot3D start(String id) {
        for (JsonNode c : DATA.get("CONSTRUCT_CASES")) {
            if (id.equals(c.get("id").asText())) {
                return Plot3DCases.build(c);
            }
        }
        throw new IllegalArgumentException("no construction case " + id);
    }

    @Test
    void constructionMatchesC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : DATA.get("CONSTRUCT_CASES")) {
                stateDifferences(failures, "case " + n + " (" + c.get("id").asText() + ") ", Plot3DCases.build(c), c);
                n++;
            }
            assertEquals(10, n);
            assertEquals(Collections.emptyList(), failures);
        });
    }

    /**
     * Changing the current Frame, by selecting it, clearing it, adding a Frame, removing one or
     * finding one, or setting an attribute of it, leaves the Plots as C leaves them.
     */
    @Test
    void frameChangesMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : DATA.get("CHANGE_CASES")) {
                String op = c.get("op").asText();
                String at = c.get("id").asText() + " " + op + ": ";
                Plot3D p = start(c.get("id").asText());
                try {
                    Plot3DCases.change(p, op);
                    stateDifferences(failures, at, p, c.get("state"));
                } catch (AstException e) {
                    failures.add(at + e);
                }
                n++;
            }
            assertEquals(33, n);
            assertEquals(Collections.emptyList(), failures);
        });
    }

    /** The messages of an error as C reports them: one after another, each on its own line. */
    private static String messages(JsonNode c) {
        List<String> out = new ArrayList<>();
        for (JsonNode m : c.get("messages")) {
            out.add(m.asText());
        }
        return String.join("\n", out);
    }

    @Test
    void refusedConstructionsMatchC() {
        int n = 0;
        for (JsonNode c : DATA.get("REFUSAL_CASES")) {
            AstException e = assertThrows(AstException.class, () -> Plot3DCases.build(c), c.toString());
            assertEquals(Plot3DCases.status(c.get("code").asText()), e.getStatus(), c.toString());
            assertEquals(messages(c), e.getMsgText());
            n++;
        }
        assertEquals(5, n);
    }

    @Test
    void refusedChangesMatchC() {
        int n = 0;
        for (JsonNode c : DATA.get("CHANGE_REFUSALS")) {
            Plot3D p = start(c.get("id").asText());
            AstException e = assertThrows(
                    AstException.class, () -> Plot3DCases.change(p, c.get("op").asText()), c.toString());
            assertEquals(Plot3DCases.status(c.get("code").asText()), e.getStatus(), c.toString());
            assertTrue(e.getMsgText().startsWith(messages(c)), e.getMsgText());
            n++;
        }
        assertEquals(4, n);
    }
}
