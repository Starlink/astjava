package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static uk.ac.starlink.ast.MappingTestData.fromRows;
import static uk.ac.starlink.ast.MappingTestData.point;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_nan_protocol.rs}: the NaN protocol ({@link
 * Mapping#transformNanProtocol}) gives the results of {@link Mapping#transform}, and {@link
 * Mapping#transformIntoNan} the bits of {@link Mapping#transformInto} but for the bad value. {@link
 * KernelPathsTest} compares the two over the Mappings of the fixtures; here are the cases that a
 * fixture need not hold: every conversion with each argument bad, every Region, and values on and
 * beyond the edges of a table, plate or grid.
 *
 * <p>{@code nan_protocol_forward_matches_transform}, {@code
 * nan_protocol_inverse_matches_transform} and {@code nan_protocol_propagates_bad_and_nan_inputs}
 * run through the simplified FrameSet read from {@code wcsconv/inputs/lsst.ast}.
 *
 * <p>In Rust a transformation of an IntraMap can have a NaN path of its own. A {@link Transformer} has
 * one function, which is always given {@link AstObject#AST__BAD}, so of {@code
 * an_intramap_trusts_the_nan_path_its_transformation_has} only the error is tested, and {@code
 * a_debug_build_rejects_a_nan_path_that_writes_bad_value} has no counterpart. Rust passes a NaN on
 * with its own bits, by which {@code
 * a_class_that_transforms_through_a_mapping_passes_the_nan_call_to_it} sees that nothing converts it;
 * a kernel here writes {@link Double#NaN} for any, so the test compares the two entries.
 */
class NanProtocolTest {

    private static final double BAD = AstObject.AST__BAD;

    private static boolean isInvalid(double v) {
        return v == BAD || Double.isNaN(v);
    }

    /**
     * Transforms {@code pts} both ways and asserts that each output is invalid (bad or NaN) in
     * both or within {@code tol} in both.
     */
    private static void assertNanProtocolMatchesTransform(
            Mapping map, double[][] pts, int npoint, boolean forward, double tol) {
        double[][] regular = map.transform(pts, npoint, forward);
        double[][] viaNan = map.transformNanProtocol(pts, npoint, forward);
        int nout = forward ? map.getNout() : map.getNin();
        for (int i = 0; i < npoint; i++) {
            for (int axis = 0; axis < nout; axis++) {
                double r = regular[axis][i];
                double n = viaNan[axis][i];
                if (isInvalid(r) || isInvalid(n)) {
                    assertTrue(isInvalid(r) && isInvalid(n), "pt " + i + " ax " + axis + ": r=" + r + " n=" + n);
                } else if (Math.abs(r - n) > tol) {
                    fail("pt " + i + " ax " + axis + ": regular=" + r + " nan=" + n);
                }
            }
        }
    }

    private static double[][] rows64() {
        double[][] rows = new double[64][];
        for (int i = 0; i < 64; i++) {
            rows[i] = new double[] {i * 0.1, -i * 0.2};
        }
        return rows;
    }

    @Test
    void nanProtocolZoommap() {
        ZoomMap map = new ZoomMap(2, 3.5);
        double[][] rows = rows64();
        rows[0][0] = BAD;
        rows[10][1] = Double.NaN;
        double[][] pts = fromRows(rows);
        assertNanProtocolMatchesTransform(map, pts, 64, true, 0.0);
        assertNanProtocolMatchesTransform(map, pts, 64, false, 0.0);
    }

    @Test
    void nanProtocolShiftmap() {
        ShiftMap map = new ShiftMap(new double[] {1.0, -2.0});
        double[][] rows = rows64();
        rows[5][0] = Double.NaN;
        rows[7][1] = BAD;
        double[][] pts = fromRows(rows);
        assertNanProtocolMatchesTransform(map, pts, 64, true, 0.0);
        assertNanProtocolMatchesTransform(map, pts, 64, false, 0.0);
    }

    @Test
    void nanProtocolMatrixmap() {
        // Both rows have non-zero coefficients in both columns.
        MatrixMap map = new MatrixMap(2, 2, new double[][] {{1.5, 0.2}, {-0.3, 1.1}});
        double[][] rows = new double[64][];
        for (int i = 0; i < 64; i++) {
            rows[i] = new double[] {i * 0.1, -i * 0.2};
        }
        rows[3][0] = BAD;
        rows[8][1] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 64, true, 1e-14);
    }

    @Test
    void nanProtocolMatrixmapZeroCoefficientMasksBad() {
        // Row 0 has a zero coefficient in column 1, so output 0 must not see a bad input 1.
        MatrixMap map = new MatrixMap(2, 2, new double[][] {{2.0, 0.0}, {1.0, 3.0}});
        double[][] rows = new double[16][];
        for (int i = 0; i < 16; i++) {
            rows[i] = new double[] {i, 10.0 + i};
        }
        rows[5][1] = BAD;
        rows[7][1] = Double.NaN;
        double[][] pts = fromRows(rows);
        double[][] regular = map.transform(pts, 16, true);
        double[][] viaNan = map.transformNanProtocol(pts, 16, true);
        for (int badIx : new int[] {5, 7}) {
            assertEquals(BAD, regular[1][badIx]);
            assertEquals(BAD, viaNan[1][badIx]);
            assertTrue(Double.isFinite(regular[0][badIx]) && regular[0][badIx] != BAD);
            assertTrue(Double.isFinite(viaNan[0][badIx]) && viaNan[0][badIx] != BAD);
            assertEquals(regular[0][badIx], viaNan[0][badIx], 1e-14);
        }
    }

    @Test
    void nanProtocolPermmap() {
        PermMap map = new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null);
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {i, -i};
        }
        rows[2][0] = BAD;
        rows[6][1] = Double.NaN;
        double[][] pts = fromRows(rows);
        assertNanProtocolMatchesTransform(map, pts, 32, true, 0.0);
        assertNanProtocolMatchesTransform(map, pts, 32, false, 0.0);
    }

    /**
     * An SlaMap from equatorial to galactic coordinates gives the same results through the NaN
     * protocol, bad and NaN inputs included.
     */
    @Test
    void nanProtocolSlamapMatchesTransform() {
        SlaMap map = new SlaMap();
        map.add("EQGAL", new double[0]);
        double[][] rows = new double[256][];
        for (int i = 0; i < 256; i++) {
            rows[i] = new double[] {i * 0.01, -0.5 + i * 0.001};
        }
        rows[10][0] = BAD;
        rows[42][1] = Double.NaN;
        rows[100][0] = Double.NaN;
        rows[100][1] = BAD;
        double[][] pts = fromRows(rows);
        double[][] regular = map.transform(pts, 256, true);
        double[][] viaNan = map.transformNanProtocol(pts, 256, true);
        for (int i = 0; i < 256; i++) {
            for (int axis = 0; axis < 2; axis++) {
                double r = regular[axis][i];
                double n = viaNan[axis][i];
                if (r == BAD || n == BAD) {
                    assertEquals(r, n, "pt " + i + " ax " + axis + ": BAD mismatch");
                } else {
                    assertTrue(Math.abs(r - n) < 1e-14, "pt " + i + " ax " + axis + ": regular=" + r + " nan=" + n);
                }
            }
        }
    }

    @Test
    void nanProtocolTimemap() {
        TimeMap map = new TimeMap();
        map.timeAdd("TAITOUTC", new double[] {50000.0, BAD});
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {50000.0 + i * 0.1};
        }
        rows[7][0] = BAD;
        rows[11][0] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 32, true, 1e-14);
    }

    @Test
    void nanProtocolSpecmap() {
        SpecMap map = new SpecMap(1, 0);
        map.specAdd("WNTOFR", new double[0]);
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {i + 1.0};
        }
        rows[7][0] = BAD;
        rows[11][0] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 32, true, 1e-14);
    }

    @Test
    void nanProtocolNormmap() {
        // A plain Frame's normalisation does nothing, so this tests the per-point copy and the
        // (empty) normalisation.
        NormMap map = new NormMap(new Frame(2));
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {i, -i};
        }
        rows[3][0] = BAD;
        rows[9][1] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 32, true, 0.0);
    }

    @Test
    void nanProtocolUnitnormmap() {
        UnitNormMap map = new UnitNormMap(2, new double[] {0.0, 0.0});
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {i + 1, (i + 1) * 0.5};
        }
        rows[5][0] = BAD;
        rows[7][1] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 32, true, 1e-14);
    }

    @Test
    void nanProtocolLutmap() {
        // A 5-entry table covering x in [0, 4].
        LutMap map = new LutMap(new double[] {10.0, 12.0, 14.0, 16.0, 18.0}, 0.0, 1.0);
        map.setI("LutInterp", 0);
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {i * 0.1};
        }
        rows[3][0] = BAD;
        rows[10][0] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 32, true, 1e-14);
    }

    @Test
    void nanProtocolGrismmap() {
        // The probe's typical grism (probes/grismmap_probe.c), whose forward transformation is
        // good over these inputs.
        GrismMap map = new GrismMap();
        map.set("GrismNR=1.5,GrismNRP=-1.0E-6,GrismWaveR=5000,GrismAlpha=0.1,GrismG=2.0E-4,GrismM=1,"
                + "GrismEps=0.02,GrismTheta=0.03");
        assertNotEquals(BAD, map.tran1(1, new double[] {0.031}, true)[0], "the inputs must transform to good values");
        double[][] rows = new double[32][];
        for (int i = 0; i < 32; i++) {
            rows[i] = new double[] {i * 0.001};
        }
        rows[5][0] = BAD;
        rows[12][0] = Double.NaN;
        assertNanProtocolMatchesTransform(map, fromRows(rows), 32, true, 1e-14);
    }

    /**
     * A bad output of the first Mapping of a series reaches the second as bad, not as a number for it
     * to scale: of an IntraMap, whose Transformer writes {@link AstObject#AST__BAD}, and of an XphMap.
     */
    @Test
    void nanProtocolCarriesABadOutputOfAMappingWithoutItsOwnNanPath() {
        CmpMap map = new CmpMap(new IntraMap(new Positive(BAD), 1, 1), new ZoomMap(1, 0.5), true);
        double[][] pts = {{-3.0, 40.0}};
        assertArrayEquals(new double[] {BAD, 10.0}, map.transform(pts, 2, true)[0]);
        assertArrayEquals(new double[] {BAD, 10.0}, map.transformNanProtocol(pts, 2, true)[0]);

        CmpMap xph = new CmpMap(xphMap("HPX12", 3), new ZoomMap(2, 0.5), true);
        // The first point is outside the projection, so the XphMap makes it bad.
        double[][] plane = fromRows(new double[] {1000.0, 1000.0}, new double[] {20.0, 20.0});
        double[][] regular = xph.transform(plane, 2, true);
        double[][] viaNan = xph.transformNanProtocol(plane, 2, true);
        assertEquals(BAD, regular[0][0]);
        assertEquals(BAD, regular[1][0]);
        assertArrayEquals(regular[0], viaNan[0]);
        assertArrayEquals(regular[1], viaNan[1]);
    }

    /** The simplified FrameSet read from {@code lsst.ast}. */
    private static Mapping loadLsst() {
        return LsstOracleTest.loadLsst().simplify();
    }

    /** {@code n} pixel positions (100 + i*0.01, 200 + i*0.005), one row per point. */
    private static double[][] lsstRows(int n) {
        double[][] rows = new double[n][];
        for (int i = 0; i < n; i++) {
            rows[i] = new double[] {100.0 + i * 0.01, 200.0 + i * 0.005};
        }
        return rows;
    }

    /** Asserts that each output of {@code a} is within {@code tol} of that of {@code b}. */
    private static void assertWithin(double[][] a, double[][] b, int npoint, double tol) {
        for (int i = 0; i < npoint; i++) {
            for (int axis = 0; axis < 2; axis++) {
                double diff = Math.abs(a[axis][i] - b[axis][i]);
                assertTrue(
                        diff < tol,
                        "pt " + i + " axis " + axis + ": regular=" + a[axis][i] + " nan_protocol=" + b[axis][i]
                                + " diff=" + diff);
            }
        }
    }

    @Test
    void nanProtocolForwardMatchesTransform() {
        Mapping map = loadLsst();
        double[][] pts = fromRows(lsstRows(1024));
        double[][] regular = map.transform(pts, 1024, true);
        double[][] viaNan = map.transformNanProtocol(pts, 1024, true);
        assertWithin(regular, viaNan, 1024, 1e-14);
    }

    @Test
    void nanProtocolInverseMatchesTransform() {
        Mapping map = loadLsst();
        double[][] sky = map.transform(fromRows(lsstRows(1024)), 1024, true);
        double[][] regular = map.transform(sky, 1024, false);
        double[][] viaNan = map.transformNanProtocol(sky, 1024, false);
        assertWithin(regular, viaNan, 1024, 1e-10);
    }

    @Test
    void nanProtocolPropagatesBadAndNanInputs() {
        Mapping map = loadLsst();
        double[][] rows = lsstRows(200);
        rows[0][0] = BAD;
        rows[5][1] = Double.NaN;
        rows[100][0] = Double.NaN;
        rows[100][1] = BAD;
        double[][] out = map.transformNanProtocol(fromRows(rows), 200, true);
        for (int i : new int[] {0, 5, 100}) {
            assertEquals(BAD, out[0][i], "pt " + i + " axis 0");
            assertEquals(BAD, out[1][i], "pt " + i + " axis 1");
        }
        // The neighbouring valid point stays finite.
        assertTrue(Double.isFinite(out[0][1]) && out[0][1] != BAD);
        assertTrue(Double.isFinite(out[1][1]) && out[1][1] != BAD);
    }

    @Test
    void anOverflowIsANumberEitherWay() {
        // The C library gives Infinity for this.
        ZoomMap zoom = new ZoomMap(1, 1.0e300);
        double[][] in = {{1.0e300}};
        assertEquals(Double.POSITIVE_INFINITY, zoom.transform(in, 1, true)[0][0]);
        assertEquals(Double.POSITIVE_INFINITY, zoom.tran1(1, new double[] {1.0e300}, true)[0]);
        assertEquals(Double.POSITIVE_INFINITY, zoom.transformNanProtocol(in, 1, true)[0][0]);
    }

    // ------------------------------------------------------------------
    // The two entries compared bit by bit
    // ------------------------------------------------------------------

    /** The bits of {@code v}, one pattern standing for every NaN. */
    private static long bits(double v) {
        return Double.doubleToLongBits(v);
    }

    /**
     * Transforms {@code rows}, one for each point, through both entries of {@code map} and requires
     * the same bits, with a NaN of the NaN entry taken as {@link AstObject#AST__BAD}. The NaN entry
     * must write no {@link AstObject#AST__BAD} and the ordinary one no NaN. A direction the Mapping
     * does not define, or that takes positions of another length, is passed over.
     */
    private static void assertBothEntriesAgree(Mapping map, double[][] rows, String what) {
        boolean compared = false;
        for (boolean forward : new boolean[] {true, false}) {
            boolean defined = forward ? map.getTranForward() : map.getTranInverse();
            if (defined && (forward ? map.getNin() : map.getNout()) == rows[0].length) {
                compared = true;
                assertDirectionAgrees(map, forward, rows, what);
            }
        }
        assertTrue(compared, what + ": no direction takes these positions");
    }

    /** {@link #assertBothEntriesAgree} for one direction. */
    private static void assertDirectionAgrees(Mapping map, boolean forward, double[][] rows, String what) {
        int npoint = rows.length;
        double[][] pts = fromRows(rows);
        double[][] nanPts = fromRows(rows);
        for (double[] axis : nanPts) {
            for (int p = 0; p < npoint; p++) {
                axis[p] = axis[p] == BAD ? Double.NaN : axis[p];
            }
        }
        int nout = forward ? map.getNout() : map.getNin();
        // The outputs start different, so that a value left unwritten, or worked out from what was
        // there, differs too.
        double[][] plain = new double[nout][npoint];
        double[][] nan = new double[nout][npoint];
        for (int c = 0; c < nout; c++) {
            Arrays.fill(plain[c], 7.25);
            Arrays.fill(nan[c], -3.5);
        }
        map.transformInto(pts, npoint, forward, plain);
        map.transformIntoNan(nanPts, npoint, forward, nan);
        for (int p = 0; p < npoint; p++) {
            for (int c = 0; c < nout; c++) {
                double a = plain[c][p];
                double b = nan[c][p];
                boolean same = Double.isNaN(b) ? a == BAD : b != BAD && bits(a) == bits(b);
                if (!same) {
                    fail(what + " forward=" + forward + " input " + Arrays.toString(rows[p]) + " of " + npoint
                            + " output " + c + ": transformInto " + a + ", transformIntoNan " + b);
                }
            }
        }
    }

    /** {@code base}, then {@code base} with each value on each axis and on each pair of axes. */
    private static double[][] positions(double[] base, double[] values) {
        List<double[]> rows = new ArrayList<>();
        rows.add(base.clone());
        for (int a = 0; a < base.length; a++) {
            for (double v : values) {
                double[] one = base.clone();
                one[a] = v;
                rows.add(one);
                for (int b = a + 1; b < base.length; b++) {
                    for (double w : values) {
                        double[] two = one.clone();
                        two[b] = w;
                        rows.add(two);
                    }
                }
            }
        }
        return rows.toArray(new double[0][]);
    }

    /** {@code good}, then values that take a kernel through its tests: zero, both bad values and both infinities. */
    private static double[] tellingValues(double... good) {
        double[] all = Arrays.copyOf(good, good.length + 5);
        double[] odd = {0.0, BAD, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        System.arraycopy(odd, 0, all, good.length, odd.length);
        return all;
    }

    /** Positions of one coordinate. */
    private static double[][] column(double... values) {
        double[][] rows = new double[values.length][];
        for (int i = 0; i < values.length; i++) {
            rows[i] = new double[] {values[i]};
        }
        return rows;
    }

    /** Each value of {@code first} with each of {@code second}. */
    private static double[][] pairs(double[] first, double[] second) {
        List<double[]> rows = new ArrayList<>();
        for (double a : first) {
            for (double b : second) {
                rows.add(new double[] {a, b});
            }
        }
        return rows.toArray(new double[0][]);
    }

    /** {@code args} as given, then with each argument in turn {@link AstObject#AST__BAD}. */
    private static List<double[]> withEachArgumentBad(double... args) {
        List<double[]> all = new ArrayList<>();
        all.add(args.clone());
        for (int i = 0; i < args.length; i++) {
            double[] bad = args.clone();
            bad[i] = BAD;
            all.add(bad);
        }
        return all;
    }

    /** The inverse of {@code map}, which is not changed. */
    private static Mapping inverted(Mapping map) {
        Mapping inverse = (Mapping) map.copy();
        inverse.invert();
        return inverse;
    }

    /** An XphMap of the projection {@code type} on a grid of the given order. */
    private static Mapping xphMap(String type, int order) {
        return (Mapping) ChannelText.read(" Begin XphMap\n    Nin = 2\n IsA Mapping\n    Order = " + order
                + "\n    Type = \"" + type + "\"\n End XphMap\n");
    }

    /** What the Transformers of these tests have in common. */
    private abstract static class TestTransformer extends Transformer {
        @Override
        public String getPurpose() {
            return "a test";
        }

        @Override
        public String getAuthor() {
            return "AST test suite";
        }

        @Override
        public String getContact() {
            return "starlink-ast";
        }
    }

    /** Halves (forward) or doubles (inverse) a value, a negative one being bad. */
    private static final class Positive extends TestTransformer {
        /** What stands for a bad value in the results: {@link AstObject#AST__BAD} or NaN. */
        private final double bad;

        Positive(double bad) {
            this.bad = bad;
        }

        @Override
        public boolean canTransformCoords(int nin, int nout) {
            return nin == 1 && nout == 1;
        }

        @Override
        public double[][] tranP(int npoint, int ncoordIn, double[][] in, boolean forward, int ncoordOut) {
            double scale = forward ? 0.5 : 2.0;
            double[][] out = new double[1][npoint];
            for (int p = 0; p < npoint; p++) {
                assertFalse(Double.isNaN(in[0][p]), "a Transformer is given AST__BAD for a NaN");
                out[0][p] = in[0][p] < 0.0 ? bad : scale * in[0][p];
            }
            return out;
        }
    }

    /** An IntraMap gives the same bits on both entries, whichever bad value its Transformer writes. */
    @Test
    void everyIntramapGivesTheSameBitsOnBothEntries() {
        double[][] rows = column(tellingValues(3.0, -3.0));
        for (double bad : new double[] {BAD, Double.NaN}) {
            IntraMap map = new IntraMap(new Positive(bad), 1, 1);
            assertBothEntriesAgree(map, rows, "IntraMap writing " + bad);
            assertBothEntriesAgree(inverted(map), rows, "inverted IntraMap writing " + bad);
        }
    }

    /** Gives a value and its square root (forward), or the first of two values (inverse). */
    private static final class WithRoot extends TestTransformer {
        @Override
        public boolean canTransformCoords(int nin, int nout) {
            return nin == 1 && nout == 2;
        }

        @Override
        public double[][] tranP(int npoint, int ncoordIn, double[][] in, boolean forward, int ncoordOut) {
            double[][] out = new double[ncoordOut][];
            out[0] = Arrays.copyOf(in[0], npoint);
            if (forward) {
                out[1] = new double[npoint];
                for (int p = 0; p < npoint; p++) {
                    out[1][p] = in[0][p] < 0.0 ? BAD : Math.sqrt(in[0][p]);
                }
            }
            return out;
        }
    }

    /**
     * Every output coordinate is given the bad value of the entry, of which there are more than inputs
     * in the transformation's own direction, whichever way the IntraMap applies it.
     */
    @Test
    void anIntramapOfUnequalCoordinatesGivesTheSameBitsOnBothEntries() {
        Mapping map = new IntraMap(new WithRoot(), 1, 2);
        for (Mapping m : new Mapping[] {map, inverted(map)}) {
            String what = m.getInvert() ? "inverted IntraMap" : "IntraMap";
            assertBothEntriesAgree(m, positions(new double[] {3.0}, tellingValues(-3.0)), what);
            assertBothEntriesAgree(m, positions(new double[] {3.0, 4.0}, tellingValues(-3.0)), what);
        }
    }

    /** A Transformer that has no inverse when it is asked for one. */
    private static final class NoInverseToday extends TestTransformer {
        @Override
        public boolean canTransformCoords(int nin, int nout) {
            return nin == 1 && nout == 1;
        }

        @Override
        public double[][] tranP(int npoint, int ncoordIn, double[][] in, boolean forward, int ncoordOut)
                throws IOException {
            if (!forward) {
                throw new IOException("no inverse today");
            }
            return in;
        }
    }

    /** An error of a Transformer is the same on both entries. */
    @Test
    void anErrorOfATransformerIsReportedAlikeOnBothEntries() {
        IntraMap map = new IntraMap(new NoInverseToday(), 1, 1);
        double[][] pts = {{1.0, Double.NaN, Double.POSITIVE_INFINITY}};
        double[][] out = new double[1][3];
        AstException plain = assertThrows(AstException.class, () -> map.transformInto(pts, 3, false, out));
        AstException nan = assertThrows(AstException.class, () -> map.transformIntoNan(pts, 3, false, out));
        assertEquals(AstException.AST__ITFER, plain.getStatus());
        assertEquals(AstException.AST__ITFER, nan.getStatus());
        assertEquals(plain.getMessage(), nan.getMessage());
        assertEquals("no inverse today", nan.getCause().getMessage());
    }

    /**
     * A class with more than one input treats a point with some coordinates bad the same way on both
     * entries: every point with one coordinate bad, in turn, gives the same bits through {@link
     * Mapping#transform} and {@link Mapping#transformNanProtocol}. The good values include zeros, so a
     * kernel that skips arithmetic for a zero coordinate is exercised too.
     */
    @Test
    void aPointWithOneCoordinateBadGivesTheSameBitsOnBothEntries() {
        SkyFrame icrs = new SkyFrame();
        icrs.setSystem("ICRS");
        Mapping[] maps = {
            new SphMap(),
            new PcdMap(1.0e-3, new double[] {0.5, -0.5}),
            new MatrixMap(2, 2, new double[][] {{1.5, 0.2}, {-0.3, 1.1}}),
            new WinMap(new double[] {1.0, -2.0}, new double[] {2.0, 3.0}),
            new ZoomMap(2, 2.0),
            new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null),
            new NormMap(icrs),
        };
        for (Mapping map : maps) {
            for (boolean forward : new boolean[] {true, false}) {
                int n = forward ? map.getNin() : map.getNout();
                List<double[]> rows = new ArrayList<>();
                rows.addAll(withEachArgumentBad(Arrays.copyOf(new double[] {1.0, 2.0, 0.3}, n)));
                rows.addAll(withEachArgumentBad(Arrays.copyOf(new double[] {0.0, 1.0, 0.0}, n)));
                double[][] pts = fromRows(rows.toArray(new double[0][]));
                double[][] plain = map.transform(pts, rows.size(), forward);
                double[][] viaNan = map.transformNanProtocol(pts, rows.size(), forward);
                for (int p = 0; p < rows.size(); p++) {
                    for (int c = 0; c < plain.length; c++) {
                        assertEquals(
                                bits(plain[c][p]),
                                bits(viaNan[c][p]),
                                map.astClass() + " forward=" + forward + " input " + Arrays.toString(rows.get(p))
                                        + " output " + c + ": " + plain[c][p] + " and " + viaNan[c][p]);
                    }
                }
            }
        }
    }

    /** The classes that transform through a Mapping they hold or build pass the call to it. */
    @Test
    void aClassThatTransformsThroughAMappingGivesTheSameBitsOnBothEntries() {
        FrameSet frameset = new FrameSet(new Frame(2));
        frameset.addFrame(FrameSet.AST__BASE, new UnitMap(2), new Frame(2));
        CmpFrame permuted = new CmpFrame(new Frame(1), new Frame(1));
        permuted.permAxes(new int[] {2, 1});
        double[][] rows = {{Double.NaN, 1.0}, {2.0, Double.NaN}, {BAD, 3.0}, {4.0, 5.0}};
        assertBothEntriesAgree(frameset, rows, "FrameSet");
        assertBothEntriesAgree(new CmpFrame(new Frame(1), new Frame(1)), rows, "CmpFrame");
        assertBothEntriesAgree(permuted, rows, "permuted CmpFrame");
        double[][] out = new double[2][rows.length];
        permuted.transformIntoNan(fromRows(rows), rows.length, true, out);
        assertArrayEquals(new double[] {Double.NaN, 2.0, Double.NaN, 4.0}, out[0]);
        assertArrayEquals(new double[] {1.0, Double.NaN, 3.0, 5.0}, out[1]);
    }

    /**
     * Every TimeMap conversion, alone and after another, gives the same bits on both entries, whatever
     * is bad: the time, or an argument, which C uses as a number where it does not test it.
     */
    @Test
    void everyTimeConversionGivesTheSameBitsOnBothEntries() {
        double[][] rows = column(tellingValues(41317.0, 57754.25, 2000.5, 2457000.5));
        double[] args = {51000.0, 0.25, 0.7, 1500.0, 37.0};
        TimeMap.Cvt[] types = TimeMap.Cvt.values();
        assertEquals(27, types.length);
        for (int i = 0; i < types.length; i++) {
            TimeMap.Cvt cvt = types[i];
            for (double[] a : withEachArgumentBad(Arrays.copyOf(args, cvt.nargs))) {
                TimeMap map = new TimeMap();
                map.timeAdd(cvt.name(), a);
                assertBothEntriesAgree(map, rows, cvt + " " + Arrays.toString(a));
            }
            TimeMap.Cvt next = types[(i + 1) % types.length];
            TimeMap map = new TimeMap();
            map.timeAdd(cvt.name(), Arrays.copyOf(args, cvt.nargs));
            map.timeAdd(next.name(), Arrays.copyOf(args, next.nargs));
            assertBothEntriesAgree(map, rows, cvt + " then " + next);
        }
        assertBothEntriesAgree(new TimeMap(), rows, "no conversion");
    }

    /**
     * Every SpecMap conversion, alone and after another, with one axis and with three, gives the same
     * bits on both entries, whatever is bad.
     */
    @Test
    void everySpectralConversionGivesTheSameBitsOnBothEntries() {
        double[] values = tellingValues(1.42e9, 2.5e5, -3.0e5, 5.0e-7);
        List<double[]> threeAxes = new ArrayList<>();
        for (double v : values) {
            for (double[] pos : pairs(tellingValues(1.1), tellingValues(0.4))) {
                threeAxes.add(new double[] {v, pos[0], pos[1]});
            }
        }
        double[] args = {1.42e9, 0.6, 2100.0, 51544.0, 1.1, 0.4};
        SpecMap.Cvt[] types = SpecMap.Cvt.values();
        assertEquals(34, types.length);
        for (int nin : new int[] {1, 3}) {
            double[][] rows = nin == 1 ? column(values) : threeAxes.toArray(new double[0][]);
            for (int i = 0; i < types.length; i++) {
                SpecMap.Cvt cvt = types[i];
                for (double[] a : withEachArgumentBad(Arrays.copyOf(args, cvt.nargs))) {
                    SpecMap map = new SpecMap(nin, 0);
                    map.specAdd(cvt.name(), a);
                    assertBothEntriesAgree(map, rows, nin + "-D " + cvt + " " + Arrays.toString(a));
                }
                SpecMap.Cvt next = types[(i + 1) % types.length];
                SpecMap map = new SpecMap(nin, 0);
                map.specAdd(cvt.name(), Arrays.copyOf(args, cvt.nargs));
                map.specAdd(next.name(), Arrays.copyOf(args, next.nargs));
                assertBothEntriesAgree(map, rows, nin + "-D " + cvt + " then " + next);
            }
            assertBothEntriesAgree(new SpecMap(nin, 0), rows, nin + "-D no conversion");
        }
    }

    /** Checks {@code map} with all of {@code rows} in one call, and with three of them in each. */
    private static void checkInBlocks(SlaMap map, double[][] rows, String what) {
        assertBothEntriesAgree(map, rows, what);
        for (int from = 0; from < rows.length; from += 3) {
            assertBothEntriesAgree(map, Arrays.copyOfRange(rows, from, Math.min(from + 3, rows.length)), what);
        }
    }

    /**
     * Every SlaMap conversion, alone and after another, gives the same bits on both entries, whatever
     * is bad. A step makes both coordinates bad when either is, {@code R2H} and {@code H2R} among
     * them, though their arithmetic would leave the other as a number.
     */
    @Test
    void everySkyConversionGivesTheSameBitsOnBothEntries() {
        double[][] rows = pairs(tellingValues(1.1, 5.9), tellingValues(0.4, -1.2));
        assertTrue(rows.length > 32, "the points fill a block");
        double[] args = {2000.0, 51544.0, 0.3, 0.9};
        SlaMap.Cvt[] types = SlaMap.Cvt.values();
        assertEquals(28, types.length);
        for (int i = 0; i < types.length; i++) {
            SlaMap.Cvt cvt = types[i];
            for (double[] a : withEachArgumentBad(Arrays.copyOf(args, cvt.nargs()))) {
                SlaMap map = new SlaMap();
                map.add(cvt.code, a);
                checkInBlocks(map, rows, cvt + " " + Arrays.toString(a));
            }
            SlaMap.Cvt next = types[(i + 1) % types.length];
            SlaMap map = new SlaMap();
            map.add(cvt.code, Arrays.copyOf(args, cvt.nargs()));
            map.add(next.code, Arrays.copyOf(args, next.nargs()));
            checkInBlocks(map, rows, cvt + " then " + next);
        }
        checkInBlocks(new SlaMap(), rows, "no conversion");
    }

    /** A Region of every class, by a name for each. */
    private static Map<String, Region> regions() {
        double[] centre = {0.7, 0.4};
        SkyFrame sky = new SkyFrame();
        sky.setSystem("ICRS");
        Region box = new Box(new Frame(2), 0, new double[] {0.5, 0.5}, new double[] {1.0, 1.0}, null);
        Region circle = new Circle(new Frame(2), centre, 0.5, null);
        Region skyCircle = new Circle(sky, centre, 0.5, null);
        double[] x = {0.0, 1.0, 0.6};
        double[] y = {0.0, 0.1, 0.9};
        Moc moc = new Moc();
        moc.setMaxOrder(5);
        moc.addRegion(Moc.AST__OR, skyCircle);
        Map<String, Region> regions = new LinkedHashMap<>();
        regions.put("Box", box);
        regions.put("Circle", circle);
        regions.put("sky Circle", skyCircle);
        regions.put("Ellipse", new Ellipse(new Frame(2), 1, centre, new double[] {0.6, 0.3}, new double[] {0.3}, null));
        regions.put("Interval", new Interval(new Frame(2), new double[] {0.1, 0.2}, new double[] {0.9, 0.8}, null));
        regions.put(
                "Interval unbounded on an axis",
                new Interval(new Frame(2), new double[] {0.1, BAD}, new double[] {0.9, BAD}, null));
        regions.put("PointList", new PointList(new Frame(2), new double[][] {{0.7, 0.0}, {0.4, 0.0}}, null));
        regions.put("Polygon", new Polygon(new Frame(2), 3, x, y, null));
        regions.put("sky Polygon", new Polygon(sky, 3, x, y, null));
        regions.put("CmpRegion And", new CmpRegion(box, circle, CmpRegion.AST__AND));
        regions.put("CmpRegion Or", new CmpRegion(box, circle, CmpRegion.AST__OR));
        regions.put("CmpRegion Xor", new CmpRegion(box, circle, CmpRegion.AST__XOR));
        regions.put(
                "Prism",
                new Prism(
                        new Interval(new Frame(1), new double[] {0.1}, new double[] {0.9}, null),
                        new Interval(new Frame(1), new double[] {0.2}, new double[] {0.8}, null)));
        regions.put("Moc", moc);
        regions.put("NullRegion", new NullRegion(new Frame(2), null));
        regions.put("Stc", new StcSearchLocation(circle, new AstroCoords[0]));
        return regions;
    }

    /**
     * A Region of every class, un-negated and negated, gives the same bits on both entries for points
     * inside it, outside it, and with one or both coordinates bad or infinite, one of them inside the
     * Region's extent on its own axis.
     */
    @Test
    void everyRegionGivesTheSameBitsOnBothEntries() {
        double[][] rows = pairs(tellingValues(0.7, 0.45, 3.0), tellingValues(0.4, -0.9));
        regions().forEach((what, region) -> {
            assertBothEntriesAgree(region, rows, what);
            Region negated = (Region) region.copy();
            negated.negate();
            assertBothEntriesAgree(negated, rows, "negated " + what);
        });
    }

    /**
     * A Region of three coordinates whose test does not see the third, because its FrameSet drops it,
     * still makes a point bad for a NaN there.
     */
    @Test
    void aRegionThatDropsACoordinateGivesTheSameBitsOnBothEntries() {
        Region circle = new Circle(new Frame(2), new double[] {0.7, 0.4}, 0.5, null);
        // Forward, the third output is a constant; inverse, the third input goes nowhere.
        PermMap addAxis = new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {0.25});
        Region region = circle.mapRegion(addAxis, new Frame(3));
        double[][] rows = positions(new double[] {0.7, 0.4, 9.0}, tellingValues(0.6));
        assertBothEntriesAgree(region, rows, "Circle of three coordinates");

        double[][] out = new double[3][2];
        region.transformInto(new double[][] {{0.7, 0.7}, {0.4, 0.4}, {9.0, Double.NaN}}, 2, true, out);
        assertArrayEquals(new double[] {0.7, 0.4, 9.0}, point(out, 0), "the third is not tested");
        assertEquals(BAD, out[2][1]);
    }

    /** Every kind of table and interpolation, with values on, between and beyond the entries. */
    @Test
    void everyLutmapGivesTheSameBitsOnBothEntries() {
        double[][] tables = {
            {1.0, 2.0, 4.0, 7.0},
            {7.0, 4.0, 2.0, 1.0},
            {1.0, 2.0, 2.0, 2.0, 5.0},
            {1.0, 5.0, 2.0},
            {BAD, 2.0, 4.0, 7.0},
            {1.0, 2.0, 4.0, BAD},
            {1.0, BAD, 4.0, 7.0, 9.0},
            {1.0, BAD, 4.0, BAD, 9.0},
            {BAD, BAD, BAD},
        };
        double[][] rows = column(tellingValues(-9.0, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 4.5, 5.0, 6.0, 7.0, 8.0, 9.0, 40.0));
        for (double[] table : tables) {
            for (int interp = 0; interp < 2; interp++) {
                for (double[] grid : new double[][] {{1.0, 1.0}, {8.0, -2.0}}) {
                    LutMap map = new LutMap(table, grid[0], grid[1]);
                    map.setI("LutInterp", interp);
                    String what = Arrays.toString(table) + " LutInterp=" + interp + " grid " + Arrays.toString(grid);
                    assertBothEntriesAgree(map, rows, what);
                    assertBothEntriesAgree(inverted(map), rows, "inverted " + what);
                }
            }
        }
    }

    /** UnitNormMaps of one to five coordinates, with a position at the centre and a centre that is bad. */
    @Test
    void everyUnitnormmapGivesTheSameBitsOnBothEntries() {
        double[] base = {0.5, 1.5, 2.5, 3.5, 4.5, 5.5};
        double[] values = tellingValues(0.5, -3.0);
        for (int n = 1; n <= 5; n++) {
            for (double[] centre : withEachArgumentBad(Arrays.copyOf(base, n))) {
                UnitNormMap map = new UnitNormMap(n, centre);
                String what = "UnitNormMap " + Arrays.toString(centre);
                assertBothEntriesAgree(map, positions(Arrays.copyOf(base, n), values), what);
                assertBothEntriesAgree(map, positions(Arrays.copyOf(base, n + 1), values), what);
            }
        }
    }

    /**
     * The iterative inverses of PolyMap and ChebyMap, whose guesses, offsets and Jacobians are all
     * worked out for a bad value that either entry can be given.
     */
    @ParameterizedTest
    @ValueSource(strings = {"neg_chebymap_iterinverse_2d", "neg_chebymap_iterinverse_3d", "neg_polymap_iterinverse_3d"})
    void aPolynomialsIterativeInverseGivesTheSameBitsOnBothEntries(String name) {
        Mapping map = (Mapping) ChannelText.read(Fixtures.read("simplify/" + name + ".map"));
        double[] base = new double[map.getNin()];
        Arrays.fill(base, 0.25);
        double[] there = point(map.transform(fromRows(base), 1, true), 0);
        for (double[] start : new double[][] {base, there}) {
            assertBothEntriesAgree(map, positions(start, tellingValues(0.5, 1.0e6)), name);
        }
    }

    /**
     * SplineMap's iterative inverse, as for PolyMap's, with a coefficient that is bad, which makes bad
     * the positions that use it.
     */
    @Test
    void aSplinemapsIterativeInverseGivesTheSameBitsOnBothEntries() {
        double[] knots = {0.0, 0.0, 1.0, 1.0};
        double[] cv = {0.0, 0.1, 1.0, 1.1};
        double[][] rows = positions(new double[] {0.5, 0.25}, tellingValues(0.75, 2.0));
        for (double[] cu : withEachArgumentBad(0.0, 1.0, 0.0, 1.0)) {
            for (boolean outUnit : new boolean[] {false, true}) {
                SplineMap map = new SplineMap(2, 2, 2, 2, knots, knots, cu, cv);
                map.setOutUnit(outUnit);
                assertBothEntriesAgree(map, rows, "SplineMap " + Arrays.toString(cu) + " OutUnit=" + outUnit);
            }
        }
    }

    /**
     * A Plot, which normalises what its FrameSet gives and makes bad the positions its clipping region
     * leaves out.
     */
    @Test
    void aClippedPlotGivesTheSameBitsOnBothEntries() {
        Plot plot = new Plot(new Frame(2), new float[] {0f, 0f, 1f, 1f}, new double[] {0.0, 0.0, 10.0, 10.0});
        double[][] rows = positions(new double[] {0.5, 0.5}, tellingValues(0.05, 0.95));
        assertBothEntriesAgree(plot, rows, "Plot");
        plot.clip(FrameSet.AST__CURRENT, new double[] {2.0, 2.0}, new double[] {8.0, 8.0});
        for (boolean clipOp : new boolean[] {false, true}) {
            plot.setClipOp(clipOp);
            assertBothEntriesAgree(plot, rows, "clipped Plot ClipOp=" + clipOp);
        }
    }

    /** A Plot3D, which transforms as its FrameSet does, where a Plot normalises and clips. */
    @Test
    void aPlot3dGivesTheSameBitsOnBothEntriesAsItsFrameset() {
        double[][] rows = {{0.0, 0.0, 0.0}, {0.1, Double.NaN, 0.3}, {0.1, BAD, 0.3}};
        for (JsonNode c : ProbeData.load("plot3d_construct").get("CONSTRUCT_CASES")) {
            if ("cube".equals(c.get("id").asText())) {
                Plot3D plot = Plot3DCases.build(c);
                assertBothEntriesAgree(plot, rows, "Plot3D");
                double[][] in = fromRows(rows);
                double[][] got = new double[3][rows.length];
                double[][] want = new double[3][rows.length];
                plot.transformIntoNan(in, rows.length, true, got);
                new FrameSet(plot).transformIntoNan(in, rows.length, true, want);
                assertTrue(Arrays.deepEquals(want, got), "Plot3D and its FrameSet");
                return;
            }
        }
        throw new AssertionError("no cube case");
    }

    /**
     * A MathMap of several outputs and an intermediate result, whose expressions pass a bad value on,
     * test for one, replace one and make one, one of them from finite values by arithmetic.
     */
    @Test
    void aMathmapGivesTheSameBitsOnBothEntries() {
        String[] fwd = {"t = x - x*y", "a = t + 1", "b = qif(isbad(t), y, x/y)", "c = max(x, y, t)", "d = -<max> + 0*x"
        };
        MathMap map = new MathMap(2, 4, fwd, new String[] {"x = a/b", "y = min(c, d) || a"});
        double[] values = tellingValues(-1.5, 2.0, Double.MAX_VALUE);
        assertBothEntriesAgree(map, positions(new double[] {0.5, 3.0}, values), "forward");
        assertBothEntriesAgree(map, positions(new double[] {0.5, 3.0, -2.0, 1.0}, values), "inverse");
    }

    /** The classes of two coordinates that give a bad value off a grid, plate or surface. */
    @Test
    void everyTwoDimensionalProjectionGivesTheSameBitsOnBothEntries() {
        double[][] grid = positions(new double[] {3.0, 5.0}, tellingValues(1.0, 4.5, 9.2, 300.0));
        for (String projection : new String[] {"HPX0", "HPX12", "XPHN", "XPHS"}) {
            assertBothEntriesAgree(xphMap(projection, 1), grid, "XphMap " + projection);
        }

        Mapping dss = (Mapping) ChannelText.read(Fixtures.read("serialisation/c_dssmap.ast"));
        double[][] pixels = positions(new double[] {100.0, 200.0}, tellingValues(1.0, 5000.0, 1.0e300));
        double[][] sky = positions(new double[] {2.8, -1.05}, tellingValues(2.83, 1.2, -0.5, 1.0e300));
        assertBothEntriesAgree(dss, pixels, "DssMap pixels");
        assertBothEntriesAgree(dss, sky, "DssMap sky");

        double[] cu = new double[16];
        double[] cv = new double[16];
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                double x = 40.0 * i / 3.0;
                double y = 20.0 * j / 3.0;
                cu[4 * i + j] = x + 0.3 * y;
                cv[4 * i + j] = y - 0.3 * x;
            }
        }
        double[] tx = {0.0, 0.0, 0.0, 0.0, 40.0, 40.0, 40.0, 40.0};
        double[] ty = {0.0, 0.0, 0.0, 0.0, 20.0, 20.0, 20.0, 20.0};
        double[][] onAndOff = positions(new double[] {12.0, 7.0}, tellingValues(20.0, 40.0, -5.0, 1.0e300));
        for (boolean outUnit : new boolean[] {false, true}) {
            SplineMap map = new SplineMap(4, 4, 4, 4, tx, ty, cu, cv);
            map.setOutUnit(outUnit);
            assertBothEntriesAgree(map, onAndOff, "SplineMap OutUnit=" + outUnit);
        }
    }

    private static Region square(double lo, double hi) {
        return new Interval(new Frame(2), new double[] {lo, lo}, new double[] {hi, hi}, null);
    }

    /**
     * The classes whose answer is another object's: a Region that holds the position, the route a
     * selector picks, and the rate of a Mapping.
     */
    @Test
    void everySelectingMappingGivesTheSameBitsOnBothEntries() {
        double[][] rows = positions(new double[] {0.5, 0.6}, tellingValues(0.2, 1.0, 1.5, 7.0));
        double[] table = {1.0, BAD, 4.0, 7.0, 9.0};
        for (double badval : new double[] {BAD, Double.NaN, 2.0, -1.0}) {
            SelectorMap map = new SelectorMap(new Region[] {square(0.0, 1.0), square(1.0, 2.0)}, badval);
            assertBothEntriesAgree(map, rows, "SelectorMap " + badval);
            Mapping inverted = inverted(map);
            assertBothEntriesAgree(inverted, rows, "inverted SelectorMap " + badval);
            Mapping[] routes = {
                new ZoomMap(2, 3.0), new CmpMap(new LutMap(table, 0.0, 0.25), new LutMap(table, 0.0, 0.25), false)
            };
            assertBothEntriesAgree(new SwitchMap(map, inverted, routes), rows, "SwitchMap " + badval);
        }

        Mapping[] mapped = {
            new ZoomMap(2, 3.0), new UnitNormMap(2, new double[] {0.5, 0.6}), new WcsMap(2, WcsMap.AST__TAN, 1, 2)
        };
        for (Mapping map : mapped) {
            for (int ax1 = 1; ax1 <= 2; ax1++) {
                for (int ax2 = 1; ax2 <= 2; ax2++) {
                    RateMap rate = new RateMap((Mapping) map.copy(), ax1, ax2);
                    assertBothEntriesAgree(rate, rows, "RateMap of " + map.astClass() + " " + ax1 + " " + ax2);
                }
            }
        }
    }
}
