package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Replays each input under {@code src/test/resources/fuzz/regressions/<target>/}, as the Rust
 * port's {@code tests/test_fuzz_regressions.rs} replays its {@code tests/regressions/}: each must
 * finish within {@link FuzzEntry#LIMIT_MILLIS} and throw nothing but {@link AstException}. The
 * inputs, and where each came from, are listed in {@code fuzz/README.md}.
 *
 * <p>On Java 8 one input is not replayed, and is reported as skipped ({@link #reasonToSkip}):
 * writing back the FrameSet of three Frames of 65536 axes needs about 1.15 GB of heap under the
 * parallel collector, Java 8's default, whose old generation is two thirds of the tests' 2 GB
 * heap, too little margin for a test. Later runtimes collect with G1, under which it needs about
 * 0.9 GB, and replay it.
 */
class FuzzRegressionTest {

    /** The input whose write back needs about 1.15 GB of heap under Java 8's collector. */
    private static final String WIDE_WRITE = "three-frames-of-65536-axes-written-back";

    /**
     * Why the input {@code name} is not replayed on a Java runtime whose {@code
     * java.specification.version} is {@code version}, or null if it is replayed.
     */
    static String reasonToSkip(String name, String version) {
        if ("1.8".equals(version) && WIDE_WRITE.equals(name)) {
            return "writing back three Frames of 65536 axes needs about 1.15 GB of heap under Java 8's"
                    + " parallel collector, too near the old generation it has in the tests' 2 GB heap";
        }
        return null;
    }

    private static List<DynamicTest> replay(FuzzEntry.Target target, int count) {
        List<Path> inputs = FuzzEntry.inputs("regressions", target);
        assertEquals(count, inputs.size(), target.dir + ": the inputs");
        List<DynamicTest> tests = new ArrayList<>();
        for (Path input : inputs) {
            String name = input.getFileName().toString();
            tests.add(DynamicTest.dynamicTest(name, () -> {
                String skip = reasonToSkip(name, System.getProperty("java.specification.version"));
                assumeTrue(skip == null, skip);
                FuzzEntry.Outcome o = FuzzEntry.run(target, FuzzEntry.bytes(input), FuzzEntry.LIMIT_MILLIS);
                if (o.failure != null) {
                    throw new AssertionError(target.dir + "/" + name + ": " + o.describe(), o.failure);
                }
                assertTrue(o.passed(), target.dir + "/" + name + ": " + o.describe());
            }));
        }
        return tests;
    }

    /**
     * The Rust port's 6 Native inputs, the one it keeps open for its memory that this library reads
     * and writes within the bounds, the one it keeps open for its time that this library finishes at
     * once, and 2 the fuzz driver found.
     */
    @TestFactory
    @SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // replay asserts.
    List<DynamicTest> nativeReadFindings() {
        return replay(FuzzEntry.Target.NATIVE_READ, 10);
    }

    /**
     * The Rust port's 18 FITS inputs, the 4 it keeps open that C, and so this library, refuses at
     * once, and 2 the fuzz driver found.
     */
    @TestFactory
    @SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // replay asserts.
    List<DynamicTest> fitschanReadWriteFindings() {
        return replay(FuzzEntry.Target.FITSCHAN_READ_WRITE, 24);
    }

    @Test
    void onlyTheWriteOfThreeFramesOf65536AxesIsSkippedAndOnlyOnJava8() {
        assertNotNull(reasonToSkip("three-frames-of-65536-axes-written-back", "1.8"));
        assertNull(reasonToSkip("three-frames-of-65536-axes-written-back", "21"));
        assertNull(reasonToSkip("three-frames-of-65536-axes-written-back", "11"));
        assertNull(reasonToSkip("shiftmap-of-65536-axes-with-no-shifts", "1.8"));
    }
}
