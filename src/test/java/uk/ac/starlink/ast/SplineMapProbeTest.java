package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * SplineMap behaviour against C, from {@code probes/splinemap_probe.c}: whether an Object is a
 * SplineMap, and its dump; its attributes, set, tested, cleared and given as strings, the read-only
 * ones refused; the IsSimple flag after each setter and clearer; the values it gives inside, on the
 * edges of and outside the knots, with OutUnit unset and set, in both directions; positions whose
 * inverse does not converge within InvNiter, with InvTol changed; an order-1 SplineMap; a
 * SplineMap whose knots along X are not repeated at the ends; {@code splineKnots} and {@code
 * splineCoeffs} of each axis, also inverted; its simplification with its inverse, in both orders,
 * in the same direction, in parallel, with a WinMap, inside an inverted CmpMap and with a different
 * OutUnit; its comparisons; its rates, also inverted; a dump read back; and the FITS-WCS writes of
 * the {@code lsst2.ast} FrameSet that Rust's {@code test_fitschan_wcs_write.rs} makes.
 *
 * <p>Each case writes the lines the probe writes and compares them with C's exactly. C's output
 * comes from two builds of the library: {@code splinemap_probe.json} from one with the compiler's
 * default flags, which contracts a multiply and an add into a fused multiply-add, and {@code
 * splinemap_probe_nocontract.json} from one built with {@code -ffp-contract=off}. Java never fuses
 * them, so a line whose value the contraction changes is listed in {@code deferred/oracle-rows.txt}
 * and compared with the second build's: a transformed point as {@code
 * probes/splinemap_probe/<case> <forward|inverse> <rows>}, counting the case's {@code fwd} or
 * {@code inv} lines from 0, and any other line as {@code probes/splinemap_probe/<case> other
 * <rows>}, counting the case's other lines from 0. {@link #contractionRowsAreThoseListed} checks
 * that the two builds differ in exactly those lines.
 *
 * <p>Where the pinned C reads beyond its arrays, or combines bad values arithmetically, at a
 * position its splines do not cover or on the limits of the range they cover, Java follows the PR
 * that hardens C (Starlink/ast #104), whose {@code Db2val} and {@code Dbvalu} it ports, and whose
 * library built the same way as the second gives {@code splinemap_probe_pr104.json}: the rows
 * {@link #PR104_ROWS} names take its lines, and so do its cases {@link #PR104_CASES}, which the
 * pinned C cannot evaluate. {@link #pr104DiffersOnlyInTheNamedRows} checks that the PR's library
 * differs from the pinned C's in exactly those rows.
 */
class SplineMapProbeTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final String PROBE = "splinemap_probe";

    /** The prefix of this probe's entries in {@code deferred/oracle-rows.txt}. */
    static final String ROWS_PREFIX = "probes/" + PROBE + "/";

    private static final Map<String, String> FUSED = ProbeOutput.load(PROBE);

    private static final Map<String, String> UNFUSED = ProbeOutput.load(PROBE + "_nocontract");

    private static final Map<String, String> PR104 = ProbeOutput.load(PROBE + "_pr104");

    /** The cases built only against the hardening PR's library. */
    private static final List<String> PR104_CASES = Arrays.asList("pr_open_knots_x", "pr_open_knots_y");

    /**
     * The rows of the pinned cases where the hardening PR's lines differ from the pinned C's, and
     * Java gives the PR's: in {@code tran_open_knots_x}, the positions within the knots along X
     * outside the range the spline covers, x = 0, 0.5, 3.5 and 4, forward and inverse, with OutUnit
     * set (with it unset both give bad at y = 0.5, the pinned C by chance), and the rate at x = 0.5
     * with OutUnit set; in {@code tran_zero_width_x}, the values and rates on a range
     * covered along X of zero width, other than the rates the order-1 spline gives as zero
     * derivatives without evaluating it; and in {@code tran_linear_edges} and {@code order1}, the
     * upper limit along y of a spline with a single knot interval along y, where the pinned C's
     * {@code Db2val} gives bad and the PR's the value there.
     */
    private static final Map<String, Set<String>> PR104_ROWS = merged(
            rows("tran_linear_edges", "forward 1", "forward 3", "forward 4", "forward 7", "forward 9", "forward 10"),
            rows("order1", "forward 2"),
            rows(
                    "tran_open_knots_x",
                    "forward 11",
                    "forward 12",
                    "forward 17",
                    "forward 18",
                    "inverse 6",
                    "inverse 7",
                    "other 0"),
            rows(
                    "tran_zero_width_x",
                    "forward 0",
                    "forward 1",
                    "forward 2",
                    "forward 3",
                    "forward 4",
                    "forward 5",
                    "other 0",
                    "other 1",
                    "other 2",
                    "other 3",
                    "other 5",
                    "other 7"));

    private static Map<String, Set<String>> rows(String name, String... kinds) {
        Map<String, Set<String>> m = new TreeMap<>();
        m.put(name, new TreeSet<>(Arrays.asList(kinds)));
        return m;
    }

    @SafeVarargs
    private static Map<String, Set<String>> merged(Map<String, Set<String>>... parts) {
        Map<String, Set<String>> m = new TreeMap<>();
        for (Map<String, Set<String>> part : parts) {
            m.putAll(part);
        }
        return m;
    }

    private static Set<String> named(Map<String, Set<String>> m, String name) {
        Set<String> rows = m.get(name);
        return rows == null ? Collections.<String>emptySet() : rows;
    }

    // ------------------------------------------------------------------
    // Comparison with the probe
    // ------------------------------------------------------------------

    private static String probeCase(Map<String, String> cases, String name) {
        String text = cases.get(name);
        if (text == null) {
            throw new IllegalStateException("no probe case " + name);
        }
        return withoutSource(text);
    }

    /**
     * The case without the lines naming the C source of an error, which Java cannot give: the
     * first line of a report ({@code !! }), and the line naming the routine when C writes it below
     * the first message.
     */
    private static String withoutSource(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (!line.startsWith("!! ") && !line.startsWith("!  AST: Error in routine ") && !line.isEmpty()) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /** The rows of {@code name} of {@code kind} (forward, inverse or other) that are listed. */
    private static Set<Integer> listedRows(String name, String kind) {
        TransformOracleTest.ExcusedRows rows =
                TransformOracleTest.committedOracleRows().get(ROWS_PREFIX + name + " " + kind);
        return rows == null ? Collections.<Integer>emptySet() : rows.rows;
    }

    /**
     * The row each line of {@code text} is: {@code forward <n>} for its n-th {@code fwd} line,
     * {@code inverse <n>} for its n-th {@code inv} line, and {@code other <n>} for its n-th other
     * line.
     */
    private static List<String> rowKinds(String text) {
        List<String> out = new ArrayList<>();
        int nfwd = 0;
        int ninv = 0;
        int nother = 0;
        for (String line : text.split("\n", -1)) {
            if (line.startsWith("fwd ")) {
                out.add("forward " + nfwd++);
            } else if (line.startsWith("inv ")) {
                out.add("inverse " + ninv++);
            } else {
                out.add("other " + nother++);
            }
        }
        return out;
    }

    /**
     * What C gives for case {@code name}: the default build's lines, with the unfused build's in
     * the rows {@code oracle-rows.txt} lists and the hardening PR's in the rows {@link #PR104_ROWS}
     * names; for a case of {@link #PR104_CASES}, the hardening PR's lines.
     */
    private static String expected(String name) {
        if (PR104_CASES.contains(name)) {
            return probeCase(PR104, name);
        }
        String[] fused = probeCase(FUSED, name).split("\n", -1);
        String[] unfused = probeCase(UNFUSED, name).split("\n", -1);
        String[] pr104 = probeCase(PR104, name).split("\n", -1);
        assertEquals(fused.length, unfused.length, name);
        assertEquals(fused.length, pr104.length, name);
        List<String> kinds = rowKinds(probeCase(FUSED, name));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fused.length; i++) {
            String kind = kinds.get(i);
            int space = kind.indexOf(' ');
            boolean listed =
                    listedRows(name, kind.substring(0, space)).contains(Integer.parseInt(kind.substring(space + 1)));
            if (named(PR104_ROWS, name).contains(kind)) {
                sb.append(pr104[i]);
            } else {
                sb.append(listed ? unfused[i] : fused[i]);
            }
            if (i < fused.length - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static void assertCase(String name, Object got) {
        assertEquals(expected(name), got.toString(), name);
    }

    private static String g(double v) {
        return CFormat.format("%.17g", v);
    }

    private static int flag(boolean b) {
        return b ? 1 : 0;
    }

    /** The dump of {@code obj}, as the probe's {@code astShow} writes it. */
    private static String show(AstObject obj) {
        StringBuilder sb = new StringBuilder();
        for (String l : ChannelText.dump(obj).split("\n", -1)) {
            if (!l.isEmpty()) {
                sb.append(ProbeOutput.trimLines(l)).append('\n');
            }
        }
        return sb.toString();
    }

    /** The probe's lines for an error: its message and status. */
    private static String error(AstException e) {
        StringBuilder sb = new StringBuilder();
        for (String line : ProbeOutput.trimLines(e.getMsgText()).split("\n", -1)) {
            sb.append("!  ").append(line).append('\n');
        }
        return sb.append("status ").append(e.getStatus()).append('\n').toString();
    }

    /** What the probe prints for an action that may fail: nothing, or the error. */
    private static String attempt(Runnable action) {
        try {
            action.run();
            return "";
        } catch (AstException e) {
            return error(e);
        }
    }

    /**
     * The probe's {@code tran}: the transformation of {@code npt} points given coordinate by
     * coordinate in {@code in}, one line each, or the error.
     */
    private static String tran(Mapping m, int npt, double[] in, boolean forward) {
        double[] out;
        try {
            out = m.tranN(npt, 2, in, forward, 2);
        } catch (AstException e) {
            return error(e);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < npt; i++) {
            sb.append(forward ? "fwd " : "inv ")
                    .append(g(in[i]))
                    .append(' ')
                    .append(g(in[npt + i]))
                    .append(" -> ")
                    .append(g(out[i]))
                    .append(' ')
                    .append(g(out[npt + i]))
                    .append('\n');
        }
        return sb.toString();
    }

    /** The probe's {@code roundtrip}: points forward, then the results in the inverse direction. */
    private static String roundtrip(Mapping m, int npt, double[] in) {
        return tran(m, npt, in, true) + tran(m, npt, m.tranN(npt, 2, in, true, 2), false);
    }

    /** The class of the simplified Mapping, whether it is the Mapping itself, and its dump. */
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"}) // astSame compares the Objects.
    private static String simp(Mapping m) {
        Mapping s = m.simplify();
        return "-- simplified " + s.astClass() + " same " + flag(s == m) + "\n" + show(s);
    }

    private static String equal(String label, AstObject a, AstObject b) {
        return "equal " + label + " " + flag(a.astEqual(b)) + "\n";
    }

    private static final String[] ATTRIBUTE_NAMES = {
        "InvNiter", "InvTol", "OutUnit", "SplineKx", "SplineKy", "SplineNx", "SplineNy"
    };

    /** The probe's {@code attrs}: each attribute as a string, and whether it is set. */
    private static String attrs(SplineMap sm) {
        StringBuilder sb = new StringBuilder();
        for (String name : ATTRIBUTE_NAMES) {
            sb.append(name)
                    .append(' ')
                    .append(sm.getC(name))
                    .append(" test ")
                    .append(flag(sm.test(name)))
                    .append('\n');
        }
        return sb.toString();
    }

    private static String issimple(String label, Mapping m) {
        return "IsSimple " + label + " " + m.getI("IsSimple") + "\n";
    }

    /** The probe's {@code mark_simple}: simplifying a lone SplineMap flags the SplineMap itself. */
    private static void markSimple(Mapping m) {
        assertSame(m, m.simplify());
    }

    private static String knots(SplineMap sm, int axis) {
        StringBuilder sb = new StringBuilder("knots ").append(axis);
        for (double v : sm.splineKnots(axis)) {
            sb.append(' ').append(g(v));
        }
        return sb.append('\n').toString();
    }

    private static String coeffs(SplineMap sm, int axis) {
        StringBuilder sb = new StringBuilder("coeffs ").append(axis);
        for (double v : sm.splineCoeffs(axis)) {
            sb.append(' ').append(g(v));
        }
        return sb.append('\n').toString();
    }

    private static String rate(Mapping m, double x, double y, int ax1, int ax2) {
        double r;
        try {
            r = m.rate(new double[] {x, y}, ax1, ax2);
        } catch (AstException e) {
            return error(e);
        }
        return "rate " + g(x) + " " + g(y) + " " + ax1 + " " + ax2 + " -> " + g(r) + "\n";
    }

    private static String invertAttrs(String na, Mapping a, String nb, Mapping b) {
        return "Invert " + na + " " + a.getI("Invert") + " test " + flag(a.test("Invert")) + " " + nb + " "
                + b.getI("Invert") + " test " + flag(b.test("Invert")) + "\n";
    }

    private static double[] d(double... v) {
        return v;
    }

    private static <T extends Mapping> T inverted(T m) {
        m.invert();
        return m;
    }

    private static final double[] CUBIC_TX = {0.0, 0.0, 0.0, 0.0, 1.5, 3.0, 3.0, 3.0, 3.0};
    private static final double[] CUBIC_TY = {0.0, 0.0, 0.0, 0.0, 1.5, 3.0, 4.5, 4.5, 4.5, 4.5};
    private static final double[] CUBIC_CU = {
        0.00, 0.01, 0.02, 0.01, 0.00, -0.01,
        0.51, 0.52, 0.49, 0.50, 0.53, 0.50,
        1.52, 1.48, 1.50, 1.53, 1.49, 1.51,
        2.49, 2.51, 2.52, 2.48, 2.50, 2.52,
        3.01, 3.00, 2.99, 3.02, 3.01, 3.00
    };
    private static final double[] CUBIC_CV = {
        0.01, 0.50, 1.52, 3.01, 3.98, 4.50, 0.00, 0.52, 1.49, 2.99, 4.01, 4.51, -0.01, 0.49, 1.50, 3.02, 4.02, 4.49,
        0.02, 0.51, 1.51, 2.98, 3.99, 4.50, 0.00, 0.50, 1.48, 3.00, 4.00, 4.52
    };

    /** The probe's bicubic SplineMap over [0, 3] x [0, 4.5]. */
    private static SplineMap cubic() {
        return new SplineMap(4, 4, 5, 6, CUBIC_TX, CUBIC_TY, CUBIC_CU, CUBIC_CV);
    }

    /** The linear SplineMap u = 2x, v = 3y over the unit square, of testsplinemap_c.c. */
    private static SplineMap linear() {
        double[] tk = {0.0, 0.0, 1.0, 1.0};
        return new SplineMap(2, 2, 2, 2, tk, tk, d(0.0, 0.0, 2.0, 2.0), d(0.0, 3.0, 0.0, 3.0));
    }

    /** The text of a case, built a piece at a time. */
    private static final class Lines {
        private final List<String> parts = new ArrayList<>();

        Lines add(String text) {
            parts.add(text);
            return this;
        }

        @Override
        public String toString() {
            return String.join("", parts);
        }
    }

    // ------------------------------------------------------------------
    // The two builds of C
    // ------------------------------------------------------------------

    /**
     * The lines in which the default and unfused builds of C differ are exactly those {@code
     * oracle-rows.txt} lists for this probe, so that each listed line is shown to depend on the
     * contraction and no other does.
     */
    @Test
    void contractionRowsAreThoseListed() {
        assertEquals(FUSED.keySet(), UNFUSED.keySet());
        Set<String> differing = new TreeSet<>();
        for (String name : FUSED.keySet()) {
            String[] fused = probeCase(FUSED, name).split("\n", -1);
            String[] unfused = probeCase(UNFUSED, name).split("\n", -1);
            assertEquals(fused.length, unfused.length, name);
            List<String> kinds = rowKinds(probeCase(FUSED, name));
            for (int i = 0; i < fused.length; i++) {
                if (!fused[i].equals(unfused[i])) {
                    differing.add(name + " " + kinds.get(i));
                }
            }
        }
        Set<String> listed = new TreeSet<>();
        for (TransformOracleTest.ExcusedRows x :
                TransformOracleTest.committedOracleRows().values()) {
            if (x.relpath.startsWith(ROWS_PREFIX)) {
                for (int row : x.rows) {
                    listed.add(x.relpath.substring(ROWS_PREFIX.length()) + " " + x.kind + " " + row);
                }
            }
        }
        assertEquals(differing, listed);
        assertFalse(listed.isEmpty());
    }

    /**
     * The hardening PR's library differs from the pinned C's, both unfused, in exactly the rows
     * {@link #PR104_ROWS} names, and it has every case of the pinned C's and the cases {@link
     * #PR104_CASES}.
     */
    @Test
    void pr104DiffersOnlyInTheNamedRows() {
        Set<String> cases = new TreeSet<>(UNFUSED.keySet());
        cases.addAll(PR104_CASES);
        assertEquals(cases, new TreeSet<>(PR104.keySet()));
        Set<String> differing = new TreeSet<>();
        Set<String> named = new TreeSet<>();
        for (String name : UNFUSED.keySet()) {
            String[] unfused = probeCase(UNFUSED, name).split("\n", -1);
            String[] pr104 = probeCase(PR104, name).split("\n", -1);
            assertEquals(unfused.length, pr104.length, name);
            List<String> kinds = rowKinds(probeCase(UNFUSED, name));
            for (int i = 0; i < unfused.length; i++) {
                if (!unfused[i].equals(pr104[i])) {
                    differing.add(name + " " + kinds.get(i));
                }
            }
            for (String kind : named(PR104_ROWS, name)) {
                named.add(name + " " + kind);
            }
        }
        assertEquals(named, differing);
    }

    // ------------------------------------------------------------------
    // The class and its attributes
    // ------------------------------------------------------------------

    @Test
    void isASplineMap() {
        // Declared as an Object, so that each test is of the class.
        AstObject sm = cubic();
        Mapping m = (Mapping) sm;
        String got = "IsASplineMap " + flag(sm instanceof SplineMap) + " IsAMapping " + flag(sm instanceof Mapping)
                + " Nin " + m.getNin() + " Nout " + m.getNout() + " IsLinear " + m.getI("IsLinear") + "\n" + show(sm);
        assertCase("isa", got);
    }

    @Test
    void constructorRefusesWhatCRefuses() {
        double[] t4 = {0.0, 0.0, 1.0, 1.0};
        double[] tbad = {0.0, 1.0, 0.5, 1.0};
        double[] c4 = new double[4];
        double[] t14 = new double[14];
        double[] c49 = new double[49];
        Lines got = new Lines()
                .add(attempt(() -> new SplineMap(0, 2, 2, 2, t4, t4, c4, c4)))
                .add(attempt(() -> new SplineMap(7, 7, 7, 7, t14, t14, c49, c49)))
                .add(attempt(() -> new SplineMap(2, 0, 2, 2, t4, t4, c4, c4)))
                .add(attempt(() -> new SplineMap(2, 7, 2, 7, t4, t14, c49, c49)))
                .add(attempt(() -> new SplineMap(2, 2, 1, 2, t4, t4, c4, c4)))
                .add(attempt(() -> new SplineMap(2, 2, 2, 1, t4, t4, c4, c4)))
                .add(attempt(() -> new SplineMap(2, 2, 2, 2, tbad, t4, c4, c4)))
                .add(attempt(() -> new SplineMap(2, 2, 2, 2, t4, tbad, c4, c4)))
                .add(attempt(() -> new SplineMap(2, 2, 2, 2, tbad, tbad, c4, c4)));
        assertCase("ctor_errors", got);
    }

    @Test
    void attributeDefaults() {
        assertCase("attrs_default", attrs(cubic()));
    }

    @Test
    void attributesAreSetAndCleared() {
        SplineMap sm = cubic();
        Lines got = new Lines();
        sm.set("InvNiter=10, InvTol=1.0E-8, OutUnit=1");
        got.add(attrs(sm)).add(show(sm));
        sm.setI("OutUnit", 5);
        sm.setI("InvNiter", -3);
        got.add(attrs(sm));
        sm.setD("InvTol", BAD);
        got.add(attrs(sm));
        sm.clear("InvNiter");
        sm.clear("InvTol");
        sm.clear("OutUnit");
        got.add(attrs(sm)).add(show(sm));
        assertCase("attrs_set", got);
    }

    @Test
    void readOnlyAttributesAreRefused() {
        SplineMap sm = cubic();
        Lines got = new Lines()
                .add(attempt(() -> sm.set("SplineKx=3")))
                .add(attempt(() -> sm.setI("SplineNy", 3)))
                .add(attempt(() -> sm.clear("SplineKy")))
                .add(attempt(() -> sm.clear("SplineNx")))
                .add("test " + flag(sm.test("SplineKx")) + " " + flag(sm.test("SplineKy")) + " "
                        + flag(sm.test("SplineNx")) + " " + flag(sm.test("SplineNy")) + "\n");
        assertCase("attrs_readonly", got);
    }

    @Test
    void aSharedSplineMapRefusesChanges() {
        SplineMap sm = cubic();
        CmpMap cmp = new CmpMap(sm, new UnitMap(2), true);
        Lines got = new Lines()
                .add(attempt(() -> sm.setI("InvNiter", 3)))
                .add(attempt(() -> sm.setD("InvTol", 1.0e-3)))
                .add(attempt(() -> sm.clear("OutUnit")))
                .add(attrs(sm));
        assertCase("attrs_shared", got);
        assertEquals(2, cmp.getNin());
    }

    @Test
    void settersAndClearersDiscardTheSimplifiedRecord() {
        String[] settings = {"InvNiter=6", "InvTol=1.0E-6", "OutUnit=0"};
        String[] names = {"InvNiter", "InvTol", "OutUnit"};
        Lines got = new Lines();
        for (int i = 0; i < 3; i++) {
            SplineMap s = cubic();
            markSimple(s);
            got.add(issimple("marked", s));
            s.set(settings[i]);
            got.add(issimple(settings[i], s));
            markSimple(s);
            s.set(settings[i]);
            got.add(issimple("same value", s));
            s.clear(names[i]);
            got.add(issimple("cleared", s));
            markSimple(s);
            s.clear(names[i]);
            got.add(issimple("cleared again", s));
        }
        SplineMap s = cubic();
        markSimple(s);
        s.set("OutUnit=1");
        markSimple(s);
        s.set("OutUnit=7");
        got.add(issimple("OutUnit=7 after 1", s));
        s.set("InvNiter=-3");
        markSimple(s);
        s.setD("InvTol", BAD);
        got.add(issimple("InvTol bad while unset", s));
        s.invert();
        got.add(issimple("inverted", s));
        s.invert();
        got.add(issimple("inverted back", s));
        assertCase("issimple", got);
    }

    // ------------------------------------------------------------------
    // Transformations
    // ------------------------------------------------------------------

    @Test
    void transformsInsideTheKnots() {
        double[] in = {0.25, 1.0, 1.5, 2.2, 2.9, 0.1, 0.3, 2.0, 1.5, 4.4, 0.05, 3.7};
        assertCase("tran_inside", roundtrip(cubic(), 6, in));
    }

    @Test
    void transformsOnAndOutsideTheEdgesWithOutUnitUnsetAndSet() {
        double[] in = {
            -0.5, 3.5, 1.0, 1.0, 0.0, 3.0, 0.0, 3.0, 1.0, 3.0, BAD, 1.0, 1.0, 1.0, -0.5, 5.0, 0.0, 4.5, 4.5, 0.0, 4.5,
            2.0, 1.0, BAD
        };
        double[] inv = {-0.5, 3.5, 1.0, 1.0, 3.0, 3.01, 0.0, -0.01, 2.99, 1.0, 1.0, -0.5, 5.0, 4.5, 4.52, 0.0, 0.0, 4.49
        };
        SplineMap sm = cubic();
        Lines got = new Lines().add(tran(sm, 12, in, true)).add(tran(sm, 9, inv, false));
        sm.setI("OutUnit", 1);
        got.add(tran(sm, 12, in, true)).add(tran(sm, 9, inv, false));
        sm.invert();
        got.add(tran(sm, 9, inv, true)).add(tran(sm, 12, in, false));
        assertCase("tran_outside", got);
    }

    /**
     * On the upper edges in X and Y of a spline with a single knot interval along each, the values
     * are the spline's, as the hardening PR gives them ({@link #PR104_ROWS}), where the pinned C
     * gives bad values on the upper edge in Y.
     */
    @Test
    void transformsOnTheEdgesOfALinearSpline() {
        double[] in = {0.0, 1.0, 1.0, 0.5, 0.0, 1.0, 0.0, 1.0, 0.5, 1.0, 1.0, 0.0};
        double[] inv = {0.0, 2.0, 2.0, 1.0, 1.9999999, 1.5, 0.0, 3.0, 1.5, 3.0, 1.5, 2.9999999};
        SplineMap sm = linear();
        Lines got = new Lines().add(tran(sm, 6, in, true)).add(tran(sm, 6, inv, false));
        sm.setI("OutUnit", 1);
        got.add(tran(sm, 6, in, true)).add(tran(sm, 6, inv, false));
        assertCase("tran_linear_edges", got);
    }

    /**
     * Knots along X that are not repeated at the ends: inside the box of the knots but outside the
     * interval the spline covers, the values are those outside the knots, bad, or with OutUnit set
     * the input, as the hardening PR gives them ({@link #PR104_ROWS}).
     */
    @Test
    void transformsWithKnotsNotRepeatedAtTheEnds() {
        double[] tx = {0.0, 1.0, 2.0, 3.0, 4.0};
        double[] ty = {0.0, 0.0, 1.0, 1.0};
        double[] in = {
            -0.5, 0.0, 0.5, 1.0, 1.5, 2.0, 3.0, 3.5, 4.0, 4.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5
        };
        double[] inv = {1.5, 2.5, 0.5, 3.5, 0.5, 0.5, 0.5, 0.5};
        SplineMap sm =
                new SplineMap(2, 2, 3, 2, tx, ty, d(1.0, 1.0, 2.0, 2.0, 3.0, 3.0), d(0.0, 1.0, 0.0, 1.0, 0.0, 1.0));
        Lines got = new Lines().add(tran(sm, 10, in, true)).add(tran(sm, 4, inv, false));
        sm.setI("OutUnit", 1);
        got.add(tran(sm, 10, in, true))
                .add(tran(sm, 4, inv, false))
                .add(rate(sm, 0.5, 0.5, 1, 1))
                .add(rate(sm, 2.0, 0.5, 1, 1));
        assertCase("tran_open_knots_x", got);
    }

    /**
     * Knots along X whose covered range has zero width, of order 2 (knots 0, 1, 1, 2) and of order
     * 1 (knots 1, 1): on that range, x = 1, the values and rates are bad, as the hardening PR gives
     * them ({@link #PR104_ROWS}), where the pinned C evaluates the knot interval of zero width
     * before it, giving NaN and infinite values for order 2 and the first coefficient for order 1.
     * The rates of the order-1 spline with respect to x are zero, its derivatives of order 1.
     */
    @Test
    void transformsOnACoveredRangeOfZeroWidth() {
        double[] ty = {0.0, 0.0, 1.0, 1.0};
        double[] in = {1.0, 1.0, 1.0, 0.0, 0.25, 0.5};
        SplineMap sm2 =
                new SplineMap(2, 2, 2, 2, d(0.0, 1.0, 1.0, 2.0), ty, d(0.0, 0.0, 2.0, 2.0), d(0.0, 3.0, 0.0, 3.0));
        SplineMap sm1 = new SplineMap(1, 2, 1, 2, d(1.0, 1.0), ty, d(1.5, 1.5), d(0.0, 3.0));
        Lines got = new Lines();
        for (SplineMap sm : new SplineMap[] {sm2, sm1}) {
            got.add(tran(sm, 3, in, true));
            for (int ax1 = 1; ax1 <= 2; ax1++) {
                for (int ax2 = 1; ax2 <= 2; ax2++) {
                    got.add(rate(sm, 1.0, 0.5, ax1, ax2));
                }
            }
        }
        assertCase("tran_zero_width_x", got);
    }

    /** The open_knot_cases of the probe, from the hardening PR's library. */
    private static String openKnotCase(SplineMap sm, int nin, double[] in, int ninv, double[] inv, double[] rates) {
        Lines got = new Lines().add(tran(sm, nin, in, true)).add(tran(sm, ninv, inv, false));
        for (int i = 0; i < rates.length; i += 4) {
            got.add(rate(sm, rates[i], rates[i + 1], (int) rates[i + 2], (int) rates[i + 3]));
        }
        return got.toString();
    }

    /**
     * Knots along X not repeated at the ends, at fractional y: within the knots but outside the
     * range the spline covers along X, the values are those outside the knots, which the pinned C
     * gives only by chance.
     */
    @Test
    void transformsOutsideTheRangeCoveredAlongX() {
        double[] tx = {0.0, 1.0, 2.0, 3.0, 4.0};
        double[] ty = {0.0, 0.0, 1.0, 1.0};
        double[] in = {0.5, 0.5, 0.5, 3.5, 0.0, 4.0, 2.0, 1.0, 3.0, 0.1, 0.3, 0.7, 0.3, 0.7, 0.3, 0.3, 0.6, 0.6};
        double[] inv = {0.4, 3.6, 2.5, 1.0, 3.0, 0.3, 0.3, 0.3, 0.7, 0.7};
        double[] rates = {0.5, 0.3, 1, 1, 0.5, 0.3, 2, 2};
        SplineMap sm =
                new SplineMap(2, 2, 3, 2, tx, ty, d(1.0, 1.0, 2.0, 2.0, 3.0, 3.0), d(0.0, 1.0, 0.0, 1.0, 0.0, 1.0));
        String got = openKnotCase(sm, 9, in, 5, inv, rates);
        sm.setI("OutUnit", 1);
        assertCase("pr_open_knots_x", got + openKnotCase(sm, 9, in, 5, inv, rates));
    }

    /**
     * Knots along Y not repeated at the ends: outside the range the spline covers along Y the
     * values are those outside the knots, and on its upper limit, y = 3, the spline's value.
     */
    @Test
    void transformsOutsideTheRangeCoveredAlongY() {
        double[] tx = {0.0, 0.0, 4.0, 4.0};
        double[] ty = {0.0, 1.0, 2.0, 3.0, 4.0};
        double[] in = {
            2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 0.0, 4.0, 4.0, 2.0, 0.5, 1.0, 2.0, 2.5, 3.0, 3.5, 4.0, 2.0, 2.0, 3.0, 5.0
        };
        double[] inv = {2.0, 2.0, 2.0, 1.0, 4.0, 2.0, 2.5, 0.5, 2.9999, 3.0};
        double[] rates = {2.0, 3.0, 2, 2, 2.0, 0.5, 2, 2};
        SplineMap sm =
                new SplineMap(2, 2, 2, 3, tx, ty, d(0.0, 0.0, 0.0, 4.0, 4.0, 4.0), d(1.0, 2.0, 3.0, 1.0, 2.0, 3.0));
        String got = openKnotCase(sm, 11, in, 5, inv, rates);
        sm.setI("OutUnit", 1);
        assertCase("pr_open_knots_y", got + openKnotCase(sm, 11, in, 5, inv, rates));
    }

    @Test
    void inverseWithChangedIterationsAndTolerance() {
        double[] in = {0.25, 1.0, 1.5, 2.2, 2.9, 0.0, 3.0, 2.0, 0.3, 2.0, 1.5, 4.4, 0.05, 2.0, 2.0, 0.0};
        SplineMap sm = cubic();
        double[] out = sm.tranN(8, 2, in, true, 2);
        String[] settings = {
            "InvNiter=1",
            "InvNiter=2",
            "InvNiter=3",
            "InvNiter=1, InvTol=1.0E-3",
            "InvNiter=2, InvTol=0.1",
            "InvNiter=6, InvTol=1.0E-14",
            "InvNiter=20, InvTol=1.0E-17",
            "InvNiter=0",
            "InvNiter=-3",
            "InvTol=0",
            "InvTol=-1",
            "InvNiter=1, OutUnit=1",
            "InvNiter=2, OutUnit=1"
        };
        Lines got = new Lines();
        for (String setting : settings) {
            sm.clear("InvNiter,InvTol,OutUnit");
            sm.set(setting);
            got.add("-- " + setting + "\n").add(tran(sm, 8, out, false));
        }
        assertCase("inv_iterations", got);
    }

    @Test
    void inverseOfPositionsBeyondTheKnots() {
        double[] inv = {-0.02, 3.02, 3.0, 1.0, 0.0, -1.0, 4.0, 1.5, 1.0, 1.0, 4.52, -0.02, 0.0, 2.0, 5.0, 4.6};
        SplineMap sm = cubic();
        Lines got = new Lines().add(tran(sm, 8, inv, false));
        sm.set("InvNiter=20");
        got.add(tran(sm, 8, inv, false));
        sm.clear("InvNiter");
        sm.setI("OutUnit", 1);
        got.add(tran(sm, 8, inv, false));
        assertCase("inv_outside", got);
    }

    @Test
    void orderOneSplineMap() {
        double[] t = {0.0, 1.0};
        double[] in = {0.5, 0.0, 1.0, 1.5, 0.5, 0.0, 1.0, 0.5};
        SplineMap sm = new SplineMap(1, 1, 1, 1, t, t, d(1.5), d(2.5));
        Lines got = new Lines().add(tran(sm, 4, in, true)).add(tran(sm, 4, in, false));
        sm.setI("OutUnit", 1);
        got.add(tran(sm, 4, in, false)).add(rate(sm, 0.5, 0.5, 1, 1)).add(rate(sm, 0.5, 0.5, 2, 1));
        assertCase("order1", got);
    }

    @Test
    void rates() {
        SplineMap sm = cubic();
        Lines got = new Lines();
        for (int ax1 = 1; ax1 <= 2; ax1++) {
            for (int ax2 = 1; ax2 <= 2; ax2++) {
                got.add(rate(sm, 1.2, 2.7, ax1, ax2))
                        .add(rate(sm, 3.0, 4.5, ax1, ax2))
                        .add(rate(sm, -1.0, 2.0, ax1, ax2));
            }
        }
        got.add(rate(sm, BAD, 2.0, 1, 1)).add(rate(sm, 1.0, 2.0, 3, 1)).add(rate(sm, 1.0, 2.0, 1, 0));
        sm.setI("OutUnit", 1);
        for (int ax1 = 1; ax1 <= 2; ax1++) {
            for (int ax2 = 1; ax2 <= 2; ax2++) {
                got.add(rate(sm, -1.0, 2.0, ax1, ax2));
            }
        }
        sm.clear("OutUnit");
        sm.invert();
        for (int ax1 = 1; ax1 <= 2; ax1++) {
            for (int ax2 = 1; ax2 <= 2; ax2++) {
                got.add(rate(sm, 1.2, 2.7, ax1, ax2));
            }
        }
        assertCase("rate", got);
    }

    @Test
    void ratesOfTestsplinemap() {
        SplineMap sm = linear();
        Lines got = new Lines().add(rate(sm, 0.5, 0.5, 1, 1));
        sm.invert();
        got.add(rate(sm, 1.0, 1.5, 1, 1)).add(rate(sm, 1.0, 1.5, 1, 2));
        assertCase("rate_testsplinemap", got);
    }

    // ------------------------------------------------------------------
    // Knots and coefficients
    // ------------------------------------------------------------------

    /** Any axis but 1 gives the second axis's knots and the second output's coefficients, as in C. */
    @Test
    void knotsAndCoefficientsOfEachAxis() {
        SplineMap sm = cubic();
        Lines got = new Lines();
        for (int axis = 0; axis <= 3; axis++) {
            got.add(knots(sm, axis)).add(coeffs(sm, axis));
        }
        sm.invert();
        got.add(knots(sm, 1)).add(coeffs(sm, 2));
        assertCase("knots_coeffs", got);
    }

    // ------------------------------------------------------------------
    // Simplification and comparison
    // ------------------------------------------------------------------

    @Test
    void simplifiesWithItsInverse() {
        SplineMap sm = cubic();
        SplineMap smi = inverted(cubic());
        assertCase("simp_inverse_after", simp(new CmpMap(sm, smi, true)));
        assertCase("simp_inverse_before", simp(new CmpMap(smi, sm, true)));
        assertCase("simp_same_direction", simp(new CmpMap(sm, (Mapping) sm.copy(), true)));
        assertCase("simp_parallel", simp(new CmpMap(sm, smi, false)));
        assertCase("simp_unit_between", simp(new CmpMap(new CmpMap(sm, new UnitMap(2), true), smi, true)));
        assertCase("simp_different_coeffs", simp(new CmpMap(sm, inverted(linear()), true)));
        SplineMap ou = (SplineMap) smi.copy();
        ou.setI("OutUnit", 1);
        ou.setI("InvNiter", 2);
        assertCase("simp_outunit_differs", simp(new CmpMap(sm, ou, true)));
    }

    @Test
    void doesNotSimplifyWithAWinMap() {
        double[] a = {0.0, 0.0};
        double[] b = {1.0, 1.0};
        double[] c = {1.0, 2.0};
        double[] e = {3.0, 5.0};
        SplineMap sm = cubic();
        assertCase(
                "simp_winmap",
                simp(new CmpMap(sm, new WinMap(2, a, b, c, e), true))
                        + simp(new CmpMap(new WinMap(2, a, b, c, e), sm, true)));
    }

    /**
     * C's text with a line of its {@code Invert} attributes after a simplification, {@code cAfter},
     * replaced by the line Java gives, {@code javaAfter}: each SplineMap as it was before, set or
     * unset, where C leaves the SplineMap that cancelled with the list's value and every attribute
     * it compared set (docs/rust-c-differences.md, "SplineMap merges change Invert attributes").
     */
    private static String withJavaAfter(String c, String cAfter, String javaAfter) {
        assertTrue(c.contains(cAfter + "\n"), c);
        int at = c.lastIndexOf(cAfter + "\n");
        return c.substring(0, at) + javaAfter + c.substring(at + cAfter.length());
    }

    /**
     * Simplifying an inverted CmpMap of a SplineMap and its inverse leaves both SplineMaps, which
     * the caller holds, as they were, where C leaves the second with the Invert attribute the merge
     * gave it, and so transforming in the other direction, and the first with its attribute set
     * (docs/c-library-bugs.md, "Simplifying a CmpMap changes the Invert attribute of a component it
     * holds").
     */
    @Test
    void simplifyingAnInvertedCmpMapLeavesTheSplineMapsAsTheyWere() {
        double[] pt = {1.2, 2.7};
        SplineMap a = cubic();
        SplineMap b = inverted(cubic());
        CmpMap cmp = new CmpMap(a, b, true);
        cmp.invert();
        Lines got = new Lines()
                .add(tran(cmp, 1, pt, true))
                .add(invertAttrs("a", a, "b", b))
                .add(simp(cmp))
                .add(invertAttrs("a", a, "b", b))
                .add(tran(cmp, 1, pt, true));
        assertEquals(
                withJavaAfter(
                        expected("simp_inverted_cmpmap"),
                        "Invert a 0 test 1 b 0 test 1",
                        "Invert a 0 test 0 b 1 test 1"),
                got.toString());
    }

    /**
     * Simplifying a CmpMap of a SplineMap and its inverse, in either order, leaves both SplineMaps
     * as they were, where C leaves each Invert attribute it compared set.
     */
    @Test
    void simplifyingLeavesNoInvertAttributeSet() {
        SplineMap a = cubic();
        SplineMap b = inverted(cubic());
        Lines got = new Lines().add(simp(new CmpMap(a, b, true))).add(invertAttrs("a", a, "b", b));
        SplineMap a2 = cubic();
        SplineMap b2 = inverted(cubic());
        got.add(simp(new CmpMap(b2, a2, true))).add(invertAttrs("b", b2, "a", a2));
        assertEquals(
                withJavaAfter(
                        withJavaAfter(
                                expected("simp_cmpmap_attrs"),
                                "Invert b 1 test 1 a 0 test 1",
                                "Invert b 1 test 1 a 0 test 0"),
                        "Invert a 0 test 1 b 1 test 1",
                        "Invert a 0 test 0 b 1 test 1"),
                got.toString());
    }

    @Test
    void comparisons() {
        SplineMap sm = cubic();
        SplineMap smi = inverted(cubic());
        SplineMap other = cubic();
        Lines got = new Lines()
                .add(equal("copy", sm, sm.copy()))
                .add(equal("same values", sm, other))
                .add(equal("inverted", sm, smi));
        got.add(equal("inverted twice", sm, inverted((SplineMap) smi.copy())));
        other.set("OutUnit=1, InvNiter=2, InvTol=0.5");
        got.add(equal("attributes differ", sm, other))
                .add(equal("different", sm, linear()))
                .add(equal("unitmap", sm, new UnitMap(2)));
        double[] cu = CUBIC_CU.clone();
        double[] tx = CUBIC_TX.clone();
        cu[7] += 1.0e-13;
        got.add(equal("coefficient within tolerance", sm, new SplineMap(4, 4, 5, 6, CUBIC_TX, CUBIC_TY, cu, CUBIC_CV)));
        cu[7] += 1.0e-9;
        got.add(equal("coefficient beyond tolerance", sm, new SplineMap(4, 4, 5, 6, CUBIC_TX, CUBIC_TY, cu, CUBIC_CV)));
        tx[4] = 1.6;
        got.add(equal("knot", sm, new SplineMap(4, 4, 5, 6, tx, CUBIC_TY, CUBIC_CU, CUBIC_CV)));
        assertCase("equal", got);
    }

    // ------------------------------------------------------------------
    // Dumps read back
    // ------------------------------------------------------------------

    @Test
    void aDumpReadBackKeepsTheSimplifiedRecord() {
        SplineMap sm = cubic();
        sm.set("InvNiter=9, InvTol=1.0E-9, OutUnit=1");
        sm.invert();
        markSimple(sm);
        SplineMap back = (SplineMap) ChannelText.read(ChannelText.dump(sm));
        Lines got = new Lines()
                .add(show(back))
                .add(issimple("loaded", back))
                .add(equal("loaded", back, sm))
                .add(attrs(back));
        assertCase("load_roundtrip", got);
    }

    @Test
    void aDumpWithMissingItems() {
        SplineMap sm = (SplineMap) ChannelText.read(" Begin SplineMap\n    Nin = 2\n IsA Mapping\n"
                + "    KX = 1\n    KY = 1\n    NX = 1\n    NY = 1\n"
                + "    TX1 = 0\n    TX2 = 1\n    TY1 = 0\n    TY2 = 2\n"
                + "    CU1 = 4\n End SplineMap\n");
        Lines got = new Lines().add(show(sm)).add(attrs(sm)).add(tran(sm, 1, d(0.5, 0.5), true));
        assertCase("load_defaults", got);
    }

    // ------------------------------------------------------------------
    // FITS-WCS writes of lsst2.ast
    // ------------------------------------------------------------------

    /**
     * The probe's {@code fits_write}: {@code fs} written FITS-WCS into a FitsChan holding NAXIS1 and
     * NAXIS2 of 1000, at FitsTol {@code tol} (the default if 0), and the keywords of the cards.
     */
    private static String fitsWrite(AstObject fs, double tol, boolean cdMatrix) {
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        if (tol > 0.0) {
            fc.setD("FitsTol", tol);
        }
        if (cdMatrix) {
            fc.setCDMatrix(true);
        }
        fc.putFits("NAXIS1  =                 1000", false);
        fc.putFits("NAXIS2  =                 1000", false);
        int n = fc.write(fs);
        StringBuilder sb = new StringBuilder("written ").append(n).append("\nkeywords");
        fc.clear("Card");
        for (String card = fc.findFits("%f", true); card != null; card = fc.findFits("%f", true)) {
            sb.append(' ').append(card.substring(0, Math.min(8, card.length())).trim());
        }
        return sb.append('\n').toString();
    }

    private static FrameSet readLsst2() {
        return (FrameSet) ChannelText.read(Fixtures.read("wcsconv/inputs/lsst2.ast"));
    }

    @Test
    void writesTheLsst2FrameSet() {
        FrameSet fs = readLsst2();
        assertCase("fits_lsst2_tight", fitsWrite(fs, 1.0e-4, false));
        assertCase("fits_lsst2_default", fitsWrite(fs, 0.0, false));

        Frame detector = new Frame(2);
        detector.set("Ident=detector");
        FrameSet outer = new FrameSet(detector);
        outer.addFrame(FrameSet.AST__BASE, fs, new SkyFrame());
        int sky = outer.getNframe();
        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        outer.addFrame(FrameSet.AST__BASE, new ShiftMap(d(1.0, 1.0)), grid);
        outer.setBase(outer.getNframe());
        outer.setCurrent(sky);
        assertCase("fits_lsst2_wrapped", fitsWrite(outer, 1.0e-4, true));

        FrameSet alt = readLsst2();
        int altSky = alt.getNframe();
        Frame myalt = new Frame(2);
        myalt.set("Domain=MYALT,Ident=A");
        alt.addFrame(FrameSet.AST__BASE, new UnitMap(2), myalt);
        alt.setCurrent(altSky);
        assertCase("fits_lsst2_alternate", fitsWrite(alt, 0.0, false) + fitsWrite(alt, 1.0e-4, false));
    }

    @Test
    void everyCaseIsRead() {
        List<String> read = Arrays.asList(
                "isa",
                "ctor_errors",
                "attrs_default",
                "attrs_set",
                "attrs_readonly",
                "attrs_shared",
                "issimple",
                "tran_inside",
                "tran_outside",
                "tran_linear_edges",
                "tran_open_knots_x",
                "tran_zero_width_x",
                "inv_iterations",
                "inv_outside",
                "order1",
                "rate",
                "rate_testsplinemap",
                "knots_coeffs",
                "simp_inverse_after",
                "simp_inverse_before",
                "simp_same_direction",
                "simp_parallel",
                "simp_winmap",
                "simp_unit_between",
                "simp_different_coeffs",
                "simp_outunit_differs",
                "simp_inverted_cmpmap",
                "simp_cmpmap_attrs",
                "equal",
                "load_roundtrip",
                "load_defaults",
                "fits_lsst2_tight",
                "fits_lsst2_default",
                "fits_lsst2_wrapped",
                "fits_lsst2_alternate");
        assertEquals(new ArrayList<>(FUSED.keySet()), read);
        List<String> pr104 = new ArrayList<>(read);
        pr104.addAll(PR104_CASES);
        assertEquals(new ArrayList<>(PR104.keySet()), pr104);
    }
}
