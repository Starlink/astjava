package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_size_limits.rs}: a dump cannot make the library allocate
 * more memory, or do more work, than its size warrants. Each count read from a dump is held to the
 * limit the C library sets on the counts of its own hardened loaders, and the items of a large
 * Object are found without searching all of them for each one.
 *
 * <p>Rust's {@code a_table_of_too_many_rows_is_refused} is not translated, as this library has no
 * Table; it is listed in {@code deferred/rust-tests.txt}. Each limit also has a test that a count
 * at the limit is read; C's own limits on a PointSet's values and a PermMap's constants are tested
 * here at the limit, and beyond it by {@link HardeningOracleTest} too.
 */
class SizeLimitsTest {

    /** One more than the most values a dump can name: C's {@code MXLOADEL}. */
    private static final int TOO_MANY = 10_000_000;

    /** C's {@code MXLOADEL}. */
    private static final int MXLOADEL = 9_999_999;

    /**
     * Runs {@code task} on another thread and gives what it gives, passing on an AstException it
     * throws; it fails the test if the task takes more than ten seconds or throws anything else.
     */
    private static <T> T within10s(Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread t = new Thread(() -> result.set(task.get()), "size limits");
        t.setDaemon(true);
        t.setUncaughtExceptionHandler((th, e) -> thrown.set(e));
        t.start();
        try {
            t.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", e);
        }
        if (t.isAlive()) {
            fail("took more than 10 s");
        }
        Throwable e = thrown.get();
        if (e instanceof AstException) {
            throw (AstException) e;
        }
        if (e != null) {
            throw new AssertionError("the task failed with " + e, e);
        }
        return result.get();
    }

    /** The error reading {@code dump} gives, within ten seconds. */
    private static AstException refusal(String dump) {
        try {
            AstObject obj = within10s(() -> ChannelText.read(dump));
            throw new AssertionError("read a " + obj.astClass());
        } catch (AstException e) {
            return e;
        }
    }

    /**
     * Checks that reading {@code dump} is refused because a count claims more values than a dump
     * can name, with the message {@code loader(cls): claim, but a dump cannot hold more than
     * 9999999 values.}
     */
    private static void assertTooMany(String dump, String loader, String cls, String claim) {
        AstException e = refusal(dump);
        assertEquals(AstException.AST__LDERR, e.getStatus(), e.getMsgText());
        assertEquals(
                loader + "(" + cls + "): " + claim + ", but a dump cannot hold more than 9999999 values.\n"
                        + "Error while reading a " + cls + " from a Channel.",
                e.getMsgText());
    }

    /** {@code dump} with {@code item} added just before {@code marker}. */
    private static String withItem(String dump, String marker, String item) {
        int at = dump.indexOf(marker);
        assertTrue(at >= 0, marker);
        return dump.substring(0, at) + " " + item + "\n" + dump.substring(at);
    }

    /** An Object with many items loads in time proportional to their number. */
    @Test
    void aLargeObjectLoadsInLinearTime() {
        double[] lut = new double[200_000];
        for (int i = 0; i < lut.length; i++) {
            lut[i] = i;
        }
        String dump = ChannelText.toCString(new LutMap(lut, 1.0, 1.0));
        LutMap loaded = (LutMap) within10s(() -> ChannelText.read(dump));
        assertEquals(199_998.5, loaded.tran1(1, new double[] {199_999.5}, true)[0]);
    }

    @Test
    void aLutMapOfTooManyEntriesIsRefused() {
        assertTooMany(
                " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = " + TOO_MANY
                        + "\n Start = 1\n Incr = 1\n L1 = 0\n L2 = 1\n End LutMap\n",
                "astLoadLutMap",
                "LutMap",
                "The LutMap read has 10000000 lookup table elements");
    }

    @Test
    void aLutMapOfTheMostEntriesLoads() {
        LutMap map = (LutMap) within10s(() -> ChannelText.read(" Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = "
                + MXLOADEL + "\n Start = 1\n Incr = 1\n L1 = 0\n L2 = 1\n End LutMap\n"));
        assertEquals(0.5, map.tran1(1, new double[] {1.5}, true)[0]);
    }

