package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.YamlAsdfLeaf.MAX_YAML_WRITE_POLYNOMIAL_VALUES;
import static uk.ac.starlink.ast.YamlAsdfReader.MAX_YAML_MAPPING_NESTING;
import static uk.ac.starlink.ast.YamlAsdfSimplify.MAX_YAML_WRITE_STEP_DEPTH;
import static uk.ac.starlink.ast.YamlAsdfWriter.MAX_YAML_WRITE_NESTING;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.function.IntFunction;
import java.util.stream.DoubleStream;
import org.junit.jupiter.api.Test;

/**
 * The limits on what a YamlChan writes as ASDF, and the time that large Objects take. What is at a
 * limit is written on a stack of 512 KiB, half that of a thread of 1 MiB, and what is beyond it is
 * refused with nothing written.
 */
class YamlAsdfWriteLimitsTest {

    private static final int LIMIT = MAX_YAML_WRITE_NESTING;

    /** The time a large Object is given, many times what a write needs that grows as its size does. */
    private static final Duration LARGE_WRITE = Duration.ofSeconds(10);

    private static final double[] ROTATION = {0.6, -0.8, 0.8, 0.6};

    // ------------------------------------------------------------------
    // Building Mappings
    // ------------------------------------------------------------------

    /**
     * A chain of {@code depth} CmpMaps, each holding the last and a new Mapping of {@code leaf}, around
     * one more: nested {@code depth + 1} deep.
     */
    private static Mapping chain(int depth, boolean series, IntFunction<Mapping> leaf) {
        Mapping map = leaf.apply(0);
        for (int i = 0; i < depth; i++) {
            Mapping next = leaf.apply(i);
            map = i % 2 == 0 ? new CmpMap(map, next, series) : new CmpMap(next, map, series);
        }
        return map;
    }

    /** A ShiftMap of one axis, written as a {@code shift}. */
    private static Mapping shift(int i) {
        return new ShiftMap(new double[] {i});
    }

    private static Mapping shift2(int i) {
        return new ShiftMap(new double[] {i, 1.0});
    }

    private static Mapping zoom2(int i) {
        return new ZoomMap(2, i + 2.0);
    }

    private static WcsMap wcsMap(int naxes) {
        return new WcsMap(naxes, WcsMap.AST__TAN, 1, 2);
    }

    /**
     * A PolyMap with an inverse: a {@code compose} of a {@code remap_axes} and a {@code concatenate} of
     * two {@code polynomial}s, with the same for the inverse as its custom inverse.
     */
    private static Mapping polyMap() {
        double[] forward = {2.0, 1.0, 1.0, 0.0, 4.0, 2.0, 0.0, 1.0};
        double[] inverse = {0.5, 1.0, 1.0, 0.0, 0.25, 2.0, 0.0, 1.0};
        return new PolyMap(2, 2, 2, forward, 2, inverse);
    }

    /** The first {@code n} Mappings of {@code leaf} in series, split into two halves at each level. */
    private static Mapping balanced(int first, int n, IntFunction<Mapping> leaf) {
        return n == 1
                ? leaf.apply(first)
                : new CmpMap(balanced(first, n / 2, leaf), balanced(first + n / 2, n - n / 2, leaf), true);
    }

    /** A matrix and then shifts, the first two of which a CmpMap in series writes as an {@code affine}. */
    private static Mapping affineLeaf(int i) {
        return i == 0 ? new MatrixMap(2, 2, 0, ROTATION) : shift2(i);
    }

    /**
     * A chain of CmpMaps in series nested {@code depth + 1} deep, around one written as an {@code affine},
     * with a ShiftMap beside each: the affine applied first, or last.
     */
    private static Mapping affineChain(int depth, boolean first) {
        Mapping map = new CmpMap(affineLeaf(0), shift2(0), true);
        for (int i = 1; i < depth; i++) {
            map = first ? new CmpMap(map, shift2(i), true) : new CmpMap(shift2(i), map, true);
        }
        return map;
    }

