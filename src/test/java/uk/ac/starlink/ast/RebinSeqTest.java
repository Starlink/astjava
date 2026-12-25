package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Translation of Rust {@code tests/test_rebinseq.rs}, whose C ancestor is {@code
 * ast_tester/testrebinseq.c}: sequences of {@code rebinSeq} calls on known data, tests 1 to 12 each
 * in one, two and three dimensions with the {@code GAUSS}, {@code NEAREST} and {@code LINEAR}
 * spreading schemes. As in C the arrays are as large as the largest grid needs, whatever the
 * dimensionality. Where C passes its output data as the output variances with flags that need none,
 * no output variances are passed.
 *
 * <p>The rest has no counterpart in Rust: the calls with no input of {@code
 * probes/rebinseq_null_input_probe.c}; a call within a sequence whose input falls outside the output
 * grid; and the arguments C cannot check.
 */
class RebinSeqTest {

    private static final double BAD = AstObject.AST__BAD;
    private static final int NX = 100;
    private static final int NY = 200;
    private static final int BORDER = 10;
    private static final int NX_OUT = NX + 2 * BORDER;
    private static final int NY_OUT = NY + 2 * BORDER;
    private static final int SIZE = 20000;

    /** The spreading schemes C's {@code main} runs, in its order. */
    private enum Scheme {
        GAUSS,
        NEAREST,
        LINEAR;

        Mapping.Spreader spread() {
            switch (this) {
                case GAUSS:
                    return new Mapping.Spreader(Mapping.AST__GAUSS, 1.5, 1.0);
                case NEAREST:
                    return Mapping.NEAREST_SPREADER;
                case LINEAR:
                    return Mapping.LINEAR_SPREADER;
                default:
                    throw new IllegalArgumentException(name());
            }
        }
    }

    /** One of C's tests, for a number of dimensions and a scheme. */
    @FunctionalInterface
    private interface Case {
        void run(int ndim, Scheme scheme, String name);
    }

    private static void forEach(Case test) {
        for (Scheme scheme : Scheme.values()) {
            for (int ndim = 1; ndim <= 3; ndim++) {
                test.run(ndim, scheme, scheme + " in " + ndim + " dimensions: ");
            }
        }
    }

    /** Input and output grids whose first axis starts at 0 and whose others start at 1. */
    private static final class Grid {
        final int[] lbndIn = {0, 1, 1};
        final int[] ubndIn;
        final int[] lbndOut;
        final int[] ubndOut;

        Grid(int nx, int ny, int border) {
            ubndIn = new int[] {nx - 1, ny, 1};
            lbndOut = new int[] {-border, 1 - border, 1};
            ubndOut = new int[] {nx - 1 + border, ny + border, 1};
        }

        /** Rebins the whole of the input grid, as C's calls do, with a tolerance of 0.01. */
        void rebin(
                Mapping map,
                int ndim,
                Object in,
                Object inVar,
                Scheme scheme,
                RebinFlags flags,
                int maxpix,
                Number badval,
                Object out,
                Object outVar,
                double[] weights,
                long[] nused) {
            map.rebinSeq(
                    0.0,
                    ndim,
                    lbndIn,
                    ubndIn,
                    in,
                    inVar,
                    scheme.spread(),
                    flags,
                    0.01,
                    maxpix,
                    badval,
                    ndim,
                    lbndOut,
                    ubndOut,
                    lbndIn,
                    ubndIn,
                    out,
                    outVar,
                    weights,
                    nused);
        }
    }

    private static RebinFlags flags(boolean init, boolean end) {
        RebinFlags flags = new RebinFlags();
        flags.setRebinInit(init);
        flags.setRebinEnd(end);
        return flags;
    }

    private static float[] floats(int n, float v) {
        float[] a = new float[n];
        Arrays.fill(a, v);
        return a;
    }

    private static double[] doubles(int n, double v) {
        double[] a = new double[n];
        Arrays.fill(a, v);
        return a;
    }

