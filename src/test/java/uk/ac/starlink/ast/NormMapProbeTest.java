package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * NormMap and UnitNormMap behaviour against C, from {@code probes/normmap_probe.c}.
 *
 * <p>NormMap: the values a NormMap of a SkyFrame, of a CmpFrame holding a SkyFrame and of a plain
 * Frame gives for longitudes outside 0 to 2&pi;, latitudes past a pole and points bad on one axis,
 * the same in both directions; its dump; its simplification alone (to a UnitMap for a plain Frame
 * only), between two other Mappings, next to its inverse, in a run of four and in parallel; its
 * split, rate and comparisons; and testnormmap.c's checks.
 *
 * <p>UnitNormMap: the unit vector and norm for its own centre, a point one ulp from it, a bad
 * coordinate and other points, with one, two and three axes, and the inverse for zero, bad and
 * other norms; its dump; its simplification next to ShiftMaps, WinMaps and other UnitNormMaps;
 * its comparisons; the constructor's error; and testunitnormmap.c's checks, every value printed.
 *
 * <p>Each case writes the lines the probe writes and compares them with C's exactly. C's output
 * comes from two builds of the library: {@code normmap_probe.json} from one with the compiler's
 * default flags, which contracts a multiply and an add into a fused multiply-add, and {@code
 * normmap_probe_nocontract.json} from one built with {@code -ffp-contract=off}. Java never fuses
 * them, so a row whose value the contraction changes is listed in {@code deferred/oracle-rows.txt}
 * (as {@code probes/normmap_probe/<case> <forward|inverse> <rows>}, counting the case's {@code fwd}
 * or {@code inv} lines from 0) and compared with the second build's value; {@link
 * #contractionRowsAreThoseListed} checks that the two builds differ in exactly those rows.
 */
class NormMapProbeTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final String PROBE = "normmap_probe";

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

    /** The case without the lines naming the C source of an error, which Java cannot give. */
    private static String withoutSource(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (!line.startsWith("!! ") && !line.isEmpty()) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /** The rows of {@code name} in direction {@code forward} that {@code oracle-rows.txt} lists. */
    private static Set<Integer> listedRows(String name, boolean forward) {
        String key = TransformOracleTest.sectionKey(ROWS_PREFIX + name, forward);
        TransformOracleTest.ExcusedRows rows =
                TransformOracleTest.committedOracleRows().get(key);
        return rows == null ? Collections.<Integer>emptySet() : rows.rows;
    }

    /**
     * The row each line of {@code text} is, as {@code fwd <row>} or {@code inv <row>}, the row being
     * the line's place among the case's lines of that direction, or empty for a line that is not a
     * transformed point.
     */
    private static List<String> rowKinds(String text) {
        List<String> out = new ArrayList<>();
        int nfwd = 0;
        int ninv = 0;
        for (String line : text.split("\n", -1)) {
            if (line.startsWith("fwd ")) {
                out.add("fwd " + nfwd++);
            } else if (line.startsWith("inv ")) {
                out.add("inv " + ninv++);
            } else {
                out.add("");
            }
        }
        return out;
    }

    /**
     * What C gives for case {@code name}: the default build's lines, with the unfused build's in
     * the rows {@code oracle-rows.txt} lists, which must differ between the two builds.
     */
    private static String expected(String name) {
        String[] fused = probeCase(FUSED, name).split("\n", -1);
        String[] unfused = probeCase(UNFUSED, name).split("\n", -1);
        assertEquals(fused.length, unfused.length, name);
        Set<Integer> fwd = listedRows(name, true);
        Set<Integer> inv = listedRows(name, false);
        List<String> kinds = rowKinds(probeCase(FUSED, name));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fused.length; i++) {
            String kind = kinds.get(i);
            boolean listed = kind.startsWith("fwd ")
                    ? fwd.contains(Integer.parseInt(kind.substring(4)))
                    : kind.startsWith("inv ") && inv.contains(Integer.parseInt(kind.substring(4)));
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

    /** The transformation of the points {@code in[coord][point]}, one line each. */
    private static String tran(Mapping m, boolean forward, double[]... in) {
        int npt = in[0].length;
        int nout = forward ? m.getNout() : m.getNin();
        double[][] out = m.tranP(npt, in.length, in, forward, nout);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < npt; i++) {
            sb.append(forward ? "fwd" : "inv");
            for (double[] c : in) {
                sb.append(' ').append(g(c[i]));
            }
            sb.append(" ->");
            for (double[] c : out) {
                sb.append(' ').append(g(c[i]));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String both(Mapping m, double[]... in) {
        return tran(m, true, in) + tran(m, false, in);
    }

    /** The class of the simplified Mapping, whether it is the Mapping itself, and its dump. */
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"}) // astSame compares the Objects.
    private static String simp(Mapping m) {
        Mapping s = m.simplify();
        return "-- simplified " + s.astClass() + " same " + flag(s == m) + "\n" + show(s);
    }

    /** The probe's {@code split}: the outputs and dump of the split, or the error. */
    private static String split(Mapping m, int... in) {
        int[] out = new int[m.getNout()];
        Mapping sm;
        try {
            sm = m.mapSplit(in, out);
        } catch (AstException e) {
            return error(e);
        }
        if (sm == null) {
            return "-- no split\n";
        }
        StringBuilder sb = new StringBuilder("-- outputs");
        for (int i = 0; i < sm.getNout(); i++) {
            sb.append(' ').append(out[i]);
        }
        return sb.append('\n').append(show(sm)).toString();
    }

    // ------------------------------------------------------------------
    // The two builds of C
    // ------------------------------------------------------------------

    /** The name {@link #rowKinds} gives the rows of an entry of kind {@code kind}. */
    private static String rowKind(String kind) {
        if ("forward".equals(kind)) {
            return "fwd";
        } else if ("inverse".equals(kind)) {
            return "inv";
        } else {
            return kind;
        }
    }

    /**
     * The rows in which the default and unfused builds of C differ are exactly those {@code
     * oracle-rows.txt} lists for this probe, so that each listed row is shown to depend on the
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
                    assertFalse(kinds.get(i).isEmpty(), name + ": a line that is not a row differs: " + fused[i]);
                    differing.add(name + " " + kinds.get(i));
                }
            }
        }
        Set<String> listed = new TreeSet<>();
        for (TransformOracleTest.ExcusedRows x :
                TransformOracleTest.committedOracleRows().values()) {
            if (x.relpath.startsWith(ROWS_PREFIX)) {
                for (int row : x.rows) {
                    listed.add(x.relpath.substring(ROWS_PREFIX.length()) + " " + rowKind(x.kind) + " " + row);
                }
            }
        }
        assertEquals(differing, listed);
        assertFalse(listed.isEmpty());
    }

    // ------------------------------------------------------------------
    // NormMap
    // ------------------------------------------------------------------

    private static final double PI = Math.acos(-1.0);

    private static NormMap permuted() {
        return NormMapTest.permutedCmpframeNormmap();
    }

    @Test
    void normalisesOnASkyFrame() {
        double[] lon = {3.0 * PI, -0.5, 7.0, 1.0, 1.0, -1.0, 0.5, 2.0 * PI, -7.5, 100.0, BAD, 1.0, BAD, 0.0, -2.0 * PI};
        double[] lat = {0.25, 0.3, 0.0, 2.0, -2.0, 1.7, 3.5, 0.0, -3.5, -100.0, 0.5, BAD, BAD, 0.0, -0.5 * PI};
        assertCase("nm_sky", both(new NormMap(new SkyFrame()), lon, lat));
    }

    @Test
    void normalisesOnACmpFrame() {
        double[][] in = {
            {2.0, -2.0, 1.6, BAD, 0.5, 3.5, BAD},
            {3.0e4, 5.0, BAD, 1.0, -1.0, 2.0, BAD},
            {1.0, 7.0, -1.0, 7.0, 7.0, -0.5, BAD}
        };
        assertCase("nm_cmp_permuted", both(permuted(), in));
        double[][] plain = {{5.0, -1.0, BAD, 1.0e10}, {7.0, -0.5, 7.0, -4.0}, {2.0, -2.0, BAD, 1.6}};
        assertCase("nm_cmp_plain", both(new NormMap(new CmpFrame(new Frame(1), new SkyFrame())), plain));
    }

    @Test
    void leavesAPlainFramesValues() {
        double[][] in = {{1.0e10, BAD, 7.0}, {-3.0, 2.0, BAD}};
        assertCase("nm_frame", both(new NormMap(new Frame(2)), in));
    }

    @Test
    void dumpsAsC() {
        NormMap nm = new NormMap(new SkyFrame());
        String text = show(nm);
        nm.invert();
        assertCase("nm_dump", text + show(nm));
    }

    @Test
    void simplifiesAsC() {
        assertCase("nm_simplify_frame", simp(new NormMap(new Frame(2))));
        assertCase("nm_simplify_cmpframe_of_frames", simp(new NormMap(new CmpFrame(new Frame(1), new Frame(1)))));
        assertCase("nm_simplify_sky", simp(new NormMap(new SkyFrame())));
        assertCase(
                "nm_simplify_between",
                simp(new CmpMap(
                        new CmpMap(new ZoomMap(2, 2.0), new NormMap(new SkyFrame()), true),
                        new ZoomMap(2, 0.5),
                        true)));
        assertCase(
                "nm_simplify_between_frames",
                simp(new CmpMap(
                        new CmpMap(new ZoomMap(2, 2.0), new NormMap(new Frame(2)), true), new ZoomMap(2, 0.5), true)));

        NormMap nm = new NormMap(new SkyFrame());
        Mapping inv = (Mapping) nm.copy();
        inv.invert();
        assertCase("nm_simplify_cancel", simp(new CmpMap(nm, inv, true)) + simp(new CmpMap(inv, nm, true)));

        SkyFrame gal = new SkyFrame();
        gal.setSystem("Galactic");
        NormMap nm2 = new NormMap(gal);
        nm2.invert();
        assertCase("nm_simplify_unequal", simp(new CmpMap(new NormMap(new SkyFrame()), nm2, true)));

        NormMap m = permuted();
        assertCase(
                "nm_simplify_four",
                simp(new CmpMap(
                        new CmpMap(m, (Mapping) m.copy(), true), new CmpMap(m, (Mapping) m.copy(), true), true)));

        NormMap p = new NormMap(new SkyFrame());
        Mapping pinv = (Mapping) p.copy();
        pinv.invert();
        assertCase("nm_simplify_parallel", simp(new CmpMap(p, pinv, false)));
    }

    @Test
    void splitsAsC() {
        NormMap m = permuted();
        assertCase(
                "nm_split",
                split(m, 1, 3)
                        + split(m, 3, 1)
                        + split(m, 2)
                        + split(m, 1, 2, 3)
                        + split(m, 2, 1, 3)
                        + split(m, 4)
                        + split(m, 1, 1));
    }

    @Test
    void ratesAsC() {
        NormMap m = permuted();
        double[] at = {2.0, 3.0e4, 1.0};
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 3; i++) {
            for (int j = 1; j <= 3; j++) {
                sb.append("rate ")
                        .append(i)
                        .append(' ')
                        .append(j)
                        .append(' ')
                        .append(g(m.rate(at, i, j)))
                        .append('\n');
            }
        }
        assertCase("nm_rate", sb.toString());
    }

    @Test
    void comparesAsC() {
        NormMap nm = new NormMap(new SkyFrame());
        NormMap same = new NormMap(new SkyFrame());
        Mapping inv = (Mapping) nm.copy();
        inv.invert();
        NormMap flat = new NormMap(new Frame(2));
        SkyFrame galFrame = new SkyFrame();
        galFrame.setSystem("Galactic");
        NormMap gal = new NormMap(galFrame);
        String got = "same " + flag(nm.astEqual(same)) + "\ncopy " + flag(nm.astEqual(nm.copy())) + "\ninverted "
                + flag(nm.astEqual(inv)) + "\nplain frame " + flag(nm.astEqual(flat)) + "\ngalactic "
                + flag(nm.astEqual(gal)) + "\nunitmap " + flag(flat.astEqual(new UnitMap(2))) + "\n";
        assertCase("nm_equal", got);
    }

    @Test
    void testnormmapAsC() {
        NormMap m = permuted();
        List<String> got = new ArrayList<>();
        got.add("Nin " + m.getNin() + " Nout " + m.getNout() + " TranForward " + flag(m.getTranForward())
                + " TranInverse " + flag(m.getTranInverse()));
        Mapping m2 = (Mapping) m.copy();
        m2.invert();
        got.add("cancel " + new CmpMap(m, m2, true).simplify().astClass());
        double[][] bt = m.tranP(1, 3, new double[][] {{2.0}, {3.0e4}, {1.0}}, true, 3);
        got.add("tran " + g(bt[0][0]) + " " + g(bt[1][0]) + " " + g(bt[2][0]));
        Mapping four =
                new CmpMap(new CmpMap(m, (Mapping) m.copy(), true), new CmpMap(m, (Mapping) m.copy(), true), true);
        got.add("four " + four.simplify().astClass());
        got.add("frame " + new NormMap(new Frame(2)).simplify().astClass());
        assertCase("testnormmap", String.join("\n", got) + "\n");
    }

    // ------------------------------------------------------------------
    // UnitNormMap
    // ------------------------------------------------------------------

    @Test
    void twoAxesAsC() {
        double[][] fwd = {
            {1.0, Math.nextAfter(1.0, 2.0), 1.0, Math.nextAfter(1.0, 0.0), 5.0, BAD, 1.0, 1.0e300, -3.0, 1.0e-300},
            {-1.0, -1.0, Math.nextAfter(-1.0, -2.0), Math.nextAfter(-1.0, 0.0), 2.0, 2.0, BAD, -1.0e300, 2.0, -1.0}
        };
        double[][] inv = {
            {0.8, 0.6, 999.0, BAD, 0.6, BAD, 0.6, 0.6, 0.3, -0.7071067811865475},
            {0.6, 0.8, -42.0, 0.8, 0.8, BAD, BAD, 0.8, 0.4, -0.7071067811865475},
            {5.0, 0.0, 0.0, 5.0, BAD, 0.0, 0.0, -5.0, 1.0e300, 7.0710678118654755}
        };
        UnitNormMap m = new UnitNormMap(2, new double[] {1.0, -1.0});
        assertCase("unm_2d", tran(m, true, fwd) + tran(m, false, inv));
    }

    @Test
    void oneAxisAsC() {
        double[][] fwd = {{2.0, Math.nextAfter(2.0, 3.0), Math.nextAfter(2.0, 1.0), 5.0, -1.0, BAD, 1.0e308}};
        double[][] inv = {{1.0, -1.0, 5.0, BAD, 1.0, BAD, 0.5}, {3.0, 3.0, 0.0, 0.0, BAD, 3.0, 4.0}};
        UnitNormMap m = new UnitNormMap(1, new double[] {2.0});
        assertCase("unm_1d", tran(m, true, fwd) + tran(m, false, inv));
    }

    @Test
    void threeAxesAsC() {
        double[][] fwd = {
            {-1.0, Math.nextAfter(-1.0, 0.0), -22.0, BAD, 0.0, -1.0},
            {1.0, 1.0, 3.0, 1.0, 0.0, 1.0},
            {2.0, 2.0, 0.5, 2.0, 0.0, Math.nextAfter(2.0, 3.0)}
        };
        double[][] inv = {
            {0.6, 1.0, BAD, 0.1, -0.9538200416655874},
            {0.8, 0.0, 0.0, 0.2, 0.0908400039681512},
            {0.0, 0.0, 0.0, 0.3, -0.28614601249967625},
            {5.0, 0.0, 1.0, 1.0e-300, 22.01136070305997}
        };
        UnitNormMap m = new UnitNormMap(3, new double[] {-1.0, 1.0, 2.0});
        assertCase("unm_3d", tran(m, true, fwd) + tran(m, false, inv));
    }

    /**
     * Fixture {@code neg_unitnormmap_inv_fwd_diffcentre}'s inverse at its zero sample: the inverse
     * of the second UnitNormMap lands on the centre of the first exactly only when its multiply-add
     * is not fused.
     */
    @Test
    void inverseThroughAnotherCentreAsC() {
        double[][] inv = {
            {-0.7071067811865475, 0.7071067811865475},
            {-0.7071067811865475, 0.7071067811865475},
            {7.0710678118654755, 1414206.4913052833}
        };
        UnitNormMap a = new UnitNormMap(2, new double[] {0.0, 1.0});
        a.invert();
        UnitNormMap b = new UnitNormMap(2, new double[] {5.0, 6.0});
        assertCase("unm_inv_fwd_diffcentre", tran(new CmpMap(a, b, true), false, inv));
        assertCase("unm_inv_diffcentre_second", tran(b, false, inv));
    }

    @Test
    void unitNormMapDumpsAsC() {
        UnitNormMap m = new UnitNormMap(3, new double[] {1.5, -2.0, 0.0});
        String text = show(m);
        m.invert();
        assertCase("unm_dump", text + show(m));
    }

    @Test
    void unitNormMapSimplifiesAsC() {
        double[] sh = {3.0, -1.0};
        double[] zero = {0.0, 0.0};
        double[] one = {1.0, 1.0};
        UnitNormMap u1 = new UnitNormMap(2, new double[] {1.0, 2.0});
        Mapping u1i = (Mapping) u1.copy();
        u1i.invert();
        UnitNormMap u2 = new UnitNormMap(2, new double[] {4.0, 6.0});
        Mapping u2i = (Mapping) u2.copy();
        u2i.invert();
        ShiftMap shift = new ShiftMap(sh);
        Mapping shifti = (Mapping) shift.copy();
        shifti.invert();
        WinMap win1 = new WinMap(2, zero, one, sh, new double[] {4.0, 0.0});
        WinMap win2 = new WinMap(2, zero, one, sh, new double[] {5.0, 0.0});
        Mapping win1i = (Mapping) win1.copy();
        win1i.invert();
        assertCase("unm_simplify_shift_fwd", simp(new CmpMap(shift, u2, true)));
        assertCase("unm_simplify_shift_inverted_fwd", simp(new CmpMap(shifti, u2, true)));
        assertCase("unm_simplify_fwd_shift", simp(new CmpMap(u1, new ShiftMap(new double[] {1.0, 2.0, 3.0}), true)));
        assertCase("unm_simplify_inv_shift", simp(new CmpMap(u1i, shift, true)));
        assertCase("unm_simplify_inv_shift_inverted", simp(new CmpMap(u1i, shifti, true)));
        assertCase("unm_simplify_win_fwd", simp(new CmpMap(win1, u1, true)));
        assertCase("unm_simplify_win_inverted_fwd", simp(new CmpMap(win1i, u1, true)));
        assertCase("unm_simplify_win_nonunit_fwd", simp(new CmpMap(win2, u1, true)));
        assertCase("unm_simplify_inv_win", simp(new CmpMap(u1i, win1, true)));
        assertCase("unm_simplify_inv_win_nonunit", simp(new CmpMap(u1i, win2, true)));
        assertCase("unm_simplify_fwd_inv_same", simp(new CmpMap(u1, u1i, true)));
        assertCase("unm_simplify_inv_fwd_same", simp(new CmpMap(u1i, u1, true)));
        assertCase("unm_simplify_fwd_inv_diff", simp(new CmpMap(u1, u2i, true)));
        assertCase("unm_simplify_inv_fwd_diff", simp(new CmpMap(u1i, u2, true)));
        assertCase("unm_simplify_parallel", simp(new CmpMap(u1, u1i, false)));
        assertCase(
                "unm_simplify_shift_zoom_unm",
                simp(new CmpMap(new CmpMap(new ZoomMap(2, 3.0), shift, true), u1, true)));
        assertCase("unm_simplify_unm_later_pair", simp(new CmpMap(new CmpMap(u1, new UnitMap(3), true), u1i, true)));

        // unitnormmap.c's MakeMergedMap compares with its own EQUAL macro, 1.0E9 epsilons.
        UnitNormMap u3i = new UnitNormMap(2, new double[] {1.0, 2.0 + 2.0e-7});
        u3i.invert();
        assertCase("unm_simplify_near_centres", simp(new CmpMap(u1, u3i, true)));
        WinMap win3 = new WinMap(2, zero, one, sh, new double[] {3.0 + 1.00000001, -1.0 + 1.00000001});
        assertCase("unm_simplify_win_near_unit", simp(new CmpMap(win3, u1, true)));
    }

    @Test
    void unitNormMapComparesAsC() {
        UnitNormMap a = new UnitNormMap(2, new double[] {1.0, 2.0});
        Mapping ai = (Mapping) a.copy();
        ai.invert();
        String got = "same " + flag(a.astEqual(new UnitNormMap(2, new double[] {1.0, 2.0}))) + "\ncentre "
                + flag(a.astEqual(new UnitNormMap(2, new double[] {1.0, 3.0}))) + "\ndimension "
                + flag(a.astEqual(new UnitNormMap(3, new double[] {1.0, 2.0, 0.0}))) + "\ninverted "
                + flag(a.astEqual(ai)) + "\nboth inverted " + flag(ai.astEqual(ai.copy())) + "\none ulp "
                + flag(a.astEqual(new UnitNormMap(2, new double[] {1.0, Math.nextAfter(2.0, 3.0)}))) + "\n";
        assertCase("unm_equal", got);
    }

    @Test
    void aUnitNormMapNeedsAnAxisAsC() {
        AstException e = assertThrows(AstException.class, () -> new UnitNormMap(0, new double[] {0.0}));
        assertCase("unm_error_no_axes", error(e));
    }

    /** testunitnormmap.c's {@code differ}. */
    private static boolean differ(double aa, double bb) {
        double diff = Math.abs(aa - bb);
        double tol = Math.abs(0.5 * (aa + bb)) * 1.0e-14;
        if (tol < 1.0e-14) {
            tol = 1.0e-14;
        }
        return diff > tol;
    }

    /** testunitnormmap.c's {@code checkroundtrip}. */
    private static int roundtrip(Mapping map, double[] pos) {
        int good = 1;
        int nin = map.getNin();
        int nout = map.getNout();
        double[][] p = new double[nin][1];
        for (int i = 0; i < nin; i++) {
            p[i][0] = pos[i];
        }
        double[][] out = map.tranP(1, nin, p, true, nout);
        double[][] in = map.tranP(1, nout, out, false, nin);
        for (int i = 0; i < nin; i++) {
            if (differ(in[i][0], pos[i])) {
                good = 0;
            }
        }
        Mapping mapinv = (Mapping) map.copy();
        mapinv.invert();
        in = new CmpMap(map, mapinv, true).tranP(1, nin, p, true, nin);
        for (int i = 0; i < nin; i++) {
            if (differ(in[i][0], pos[i])) {
                good = 0;
            }
        }
        return good;
    }

    @Test
    void testunitnormmapAsC() {
        double[] centre = {-1.0, 1.0, 2.0};
        double[] frompos = {-22.0, 3.0, 0.5};
        List<String> got = new ArrayList<>();
        for (int nin = 1; nin <= 3; nin++) {
            UnitNormMap map = new UnitNormMap(nin, centre);
            got.add("nin " + nin + " Nin " + map.getNin() + " Nout " + map.getNout() + " IsLinear "
                    + flag(map.isLinear()));
            got.add("roundtrip " + roundtrip(map, frompos) + " centre " + roundtrip(map, centre));
            Mapping invmap = (Mapping) map.copy();
            invmap.invert();
            Mapping smap = new CmpMap(map, invmap, true).simplify();
            got.add("fwd inv " + smap.astClass() + " " + smap.getNin());
            smap = new CmpMap(invmap, map, true).simplify();
            got.add("inv fwd " + smap.astClass() + " " + smap.getNin());
            double[][] p = new double[nin][1];
            for (int i = 0; i < nin; i++) {
                p[i][0] = frompos[i];
            }
            double[][] topos = map.tranP(1, nin, p, true, nin + 1);
            String tran = "tran";
            for (int i = 0; i <= nin; i++) {
                tran = tran.concat(" ").concat(g(topos[i][0]));
            }
            got.add(tran);
        }
        assertCase("testunitnormmap", String.join("\n", got) + "\n");
    }

    @Test
    void testsimplifyAsC() {
        double[] centre1 = {2.0, -1.0, 0.0};
        double[] centre2 = {-1.0, 6.0, 4.0};
        double[] shift = {3.0, 7.0, -9.0};
        double[] zeros = {0.0, 0.0, 0.0};
        double[] ones = {1.0, 1.0, 1.0};
        double[][] testpoints = {{1.0, 3.0, -5.0}, {2.0, 3.0, 99.0}, {-6.0, -5.0, -7.0}, {30.0, 21.0, 37.0}};
        UnitNormMap unm1 = new UnitNormMap(3, centre1);
        Mapping unm1inv = (Mapping) unm1.copy();
        unm1inv.setInvert(true);
        UnitNormMap unm2 = new UnitNormMap(3, centre2);
        Mapping unm2inv = (Mapping) unm2.copy();
        unm2inv.setInvert(true);
        ShiftMap shiftmap = new ShiftMap(shift);
        double[] a = new double[3];
        for (int i = 0; i < 3; i++) {
            a[i] = ones[i] + shift[i];
        }
        WinMap winmap1 = new WinMap(3, zeros, shift, ones, a);
        for (int i = 0; i < 3; i++) {
            a[i] = 2 * ones[i] + shift[i];
        }
        WinMap winmap2 = new WinMap(3, zeros, shift, ones, a);
        Mapping[][] pairs = {
            {unm1, unm2inv},
            {shiftmap, unm2},
            {winmap1, unm1},
            {winmap2, unm1},
            {unm1inv, shiftmap},
            {unm1inv, winmap1},
            {unm1inv, winmap2}
        };
        for (int i = 0; i < pairs.length; i++) {
            CmpMap cmp = new CmpMap(pairs[i][0], pairs[i][1], true);
            Mapping s = cmp.simplify();
            int nin = cmp.getNin();
            double[][] in = new double[nin][];
            System.arraycopy(testpoints, 0, in, 0, nin);
            String got = "-- " + s.astClass() + " Nin " + nin + " " + s.getNin() + " Nout " + cmp.getNout() + " "
                    + s.getNout() + "\n" + tran(cmp, true, in) + "-- simplified\n" + tran(s, true, in);
            assertCase("testsimplify_" + i, got);
        }
    }
}
