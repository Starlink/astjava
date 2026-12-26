package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_trace.rs}: the boundary positions and the split of
 * Regions against C (region.c {@code RegTrace} and {@code RegSplit}; the {@code RegTrace} of
 * box.c, circle.c, ellipse.c, interval.c and polygon.c; cmpregion.c {@code RegTrace}, {@code
 * SetBreakInfo} and {@code RegSplit}), the methods a Plot uses to draw the outline of a Region
 * ({@code oracle/region_trace.json}, from {@code region_trace_probe}).
 */
class RegionTraceTest {

    private static final JsonNode DATA = ProbeData.load("region_trace");
    private static final double BAD = AstObject.AST__BAD;
    private static final double[] DIST_UP = doubles(DATA.get("DIST_UP"));
    private static final double[] DIST_MIXED = doubles(DATA.get("DIST_MIXED"));
    private static final double[] DIST_NAN = doubles(DATA.get("DIST_NAN"));

    private static double[] doubles(JsonNode node) {
        double[] out = new double[node.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ProbeData.toDouble(node.get(i));
        }
        return out;
    }

    private static Frame frame(int naxes) {
        return new Frame(naxes);
    }

    private static SkyFrame sky() {
        SkyFrame f = new SkyFrame();
        f.setSystem("ICRS");
        return f;
    }

    private static Region gal(Region reg) {
        reg.set("System=Galactic");
        return reg;
    }

    private static Region negated(String id) {
        Region reg = makeRegion(id);
        reg.negate();
        return reg;
    }

    private static Region cmp(String a, String b, int oper) {
        return new CmpRegion(makeRegion(a), makeRegion(b), oper);
    }

    private static Region bx(Frame f, double[] p1, double[] p2) {
        return new Box(f, 1, p1, p2, null);
    }

    private static Region circle(Frame f, double[] c, double r) {
        return new Circle(f, 1, c, new double[] {r}, null);
    }

    private static Region ellipse(Frame f, double[] c, double[] ab, double angle) {
        return new Ellipse(f, 1, c, ab, new double[] {angle}, null);
    }

    private static Region interval(Frame f, double[] lo, double[] hi) {
        return new Interval(f, lo, hi, null);
    }

    private static Region polygon(Frame f, double[] xs, double[] ys) {
        return new Polygon(f, xs.length, xs, ys, null);
    }