    private static int gridSize(int ndim, int nx, int ny) {
        return ndim == 1 ? nx : nx * ny;
    }

    @Test
    void test1UnitMapFloat() {
        forEach((ndim, scheme, name) -> {
            float[] in = floats(NX * NY, 1.0f);
            float[] out = new float[NX * NY];
            new Grid(NX, NY, 0)
                    .rebin(
                            new UnitMap(ndim),
                            ndim,
                            in,
                            in,
                            scheme,
                            flags(true, true),
                            50,
                            (float) BAD,
                            out,
                            null,
                            new double[NX * NY],
                            new long[1]);
            for (int k = 0; k < gridSize(ndim, NX, NY); k++) {
                assertEquals(1.0f, out[k], 1.0E-6f, name + k);
            }
        });
    }

    /** The first two of the three calls both start the sequence. */
    @Test
    void test2UnitMapDoubleThreeCalls() {
        forEach((ndim, scheme, name) -> {
            double[] in = doubles(NX * NY, 1.0);
            double[] out = new double[NX * NY];
            double[] weights = new double[NX * NY];
            long[] nused = new long[1];
            for (int i = 1; i <= 3; i++) {
                new Grid(NX, NY, 0)
                        .rebin(
                                new UnitMap(ndim),
                                ndim,
                                in,
                                in,
                                scheme,
                                flags(i < 3, i == 3),
                                50,
                                BAD,
                                out,
                                null,
                                weights,
                                nused);
            }
            for (int k = 0; k < gridSize(ndim, NX, NY); k++) {
                assertEquals(1.0, out[k], 1.0E-6, name + k);
            }
        });
    }

    @Test
    void test3UnitMapIntUnnormalised() {
        forEach((ndim, scheme, name) -> {
            int[] in = new int[NX * NY];
            Arrays.fill(in, 1);
            int[] out = new int[NX * NY];
            double[] weights = new double[NX * NY];
            long[] nused = new long[1];
            for (int i = 0; i < 3; i++) {
                RebinFlags flags = flags(i == 0, false);
                flags.setNoNorm(true);
                new Grid(NX, NY, 0)
                        .rebin(
                                new UnitMap(ndim),
                                ndim,
                                in,
                                in,
                                scheme,
                                flags,
                                50,
                                Integer.MIN_VALUE,
                                out,
                                null,
                                weights,
                                nused);
            }
            for (int k = 0; k < gridSize(ndim, NX, NY); k++) {
                assertEquals(3, out[k], name + k);
            }
        });
    }

    /** The expected value for a scheme, from those of GAUSS, NEAREST and LINEAR. */
    private static double pick(Scheme scheme, double gauss, double nearest, double linear) {
        switch (scheme) {
            case GAUSS:
                return gauss;
            case NEAREST:
                return nearest;
            case LINEAR:
                return linear;
            default:
                throw new IllegalArgumentException(scheme.name());
        }
    }

