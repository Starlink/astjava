package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;

/**
 * Regions that are unusual in shape, extent or dimension give the C library's result or its error,
 * and never hang or overflow: a translation of C {@code ast_tester/testregionhardening.c}, through
 * Rust {@code tests/test_regionhardening.rs}, one test for each section of the C program. Each
 * case that used to call a function without end or loop for ever must finish within ten seconds.
 *
 * <p>Divergences from the C test:
 *
 * <ul>
 *   <li>An expected error is compared by its status and by the messages C reports for it, which
 *       come from running the C program at the pinned commit; C compares the status alone.
 *   <li>C checks a few results only for being in range; as in Rust's translation, each such case
 *       here also has the value the C library gives at the pinned commit: the number of points in
 *       each grid, and for each Polygon the positions it keeps, whether it is bounded, its bounds
 *       and its overlap with itself.
 *   <li>C's arrays for the bounds of a Region mapped into fewer axes have an element beyond the
 *       current Frame's axes, which must be left alone; {@link Region#getRegionBounds} makes its
 *       own arrays, which must have one element for each current Frame axis.
 *   <li>A Polygon with a vertex at infinity, which C makes and uses, is refused when it is made, by
 *       this library's rule that a coordinate that is not finite is bad (see {@code
 *       docs/rust-c-differences.md}, "Bad and non-finite vertices of a Polygon"); C's test only
 *       requires the call to return.
 *   <li>The cases in {@link #DEFERRED} do not yet give the C library's result, each for the
 *       reason given there; {@link #deferredCasesStillDiffer} checks that each still gives the
 *       result it gives today, so that a case that starts to match C, or to fail in another way,
 *       is seen.
 * </ul>
 */
class RegionHardeningCTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final Duration TEN_SECONDS = Duration.ofSeconds(10);

    /** Runs {@code task}, failing if it takes more than ten seconds. */
    private static <T> T within10s(Supplier<T> task) {
        return assertTimeoutPreemptively(TEN_SECONDS, task::get);
    }

    /** {@code task} fails with {@code status} and C's messages, one per line, within ten seconds. */
    private static void assertError(int status, Executable task, String... messages) {
        AstException e = assertThrows(AstException.class, () -> assertTimeoutPreemptively(TEN_SECONDS, task));
        assertEquals(AstException.statusName(status), e.getStatusName(), e.getMessage());
        assertEquals(String.join("\n", messages), e.getMsgText());
    }

    private static Frame frame(int naxes) {
        return new Frame(naxes);
    }

    // ------------------------------------------------------------------
    // Grids
    // ------------------------------------------------------------------

    /** The grid of a Box with corners {@code p1} and {@code p2} in {@code frm} with MeshSize 30, as C's {@code check_grid} makes it. */
    private static double[][] grid(Frame frm, double[] p1, double[] p2) {
        Box box = new Box(frm, 1, p1, p2, null);
        box.setMeshSize(30);
        return within10s(box::regGrid);
    }

    /** C's {@code check_grid} with {@code inside} set: the grid has {@code npoint} points, each within the Box. */
    private static void assertGridInside(double[][] grid, int npoint, double[] p1, double[] p2) {
        assertEquals(p1.length, grid.length);
        assertEquals(npoint, grid[0].length);
        for (int j = 0; j < p1.length; j++) {
            double lo = Math.min(p1[j], p2[j]);
            double hi = Math.max(p1[j], p2[j]);
            double tol = 1.0e-9 * (hi - lo);
            for (double v : grid[j]) {
                assertTrue(v >= lo - tol && v <= hi + tol, "a point at " + v + " on axis " + (j + 1));
            }
        }
    }

    /**
     * The cases of C's {@code test_grids}: the grid of a Box with no width on an axis, or far
     * longer than it is wide, or on the sky with no height or no width. An axis of zero length
     * gives its grid two points, and the other axes keep theirs.
     */
    private static Map<String, Executable> gridCases() {
        Map<String, Executable> m = new LinkedHashMap<>();
        double[] a = {0.0, 0.0};
        double[] b = {1.0, 0.0};
        m.put("2-D Box with no width on axis 2", () -> assertGridInside(grid(frame(2), a, b), 10, a, b));
        m.put("2-D Box with no width on axis 2, in a Frame whose axes have different Units", () -> {
            Frame units = frame(2);
            units.set("Unit(1)=m,Unit(2)=s");
            assertGridInside(grid(units, a, b), 10, a, b);
        });
        double[] a3 = {0.0, 0.0, 0.0};
        double[] b3 = {1.0, 1.0, 0.0};
        m.put("3-D Box with no width on axis 3", () -> assertGridInside(grid(frame(3), a3, b3), 18, a3, b3));
        m.put(
                "3-D Box with no width on axis 3, in a CmpFrame",
                () -> assertGridInside(grid(new CmpFrame(frame(2), frame(1)), a3, b3), 18, a3, b3));
        // So much longer than it is wide that it would need more points than a PointSet can hold.
        m.put(
                "Box 1E12 long and 1E-12 wide",
                () -> assertError(
                        AstException.AST__ATTIN,
                        () -> grid(frame(2), new double[] {0.0, 0.0}, new double[] {1.0e12, 1.0e-12}),
                        "astFrameGrid(Frame): The supplied bounds and grid size (30) need a grid of more points than"
                                + " can be created."));
        m.put(
                "sky Box with no height",
                () -> assertEquals(
                        28, grid(new SkyFrame(), new double[] {0.5, 0.1}, new double[] {0.6, 0.1})[0].length));
        // A sky Box with no width is treated as a very narrow Box is: neither has a grid.
        for (double width : new double[] {1.0e-7, 0.0}) {
            m.put(
                    width == 0.0 ? "sky Box with no width" : "narrow sky Box",
                    () -> assertError(
                            AstException.AST__NPTIN,
                            () -> grid(new SkyFrame(), new double[] {0.5, -0.1}, new double[] {0.5 + width, 0.1}),
                            "astSetNpoint(PointSet): Number of points (0) is not valid.",
                            "Should be in the range 1 to 60."));
        }
        return m;
    }

    /** A case whose result is not yet the C library's: why, and what it gives today. */
    private static final class Deferral {
        /** Why the case does not give C's result. */
        final String reason;

        /** Asserts the result the case gives today. */
        final Executable today;

        Deferral(String reason, Executable today) {
            this.reason = reason;
            this.today = today;
        }
    }

    /** The name of the Polygon case whose vertices are near 1e308. */
    private static final String FAR_POLYGON = "Polygon with vertices near 1e308";

    /** The cases whose result is not yet the C library's, by name. */
    private static final Map<String, Deferral> DEFERRED = deferredCases();

    private static Map<String, Deferral> deferredCases() {
        String grid = "pin 51123135: Task 7 (row 6.5, 3bf19b0e: an axis of zero length is left out of the"
                + " geometric mean and given two ticks, and a grid of too many points is refused)";
        String negativeCount = "astInitPointSet(PointSet): Number of points (-2) is not valid.";
        Map<String, Deferral> m = new LinkedHashMap<>();
        m.put(
                "2-D Box with no width on axis 2",
                new Deferral(
                        grid,
                        () -> assertError(
                                AstException.AST__NPTIN,
                                () -> grid(frame(2), new double[] {0.0, 0.0}, new double[] {1.0, 0.0}),
                                negativeCount)));
        m.put(
                "3-D Box with no width on axis 3",
                new Deferral(
                        grid,
                        () -> assertThrows(
                                ArrayIndexOutOfBoundsException.class,
                                () -> grid(frame(3), new double[] {0.0, 0.0, 0.0}, new double[] {1.0, 1.0, 0.0}))));
        m.put(
                "Box 1E12 long and 1E-12 wide",
                new Deferral(
                        grid,
                        () -> assertError(
                                AstException.AST__NPTIN,
                                () -> grid(frame(2), new double[] {0.0, 0.0}, new double[] {1.0e12, 1.0e-12}),
                                negativeCount)));
        m.put(
                "sky Box with no height",
                new Deferral(
                        grid,
                        () -> assertEquals(
                                30, grid(new SkyFrame(), new double[] {0.5, 0.1}, new double[] {0.6, 0.1})[0].length)));
        m.put(
                "sky Box with no width",
                new Deferral(
                        grid,
                        () -> assertTrue(
                                RegionHardeningGridChild.doesNotFinish(TEN_SECONDS),
                                "the grid of a sky Box with no width now finishes")));
        m.put(
                FAR_POLYGON,
                new Deferral(
                        "pin 51123135: Task 7 (0573fd06: Frame geometry and NaN; Frame.lineDef takes the point"
                                + " inside, which is not a number, as bad, where C draws lines from it)",
                        () -> assertError(
                                AstException.AST__INTER,
                                () -> polygonCase(FAR_X, FAR_Y),
                                "astTransform(Polygon): The point inside the Polygon is undefined, so no line"
                                        + " can be drawn from it.")));
        return m;
    }

    /** A deferred case that starts to give C's result, or another result, must be looked at. */
    @Test
    void deferredCasesStillDiffer() {
        Map<String, Executable> grids = gridCases();
        for (Map.Entry<String, Deferral> d : DEFERRED.entrySet()) {
            String name = d.getKey();
            assertTrue(grids.containsKey(name) || FAR_POLYGON.equals(name), "a deferred case is not a case: " + name);
            assertDoesNotThrow(
                    d.getValue().today,
                    name + " no longer gives what it gave when deferred (" + d.getValue().reason
                            + "); if it now gives C's result, remove it from DEFERRED");
        }
    }

    @TestFactory
    List<DynamicTest> grids() {
        Map<String, Executable> cases = gridCases();
        assertEquals(8, cases.size(), "the cases of test_grids");
        List<DynamicTest> tests = new ArrayList<>();
        for (Map.Entry<String, Executable> c : cases.entrySet()) {
            if (!DEFERRED.containsKey(c.getKey())) {
                tests.add(DynamicTest.dynamicTest("The grid of a " + c.getKey(), c.getValue()));
            }
        }
        return tests;
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /** Title values holding a "%", a comma and an equals sign, quotes, and white space at each end. */
    private static final String[] TITLES = {
        "50%s done, 100%n to do", "Flux, units=Jy", "Sky, Domain=NEW", "\"\"quoted\"\"", "\"open, a=b", "  padded  "
    };

    /** A Box in a Frame whose Domain is OLD, with Adaptive as given. */
    private static Box oldBox(boolean adaptive) {
        Frame frm = frame(2);
        frm.setDomain("OLD");
        Box box = new Box(frm, 1, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, null);
        box.setAdaptive(adaptive);
        return box;
    }

    /** A Region stores the value a Frame stores for an attribute it passes to its FrameSet, and nothing else changes. */
    @Test
    void attributes() {
        for (String title : TITLES) {
            Frame frm = frame(2);
            frm.setDomain("OLD");
            frm.setC("Title", title);
            String wanted = frm.getC("Title");
            for (boolean adaptive : new boolean[] {false, true}) {
                Box box = oldBox(adaptive);
                box.setC("Title", title);
                assertEquals(wanted, box.getC("Title"), "Adaptive=" + adaptive + ", Title " + title);
                assertEquals("OLD", box.getC("Domain"), "Adaptive=" + adaptive + ", Title " + title);
            }
        }

        // A Format is the value most likely to hold a "%".
        for (boolean adaptive : new boolean[] {false, true}) {
            Box box = new Box(frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, null);
            box.setAdaptive(adaptive);
            box.vset("", "Format(1)=%10.3f");
            assertEquals("%10.3f", box.getC("Format(1)"), "Adaptive=" + adaptive);
        }
    }

    // ------------------------------------------------------------------
    // Masks
    // ------------------------------------------------------------------

    /** C's {@code check_mask}: masking pixels 1 to 10 changes {@code count} pixels, those marked "1" in {@code wanted}. */
    private static void assertMask(String what, Region reg, boolean inside, int count, String wanted) {
        double[] d = new double[10];
        int n = within10s(() -> reg.maskD(null, inside, 1, new int[] {1}, new int[] {10}, d, 9.0));
        StringBuilder got = new StringBuilder();
        for (double v : d) {
            got.append(v == 9.0 ? '1' : '0');
        }
        assertEquals(count + " " + wanted, n + " " + got, what);
    }

    /** The bounds of a Region in grid coordinates beyond the int range give the right pixels. */
    @Test
    void masks() {
        Interval above = new Interval(frame(1), new double[] {3.0}, new double[] {BAD}, null);
        Interval below = new Interval(frame(1), new double[] {BAD}, new double[] {7.0}, null);

        // A pixel on the edge of a closed Region is in neither the Region nor its negation.
        assertMask("Masking outside an Interval with no upper limit", above, false, 2, "1100000000");
        assertMask("Masking inside an Interval with no upper limit", above, true, 7, "0001111111");
        assertMask("Masking outside an Interval with no lower limit", below, false, 3, "0000000111");
        assertMask("Masking inside an Interval with no lower limit", below, true, 6, "1111110000");

        // A PointList with the wrong number of grid dimensions.
        PointList list = new PointList(frame(2), 2, new double[][] {{1.0, 3.0}, {2.0, 4.0}}, null);
        int[] d = new int[6];
        assertError(
                AstException.AST__NGDIN,
                () -> list.maskI(null, true, 1, new int[] {1}, new int[] {6}, d, 1),
                "astMaskI(PointList): Bad number of input grid dimensions (1).",
                "The PointList given requires 2 coordinate values to specify an input position.");
        assertArrayEquals(new int[6], d, "Masking a 1-D array with a 2-D PointList");
    }

    // ------------------------------------------------------------------
    // Overlaps
    // ------------------------------------------------------------------

    private static int overlap(Region a, Region b) {
        return within10s(() -> a.overlap(b));
    }

    private static Box box2(double x1, double y1, double x2, double y2) {
        return new Box(frame(2), 1, new double[] {x1, y1}, new double[] {x2, y2}, null);
    }

    @Test
    void overlaps() {
        // A half-line mapped into two dimensions by a MathMap, so that it is not simplified into
        // an Interval with two base Frame axes: one base Frame axis, two current Frame axes and
        // no boundary mesh. A position is inside it if the inverse puts it in the half-line,
        // whatever its second coordinate, so the Box is inside.
        Interval interval = new Interval(frame(1), new double[] {0.0}, new double[] {BAD}, null);
        Region mapped = interval.mapRegion(
                new MathMap(1, 2, new String[] {"a = x", "b = 0*x"}, new String[] {"x = a"}), frame(2));
        Box box = box2(1.0, -1.0, 2.0, 1.0);
        assertEquals(3, overlap(mapped, box), "The overlap of a half-line mapped into two dimensions and a Box");
        assertEquals(2, overlap(box, mapped), "The overlap of a Box and a half-line mapped into two dimensions");

        // A PointList, whose boundary test returns a mask with an int for each point given and
        // checks each of its own points.
        PointList list2 = new PointList(frame(2), 2, new double[][] {{1.0, 3.0}, {2.0, 4.0}}, null);
        PointList list3 = new PointList(frame(2), 3, new double[][] {{1.0, 3.0, 1.0}, {2.0, 4.0, 2.0}}, null);
        Box box05 = box2(0.0, 0.0, 5.0, 5.0);
        assertEquals(2, overlap(list2, box05), "The overlap of a PointList and a Box that contains it");
        assertEquals(
                5,
                overlap(list2, list3),
                "The overlap of two PointLists that hold the same positions, one of them twice");
        CmpRegion and1 = new CmpRegion(list2, box05, CmpRegion.AST__AND);
        CmpRegion and2 = new CmpRegion((Region) list2.copy(), (Region) box05.copy(), CmpRegion.AST__AND);
        assertEquals(5, overlap(and1, and2), "The overlap of two CmpRegions that each hold a PointList");

        // Two Intervals compared an axis at a time, where one is the negation of the other on an
        // axis; as a whole they are each other's negation only if no other axis is limited.
        assertEquals(
                6,
                overlap(
                        new Interval(frame(1), new double[] {2.0}, new double[] {1.0}, null),
                        new Interval(frame(1), new double[] {1.0}, new double[] {2.0}, null)),
                "The overlap of two 1-D Intervals, one the negation of the other");
        assertEquals(
                6,
                overlap(
                        new Interval(frame(2), new double[] {2.0, BAD}, new double[] {1.0, BAD}, null),
                        new Interval(frame(2), new double[] {1.0, BAD}, new double[] {2.0, BAD}, null)),
                "The overlap of two 2-D Intervals, one the negation of the other on axis 1, with no limit on axis 2");
        assertEquals(
                1,
                overlap(
                        new Interval(frame(2), new double[] {2.0, 1.0}, new double[] {1.0, 0.0}, null),
                        new Interval(frame(2), new double[] {1.0, 0.0}, new double[] {2.0, 1.0}, null)),
                "The overlap of two 2-D Intervals, one the negation of the other on axis 1, with the same range on"
                        + " axis 2");

        // A Prism has no boundary mesh if one of its components has no limit on one side, and the
        // part of its boundary within a box cannot then be found.
        Interval halfLine = new Interval(frame(1), new double[] {0.0}, new double[] {BAD}, null);
        Prism prism = new Prism(halfLine, box2(0.0, 0.0, 1.0, 1.0));
        Circle circle = new Circle(frame(3), 1, new double[] {0.5, 0.5, 0.5}, new double[] {0.3}, null);
        String message = "astOverlap(Prism): The current implementation of astOverlap cannot determine the overlap"
                + " between the supplied Regions (a Prism and a Circle).";
        assertError(AstException.AST__INTER, () -> circle.overlap(prism), message);
        assertError(AstException.AST__INTER, () -> prism.overlap(circle), message);
    }

    // ------------------------------------------------------------------
    // Axes
    // ------------------------------------------------------------------

    /** The PermMap that keeps the first of two axes and gives the second the value 0 on the way back. */
    private static PermMap firstOfTwo() {
        return new PermMap(2, new int[] {1, -1}, 1, new int[] {1}, new double[] {0.0});
    }

    @Test
    void axes() {
        // A PointList and a NullRegion with two base Frame axes and one current Frame axis.
        PointList list = new PointList(frame(2), 2, new double[][] {{1.0, 3.0}, {2.0, 4.0}}, null);
        double[][] bounds = list.mapRegion(firstOfTwo(), frame(1)).getRegionBounds();
        assertArrayEquals(
                new double[] {1.0}, bounds[0], 1.0e-6, "The lower bound of a PointList mapped into one dimension");
        assertArrayEquals(
                new double[] {3.0}, bounds[1], 1.0e-6, "The upper bound of a PointList mapped into one dimension");

        double[][] nbounds =
                new NullRegion(frame(2), null).mapRegion(firstOfTwo(), frame(1)).getRegionBounds();
        assertEquals(1, nbounds[0].length);
        assertEquals(1, nbounds[1].length);
        assertTrue(
                nbounds[0][0] > nbounds[1][0],
                "A NullRegion mapped into one dimension has bounds " + nbounds[0][0] + " to " + nbounds[1][0]);

        // A Prism with three base Frame axes and four current Frame axes.
        Prism prism = new Prism(
                new Circle(frame(2), 1, new double[] {0.0, 0.0}, new double[] {5.0}, null),
                new Interval(frame(1), new double[] {2.0}, new double[] {8.0}, null));
        Region mapped = prism.mapRegion(
                new PermMap(3, new int[] {1, 2, 3}, 4, new int[] {1, 2, 3, -1}, new double[] {0.0}), frame(4));
        double[][] mesh = within10s(mapped::regMesh);
        assertEquals(4, mesh.length);
        assertTrue(mesh[0].length >= 1, "The mesh of a Prism mapped into four dimensions has no points");
    }

    // ------------------------------------------------------------------
    // Ellipses
    // ------------------------------------------------------------------

    @Test
    void ellipses() {
        Frame frm = frame(2);

        // An Ellipse used as the uncertainty of a Box is moved to the centre of the Box and keeps
        // its size, whether it starts at the origin or is already there.
        for (double c : new double[] {0.0, 5.0}) {
            Ellipse ellipse =
                    new Ellipse(frm, 1, new double[] {c, c}, new double[] {0.2, 0.1}, new double[] {0.3}, null);
            double[][] eb = ellipse.getRegionBounds();
            Box box = new Box(frm, 1, new double[] {0.0, 0.0}, new double[] {10.0, 10.0}, ellipse);
            Region unc = box.getUnc(false);
            double[][] b = unc.getRegionBounds();
            for (int i = 0; i < 2; i++) {
                assertEquals(
                        5.0,
                        0.5 * (b[0][i] + b[1][i]),
                        1.0e-6,
                        "The centre of an Ellipse used as the" + " uncertainty of a Box, starting at " + c);
                assertEquals(
                        eb[1][i] - eb[0][i],
                        b[1][i] - b[0][i],
                        1.0e-6,
                        "The width of an Ellipse used as the" + " uncertainty of a Box, starting at " + c);
            }
        }

        // Three points in a line do not define an ellipse, which is reported each time the Ellipse
        // is used.
        Ellipse line =
                new Ellipse(frm, 0, new double[] {0.0, 0.0}, new double[] {2.0, 0.0}, new double[] {1.0, 0.0}, null);
        for (int k = 0; k < 2; k++) {
            assertError(
                    AstException.AST__BADIN,
                    () -> line.tran2(1, new double[] {0.5}, new double[] {0.1}, true),
                    "astInitEllipse(Ellipse): The supplied points do not determine an ellipse.");
        }

        // A Circle mapped so that no point of its boundary is away from the new centre is still
        // mapped.
        Circle circle = new Circle(frm, 1, new double[] {1.0, 0.0}, new double[] {2.0}, null);
        MathMap map = new MathMap(
                2, 2, new String[] {"a = qif( x > 0, 5, <bad> )", "b = qif( x > 0, 7, <bad> )"}, new String[] {
                    "x = a", "y = b"
                });
        assertNotNull(within10s(() -> circle.mapRegion(map, frame(2))));
    }

    // ------------------------------------------------------------------
    // Polygons
    // ------------------------------------------------------------------

    /** The positions each Polygon case transforms. */
    private static final double[] POLY_X = {1.0, 50.0, 0.0, -1.0, 0.1};

    private static final double[] POLY_Y = {2.0, 50.0, 0.0, -1.0, 0.1};

    /** The vertices of the Polygon whose long edge has a length that overflows. */
    private static final double[] FAR_X = {0.0, 1.0e308, 0.0};

    private static final double[] FAR_Y = {0.0, 0.0, 1.0e308};

    /**
     * Which of the positions the Polygon with vertices {@code x}, {@code y} keeps (each kept one
     * unchanged), whether it is bounded, its bounds and its overlap with itself.
     */
    private static String polygonCase(double[] x, double[] y) {
        Polygon polygon = new Polygon(frame(2), 3, x, y, null);
        double[][] out = polygon.tran2(POLY_X.length, POLY_X, POLY_Y, true);
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < POLY_X.length; i++) {
            if (out[0][i] == BAD && out[1][i] == BAD) {
                kept.append('0');
            } else {
                assertEquals(POLY_X[i], out[0][i]);
                assertEquals(POLY_Y[i], out[1][i]);
                kept.append('1');
            }
        }
        double[][] bounds = polygon.getRegionBounds();
        return kept + " " + polygon.getBounded() + " " + Arrays.toString(bounds[0]) + " " + Arrays.toString(bounds[1])
                + " " + polygon.overlap(polygon);
    }

    @Test
    void polygons() {
        // Vertices that all coincide: the first vertex is the position inside, so two uses of
        // such a Polygon agree.
        double[] x = {1.0, 1.0, 1.0};
        double[] y = {2.0, 2.0, 2.0};
        double[][] first =
                new Polygon(frame(2), 3, x, y, null).tran2(2, new double[] {1.0, 50.0}, new double[] {2.0, 50.0}, true);
        double[][] second =
                new Polygon(frame(2), 3, x, y, null).tran2(2, new double[] {1.0, 50.0}, new double[] {2.0, 50.0}, true);
        assertArrayEquals(first[0], second[0], 0.0);
        assertArrayEquals(first[1], second[1], 0.0);
        assertEquals("00000 true [1.0, 2.0] [1.0, 2.0] 5", within10s(() -> polygonCase(x, y)));

        // Vertices so far apart that the search for a point inside had no end: making the Polygon
        // must return. The length of the long edge overflows, so the point inside is not a
        // number, and C keeps every position, (-1, -1) outside the triangle too (a C bug); that
        // result is deferred (DEFERRED).
        assertNotNull(within10s(() -> new Polygon(frame(2), 3, FAR_X, FAR_Y, null)));
        if (!DEFERRED.containsKey(FAR_POLYGON)) {
            assertEquals("11111 true [0.0, 0.0] [1.0E308, 1.0E308] 5", within10s(() -> polygonCase(FAR_X, FAR_Y)));
        }

        // A vertex at infinity.
        assertError(
                AstException.AST__BADIN,
                () -> new Polygon(
                        frame(2),
                        3,
                        new double[] {0.0, Double.POSITIVE_INFINITY, 0.0},
                        new double[] {0.0, 0.0, 1.0},
                        null),
                "astInitPolygon(Polygon): One or more bad axis values supplied for the vertex number 2.");
    }

    // ------------------------------------------------------------------
    // Fewer axes
    // ------------------------------------------------------------------

    @Test
    void fewerAxes() {
        Region[] regs = {
            new Box(frame(2), 1, new double[] {1.5, 2.5}, new double[] {3.5, 4.5}, null),
            new Circle(frame(2), 1, new double[] {3.0, 3.5}, new double[] {1.6}, null),
            new PointList(frame(2), 3, new double[][] {{2.0, 3.0, 4.0}, {1.0, 5.0, 9.0}}, null)
        };
        String[] names = {"Box", "Circle", "PointList"};
        int[] counts = {4, 6, 3};
        String[] outside = {"100111", "111111", "100011"};

        // The Mapping keeps the first axis, and its inverse gives the second axis no value.
        PermMap map = new PermMap(2, new int[] {1, 0}, 1, new int[] {1}, null);
        PermMap copy = (PermMap) map.copy();
        for (int i = 0; i < regs.length; i++) {
            Region reg = regs[i];
            assertNotNull(reg.mapRegion(map, frame(1)), "A " + names[i] + " could not be mapped into one dimension");
            assertTrue(map.astEqual(copy), "The Mapping used to map a " + names[i] + " into one dimension was changed");

            // Masking with the same Mapping maps the Region in the same way.
            int[] d = new int[6];
            int n = reg.maskI(map, false, 1, new int[] {1}, new int[] {6}, d, 1);
            StringBuilder got = new StringBuilder();
            for (int v : d) {
                got.append(v != 0 ? '1' : '0');
            }
            assertEquals(counts[i] + " " + outside[i], n + " " + got, "Masking outside a " + names[i]);
            assertTrue(map.astEqual(copy), "The Mapping used to mask with a " + names[i] + " was changed");
        }
    }
}
