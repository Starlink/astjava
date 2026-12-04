package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static uk.ac.starlink.ast.RegionProbeText.bounds;
import static uk.ac.starlink.ast.RegionProbeText.check;
import static uk.ac.starlink.ast.RegionProbeText.checkText;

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
 * coordinates"); and the bounds of the Ellipse mapped by a ZoomMap are bad where C's are NaN
 * ({@link #JAVA_TEXT}). The Ellipse whose axes overflow is remade as C remakes it, by the Circles
 * and Ellipses the library makes for itself ({@link Ellipse#internal}), which refuse only {@code
 * AST__BAD}. No case gives {@code AST__INTER} or another exception.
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
    }

    /**
     * The cases where Java gives a result other than C's, with Java's text: the bounds of the
     * Ellipse mapped by a ZoomMap, whose base Frame corners the Mapping makes bad, are each {@code
     * AST__BAD} where C's are NaN ("The bounds of a mapped Interval with no limit on an axis").
     */
    private static final Map<String, String> JAVA_TEXT = new HashMap<>();

    static {
        String bad = CFormat.format("%.17g", AstObject.AST__BAD);
        JAVA_TEXT.put("ellipse_mapped", "class Ellipse\nbounds " + bad + " " + bad + " " + bad + " " + bad + "\n");
    }

    /** C's text for the case, or, where Java differs, the status or text Java gives. */
    private static void checkCase(String name, Supplier<String> text) {
        Integer status = DIFFERS.get(name);
        if (JAVA_TEXT.containsKey(name)) {
            checkText(JAVA_TEXT.get(name), text.get(), name);
        } else if (status == null) {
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

    /** An Ellipse whose axes overflow, which the library remakes as C does ({@link Ellipse#internal}). */
    @Test
    void ellipseMatchesC() {
        checkCases(
                "ellipse",
                new Ellipse(
                        new Frame(2),
                        1,
                        new double[] {0.0, 0.0},
                        new double[] {BIG, BIG / 2},
                        new double[] {0.3},
                        null));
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