    /** A WinMap that halves the grid: the bounding box of the good output pixels and the total flux. */
    @Test
    void test4WinMapConserveFlux() {
        forEach((ndim, scheme, name) -> {
            Grid g = new Grid(NX, NY, 0);
            double[] ina = new double[ndim];
            double[] inb = new double[ndim];
            double[] outa = new double[ndim];
            double[] outb = new double[ndim];
            for (int i = 0; i < ndim; i++) {
                ina[i] = g.lbndIn[i];
                inb[i] = i < 2 ? g.ubndIn[i] : g.ubndIn[i] + 1.0;
                outa[i] = i < 2 ? 0.75 * g.lbndOut[i] + 0.25 * g.ubndOut[i] : ina[i];
                outb[i] = i < 2 ? 0.25 * g.lbndOut[i] + 0.75 * g.ubndOut[i] : inb[i];
            }
            float[] in = floats(NX * NY, 1.0f);
            float[] out = new float[NX * NY];
            RebinFlags flags = flags(true, true);
            flags.setConserveFlux(true);
            g.rebin(
                    new WinMap(ndim, ina, inb, outa, outb),
                    ndim,
                    in,
                    in,
                    scheme,
                    flags,
                    1000,
                    (float) BAD,
                    out,
                    null,
                    new double[NX * NY],
                    new long[1]);

            int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, 0, 0};
            double sum = 0.0;
            for (int j = 1; j <= (ndim == 1 ? 1 : NY); j++) {
                for (int i = 1; i <= NX; i++) {
                    float v = out[(j - 1) * NX + i - 1];
                    if (v != (float) BAD) {
                        sum += v;
                        box[0] = Math.min(box[0], i);
                        box[1] = Math.min(box[1], j);
                        box[2] = Math.max(box[2], i);
                        box[3] = Math.max(box[3], j);
                    }
                }
            }
            // One pixel further in at each end for NEAREST than LINEAR, and further out for GAUSS.
            int in1 = (int) pick(scheme, 24, 26, 25);
            if (ndim == 1) {
                assertArrayEquals(new int[] {in1, 1, 101 - in1, 1}, box, name + "bounding box");
                assertEquals(pick(scheme, 108.0, 100.0, 104.0), sum, 0.01, name + "total");
            } else {
                assertArrayEquals(new int[] {in1, in1 + 25, 101 - in1, 176 - in1}, box, name + "bounding box");
                assertEquals(pick(scheme, 22464.0, 20000.0, 21216.0), sum, 0.01, name + "total");
            }
        });
    }

    /**
     * The WinMap of pass {@code k} of tests 5 and 6: it takes the input grid to half its size, starting
     * a quarter of the way further along each axis with each pass.
     */
    private static WinMap shrinkMap(Grid g, int ndim, int k) {
        double va = (k - 1) * 0.25;
        double vb = va + 0.5;
        double[] ina = new double[ndim];
        double[] inb = new double[ndim];
        double[] outa = new double[ndim];
        double[] outb = new double[ndim];
        for (int i = 0; i < ndim; i++) {
            ina[i] = g.lbndIn[i];
            inb[i] = i < 2 ? g.ubndIn[i] : g.ubndIn[i] + 1.0;
            outa[i] = i < 2 ? vb * g.lbndIn[i] + va * g.ubndIn[i] : ina[i];
            outb[i] = i < 2 ? va * g.lbndIn[i] + vb * g.ubndIn[i] : inb[i];
        }
        return new WinMap(ndim, ina, inb, outa, outb);
    }

    /** Pass {@code k}, whose input values are all {@code k}. */
    private static void pass(
            Grid g, int ndim, Scheme scheme, int k, RebinFlags flags, double[] out, double[] weights, long[] nused) {
        double[] in = doubles(NX * NY, k);
        g.rebin(shrinkMap(g, ndim, k), ndim, in, in, scheme, flags, 50, BAD, out, null, weights, nused);
    }

    /** Three overlapping passes: the total and values where they overlap. C checks nothing in 3 dimensions. */
    @Test
    void test5WinMapPassesUnnormalised() {
        forEach((ndim, scheme, name) -> {
            double[] out = new double[NX_OUT * NY_OUT];
            double[] weights = new double[NX_OUT * NY_OUT];
            long[] nused = new long[1];
            for (int k = 1; k <= 3; k++) {
                RebinFlags flags = flags(k == 1, false);
                flags.setNoNorm(true);
                pass(new Grid(NX, NY, BORDER), ndim, scheme, k, flags, out, weights, nused);
            }
            double sum = 0.0;
            for (int k = 0; k < gridSize(ndim, NX_OUT, NY_OUT); k++) {
                sum += out[k] == BAD ? 0.0 : out[k];
            }
            if (ndim == 1) {
                assertEquals(600.0, sum, 1.0E-3, name + "total");
                assertEquals(2.0, out[19], 1.0E-6, name + "20");
                assertEquals(6.0, out[49], 1.0E-6, name + "50");
                assertEquals(10.0, out[69], 1.0E-6, name + "70");
                assertEquals(6.0, out[99], 1.0E-6, name + "100");
            } else if (ndim == 2) {
                assertEquals(120000.0, sum, 1.0E-3, name + "total");
                assertEquals(4.0, out[39 * NX_OUT + 39], 1.0E-6, name + "40,40");
                assertEquals(12.0, out[89 * NX_OUT + 49], 1.0E-6, name + "50,90");
                assertEquals(8.0, out[79 * NX_OUT + 69], 1.0E-6, name + "70,80");
                assertEquals(20.0, out[129 * NX_OUT + 69], 1.0E-6, name + "70,130");
                assertEquals(0.0, out[129 * NX_OUT + 19], 1.0E-6, name + "20,130");
            }
        });
    }

    /** The passes of test 5, normalised: the total, the largest and the smallest values. */
    @Test
    void test6WinMapPassesConserveFlux() {
        forEach((ndim, scheme, name) -> {
            double[] out = new double[NX_OUT * NY_OUT];
            double[] weights = new double[NX_OUT * NY_OUT];
            long[] nused = new long[1];
            for (int k = 1; k <= 3; k++) {
                RebinFlags flags = flags(k == 1, k == 3);
                flags.setConserveFlux(true);
                pass(new Grid(NX, NY, BORDER), ndim, scheme, k, flags, out, weights, nused);
            }
            double sum = 0.0;
            double max = -1.0E300;
            double min = 1.0E300;
            for (int k = 0; k < gridSize(ndim, NX_OUT, NY_OUT); k++) {
                if (out[k] != BAD) {
                    sum += out[k];
                    max = Math.max(max, out[k]);
                    min = Math.min(min, out[k]);
                }
            }
            if (ndim == 1) {
                assertEquals(pick(scheme, 414.0, 399.4, 400.0), sum, 1.0E-3, name + "total");
                assertEquals(6.0, max, 1.0E-6, name + "largest");
                assertEquals(2.0, min, 1.0E-6, name + "smallest");
            } else if (ndim == 2) {
                double want = pick(scheme, 109011.729592723, 100716.666666667, 102816.0);
                assertEquals(want, sum, 1.0E-3, name + "total");
                assertEquals(12.0, max, 1.0E-6, name + "largest");
                assertEquals(4.0, min, 1.0E-6, name + "smallest");
            }
        });
    }

    @Test
    void test7ZoomMap() {
        forEach((ndim, scheme, name) -> {
            float[] in = floats(NX * NY, 1.0f);
            float[] out = new float[NX * NY];
            new Grid(NX, NY, 0)
                    .rebin(
                            new ZoomMap(ndim, 0.5),
                            ndim,
                            in,
                            in,
                            scheme,
                            flags(true, true),
                            50,
                            (float) BAD,
                            out,
                            null,
                            new double[NX * NY],
                            new long[1]);
            int ngood = 0;
            for (int k = 0; k < gridSize(ndim, NX, NY); k++) {
                if (out[k] != (float) BAD) {
                    assertEquals(1.0f, out[k], 1.0E-6f, name + k);
                    ngood++;
                }
            }
            assertTrue(ngood > 0, name + "no good pixel");
        });
    }

    /** The total is the number of input pixels. */
    @Test
    void test8ZoomShiftUnnormalised() {
        forEach((ndim, scheme, name) -> {
            int nzoom = Math.min(ndim, 2);
            Mapping map = new CmpMap(new ZoomMap(nzoom, 0.5), new ShiftMap(doubles(nzoom, 5.0)), true);
            if (ndim == 3) {
                map = new CmpMap(map, new UnitMap(1), false);
            }
            float[] in = floats(NX * NY, 1.0f);
            float[] out = new float[NX * NY];
            RebinFlags flags = flags(true, true);
            flags.setNoNorm(true);
            new Grid(NX, NY, 0)
                    .rebin(
                            map,
                            ndim,
                            in,
                            in,
                            scheme,
                            flags,
                            50,
                            (float) BAD,
                            out,
                            null,
                            new double[NX * NY],
                            new long[1]);
            double sum = 0.0;
            int n = gridSize(ndim, NX, NY);
            for (int k = 0; k < n; k++) {
                sum += out[k] == (float) BAD ? 0.0 : out[k];
            }
            assertEquals(n, sum, n * 1.0E-7, name + "total");
        });
    }

    /** Adds Gaussian noise to {@code array}, drawn in blocks of 100 from a MathMap whose Seed is 1. */
    private static void addNoise(double[] array, double sigma) {
        MathMap mm = new MathMap(1, 1, new String[] {"Y=Gauss(0.0," + sigma + ")"}, new String[] {"X"});
        mm.setSeed(1);
        double[] junk = new double[100];
        for (int i = 0; i < array.length; i += junk.length) {
            double[] noise = mm.tran1(junk.length, junk, true);
            for (int j = 0; j < noise.length; j++) {
                array[i + j] += noise[j];
            }
        }
    }

    /**
     * Unit data with noise and matching input variances, through a ZoomMap that halves the grid: the
     * variance of the output values within the region the input covers agrees with their mean output
     * variance to 5%.
     */
    private static void assertVariances(RebinFlags flags) {
        flags.setRebinInit(true);
        flags.setRebinEnd(true);
        double[] in = doubles(SIZE, 1.0);
        addNoise(in, 0.1);
        forEach((ndim, scheme, name) -> {
            int nx = ndim == 1 ? SIZE : SIZE / 200;
            double[] out = new double[SIZE];
            double[] outVar = new double[SIZE];
            new Grid(nx, ndim == 1 ? 1 : 200, 0)
                    .rebin(
                            new ZoomMap(ndim, 0.5),
                            ndim,
                            in,
                            doubles(SIZE, 0.1 * 0.1),
                            scheme,
                            flags,
                            50,
                            BAD,
                            out,
                            outVar,
                            new double[flags.getGenVar() ? 2 * SIZE : SIZE],
                            new long[1]);
            double sum = 0.0;
            double sum2 = 0.0;
            double sum3 = 0.0;
            int n = 0;
            for (int j = ndim == 1 ? 1 : 8; j <= (ndim == 1 ? 1 : 91); j++) {
                for (int i = 6; i <= (ndim == 1 ? 9000 : 41); i++) {
                    int k = (j - 1) * nx + i - 1;
                    if (out[k] != BAD) {
                        sum += out[k];
                        sum2 += out[k] * out[k];
                        sum3 += outVar[k];
                        n++;
                    }
                }
            }
            assertTrue(n > 0, name + "no good pixel");
            double mean = sum / n;
            double real = sum2 / n - mean * mean;
            double estimate = sum3 / n;
            assertEquals(real, estimate, 0.05 * (real + estimate), name + "variance");
        });
    }

    @Test
    void test9VarianceUnnormalised() {
        RebinFlags flags = new RebinFlags();
        flags.setNoNorm(true);
        flags.setUseVar(true);
        assertVariances(flags);
    }

    @Test
    void test10VarianceConserveFlux() {
        RebinFlags flags = new RebinFlags();
        flags.setConserveFlux(true);
        flags.setUseVar(true);
        assertVariances(flags);
    }

    @Test
    void test11GeneratedVariance() {
        RebinFlags flags = new RebinFlags();
        flags.setGenVar(true);
        assertVariances(flags);
    }

    @Test
    void test12GeneratedVarianceWeighted() {
        RebinFlags flags = new RebinFlags();
        flags.setGenVar(true);
        flags.setConserveFlux(true);
        flags.setVarWgt(true);
        assertVariances(flags);
    }

    /**
     * C's {@code testfew}: output pixel {@code 2 i + 2} receives {@code count[i]} inputs, each {@code 7
     * (i + 1)}, through a LutMap. Every input has a weight of one, so an output pixel is good if it
     * receives at least {@code wlim} inputs, and all other pixels are bad.
     */
    private static void assertFewPixels(double wlim, int... count) {
        int n = Arrays.stream(count).sum();
        double[] table = new double[n];
        double[] in = new double[n];
        double[] want = doubles(9, -1.0);
        int k = 0;
        for (int i = 0; i < count.length; i++) {
            Arrays.fill(table, k, k + count[i], 2.0 * i + 2.0);
            Arrays.fill(in, k, k + count[i], 7.0 * (i + 1));
            k += count[i];
            if (count[i] >= wlim) {
                want[2 * i + 1] = 7.0 * (i + 1);
            }
        }
        for (String type : new String[] {"D", "I"}) {
            Object out = RebinSeqOracleTest.pixels(type, new double[9]);
            int[] one = {1};
            int[] nin = {n};
            int[] nout = {9};
            new LutMap(table, 1.0, 1.0)
                    .rebinSeq(
                            wlim,
                            1,
                            one,
                            nin,
                            RebinSeqOracleTest.pixels(type, in),
                            null,
                            Mapping.NEAREST_SPREADER,
                            flags(true, true),
                            0.0,
                            50,
                            RebinSeqOracleTest.number(type, -1.0),
                            1,
                            one,
                            nout,
                            one,
                            nin,
                            out,
                            null,
                            new double[9],
                            new long[1]);
            String msg = type + " " + Arrays.toString(count) + " wlim " + wlim;
            if (out instanceof int[]) {
                assertArrayEquals(Arrays.stream(want).mapToInt(v -> (int) v).toArray(), (int[]) out, msg);
            } else {
                assertArrayEquals(want, (double[]) out, msg);
            }
        }
    }

    @Test
    void outputPixelsAreFlaggedWhenFewReceiveData() {
        assertFewPixels(0.0, 5);
        assertFewPixels(4.5, 5);
        assertFewPixels(5.5, 5);
        assertFewPixels(0.0, 10, 4);
        assertFewPixels(5.0, 10, 4);
        assertFewPixels(0.0, 10, 10, 4);
        assertFewPixels(5.0, 10, 10, 4);
    }

    private static final Map<String, String> NULL_INPUT = ProbeOutput.load("rebinseq_null_input_probe");

    private static void appendValues(StringBuilder sb, String label, double[] values) {
        sb.append(label);
        for (double v : values) {
            sb.append(' ').append(CFormat.format("%.17g", v));
        }
        sb.append('\n');
    }

    /** Checks a call with no input against the probe's. */
    private static void assertNullInput(String name, RebinFlags flags, boolean var, boolean norm) {
        double[] out = doubles(3, 7.0);
        double[] outVar = doubles(3, 7.0);
        double[] weights = {0.0, 1.0, 2.0, 7.0, 7.0, 7.0};
        long[] nused = {4};
        new UnitMap(1)
                .rebinSeqD(
                        0.0,
                        1,
                        null,
                        null,
                        null,
                        null,
                        null,
                        flags,
                        0.0,
                        100,
                        -1.0,
                        1,
                        new int[] {1},
                        new int[] {3},
                        null,
                        null,
                        out,
                        var ? outVar : null,
                        norm ? weights : null,
                        norm ? nused : null);
        StringBuilder sb = new StringBuilder("status 0\n");
        appendValues(sb, "out", out);
        appendValues(sb, "var", outVar);
        appendValues(sb, "weights", weights);
        sb.append("nused ").append(nused[0]).append('\n');
        assertEquals(NULL_INPUT.get(name), sb.toString(), name);
    }

    /** With no input a call ends a sequence, but does not start one: it sets nothing to zero. */
    @Test
    void callsWithNoInputMatchC() {
        assertNullInput("init", flags(true, false), true, true);
        assertNullInput("end", flags(false, true), false, true);
        assertNullInput("init_end", flags(true, true), false, true);
        assertNullInput("end_var", flags(false, true), true, true);
        RebinFlags usevar = flags(false, true);
        usevar.setUseVar(true);
        assertNullInput("end_usevar", usevar, true, true);
        RebinFlags genvar = flags(false, true);
        genvar.setGenVar(true);
        assertNullInput("end_genvar", genvar, true, true);
        RebinFlags nonorm = flags(false, true);
        nonorm.setNoNorm(true);
        assertNullInput("end_nonorm", nonorm, true, true);
        assertNullInput("init_end_no_weights", flags(true, true), true, false);
        assertEquals(8, NULL_INPUT.size(), "probe cases");
    }

    private static final int[] L = {1};
    private static final int[] U = {5};

    /** Rebins the values 1 to 5 with a {@code wlim} of zero, through a shift for each call of a sequence. */
    private static double[] sequence(double... shifts) {
        double[] out = doubles(5, 7.0);
        double[] weights = doubles(5, 7.0);
        long[] nused = {7};
        for (int i = 0; i < shifts.length; i++) {
            new ShiftMap(new double[] {shifts[i]})
                    .rebinSeqD(
                            0.0,
                            1,
                            L,
                            U,
                            new double[] {1.0, 2.0, 3.0, 4.0, 5.0},
                            null,
                            Mapping.LINEAR_SPREADER,
                            flags(i == 0, i == shifts.length - 1),
                            0.0,
                            100,
                            -1.0,
                            1,
                            L,
                            U,
                            L,
                            U,
                            out,
                            null,
                            weights,
                            nused);
        }
        return out;
    }

    @Test
    void anInputOutsideTheOutputAddsNothing() {
        double[] want = sequence(0.0, 1.0);
        assertEquals(1.5, want[1], "the second call adds to the first");
        assertArrayEquals(want, sequence(0.0, 1000.0, 1.0));
    }

    /** The status of {@code rebinSeqD} on five pixels, or on the given output bounds. */
    private static AstException failure(
            RebinFlags flags, int[] lbndOut, int[] ubndOut, double[] weights, long[] nused) {
        return assertThrows(
                AstException.class,
                () -> new UnitMap(lbndOut.length)
                        .rebinSeqD(
                                0.0,
                                lbndOut.length,
                                new int[] {1, 1},
                                new int[] {5, 1},
                                new double[5],
                                new double[5],
                                Mapping.LINEAR_SPREADER,
                                flags,
                                0.0,
                                100,
                                -1.0,
                                lbndOut.length,
                                lbndOut,
                                ubndOut,
                                new int[] {1, 1},
                                new int[] {5, 1},
                                new double[5],
                                new double[5],
                                weights,
                                nused));
    }

    @Test
    void invalidArgumentsAreReported() {
        RebinFlags genvar = flags(true, true);
        genvar.setGenVar(true);
        RebinFlags both = flags(true, true);
        both.setGenVar(true);
        both.setUseVar(true);
        AstException e = failure(flags(true, true), L, U, new double[4], new long[1]);
        assertEquals(AstException.AST__DIMIN, e.getStatus(), e.getMessage());
        assertTrue(
                e.getMessage().startsWith("astRebinSeqD(UnitMap): The weights array has 4 elements but 5 are needed."),
                e.getMessage());
        e = failure(genvar, L, U, new double[9], new long[1]);
        assertEquals(AstException.AST__DIMIN, e.getStatus(), e.getMessage());
        e = failure(flags(true, true), L, U, new double[5], new long[0]);
        assertEquals(AstException.AST__DIMIN, e.getStatus(), e.getMessage());
        e = failure(flags(true, true), L, U, null, new long[1]);
        assertEquals(AstException.AST__BDPAR, e.getStatus(), e.getMessage());
        e = failure(both, L, U, new double[10], new long[1]);
        assertEquals(AstException.AST__BDPAR, e.getStatus(), e.getMessage());
        e = failure(flags(true, true), new int[] {0, 0}, new int[] {Integer.MAX_VALUE, 1}, new double[5], new long[1]);
        assertEquals(AstException.AST__EXSPIX, e.getStatus(), e.getMessage());
    }

    /** As {@link #failure}, with a null output array or other argument that may not be null. */
    @Test
    void nullArgumentsAreNamed() {
        String[] names = {"lbndIn", "ubndIn", "spread", "flags", "lbndOut", "ubndOut", "lbnd", "ubnd", "out"};
        for (String name : names) {
            double[] weights = doubles(5, 7.0);
            NullPointerException e = assertThrows(
                    NullPointerException.class,
                    () -> new UnitMap(1)
                            .rebinSeqD(
                                    0.0,
                                    1,
                                    "lbndIn".equals(name) ? null : L,
                                    "ubndIn".equals(name) ? null : U,
                                    new double[5],
                                    null,
                                    "spread".equals(name) ? null : Mapping.LINEAR_SPREADER,
                                    "flags".equals(name) ? null : flags(true, true),
                                    0.0,
                                    100,
                                    -1.0,
                                    1,
                                    "lbndOut".equals(name) ? null : L,
                                    "ubndOut".equals(name) ? null : U,
                                    "lbnd".equals(name) ? null : L,
                                    "ubnd".equals(name) ? null : U,
                                    "out".equals(name) ? null : new double[5],
                                    null,
                                    weights,
                                    new long[1]),
                    name);
            assertEquals(name, e.getMessage());
            assertArrayEquals(doubles(5, 7.0), weights, name);
        }
    }

    private static boolean typesAccepted(Object in, Object inVar, Number badval, Object out, Object outVar) {
        try {
            new UnitMap(1)
                    .rebinSeq(
                            0.0,
                            1,
                            L,
                            U,
                            in,
                            inVar,
                            Mapping.LINEAR_SPREADER,
                            flags(true, true),
                            0.0,
                            100,
                            badval,
                            1,
                            L,
                            U,
                            L,
                            U,
                            out,
                            outVar,
                            new double[5],
                            new long[1]);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Test
    void theGenericFormNeedsMatchingTypes() {
        assertTrue(typesAccepted(new double[5], new double[5], -1.0, new double[5], new double[5]));
        assertTrue(typesAccepted(new float[5], null, -1.0f, new float[5], null));
        assertTrue(typesAccepted(new int[5], null, -1, new int[5], null));
        assertTrue(typesAccepted(new byte[5], null, (byte) -1, new byte[5], null));
        assertFalse(typesAccepted(new double[5], null, -1.0f, new double[5], null));
        assertFalse(typesAccepted(new double[5], null, -1.0, new float[5], null));
        assertFalse(typesAccepted(new byte[5], new int[5], (byte) -1, new byte[5], null));
        assertFalse(typesAccepted(new int[5], null, -1, new int[5], new byte[5]));
        assertFalse(typesAccepted(new long[5], null, -1L, new long[5], null));
    }

    /** Ending a sequence with no input and an output grid of no pixels does nothing, as in C. */
    @Test
    void endingWithNoOutputPixelsDoesNothing() {
        int[][] lower = {{2, 2}, {1, 3}};
        int[][] upper = {{1, 1}, {2, 1}};
        for (int i = 0; i < lower.length; i++) {
            double[] out = {1.0, 2.0, 3.0, 4.0};
            double[] outVar = {5.0, 6.0, 7.0, 8.0};
            double[] weights = {1.0, 1.0, 1.0, 1.0};
            long[] nused = {3};
            new UnitMap(2)
                    .rebinSeqD(
                            0.0,
                            2,
                            null,
                            null,
                            null,
                            null,
                            Mapping.NEAREST_SPREADER,
                            flags(false, true),
                            0.0,
                            100,
                            -1.0,
                            2,
                            lower[i],
                            upper[i],
                            null,
                            null,
                            out,
                            outVar,
                            weights,
                            nused);
            assertArrayEquals(new double[] {1.0, 2.0, 3.0, 4.0}, out);
            assertArrayEquals(new double[] {5.0, 6.0, 7.0, 8.0}, outVar);
            assertArrayEquals(new double[] {1.0, 1.0, 1.0, 1.0}, weights);
            assertEquals(3, nused[0]);
        }
    }
}
