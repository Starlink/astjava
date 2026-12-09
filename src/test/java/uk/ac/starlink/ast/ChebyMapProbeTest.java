package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * ChebyMap behaviour against C, from {@code probes/chebymap_probe.c}: whether a ChebyMap is a
 * PolyMap and its dump; its values inside, on the edge of and outside its bounding box and for bad
 * and NaN inputs, in both directions; a ChebyMap with no inverse coefficients, with IterInverse
 * unset, set and cleared; {@code chebyDomain} of each direction, of an inverted ChebyMap, of one
 * with no inverse coefficients (found by MapBox), of one with neither and of one whose box has no
 * width C can represent; its simplification next to a PolyMap, a WinMap and its own inverse, in
 * series and in parallel; its comparisons; the constructor's and loader's errors; {@code polyTran}
 * with the ChebyMap's own box; the iterative inverse of a forward-only ChebyMap read from an old
 * dump and of a refitted copy; and testchebymap.c's checks, every value printed.
 *
 * <p>Each case writes the lines the probe writes and compares them with C's exactly. C's output
 * comes from two builds of the library: {@code chebymap_probe.json} from one with the compiler's
 * default flags, which contracts a multiply and an add into a fused multiply-add, and {@code
 * chebymap_probe_nocontract.json} from one built with {@code -ffp-contract=off}. Java never fuses
 * them, so a line whose value the contraction changes is listed in {@code deferred/oracle-rows.txt}
 * and compared with the second build's: a transformed point as {@code probes/chebymap_probe/<case>
 * <forward|inverse> <rows>}, counting the case's {@code fwd} or {@code inv} lines from 0, and any
 * other line as {@code probes/chebymap_probe/<case> other <rows>}, counting the case's other lines
 * from 0. {@link #contractionRowsAreThoseListed} checks that the two builds differ in exactly those
 * lines.
 */
class ChebyMapProbeTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final String PROBE = "chebymap_probe";

    /** The prefix of this probe's entries in {@code deferred/oracle-rows.txt}. */
    static final String ROWS_PREFIX = "probes/" + PROBE + "/";

    private static final Map<String, String> FUSED = ProbeOutput.load(PROBE);

    private static final Map<String, String> UNFUSED = ProbeOutput.load(PROBE + "_nocontract");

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
     * the rows {@code oracle-rows.txt} lists.
     */
    private static String expected(String name) {
        String[] fused = probeCase(FUSED, name).split("\n", -1);
        String[] unfused = probeCase(UNFUSED, name).split("\n", -1);
        assertEquals(fused.length, unfused.length, name);
        List<String> kinds = rowKinds(probeCase(FUSED, name));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fused.length; i++) {
            String kind = kinds.get(i);
            int space = kind.indexOf(' ');
            boolean listed =
                    listedRows(name, kind.substring(0, space)).contains(Integer.parseInt(kind.substring(space + 1)));
            sb.append(listed ? unfused[i] : fused[i]);
            if (i < fused.length - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static void assertCase(String name, String got) {
        assertEquals(expected(name), got, name);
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

    /**
     * The probe's {@code tran}: the transformation of {@code npt} points given coordinate by
     * coordinate in {@code in}, one line each, or the error.
     */
    private static String tran(Mapping m, int npt, double[] in, boolean forward) {
        int nin = in.length / npt;
        int nout = forward ? m.getNout() : m.getNin();
        double[] out;
        try {
            out = m.tranN(npt, nin, in, forward, nout);
        } catch (AstException e) {
            return error(e);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < npt; i++) {
            sb.append(forward ? "fwd" : "inv");
            for (int j = 0; j < nin; j++) {
                sb.append(' ').append(g(in[j * npt + i]));
            }
            sb.append(" ->");
            for (int j = 0; j < nout; j++) {
                sb.append(' ').append(g(out[j * npt + i]));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** The class of the simplified Mapping, whether it is the Mapping itself, and its dump. */
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"}) // astSame compares the Objects.
    private static String simp(Mapping m) {
        Mapping s = m.simplify();
        return "-- simplified " + s.astClass() + " same " + flag(s == m) + "\n" + show(s);
    }

    /** The probe's {@code domain}: chebyDomain in one direction, or the error. */
    private static String domain(ChebyMap cm, boolean forward) {
        double[][] box;
        try {
            box = cm.chebyDomain(forward);
        } catch (AstException e) {
            return error(e);
        }
        StringBuilder sb = new StringBuilder("domain ").append(flag(forward));
        for (double v : box[0]) {
            sb.append(' ').append(g(v));
        }
        sb.append(" :");
        for (double v : box[1]) {
            sb.append(' ').append(g(v));
        }
        return sb.append('\n').toString();
    }

    /** The probe's {@code coeffs}: polyCoeffs in one direction, one line per coefficient. */
    private static String coeffs(PolyMap pm, boolean forward) {
        int naxes = forward ? pm.getNin() : pm.getNout();
        double[] cofs = pm.polyCoeffs(forward);
        int nco = cofs.length / (2 + naxes);
        StringBuilder sb = new StringBuilder("coeffs ")
                .append(flag(forward))
                .append(" n ")
                .append(nco)
                .append('\n');
        for (int i = 0; i < nco; i++) {
            sb.append("cof");
            for (int j = 0; j < 2 + naxes; j++) {
                sb.append(' ').append(g(cofs[i * (2 + naxes) + j]));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** The probe's {@code iter}: the iterative inverse attributes and each direction's definedness. */
    private static String iter(Mapping m) {
        return "IterInverse " + m.getI("IterInverse") + " set " + flag(m.test("IterInverse")) + " TranForward "
                + flag(m.getTranForward()) + " TranInverse " + flag(m.getTranInverse()) + "\n";
    }

    private static String equal(String label, AstObject a, AstObject b) {
        return "equal " + label + " " + flag(a.astEqual(b)) + "\n";
    }

    private static String rate(Mapping m, double at) {
        return "rate " + g(at) + " -> " + g(m.rate(new double[] {at}, 1, 1)) + "\n";
    }

    private static double[] d(double... v) {
        return v;
    }

    private static <T extends Mapping> T inverted(T m) {
        m.invert();
        return m;
    }

    private static ChebyMap cheby(
            int nin, int nout, double[] fc, double[] ic, double[] lb, double[] ub, double[] ilb, double[] iub) {
        int ncf = fc == null ? 0 : fc.length / (2 + nin);
        int nci = ic == null ? 0 : ic.length / (2 + nout);
        return new ChebyMap(nin, nout, ncf, fc, nci, ic, lb, ub, ilb, iub);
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

    // ------------------------------------------------------------------
    // testchebymap.c
    // ------------------------------------------------------------------

    private static final double[] COEFFS_1 = {1.5, 1, 0, -1.0, 1, 2, 2.0, 1, 3, 1.3, 1, 4};
    private static final double[] COEFFS_2 = {1.0, 1, 0, -2.0, 1, 1};
    private static final double[] COEFFS_3 = {1.0, 1, 0, 0, -2.0, 1, 1, 2, 1.0, 1, 0, 1, 1.5, 2, 0, 0, -2.5, 2, 1, 2};
    private static final double[] COEFFS_4 = {1.0, 1, 1, 0, 1.0, 1, 0, 1, 1.0, 2, 1, 0, -1.0, 2, 0, 1};

    private static final double[] XIN = {-1.0, -0.5, 0.0, 0.5, 1.0};

    @Test
    void evaluatesTestchebymapCoefficients() {
        double[] lbnd = {-1.0, -1.0};
        double[] ubnd = {1.0, 1.0};
        for (int n = 1; n <= 4; n++) {
            ChebyMap cm = new ChebyMap(1, 1, n, COEFFS_1, 0, null, lbnd, ubnd, lbnd, ubnd);
            String got = tran(cm, 5, XIN, true);
            assertCase("t_eval_" + n, n == 4 ? got + iter(cm) : got);
        }
    }

    @Test
    void fitsA1dInverse() {
        double[] lbnd = {-1.0};
        double[] ubnd = {1.0};
        ChebyMap cm = new ChebyMap(1, 1, 2, COEFFS_2, 0, null, lbnd, ubnd, lbnd, ubnd);
        ChebyMap cm2 = (ChebyMap) cm.polyTran(false, 0.01, 0.01, 5, lbnd, ubnd);
        Lines sb = new Lines().add("-- class " + cm2.astClass() + "\n");
        sb.add(tran(cm2, 5, XIN, true));
        sb.add(tran(cm2, 5, cm2.tran1(5, XIN, true), false));
        sb.add(domain(cm2, false)).add(domain(cm2, true));
        sb.add(coeffs(cm2, false)).add(iter(cm2)).add(show(cm2));
        assertCase("t_polytran_1d", sb.toString());
    }

    @Test
    void fitsA1dInverseOverPartOfAWideBox() {
        ChebyMap cm = new ChebyMap(1, 1, 4, COEFFS_1, 0, null, d(-100.0), d(100.0), d(-100.0), d(100.0));
        ChebyMap cm2 = (ChebyMap) cm.polyTran(false, 0.01, 0.01, 10, d(-5.0), d(50.0));
        double[] x = {0.0, 10.0, 20.0, 30.0, 40.0};
        Lines sb = new Lines();
        sb.add(tran(cm2, 5, x, true));
        sb.add(tran(cm2, 5, cm2.tran1(5, x, true), false));
        sb.add(domain(cm2, false)).add(coeffs(cm2, false));
        sb.add(equal("copy", cm2, cm2.copy()));
        sb.add(equal("read", ChannelText.read(ChannelText.dump(cm2)), cm2));
        sb.add(show(cm2));
        assertCase("t_polytran_wide", sb.toString());
    }

    @Test
    void fitsA2dInverseOverTheUnitBox() {
        double[] lbnd = {-1.0, -1.0};
        double[] ubnd = {1.0, 1.0};
        ChebyMap cm = new ChebyMap(2, 2, 4, COEFFS_4, 0, null, lbnd, ubnd, lbnd, ubnd);
        Lines sb = new Lines().add(simp(new CmpMap(cm, inverted((ChebyMap) cm.copy()), true)));
        double[] in = {0.5, 0.0, -0.5, 0.0, 0.0, 0.5, 0.0, -0.5};
        sb.add(tran(cm, 4, in, true));
        double[] out = cm.tranN(4, 2, in, true, 2);
        ChebyMap cm2 = (ChebyMap) cm.polyTran(false, 0.01, 0.01, 10, lbnd, ubnd);
        sb.add(tran(cm2, 4, out, false)).add(coeffs(cm2, false)).add(domain(cm2, false));
        assertCase("t_2d_unit", sb.toString());
    }

    @Test
    void fitsA2dInverseOverPartOfTheBox() {
        double[] lbnd = {0.0, 0.0};
        double[] ubnd = {10.0, 10.0};
        ChebyMap cm = new ChebyMap(2, 2, 5, COEFFS_3, 0, null, lbnd, ubnd, lbnd, ubnd);
        double[] in = {0.0, 2.0, 6.0, 10.0, 2.0, 5.0, 8.0, 0.0};
        double[] fit = {4.0, 4.5, 5.0, 5.5, 6.0, 5.5, 5.0, 4.5};
        Lines sb = new Lines().add(tran(cm, 4, in, true));
        ChebyMap cm2 = (ChebyMap) cm.polyTran(false, 0.01, 0.01, 10, d(4.0, 4.0), d(6.0, 6.0));
        sb.add(tran(cm2, 4, fit, true));
        sb.add(tran(cm2, 4, cm2.tranN(4, 2, fit, true, 2), false));
        sb.add(coeffs(cm2, true)).add(coeffs(cm2, false));
        sb.add(domain(cm, true)).add(domain(cm, false)).add(domain(cm2, true)).add(domain(cm2, false));
        assertCase("t_2d_nonunit", sb.toString());
    }

    @Test
    void invertingSwapsTheDomains() {
        double[] fc = {1.0, 1, 1, 0, 1.0, 2, 0, 1, 0.25, 2, 1, 1};
        ChebyMap fcm = new ChebyMap(2, 2, 3, fc, 0, null, d(0.0, -1.0), d(1.0, 2.0), null, null);
        String before = domain(fcm, true) + domain(fcm, false);
        fcm.invert();
        assertCase("t_inverted_domain", before + domain(fcm, true) + domain(fcm, false));
    }

    @Test
    void ratesInsideTheBox() {
        ChebyMap rcm = new ChebyMap(1, 1, 1, d(3.0, 1, 1), 0, null, d(-1.0), d(1.0), d(-1.0), d(1.0));
        assertCase("t_rate", rate(rcm, 0.5) + rate(rcm, 0.0) + rate(rcm, 1.0));
    }

    @Test
    void reducesALinear1dChebyMap() {
        ChebyMap lcm = new ChebyMap(1, 1, 1, d(2.0, 1, 1), 0, null, d(0.0), d(10.0), null, null);
        Mapping lsm = lcm.simplify();
        double[] lx = {0.0, 1.0, 10.0};
        String got = simp(lcm)
                + tran(lcm, 3, lx, true)
                + tran(lsm, 3, lx, true)
                + tran(lsm, 3, lcm.tran1(3, lx, true), false);
        assertCase("t_linear_1d", got);
    }

    @Test
    void reducesALinear2dChebyMap() {
        double[] c = {3.0, 1, 1, 0, 0.5, 1, 0, 0, -1.0, 2, 0, 1, 2.0, 2, 0, 0};
        ChebyMap lcm2 = new ChebyMap(2, 2, 4, c, 0, null, d(0.0, -5.0), d(10.0, 5.0), null, null);
        Mapping lsm2 = lcm2.simplify();
        double[] l2 = {0.0, 10.0, 3.0, 7.5, -5.0, 5.0, 1.0, -2.0};
        String got = simp(lcm2)
                + tran(lcm2, 4, l2, true)
                + tran(lsm2, 4, l2, true)
                + tran(lsm2, 4, lcm2.tranN(4, 2, l2, true, 2), false);
        assertCase("t_linear_2d", got);
    }

    // ------------------------------------------------------------------
    // Review Focus 3 and the rest
    // ------------------------------------------------------------------

    /** Forward over [0,10]x[-2,2], inverse over [-1,3]x[0,8]. */
    private static ChebyMap bothWays() {
        double[] fc = {1.0, 1, 1, 0, 0.5, 1, 2, 1, -0.25, 2, 0, 3, 2.0, 2, 0, 0};
        double[] ic = {3.0, 1, 1, 0, 1.5, 1, 0, 0, 0.75, 2, 2, 1};
        return cheby(2, 2, fc, ic, d(0.0, -2.0), d(10.0, 2.0), d(-1.0, 0.0), d(3.0, 8.0));
    }

    private static final double[] QUADRATIC_COEFFS = {1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2};

    /** 1 + T1 + 0.5 T2 over [0, 10], no inverse coefficients. */
    private static ChebyMap quadratic() {
        return cheby(1, 1, QUADRATIC_COEFFS, null, d(0.0), d(10.0), null, null);
    }

    @Test
    void isAPolyMap() {
        // Declared as Objects, so that each test is of the class.
        AstObject cm = quadratic();
        AstObject pm = new PolyMap(1, 1, 1, d(1.0, 1, 1), 0, null);
        String got = "IsAPolyMap " + flag(cm instanceof PolyMap) + " IsAChebyMap " + flag(cm instanceof ChebyMap)
                + " IsAMapping " + flag(cm instanceof Mapping) + " Class " + cm.getC("Class") + "\n"
                + "PolyMap IsAChebyMap " + flag(pm instanceof ChebyMap) + "\n" + show(cm);
        assertCase("isa", got);
    }

    @Test
    void givesBadOutsideTheBox() {
        ChebyMap cm = bothWays();
        double nan = Double.NaN;
        double[] in = {
            5.0,
            0.0,
            10.0,
            Math.nextDown(0.0),
            Math.nextUp(10.0),
            -1.0,
            11.0,
            5.0,
            5.0,
            BAD,
            nan,
            1.0e300,
            0.5,
            -2.0,
            2.0,
            0.0,
            0.0,
            0.0,
            0.0,
            2.5,
            BAD,
            1.0,
            1.0,
            0.0
        };
        double[] inv = {
            1.0,
            -1.0,
            3.0,
            -1.5,
            3.5,
            1.0,
            1.0,
            BAD,
            nan,
            Math.nextUp(3.0),
            4.0,
            0.0,
            8.0,
            4.0,
            4.0,
            -0.5,
            BAD,
            4.0,
            4.0,
            4.0
        };
        String before = tran(cm, 12, in, true) + tran(cm, 10, inv, false);
        cm.invert();
        assertCase("outside_box", before + tran(cm, 10, inv, true) + tran(cm, 12, in, false));
    }

    @Test
    void neverUsesAnIterativeInverse() {
        ChebyMap cm = quadratic();
        double[] y = {1.0, 2.0};
        Lines sb = new Lines().add(iter(cm)).add(tran(cm, 2, y, false));
        cm.setI("IterInverse", 1);
        sb.add(iter(cm)).add("-- attribute ").add(cm.getC("IterInverse")).add("\n");
        sb.add(tran(cm, 2, y, false)).add(show(cm));
        cm.setI("IterInverse", 0);
        sb.add(iter(cm)).add(show(cm));
        cm.clear("IterInverse");
        sb.add(iter(cm));
        cm.setI("NiterInverse", 7);
        cm.setD("TolInverse", 1.0e-9);
        sb.add(show(cm));
        assertCase("no_inverse", sb.toString());

        PolyMap pm = new PolyMap(1, 1, 3, QUADRATIC_COEFFS, 0, null);
        assertCase("no_inverse_polymap", iter(pm) + tran(pm, 2, y, false));
    }

    @Test
    void refusesAnIterativeInverseWithUnequalAxes() {
        ChebyMap c21 = cheby(2, 1, d(1.0, 1, 1, 0, 1.0, 1, 0, 1), null, d(0.0, 0.0), d(1.0, 1.0), null, null);
        Lines sb = new Lines().add(iter(c21));
        try {
            c21.setI("IterInverse", 1);
        } catch (AstException e) {
            sb.add(error(e));
        }
        sb.add(iter(c21));
        assertCase("iterinverse_unequal", sb.toString());
    }

    @Test
    void givesTheDomains() {
        ChebyMap cm = bothWays();
        String before = domain(cm, true) + domain(cm, false);
        cm.invert();
        assertCase("domain_both", before + domain(cm, true) + domain(cm, false));

        cm = quadratic();
        before = domain(cm, true) + domain(cm, false);
        cm.invert();
        assertCase("domain_no_inverse", before + domain(cm, true) + domain(cm, false));

        cm = cheby(1, 1, null, d(2.0, 1, 1, 1.0, 1, 0), null, null, d(-4.0), d(4.0));
        assertCase("domain_no_forward", iter(cm) + domain(cm, true) + domain(cm, false) + show(cm));

        cm = cheby(2, 2, null, null, d(0.0, 0.0), d(1.0, 1.0), d(0.0, 0.0), d(1.0, 1.0));
        assertCase("domain_neither", iter(cm) + domain(cm, true) + domain(cm, false) + show(cm));

        cm = cheby(1, 1, d(BAD, 1, 1), null, d(0.0), d(1.0), null, null);
        assertCase("domain_bad_coefficient", tran(cm, 2, d(0.0, 0.5), true) + domain(cm, true) + domain(cm, false));

        cm = cheby(1, 1, d(1.0, 1, 0, 2.0, 1, 1), null, d(-1.0e308), d(1.0e308), null, null);
        assertCase("domain_infinite_width", tran(cm, 3, d(-1.0e308, 0.0, 5.0), true) + domain(cm, true) + show(cm));
    }

    /**
     * The domains of ChebyMaps with different numbers of inputs and outputs, with and without
     * inverse coefficients, are C's. Inverted, each direction gives the other direction's domain of
     * the ChebyMap not inverted, each box with its own number of axes, as C's {@code ChebyDomain}
     * does, taking the numbers of axes from the ChebyMap as created.
     */
    @Test
    void givesTheDomainsWithUnequalAxes() {
        double[] fc = {1.0, 1, 1, 2.0, 2, 1};
        ChebyMap[] maps = {
            cheby(1, 2, fc, d(1.0, 1, 1, 0), d(0.0), d(10.0), d(-1.0, -2.0), d(1.0, 2.0)),
            cheby(1, 2, fc, null, d(0.0), d(10.0), null, null),
            cheby(2, 1, d(1.0, 1, 1, 0, 1.0, 1, 0, 1), null, d(0.0, 0.0), d(1.0, 1.0), null, null)
        };
        Lines sb = new Lines();
        for (ChebyMap m : maps) {
            sb.add(domain(m, true)).add(domain(m, false));
        }
        assertCase("domain_unequal", sb.toString());
        for (ChebyMap m : maps) {
            double[][] fwd = m.chebyDomain(true);
            double[][] inv = m.chebyDomain(false);
            assertEquals(m.getNin(), fwd[0].length);
            assertEquals(m.getNout(), inv[0].length);
            m.invert();
            assertArrayEquals(inv, m.chebyDomain(true));
            assertArrayEquals(fwd, m.chebyDomain(false));
            assertEquals(m.getNin(), inv[0].length);
        }
    }

    /**
     * A forward-only ChebyMap read from a dump in the form written before C {@code 73965fec}, with
     * no IterInv line, has the iterative inverse: u = 1 + T1(x') + 0.5 T2(x'), v = T1(y') over
     * [0, 10] on each axis. A target whose inverse lies outside the box (u = 10, beyond the largest
     * u of 2.5) is bad on every axis without an error; targets inside invert.
     */
    @Test
    void anOldDumpOfAForwardOnlyChebyMapInvertsWithBadOutsideTheBox() {
        ChebyMap cm = assertInstanceOf(
                ChebyMap.class,
                ChannelText.read(" Begin ChebyMap\n    Nin = 2\n    Nout = 2\n IsA Mapping\n"
                        + "    MPF1 = 2\n    MPF2 = 1\n    NCF1 = 3\n    NCF2 = 1\n"
                        + "    CF1 = 1\n    CF2 = 1\n    CF3 = 0.5\n    CF4 = 1\n"
                        + "    PF3 = 1\n    PF5 = 2\n    PF8 = 1\n IsA PolyMap\n"
                        + "    FSCL1 = 0.2\n    FOFF1 = -1\n    FSCL2 = 0.2\n"
                        + "    FOFF2 = -1\n End ChebyMap\n"));
        assertCase("old_dump_forward_only", iter(cm) + tran(cm, 3, d(10.0, 1.25, 0.5, 0.0, 0.5, 0.5), false));
    }

    /**
     * A ChebyMap whose iterative inverse has been used is copied, carrying its initial guess, and
     * the copy's forward transformation refitted with {@code polyTran}; with IterInverse set again
     * (the refit clears it), the refitted ChebyMap's inverse follows its new forward coefficients,
     * and the original's inverse is unchanged. The original is 0.7x + 0.4x^3 = T1(x) + 0.1 T3(x)
     * over [-1, 1], with the inverse coefficients x = T1(u/1.1) over [-1.1, 1.1], which IterInverse
     * overrides; the refit is about 1.018x. With NiterInverse zero the refit's inverse is only its
     * initial guess checked, which converges because the guess of a linear forward transformation
     * is exact; the original's guess, if it were kept, would leave every position bad.
     */
    @Test
    void aRefittedCopyDropsTheCachedInverse() {
        ChebyMap cm = cheby(1, 1, d(1.0, 1, 1, 0.1, 1, 3), d(1.0, 1, 1), d(-1.0), d(1.0), d(-1.1), d(1.1));
        cm.set("IterInverse=1");
        double[] t = d(-0.9, 0.3, 1.05);
        Lines sb = new Lines().add(tran(cm, 3, t, false));
        ChebyMap copy = (ChebyMap) cm.copy();
        PolyMap fit = assertInstanceOf(ChebyMap.class, copy.polyTran(true, 0.01, 0.1, 3, null, null));
        sb.add(iter(fit));
        fit.set("IterInverse=1,NiterInverse=0");
        sb.add(tran(fit, 3, t, false));
        fit.clear("NiterInverse");
        sb.add(tran(fit, 3, t, false)).add(tran(fit, 3, d(-1.0, 0.5, 1.0), true));
        sb.add(tran(cm, 3, t, false));
        assertCase("refit_copy_inverse", sb.toString());
    }

    @Test
    void simplifiesAlone() {
        assertCase("simp_alone", simp(quadratic()));
    }

    @Test
    void simplifiesBesideAPolyMapAndAWinMap() {
        PolyMap pm = new PolyMap(1, 1, 2, d(1.0, 1, 1, 0.1, 1, 3), 0, null);
        WinMap wm = new WinMap(1, d(0.0), d(1.0), d(2.0), d(4.0));
        Mapping m = new CmpMap(new CmpMap(wm, quadratic(), true), pm, true);
        assertCase("simp_poly_win", simp(m) + tran(m, 3, d(0.0, 0.5, 1.0), true));

        ChebyMap lin = cheby(1, 1, d(4.0, 1, 1, 1.0, 1, 0), null, d(2.0), d(6.0), null, null);
        m = new CmpMap(new WinMap(1, d(0.0), d(1.0), d(2.0), d(6.0)), lin, true);
        assertCase("simp_linear_win", simp(m) + tran(m, 4, d(0.0, 0.25, 1.0, 2.0), true));
    }

    @Test
    void cancelsWithItsInverse() {
        ChebyMap a = bothWays();
        ChebyMap b = inverted(bothWays());
        assertCase(
                "simp_cancel",
                simp(new CmpMap(a, b, true)) + simp(new CmpMap(b, a, true)) + simp(new CmpMap(a, b, false)));

        ChebyMap c = inverted(cheby(1, 1, QUADRATIC_COEFFS, null, d(0.0), d(20.0), null, null));
        assertCase(
                "simp_no_cancel_bounds",
                simp(new CmpMap(quadratic(), c, true)) + simp(new CmpMap(quadratic(), inverted(quadratic()), true)));
    }

    /**
     * A ChebyMap and an inverted PolyMap with the same coefficients are equal by C's {@code Equal},
     * so they cancel although together they do not make a unit transformation
     * (docs/c-library-bugs.md, "A ChebyMap cancels with a PolyMap of the same coefficients").
     */
    @Test
    void cancelsWithAPolyMapOfTheSameCoefficients() {
        PolyMap pm = inverted(new PolyMap(1, 1, 3, QUADRATIC_COEFFS, 0, null));
        Mapping m = new CmpMap(quadratic(), pm, true);
        Lines sb = new Lines();
        sb.add(equal("cheby_poly", quadratic(), new PolyMap(1, 1, 3, QUADRATIC_COEFFS, 0, null)));
        sb.add(equal("poly_cheby", new PolyMap(1, 1, 3, QUADRATIC_COEFFS, 0, null), quadratic()));
        sb.add(tran(m, 3, d(0.0, 5.0, 10.0), true)).add(simp(m));
        sb.add(simp(new CmpMap(new PolyMap(1, 1, 3, QUADRATIC_COEFFS, 0, null), inverted(quadratic()), true)));
        assertCase("simp_cheby_poly_same_coeffs", sb.toString());
    }

    @Test
    void consolidatesItsCoefficients() {
        double[] fc = {1.0, 1, 0, 2.0, 1, 2, 0.5, 1, 0, 0.0, 1, 1, -1.0, 1, 2, 3.0, 1, 3};
        double[] ic = {1.0, 1, 1, 2.0, 1, 1};
        ChebyMap c = cheby(1, 1, fc, ic, d(-3.0), d(5.0), d(0.0), d(4.0));
        String before = tran(c, 3, d(-3.0, 1.0, 5.0), true) + simp(c);
        c.invert();
        assertCase("simp_consolidate", before + simp(c));
    }

    @Test
    void doesNotMergeInParallel() {
        WinMap wm = new WinMap(1, d(0.0), d(1.0), d(2.0), d(4.0));
        assertCase("simp_parallel_win", simp(new CmpMap(quadratic(), wm, false)));
    }

    @Test
    void comparesAsC() {
        double[] fcb = {1.0, 1, 1, 0, 0.5, 1, 2, 1, -0.25, 2, 0, 3, 2.0, 2, 0, 0};
        double[] ic = {3.0, 1, 1, 0, 1.5, 1, 0, 0, 0.75, 2, 2, 1};
        ChebyMap a = bothWays();
        ChebyMap b = bothWays();
        Lines sb = new Lines().add(equal("same", a, b));
        sb.add(equal("inverse_bounds", a, cheby(2, 2, fcb, ic, d(0.0, -2.0), d(10.0, 2.0), d(-1.0, 0.0), d(3.0, 9.0))));
        sb.add(equal("forward_bounds", a, cheby(2, 2, fcb, ic, d(0.0, -2.0), d(11.0, 2.0), d(-1.0, 0.0), d(3.0, 8.0))));
        b.invert();
        sb.add(equal("inverted", a, b));
        a.invert();
        sb.add(equal("both_inverted", a, b));
        sb.add(equal("bounds_1d", quadratic(), cheby(1, 1, QUADRATIC_COEFFS, null, d(0.0), d(20.0), null, null)));
        sb.add(equal(
                "no_inverse_vs_inverse",
                quadratic(),
                new ChebyMap(1, 1, 3, QUADRATIC_COEFFS, 1, QUADRATIC_COEFFS, d(0.0), d(20.0), d(0.0), d(20.0))));
        assertCase("equal", sb.toString());
    }

    @Test
    void ratesACubic() {
        ChebyMap cm = cheby(1, 1, d(0.75, 1, 1, 0.25, 1, 3), null, d(-1.0), d(1.0), null, null);
        assertCase("rate_cubic", rate(cm, 0.5) + rate(cm, 0.0));
    }

    private static String construct(Runnable r) {
        try {
            r.run();
            return "";
        } catch (AstException e) {
            return error(e);
        }
    }

    @Test
    void checksItsArgumentsAsC() {
        assertCase(
                "ctor_zero_width_forward",
                construct(() -> cheby(2, 1, d(1.0, 1, 1, 0), null, d(0.0, 3.0), d(1.0, 3.0), null, null)));
        assertCase(
                "ctor_zero_width_inverse",
                construct(() -> cheby(1, 2, d(1.0, 1, 1), d(1.0, 1, 1, 0), d(0.0), d(1.0), d(0.0, 2.0), d(1.0, 2.0))));
        assertCase("ctor_zero_width_unused", show(cheby(1, 1, d(1.0, 1, 1), null, d(0.0), d(1.0), d(2.0), d(2.0))));
        ChebyMap cm = cheby(1, 1, d(1.0, 1, 1), null, d(10.0), d(0.0), null, null);
        assertCase("ctor_reversed", tran(cm, 4, d(0.0, 2.5, 10.0, -1.0), true) + domain(cm, true) + show(cm));
        assertCase("ctor_bad_output", construct(() -> cheby(1, 1, d(1.0, 2, 1), null, d(0.0), d(1.0), null, null)));
        assertCase(
                "ctor_bad_power",
                construct(() -> cheby(1, 1, d(1.0, 1, 1), d(1.0, 1, -1), d(0.0), d(1.0), d(0.0), d(1.0))));
        assertCase("ctor_no_axes", show(new ChebyMap(0, 1, 0, null, 0, null, null, null, null, null)));
    }

    private static String load(String... lines) {
        try {
            AstObject o = ChannelText.read(String.join("\n", lines) + "\n");
            return show(o);
        } catch (AstException e) {
            return error(e);
        }
    }

    @Test
    void loadsAsC() {
        AstObject o = ChannelText.read(" Begin ChebyMap\n    Nin = 1\n IsA Mapping\n"
                + "    MPF1 = 2\n    NCF1 = 2\n    CF1 = 1\n    CF2 = 3\n"
                + "    PF2 = 2\n IsA PolyMap\n End ChebyMap\n");
        ChebyMap cm = (ChebyMap) o;
        assertCase("load_standard_polynomial", tran(cm, 3, d(-2.0, 0.5, 4.0), true) + domain(cm, true) + show(cm));
        assertCase(
                "load_insufficient",
                load(
                        " Begin ChebyMap",
                        "    Nin = 1",
                        " IsA Mapping",
                        "    MPF1 = 1",
                        "    NCF1 = 1",
                        "    CF1 = 1",
                        "    PF1 = 1",
                        " IsA PolyMap",
                        "    FSCL1 = 2",
                        " End ChebyMap"));
        assertCase(
                "load_insufficient_inverse",
                load(
                        " Begin ChebyMap",
                        "    Nin = 2",
                        " IsA Mapping",
                        "    MPI1 = 1",
                        "    MPI2 = 0",
                        "    NCI1 = 1",
                        "    NCI2 = 0",
                        "    CI1 = 1",
                        "    PI1 = 1",
                        " IsA PolyMap",
                        "    ISCL1 = 2",
                        "    ISCL2 = 2",
                        "    IOFF1 = 0",
                        " End ChebyMap"));
        assertCase(
                "load_unused_scales",
                load(
                        " Begin ChebyMap",
                        "    Nin = 1",
                        " IsA Mapping",
                        "    MPF1 = 1",
                        "    NCF1 = 1",
                        "    CF1 = 1",
                        "    PF1 = 1",
                        " IsA PolyMap",
                        "    FSCL1 = 0.5",
                        "    FOFF1 = -1",
                        "    ISCL1 = 2",
                        "    IOFF1 = 0",
                        " End ChebyMap"));
    }

    @Test
    void fitsWithItsOwnBox() {
        ChebyMap cm = cheby(1, 1, d(1.0, 1, 0, 2.0, 1, 1, 0.1, 1, 2), null, d(0.0), d(10.0), null, null);
        ChebyMap fit = (ChebyMap) cm.polyTran(false, 1.0e-3, 1.0e-2, 8, null, null);
        double[] x = {0.0, 4.0, 10.0};
        assertCase(
                "polytran_own_box",
                "-- class " + fit.astClass() + "\n" + tran(fit, 3, x, true) + tran(fit, 3, fit.tran1(3, x, true), false)
                        + domain(fit, false) + coeffs(fit, false));

        cm = cheby(1, 1, d(2.0, 1, 1, 0.5, 1, 0), d(0.5, 1, 1, 0.1, 1, 2), d(0.0), d(4.0), d(-1.0), d(3.0));
        fit = (ChebyMap) cm.polyTran(true, 1.0e-3, 1.0e-2, 8, null, null);
        assertCase(
                "polytran_forward_own_box",
                tran(fit, 3, d(-1.0, 1.0, 3.0), false) + domain(fit, true) + domain(fit, false));

        Lines sb = new Lines();
        ChebyMap q = quadratic();
        sb.add(construct(() -> q.polyTran(true, 1.0e-6, 1.0e-4, 6, null, null)));
        q.invert();
        sb.add(construct(() -> q.polyTran(false, 1.0e-6, 1.0e-4, 6, null, null)));
        assertCase("polytran_no_box", sb.toString());
    }

    /** test_equal.rs's two comparisons, whose results EqualTest checks against these lines. */
    static String equalRust() {
        ChebyMap a = cheby(1, 1, d(1.0, 1, 1), null, d(-1.0), d(1.0), null, null);
        ChebyMap b = cheby(1, 1, d(1.0, 1, 1), null, d(-1.0), d(1.0), null, null);
        ChebyMap c = cheby(1, 1, d(1.0, 1, 1), null, d(-2.0), d(2.0), null, null);
        return equal("chebymap_same", a, b) + equal("chebymap_different_bounds", a, c);
    }

    @Test
    void comparesAsTestEqualDoes() {
        assertCase("equal_rust", equalRust());
    }

    /** The cases this test reads are all the probe's cases. */
    @Test
    void everyCaseIsRead() {
        List<String> read = new ArrayList<>();
        for (int n = 1; n <= 4; n++) {
            read.add("t_eval_" + n);
        }
        Collections.addAll(
                read,
                "t_polytran_1d",
                "t_polytran_wide",
                "t_2d_unit",
                "t_2d_nonunit",
                "t_inverted_domain",
                "t_rate",
                "t_linear_1d",
                "t_linear_2d",
                "isa",
                "outside_box",
                "no_inverse",
                "no_inverse_polymap",
                "iterinverse_unequal",
                "domain_both",
                "domain_no_inverse",
                "domain_no_forward",
                "domain_neither",
                "domain_bad_coefficient",
                "domain_infinite_width",
                "simp_alone",
                "simp_poly_win",
                "simp_linear_win",
                "simp_cancel",
                "simp_no_cancel_bounds",
                "simp_cheby_poly_same_coeffs",
                "simp_consolidate",
                "simp_parallel_win",
                "equal",
                "equal_rust",
                "rate_cubic",
                "ctor_zero_width_forward",
                "ctor_zero_width_inverse",
                "ctor_zero_width_unused",
                "ctor_reversed",
                "ctor_bad_output",
                "ctor_bad_power",
                "ctor_no_axes",
                "load_standard_polynomial",
                "load_insufficient",
                "load_insufficient_inverse",
                "load_unused_scales",
                "polytran_own_box",
                "polytran_forward_own_box",
                "polytran_no_box",
                "domain_unequal",
                "old_dump_forward_only",
                "refit_copy_inverse");
        assertEquals(new ArrayList<>(FUSED.keySet()), read);
    }
}