    /** The Region the probe builds for {@code id}. */
    private static Region makeRegion(String id) {
        switch (id) {
            case "moc_cell":
                return MocTest.mocOf("3/25");
            case "moc_block":
                return MocTest.mocOf("4/96-111");
            case "moc_two":
                return MocTest.mocOf("3/25 3/600");
            case "moc_mixed":
                return MocTest.mocOf("2/6 3/28-29");
            case "moc_diag":
                return MocTest.mocOf("4/0 4/3");
            case "moc_empty":
                return new Moc();
            case "moc_gal":
                return gal(makeRegion("moc_block"));
            case "moc_hole":
                return MocTest.mocOf("3/0-2,4-5,7-8,10-11,13-15");
            case "moc_hole_corner":
                return MocTest.mocOf("3/1-2,4-15");
            case "moc_touch":
                return MocTest.mocOf("3/0-3,12-15");
            case "moc_big":
                return MocTest.mocOf("4/0-2,4-15,17,19-63");
            case "box2d":
                return bx(frame(2), new double[] {0.0, 0.0}, new double[] {2.0, 1.0});
            case "box_sky":
                return bx(sky(), new double[] {0.1, 0.2}, new double[] {0.4, 0.5});
            case "box_sky_gal":
                return gal(makeRegion("box_sky"));
            case "box3d":
                return bx(frame(3), new double[] {0.0, 0.0, 0.0}, new double[] {1.0, 1.0, 1.0});
            case "box_neg":
                return negated("box2d");
            case "circle2d":
                return circle(frame(2), new double[] {1.0, 2.0}, 0.5);
            case "circle_sky":
                return circle(sky(), new double[] {1.0, 0.5}, 0.1);
            case "circle_sky_gal":
                return gal(makeRegion("circle_sky"));
            case "circle1d":
                return circle(frame(1), new double[] {1.0}, 0.5);
            case "circle_neg":
                return negated("circle2d");
            case "ellipse2d":
                return ellipse(frame(2), new double[] {0.0, 0.0}, new double[] {2.0, 1.0}, 0.5);
            case "ellipse_sky":
                return ellipse(sky(), new double[] {1.0, 0.3}, new double[] {0.1, 0.05}, 0.3);
            case "ellipse_sky_gal":
                return gal(makeRegion("ellipse_sky"));
            case "interval2d":
                return interval(frame(2), new double[] {0.0, 0.0}, new double[] {1.0, 2.0});
            case "interval_open":
                return interval(frame(2), new double[] {0.0, BAD}, new double[] {1.0, 2.0});
            case "interval_excl":
                return interval(frame(2), new double[] {1.0, 2.0}, new double[] {0.0, 0.0});
            case "interval1d":
                return interval(frame(1), new double[] {0.0}, new double[] {1.0});
            case "interval_sky":
                return interval(sky(), new double[] {0.1, 0.2}, new double[] {0.4, 0.5});
            case "interval_sky_gal":
                return gal(makeRegion("interval_sky"));
            case "polygon_quad":
                return polygon(frame(2), new double[] {0.0, 2.0, 2.5, 0.0}, new double[] {0.0, 0.0, 1.0, 1.5});
            case "polygon_hept":
                return polygon(frame(2), new double[] {0.0, 1.0, 2.0, 2.5, 2.0, 1.0, 0.2}, new double[] {
                    0.0, -0.5, 0.0, 1.0, 2.0, 1.8, 1.0
                });
            case "polygon_sky":
                return polygon(sky(), new double[] {1.0, 1.1, 1.1, 1.0}, new double[] {0.5, 0.5, 0.6, 0.62});
            case "polygon_sky_gal":
                return gal(makeRegion("polygon_sky"));
            case "polygon_neg":
                return negated("polygon_quad");
            case "pointlist":
                return new PointList(frame(2), 2, new double[][] {{0.0, 1.0}, {0.0, 1.0}}, null);
            case "cA":
                return circle(frame(2), new double[] {1.0, 1.0}, 1.0);
            case "bA":
                return bx(frame(2), new double[] {0.5, 0.5}, new double[] {2.5, 1.5});
            case "cB":
                return circle(frame(2), new double[] {5.0, 5.0}, 1.0);
            case "cC":
                return circle(frame(2), new double[] {1.8, 1.2}, 0.6);
            case "neg_bA":
                return negated("bA");
            case "sky_c1":
                return circle(sky(), new double[] {1.0, 0.5}, 0.1);
            case "sky_c2":
                return circle(sky(), new double[] {1.5, 0.5}, 0.1);
            case "sky_b1":
                return bx(sky(), new double[] {1.05, 0.45}, new double[] {1.2, 0.55});
            case "and_cb":
                return cmp("cA", "bA", CmpRegion.AST__AND);
            case "or_cb":
                return cmp("cA", "bA", CmpRegion.AST__OR);
            case "xor_cb":
                return cmp("cA", "bA", CmpRegion.AST__XOR);
            case "or_disjoint":
                return cmp("cA", "cB", CmpRegion.AST__OR);
            case "and_negbox":
                return cmp("cA", "neg_bA", CmpRegion.AST__AND);
            case "or_negbox":
                return cmp("cA", "neg_bA", CmpRegion.AST__OR);
            case "or_disjoint_neg":
                return negated("or_disjoint");
            case "nested":
                return cmp("or_cb", "cC", CmpRegion.AST__AND);
            case "or_three":
                return cmp("or_disjoint", "cC", CmpRegion.AST__OR);
            case "or_sky":
                return cmp("sky_c1", "sky_b1", CmpRegion.AST__OR);
            case "or_sky_gal":
                return gal(makeRegion("or_sky"));
            case "or_sky_disjoint":
                return cmp("sky_c1", "sky_c2", CmpRegion.AST__OR);
            case "or_sky_disjoint_gal":
                return gal(makeRegion("or_sky_disjoint"));
            case "and_sky":
                return cmp("sky_c1", "sky_b1", CmpRegion.AST__AND);
            case "and_sky_gal":
                return gal(makeRegion("and_sky"));
            case "or_unbounded":
                return cmp("cA", "interval_open", CmpRegion.AST__OR);
            case "or_pointlist2":
                return cmp("cA", "pointlist", CmpRegion.AST__OR);
            case "or_pointlist1":
                return cmp("pointlist", "cA", CmpRegion.AST__OR);
            default:
                throw new IllegalArgumentException("no region " + id);
        }
    }

    /** Compares the traced positions of {@code reg} at {@code dist} with C's, one array per axis. */
    private static void checkPositions(String id, Region reg, double[] dist, JsonNode want) {
        double[][] got = reg.regTrace(dist);
        assertNotNull(got, id + ": traced with no points but not with some");
        assertEquals(want.size(), got.length, id + ": axes");
        for (int j = 0; j < got.length; j++) {
            assertEquals(dist.length, got[j].length, id + ": points");
            for (int i = 0; i < dist.length; i++) {
                double w = ProbeData.toDouble(want.get(j).get(i));
                assertTrue(
                        CValues.cValueEq(got[j][i], w),
                        id + ": axis " + j + " at dist " + dist[i] + ": got " + got[j][i] + ", C " + w);
            }
        }
    }

