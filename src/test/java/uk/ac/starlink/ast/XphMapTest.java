package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Translation of Rust {@code tests/test_xphmap.rs} (C's {@code testxphmap.c} and {@code
 * xphmap.c}): an XphMap of each projection type loads, is written and read back and compares
 * equal, an HPX12 XphMap's inverse recovers every point its forward transformation accepts, an
 * unknown projection type is refused, only an HPX12 XphMap is linear, a value that is not finite
 * gives bad outputs, and each type's transformations match C's bit for bit over the half-pixel grid of the
 * {@code xphmap} oracle ({@code oracle/xphmap.json}). The tests from {@code probes/xphmap_probe.c}
 * hold C's dumps, comparisons and simplifications; the others check the constructor's and the
 * loader's refusals.
 *
 * <p>The checks {@code testxphmap.c} makes on the cells of each grid, the poles and the order,
 * and the Rust tests that translate them, are in {@link XphMapCTest}.
 *
 * <p>XphMap has no public constructor, in C or here, so most XphMaps are read from a dump, as the C
 * test reads them.
 */
class XphMapTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final Map<String, String> PROBE = ProbeOutput.load("xphmap_probe");

    private static String dump(int order, String type) {
        return " Begin XphMap\n    Nin = 2\n IsA Mapping\n    Order = " + order + "\n    Type = \"" + type
                + "\"\n End XphMap\n";
    }

    private static XphMap load(int order, String type) {
        return assertInstanceOf(XphMap.class, ChannelText.read(dump(order, type)));
    }

    // ------------------------------------------------------------------
    // test_xphmap.rs
    // ------------------------------------------------------------------

    /**
     * testxphmap.c {@code check_type}: each projection name loads as an XphMap of two inputs and
     * outputs, a re-dump keeps its Order and Type, and two loads of the same dump are equal.
     */
    @Test
    void everyProjectionTypeLoadsAndRoundTrips() {
        String[] types = {"HPX0", "HPX12", "XPHN", "XPHS"};
        int[] orders = {14, 8, 10, 10};
        for (int k = 0; k < types.length; k++) {
            XphMap map = load(orders[k], types[k]);
            assertEquals(2, map.getNin(), types[k]);
            assertEquals(2, map.getNout(), types[k]);
            String text = ChannelText.dump(map);
            assertTrue(text.contains("Type = \"" + types[k] + "\""), types[k] + ": " + text);
            assertTrue(text.contains("Order = " + orders[k]), types[k] + ": " + text);
            assertTrue(load(orders[k], types[k]).astEqual(map), types[k]);
        }
    }

    /**
     * testxphmap.c {@code check_transform}: an HPX12 XphMap's inverse recovers every point its
     * forward transformation accepts, over a scan of the projection, or the used copy of a point in
     * an unused copy of a cell, four facets away on both axes.
     */
    @Test
    void hpx12RoundTripsEveryGoodPoint() {
        XphMap map = load(8, "HPX12");
        double lim = 5.0 * (1 << 8);
        List<double[]> pts = new ArrayList<>();
        for (double x = 0.0; x <= lim; x += 37.0) {
            for (double y = 0.0; y <= lim; y += 37.0) {
                pts.add(new double[] {x, y});
            }
        }
        int n = pts.size();
        double[] xin = new double[n];
        double[] yin = new double[n];
        for (int i = 0; i < n; i++) {
            xin[i] = pts.get(i)[0];
            yin[i] = pts.get(i)[1];
        }
        double[][] mid = map.tran2(n, xin, yin, true);
        double[][] back = map.tran2(n, mid[0], mid[1], false);
        int ngood = 0;
        for (int i = 0; i < n; i++) {
            if (mid[0][i] == BAD || mid[1][i] == BAD) {
                continue;
            }
            ngood++;
            assertTrue(
                    back[0][i] != BAD && back[1][i] != BAD,
                    "(" + xin[i] + ", " + yin[i] + ") transformed but did not come back");
            double shift = back[0][i] - xin[i];
            if (Math.abs(shift) != 4.0 * (1 << 8)) {
                shift = 0.0;
            }
            assertTrue(
                    Math.abs(back[0][i] - xin[i] - shift) <= 1.0e-8 && Math.abs(back[1][i] - yin[i] - shift) <= 1.0e-8,
                    "(" + xin[i] + ", " + yin[i] + ") round tripped to (" + back[0][i] + ", " + back[1][i] + ")");
        }
        assertTrue(ngood >= 20, "only " + ngood + " of " + n + " scanned points were on the sphere");
    }

    /** testxphmap.c {@code check_bad_type}: a Type that is not a projection name is refused, with C's AST__OPT. */
    @Test
    void anUnknownTypeIsRefused() {
        AstException e = assertThrows(AstException.class, () -> ChannelText.read(dump(8, "NOSUCHPROJECTION")));
        assertEquals(AstException.AST__OPT, e.getStatus());
    }

    /** Each projection type's forward and inverse transformations against C's, bit for bit, over the oracle's grid. */
    @Test
    void transformationsMatchTheCLibraryBitForBit() {
        JsonNode consts = ProbeData.load("xphmap");
        int order = consts.get("ORDER").asInt();
        int steps = consts.get("STEPS").asInt();
        int n = steps * steps;
        double[] xin = new double[n];
        double[] yin = new double[n];
        for (int i = 0; i < steps; i++) {
            for (int j = 0; j < steps; j++) {
                xin[i * steps + j] = -1.0 + 0.5 * i;
                yin[i * steps + j] = -1.0 + 0.5 * j;
            }
        }
        List<String> failures = new ArrayList<>();
        int ncase = 0;
        for (JsonNode c : consts.get("CASES")) {
            ncase++;
            String type = c.get(0).asText();
            boolean forward = c.get(1).asBoolean();
            double[][] got = load(order, type).tran2(n, xin, yin, forward);
            for (int i = 0; i < n; i++) {
                double wantX = ProbeData.toDouble(c.get(2).get(i));
                double wantY = ProbeData.toDouble(c.get(3).get(i));
                if (Double.doubleToRawLongBits(got[0][i]) != Double.doubleToRawLongBits(wantX)
                        || Double.doubleToRawLongBits(got[1][i]) != Double.doubleToRawLongBits(wantY)) {
                    failures.add(type + (forward ? " forward" : " inverse") + ": (" + xin[i] + ", " + yin[i]
                            + ") gave (" + got[0][i] + ", " + got[1][i] + "), C (" + wantX + ", " + wantY + ")");
                }
            }
        }
        assertEquals(8, ncase);
        assertTrue(failures.isEmpty(), failures.size() + " differ:\n" + String.join("\n", failures));
    }

    /** xphmap.c {@code GetIsLinear}: only an HPX12 XphMap is linear. */
    @Test
    void onlyHpx12IsLinear() {
        assertFalse(load(4, "HPX0").isLinear());
        assertTrue(load(4, "HPX12").isLinear());
        assertFalse(load(4, "XPHN").isLinear());
        assertFalse(load(4, "XPHS").isLinear());
    }

    /**
     * A NaN input gives bad outputs, as for every Mapping, and so does an infinite one, which is in
     * no cell, in both directions and for every projection.
     */
    @Test
    void aNonFiniteInputGivesBadOutputs() {
        for (String type : new String[] {"HPX0", "HPX12", "XPHN", "XPHS"}) {
            XphMap map = load(3, type);
            for (boolean forward : new boolean[] {true, false}) {
                for (double v : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
                    double[][] pts = {{v, 5.0}, {5.0, v}};
                    for (double[] pt : pts) {
                        double[][] out = map.tran2(1, new double[] {pt[0]}, new double[] {pt[1]}, forward);
                        assertEquals(BAD, out[0][0], type + " forward=" + forward + " input " + pt[0] + "," + pt[1]);
                        assertEquals(BAD, out[1][0], type + " forward=" + forward + " input " + pt[0] + "," + pt[1]);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // probes/xphmap_probe.c
    // ------------------------------------------------------------------

    private static String show(AstObject obj) {
        StringBuilder sb = new StringBuilder();
        for (String l : ChannelText.dump(obj).split("\n", -1)) {
            if (!l.isEmpty()) {
                sb.append(ProbeOutput.trimLines(l)).append('\n');
            }
        }
        return sb.toString();
    }

    private static int flag(boolean b) {
        return b ? 1 : 0;
    }

    private static String g(double v) {
        return CFormat.format("%.17g", v);
    }

    private static final double[] XIN = {1.0, 3.0, 4.25, 6.5, 9.0, 0.5};
    private static final double[] YIN = {4.0, 2.5, 6.75, 7.0, 9.5, 0.5};

    private static String tran(String label, Mapping map) {
        double[][] out = map.tran2(XIN.length, XIN, YIN, true);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < XIN.length; i++) {
            sb.append(label)
                    .append(' ')
                    .append(g(XIN[i]))
                    .append(' ')
                    .append(g(YIN[i]))
                    .append(" -> ")
                    .append(g(out[0][i]))
                    .append(' ')
                    .append(g(out[1][i]))
                    .append('\n');
        }
        return sb.toString();
    }

    private static String simplify(Mapping cmp) {
        Mapping simp = cmp.simplify();
        return "class " + simp.astClass() + "\n" + tran("cmp", cmp) + tran("simp", simp);
    }

    private static String invertAttrs(String when, Mapping p, Mapping q) {
        return when + " p " + p.getI("Invert") + " set " + (p.test("Invert") ? 1 : 0) + " q " + q.getI("Invert")
                + " set " + (q.test("Invert") ? 1 : 0) + "\n";
    }

    /** The series CmpMap of {@code a} and {@code b}, simplified, with their Invert attributes before and after. */
    private static String cancel(Mapping a, Mapping b) {
        CmpMap cmp = new CmpMap(a, b, true);
        String before = invertAttrs("before", a, b);
        return before + simplify(cmp) + invertAttrs("after", a, b);
    }

    /**
     * C's text with the {@code after} line's Invert attributes set as Java leaves them: each as it
     * was before, set or unset, where C's {@code astSetInvert} leaves both set
     * (docs/rust-c-differences.md, "XphMap merges leave Invert attributes set").
     */
    private static String withJavaAfter(String c, String cAfter, String javaAfter) {
        assertTrue(c.contains(cAfter + "\n"), c);
        return c.replace(cAfter + "\n", javaAfter + "\n");
    }

    @Test
    void probeDumpsAndIsLinear() {
        String[] types = {"HPX0", "HPX12", "XPHN", "XPHS"};
        for (int k = 0; k < types.length; k++) {
            XphMap a = load(k == 0 ? 0 : 3 + k, types[k]);
            assertEquals(PROBE.get("dump_" + types[k]), show(a) + "IsLinear " + a.getI("IsLinear") + "\n", types[k]);
        }
        XphMap inv = load(2, "XPHS");
        inv.invert();
        assertEquals(PROBE.get("dump_inverted"), show(inv));
        String dflt = " Begin XphMap\n    Nin = 2\n IsA Mapping\n End XphMap\n";
        assertEquals(PROBE.get("dump_default"), show(ChannelText.read(dflt)));
        assertEquals(PROBE.get("type_case"), show(load(3, "xphn  ")));
    }

    @Test
    void probeUnknownType() {
        AstException e = assertThrows(AstException.class, () -> load(3, "XPHQ"));
        String want = PROBE.get("type_unknown");
        assertTrue(want.contains("!  " + e.getMsgText().split("\n", -1)[0] + "\n"), e.getMsgText() + "\n" + want);
        assertTrue(want.endsWith("status " + e.getStatus() + "\n"), want);
    }

    /**
     * A dump whose Order and Type are both unusable gives the error for the Order, which C's loader
     * checks first, and not the one for the Type.
     */
    @Test
    void probeOrderAndTypeUnusable() {
        AstException e = assertThrows(AstException.class, () -> load(28, "XPHQ"));
        // The first line of C's report names the probe's routine and line, which this library
        // cannot give.
        String want = PROBE.get("order_and_type_unusable").replaceFirst("!! AST: Error in routine [^\n]*", "!!");
        StringBuilder got = new StringBuilder("!!\n");
        for (String m : e.getMsgText().split("\n", -1)) {
            got.append("!  ").append(m).append('\n');
        }
        got.append("status ").append(e.getStatus()).append('\n');
        assertEquals(want, got.toString());
    }

    @Test
    void probeEqual() {
        XphMap a = load(3, "XPHN");
        XphMap b = load(3, "XPHN");
        XphMap order = load(4, "XPHN");
        XphMap type = load(3, "XPHS");
        XphMap c = load(3, "XPHN");
        c.invert();
        XphMap d = load(3, "XPHN");
        d.invert();
        String got = "same " + flag(a.astEqual(b)) + "\n"
                + "order " + flag(a.astEqual(order)) + "\n"
                + "type " + flag(a.astEqual(type)) + "\n"
                + "inverted " + flag(a.astEqual(c)) + "\n"
                + "both inverted " + flag(d.astEqual(c)) + "\n";
        assertEquals(PROBE.get("equal"), got);
    }

    @Test
    void probeCancel() {
        XphMap a = load(1, "XPHN");
        XphMap b = load(1, "XPHN");
        b.invert();
        assertEquals(
                withJavaAfter(PROBE.get("cancel"), "after p 0 set 1 q 1 set 1", "after p 0 set 0 q 1 set 1"),
                cancel(a, b));
    }

    @Test
    void probeCancelInverseFirst() {
        XphMap a = load(1, "HPX0");
        XphMap b = load(1, "HPX0");
        a.invert();
        assertEquals(
                withJavaAfter(
                        PROBE.get("cancel_inverse_first"), "after p 1 set 1 q 0 set 1", "after p 1 set 1 q 0 set 0"),
                cancel(a, b));
    }

    @Test
    void probeNoCancelSameDirection() {
        assertEquals(
                withJavaAfter(
                        PROBE.get("no_cancel_same_direction"),
                        "after p 0 set 1 q 0 set 1",
                        "after p 0 set 0 q 0 set 0"),
                cancel(load(1, "XPHS"), load(1, "XPHS")));
    }

    @Test
    void probeNoCancelOrdersOrTypes() {
        XphMap b = load(2, "XPHN");
        b.invert();
        assertEquals(PROBE.get("no_cancel_orders"), simplify(new CmpMap(load(1, "XPHN"), b, true)));
        XphMap c = load(1, "XPHS");
        c.invert();
        assertEquals(PROBE.get("no_cancel_types"), simplify(new CmpMap(load(1, "XPHN"), c, true)));
    }

    /**
     * A CmpMap holding one XphMap twice does not cancel: its simplification gives each place its
     * own object, as C's {@code SeparateMappings} (cmpmap.c) does, so the comparison is not of an
     * object with itself.
     */
    @Test
    void probeSameObjectTwice() {
        XphMap a = load(1, "XPHN");
        String want = PROBE.get("same_object_twice");
        assertEquals(
                withJavaAfter(want, "after p 0 set 1", "after p 0 set 0"),
                simplify(new CmpMap(a, a, true)) + "after p " + a.getI("Invert") + " set " + (a.test("Invert") ? 1 : 0)
                        + "\n");
    }

    @Test
    void probeSameObjectThenInverse() {
        XphMap a = load(1, "XPHN");
        CmpMap b = new CmpMap(a, new UnitMap(2), true);
        b.invert();
        String want = PROBE.get("same_object_then_inverse");
        assertEquals(
                withJavaAfter(want, "after p 0 set 1", "after p 0 set 0"),
                simplify(new CmpMap(a, b, true)) + "after p " + a.getI("Invert") + " set " + (a.test("Invert") ? 1 : 0)
                        + "\n");
    }

    @Test
    void probeParallelDoesNotMerge() {
        XphMap b = load(1, "XPHN");
        b.invert();
        Mapping s = new CmpMap(load(1, "XPHN"), b, false).simplify();
        assertEquals(PROBE.get("parallel"), "class " + s.astClass() + " nin " + s.getNin() + "\n");
    }

    @Test
    void probeThreeInSeries() {
        XphMap b = load(1, "XPHS");
        b.invert();
        CmpMap cmp2 = new CmpMap(load(1, "XPHS"), b, true);
        assertEquals(PROBE.get("three_in_series"), simplify(new CmpMap(load(1, "HPX0"), cmp2, true)));
    }

    // ------------------------------------------------------------------
    // Constructor and loader checks
    // ------------------------------------------------------------------

    @Test
    void theConstructorTakesOrderAndType() {
        XphMap m = new XphMap(5, XphMap.AST__XPHS);
        assertEquals(2, m.getNin());
        assertEquals(2, m.getNout());
        assertTrue(m.astEqual(load(5, "XPHS")));
        assertTrue(new XphMap(XphMap.AST__MXORDHPX, XphMap.AST__HPX0).astEqual(load(27, "HPX0")));
    }

    /** astInitXphMap refuses an order or type out of range with AST__INTER. */
    @Test
    void theConstructorRefusesAnOrderOrTypeOutOfRange() {
        AstException e = assertThrows(AstException.class, () -> new XphMap(-1, XphMap.AST__HPX12));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertEquals(
                "astInitXphMap(XphMap): Invalid order supplied (-1) (internal programming error).", e.getMsgText());
        e = assertThrows(AstException.class, () -> new XphMap(28, XphMap.AST__HPX12));
        assertEquals(AstException.AST__INTER, e.getStatus());
        e = assertThrows(AstException.class, () -> new XphMap(3, 4));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertEquals(
                "astInitXphMap(XphMap): Invalid projection type supplied (4) (internal programming error).",
                e.getMsgText());
        e = assertThrows(AstException.class, () -> new XphMap(3, -1));
        assertEquals(AstException.AST__INTER, e.getStatus());
    }

    /** The loader refuses an order the constructor would refuse, which the transformation uses as a shift count. */
    @Test
    void theLoaderRefusesAnOrderOutOfRange() {
        for (int order : new int[] {-1, 28, 40}) {
            AstException e = assertThrows(AstException.class, () -> load(order, "HPX12"), "order " + order);
            assertEquals(AstException.AST__LDERR, e.getStatus());
            assertTrue(
                    e.getMsgText()
                            .contains("astLoad(XphMap): The HEALPix order read for a XphMap (" + order
                                    + ") is not in the range 0 to 27."),
                    e.getMsgText());
        }
        assertEquals(27, load(27, "HPX12").getOrder());
        assertEquals(0, load(0, "HPX12").getOrder());
    }

    /** The loader refuses numbers of inputs and outputs other than two, which the transformation relies on. */
    @Test
    void theLoaderRefusesOtherNumbersOfInputsAndOutputs() {
        String[] dumps = {
            dump(3, "XPHN").replace("Nin = 2", "Nin = 3"),
            dump(3, "XPHN").replace("Nin = 2", "Nin = 1"),
            dump(3, "XPHN").replace("Nin = 2", "Nin = 2\n    Nout = 3"),
        };
        String[] counts = {"(3) and outputs (3)", "(1) and outputs (1)", "(2) and outputs (3)"};
        for (int i = 0; i < dumps.length; i++) {
            String d = dumps[i];
            AstException e = assertThrows(AstException.class, () -> ChannelText.read(d), d);
            assertEquals(AstException.AST__LDERR, e.getStatus());
            assertTrue(
                    e.getMsgText()
                            .contains("astLoad(XphMap): Invalid numbers of inputs " + counts[i]
                                    + " read for a XphMap - there should be 2 and 2."),
                    e.getMsgText());
        }
    }

    /**
     * A position far beyond the range of an {@code int} is placed in its grid cell as any other
     * position is, so a position in line with the north-polar gore 3 of an XPH grid but beyond the
     * grid's corner, such as (3e9, 3e9), is bad, as is (3e9, 5e9), far outside the gore.
     */
    @Test
    void aPositionFarFromTheGridIsBad() {
        XphMap map = load(1, "XPHN");
        double[][] out = map.tran2(2, new double[] {3.0e9, 3.0e9}, new double[] {5.0e9, 3.0e9}, true);
        for (double[] axis : out) {
            assertEquals(BAD, axis[0]);
            assertEquals(BAD, axis[1]);
        }
        out = map.tran2(1, new double[] {-3.0e9}, new double[] {-3.0e9}, false);
        assertEquals(BAD, out[0][0]);
    }

    /**
     * A position less than one facet left of or below an HPX grid is bad, as is one a full facet
     * or more away: the facet index is rounded down, so such a position is in no facet of the
     * layout.
     */
    @Test
    void positionsOffTheLowEdgesOfAnHpxGridAreBad() {
        double[][] out = load(1, "HPX12").tran2(1, new double[] {0.0}, new double[] {4.0}, true);
        assertEquals(BAD, out[0][0]);
        assertEquals(BAD, out[1][0]);
        out = load(1, "HPX0").tran2(1, new double[] {0.0}, new double[] {4.0}, true);
        assertEquals(BAD, out[0][0]);
        assertEquals(BAD, out[1][0]);
        out = load(2, "HPX12").tran2(2, new double[] {-2.0, -3.0}, new double[] {8.5, 8.5}, true);
        for (double[] axis : out) {
            assertEquals(BAD, axis[0]);
            assertEquals(BAD, axis[1]);
        }
    }

    @Test
    void aCopyIsEqualAndIndependent() {
        XphMap a = load(4, "HPX0");
        XphMap c = (XphMap) a.copy();
        assertTrue(a.astEqual(c));
        c.invert();
        assertFalse(a.astEqual(c));
        assertFalse(a.getInvert());
        assertEquals(ChannelText.dump(a), ChannelText.dump(load(4, "HPX0")));
    }
}
