package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotAttrs.StyleAttr;
import uk.ac.starlink.ast.testsupport.FreshThread;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The attributes of a Plot3D against C ({@code oracle/plot3d_attrs.json}, from {@code
 * tools/oracle_fixtures/plot3d_attrs_probe.c}): after each attribute is set and cleared, what the
 * Plot3D reports and what each of its three Plots holds. A translation of the attribute tests of
 * Rust {@code tests/test_plot3d.rs}.
 *
 * <p>C's {@code astSet} and {@code astClear} bring the inner Plots up to date once they have made
 * their changes, and the probe uses them; the accessors here do not, so each case does it after
 * a change that succeeds.
 */
class Plot3DAttrsOracleTest {

    private static final JsonNode DATA = ProbeData.load("plot3d_attrs");

    private static final Map<String, Integer> NAMES = new HashMap<>();

    static {
        NAMES.put("exterior", 0);
        NAMES.put("interior", 1);
        NAMES.put("box", 0);
        NAMES.put("plot", 1);
    }

    private static AxisAttr axisAttr(String name) {
        for (AxisAttr a : AxisAttr.values()) {
            if (a.cName.equals(name)) {
                return a;
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static Scalar scalar(String name) {
        for (Scalar a : Scalar.values()) {
            if (a.cName.equals(name)) {
                return a;
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static StyleAttr style(String name) {
        for (StyleAttr a : StyleAttr.values()) {
            if (a.cName.equals(name)) {
                return a;
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static PlotElement element(String label) {
        for (PlotElement e : PlotElement.values()) {
            if (e.label().equals(label)) {
                return e;
            }
        }
        throw new IllegalArgumentException(label);
    }

    /** The Plot3Ds the cases start from, copied for each case. */
    private static Map<String, Plot3D> starts() {
        Map<String, Plot3D> out = new HashMap<>();
        for (String id : new String[] {"test1", "null"}) {
            out.put(id, Plot3DCases.attrsStart(id));
        }
        return out;
    }

    /** Makes a change and brings the inner Plots up to date: the status and message of the error, or null. */
    private static String errorOf(Plot3D p, Runnable change) {
        try {
            change.run();
            p.updatePlots();
            return null;
        } catch (AstException e) {
            return e.getStatus() + " " + e.getMsgText();
        }
    }

    private static String errorOf(JsonNode code, JsonNode message) {
        return Plot3DCases.status(code.asText()) + " " + message.asText();
    }

    /** A JSON value with its numbers and flags as {@link #differ} shows what Java gives. */
    private static Object shown(JsonNode n) {
        if (n.isNull()) {
            return null;
        }
        if (n.isArray()) {
            List<Object> out = new ArrayList<>();
            for (JsonNode e : n) {
                out.add(shown(e));
            }
            return out;
        }
        if (n.isBoolean()) {
            return n.asBoolean();
        }
        try {
            return ProbeData.toDouble(n);
        } catch (IllegalArgumentException e) {
            return n.asText();
        }
    }

    private static void differ(List<String> failures, String what, Object got, JsonNode want) {
        Object w = shown(want);
        if (got == null ? w != null : !got.equals(w)) {
            failures.add(what + ": got " + got + ", C gives " + w);
        }
    }

    /** The attribute on the first two axes of each inner Plot, null where it is not set. */
    private static List<Object> onPlanes(Plot3D p, AxisAttr a) {
        List<Object> out = new ArrayList<>();
        for (int plane : Plot3DCases.PLANES) {
            Plot plot = p.plane(plane);
            List<Object> row = new ArrayList<>();
            for (int axis = 1; axis <= 2; axis++) {
                row.add(plot.testAxisValue(a, axis) ? plot.axisValue(a, axis) : null);
            }
            out.add(row);
        }
        return out;
    }

    private static List<Object> values(Plot3D p, AxisAttr a) {
        return Arrays.asList(p.axisValue(a, 1), p.axisValue(a, 2), p.axisValue(a, 3));
    }

    private static List<Object> tests(Plot3D p, AxisAttr a) {
        return Arrays.asList(p.testAxisValue(a, 1), p.testAxisValue(a, 2), p.testAxisValue(a, 3));
    }

    /** The error of a change against the one C gives. */
    private static void differError(List<String> failures, String at, String got, JsonNode want) {
        String w = want.isNull() ? null : errorOf(want.get(0), want.get(1));
        if (got == null ? w != null : !got.equals(w)) {
            failures.add(at + "error: got " + got + ", C gives " + w);
        }
    }

    @Test
    void axisAttributesMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            Map<String, Plot3D> starts = starts();
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : DATA.get("AXIS_CASES")) {
                Plot3D p = (Plot3D) starts.get(c.get("p3d").asText()).copy();
                AxisAttr a = axisAttr(c.get("attr").asText());
                for (JsonNode st : c.get("states")) {
                    String[] op = st.get("op").asText().split(":", -1);
                    int axis = Integer.parseInt(op[1]);
                    double v = ProbeData.toDouble(c.get("value").get(axis - 1));
                    String err = errorOf(p, () -> {
                        if ("set".equals(op[0])) {
                            p.setAxisValue(a, axis, v);
                        } else {
                            p.clearAxisValue(a, axis);
                        }
                    });
                    String at = c.get("p3d").asText() + " " + a.cName + " "
                            + st.get("op").asText() + " ";
                    differError(failures, at, err, st.get("error"));
                    differ(failures, at + "get", values(p, a), st.get("get"));
                    differ(failures, at + "test", tests(p, a), st.get("test"));
                    differ(failures, at + "planes", onPlanes(p, a), st.get("planes"));
                    differ(failures, at + "edges", onPlanes(p, AxisAttr.EDGE), st.get("edges"));
                    n++;
                }
            }
            assertEquals(19 * 2 * 6, n);
            assertEquals(Collections.emptyList(), failures);
        });
    }

    @Test
    void wholePlotAttributesMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            Map<String, Plot3D> starts = starts();
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : DATA.get("SCALAR_CASES")) {
                Plot3D p = (Plot3D) starts.get(c.get("p3d").asText()).copy();
                Scalar a = scalar(c.get("attr").asText());
                String text = c.get("setting").asText();
                String value = text.substring(text.indexOf('=') + 1);
                double v = NAMES.containsKey(value) ? NAMES.get(value) : Double.parseDouble(value);
                for (JsonNode st : c.get("states")) {
                    boolean set = "set".equals(st.get("op").asText());
                    String err = errorOf(p, () -> {
                        if (set) {
                            p.setScalar(a, v);
                        } else {
                            p.clearScalar(a);
                        }
                    });
                    List<Object> planes = new ArrayList<>();
                    for (int plane : Plot3DCases.PLANES) {
                        Plot plot = p.plane(plane);
                        planes.add(plot.testScalar(a) ? plot.scalar(a) : null);
                    }
                    String at = c.get("p3d").asText() + " " + a.cName + " "
                            + st.get("op").asText() + " ";
                    differError(failures, at, err, st.get("error"));
                    differ(failures, at + "get", p.scalar(a), st.get("get"));
                    differ(failures, at + "test", p.testScalar(a), st.get("test"));
                    differ(failures, at + "planes", planes, st.get("planes"));
                    differ(failures, at + "edges", onPlanes(p, AxisAttr.EDGE), st.get("edges"));
                    n++;
                }
            }
            assertEquals(14 * 2 * 2, n);
            assertEquals(Collections.emptyList(), failures);
        });
    }

    private static List<Object> styles(Plot p, StyleAttr a, boolean onlySet) {
        List<Object> out = new ArrayList<>();
        for (int id = 0; id < PlotElement.NPID; id++) {
            PlotElement e = PlotElement.at(id);
            out.add(!onlySet || p.testStyle(a, e) ? p.styleValue(a, e) : null);
        }
        return out;
    }

    @Test
    void elementStylesMatchC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            Map<String, Plot3D> starts = starts();
            List<String> failures = new ArrayList<>();
            int n = 0;
            for (JsonNode c : DATA.get("STYLE_CASES")) {
                Plot3D p = (Plot3D) starts.get(c.get("p3d").asText()).copy();
                StyleAttr a = style(c.get("attr").asText());
                for (JsonNode st : c.get("states")) {
                    String[] op = st.get("op").asText().split(":", -1);
                    PlotElement e = element(op[1]);
                    String err = errorOf(p, () -> {
                        if ("set".equals(op[0])) {
                            p.setStyle(a, e, Double.parseDouble(op[2]));
                        } else {
                            p.clearStyle(a, e);
                        }
                    });
                    List<Object> set = new ArrayList<>();
                    for (int id = 0; id < PlotElement.NPID; id++) {
                        set.add(p.testStyle(a, PlotElement.at(id)));
                    }
                    List<Object> planes = new ArrayList<>();
                    for (int plane : Plot3DCases.PLANES) {
                        planes.add(styles(p.plane(plane), a, true));
                    }
                    String at = c.get("p3d").asText() + " " + a.cName + " "
                            + st.get("op").asText() + " ";
                    differError(failures, at, err, st.get("error"));
                    differ(failures, at + "get", styles(p, a, false), st.get("get"));
                    differ(failures, at + "test", set, st.get("test"));
                    differ(failures, at + "planes", planes, st.get("planes"));
                    n++;
                }
            }
            assertEquals(10, DATA.get("STYLE_CASES").size());
            assertEquals(Collections.emptyList(), failures, n + " states");
        });
    }

    @Test
    void normMatchesC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            Map<String, Plot3D> starts = starts();
            List<String> failures = new ArrayList<>();
            for (JsonNode c : DATA.get("NORM_CASES")) {
                Plot3D p = (Plot3D) starts.get(c.get("p3d").asText()).copy();
                for (JsonNode st : c.get("states")) {
                    String[] op = st.get("op").asText().split(":", -1);
                    String err = errorOf(p, () -> {
                        if ("set".equals(op[0])) {
                            double v = "BAD".equals(op[2]) ? AstObject.AST__BAD : Double.parseDouble(op[2]);
                            p.setNorm(Integer.parseInt(op[1]), v);
                        } else if ("clear".equals(op[0])) {
                            p.clearNorm(Integer.parseInt(op[1]));
                        }
                    });
                    String at = c.get("p3d").asText() + " Norm " + st.get("op").asText() + " ";
                    differError(failures, at, err, st.get("error"));
                    differ(
                            failures,
                            at + "get",
                            Arrays.asList(p.getNorm(1), p.getNorm(2), p.getNorm(3)),
                            st.get("get"));
                    differ(
                            failures,
                            at + "test",
                            Arrays.asList(p.testNorm(1), p.testNorm(2), p.testNorm(3)),
                            st.get("test"));
                    differ(failures, at + "edges", onPlanes(p, AxisAttr.EDGE), st.get("edges"));
                }
            }
            assertEquals(2, DATA.get("NORM_CASES").size());
            assertEquals(Collections.emptyList(), failures);
        });
    }

    /** Each RootCorner moves the labelled edges of the inner Plots, and mirrors those whose face moves. */
    @Test
    void rootCornerMatchesC() throws InterruptedException {
        FreshThread.assertPasses(() -> {
            Map<String, Plot3D> starts = starts();
            List<String> failures = new ArrayList<>();
            for (JsonNode c : DATA.get("CORNER_CASES")) {
                Plot3D p = (Plot3D) starts.get(c.get("p3d").asText()).copy();
                for (JsonNode st : c.get("states")) {
                    String[] op = st.get("op").asText().split(":", -1);
                    String err = errorOf(p, () -> {
                        if ("set".equals(op[0])) {
                            p.setRootCorner(op[1]);
                        } else if ("clear".equals(op[0])) {
                            p.clearRootCorner();
                        }
                    });
                    List<Object> corner = new ArrayList<>();
                    for (int plane : Plot3DCases.PLANES) {
                        Plot plot = p.plane(plane);
                        double[][] at = plot.transform(new double[][] {{plot.xlo}, {plot.ylo}}, 1, true);
                        corner.add(Arrays.asList(at[0][0], at[1][0]));
                    }
                    String at = c.get("p3d").asText() + " RootCorner "
                            + st.get("op").asText() + " ";
                    differError(failures, at, err, st.get("error"));
                    differ(failures, at + "get", p.getRootCorner(), st.get("get"));
                    differ(failures, at + "test", p.testRootCorner(), st.get("test"));
                    differ(failures, at + "edges", onPlanes(p, AxisAttr.EDGE), st.get("edges"));
                    differ(failures, at + "NumLab", onPlanes(p, AxisAttr.NUMLAB), st.get("num_lab"));
                    differ(failures, at + "TextLab", onPlanes(p, AxisAttr.TEXTLAB), st.get("text_lab"));
                    differ(failures, at + "LabelUnits", onPlanes(p, AxisAttr.LABELUNITS), st.get("label_units"));
                    differ(failures, at + "corner", corner, st.get("corner"));
                }
            }
            assertEquals(20, DATA.get("CORNER_CASES").size());
            assertEquals(Collections.emptyList(), failures);
        });
    }

    /**
     * A per-axis attribute takes axes 1 to 3 and refuses a fourth with C's messages; LogPlot, like a
     * Plot's, is set on axes 1 and 2 only. A zero Width or Size and an unusable RootCorner are refused.
     */
    @Test
    void refusalsMatchC() {
        Map<String, Double> firstValue = new HashMap<>();
        for (JsonNode c : DATA.get("AXIS_CASES")) {
            firstValue.putIfAbsent(
                    c.get("attr").asText(), ProbeData.toDouble(c.get("value").get(0)));
        }
        Plot3D p = Plot3DCases.attrsStart("test1");
        List<String> failures = new ArrayList<>();
        int n = 0;
        for (JsonNode c : DATA.get("ERROR_CASES")) {
            String[] op = c.get("op").asText().split(":", -1);
            String got = errorOf(p, () -> refuse(p, op, firstValue));
            String want = errorOf(c.get("code"), c.get("message"));
            if (!want.equals(got)) {
                failures.add(c.get("op").asText() + ": got " + got + ", C gives " + want);
            }
            n++;
        }
        assertEquals(19 * 4 + 2 + 5 + 3, n);
        assertEquals(Collections.emptyList(), failures);
    }

    private static void refuse(Plot3D p, String[] op, Map<String, Double> firstValue) {
        if ("RootCorner".equals(op[1])) {
            p.setRootCorner(op[3]);
            return;
        }
        if ("Width".equals(op[1]) || "Size".equals(op[1])) {
            p.setStyle(style(op[1]), element(op[2]), Double.parseDouble(op[3]));
            return;
        }
        int axis = Integer.parseInt(op[2]);
        boolean norm = "Norm".equals(op[1]);
        AxisAttr a = norm ? null : axisAttr(op[1]);
        switch (op[0]) {
            case "get":
                double ignored = norm ? p.getNorm(axis) : p.axisValue(a, axis);
                assertEquals(ignored, ignored);
                break;
            case "test":
                assertFalse(norm ? p.testNorm(axis) : p.testAxisValue(a, axis));
                break;
            case "set":
                if (norm) {
                    p.setNorm(axis, 2.0);
                } else {
                    p.setAxisValue(a, axis, firstValue.get(op[1]));
                }
                break;
            case "clear":
                if (norm) {
                    p.clearNorm(axis);
                } else {
                    p.clearAxisValue(a, axis);
                }
                break;
            default:
                throw new IllegalArgumentException(op[0]);
        }
    }
}
