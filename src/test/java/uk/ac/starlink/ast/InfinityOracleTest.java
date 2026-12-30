package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Infinite coordinates and infinite terms through the Mappings, against the C library: an infinite
 * value is a number, for which each Mapping gives what C's arithmetic gives, and a NaN that
 * arithmetic makes is bad. Translation of Rust {@code tests/test_infinity_oracle.rs}; the expected
 * values, {@code oracle/infinity.json}, are what C's {@code astTranN} gave, with NaN, which C leaves
 * in place by default, written as {@code AST__BAD}.
 */
class InfinityOracleTest {

    private static final double INF = Double.POSITIVE_INFINITY;

    /** The number of cases the probe writes: a shorter table is a truncated one. */
    private static final int NCASE = 61;

    /** The input points, one row per input axis, as in the probe. */
    private static final double[][] POINTS = {
        {INF, -INF, 2.0, 0.0},
        {1.0, 0.0, INF, -INF},
        {5.0, INF, -INF, 0.5},
        {0.5, -INF, 1.0, INF},
        {-2.0, 3.0, INF, 0.25},
    };

    private static Mapping shift(double... s) {
        return new ShiftMap(s);
    }

    private static Mapping win() {
        return new WinMap(
                2, new double[] {0.0, 1.0}, new double[] {1.0, 3.0}, new double[] {2.0, 0.0}, new double[] {4.0, -4.0});
    }

    private static Mapping permInf() {
        return new PermMap(2, new int[] {1, 3}, 3, new int[] {1, -1, 2}, new double[] {INF});
    }

    private static Mapping series(Mapping a, Mapping b) {
        return new CmpMap(a, b, true);
    }

    private static SplineMap spline() {
        double[] t = {-1100.0, -1100.0, 0.0, 1100.0, 1100.0};
        return new SplineMap(
                2,
                2,
                3,
                3,
                t,
                t,
                new double[] {-979.0, 0.0, 979.0, -1100.0, 0.0, 1100.0, -1221.0, 0.0, 1221.0},
                new double[] {-1039.5, -1100.0, -1160.5, 0.0, 0.0, 0.0, 1039.5, 1100.0, 1160.5});
    }

    private static Mapping grism() {
        GrismMap map = new GrismMap();
        map.setGrismNR(1.2);
        map.setGrismNRP(0.01);
        map.setGrismWaveR(5.0e-7);
        map.setGrismAlpha(0.1);
        map.setGrismG(1000.0);
        map.setGrismM(1);
        map.setGrismEps(0.05);
        map.setGrismTheta(0.2);
        return map;
    }