    /** Checks each case of {@code cases}, returning how many there are. */
    private static int checkTraceCases(JsonNode cases) {
        int checked = 0;
        for (JsonNode c : cases) {
            String id = c.get(0).textValue();
            boolean supported = c.get(1).booleanValue();
            Region reg = makeRegion(id);
            assertEquals(supported, reg.regTrace(new double[0]) != null, id + ": support");
            if (supported) {
                checkPositions(id, reg, DIST_UP, c.get(2));
                checkPositions(id, reg, DIST_MIXED, c.get(3));
            } else {
                assertNull(reg.regTrace(DIST_UP), id + ": positions without support");
            }
            checked++;
        }
        return checked;
    }

    @Test
    void regTraceMatchesTheCLibrary() {
        assertEquals(35, checkTraceCases(DATA.get("TRACE_CASES")));
    }

    /**
     * No comparison finds a NaN distance out of order, so a list that never decreases but for a NaN
     * still lets a Polygon start each search at the edge the last one reached: the NaN reaches the
     * last edge, and every later distance is measured along it. The position at the NaN is bad
     * where C leaves it NaN.
     */
    @Test
    void aNanDistanceLeavesTheListInOrder() {
        for (JsonNode c : DATA.get("NAN_CASES")) {
            String id = c.get(0).textValue();
            JsonNode want = c.get(1);
            boolean sawNan = false;
            double[][] expect = new double[want.size()][];
            for (int j = 0; j < expect.length; j++) {
                expect[j] = doubles(want.get(j));
                for (int i = 0; i < expect[j].length; i++) {
                    if (Double.isNaN(expect[j][i])) {
                        sawNan = true;
                        expect[j][i] = BAD;
                    }
                }
            }
            assertTrue(sawNan, id + ": C gives a NaN position");
            double[][] got = makeRegion(id).regTrace(DIST_NAN);
            for (int j = 0; j < expect.length; j++) {
                CValues.assertCValues(got[j], expect[j], id + " axis " + j);
            }
        }
    }

    @Test
    void anEmptyDistOnlyAnswersSupport() {
        double[][] traced = makeRegion("circle2d").regTrace(new double[0]);
        assertNotNull(traced);
        assertEquals(2, traced.length);
        assertEquals(0, traced[0].length);
    }

    @Test
    void cmpregionRegTraceMatchesTheCLibrary() {
        assertEquals(11, checkTraceCases(DATA.get("CMP_TRACE_CASES")));
    }

    /**
     * C tests its first component twice where it means both, so a CmpRegion whose second component
     * cannot be traced claims to be traceable and then reads positions from arrays nothing filled.
     * The port keeps the claim and gives bad positions.
     */
    @Test
    void anUntraceableSecondComponentGivesBadPositions() {
        for (JsonNode c : DATA.get("CMP_UNDEFINED_CASES")) {
            String id = c.get(0).textValue();
            Region reg = makeRegion(id);
            assertEquals(c.get(1).booleanValue(), reg.regTrace(new double[0]) != null, id);
            double[][] got = reg.regTrace(DIST_UP);
            assertNotNull(got);
            for (double[] axis : got) {
                assertEquals(DIST_UP.length, axis.length, id);
                for (double v : axis) {
                    assertEquals(BAD, v, id);
                }
            }
        }
    }

    @Test
    void regSplitMatchesTheCLibrary() {
        for (JsonNode c : DATA.get("SPLIT_CASES")) {
            String id = c.get(0).textValue();
            JsonNode want = c.get(1);
            List<Region> parts = makeRegion(id).regSplit();
            assertEquals(want.size(), parts.size(), id + ": parts");
            for (int i = 0; i < parts.size(); i++) {
                String got = ChannelText.dump(parts.get(i));
                String w = want.get(i).textValue();
                assertTrue(
                        got.equals(w) || CValues.nativeStringsWithinLibmRounding(got, w),
                        id + ": part " + i + ": got\n" + got + "C gives\n" + w);
            }
        }
    }

    /** A distance that puts the place on the boundary beyond any index is at an end of it. */
    @Test
    void aHugeDistanceOnAMocDoesNotOverflow() {
        double[][] got = makeRegion("moc_block").regTrace(new double[] {1.0e12, -1.0e12});
        assertEquals(2, got.length);
        assertEquals(2, got[0].length);
        double[][] end = makeRegion("moc_block").regTrace(new double[] {1.0});
        assertEquals(end[0][0], got[0][0]);
        assertEquals(end[1][0], got[1][0]);
    }

    /**
     * The perimeter of an isolated cell begins with a negative index, with which C reads before the
     * start of the mesh for a distance below zero.
     */
    @Test
    void aDistanceBelowZeroOnAnIsolatedCellIsBad() {
        double[][] got = makeRegion("moc_cell").regTrace(new double[] {-0.5, 0.5});
        assertEquals(BAD, got[0][0]);
        assertEquals(BAD, got[1][0]);
        assertNotEquals(BAD, got[0][1]);
    }
}
