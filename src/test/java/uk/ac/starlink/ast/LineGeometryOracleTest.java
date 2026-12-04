package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The line methods ({@code lineDef}, {@code lineOffset}, {@code lineCrossing}, {@code
 * lineContains}) and {@code frameGrid}, checked against the C library on a plain Frame and on a
 * SkyFrame, where lines are great circles, and the check that a line is used only with the Frame
 * that made it: a translation of Rust {@code tests/test_line_geometry.rs}. The expected values are
 * {@code oracle/line_geometry.json}, converted from the Rust repository's {@code
 * tests/line_geometry_oracle/cases.rs}, which {@code tools/oracle_fixtures/line_geometry_probe.c}
 * captured from the C library. That probe, built against the C library at {@code 51123135} with
 * {@code -ffp-contract=off}, prints the table unchanged, every row included.
 *
 * <p>A plain Frame's lines use only arithmetic and a square root, which give the same bits on
 * every platform, so its values are compared exactly. A SkyFrame's go through {@code sin}, {@code
 * cos}, {@code acos} and {@code atan2}, each within 2 ulp of the true value in {@code
 * java.lang.Math} and in the C library; {@code FrameLineTest} works out from that how far Java's
 * points, crossings and distances on such lines may be from C's, at most {@code 5e-13} for a point
 * and {@code 7.7e-7} for the distance to a crossing at the start of a line, where {@code acos}
 * amplifies its argument's error to its square root. That bound allows for a point's longitude
 * being amplified up to 220 times by its nearness to a pole; the largest amplification here, of an
 * offset point and of a crossing near the pole on the line over it, is 200. The lines here are of
 * the same kinds (across RA 0, over a pole, of zero length), so a SkyFrame value must be within
 * {@link #SKY_TOL}, and a distance to a crossing within {@link #SKY_DIST_TOL}, of C's. The three
 * crossings at a pole or on the 180 degree meridian, where the longitude is not a continuous
 * function of the position, are of lines along a meridian, whose vectors have components that are
 * exactly zero, so that the longitude is the same on every platform. A bad value must be bad in
 * both. Every value matches C's exactly on macOS AArch64.
 */
class LineGeometryOracleTest {

    private static final JsonNode DATA = ProbeData.load("line_geometry");

    /** The tolerance for a SkyFrame's points (see the class description). */
    private static final double SKY_TOL = 1e-12;

    /** The tolerance for a SkyFrame's distance along a line to a crossing (see the class description). */
    private static final double SKY_DIST_TOL = 1e-6;

    private static final double BAD = AstObject.AST__BAD;

    /** The Frame a probe case id names, made as the probe makes it. */
    private static Frame frame(String id) {
        switch (id) {
            case "basic":
                return new Frame(2);
            case "sky":
                return new SkyFrame();
            case "sky_perm":
                SkyFrame f = new SkyFrame();
                f.permAxes(new int[] {2, 1});
                return f;
            case "cmp":
                return new CmpFrame(new SkyFrame(), new Frame(1));
            default:
                throw new IllegalArgumentException("unknown frame id " + id);
        }
    }

    private static double[] point(JsonNode n) {
        double[] p = new double[n.size()];
        for (int i = 0; i < p.length; i++) {
            p[i] = ProbeData.toDouble(n.get(i));
        }
        return p;
    }

    /** The line of segment {@code seg} in {@code f}, or null if C's {@code astLineDef} makes none. */
    private static Frame.LineDef line(Frame f, int seg) {
        JsonNode s = DATA.get("SEGMENTS").get(seg);
        return f.lineDef(point(s.get(0)), point(s.get(1)));
    }

    /** Whether {@code got} matches C's {@code want}: exactly in a plain Frame, within {@code tol} on the sky. */
    private static boolean matches(double got, double want, boolean sky, double tol) {
        return got == want || (sky && got != BAD && want != BAD && Math.abs(got - want) <= tol);
    }

    @Test
    void lineDefMatchesTheCLibrary() {
        for (JsonNode c : DATA.get("LINE_DEF_CASES")) {
            String id = c.get(0).asText();
            int seg = c.get(1).asInt();
            assertEquals(c.get(2).asBoolean(), line(frame(id), seg) != null, id + " segment " + seg);
        }
    }

    @Test
    void lineOffsetMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("LINE_OFFSET_CASES")) {
            String id = c.get(0).asText();
            int seg = c.get(1).asInt();
            double par = ProbeData.toDouble(c.get(2));
            double prp = ProbeData.toDouble(c.get(3));
            double[] want = point(c.get(4));
            Frame f = frame(id);
            double[] got = new double[2];
            f.lineOffset(line(f, seg), par, prp, got);
            boolean sky = !"basic".equals(id);
            if (!matches(got[0], want[0], sky, SKY_TOL) || !matches(got[1], want[1], sky, SKY_TOL)) {
                failures.add(id + " segment " + seg + " (" + par + ", " + prp + "): got " + Arrays.toString(got)
                        + ", C gives " + Arrays.toString(want));
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void lineContainsMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("LINE_CONTAINS_CASES")) {
            String id = c.get(0).asText();
            int seg = c.get(1).asInt();
            double[] p = point(c.get(2));
            boolean want = c.get(3).asBoolean();
            Frame f = frame(id);
            boolean got = f.lineContains(line(f, seg), 0, p);
            if (got != want) {
                failures.add(id + " segment " + seg + " " + Arrays.toString(p) + ": got " + got + ", C gives " + want);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void lineCrossingMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("LINE_CROSSING_CASES")) {
            String id = c.get(0).asText();
            int s1 = c.get(1).asInt();
            int s2 = c.get(2).asInt();
            boolean want = c.get(3).asBoolean();
            double[] wantCross = point(c.get(4));
            double wantDist = ProbeData.toDouble(c.get(5));
            Frame f = frame(id);
            double[] cross = new double[5];
            double[] dist = new double[1];
            boolean got = f.lineCrossing(line(f, s1), line(f, s2), cross, dist);
            boolean sky = !"basic".equals(id);
            if (got != want
                    || !matches(cross[0], wantCross[0], sky, SKY_TOL)
                    || !matches(cross[1], wantCross[1], sky, SKY_TOL)
                    || !matches(dist[0], wantDist, sky, SKY_DIST_TOL)) {
                failures.add(id + " " + s1 + " x " + s2 + ": got (" + got + ", " + cross[0] + ", " + cross[1] + ", "
                        + dist[0] + "), C gives (" + want + ", " + Arrays.toString(wantCross) + ", " + wantDist
                        + ")");
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void frameGridMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("FRAME_GRID_CASES")) {
            String id = c.get(0).asText();
            int size = c.get(1).asInt();
            double[] lbnd = point(c.get(2));
            double[] ubnd = point(c.get(3));
            JsonNode want = c.get(4);
            double[][] got = frame(id).frameGrid(size, lbnd, ubnd);
            boolean sky = !"basic".equals(id);
            boolean same = got[0].length == want.size();
            for (int ip = 0; same && ip < want.size(); ip++) {
                double[] w = point(want.get(ip));
                same = w.length == got.length;
                for (int ic = 0; same && ic < w.length; ic++) {
                    same = matches(got[ic][ip], w[ic], sky, SKY_TOL);
                }
            }
            if (!same) {
                failures.add(id + " size " + size + ": got " + Arrays.deepToString(got) + ", C gives " + want);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void aPlainFrameRefusesASkyLine() {
        Frame sky = frame("sky");
        Frame planar = frame("basic");
        Frame.LineDef l = line(sky, 0);
        Frame.LineDef p = line(planar, 6);
        AstException e = assertThrows(AstException.class, () -> planar.lineContains(l, 0, new double[] {0.5, 0.0}));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertTrue(
                e.getMsgText()
                        .contains("astLineContains(Frame): The supplied line does not relate to the supplied Frame"),
                e.getMsgText());
        e = assertThrows(AstException.class, () -> planar.lineCrossing(l, p, null, null));
        assertTrue(e.getMsgText().contains("First supplied line does not relate"), e.getMsgText());
        e = assertThrows(AstException.class, () -> planar.lineCrossing(p, l, null, null));
        assertTrue(e.getMsgText().contains("Second supplied line does not relate"), e.getMsgText());
    }

    @Test
    void aSkyFrameRefusesAPlanarLine() {
        Frame sky = frame("sky");
        Frame planar = frame("basic");
        Frame.LineDef l = line(planar, 0);
        AstException e = assertThrows(AstException.class, () -> sky.lineContains(l, 0, new double[] {0.5, 0.0}));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertTrue(
                e.getMsgText()
                        .contains("astLineContains(SkyFrame): The supplied line does not relate to the supplied"
                                + " SkyFrame"),
                e.getMsgText());
        Frame.LineDef s = line(sky, 6);
        assertEquals(
                AstException.AST__INTER,
                assertThrows(AstException.class, () -> sky.lineCrossing(l, s, null, null))
                        .getStatus());
        assertEquals(
                AstException.AST__INTER,
                assertThrows(AstException.class, () -> sky.lineCrossing(s, l, null, null))
                        .getStatus());
        assertEquals(
                AstException.AST__INTER,
                assertThrows(AstException.class, () -> sky.lineOffset(l, 0.1, 0.0, new double[2]))
                        .getStatus());
    }
}