    @Test
    void aPolyMapOfTooManyCoefficientsIsRefused() {
        assertTooMany(
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 1\n NCF1 = " + TOO_MANY + "\n End PolyMap\n",
                "astLoadPolyMap",
                "PolyMap",
                "The forward transformation read has 10000000 coefficients of 1 powers each");
        // The count is of coefficients times inputs.
        assertTooMany(
                " Begin PolyMap\n Nin = 2\n Nout = 1\n IsA Mapping\n MPF1 = 1\n MPF2 = 1\n NCF1 = 5000000\n"
                        + " End PolyMap\n",
                "astLoadPolyMap",
                "PolyMap",
                "The forward transformation read has 5000000 coefficients of 2 powers each");
        assertTooMany(
                " Begin ChebyMap\n Nin = 1\n IsA Mapping\n MPI1 = 1\n NCI1 = " + TOO_MANY
                        + "\n IsA PolyMap\n End ChebyMap\n",
                "astLoadPolyMap",
                "ChebyMap",
                "The inverse transformation read has 10000000 coefficients of 1 powers each");
    }

    @Test
    void aPolyMapOfTooHighAPowerIsRefused() {
        assertTooMany(
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = " + TOO_MANY
                        + "\n NCF1 = 1\n CF1 = 1\n PF1 = 1\n End PolyMap\n",
                "astLoadPolyMap",
                "PolyMap",
                "The maximum power read for axis 1 of the forward transformation is 10000000");
    }