    /** {@code map} between two Frames, or two SkyFrames. */
    private static FrameSet inFrameSet(Mapping map, boolean sky) {
        if (!sky) {
            return YamlWriteCases.plain(map);
        }
        FrameSet fs = new FrameSet(new SkyFrame());
        fs.addFrame(FrameSet.AST__BASE, map, new SkyFrame());
        return fs;
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    private static String write(MemoryYamlChan chan, AstObject obj) {
        chan.setYamlEncoding("ASDF");
        try {
            assertEquals(1, chan.write(obj));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return chan.text();
    }

    private static String assertWritten(AstObject obj) {
        String text = NestingLimitsTest.onSmallStack(() -> write(new MemoryYamlChan(), obj));
        assertTrue(text.endsWith("...\n"), text);
        return text;
    }

    private static void assertRefused(AstObject obj, String message) {
        MemoryYamlChan chan = new MemoryYamlChan();
        AstException e = assertThrows(AstException.class, () -> NestingLimitsTest.onSmallStack(() -> write(chan, obj)));
        assertEquals(AstException.AST__YAML, e.getStatus());
        assertEquals("astWrite(YamlChan): " + message, e.getMsgText().split("\n", -1)[0]);
        assertEquals("", chan.text());
    }

    /** That {@code atLimit} is written and {@code beyond} is refused as nested too deeply. */
    private static void assertLimit(AstObject atLimit, AstObject beyond) {
        assertWritten(atLimit);
        assertRefused(beyond, "Transforms nested more than " + LIMIT + " deep cannot be written.");
    }

    private static void assertOneAffine(AstObject obj) {
        assertEquals(2, assertWritten(obj).split("!transform/affine-", -1).length);
    }

    // ------------------------------------------------------------------
    // Nesting
    // ------------------------------------------------------------------

    @Test
    void aMappingNestedBeyondTheLimitIsRefused() {
        for (boolean series : new boolean[] {true, false}) {
            for (boolean inverted : new boolean[] {false, true}) {
                Mapping atLimit = chain(LIMIT - 1, series, YamlAsdfWriteLimitsTest::shift);
                Mapping beyond = chain(LIMIT, series, YamlAsdfWriteLimitsTest::shift);
                if (inverted) {
                    atLimit.invert();
                    beyond.invert();
                }
                assertLimit(atLimit, beyond);
            }
        }
    }

    /** {@code depth} TranMaps, each the inverse Mapping of the next, around a ShiftMap. */
    private static Mapping customInverses(int depth) {
        Mapping map = shift(0);
        for (int i = 0; i < depth; i++) {
            map = new TranMap(shift(i + 1), map);
        }
        return map;
    }

    /** Each TranMap is written as a transform that holds the last as its custom inverse. */
    @Test
    void aChainOfCustomInversesBeyondTheLimitIsRefused() {
        assertLimit(customInverses(LIMIT - 1), customInverses(LIMIT));
    }

    /** A PolyMap has transforms a level below it, and a SphMap and a WcsMap of two axes two levels. */
    @Test
    void aChainEndingInMappingsWrittenWithLevelsBelowThemIsRefusedBeyondTheLimit() {
        assertTrue(LIMIT - 2 >= MAX_YAML_MAPPING_NESTING, "deeper than a read admits");
        IntFunction<Mapping> poly = i -> polyMap();
        assertLimit(chain(LIMIT - 2, false, poly), chain(LIMIT - 1, false, poly));
        IntFunction<Mapping> sph = i -> new SphMap();
        assertLimit(chain(LIMIT - 3, false, sph), chain(LIMIT - 2, false, sph));
        IntFunction<Mapping> wcs = i -> wcsMap(2);
        assertLimit(chain(LIMIT - 3, false, wcs), chain(LIMIT - 2, false, wcs));
    }

    /** It is written as a chain of the Mappings it applies, the sequence replaced by its transform. */
    @Test
    void aChainHoldingASequenceBeyondTheLimitIsRefused() {
        for (boolean first : new boolean[] {true, false}) {
            assertOneAffine(affineChain(LIMIT - 1, first));
            assertLimit(affineChain(LIMIT - 1, first), affineChain(LIMIT, first));
        }
    }

    /**
     * A CmpMap holding a sequence written as one transform is written as a chain with a level for each
     * Mapping, however few levels it nests. The affine replaces two Mappings, and the ShiftMap that the
     * chain joins first is a {@code concatenate} of a level more.
     */
    @Test
    void aCmpMapWhoseChainOfMappingsIsBeyondTheLimitIsRefused() {
        assertOneAffine(balanced(0, LIMIT, YamlAsdfWriteLimitsTest::affineLeaf));
        assertLimit(
                balanced(0, LIMIT, YamlAsdfWriteLimitsTest::affineLeaf),
                balanced(0, LIMIT + 1, YamlAsdfWriteLimitsTest::affineLeaf));
    }

    /** A WcsMap of three axes has three levels below it, so a chain of them is as deep as a read admits. */
    @Test
    void aChainOfWcsMapsBeyondTheLimitIsRefused() {
        assertEquals(MAX_YAML_MAPPING_NESTING + 3, LIMIT);
        assertLimit(
                chain(MAX_YAML_MAPPING_NESTING - 1, true, i -> wcsMap(3)),
                chain(MAX_YAML_MAPPING_NESTING, true, i -> wcsMap(3)));
    }

    /** Each is written as a {@code concatenate} of the first axis and the rest. */
    @Test
    void aShiftMapOrZoomMapOfTooManyAxesIsRefused() {
        double[] shifts = new double[LIMIT + 1];
        for (int i = 0; i < shifts.length; i++) {
            shifts[i] = i;
        }
        assertLimit(new ShiftMap(Arrays.copyOf(shifts, LIMIT)), new ShiftMap(shifts));
        assertLimit(new ZoomMap(LIMIT, 2.0), new ZoomMap(LIMIT + 1, 2.0));
    }

    private static WinMap winMap(int naxes) {
        double[] ina = new double[naxes];
        double[] inb = new double[naxes];
        double[] outa = new double[naxes];
        double[] outb = new double[naxes];
        for (int i = 0; i < naxes; i++) {
            ina[i] = i;
            inb[i] = 2.0 * i + 1.0;
            outa[i] = 3.0 * i - 1.0;
            outb[i] = (double) i * i + 4.0;
        }
        return new WinMap(naxes, ina, inb, outa, outb);
    }

    /** It is written as a {@code concatenate} of the first two axes and the rest. */
    @Test
    void aWinMapOfTooManyAxesIsRefused() {
        assertLimit(winMap(2 * LIMIT), winMap(2 * LIMIT + 1));
    }

    /** A PermMap whose outputs are its input and a constant in turn. */
    private static PermMap alternating(int nout) {
        int[] outperm = new int[nout];
        for (int i = 0; i < nout; i++) {
            outperm[i] = i % 2 == 0 ? 1 : -1;
        }
        return new PermMap(1, new int[] {1}, nout, outperm, new double[] {5.0});
    }

    @Test
    void aPermMapOfTooManyRunsIsRefused() {
        assertLimit(alternating(LIMIT - 1), alternating(LIMIT));
    }

    @Test
    void aFrameSetWhoseMappingIsNestedBeyondTheLimitIsRefused() {
        assertLimit(
                inFrameSet(chain(LIMIT - 1, true, YamlAsdfWriteLimitsTest::shift), false),
                inFrameSet(chain(LIMIT, true, YamlAsdfWriteLimitsTest::shift), false));
        assertLimit(
                inFrameSet(chain(LIMIT - 2, false, i -> polyMap()), false),
                inFrameSet(chain(LIMIT - 1, false, i -> polyMap()), false));
        assertLimit(
                inFrameSet(chain(LIMIT - 2, true, YamlAsdfWriteLimitsTest::zoom2), true),
                inFrameSet(chain(LIMIT - 1, true, YamlAsdfWriteLimitsTest::zoom2), true));
    }

    /**
     * The step between two SkyFrames is written as a chain of a {@code compose} for each ZoomMap after
     * the first, its scalings between degrees and radians merged into the ZoomMaps at its ends.
     */
    @Test
    void aStepWhoseSimplifiedTransformIsBeyondTheLimitIsRefused() {
        int deepest = MAX_YAML_WRITE_STEP_DEPTH - 1;
        String text = assertWritten(inFrameSet(balanced(0, deepest, YamlAsdfWriteLimitsTest::zoom2), true));
        assertFalse(text.contains("AST__D"), text);
        assertRefused(
                inFrameSet(balanced(0, deepest + 1, YamlAsdfWriteLimitsTest::zoom2), true),
                "A step whose transform nests more than " + MAX_YAML_WRITE_STEP_DEPTH
                        + " deep when simplified cannot be written.");
    }

    // ------------------------------------------------------------------
    // Polynomials
    // ------------------------------------------------------------------

    /** A PolyMap of one term, whose input axes have the powers given. */
    private static PolyMap term(int... powers) {
        double[] coeffs = DoubleStream.concat(
                        DoubleStream.of(1.0, 1.0), Arrays.stream(powers).asDoubleStream())
                .toArray();
        return new PolyMap(powers.length, 1, 1, coeffs, 0, new double[0]);
    }

    /** A polynomial is written as a table of a coefficient for each power of each axis. */
    @Test
    void aPolynomialTableIsBounded() {
        int limit = MAX_YAML_WRITE_POLYNOMIAL_VALUES;
        int[][] refused = {
            {limit},
            {Integer.MAX_VALUE},
            {1 << 30, 1 << 30},
            {Integer.MAX_VALUE, Integer.MAX_VALUE},
            {999, 1000},
            {0, limit}
        };
        for (int[] powers : refused) {
            AstException e = assertThrows(AstException.class, () -> write(new MemoryYamlChan(), term(powers)));
            assertEquals(AstException.AST__YAML, e.getStatus());
            assertTrue(e.getMsgText().contains("more than " + limit + " values"), e.getMsgText());
        }
        for (int[] powers : new int[][] {{limit - 1}, {999, 999}}) {
            assertTrue(assertWritten(term(powers)).contains("polynomial"));
        }
    }

    // ------------------------------------------------------------------
    // Time
    // ------------------------------------------------------------------

    private static String assertWrittenInTime(AstObject obj) {
        return assertTimeoutPreemptively(LARGE_WRITE, () -> write(new MemoryYamlChan(), obj));
    }

    @Test
    void aChainOfManyFramesIsWrittenInTime() {
        FrameSet fs = new FrameSet(new Frame(1));
        for (int i = 1; i < 2000; i++) {
            fs.addFrame(FrameSet.AST__CURRENT, shift(i), new Frame(1));
        }
        assertEquals(2001, assertWrittenInTime(fs).split("gwcs/step-", -1).length);
    }

    /** An {@code affine} has two axes, so ASDF has no equivalent of a larger matrix. */
    @Test
    void aLargeMatrixIsFoundToHaveNoEquivalentInTime() {
        double[] elements = new double[1_000_000];
        for (int i = 0; i < elements.length; i++) {
            elements[i] = i * 0.37 + 1.0;
        }
        FrameSet fs = inFrameSet(new MatrixMap(1000, 1000, 0, elements), false);
        MemoryYamlChan chan = new MemoryYamlChan();
        chan.setYamlEncoding("ASDF");
        assertEquals(0, (int) assertTimeoutPreemptively(LARGE_WRITE, () -> chan.write(fs)));
        assertEquals("", chan.text());
    }

    @Test
    void aLargePolynomialIsWrittenInTime() {
        int n = MAX_YAML_WRITE_POLYNOMIAL_VALUES;
        double[] coeffs = new double[3 * n];
        for (int i = 0; i < n; i++) {
            coeffs[3 * i] = i * 0.37 + 1.0;
            coeffs[3 * i + 1] = 1.0;
            coeffs[3 * i + 2] = i;
        }
        String text = assertWrittenInTime(new PolyMap(1, 1, n, coeffs, 0, new double[0]));
        assertTrue(text.contains("370000.63"), "the last coefficient");
    }

    /** Each level holds the one below twice, so that they stand for as many Mappings as 2 to that power. */
    @Test
    void nestedTranMapsThatShareTheirComponentsAreWrittenInTime() {
        Mapping map = new ShiftMap(new double[] {1.5});
        for (int i = 1; i < MAX_YAML_WRITE_NESTING; i++) {
            map = new TranMap(map, map);
        }
        String text = assertWrittenInTime(map);
        assertTrue(text.contains("transform: !transform/shift-1.2.0\n"), text);
    }
}
