package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

/**
 * Regions that keep information about themselves bring it up to date when they move, and combine
 * the results for their parts correctly: a translation of C {@code ast_tester/testregionlogic.c},
 * through Rust {@code tests/test_regionlogic.rs}, one test for each section of the C program. Each
 * overlap is checked in both orders, as in the C.
 *
 * <p>Divergence from the C test: the bounds of the AND of the two half-planes, which C only
 * requires to be found without an error, are compared with those C gives for the same Regions in
 * case {@code and_nested_unbounded} of {@code probes/region_compound_probe.c}, the bounds of the
 * inner half-plane.
 */
class RegionLogicCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** C's {@code check_overlap}: the overlap of {@code a} with {@code b}, and of {@code b} with {@code a}. */
    private static void assertOverlaps(String what, Region a, Region b, int forward, int reverse) {
        int f = a.overlap(b);
        int r = b.overlap(a);
        assertArrayEquals(new int[] {forward, reverse}, new int[] {f, r}, what);
    }

    /** C's {@code cylinder}: a Prism made from a Circle of radius 5 and the Interval 2 to 8. */
    static Prism cylinder() {
        Circle circle = new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {5.0}, null);
        Interval interval = new Interval(new Frame(1), new double[] {2.0}, new double[] {8.0}, null);
        return new Prism(circle, interval);
    }

    /** The uncertainty given to a Box is copied and centred on the Box, and an Interval so moved reports its new bounds. */
    @Test
    void moves() {
        Frame frm = new Frame(2);
        Interval unc = new Interval(frm, new double[] {-0.1, -0.1}, new double[] {0.1, 0.1}, null);
        Box box = new Box(frm, 1, new double[] {0.0, 0.0}, new double[] {10.0, 10.0}, unc);
        Region moved = box.getUnc(false);
        assertNotNull(moved);
        double[][] bounds = moved.getRegionBounds();
        for (int i = 0; i < 2; i++) {
            assertEquals(4.9, bounds[0][i], 1.0e-6, "The lower bound of an Interval moved to the centre of a Box");
            assertEquals(5.1, bounds[1][i], 1.0e-6, "The upper bound of an Interval moved to the centre of a Box");
        }
    }

    /** The negation of the second Region of a Prism's overlap is allowed for once. */
    @Test
    void prisms() {
        Box box = new Box(new Frame(3), 1, new double[] {-10.0, -10.0, 0.0}, new double[] {10.0, 10.0, 10.0}, null);
        Box negbox = (Box) box.copy();
        negbox.negate();
        Prism negprism = cylinder();
        negprism.negate();

        assertOverlaps("The overlap of a Prism and a Box that holds it", cylinder(), box, 2, 3);
        assertOverlaps("The overlap of a Prism and the negation of a Box that holds it", cylinder(), negbox, 1, 1);
        assertOverlaps("The overlap of two equal Prisms", cylinder(), cylinder(), 5, 5);
        assertOverlaps("The overlap of a Prism and its negation", cylinder(), negprism, 6, 6);
    }

    /** The intersection of the half-planes x >= 0 and x >= 1 is the half-plane x >= 1, which is not bounded. */
    @Test
    void cmpregions() {
        Frame frm = new Frame(2);
        CmpRegion and = new CmpRegion(
                new Interval(frm, new double[] {0.0, BAD}, new double[] {BAD, BAD}, null),
                new Interval(frm, new double[] {1.0, BAD}, new double[] {BAD, BAD}, null),
                CmpRegion.AST__AND);
        assertFalse(and.getBounded(), "The intersection of two half-planes, one inside the other, is bounded");
        double[][] bounds = and.getRegionBounds();
        assertArrayEquals(new double[] {1.0, -Double.MAX_VALUE}, bounds[0]);
        assertArrayEquals(new double[] {Double.MAX_VALUE, Double.MAX_VALUE}, bounds[1]);
    }
}