    @Test
    void aPolyMapOfTheMostCoefficientsLoads() {
        AstObject obj = within10s(() -> ChannelText.read(
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 1\n NCF1 = " + MXLOADEL + "\n End PolyMap\n"));
        assertEquals("PolyMap", obj.astClass());
    }

    @Test
    void aFullMatrixOfTheMostElementsLoads() {
        Mapping map = (Mapping)
                within10s(
                        () -> ChannelText.read(
                                " Begin MatrixMap\n Nin = 2151\n Nout = 4649\n IsA Mapping\n M0 = 1\n Form = \"Full\"\n End MatrixMap\n"));
        assertEquals(2151, map.getNin());
        assertEquals(4649, map.getNout());
    }

    @Test
    void aPolyMapOfThePowerAtTheLimitLoads() {
        AstObject obj = within10s(() -> ChannelText.read(" Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = " + MXLOADEL
                + "\n NCF1 = 1\n CF1 = 1\n PF1 = 1\n End PolyMap\n"));
        assertEquals("PolyMap", obj.astClass());
    }

    @Test
    void aSplineMapOfTooManyCoefficientsIsRefused() {
        assertTooMany(
                " Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 3\n KY = 3\n NX = 4000\n NY = 4000\n"
                        + " End SplineMap\n",
                "astLoadSplineMap",
                "SplineMap",
                "The spline read has 4000 by 4000 coefficients");
    }

    @Test
    void aSplineMapOfTheMostCoefficientsLoads() {
        AstObject obj = within10s(() -> ChannelText.read(" Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 3\n KY = 3\n"
                + " NX = 3\n NY = 3333333\n End SplineMap\n"));
        assertEquals("SplineMap", obj.astClass());
    }

    private static String matrixDump(String form) {
        return " Begin MatrixMap\n Nin = 3163\n Nout = 3162\n IsA Mapping\n Form = \"" + form + "\"\n End MatrixMap\n";
    }

    /**
     * The limit is on the elements a MatrixMap stores, as C's is: a full matrix stores every
     * element, a diagonal one its diagonal and a unit one none.
     */
    @Test
    void aFullMatrixOfTooManyElementsIsRefused() {
        AstException e = refusal(matrixDump("Full"));
        assertEquals(AstException.AST__LDERR, e.getStatus(), e.getMsgText());
        assertEquals(
                "astLoadMatrixMap(MatrixMap): The full matrix read has 3162 rows and 3163 columns, but a dump cannot"
                        + " hold more than 9999999 elements.\nError while reading a MatrixMap from a Channel.",
                e.getMsgText());
        // C's message counts the rows and columns of the MatrixMap as it is used.
        e = refusal(" Begin MatrixMap\n Nin = 3163\n Nout = 3162\n Invert = 1\n IsA Mapping\n Form = \"Full\"\n"
                + " End MatrixMap\n");
        assertEquals(
                "astLoadMatrixMap(MatrixMap): The full matrix read has 3163 rows and 3162 columns, but a dump cannot"
                        + " hold more than 9999999 elements.\nError while reading a MatrixMap from a Channel.",
                e.getMsgText());
        for (String form : new String[] {"Unit", "Diagonal"}) {
            Mapping map = (Mapping) within10s(() -> ChannelText.read(matrixDump(form)));
            assertEquals(3163, map.getNin(), form);
            assertEquals(3162, map.getNout(), form);
        }
    }

    /** C's {@code astInitMatrixMap} refuses a full matrix of more elements than an int can count. */
    @Test
    void aFullMatrixOfMoreElementsThanAnIntCountsIsRefused() {
        AstException e =
                assertThrows(AstException.class, () -> new MatrixMap(65536, 32769, MatrixMap.FULL, new double[1]));
        assertEquals(AstException.AST__TOOBG, e.getStatus(), e.getMsgText());
        assertEquals(
                "astInitMatrixMap(MatrixMap): A full matrix with 32769 rows and 65536 columns has too many elements.",
                e.getMsgText());
    }

    /**
     * A ShiftMap of the most axes a Mapping can have, with no shifts, simplifies through a unit
     * MatrixMap to a UnitMap, which stores no matrix at all.
     */
    @Test
    void aShiftMapOfTheMostAxesSimplifiesToAUnitMap() {
        Mapping simp = within10s(
                () -> ((Mapping) ChannelText.read(" Begin ShiftMap\n Nin = 65536\n IsA Mapping\n End ShiftMap\n"))
                        .simplify());
        assertInstanceOf(UnitMap.class, simp);
        assertEquals(65536, simp.getNin());
    }

    /**
     * A diagonal MatrixMap of the most axes a Mapping can have holds only its diagonal, so it is
     * quick to make, copy, use and write.
     */
    @Test
    void aDiagonalMatrixMapOfTheMostAxesIsStoredAsItsDiagonal() {
        int n = 65536;
        Object[] got = within10s(() -> {
            double[] diag = new double[n];
            Arrays.fill(diag, 2.0);
            MatrixMap original = new MatrixMap(n, n, diag);
            MatrixMap map = (MatrixMap) original.copy();
            double[][] columns = new double[n][];
            for (int i = 0; i < n; i++) {
                columns[i] = new double[] {i, 1.0, -3.0};
            }
            double[][] fwd = map.tranP(3, n, columns, true, n);
            double[][] inv = map.tranP(3, n, columns, false, n);
            return new Object[] {fwd, inv, ChannelText.toCString(map)};
        });
        double[][] fwd = (double[][]) got[0];
        double[][] inv = (double[][]) got[1];
        String dump = (String) got[2];
        assertArrayEquals(new double[] {2.0 * (n - 1), 2.0, -6.0}, fwd[n - 1]);
        assertArrayEquals(new double[] {1.5, 0.5, -1.5}, inv[3]);
        assertTrue(dump.contains(" M65535 = 2\n"), dump.substring(dump.length() - 200));
        assertTrue(dump.contains(" IM65535 = 0.5\n"));
        assertTrue(dump.contains(" Form = \"Diagonal\"\n"));
        assertFalse(dump.contains(" M65536 ="));
    }

    @Test
    void aKeyMapEntryOfTooManyElementsIsRefused() {
        assertTooMany(
                " Begin KeyMap\n IsA Object\n Key1 = \"a\"\n Typ1 = 2\n Nel1 = " + TOO_MANY + "\n End KeyMap\n",
                "astLoadKeyMap",
                "KeyMap",
                "Entry 1 read has 10000000 elements");
    }

    /** Rust {@code a_table_of_too_many_rows_is_refused}: a row's cells are named by its number. */
    @Test
    void aTableOfTooManyRowsIsRefused() {
        assertTooMany(
                " Begin Table\n IsA KeyMap\n Nrow = " + TOO_MANY + "\n End Table\n",
                "astLoadTable",
                "Table",
                "The Table read has 10000000 rows");
    }

    @Test
    void aKeyMapEntryOfTheMostElementsLoads() {
        KeyMap map = (KeyMap) within10s(() -> ChannelText.read(
                " Begin KeyMap\n IsA Object\n Key1 = \"a\"\n Typ1 = 1\n" + " Nel1 = " + MXLOADEL + "\n End KeyMap\n"));
        assertEquals(MXLOADEL, map.mapLength("a"));
    }

    private static String circleDump() {
        return ChannelText.toCString(new Circle(new Frame(2), new double[] {0.0, 0.0}, 1.0, null));
    }

    @Test
    void aPlotOfTooManyTickMarksIsRefused() {
        String dump =
                ChannelText.toCString(new Plot(new Frame(2), new float[] {0f, 0f, 1f, 1f}, new double[] {0, 0, 1, 1}));
        for (String[] item : new String[][] {{"nmjtk1", "major"}, {"nmntk1", "minor"}}) {
            assertTooMany(
                    withItem(dump, " End Plot", item[0] + " = " + TOO_MANY),
                    "astLoadPlot",
                    "Plot",
                    "The Plot read has " + TOO_MANY + " " + item[1] + " tick mark values for axis 1");
        }
    }

    @Test
    void aRegionOfTooLargeAMeshIsRefused() {
        assertTooMany(
                withItem(circleDump(), " IsA Region", "MeshSz = " + TOO_MANY),
                "astLoadRegion",
                "Circle",
                "The MeshSize read is 10000000");
    }

    @Test
    void aRegionOfAMeshAtTheLimitLoads() {
        Region r = (Region)
                within10s(() -> ChannelText.read(withItem(circleDump(), " IsA Region", "MeshSz = " + MXLOADEL)));
        assertEquals(MXLOADEL, r.getMeshSize());
    }

    /** C's {@code MXLOADVAL}: a PointSet of 9999999 values loads. */
    @Test
    void aPointSetOfTheMostValuesLoads() {
        AstObject obj = within10s(() ->
                ChannelText.read(" Begin PointSet\n Npoint = 3333333\n Ncoord = 3\n" + " Empty = 1\n End PointSet\n"));
        assertEquals("PointSet", obj.astClass());
    }

    /** C's {@code MXLOADCON}: a PermMap of 99999 constants loads, and one of 100000 does not. */
    @Test
    void aPermMapOfTheMostConstantsLoads() {
        String dump = " Begin PermMap\n Nin = 1\n IsA Mapping\n Out1 = -99999\n In1 = 1\n Nconst = %d\n"
                + " Con99999 = 5\n End PermMap\n";
        PermMap map = (PermMap) within10s(() -> ChannelText.read(String.format(dump, 99_999)));
        assertEquals(5.0, map.tran1(1, new double[] {0.0}, true)[0]);
        AstException e = refusal(String.format(dump, 100_000));
        assertEquals(AstException.AST__LDERR, e.getStatus(), e.getMsgText());
        assertEquals(
                "astLoadPermMap(PermMap): The PermMap read has 100000 constants, but a dump cannot hold more than"
                        + " 99999.\nError while reading a PermMap from a Channel.",
                e.getMsgText());
    }

    /** A value formatted with {@code format} on a one-axis Frame with {@code digits}, within ten seconds. */
    private static String formatted(String format, Integer digits) {
        return within10s(() -> {
            Frame frame = new Frame(1);
            if (digits != null) {
                frame.setDigits(digits);
            }
            frame.setFormat(1, format);
            return frame.format(1, 0.5);
        });
    }

    private static AstException formatError(String format, Integer digits) {
        try {
            String text = formatted(format, digits);
            throw new AssertionError(format + " gave " + text);
        } catch (AstException e) {
            return e;
        }
    }

    /**
     * A Format whose field width or precision makes its result longer than the C library's buffer
     * fails as C's does, without the result being made.
     */
    @Test
    void aFormatTooWideOrPreciseIsRefusedBeforeFormatting() {
        for (String format :
                new String[] {"%99999999.1f", "%.99999999f", "%.99999999e", "%.99999999d", "%#.99999999g", "%.99999999a"
                }) {
            AstException e = formatError(format, null);
            assertEquals(AstException.AST__FMTER, e.getStatus(), format + ": " + e.getMsgText());
            assertEquals(
                    "astAxisFormat(Axis): Internal buffer overflow while formatting a coordinate value of 0.5 - result"
                            + " exceeds 127 characters.\nThe format string was \"" + format + "\".",
                    e.getMsgText(),
                    format);
        }
        AstException e = formatError("%.*f", 99_999_999);
        assertEquals(AstException.AST__FMTER, e.getStatus(), e.getMsgText());
        assertTrue(e.getMsgText().contains("exceeds 127 characters"), e.getMsgText());
        // C's snprintf fails for a width an int cannot hold.
        e = formatError("%9999999999.1f", null);
        assertEquals(AstException.AST__FMTER, e.getStatus(), e.getMsgText());
        assertTrue(e.getMsgText().contains("too large for an int"), e.getMsgText());
    }

    /** {@code %g} without the {@code #} flag drops trailing zeros, so a huge precision gives a short result. */
    @Test
    void aHugeGPrecisionGivesTheShortestResult() {
        assertEquals("0.5", formatted("%.99999999g", null));
        assertEquals("0.5", formatted("%.*G", 99_999_999));
    }

    /** A Frame of many axes is written in time proportional to their number. */
    @Test
    void aFrameOfManyAxesDumpsInLinearTime() {
        String dump = within10s(() -> ChannelText.toCString(new Frame(65536)));
        assertTrue(dump.contains(" Naxes = 65536"), dump.substring(0, 200));
    }
}
