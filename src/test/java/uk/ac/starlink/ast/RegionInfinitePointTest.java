package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.RegionProbeText.bounded;
import static uk.ac.starlink.ast.RegionProbeText.bounds;
import static uk.ac.starlink.ast.RegionProbeText.check;
import static uk.ac.starlink.ast.RegionProbeText.points;
import static uk.ac.starlink.ast.RegionProbeText.tran;

import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Which positions with an infinite value each class of Region holds, closed, open and negated, and
 * Intervals and PointLists given an infinite value, against {@code
 * probes/region_infinite_point_probe.c}: C tests a coordinate for {@code AST__BAD} alone, so an
 * infinite one is a position.
 */
class RegionInfinitePointTest {

    /** The cases of {@code probes/region_infinite_point_probe.c}. */
    private static final Map<String, String> PROBE = ProbeOutput.load("region_infinite_point_probe");

    private static final double INF = Double.POSITIVE_INFINITY;
    private static final double BAD = AstObject.AST__BAD;

    /** The probe's test points, axis by axis. */
    private static final double[][] TEST = {
        {0.5, INF, -INF, 0.5, 0.5, INF, -INF, INF, 5.0, INF, BAD, INF, 0.25},
        {0.5, 0.5, 0.5, INF, -INF, INF, -INF, -INF, INF, 5.0, INF, BAD, 0.25},
        {0.5, 0.5, 0.5, 0.5, 0.5, INF, 0.5, 0.5, 0.5, -INF, 0.5, 0.5, INF}
    };

    private static String tranTest(Region r) {
        int nc = r.getNaxes();
        double[] pts = new double[nc * TEST[0].length];
        for (int i = 0; i < TEST[0].length; i++) {
            for (int j = 0; j < nc; j++) {
                pts[i * nc + j] = TEST[j][i];
            }
        }
        return tran(r, nc, pts);
    }

    private static void checkCases(String name, Region r) {
        StringBuilder sb = new StringBuilder(tranTest(r));
        r.setClosed(false);
        sb.append(tranTest(r));
        r.negate();
        r.setClosed(true);
        sb.append(tranTest(r));
        r.setClosed(false);
        sb.append(tranTest(r));
        r.negate();
        r.setClosed(true);
        check(PROBE, name, sb.toString());
    }

    private static void checkAttr(String name, Region r) {
        checkCases(name, r);
        check(PROBE, name + "_attr", bounded(r) + bounds(r) + points(r));
    }

    private static double[] v(double... values) {
        return values;
    }

    private static Box box() {
        return new Box(new Frame(2), 1, v(0.0, 0.0), v(1.0, 1.0), null);
    }

    private static Circle circle(Frame frame) {
        return new Circle(frame, 1, v(0.0, 0.0), v(1.0), null);
    }

    private static Polygon polygon(Frame frame) {
        return new Polygon(frame, 3, v(0.0, 2.0, 0.0), v(0.0, 0.0, 2.0), null);
    }

    private static Interval interval(double[] lbnd, double[] ubnd) {
        return new Interval(new Frame(lbnd.length), lbnd, ubnd, null);
    }

    @Test
    void anInfinitePositionIsHeldAsInC() {
        checkCases("box", box());
        checkCases("circle", circle(new Frame(2)));
        checkCases("ellipse", new Ellipse(new Frame(2), 0, v(0.0, 0.0), v(2.0, 0.0), v(0.0, 1.0), null));
        checkCases("polygon", polygon(new Frame(2)));
        checkCases("pointlist", new PointList(new Frame(2), 2, new double[][] {{0.5, 1.0}, {0.5, 2.0}}, null));
        checkCases("nullregion", new NullRegion(new Frame(2), null));
        checkCases("sky_circle", circle(new SkyFrame()));
        checkCases("sky_polygon", polygon(new SkyFrame()));
    }

    @Test
    void intervalsHoldAnInfinitePositionAsInC() {
        checkCases("interval", interval(v(0.0, 0.0), v(1.0, 1.0)));
        checkCases("interval_half", interval(v(0.0, BAD), v(BAD, 1.0)));
        checkCases("interval_excluded", interval(v(1.0, 0.0), v(0.0, 1.0)));
        checkCases("interval_none", interval(v(BAD, BAD), v(BAD, BAD)));
    }

    @Test
    void compoundRegionsHoldAnInfinitePositionAsInC() {
        Circle circle = circle(new Frame(2));
        checkCases("cmpregion_and", new CmpRegion(box(), circle, CmpRegion.AST__AND));
        checkCases("cmpregion_or", new CmpRegion(box(), circle, CmpRegion.AST__OR));
        checkCases("prism", new Prism(circle, interval(v(0.0), v(BAD))));
    }

    /** Only {@code AST__BAD} makes an axis of an Interval unbounded: an infinite limit is a limit. */
    @Test
    void anInfiniteValueOfAnIntervalOrPointListIsAValueAsInC() {
        checkAttr("interval_upper_inf", interval(v(0.0), v(INF)));
        checkAttr("interval_lower_inf", interval(v(-INF), v(1.0)));
        checkAttr("interval_all_inf", interval(v(-INF), v(INF)));
        checkAttr("interval_inf_and_missing", interval(v(0.0), v(BAD)));
        checkAttr("interval_missing_to_inf", interval(v(BAD), v(INF)));
        checkAttr("interval_two_axes", interval(v(0.0, 0.0), v(INF, 1.0)));
        checkAttr(
                "pointlist_inf",
                new PointList(new Frame(2), 3, new double[][] {{0.5, INF, 0.5}, {0.5, 0.5, -INF}}, null));
    }

    /**
     * An angle outside an interval that a whole turn does not change, infinite or too large, is not
     * in it. C's
     * {@code AxisIn} (skyaxis.c) never returns for one, so a Box or Interval in a SkyFrame has no
     * answer from C.
     */
    @Test
    void anAngleThatATurnDoesNotChangeIsInNoInterval() {
        SkyAxis axis = new SkyAxis();
        Box box = new Box(new SkyFrame(), 1, v(0.0, 0.0), v(1.0, 1.0), null);
        for (double val : new double[] {INF, -INF, 1.0e300, -1.0e300}) {
            for (boolean closed : new boolean[] {true, false}) {
                assertFalse(axis.axisIn(0.0, 1.0, val, closed), val + " closed=" + closed);
            }
            assertFalse(box.pointInRegion(v(val, 0.5)), "Box, " + val);
        }
        assertTrue(axis.axisIn(0.0, 1.0, 0.5 - 4.0 * Math.PI, true));
        // C returns where no turn is needed.
        assertTrue(axis.axisIn(-Double.MAX_VALUE, Double.MAX_VALUE, 1.0e300, true));
        assertTrue(axis.axisIn(-Double.MAX_VALUE, Double.MAX_VALUE, -1.0e300, false));
        assertTrue(axis.axisIn(0.0, 1.0, 0.5 + 4.0 * Math.PI, false));
    }
}
