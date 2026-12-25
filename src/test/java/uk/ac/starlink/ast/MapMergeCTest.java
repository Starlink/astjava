package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;

/**
 * Simplifying a Mapping does not change what it does: a translation of C {@code
 * ast_tester/testmapmerge.c}, through Rust {@code tests/test_mapmerge.rs}. Each case is a small
 * Mapping for which one class's merge or swap step gave a Mapping that was not equivalent, or
 * reported an error. The case names are C's, and there is one test for each of the 52 cases of
 * the C program.
 *
 * <p>Divergences from the C test:
 *
 * <ul>
 *   <li>As in Rust's translation, each simplified Mapping's shape (its class, and for a CmpMap
 *       the kind of composition and the classes and Invert values of its two components, as
 *       {@link Mapping#decompose} gives them) is compared with the shape the C library gives at
 *       the pinned commit, so that a merge C refuses cannot pass by giving an equivalent Mapping
 *       of another shape.
 *   <li>Rust's two cases that are not in the C test, a diagonal MatrixMap with a zero on its
 *       diagonal, inverted and in parallel with a WinMap or a MatrixMap, which C's merges leave
 *       alone, are added with Rust's shapes, which came from the C library.
 * </ul>
 */
class MapMergeCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** The number of positions used to compare two Mappings. */
    private static final int NPOINT = 3;

    private static final double[] CON3 = {0.1, 0.2, 5.0, 0.3, 0.4, 7.0};
    private static final double[] GENERAL = {1.0, 2.0, 3.0, 4.0};
    private static final double[] SINGULAR = {1.0, 2.0, 2.0, 4.0};
    private static final double[] DIAG2 = {2.0, 3.0};
    private static final double[] WIN_INA = {0.0, 0.0, 0.0};
    private static final double[] WIN_INB = {1.0, 2.0, 3.0};
    private static final double[] WIN_OUTA = {5.0, 6.0, 7.0};
    private static final double[] WIN_OUTB = {6.0, 9.0, 12.0};

    /**
     * {@code ncoord} coordinates of {@code NPOINT} small positive positions, which every
     * projection used here can project and deproject.
     */
    private static double[][] positions(int ncoord) {
        double[][] in = new double[ncoord][NPOINT];
        for (int coord = 0; coord < ncoord; coord++) {
            for (int point = 0; point < NPOINT; point++) {
                in[coord][point] = 0.11 + 0.07 * coord + 0.05 * point;
            }
        }
        return in;
    }

    /** Both bad, or equal to within a small fraction of their size. */
    private static boolean agree(double a, double b) {
        if (a == BAD || b == BAD) {
            return a == b;
        }
        return Math.abs(a - b) <= 1.0e-9 * Math.max(1.0, Math.max(Math.abs(a), Math.abs(b)));
    }

    /** C's {@code compare}: one direction of {@code map} and {@code simp}; nothing if {@code map} lacks it. */
    private static void compare(Mapping map, Mapping simp, boolean forward, double[][] in) {
        String dir = forward ? "forward" : "inverse";
        if (!(forward ? map.getTranForward() : map.getTranInverse())) {
            return;
        }
        assertTrue(forward ? simp.getTranForward() : simp.getTranInverse(), "the " + dir + " transformation was lost");
        int nin = forward ? map.getNin() : map.getNout();
        int nout = forward ? map.getNout() : map.getNin();
        double[][] input = in == null ? positions(nin) : in;
        double[][] out1 = map.tranP(NPOINT, nin, input, forward, nout);
        double[][] out2 = simp.tranP(NPOINT, nin, input, forward, nout);
        for (int c = 0; c < nout; c++) {
            for (int p = 0; p < NPOINT; p++) {
                double a = out1[c][p];
                double b = out2[c][p];
                if (!agree(a, b)) {
                    fail(dir + " coordinate " + (c + 1) + " of position " + (p + 1) + " was " + a + " and is " + b
                            + " after simplifying");
                }
            }
        }
    }

    /**
     * The class of {@code m} and, for a CmpMap, the kind of composition and the classes and Invert
     * values of its components, as the C probe that Rust's shapes came from prints them.
     */
    private static String shape(Mapping m) {
        String name = m.astClass();
        if (!(m instanceof CmpMap)) {
            return name;
        }
        boolean[] series = new boolean[1];
        boolean[] inverts = new boolean[2];
        Mapping[] parts = m.decompose(series, inverts);
        return name + " " + (series[0] ? "series" : "parallel") + "(" + parts[0].astClass() + (inverts[0] ? "^-1" : "")
                + "," + parts[1].astClass() + (inverts[1] ? "^-1" : "") + ")";
    }

    /**
     * C's {@code check}: simplify {@code map}, and require no error, the same numbers of inputs
     * and outputs, the same transformations at the positions {@code fwd} and {@code inv} (C's
     * {@code positions} where null), and the shape C gives.
     */
    private static Mapping check(Mapping map, String expectedShape, double[][] fwd, double[][] inv) {
        Mapping simp = map.simplify();
        assertEquals(map.getNin(), simp.getNin(), "the number of inputs changed");
        assertEquals(map.getNout(), simp.getNout(), "the number of outputs changed");
        compare(map, simp, true, fwd);
        compare(map, simp, false, inv);
        assertEquals(expectedShape, shape(simp), "the simplified Mapping's shape");
        return simp;
    }

    /** C's {@code check_equal}: {@code astEqual} gives {@code expected} in either order. */
    private static void checkEqual(Mapping a, Mapping b, boolean expected) {
        assertEquals(expected, a.astEqual(b), "a equal to b");
        assertEquals(expected, b.astEqual(a), "b equal to a");
    }

    private static CmpMap series(Mapping a, Mapping b) {
        return new CmpMap(a, b, true);
    }

    private static CmpMap parallel(Mapping a, Mapping b) {
        return new CmpMap(a, b, false);
    }

    /**
     * C's {@code check_cancel}: that the inverse of a WcsMap with the attributes {@code attrs1}, followed by
     * one with the attributes {@code attrs2}, simplifies to a UnitMap if {@code cancel}, and only then.
     */
    private void cancel(String what, int type, String attrs1, String attrs2, boolean cancel) {
        add(what, () -> {
            WcsMap wcs1 = wcs(2, type);
            wcs1.set(attrs1);
            WcsMap wcs2 = wcs(2, type);
            wcs2.set(attrs2);
            check(series(inverted(wcs1), wcs2), cancel ? "UnitMap" : "CmpMap series(WcsMap^-1,WcsMap)", null, null);
        });
    }

    private static <T extends Mapping> T inverted(T m) {
        m.invert();
        return m;
    }

    /** A Mapping with one input that no neighbour can absorb, and an inverse. */
    private static Mapping nonlinear() {
        return mathmap("y=exp(x)", "x=log(y)");
    }

    private static MathMap mathmap(String fwd, String inv) {
        return new MathMap(1, 1, new String[] {fwd}, new String[] {inv});
    }

    /** A SwitchMap with one input and one output that always uses {@code route}. */
    private static SwitchMap switchmap(Mapping route) {
        return new SwitchMap(mathmap("r=1", "a"), mathmap("a", "r=1"), new Mapping[] {route});
    }

    private static MatrixMap matrix(double[] m) {
        return new MatrixMap(2, 2, new double[][] {{m[0], m[1]}, {m[2], m[3]}});
    }

    private static MatrixMap diagonal(int nin, int nout, double[] d) {
        return new MatrixMap(nin, nout, d);
    }

    private static WcsMap wcs(int ncoord, int type) {
        return new WcsMap(ncoord, type, 1, 2);
    }

    private static WinMap winmap(int n, double[] ina, double[] inb, double[] outa, double[] outb) {
        return new WinMap(n, ina, inb, outa, outb);
    }

    private static WinMap win2() {
        return winmap(2, WIN_INA, WIN_INB, WIN_OUTA, WIN_OUTB);
    }

    private static WinMap win3() {
        return winmap(3, WIN_INA, WIN_INB, WIN_OUTA, WIN_OUTB);
    }

    /** The WinMap {@code test_winmap} puts beside two MathMaps. */
    private static WinMap winScaled() {
        return winmap(
                2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {3.0, 4.0}, new double[] {4.0, 6.0});
    }

    private final List<DynamicTest> cases = new ArrayList<>();

    private void add(String name, Executable c) {
        cases.add(DynamicTest.dynamicTest(name, c));
    }

    @TestFactory
    List<DynamicTest> simplifyingDoesNotChangeAMapping() {
        permMaps();
        permMapsBeforeParallelMappings();
        wcsMaps();
        polyMap();
        timeMap();
        matrixMaps();
        winMaps();
        mathMaps();
        assertEquals(52, cases.size(), "the cases of testmapmerge.c");
        notInTheCTest();
        return cases;
    }

    /** C's {@code test_permmap}. */
    private void permMaps() {
        add("a PermMap with no outperm array", () -> {
            PermMap perm = new PermMap(1, new int[] {-1}, 2, null, new double[] {9.0});
            double[][] out = perm.tranP(1, 1, new double[][] {{5.0}}, true, 2);
            assertEquals(5.0, out[0][0]);
            assertEquals(BAD, out[1][0]);
        });
        add("PermMap with no outperm array, then a PermMap", () -> {
            PermMap perm = new PermMap(1, new int[] {-1}, 2, null, new double[] {9.0});
            check(series(perm, new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null)), "PermMap", null, null);
        });
        add(
                "PermMap with no inperm array",
                () -> check(new PermMap(2, null, 1, new int[] {-1}, new double[] {9.0}), "PermMap", null, null));
        add("inverted CmpMap of an inverted PermMap and a ZoomMap", () -> {
            PermMap perm = inverted(new PermMap(3, new int[] {1, 2, 0}, 2, new int[] {1, 2}, null));
            check(inverted(series(perm, new ZoomMap(3, 2.0))), "CmpMap series(ZoomMap,PermMap)", null, null);
        });
    }

    /** C's {@code test_permmap_parallel}. */
    private void permMapsBeforeParallelMappings() {
        add("constant PermMap, then a WcsMap and ZoomMap in parallel", () -> {
            Mapping par = parallel(wcs(2, WcsMap.AST__TAN), new ZoomMap(1, 3.0));
            PermMap perm = new PermMap(3, new int[] {-1, -2, -3}, 3, new int[] {-4, -5, -6}, CON3);
            check(series(perm, par), "CmpMap series(PermMap,CmpMap)", null, null);
        });
        add("constant PermMap with bad inputs, then a WcsMap and ZoomMap in parallel", () -> {
            Mapping par = parallel(wcs(2, WcsMap.AST__TAN), new ZoomMap(1, 3.0));
            PermMap perm = new PermMap(3, new int[] {0, 0, 0}, 3, new int[] {-4, -5, -6}, CON3);
            check(series(perm, par), "CmpMap series(PermMap,CmpMap)", null, null);
        });
        add("constant PermMap, then a ZoomMap and WcsMap in parallel", () -> {
            Mapping par = parallel(new ZoomMap(1, 3.0), wcs(2, WcsMap.AST__TAN));
            PermMap perm = new PermMap(3, new int[] {-1, -2, -3}, 3, new int[] {-4, -5, -6}, CON3);
            check(series(perm, par), "CmpMap series(PermMap,CmpMap)", null, null);
        });
        add("constant PermMap, then two WcsMaps in parallel", () -> {
            Mapping par = parallel(wcs(2, WcsMap.AST__TAN), wcs(2, WcsMap.AST__SIN));
            double[] con4 = {0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8};
            PermMap perm = new PermMap(4, new int[] {-1, -2, -3, -4}, 4, new int[] {-5, -6, -7, -8}, con4);
            check(series(perm, par), "CmpMap series(PermMap,CmpMap)", null, null);
        });
        add("PermMap whose inverse copies a constant output, then two MathMaps in parallel", () -> {
            Mapping par = parallel(nonlinear(), nonlinear());
            PermMap perm = new PermMap(2, new int[] {2, 1}, 2, new int[] {-1, 1}, new double[] {5.0});
            check(series(perm, par), "CmpMap series(PermMap,CmpMap)", null, null);
        });
    }

    /** C's {@code test_wcsmap}. */
    private void wcsMaps() {
        add("AZP projection, then the inverse of a different AZP projection", () -> {
            WcsMap wcs2 = wcs(2, WcsMap.AST__AZP);
            wcs2.set("PV2_1=0.5");
            double[][] plane = {{0.1, 0.2, 0.3}, {1.2, 1.1, 1.0}};
            Mapping simp = check(
                    series(wcs(2, WcsMap.AST__AZP), inverted(wcs2)), "CmpMap series(WcsMap,WcsMap^-1)", plane, null);
            assertFalse(simp instanceof UnitMap, "two different AZP projections cancelled each other");
        });
        add("inverse AZP projection, then the same projection", () -> {
            WcsMap wcs1 = wcs(2, WcsMap.AST__AZP);
            wcs1.set("PV2_1=0.5");
            WcsMap wcs2 = wcs(2, WcsMap.AST__AZP);
            wcs2.set("PV2_1=0.5");
            Mapping simp = check(series(inverted(wcs1), wcs2), "UnitMap", null, null);
            assertInstanceOf(UnitMap.class, simp, "an AZP projection did not cancel its own inverse");
        });
        // A parameter that is set to its default value makes no difference.
        int sin = WcsMap.AST__SIN;
        cancel("SIN projection with default parameters", sin, "", "PV2_1=0,PV2_2=0", true);
        cancel("SIN projection with a different parameter", sin, "PV2_1=0", "PV2_1=0,PV2_2=0.1", false);
        // Parameters 1 to 4 of the longitude axis describe how the native spherical coordinates are related
        // to the sky, which is not part of the projection. The TPN projection is the exception, since they
        // are the coefficients of a polynomial there.
        int tan = WcsMap.AST__TAN;
        cancel("TAN projection with LONPOLE", tan, "", "PV1_3=180", true);
        cancel("TAN projection with LONPOLE and LATPOLE", tan, "PV1_3=180,PV1_4=45", "PV1_3=30", true);
        cancel("CAR projection with a fiducial point", WcsMap.AST__CAR, "", "PV1_0=1,PV1_1=20,PV1_2=30", true);
        int tpn = WcsMap.AST__TPN;
        String pv = "PV1_1=1,PV1_4=0.1,PV2_1=1";
        cancel("TPN projection with one more coefficient", tpn, "PV1_1=1,PV2_1=1", pv, false);
        cancel("TPN projection with a different coefficient", tpn, "PV1_1=1,PV1_4=0.2,PV2_1=1", pv, false);
        cancel("TPN projection with the same coefficients", tpn, pv, pv, true);
        add(
                "PermMap then a WcsMap",
                () -> check(
                        series(
                                new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {5.0}),
                                wcs(3, WcsMap.AST__TAN)),
                        "CmpMap series(WcsMap,PermMap)",
                        null,
                        null));
        add(
                "inverted CmpMap of a PermMap and a WcsMap",
                () -> check(
                        inverted(series(
                                new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {5.0}),
                                wcs(3, WcsMap.AST__TAN))),
                        "CmpMap series(PermMap,WcsMap^-1)",
                        null,
                        null));
    }

    /**
     * C's {@code test_polymap}: a PolyMap is cancelled by a copy of itself used in the other
     * direction, and the PolyMaps, which belong to the caller, are left as they were.
     */
    private void polyMap() {
        add("a PolyMap beside its own inverse", () -> {
            double[] fwd = {1.0, 1.0, 2.0, 3.0, 1.0, 1.0};
            double[] inv = {0.5, 1.0, 1.0};
            PolyMap p = new PolyMap(1, 1, 2, fwd, 1, inv);
            PolyMap q = (PolyMap) p.copy();
            q.invert();
            CmpMap map = inverted(series(p, q));
            assertInstanceOf(UnitMap.class, map.simplify(), "a PolyMap did not cancel its own inverse");
            assertEquals(0, p.getI("Invert"));
            assertEquals(1, q.getI("Invert"));
        });
    }

    /** C's {@code test_timemap}. */
    private void timeMap() {
        add("TimeMap from TDB to TCB and back", () -> {
            TimeMap map = new TimeMap();
            map.timeAdd("TDBTOTCB", new double[] {2000.0});
            map.timeAdd("TCBTOTDB", new double[] {2000.0});
            double[][] mjd = {{55000.0, 55000.25, 56000.5}};
            check(map, "UnitMap", mjd, mjd);
        });
    }

    /** C's {@code test_matrixmap}. */
    private void matrixMaps() {
        add("inverted full MatrixMap that is diagonal", () -> {
            String full = " Begin MatrixMap\n Nin = 2\n Invert = 1\n IsA Mapping\n M0 = 2\n M1 = 0\n M2 = 0\n M3 = 4\n"
                    + " IM0 = 0.5\n IM1 = 0\n IM2 = 0\n IM3 = 0.25\n Form = \"Full\"\n End MatrixMap\n";
            check((Mapping) ChannelText.read(full), "MatrixMap", null, null);
        });
        add(
                "inverted singular MatrixMap, then a MatrixMap",
                () -> check(
                        series(inverted(matrix(SINGULAR)), matrix(GENERAL)),
                        "CmpMap series(MatrixMap^-1,MatrixMap)",
                        null,
                        null));
        add(
                "ZoomMap, then an inverted singular MatrixMap",
                () -> check(series(new ZoomMap(2, 2.0), inverted(matrix(SINGULAR))), "MatrixMap", null, null));
        add(
                "ShiftMap, then an inverted singular MatrixMap",
                () -> check(
                        series(new ShiftMap(DIAG2), inverted(matrix(SINGULAR))),
                        "CmpMap series(ShiftMap,MatrixMap^-1)",
                        null,
                        null));
        add(
                "inverted MatrixMap of zeros, then a MatrixMap",
                () -> check(
                        series(inverted(diagonal(2, 2, new double[] {0.0, 0.0})), matrix(GENERAL)),
                        "CmpMap series(MatrixMap^-1,MatrixMap)",
                        null,
                        null));
        add(
                "inverted MatrixMap of zeros, then a ShiftMap",
                () -> check(
                        series(inverted(diagonal(2, 2, new double[] {0.0, 0.0})), new ShiftMap(DIAG2)),
                        "CmpMap series(MatrixMap^-1,ShiftMap)",
                        null,
                        null));
    }

    /** C's {@code test_winmap}. */
    private void winMaps() {
        add(
                "ShiftMap and a unit MatrixMap in parallel",
                () -> check(parallel(new ShiftMap(new double[] {3.0}), new MatrixMap(2, 2)), "ShiftMap", null, null));
        add(
                "inverted CmpMap of a unit MatrixMap and a WinMap",
                () -> check(inverted(series(new MatrixMap(2, 2), win2())), "WinMap", null, null));
        add(
                "WinMap, then a diagonal MatrixMap with fewer outputs",
                () -> check(series(win3(), diagonal(3, 2, DIAG2)), "CmpMap series(WinMap,MatrixMap)", null, null));
        add(
                "diagonal MatrixMap with more outputs, then a WinMap",
                () -> check(series(diagonal(2, 3, DIAG2), win3()), "CmpMap series(MatrixMap,WinMap)", null, null));
        add(
                "diagonal MatrixMap with fewer outputs, then a WinMap",
                () -> check(series(diagonal(3, 2, DIAG2), win2()), "CmpMap series(MatrixMap,WinMap)", null, null));
        add(
                "WinMap, then a diagonal MatrixMap with more outputs",
                () -> check(series(win2(), diagonal(2, 3, DIAG2)), "CmpMap series(WinMap,MatrixMap)", null, null));
        add("ShiftMap, a MatrixMap that discards an axis, and a ShiftMap", () -> {
            CmpMap pair = series(new ShiftMap(new double[] {1.0, 2.0, 3.0}), diagonal(3, 2, DIAG2));
            check(series(pair, new ShiftMap(new double[] {3.0, 4.0})), "CmpMap series(CmpMap,ShiftMap)", null, null);
        });
        add(
                "WinMap, then two MathMaps in parallel",
                () -> check(
                        series(winScaled(), parallel(nonlinear(), nonlinear())),
                        "CmpMap series(WinMap,CmpMap)",
                        null,
                        null));
        add(
                "two MathMaps in parallel, then a WinMap",
                () -> check(
                        series(parallel(nonlinear(), nonlinear()), winScaled()),
                        "CmpMap parallel(CmpMap,CmpMap)",
                        null,
                        null));
        add(
                "inverted WinMap with a scale of zero",
                () -> check(
                        inverted(winmap(
                                1, new double[] {0.0}, new double[] {1.0}, new double[] {0.0}, new double[] {0.0})),
                        "WinMap",
                        null,
                        null));
    }

    /** C's {@code test_mathmap}. */
    private void mathMaps() {
        add("the same MathMap twice", () -> checkEqual(mathmap("y=x+1", "x=y-1"), mathmap("y=x+1", "x=y-1"), true));
        add(
                "MathMaps that add and subtract",
                () -> checkEqual(mathmap("y=x+1", "x=y-1"), mathmap("y=x-1", "x=y+1"), false));
        add(
                "MathMaps that multiply and divide",
                () -> checkEqual(mathmap("y=x*2", "x=y/2"), mathmap("y=x/2", "x=y*2"), false));
        add(
                "MathMaps that take a sine and a cosine",
                () -> checkEqual(mathmap("y=sin(x)", "x"), mathmap("y=cos(x)", "x"), false));
        add(
                "MathMaps that add different constants",
                () -> checkEqual(mathmap("y=x+1", "x=y-1"), mathmap("y=x+2", "x=y-2"), false));
        add(
                "MathMaps that take a maximum and a minimum",
                () -> checkEqual(mathmap("y=max(x,1,2)", "x"), mathmap("y=min(x,1,2)", "x"), false));
        add(
                "MathMaps that take different maxima",
                () -> checkEqual(mathmap("y=max(x,1,2)", "x"), mathmap("y=max(x,1,3)", "x"), false));
        add(
                "MathMaps that take the same maximum",
                () -> checkEqual(mathmap("y=max(x,1,2)", "x"), mathmap("y=max(x,1,2)", "x"), true));
        add(
                "a MathMap and the inverse of its opposite",
                () -> checkEqual(mathmap("y=x+1", "x=y-1"), inverted(mathmap("y=x-1", "x=y+1")), true));
        add(
                "MathMaps that give the same constant",
                () -> checkEqual(mathmap("y=<pi>", "x"), mathmap("y=<pi>", "x"), true));
        add(
                "MathMaps that give different constants",
                () -> checkEqual(mathmap("y=<pi>", "x"), mathmap("y=<e>", "x"), false));
        add(
                "a MathMap that copies its input and one that gives a constant",
                () -> checkEqual(mathmap("y=x", "x=y"), mathmap("y=<pi>", "x=y"), false));
        add("SwitchMap, then the inverse of a different SwitchMap", () -> {
            SwitchMap first = switchmap(mathmap("y=x+1", "x=y-1"));
            SwitchMap second = inverted(switchmap(mathmap("y=x-1", "x=y+1")));
            check(series(first, second), "CmpMap series(SwitchMap,SwitchMap)", null, null);
        });
    }

    /**
     * Rust's cases that are not in the C test: a MatrixMap in parallel, which C's merges leave
     * alone, with the shapes the C library gives.
     */
    private void notInTheCTest() {
        add(
                "inverted diagonal MatrixMap with a zero, beside a WinMap",
                () -> check(
                        parallel(inverted(diagonal(2, 2, new double[] {2.0, 0.0})), win2()),
                        "CmpMap parallel(MatrixMap^-1,WinMap)",
                        null,
                        null));
        add(
                "inverted diagonal MatrixMap with a zero, beside a MatrixMap",
                () -> check(
                        parallel(
                                inverted(diagonal(2, 2, new double[] {2.0, 0.0})),
                                diagonal(2, 2, new double[] {2.0, 0.0})),
                        "CmpMap parallel(MatrixMap^-1,MatrixMap)",
                        null,
                        null));
    }
}
