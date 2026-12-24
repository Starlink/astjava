package uk.ac.starlink.ast;

import static uk.ac.starlink.ast.RegionProbeText.bounded;
import static uk.ac.starlink.ast.RegionProbeText.bounds;
import static uk.ac.starlink.ast.RegionProbeText.check;
import static uk.ac.starlink.ast.RegionProbeText.checkText;
import static uk.ac.starlink.ast.RegionProbeText.points;
import static uk.ac.starlink.ast.RegionProbeText.unc;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Boxes, Circles and Ellipses with a coordinate at infinity, against {@code
 * probes/region_infinite_probe.c}: C's {@code astInitBox}, {@code astInitCircle} and {@code
 * astInitEllipse} refuse only {@code AST__BAD}, so an infinite coordinate is a coordinate, and each
 * Region's points, Bounded, bounds, membership (closed, open and negated), uncertainty, boundary
 * mesh, grid, masks without a Mapping, overlaps with finite Regions, simplification and dump are
 * C's, as is the error reading the dump back, since C writes an infinite value as {@code inf},
 * which its reader refuses. Where C itself gives {@code AST__INTER} (box.c {@code RegBaseMesh}:
 * a Box with an infinite side has no length round its edges; region.c {@code Overlap}: an overlap
 * it cannot determine), Java gives the same status and message.
 *
 * <p>Java differs from C, by the rule that a NaN is bad
 * ("Infinite input coordinates", {@code docs/rust-c-differences.md}), in these ways, each pinned:
 * a defining point that is not a number, such as the point on the circumference found from an
 * infinite radius, is given by {@code getRegionPoints} as {@code AST__BAD} ({@link #BAD_POINTS});
 * mapping such a Region by a ZoomMap, masking through a Mapping, making a Prism of it, and another
 * Region's overlap with a Circle whose default uncertainty is centred on a NaN give {@code
 * AST__NODEF} ({@link #NODEF}, {@link #JAVA}), where C answers or gives its own {@code
 * AST__INTER}; and the overlap of two such Regions ends at region.c's {@code AST__INTER} "Neither
 * ... has a finite boundary", since their meshes are made bad on the way into each other's Frame,
 * where C answers 1 or gives its other {@code AST__INTER}, "cannot determine the overlap" ({@link
 * #JAVA}). Those are {@code AST__INTER}s that C does not give.
 */
class RegionInfiniteTest {

    /** The cases of {@code probes/region_infinite_probe.c}. */
    private static final Map<String, String> PROBE = ProbeOutput.load("region_infinite_probe");

    private static final double INF = Double.POSITIVE_INFINITY;

    /** The cases whose defining points include a NaN, which {@code getRegionPoints} gives as bad. */
    private static final Set<String> BAD_POINTS = new HashSet<>(Arrays.asList(
            "circle_radius",
            "circle_radius_simplify",
            "circle_centre",
            "circle_centre_simplify",
            "ellipse_axis",
            "ellipse_axis_simplify"));

    /** The cases whose bounds in C are all NaN, those of a mesh the Mapping back makes bad: Java's are bad. */
    private static final Set<String> BAD_BOUNDS = new HashSet<>(
            Arrays.asList("box_negative_mapped_zoom", "ellipse_point_mapped_zoom", "ellipse_centre_mapped_zoom"));

    /**
     * The cases that give {@code AST__NODEF} where C goes on, a defining point being NaN, with the classes the message names. */
    private static final Map<String, String[]> NODEF = new HashMap<>();

    static {
        for (String name : new String[] {"circle_radius", "circle_centre", "ellipse_axis"}) {
            String cls = name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1, name.indexOf('_'));
            NODEF.put(name + "_mapped_zoom", new String[] {cls, "ZoomMap"});
        }
        for (String name : new String[] {"_overlap_box", "_overlap_far_box", "_overlap_circle"}) {
            NODEF.put("circle_point" + name, new String[] {"Box", "CmpMap"});
        }
    }

    /** The points each case tests, as x, y pairs; all finite. */
    private static final double[] TEST = {
        1.0, 2.0, 50.0, 50.0, 0.0, 0.0, -1.0, -1.0, 0.1, 0.1, 0.5, 0.25, 0.0, 0.5, 3.0, 0.5, 0.5, 3.0, 1.0e300, 0.5
    };

    /** The text of {@code s}, or the probe's text for the error it throws. */
    private static String text(Supplier<String> s) {
        try {
            return s.get();
        } catch (AstException e) {
            StringBuilder sb = new StringBuilder();
            for (String line : e.getMsgText().split("\n", -1)) {
                sb.append("!  ").append(line).append('\n');
            }
            return sb.append("status ").append(e.getStatus()).append('\n').toString();
        }
    }

    private static String g(double v) {
        return CFormat.format("%.17g", v);
    }

    private static String tran(Region r) {
        return RegionProbeText.tran(r, 2, TEST);
    }

    private static String mesh(String label, double[][] m) {
        int n = m[0].length;
        StringBuilder sb = new StringBuilder(label).append(' ').append(n);
        for (double[] axis : m) {
            for (int i = 0; i < n; i++) {
                sb.append(' ').append(g(axis[i]));
            }
        }
        return sb.append('\n').toString();
    }

    private static String mask(Region r, boolean inside) {
        return RegionProbeText.mask(r, null, inside, new int[] {0, 0}, new int[] {5, 4});
    }

    private static Box box2(double x1, double y1, double x2, double y2) {
        return new Box(new Frame(2), 1, new double[] {x1, y1}, new double[] {x2, y2}, null);
    }

    private static String overlap(Region a, Region b) {
        return text(() -> {
            int ab = a.overlap(b);
            int ba = b.overlap(a);
            return "overlap " + ab + " " + ba + "\n";
        });
    }

    /**
     * Checks a case against C, or, for a case in {@link #NODEF}, against the error Java gives, and
     * for one in {@link #BAD_POINTS} or {@link #BAD_BOUNDS}, against C's text with each NaN of a
     * {@code points} or a {@code bounds} line written as {@code AST__BAD}.
     */
    private static void checkCase(String name, String actual) {
        String[] nodef = NODEF.get(name);
        if (nodef != null) {
            checkText(nodefText(nodef[0], nodef[1]), actual, name);
        } else if (BAD_POINTS.contains(name) || BAD_BOUNDS.contains(name)) {
            String nans = BAD_POINTS.contains(name) ? "points " : "bounds ";
            StringBuilder want = new StringBuilder();
            for (String line : PROBE.get(name).split("\n", -1)) {
                if (line.isEmpty() || line.startsWith("!! ")) {
                    continue;
                }
                want.append(line.startsWith(nans) ? line.replace(" nan", " " + g(AstObject.AST__BAD)) : line)
                        .append('\n');
            }
            checkText(want.toString(), actual, name);
        } else if (JAVA.containsKey(name)) {
            checkText(JAVA.get(name), actual, name);
        } else {
            check(PROBE, name, actual);
        }
    }

    /** The error Java gives where its Mapping makes a NaN bad. */
    private static String nodefText(String cls, String map) {
        return "!  astMapRegion(" + cls + "): The region which results from using the supplied " + map
                + " to transform the supplied " + cls + " is undefined.\nstatus " + AstException.AST__NODEF + "\n";
    }

    /**
     * The error region.c's {@code OverlapX} reports (7348) when neither Region gives a mesh it can
     * use: Java's, where the meshes of two Regions at infinity are made bad by the Mappings that
     * carry them into each other's Frame.
     */
    private static String neither(String a, String b) {
        return "!  astOverlap(Region): Neither of the two supplied Regions (classes " + a + " and " + b
                + ") has a finite boundary.\n!  The current implementation of astOverlap cannot determine the overlap"
                + " between two Regions unless at least one of them has a finite boundary.\nstatus "
                + AstException.AST__INTER + "\n";
    }

    /**
     * The cases where Java gives another result than C's, with Java's text, each a consequence of
     * "Infinite input coordinates" ({@code docs/rust-c-differences.md}), by which a NaN is bad: the
     * NaN meshes of two Regions at infinity, carried into each other's Frame, are bad, so their overlap ends at region.c's
     * "Neither ... has a finite boundary" ({@code AST__INTER}) where C answers 1 or reaches its
     * other {@code AST__INTER}, "cannot determine the overlap"; and a Box or a Circle carried by a
     * Mapping, in a mask, a Prism or an overlap, is {@code AST__NODEF}, where C answers, or gives
     * its own {@code AST__INTER} for a Box with no boundary mesh.
     */
    private static final Map<String, String> JAVA = new HashMap<>();

    static {
        JAVA.put("pair_circle_radius_ellipse_axis", neither("Circle", "Ellipse") + neither("Ellipse", "Circle"));
        JAVA.put("pair_box_whole_circle_radius", neither("Box", "Circle") + neither("Circle", "Box"));
        JAVA.put("pair_box_corners_circle_radius", neither("Box", "Circle") + neither("Circle", "Box"));
        JAVA.put("pair_box_corners_circle_point", nodefText("Box", "CmpMap") + nodefText("Box", "CmpMap"));
        JAVA.put("maskzoom_box_whole", nodefText("Box", "ZoomMap"));
        JAVA.put("maskzoom_circle_radius", nodefText("Circle", "ZoomMap"));
        JAVA.put("prism_circle_radius", nodefText("Circle", "UnitMap"));
        JAVA.put("prism_box_whole", nodefText("Box", "UnitMap"));
        // A mesh point that is NaN on the first axis in C is bad in Java, and left out of the bounds.
        JAVA.put(
                "circle_point_mapped_zoom",
                PROBE.get("circle_point_mapped_zoom").replace("bounds nan -inf", "bounds -inf -inf"));
    }

    /** Every case of the probe for the Region {@code make} gives. */
    private static void checkCases(String name, Supplier<Region> make) {
        Region p = make.get();
        checkCase(
                name,
                text(() -> points(p))
                        + text(() -> bounded(p))
                        + text(() -> bounds(p))
                        + text(() -> tran(p))
                        + text(() -> unc(p, true))
                        + text(() -> mesh("mesh", p.regMesh())));
        checkCase(name + "_grid", text(() -> mesh("grid", p.regGrid())));
        Region q = (Region) p.copy();
        q.negate();
        checkCase(name + "_negated", text(() -> tran(q)) + text(() -> bounded(q)));
        Region open = (Region) p.copy();
        open.setClosed(false);
        checkCase(name + "_open", text(() -> tran(open)));
        checkCase(name + "_mask", text(() -> mask(p, true) + mask(p, false)));
        checkCase(name + "_overlap_self", overlap(p, p));
        checkCase(name + "_overlap_box", overlap(p, box2(0.0, 0.0, 1.0, 1.0)));
        checkCase(name + "_overlap_far_box", overlap(p, box2(10.0, 10.0, 11.0, 11.0)));
        checkCase(name + "_overlap_circle", overlap(p, new Circle(new Frame(2), new double[] {0.2, 0.2}, 0.1, null)));
        checkCase(name + "_mapped_zoom", text(() -> {
            Region u = p.mapRegionInto(new ZoomMap(2, 2.0), new Frame(2));
            StringBuilder sb = new StringBuilder(text(() -> tran(u)))
                    .append(text(() -> bounds(u)))
                    .append(text(() -> points(u)));
            return sb.append(text(() -> {
                        Region v = (Region) u.simplify();
                        return "class " + v.astClass() + "\n" + (v.getNegated() ? "negated 1\n" : "negated 0\n")
                                + points(v) + tran(v);
                    }))
                    .toString();
        }));
        checkCase(name + "_simplify", text(() -> {
            Region v = (Region) p.simplify();
            return "class " + v.astClass() + "\n" + points(v);
        }));
        String dump = ChannelText.dump(p);
        checkCase(name + "_dump", dump);
        checkCase(name + "_reload", text(() -> ChannelText.read(dump).toString()));
    }

    @Test
    void boxesMatchC() {
        checkCases("box_corners", () -> box2(0.0, 0.0, INF, 1.0));
        checkCases(
                "box_centre", () -> new Box(new Frame(2), 0, new double[] {0.0, 0.0}, new double[] {INF, 1.0}, null));
        checkCases("box_negative", () -> box2(-INF, -INF, 1.0, 1.0));
    }

    @Test
    void circlesMatchC() {
        checkCases("circle_radius", () -> new Circle(new Frame(2), new double[] {0.0, 0.0}, INF, null));
        checkCases("circle_centre", () -> new Circle(new Frame(2), new double[] {INF, 0.0}, 1.0, null));
        checkCases(
                "circle_point",
                () -> new Circle(new Frame(2), 0, new double[] {0.0, 0.0}, new double[] {INF, 0.0}, null));
    }

    @Test
    void ellipsesMatchC() {
        checkCases(
                "ellipse_axis",
                () -> new Ellipse(
                        new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {INF, 1.0}, new double[] {0.0}, null));
        checkCases(
                "ellipse_point",
                () -> new Ellipse(
                        new Frame(2),
                        0,
                        new double[] {0.0, 0.0},
                        new double[] {INF, 0.0},
                        new double[] {0.0, 1.0},
                        null));
        checkCases(
                "ellipse_centre",
                () -> new Ellipse(
                        new Frame(2), 1, new double[] {INF, 0.0}, new double[] {1.0, 0.5}, new double[] {0.3}, null));
    }

    private static Region boxWhole() {
        return box2(-INF, -INF, INF, INF);
    }

    private static Region circleRadius() {
        return new Circle(new Frame(2), new double[] {0.0, 0.0}, INF, null);
    }

    /** The overlap of two Regions, each way, as the probe's {@code pair} writes it. */
    private static String pair(Region a, Region b) {
        return text(() -> "overlap " + a.overlap(b) + "\n") + text(() -> "overlap " + b.overlap(a) + "\n");
    }

    /**
     * Two such Regions together, masks through a Mapping and Prisms: one case of each way Java
     * and C part ({@link #JAVA}), and one where they agree (two Boxes, C's own {@code AST__INTER}).
     */
    @Test
    void pairsMasksAndPrismsMatchCOrTheBadNanRule() {
        Region ellipseAxis = new Ellipse(
                new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {INF, 1.0}, new double[] {0.0}, null);
        Region corners = box2(0.0, 0.0, INF, 1.0);
        checkCase("pair_circle_radius_ellipse_axis", pair(circleRadius(), ellipseAxis));
        checkCase("pair_box_whole_circle_radius", pair(boxWhole(), circleRadius()));
        checkCase("pair_box_corners_circle_radius", pair(corners, circleRadius()));
        checkCase(
                "pair_box_corners_circle_point",
                pair(corners, new Circle(new Frame(2), 0, new double[] {0.0, 0.0}, new double[] {INF, 0.0}, null)));
        checkCase(
                "pair_box_corners_box_centre",
                pair(corners, new Box(new Frame(2), 0, new double[] {0.0, 0.0}, new double[] {INF, 1.0}, null)));
        checkCase("maskzoom_box_whole", text(() -> maskZoom(boxWhole())));
        checkCase("maskzoom_box_corners", text(() -> maskZoom(corners)));
        checkCase("maskzoom_circle_radius", text(() -> maskZoom(circleRadius())));
        checkCase("prism_circle_radius", text(() -> bounds(prism(circleRadius()))));
        checkCase("prism_box_whole", text(() -> bounds(prism(boxWhole()))));
    }

    private static String maskZoom(Region r) {
        return RegionProbeText.mask(r, new ZoomMap(2, 2.0), true, new int[] {0, 0}, new int[] {5, 4});
    }

    private static Region prism(Region r) {
        return new Prism(r, new Interval(new Frame(1), new double[] {0.0}, new double[] {1.0}, null));
    }
}
