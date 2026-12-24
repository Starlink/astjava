package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static uk.ac.starlink.ast.YamlAsdfReader.MAX_YAML_FRAME_AXES;
import static uk.ac.starlink.ast.YamlAsdfReader.MAX_YAML_MAPPINGS;
import static uk.ac.starlink.ast.YamlAsdfReader.MAX_YAML_SIMPLIFIED_VALUES;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The limits on what a YamlChan builds from an ASDF document, and the time that large ones take. */
class YamlAsdfLimitsTest {

    private static final String SHIFT = "!transform/shift-1.2.0 {offset: 1.0}";

    /** The time a large document is given, many times what a read needs that grows as its length does. */
    private static final Duration LARGE_READ = Duration.ofSeconds(10);

    private static final String HEAD = "%YAML 1.1\n%TAG ! tag:stsci.edu:asdf/\n--- !core/asdf-1.1.0\n";

    /** A step of a wcs, at the indentation of {@link #wcs}. */
    private static String step(String frame, String transform) {
        return "  - !<tag:stsci.edu:gwcs/step-1.0.0>\n    frame: !<tag:stsci.edu:gwcs/frame-1.0.0> {" + frame
                + "}\n    transform: " + transform + "\n";
    }

    private static String wcs(String... steps) {
        return "wcs: !<tag:stsci.edu:gwcs/wcs-1.0.0>\n  name: ''\n  steps:\n" + String.join("", steps) + "...\n";
    }

    /** A document whose one transform is {@code transform}. */
    private static String document(String transform) {
        return HEAD + wcs(step("name: a", transform), step("name: b", "null"));
    }

