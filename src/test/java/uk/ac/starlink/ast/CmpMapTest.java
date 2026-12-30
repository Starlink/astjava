package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.MappingTestData.point;
import static uk.ac.starlink.ast.MappingTestData.transformRows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_cmpmap.rs}, with tests of what C's sharing of components
 * gives, which Rust, copying its components, has no counterpart for. Rust's {@code then} and
 * {@code alongside} are the constructor with {@code series} true and false.
 *
 * <p>Also the translation of the three nested-series tests of Rust {@code
 * tests/test_transform_memory.rs}, which a child JVM runs ({@link CmpMapSeriesMemoryChild}).
 *
 * <p>{@code cmpmap_simplified_two_unitmaps_series} and {@code
 * cmpmap_simplified_two_unitmaps_parallel} check only how the simplified Mapping transforms, which
 * holds of a Mapping that is not restructured.
 */
class CmpMapTest {

    private static final double BAD = AstObject.AST__BAD;

    @Test
    void cmpmapSeriesZoomThenShift() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {10.0}), true);
        assertEquals(1, cm.getNin());
        assertEquals(1, cm.getNout());
        assertEquals(20.0, transformRows(cm, true, new double[] {5.0})[0][0], 1e-12);
    }

    @Test
    void cmpmapSeriesInverse() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {10.0}), true);
        assertEquals(5.0, transformRows(cm, false, new double[] {20.0})[0][0], 1e-12);
    }

    @Test
    void cmpmapParallelZoomAlongsideShift() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 3.0), new ShiftMap(new double[] {100.0}), false);
        assertEquals(2, cm.getNin());
        assertEquals(2, cm.getNout());
        double[] out = point(transformRows(cm, true, new double[] {2.0, 5.0}), 0);
        assertEquals(6.0, out[0], 1e-12);
        assertEquals(105.0, out[1], 1e-12);
    }

    @Test
    void cmpmapSeriesDimensionMismatchError() {
        AstException e =
                assertThrows(AstException.class, () -> new CmpMap(new ZoomMap(2, 2.0), new ZoomMap(3, 3.0), true));
        assertEquals(AstException.AST__INNCO, e.getStatus());
    }

    @Test
    void cmpmapSeriesBadValuePropagation() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {10.0}), true);
        assertEquals(BAD, transformRows(cm, true, new double[] {BAD})[0][0]);
    }

    @Test
    void cmpmapParallelBadValuePropagation() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {10.0}), false);
        assertEquals(BAD, transformRows(cm, true, new double[] {BAD, 5.0})[0][0]);
    }

    @Test
    void cmpmapSimplifiedTwoUnitmapsSeries() {
        Mapping simp = new CmpMap(new UnitMap(2), new UnitMap(2), true).simplify();
        assertArrayEquals(new double[] {3.0, 7.0}, point(transformRows(simp, true, new double[] {3.0, 7.0}), 0));
    }

    @Test
    void cmpmapSimplifiedTwoUnitmapsParallel() {
        Mapping simp = new CmpMap(new UnitMap(1), new UnitMap(2), false).simplify();
        assertEquals(3, simp.getNin());
        assertArrayEquals(
                new double[] {1.0, 2.0, 3.0}, point(transformRows(simp, true, new double[] {1.0, 2.0, 3.0}), 0));
    }

    @Test
    void dynMappingThenMethod() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {5.0}), true);
        assertEquals(11.0, transformRows(cm, true, new double[] {3.0})[0][0], 1e-12);
    }

    @Test
    void dynMappingAlongsideMethod() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 4.0), new ShiftMap(new double[] {100.0}), false);
        assertEquals(2, cm.getNin());
        assertEquals(2, cm.getNout());
        double[] out = point(transformRows(cm, true, new double[] {2.0, 50.0}), 0);
        assertEquals(8.0, out[0], 1e-12);
        assertEquals(150.0, out[1], 1e-12);
    }

    // ------------------------------------------------------------------
    // Shared components (cmpmap.c astInitCmpMap, Transform, Copy and Dump)
    // ------------------------------------------------------------------

    @Test
    void theComponentsAreSharedAndACopyCopiesThem() {
        ZoomMap z = new ZoomMap(1, 2.0);
        ShiftMap s = new ShiftMap(new double[] {1.0});
        CmpMap cm = new CmpMap(z, s, true);
        assertSame(z, cm.getMap1());
        assertSame(s, cm.getMap2());
        assertTrue(cm.isSeries());
        CmpMap copy = (CmpMap) cm.copy();
        assertNotSame(z, copy.getMap1());
        assertNotSame(s, copy.getMap2());
        assertEquals(ChannelText.dump(cm), ChannelText.dump(copy));
    }

    /**
     * A CmpMap records each component's Invert value when it is made, and applies the component
     * in that orientation whatever is done later to the Mapping it shares (cmpmap.c Transform).
     */
    @Test
    void invertingASharedComponentLeavesTheCmpMapAlone() {
        ZoomMap z1 = new ZoomMap(1, 2.0);
        ZoomMap z2 = new ZoomMap(1, 4.0);
        z2.invert();
        CmpMap cm = new CmpMap(z1, z2, true);
        assertFalse(cm.getInvert1());
        assertTrue(cm.getInvert2());
        z1.invert();
        z2.invert();
        assertFalse(cm.getInvert1());
        assertTrue(cm.getInvert2());
        assertEquals(1.5, transformRows(cm, true, new double[] {3.0})[0][0]);
        assertEquals(3.0, transformRows(cm, false, new double[] {1.5})[0][0]);
    }

    /**
     * The dump writes the recorded Invert values as InvA and InvB and each component as it now
     * is, so the two can disagree, and reading the dump back gives a CmpMap that transforms as the
     * original (cmpmap.c Dump and astLoadCmpMap).
     */
    @Test
    void theDumpRecordsBothTheCmpMapsAndTheComponentsOrientation() {
        ZoomMap z1 = new ZoomMap(1, 2.0);
        ZoomMap z2 = new ZoomMap(1, 2.0);
        z2.invert();
        CmpMap cm = new CmpMap(z1, z2, true);
        z2.invert();
        String text = ChannelText.dump(cm);
        assertTrue(text.contains("InvB = 1"), text);
        assertFalse(text.contains("Invert = 1"), text);
        CmpMap back = assertInstanceOf(CmpMap.class, ChannelText.read(text));
        assertEquals(text, ChannelText.dump(back));
        assertEquals(3.0, transformRows(back, true, new double[] {3.0})[0][0]);
        assertEquals(3.0, transformRows(cm, true, new double[] {3.0})[0][0]);
    }

    @Test
    void anInvertedCmpMapAppliesItsComponentsInReverse() {
        CmpMap cm = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {10.0}), true);
        cm.invert();
        assertEquals(5.0, transformRows(cm, true, new double[] {20.0})[0][0]);
        assertEquals(20.0, transformRows(cm, false, new double[] {5.0})[0][0]);
        String text = ChannelText.dump(cm);
        assertEquals(5.0, transformRows((Mapping) ChannelText.read(text), true, new double[] {20.0})[0][0]);
    }

    /** cmpmap.c astInitCmpMap: each direction is defined when both components define it. */
    @Test
    void eachDirectionNeedsBothComponents() {
        CmpMap cm = new CmpMap(new NoInverseMap(), new ZoomMap(1, 2.0), true);
        assertTrue(cm.getTranForward());
        assertFalse(cm.getTranInverse());
        cm.invert();
        assertFalse(cm.getTranForward());
        assertTrue(cm.getTranInverse());
    }

    /** cmpmap.c GetIsLinear: linear when both components are. */
    @Test
    void isLinearNeedsBothComponents() {
        assertTrue(new CmpMap(new ZoomMap(1, 2.0), new WinMap(new double[] {1.0}, new double[] {2.0}), true)
                .getB("IsLinear"));
        assertFalse(new CmpMap(new ZoomMap(1, 2.0), new PermMap(1, null, 1, null, null), true).getB("IsLinear"));
    }

    @Test
    void aDumpWithoutAComponentIsAnError() {
        String text = ChannelText.text(
                " Begin CmpMap",
                "    Nin = 1",
                " IsA Mapping",
                "    MapA =",
                "       Begin UnitMap",
                "          Nin = 1",
                "       IsA Mapping",
                "       End UnitMap",
                " End CmpMap");
        AstException e = assertThrows(AstException.class, () -> ChannelText.read(text));
        assertEquals(AstException.AST__LDERR, e.getStatus());
    }

    /**
     * cmpmap.c {@code Decompose}: an inverted series gives its components in reverse order with
     * their Invert values reversed; an inverted parallel CmpMap reverses only the Invert values.
     */
    @Test
    void decomposeGivesComponentsAndInvertValuesLikeC() {
        boolean[] series = new boolean[1];
        boolean[] inverts = new boolean[2];

        CmpMap inSeries = new CmpMap(new ZoomMap(1, 2.0), invertedShift(), true);
        Mapping[] d = inSeries.decompose(series, inverts);
        assertTrue(series[0]);
        assertInstanceOf(ZoomMap.class, d[0]);
        assertInstanceOf(ShiftMap.class, d[1]);
        assertArrayEquals(new boolean[] {false, true}, inverts);
        inSeries.invert();
        d = inSeries.decompose(series, inverts);
        assertTrue(series[0]);
        assertInstanceOf(ShiftMap.class, d[0]);
        assertInstanceOf(ZoomMap.class, d[1]);
        assertArrayEquals(new boolean[] {false, true}, inverts);

        CmpMap inParallel = new CmpMap(new ZoomMap(1, 2.0), invertedShift(), false);
        d = inParallel.decompose(series, inverts);
        assertFalse(series[0]);
        assertInstanceOf(ZoomMap.class, d[0]);
        assertInstanceOf(ShiftMap.class, d[1]);
        assertArrayEquals(new boolean[] {false, true}, inverts);
        inParallel.invert();
        d = inParallel.decompose(series, inverts);
        assertFalse(series[0]);
        assertInstanceOf(ZoomMap.class, d[0]);
        assertInstanceOf(ShiftMap.class, d[1]);
        assertArrayEquals(new boolean[] {true, false}, inverts);
    }

    private static ShiftMap invertedShift() {
        ShiftMap s = new ShiftMap(new double[] {1.0});
        s.invert();
        return s;
    }

    /**
     * The components {@code decompose} gives are the CmpMap's own, as C's are its cloned pointers
     * (cmpmap.c {@code Decompose}), and the arrays for the flags may be null.
     */
    @Test
    void decomposeSharesTheComponents() {
        ZoomMap zm = new ZoomMap(1, 2.0);
        UnitMap um = new UnitMap(1);
        CmpMap cmp = new CmpMap(zm, um, true);
        Mapping[] d = cmp.decompose(null, null);
        assertEquals(2, d.length);
        assertSame(zm, d[0]);
        assertSame(um, d[1]);
        CmpMap copy = (CmpMap) cmp.copy();
        Mapping[] dc = copy.decompose(null, null);
        assertNotSame(zm, dc[0]);
        assertThrows(AstException.class, () -> ((ZoomMap) dc[0]).setZoom(3.0));
        AstException e = assertThrows(AstException.class, () -> cmp.decompose(new boolean[0], null));
        assertEquals(AstException.AST__DIMIN, e.getStatus());
    }

    /**
     * A FrameSet given as a component is replaced by its base-to-current Mapping, as C's {@code
     * astInitCmpMap} does. The expected dump is C's for the same construction.
     */
    @Test
    void aFramesetComponentBecomesItsMapping() {
        FrameSet fs = new FrameSet(new Frame(2));
        fs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 3.0), new Frame(2));
        CmpMap cmp = new CmpMap(fs, new UnitMap(2), true);
        String want = ChannelText.text(
                " Begin CmpMap \t# Compound Mapping",
                "    Nin = 2 \t# Number of input coordinates",
                " IsA Mapping \t# Mapping between coordinate systems",
                "    MapA = \t# First component Mapping",
                "       Begin ZoomMap \t# Zoom about the origin",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "          Zoom = 3 \t# Zoom factor",
                "       End ZoomMap",
                "    MapB = \t# Second component Mapping",
                "       Begin UnitMap \t# Unit (null) Mapping",
                "          Nin = 2 \t# Number of input coordinates",
                "       IsA Mapping \t# Mapping between coordinate systems",
                "       End UnitMap",
                " End CmpMap");
        assertEquals(want, ChannelText.dump(cmp));
    }

    @Test
    void seriesInversePairOfMathmapsCancelsToUnitmap() {
        MathMap mFwd = new MathMap(1, 1, new String[] {"y=2*x"}, new String[] {"x=0.5*y"});
        mFwd.setSimpFI(true);
        mFwd.setSimpIF(true);
        MathMap mInv = (MathMap) mFwd.copy();
        mInv.invert();
        Mapping simp = new CmpMap(mFwd, mInv, true).simplify();
        assertInstanceOf(UnitMap.class, simp);
    }

    /**
     * A simplified parallel CmpMap whose first component is an inverted series CmpMap is written
     * with the inversion in the inner CmpMap's InvA and InvB, not as an InvA of the outer one or an
     * Invert of the inner one ({@code MathMapTest.aParallelCmpMapWithAnInvertedSeriesSimplifiesAsC}
     * compares the whole dump with C's).
     */
    @Test
    void parallelWithInvertedCmpmapChildCanonicalisesForSerialisation() {
        CmpMap first = makeInnerSeries();
        first.invert();
        CmpMap second = makeInnerSeries();
        Mapping simp = new CmpMap(first, second, false).simplify();
        assertInstanceOf(CmpMap.class, simp);
        String s = ChannelText.dump(simp);
        String[] lines = s.split("\n", -1);
        int outerIndent = -1;
        for (String l : lines) {
            if (l.contains("Begin CmpMap")) {
                outerIndent = l.length() - l.trim().length();
                break;
            }
        }
        boolean outerInva = false;
        int innerInva = 0;
        int innerInvb = 0;
        for (String l : lines) {
            int ind = l.length() - l.replaceAll("^\\s+", "").length();
            if (ind == outerIndent + 3 && l.trim().startsWith("InvA = 1")) {
                outerInva = true;
            }
            if (l.contains("InvA = 1")) {
                innerInva++;
            }
            if (l.contains("InvB = 1")) {
                innerInvb++;
            }
            assertFalse(l.contains("Invert = 1"), "no CmpMap should carry Invert = 1:\n" + s);
        }
        assertFalse(outerInva, "outer parallel must not have InvA:\n" + s);
        assertTrue(innerInva >= 1 && innerInvb >= 1, "inner CmpMap must carry InvA = 1 and InvB = 1:\n" + s);
    }

    private static CmpMap makeInnerSeries() {
        MathMap a = new MathMap(1, 1, new String[] {"y=2*x"}, new String[] {"x=0.5*y"});
        a.setSimpFI(true);
        a.setSimpIF(true);
        return new CmpMap(a, (Mapping) a.copy(), true);
    }

    /** cmpmap.c {@code Equal} compares the components as the CmpMaps apply them. */
    @Test
    void cmpmapEqualityComparesComponentsAsApplied() {
        UnitMap u = new UnitMap(1);
        u.invert();
        assertTrue(new CmpMap(u, new ZoomMap(1, 2.0), true)
                .astEqual(new CmpMap(new UnitMap(1), new ZoomMap(1, 2.0), true)));
        ZoomMap z = new ZoomMap(1, 2.0);
        z.invert();
        assertTrue(new CmpMap(z, new ShiftMap(new double[] {1.0}), true)
                .astEqual(new CmpMap(new ZoomMap(1, 0.5), new ShiftMap(new double[] {1.0}), true)));
        assertFalse(new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {1.0}), true)
                .astEqual(new CmpMap(new ZoomMap(1, 0.5), new ShiftMap(new double[] {1.0}), true)));
    }

    // ------------------------------------------------------------------
    // tests/test_transform_memory.rs: nested series hold no full-size intermediates
    // ------------------------------------------------------------------

    /**
     * The heap {@link CmpMapSeriesMemoryChild} runs in: the points given and their result, each 32
     * MiB, and beyond them half of that and 8 MiB for the JVM's own use. A series CmpMap passes the
     * points between its components 8192 at a time (cmpmap.c {@code Transform}), so eight ZoomMaps
     * in nested series need a few batches of 8192 points beyond the result, whatever the number of
     * points; holding the points between the components would need a full-size intermediate per
     * level, seven in all, and one alone does not fit. Rust bounds the peak beyond the input by the
     * size of the result and 2 MiB of batches.
     */
    private static final String HEAP_MIB = Integer.toString(2 * 32 + 16 + 8);

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        for (int n = in.read(chunk); n >= 0; n = in.read(chunk)) {
            buf.write(chunk, 0, n);
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * Runs {@link CmpMapSeriesMemoryChild} with {@code mode} in a JVM of the heap {@link #HEAP_MIB}
     * describes, with the serial collector and a small young generation, so that the old
     * generation, which holds the large arrays, has nearly all of it.
     */
    private static void assertFitsTheHeap(String mode) throws IOException, InterruptedException {
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder pb = new ProcessBuilder(
                java,
                "-XX:+UseSerialGC",
                "-Xmn4m",
                "-Xmx" + HEAP_MIB + "m",
                "-cp",
                System.getProperty("java.class.path"),
                CmpMapSeriesMemoryChild.class.getName(),
                mode);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = readAll(p.getInputStream());
        assertEquals(0, p.waitFor(), mode + ": " + out);
        assertTrue(out.contains("passed"), mode + ": " + out);
    }

    @Test
    void nestedSeriesHoldsNoFullSizeIntermediates() throws IOException, InterruptedException {
        assertFitsTheHeap("transform");
    }

    @Test
    void nestedSeriesTransformIntoHoldsNoFullSizeIntermediates() throws IOException, InterruptedException {
        assertFitsTheHeap("transformInto");
    }

    @Test
    void nestedSeriesTransformIntoNanHoldsNoFullSizeIntermediates() throws IOException, InterruptedException {
        assertFitsTheHeap("transformIntoNan");
    }

    /**
     * testcmpmap.c Error 16: two parallel CmpMaps in series are merged if that allows any of their
     * components to be simplified. Neither pair of MathMaps here can be, so C gives the CmpMap itself.
     * C checks that the attempt leaves no unused CmpMap behind, by the number in existence; Objects here
     * are not counted, and what is checked is that the attempt changes nothing but the mark that a Mapping
     * has been simplified, which C sets in each of the three CmpMaps.
     */
    @Test
    void parallelCmpMapsThatCannotMergeAreLeftAsTheyAre() {
        MathMap cube = new MathMap(1, 1, new String[] {"y=x**3"}, new String[] {"x=y**(1/3)"});
        MathMap exp = new MathMap(1, 1, new String[] {"y=exp(x)"}, new String[] {"x=log(y)"});
        CmpMap map = new CmpMap(new CmpMap(cube, exp, false), new CmpMap(exp, cube, false), true);
        String before = ChannelText.dump(map);
        assertSame(map, map.simplify());
        String[] after = ChannelText.dump(map).split("(?m)^ *IsSimp = 1.*\\n", -1);
        assertEquals(4, after.length, "three CmpMaps are marked");
        assertEquals(before, String.join("", after));
    }

    /**
     * Rust {@code nested_cmpmap_counts_axes_quickly}: the numbers of inputs and outputs of a
     * deeply nested CmpMap are found within 10 s. Each level adds one input and two outputs, then
     * swaps them by inverting, so a count that confused inputs with outputs is caught.
     */
    @Test
    void nestedCmpMapCountsAxesQuickly() {
        int[] counts = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            Mapping map = new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {0.0});
            for (int i = 0; i < 60; i++) {
                CmpMap inverted =
                        new CmpMap(map, new PermMap(1, new int[] {1}, 2, new int[] {1, -1}, new double[] {0.0}), false);
                inverted.invert();
                map = inverted;
            }
            return new int[] {map.getNin(), map.getNout()};
        });
        assertArrayEquals(new int[] {92, 93}, counts);
    }
}
