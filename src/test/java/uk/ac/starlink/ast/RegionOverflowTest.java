package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static uk.ac.starlink.ast.RegionProbeText.bounds;
import static uk.ac.starlink.ast.RegionProbeText.check;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Regions whose extent overflows, against {@code probes/region_overflow_probe.c}: a Box, an
 * Interval, a PointList, a Polygon and an Ellipse reaching ±1.7e308, a Prism of such a Box and
 * Interval, and a Box mapped by a ZoomMap of 100 to bounds that overflow. Their default
 * uncertainty is a Box over bounds that are infinite or not a number, which the Boxes the library
 * makes for itself accept, as C's {@code astInitBox} does ({@link Box#internal}), so their
 * bounds, uncertainty, overlaps, mappings and simplifications are C's.
 *
 * <p>Where Java differs from C, the case's status is pinned ({@link #DIFFERS}; {@code
 * docs/rust-c-differences.md}, "Regions whose extent overflows"): mapping the default
 * uncertainty, whose centre is not a number, or a Box whose corners are infinite, gives {@code
 * AST__NODEF}, since Java's Mappings take a value that is not finite to be bad ("Infinite input
 * coordinates"); and an Ellipse whose axes overflow cannot be remade, since the Circles and
 * Ellipses the library makes refuse values that are not finite, as the public constructors do
 * ({@code AST__BADIN}). No case gives {@code AST__INTER} or another exception.
 */
class RegionOverflowTest {

    /** The cases of {@code probes/region_overflow_probe.c}. */
    private static final Map<String, String> PROBE = ProbeOutput.load("region_overflow_probe");

    private static final double BIG = 1.7e308;

    /** The cases where Java differs from C, with the status Java gives. */
    private static final Map<String, Integer> DIFFERS = new HashMap<>();

    static {
        for (String name : new String[] {
            "box_unit_overlap",
            "box0_unit_overlap",
            "interval_unit_overlap",
            "interval_overlap_self",
            "pointlist_unit_overlap",
            "polygon_unit_overlap",
            "prism_unc",
            "prism_overlap_self",
            "zoomed_unit_overlap",
            "zoomed_mapped"
        }) {
            DIFFERS.put(name, AstException.AST__NODEF);
        }
        for (String name : new String[] {"ellipse_overlap_unit", "ellipse_unit_overlap", "ellipse_simplify"}) {
            DIFFERS.put(name, AstException.AST__BADIN);
        }
    }

    /** C's text for the case, or, where Java differs, the status Java gives. */
    private static void checkCase(String name, Supplier<String> text) {
        Integer status = DIFFERS.get(name);
        if (status == null) {
            check(PROBE, name, text.get());
        } else {
            AstException e = assertThrows(AstException.class, text::get, name);
            assertEquals(status.intValue(), e.getStatus(), name);
        }
    }

    private static Box unit(int n) {
        double[] lo = new double[n];
        double[] hi = new double[n];
        Arrays.fill(hi, 1.0);
        return new Box(new Frame(n), 1, lo, hi, null);
    }

    private static String classAndBounds(Region r) {
        return "class " + r.astClass() + "\n" + bounds(r);
    }

    /** Every case of the probe for {@code r}. */
    private static void checkCases(String name, Region r) {
        int n = r.getNaxes();
        checkCase(name + "_make", () -> bounds(r));
        checkCase(name + "_unc", () -> {
            Region u = r.getUnc(true);
            return "unc " + u.astClass() + " " + (u.getNegated() ? 1 : 0) + "\n" + bounds(u);
        });
        checkCase(name + "_overlap_unit", () -> "overlap " + r.overlap(unit(n)) + "\n");
        checkCase(name + "_unit_overlap", () -> "overlap " + unit(n).overlap(r) + "\n");
        checkCase(name + "_overlap_self", () -> "overlap " + r.overlap(r) + "\n");
        if (n == 2) {
            checkCase(name + "_mapped", () -> classAndBounds(r.mapRegion(new ZoomMap(2, 2.0), new Frame(2))));
        }
        checkCase(name + "_simplify", () -> classAndBounds((Region) r.simplify()));
    }

    private static Box bigBox() {
        return new Box(new Frame(2), 1, new double[] {-BIG, -BIG}, new double[] {BIG, BIG}, null);
    }

    @Test
    void boxesMatchC() {
        checkCases("box", bigBox());
        checkCases("box0", new Box(new Frame(2), 0, new double[] {0.0, 0.0}, new double[] {BIG, BIG}, null));
    }

    @Test
    void intervalPointListAndPolygonMatchC() {
        checkCases("interval", new Interval(new Frame(2), new double[] {-BIG, -BIG}, new double[] {BIG, BIG}, null));
        checkCases("pointlist", new PointList(new Frame(2), 2, new double[][] {{-BIG, BIG}, {-BIG, BIG}}, null));
        checkCases(
                "polygon",
                new Polygon(new Frame(2), 3, new double[] {-BIG, BIG, 0.0}, new double[] {-BIG, -BIG, BIG}, null));
    }

    /**
     * An Ellipse whose axes overflow: C's bounds, uncertainty and overlap with itself; its overlaps
     * with another Region and its simplification remake it as a Circle or an Ellipse, which refuse
     * values that are not finite; mapped by a ZoomMap its bounds are each the largest double where
     * C's are NaN.
     */
    @Test
    void ellipseMatchesCWhereItCan() {
        Ellipse e = new Ellipse(
                new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {BIG, BIG / 2}, new double[] {0.3}, null);
        String name = "ellipse";
        checkCase(name + "_make", () -> bounds(e));
        checkCase(name + "_overlap_self", () -> "overlap " + e.overlap(e) + "\n");
        checkCase(name + "_overlap_unit", () -> "overlap " + e.overlap(unit(2)) + "\n");
        checkCase(name + "_unit_overlap", () -> "overlap " + unit(2).overlap(e) + "\n");
        checkCase(name + "_simplify", () -> classAndBounds((Region) e.simplify()));
        checkCase(name + "_unc", () -> {
            Region u = e.getUnc(true);
            return "unc " + u.astClass() + " " + (u.getNegated() ? 1 : 0) + "\n" + bounds(u);
        });
        Region m = e.mapRegion(new ZoomMap(2, 2.0), new Frame(2));
        assertEquals(
                "class Ellipse\nbounds -1.7976931348623157e+308 -1.7976931348623157e+308 -1.7976931348623157e+308"
                        + " -1.7976931348623157e+308\n",
                classAndBounds(m));
    }

    @Test
    void prismMatchesC() {
        checkCases(
                "prism",
                new Prism(bigBox(), new Interval(new Frame(1), new double[] {-BIG}, new double[] {BIG}, null)));
    }

    /** A Box mapped to bounds that overflow, whose corners are then infinite or not a number. */
    @Test
    void mappedBoxMatchesC() {
        Region zoomed = new Box(new Frame(2), 1, new double[] {-1e307, -1e307}, new double[] {1e307, 1e307}, null)
                .mapRegion(new ZoomMap(2, 100.0), new Frame(2));
        checkCases("zoomed", zoomed);
    }
}
