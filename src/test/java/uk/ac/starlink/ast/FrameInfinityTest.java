package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Frame geometry with an infinite coordinate, which the C library takes to be a number, as it tests
 * a coordinate only for being {@code AST__BAD}: a translation of Rust {@code
 * tests/test_frame_infinity.rs}, with C's values from {@code probes/frame_checks_probe.c}, cases
 * {@code infinity_frame}, {@code infinity_sky} and {@code infinity_cmp}. A result that C computes
 * as NaN from infinities is NaN here too.
 *
 * <p>Divergence from the Rust: C's values are printed with {@code %.17g}, not {@code %g}, so a
 * finite value is compared to the bound below rather than to six significant figures.
 *
 * <p>A finite value of a plain Frame or a CmpFrame is {@code cos(0.5)}, or is exact; {@code cos} is
 * within 1 ulp of the true value in {@code java.lang.Math} and in C's library, so they differ by at
 * most 2 ulp. The one finite value of a SkyFrame, the latitude {@code astOffset2} reaches, comes
 * from a handful of {@code sin}, {@code cos}, {@code asin} and {@code atan2} results, each within
 * 2 ulp in either library and combined without cancellation, so differs by at most about 10 ulp.
 * Both are within a relative tolerance of {@code 1e-14}.
 */
class FrameInfinityTest {

    private static final double INF = Double.POSITIVE_INFINITY;

    private static final double REL_TOL = 1.0e-14;

    private static final Map<String, String> PROBE = ProbeOutput.load("frame_checks_probe");

    /** The probe's case {@code name}, each line's label mapped to its values. */
    private static Map<String, double[]> probeCase(String name) {
        String text = PROBE.get(name);
        assertNotNull(text, "no probe case " + name);
        Map<String, double[]> m = new LinkedHashMap<>();
        for (String line : text.split("\n", -1)) {
            if (line.isEmpty()) {
                continue;
            }
            String[] w = line.trim().split(" +", -1);
            double[] v = new double[w.length - 1];
            for (int i = 1; i < w.length; i++) {
                v[i - 1] = parse(w[i]);
            }
            m.put(w[0], v);
        }
        return m;
    }

    private static double parse(String word) {
        switch (word) {
            case "inf":
                return INF;
            case "-inf":
                return -INF;
            case "nan":
            case "-nan":
                return Double.NaN;
            default:
                return Double.parseDouble(word);
        }
    }

    /** Whether {@code got} is C's {@code want}: both NaN, equal, or finite and within the tolerance. */
    private static boolean same(double got, double want) {
        if (Double.isNaN(want)) {
            return Double.isNaN(got);
        }
        return got == want
                || (Double.isFinite(want)
                        && want != AstObject.AST__BAD
                        && Math.abs(got - want) <= REL_TOL * Math.abs(want));
    }

    private static double[] cat(double[] p, double... more) {
        double[] r = new double[p.length + more.length];
        System.arraycopy(p, 0, r, 0, p.length);
        System.arraycopy(more, 0, r, p.length, more.length);
        return r;
    }

    /** The results of the probe's operations on {@code frame}, by the probe's labels. */
    private static Map<String, double[]> geometry(Frame frame) {
        double[] a = {0.0, 0.0};
        double[] b = {INF, 0.0};
        double[] c = {0.0, 1.0};
        double[] d = {1.0, 0.0};
        Map<String, double[]> m = new LinkedHashMap<>();
        m.put("distance_a_b", new double[] {frame.distance(a, b)});
        m.put("distance_b_b", new double[] {frame.distance(b, b)});
        m.put("angle", new double[] {frame.angle(c, a, b)});
        m.put("axangle", new double[] {frame.axAngle(a, b, 1)});
        m.put("axdistance", new double[] {frame.axDistance(1, 0.0, INF)});
        m.put("axoffset_0_inf", new double[] {frame.axOffset(1, 0.0, INF)});
        m.put("axoffset_inf_1", new double[] {frame.axOffset(1, INF, 1.0)});
        m.put("offset_a_b", frame.offset(a, b, 1.0));
        m.put("offset_a_d", frame.offset(a, d, INF));
        double[] p = new double[2];
        double ang = frame.offset2(a, 0.5, INF, p);
        m.put("offset2_a", cat(p, ang));
        p = new double[2];
        ang = frame.offset2(b, 0.5, 1.0, p);
        m.put("offset2_b", cat(p, ang));
        double[] p4 = new double[2];
        double[] r = frame.resolve(a, d, new double[] {INF, 1.0}, p4);
        m.put("resolve", cat(p4, r));
        double[] n = {INF, 0.5};
        frame.norm(n);
        m.put("norm", n);
        m.put("intersect", frame.intersect(a, b, new double[] {0.5, -1.0}, new double[] {0.5, 1.0}));
        return m;
    }

    private static void check(String name, Frame frame) {
        Map<String, double[]> want = probeCase(name);
        Map<String, double[]> got = geometry(frame);
        assertEquals(want.keySet(), got.keySet(), name);
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, double[]> e : want.entrySet()) {
            double[] g = got.get(e.getKey());
            double[] w = e.getValue();
            boolean ok = g.length == w.length;
            for (int i = 0; ok && i < w.length; i++) {
                ok = same(g[i], w[i]);
            }
            if (!ok) {
                wrong.add(e.getKey() + ": got " + Arrays.toString(g) + ", C gives " + Arrays.toString(w));
            }
        }
        assertTrue(wrong.isEmpty(), name + ": " + String.join("; ", wrong));
    }

    @Test
    void plainFrame() {
        check("infinity_frame", new Frame(2));
    }

    @Test
    void skyFrame() {
        check("infinity_sky", new SkyFrame());
    }

    @Test
    void cmpFrame() {
        check("infinity_cmp", new CmpFrame(new Frame(1), new Frame(1)));
    }
}