    private static FrameSet read(String text) {
        try {
            return (FrameSet) new MemoryYamlChan(text).read();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The transform {@code cls} of {@code n} of {@code each}. */
    private static String joined(String cls, int n, String each) {
        return "!transform/" + cls + "-1.2.0 {forward: [" + String.join(", ", Collections.nCopies(n, each)) + "]}";
    }

    private static void assertRefused(String text, String message) {
        AstException e = assertThrows(AstException.class, () -> NestingLimitsTest.onSmallStack(() -> read(text)));
        assertEquals(AstException.AST__YAML, e.getStatus());
        assertEquals("astRead(YamlChan): " + message, e.getMsgText().split("\n", -1)[0]);
    }

    /** A chain is a CmpMap of a CmpMap, and so on, so has as many levels as it has Mappings. */
    @Test
    void aChainAtTheLimitIsReadOnASmallStackAndWritten() {
        String dump = NestingLimitsTest.onSmallStack(() -> {
            FrameSet fs = read(document(joined("compose", MAX_YAML_MAPPINGS, SHIFT)));
            assertEquals(MAX_YAML_MAPPINGS, fs.tran1(1, new double[] {0.0}, true)[0]);
            return ChannelText.dump(fs);
        });
        assertEquals(2, ((FrameSet) ChannelText.read(dump)).getNframe());
    }

    @Test
    void aLongerChainIsRefused() {
        assertRefused(
                document(joined("compose", MAX_YAML_MAPPINGS + 1, SHIFT)),
                "Mappings nested more than 129 deep cannot be read.");
    }

    @Test
    void combiningMoreMappingsIsRefused() {
        String half = joined("compose", 65, SHIFT);
        assertRefused(
                document(joined("concatenate", 2, half)), "A Mapping combining more than 129 Mappings cannot be read.");
        String less = joined("compose", 64, SHIFT);
        assertEquals(2, read(document(joined("concatenate", 2, less))).getNin());
    }

    /** The operands that a divide keeps count as well as the Mapping that divides them. */
    @Test
    void theOperandsKeptByADivideAreCounted() {
        // Twice 31 operands, two PermMaps and a MathMap, and the operands kept.
        assertEquals(
                1,
                read(document(joined("divide", 2, joined("compose", 31, SHIFT))))
                        .getNin());
        assertRefused(
                document(joined("divide", 2, joined("compose", 32, SHIFT))),
                "A Mapping combining more than 129 Mappings cannot be read.");
    }

    @Test
    void theSizeOfANestedDivideIsThatOfAWalkThroughIt() {
        String compose = joined("compose", 3, SHIFT);
        String pair = "!transform/concatenate-1.2.0 {forward: [" + compose + ", " + SHIFT + "]}";
        String inner = "!transform/divide-1.2.0 {forward: [" + pair + ", " + pair + "]}";
        String outer = "!transform/divide-1.2.0 {forward: [" + inner + ", " + pair + "]}";
        for (String transform : new String[] {inner, outer}) {
            KeyMap km = YamlAsdfClassTest.sub(
                    YamlAsdfClassTest.tree("t: " + transform.replace("!transform/", "!s!asdf/transform/")), "t");
            YamlAsdfReader.Nested nested = YamlAsdfCompound.readDivide(new YamlAsdfReader(false), km);
            YamlAsdfReader.Size walked = YamlAsdfReader.Size.of(nested.map);
            assertEquals(walked.depth, nested.size.depth);
            assertEquals(walked.count, nested.size.count);
        }
    }

    /** A document whose one simplification counts {@code 9 + padding} values. */
    private static String padded(int padding) {
        String values = String.join(", ", Collections.nCopies(padding, "0"));
        return HEAD + wcs(step("name: a", SHIFT + "\n    padding: [" + values + "]"), step("name: b", "null"));
    }

    @Test
    void simplificationsAreCounted() {
        assertEquals(2, read(padded(MAX_YAML_SIMPLIFIED_VALUES - 9)).getNframe());
        assertRefused(
                padded(MAX_YAML_SIMPLIFIED_VALUES - 8),
                "Transforms whose simplifications count more than 20000 values cannot be read.");
    }

    /**
     * Steps that share a transform of {@code units} pairs of shifts and polynomials, inside {@code
     * levels} concatenates that each simplify it.
     */
    private static String aliasedConcatenates(int units, int levels, int nsteps) {
        String poly = "!transform/polynomial-1.2.0 {coefficients: !core/ndarray-1.0.0 {data: [0.0, 1.0, 1.0]}}";
        String transform =
                joined("compose", units, joined("concatenate", 2, SHIFT) + ", " + joined("concatenate", 2, poly));
        for (int i = 0; i < levels; i++) {
            transform = joined("concatenate", 1, transform);
        }
        String frame = "axes_names: [a, b], name: f";
        String[] steps = new String[nsteps + 1];
        for (int i = 0; i < nsteps; i++) {
            steps[i] = step(frame, i == 0 ? "&T " + transform : "*T");
        }
        steps[nsteps] = step(frame, "null");
        return HEAD + wcs(steps);
    }

    @Test
    void repeatedSimplificationsAreRefused() {
        assertTimeoutPreemptively(LARGE_READ, () -> {
            for (int nsteps : new int[] {10, 1}) {
                assertRefused(
                        aliasedConcatenates(32, 60, nsteps),
                        "Transforms whose simplifications count more than 20000 values cannot be read.");
            }
            assertEquals(2, read(aliasedConcatenates(8, 15, 1)).getNframe());
        });
    }

    private static String identities(int ndim, int nsteps) {
        String[] steps = new String[nsteps + 1];
        for (int i = 0; i < nsteps; i++) {
            steps[i] = step("name: f", "!transform/identity-1.2.0 {n_dims: " + ndim + "}");
        }
        steps[nsteps] = step("name: f", "null");
        return HEAD + wcs(steps);
    }

    @Test
    void theAxesAFrameTakesFromATransformAreLimited() {
        assertEquals(15, read(identities(15, 3)).getNaxes());
        String text = "A frame with more than 10000 axes cannot be read.";
        assertRefused(identities(MAX_YAML_FRAME_AXES + 1, 3), text);
        assertRefused(identities(65_536, 41), text);
    }

    @Test
    void theAxesAFrameGivesItselfAreLimited() {
        assertEquals(
                MAX_YAML_FRAME_AXES,
                read(HEAD + wcs(step("naxes: " + MAX_YAML_FRAME_AXES, "null"))).getNaxes());
        assertRefused(
                HEAD + wcs(step("naxes: " + (MAX_YAML_FRAME_AXES + 1), "null")),
                "A frame with more than 10000 axes cannot be read.");
    }

    /** A document with {@code before} ahead of its wcs is read in time. */
    private static void assertReadInTime(String before) {
        String text = HEAD + before + document(SHIFT).substring(HEAD.length());
        assertEquals(2, assertTimeoutPreemptively(LARGE_READ, () -> read(text)).getNframe());
    }

    @Test
    void manyKeysAndAnchorsAreReadQuickly() {
        StringBuilder keys = new StringBuilder();
        StringBuilder anchors = new StringBuilder();
        for (int i = 0; i < 20_000; i++) {
            keys.append('k').append(i).append(": ").append(i).append('\n');
            anchors.append('k').append(i).append(": &a").append(i).append(" 1\n");
        }
        assertReadInTime(keys.toString());
        assertReadInTime(anchors.toString());
    }

    @Test
    void aLongInlineArrayIsReadQuickly() {
        assertReadInTime("data: [" + String.join(", ", Collections.nCopies(1_000_000, "1.5")) + "]\n");
    }

    /** A polynomial of a million coefficients is built before its simplification is refused. */
    @Test
    void aLargePolynomialIsBuiltQuickly() {
        String row = "[" + String.join(", ", Collections.nCopies(1000, "1.0")) + "]";
        String rows = "[" + String.join(", ", Collections.nCopies(1000, row)) + "]";
        String text = document("!transform/polynomial-1.2.0 {coefficients: !core/ndarray-1.0.0 {data: " + rows + "}}");
        assertTimeoutPreemptively(
                LARGE_READ,
                () -> assertRefused(
                        text, "Transforms whose simplifications count more than 20000 values cannot be read."));
    }

    /** A matrix too large to simplify is refused before its inverse is found. */
    @Test
    void aLargeMatrixIsRefusedQuickly() {
        int n = 2000;
        Random random = new Random(1);
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < n; i++) {
            rows.append(i == 0 ? "[" : ", [").append(random.nextInt(10));
            for (int j = 1; j < n; j++) {
                rows.append(", ").append(random.nextInt(10));
            }
            rows.append(']');
        }
        String text = document("!transform/affine-1.3.0 {matrix: !core/ndarray-1.0.0 {data: [" + rows
                + "]}, translation: !core/ndarray-1.0.0 {data: [0.0]}}");
        assertTimeoutPreemptively(
                LARGE_READ,
                () -> assertRefused(
                        text, "Transforms whose simplifications count more than 20000 values cannot be read."));
    }
}