    /** The Mapping the probe builds for {@code name}. */
    private static Mapping build(String name) {
        switch (name) {
            case "unit":
                return new UnitMap(2);
            case "zoom":
                return new ZoomMap(2, 2.0);
            case "zoom_inf":
                return new ZoomMap(2, INF);
            case "shift":
                return shift(1.0, -3.0);
            case "shift_inf":
                return shift(INF, 2.0);
            case "win":
                return win();
            case "win_inf":
                return new WinMap(
                        2,
                        new double[] {1.0e-300, 0.0},
                        new double[] {2.0e-300, 1.0},
                        new double[] {0.0, 0.0},
                        new double[] {1.0e300, 1.0});
            case "matrix_full":
                return new MatrixMap(2, 2, new double[][] {{1.0, 2.0}, {0.0, 3.0}});
            case "matrix_diag":
                return new MatrixMap(2, 2, new double[] {2.0, -0.5});
            case "matrix_unit":
                return new MatrixMap(2, 2, new double[] {1.0, 1.0});
            case "matrix_full_inf":
                return new MatrixMap(2, 2, new double[][] {{INF, 1.0}, {0.0, 1.0}});
            case "perm_swap":
                return new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null);
            case "perm_inf":
                return permInf();
            case "zoom_inf_then_shift":
                return series(new ZoomMap(2, INF), shift(1.0, -3.0));
            case "shift_inf_then_zoom":
                return series(shift(INF, 2.0), new ZoomMap(2, 2.0));
            case "perm_inf_then_zoom":
                return series(permInf(), new ZoomMap(3, 2.0));
            case "win_then_shift_inf":
                return series(win(), shift(INF, 2.0));
            case "wcs_tan":
                return new WcsMap(2, WcsMap.AST__TAN, 1, 2);
            case "wcs_car":
                return new WcsMap(2, WcsMap.AST__CAR, 1, 2);
            case "wcs_cea":
                return new WcsMap(2, WcsMap.AST__CEA, 1, 2);
            case "sph":
                return new SphMap();
            case "sla_fk45z": {
                SlaMap map = new SlaMap();
                map.add("FK45Z", new double[] {1950.0});
                return map;
            }
            case "time_mjdtojd": {
                TimeMap map = new TimeMap();
                map.timeAdd("MJDTOJD", new double[] {0.0, 0.0});
                return map;
            }
            case "pcd":
                return new PcdMap(2.0e-3, new double[] {0.5, -0.5});
            case "grism":
                return grism();
            case "lut":
                return new LutMap(new double[] {1.0, 2.0, 4.0, 8.0}, 1.0, 1.0);
            case "spec_frtowv": {
                SpecMap map = new SpecMap(1, 0);
                map.specAdd("FRTOWV", new double[0]);
                return map;
            }
            case "dss_zoom":
                return (Mapping) ChannelText.read(Fixtures.read("simplify/dssmap_zoom_no_merge.map"));
            case "spline":
                return spline();
            case "unitnorm_4_inf_centre":
                return new UnitNormMap(4, new double[] {INF, 0.0, 1.0, 0.0});
            case "unitnorm_3_inf_centre":
                return new UnitNormMap(3, new double[] {INF, 1.0, 5.0});
            default:
                throw new IllegalArgumentException("No Mapping for case " + name);
        }
    }

    private static double[][] rows(JsonNode axes) {
        double[][] out = new double[axes.size()][];
        for (int k = 0; k < out.length; k++) {
            out[k] = new double[axes.get(k).size()];
            for (int p = 0; p < out[k].length; p++) {
                out[k][p] = ProbeData.toDouble(axes.get(k).get(p));
            }
        }
        return out;
    }

    private static double[][] input(Mapping map, boolean forward) {
        return Arrays.copyOf(POINTS, forward ? map.getNin() : map.getNout());
    }

    /** The cases whose arithmetic uses the maths library, which is not the same library as C's. */
    private static final Set<String> LIBM =
            new HashSet<>(Arrays.asList("grism", "sph", "sla_fk45z", "wcs_tan", "wcs_car", "wcs_cea"));

    /** Whether each value is C's, bit for bit, or, for {@link #LIBM} cases, a non-zero one to within its rounding. */
    private static boolean matches(String name, double[][] got, double[][] want) {
        if (got.length != want.length) {
            return false;
        }
        for (int k = 0; k < want.length; k++) {
            for (int p = 0; p < want[k].length; p++) {
                double w = want[k][p];
                double g = got[k][p];
                boolean rounding = LIBM.contains(name) && w != 0.0 && CValues.withinLibmRounding(g, w);
                if (Double.compare(g, w) != 0 && !rounding) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void check(List<String> failures, String what, double[][] got, double[][] want) {
        if (!matches(what.substring(0, what.indexOf(' ')), got, want)) {
            failures.add(what + ": got " + Arrays.deepToString(got) + ", C gives " + Arrays.deepToString(want));
        }
    }

    private static void checkMapping(
            List<String> failures, String what, Mapping map, boolean forward, double[][] want) {
        double[][] in = input(map, forward);
        check(failures, what + " transform", map.transform(in, 4, forward), want);
        check(failures, what + " NaN protocol", map.transformNanProtocol(in, 4, forward), want);
    }

    @Test
    void mappingsGiveCArithmeticForInfinities() {
        JsonNode cases = ProbeData.load("infinity").get("CASES");
        assertEquals(NCASE, cases.size());
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases) {
            String name = c.get("name").textValue();
            boolean forward = c.get("forward").booleanValue();
            String what = name + " forward=" + forward;
            Mapping map = build(name);
            checkMapping(failures, what, map, forward, rows(c.get("out")));
            Mapping simp = map.simplify();
            if (!simp.astClass().equals(c.get("simplified_class").textValue())) {
                failures.add(what + " simplified to " + simp.astClass() + ", C gives " + c.get("simplified_class"));
            }
            checkMapping(failures, what + " simplified", simp, forward, rows(c.get("simplified_out")));
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** An infinite point changes no other point, whatever its place among them. */
    @ParameterizedTest
    @ValueSource(ints = {1, 7, 1000})
    void anInfinitePointLeavesItsNeighboursAlone(int npoint) {
        Set<String> names = new HashSet<>();
        for (JsonNode c : ProbeData.load("infinity").get("CASES")) {
            names.add(c.get("name").textValue());
        }
        // Its inverse of a point depends on the others: see splineInverseDependsOnTheOtherPointsAsInC.
        names.remove("spline");
        for (String name : names) {
            for (boolean forward : new boolean[] {true, false}) {
                Mapping map = build(name);
                if (!(forward ? map.getTranForward() : map.getTranInverse())) {
                    continue;
                }
                double[][] in = new double[forward ? map.getNin() : map.getNout()][npoint];
                for (int k = 0; k < in.length; k++) {
                    for (int p = 0; p < npoint; p++) {
                        in[k][p] = 0.1 + 0.01 * k + 1.0e-4 * p;
                    }
                }
                double[][] plain = map.transform(in, npoint, forward);
                for (int at : new int[] {0, npoint / 2, npoint - 1}) {
                    double[][] odd = new double[in.length][];
                    double[][] one = new double[in.length][1];
                    for (int k = 0; k < in.length; k++) {
                        odd[k] = in[k].clone();
                        odd[k][at] = k == 0 ? INF : in[k][at];
                        one[k][0] = odd[k][at];
                    }
                    double[][] got = map.transform(odd, npoint, forward);
                    double[][] alone = map.transform(one, 1, forward);
                    for (int k = 0; k < got.length; k++) {
                        double[] want = plain[k].clone();
                        want[at] = alone[k][0];
                        assertTrue(
                                Arrays.equals(want, got[k]),
                                name + " forward=" + forward + " axis " + (k + 1) + " infinite at " + at + " of "
                                        + npoint);
                    }
                }
            }
        }
    }

    /** {@code astTranGrid} keeps an infinite output. */
    @Test
    void tranGridKeepsAnInfinity() {
        JsonNode consts = ProbeData.load("infinity");
        Mapping map = shift(INF, 1.0);
        assertRows(
                consts.get("SHIFT_INF_GRID"), map.tranGrid(2, new int[] {1, 1}, new int[] {2, 3}, 0.0, 100, true, 2));
    }

    /**
     * {@code astMapBox} of a TAN WcsMap over a box that reaches the native equator: the projection
     * overflows there to an infinite coordinate, so the range of the first output is infinite.
     */
    @Test
    void mapBoxReachesAnInfiniteProjectionAsInC() {
        Mapping map = build("wcs_tan");
        JsonNode want = ProbeData.load("infinity").get("TAN_MAP_BOX");
        for (int k = 0; k < 2; k++) {
            double[] got = map.mapBox(new double[] {-1.0, -1.0}, new double[] {1.0, 1.0}, true, k + 1, null, null);
            assertEquals(
                    Arrays.toString(new double[] {
                        ProbeData.toDouble(want.get(k).get(0)),
                        ProbeData.toDouble(want.get(k).get(1))
                    }),
                    Arrays.toString(got),
                    "output " + (k + 1));
        }
    }

    /**
     * The inverse of a SplineMap gives an infinite target that converges at once a different value
     * alone than among points that still iterate, as in C, which moves every guess into the domain
     * of the knots at the start of each iteration.
     */
    @Test
    void splineInverseDependsOnTheOtherPointsAsInC() {
        JsonNode consts = ProbeData.load("infinity");
        Mapping map = spline();
        double[][] in = input(map, false);
        assertRows(consts.get("SPLINE_INVERSE_TOGETHER"), map.transform(in, 4, false));
        double[][] alone = new double[2][4];
        for (int p = 0; p < 4; p++) {
            double[][] out = map.transform(new double[][] {{in[0][p]}, {in[1][p]}}, 1, false);
            alone[0][p] = out[0][0];
            alone[1][p] = out[1][0];
        }
        assertRows(consts.get("SPLINE_INVERSE_ALONE"), alone);
    }

    /** Points of {@code nin} coordinates that mix both infinities with numbers, a NaN and the bad value. */
    private static double[][] oddPoints(int nin) {
        double[][] in = new double[nin][];
        for (int k = 0; k < nin; k++) {
            in[k] = new double[] {
                INF,
                -INF,
                k % 2 == 0 ? INF : 0.3,
                k % 2 == 1 ? -INF : 0.2,
                k == 0 ? AstObject.AST__BAD : INF,
                k == 0 ? Double.NaN : -INF,
                0.25
            };
        }
        return in;
    }

    /**
     * The points of the simplification corpus whose transformation depends on the points given with
     * them, as it does in C, as fixture, then the indices into {@link #oddPoints}: the inverses of
     * SplineMaps ({@link #splineInverseDependsOnTheOtherPointsAsInC}).
     */
    private static final Set<String> TOGETHER = new HashSet<>(Arrays.asList(
            "neg_spline_nonspline_neighbour.map 1",
            "neg_spline_nonspline_neighbour.map 2",
            "neg_spline_nonspline_neighbour.map 3",
            "neg_spline_parallel.map 1",
            "neg_spline_parallel.map 2",
            "neg_spline_parallel.map 3",
            "neg_spline_same_direction.map 1"));

    /** The number of transformations the Mappings of the corpus define. */
    private static final int CORPUS_TRANSFORMS = 1013;

    /**
     * Every Mapping of the simplification corpus takes infinite coordinates without giving a NaN,
     * gives the same through the NaN protocol, inside its compound Mappings too, where it writes NaN
     * and never AST__BAD, and gives each point the same alone as among the others.
     */
    @Test
    void infiniteInputsKeepTheOutputContractForEveryClass() throws IOException {
        List<Path> paths;
        try (Stream<Path> files = Files.list(Fixtures.root().resolve("simplify"))) {
            paths = files.filter(f -> f.toString().endsWith(".map")).sorted().collect(Collectors.toList());
        }
        List<String> failures = new ArrayList<>();
        Set<String> dependent = new HashSet<>();
        int checked = 0;
        for (Path path : paths) {
            String name = path.getFileName().toString();
            Mapping map = (Mapping) ChannelText.read(Fixtures.read("simplify/" + name));
            for (boolean forward : new boolean[] {true, false}) {
                if (forward ? map.getTranForward() : map.getTranInverse()) {
                    checkContract(failures, dependent, name, map, forward);
                    checked++;
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertEquals(TOGETHER, dependent);
        assertEquals(CORPUS_TRANSFORMS, checked);
    }

    private static void checkContract(
            List<String> failures, Set<String> dependent, String name, Mapping map, boolean forward) {
        String what = name + " forward=" + forward;
        double[][] in = oddPoints(forward ? map.getNin() : map.getNout());
        int npoint = in[0].length;
        double[][] direct = map.transform(in, npoint, forward);
        for (double[] axis : direct) {
            if (Arrays.stream(axis).anyMatch(Double::isNaN)) {
                failures.add(what + ": a NaN output: " + Arrays.toString(axis));
            }
        }
        double[][] nan = map.transformNanProtocol(in, npoint, forward);
        if (!Arrays.deepEquals(direct, nan)) {
            failures.add(
                    what + ": transform " + Arrays.deepToString(direct) + ", NaN protocol " + Arrays.deepToString(nan));
        }
        // A Mapping given what this one writes on the NaN path would take an AST__BAD for a number,
        // which transformNanProtocol does not show.
        double[][] nanIn = Arrays.stream(in)
                .map(axis -> Arrays.stream(axis)
                        .map(v -> v == AstObject.AST__BAD ? Double.NaN : v)
                        .toArray())
                .toArray(double[][]::new);
        double[][] raw = new double[direct.length][npoint];
        map.transformIntoNan(nanIn, npoint, forward, raw);
        for (double[] axis : raw) {
            if (Arrays.stream(axis).anyMatch(v -> v == AstObject.AST__BAD)) {
                failures.add(what + ": AST__BAD on the NaN path: " + Arrays.toString(axis));
            }
        }
        for (int p = 0; p < npoint; p++) {
            double[][] one = new double[in.length][];
            for (int k = 0; k < in.length; k++) {
                one[k] = new double[] {in[k][p]};
            }
            double[][] alone = map.transform(one, 1, forward);
            for (int k = 0; k < direct.length; k++) {
                if (Double.compare(alone[k][0], direct[k][p]) != 0) {
                    String key = name + " " + p;
                    dependent.add(key);
                    if (forward || !TOGETHER.contains(key)) {
                        failures.add(what + " point " + p + " axis " + (k + 1) + ": alone " + alone[k][0]
                                + ", among others " + direct[k][p]);
                    }
                }
            }
        }
    }

    private static void assertRows(JsonNode want, double[][] got) {
        assertEquals(Arrays.deepToString(rows(want)), Arrays.deepToString(got));
    }
}
