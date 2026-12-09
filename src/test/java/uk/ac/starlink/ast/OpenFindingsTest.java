package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import uk.ac.starlink.ast.grf.LogGrf;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The inputs under {@code src/test/resources/fuzz/open/<target>/}: inputs that take longer than
 * {@link FuzzEntry#LIMIT_MILLIS} in this library because they take as long in the C library, which
 * {@code docs/c-library-bugs.md} records. Each has its entry there, which names the input's path
 * under {@code fuzz/open/}, and is read as far as its slow part, without error: a Native dump to
 * its one Object, and a FITS header to the cards of a FitsChan and the Encoding they give, since
 * reading the Object from some headers is the slow part.
 *
 * <p>With {@code -Dast.fuzz.open=true} each is also run as its fuzz target is, and must still take
 * longer than the limit: one that no longer does belongs in {@code fuzz/regressions/}, and its
 * entry is to be removed. A run left going at the limit carries on until the JVM exits.
 */
class OpenFindingsTest {

    /** The system property that makes each input also be run to the limit. */
    static final String OPEN_PROPERTY = "ast.fuzz.open";

    private static String bugs() throws IOException {
        String base = System.getProperty("basedir", System.getProperty("user.dir"));
        return new String(Files.readAllBytes(Paths.get(base, "docs", "c-library-bugs.md")), StandardCharsets.UTF_8);
    }

    /** Reads {@code data} as far as its slow part, as the class comment says, checking each step. */
    private static void readToTheSlowPart(FuzzEntry.Target target, byte[] data, String path) throws IOException {
        switch (target) {
            case NATIVE_READ: {
                Channel ch = new Channel(new ByteArrayInputStream(data), null);
                assertNotNull(ch.read(), path + ": the Object");
                assertNull(ch.read(), path + ": the end of the dump");
                break;
            }
            case FITSCHAN_READ_WRITE: {
                FitsChan fc = new FitsChan();
                List<String> cards = FuzzEntry.cards(data);
                for (String card : cards) {
                    fc.putFits(card, false);
                }
                fc.clear("Card");
                // A card with an illegal value is stored with ASTWARN cards that say so.
                int stored = 0;
                for (String card = fc.findFits("%f", true); card != null; card = fc.findFits("%f", true)) {
                    if (!card.startsWith("ASTWARN ")) {
                        stored++;
                    }
                }
                fc.clear("Card");
                assertEquals(cards.size(), stored, path + ": the cards");
                assertNotNull(fc.getEncoding(), path + ": the Encoding");
                break;
            }
            default:
                throw new AstException("unexpected fuzz target " + target, AstException.AST__INTER);
        }
    }

    private static List<DynamicTest> check(FuzzEntry.Target target, int count) throws IOException {
        List<Path> inputs = FuzzEntry.inputs("open", target);
        assertEquals(count, inputs.size(), target.dir + ": the inputs");
        String bugs = bugs();
        List<DynamicTest> tests = new ArrayList<>();
        for (Path input : inputs) {
            String path = "fuzz/open/" + target.dir + "/" + input.getFileName();
            tests.add(DynamicTest.dynamicTest(input.getFileName().toString(), () -> {
                assertTrue(bugs.contains("`" + path + "`"), path + " has no entry in docs/c-library-bugs.md");
                byte[] data = FuzzEntry.bytes(input);
                readToTheSlowPart(target, data, path);
                if (Boolean.getBoolean(OPEN_PROPERTY)) {
                    FuzzEntry.Outcome o = FuzzEntry.run(target, data, FuzzEntry.LIMIT_MILLIS);
                    assertTrue(o.timedOut, path + " is no longer over the limit: " + o.describe());
                }
            }));
        }
        return tests;
    }

    /** A PolyMap whose iterative inverse may iterate 2147483647 times. */
    @TestFactory
    List<DynamicTest> nativeRead() throws IOException {
        return check(FuzzEntry.Target.NATIVE_READ, 1);
    }

    /**
     * Headers of ten WCS axes, and of nine with a SIP distortion, whose write takes about eight
     * times as long for each axis; headers of 40 and of 99 WCS axes with a spectral axis, whose
     * write matches every part of the WCS axes; and one whose read translates a CD matrix of 300 by
     * 300 elements.
     */
    @TestFactory
    List<DynamicTest> fitschanReadWrite() throws IOException {
        return check(FuzzEntry.Target.FITSCHAN_READ_WRITE, 7);
    }

    /**
     * The border of the Plot of {@code wcsconv/inputs/aitoff.head} at {@code Tol=1e-30}, which is
     * clamped to 1e-7, costs in proportion to 1/Tol in C and here, and takes tens of minutes (the
     * entry "The border of a Plot with an invalid-coordinate boundary takes a time that grows as
     * 1/Tol" of {@code docs/c-library-bugs.md}). Without {@value #OPEN_PROPERTY} only the entry is
     * checked; with it the border is run on a daemon thread, which carries on until the JVM exits,
     * and must still be going at {@link FuzzEntry#LIMIT_MILLIS}: if it is not, the entry is to be
     * removed.
     */
    @Test
    void aTinyTolBorderIsStillSlow() throws IOException, InterruptedException {
        assertTrue(
                bugs().contains("takes a time that grows as 1/Tol"),
                "docs/c-library-bugs.md has no entry for the border at a tiny Tol");
        if (!Boolean.getBoolean(OPEN_PROPERTY)) {
            return;
        }
        FitsChan fc = new FitsChan();
        for (String line : CValues.lines(Fixtures.read("wcsconv/inputs/aitoff.head"))) {
            fc.putFits(line, false);
        }
        fc.clear("Card");
        Plot plot = new Plot(
                (Frame) fc.read(), new float[] {0.1f, 0.1f, 0.9f, 0.9f}, new double[] {0.5, 0.5, 300.5, 300.5});
        plot.set("Tol=1e-30");
        plot.setGrf(new LogGrf(new StringWriter()));
        Thread t = new Thread(plot::border, "tiny-tol-border");
        t.setDaemon(true);
        t.start();
        t.join(FuzzEntry.LIMIT_MILLIS);
        assertTrue(t.isAlive(), "the border at Tol=1e-30 finished within the limit: the finding is fixed");
    }

    /**
     * A grid with MinTick=1000000 draws millions of tick marks and its time grows as the square of
     * MinTick, in C and here (the entry "A grid with a huge MinTick draws millions of tick marks and
     * its time grows as the square of MinTick" of {@code docs/c-library-bugs.md}). Without {@value
     * #OPEN_PROPERTY} only the entry is checked; with it the grid is run on a daemon thread, which
     * carries on until the JVM exits, and must still be going at {@link FuzzEntry#LIMIT_MILLIS}: if
     * it is not, the entry is to be removed.
     */
    // The thread records whatever kills it, an OutOfMemoryError included.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    @Test
    void aHugeMinTickGridIsStillSlow() throws IOException, InterruptedException {
        assertTrue(
                bugs().contains("A grid with a huge MinTick draws millions of tick marks"),
                "docs/c-library-bugs.md has no entry for a grid with a huge MinTick");
        if (!Boolean.getBoolean(OPEN_PROPERTY)) {
            return;
        }
        Plot plot = PlotDrawTest.gridCasePlot("car3");
        plot.set("MinTick=1000000");
        plot.setGrf(new LogGrf(new StringWriter()));
        // Only a normal return, within the limit, means the finding is fixed: a thread that dies of
        // an error (running out of memory, say) is no longer going but has not finished the grid.
        AtomicBoolean returned = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread t = new Thread(
                () -> {
                    try {
                        plot.grid();
                        returned.set(true);
                    } catch (Throwable e) {
                        failure.set(e);
                    }
                },
                "huge-mintick-grid");
        t.setDaemon(true);
        t.start();
        t.join(FuzzEntry.LIMIT_MILLIS);
        assertFalse(returned.get(), "the grid at MinTick=1000000 finished within the limit: the finding is fixed");
        assertTrue(failure.get() == null || failure.get() instanceof OutOfMemoryError, "failed with " + failure.get());
        assertNull(
                failure.get() instanceof AstException ? failure.get() : null, "the grid failed with an AstException");
    }

    /** A Writer that discards what it is given, and fails once told to stop, so that a grid that never ends can be ended. */
    private static final class StoppableSink extends Writer {
        private final AtomicBoolean stopped = new AtomicBoolean();

        @Override
        public void write(char[] buf, int off, int len) throws IOException {
            if (stopped.get()) {
                throw new IOException("stopped");
            }
        }

        @Override
        public void flush() {
            // Nothing is kept.
        }

        @Override
        public void close() {
            // Nothing is held.
        }
    }

    /**
     * A grid whose MajTickLen or MinTickLen is NaN or infinite never ends, in C and here: {@code
     * Fpoly} marks polyline 0 and not the one it chose as drawn, and a polyline with a NaN end is
     * chosen and drawn again for ever (the entry "A grid whose MajTickLen or MinTickLen is not a
     * finite number never ends" of {@code docs/c-library-bugs.md}). Without {@value #OPEN_PROPERTY}
     * only the entry is checked; with it each grid is run on a daemon thread and must still be going
     * at {@link FuzzEntry#LIMIT_MILLIS}; the thread is then ended by failing its graphics output.
     */
    @Test
    void aNonFiniteTickLengthGridIsStillEndless() throws IOException, InterruptedException {
        assertTrue(
                bugs().contains("A grid whose MajTickLen or MinTickLen is not a finite number never ends"),
                "docs/c-library-bugs.md has no entry for a grid with a non-finite tick length");
        if (!Boolean.getBoolean(OPEN_PROPERTY)) {
            return;
        }
        for (String attr : new String[] {"MajTickLen=nan", "MajTickLen=inf", "MinTickLen=nan", "MinTickLen=inf"}) {
            checkEndless(attr);
        }
    }

    // The thread records whatever kills it.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static void checkEndless(String attr) throws InterruptedException {
        Plot plot = PlotDrawTest.gridCasePlot("car3");
        plot.set(attr);
        try (StoppableSink sink = new StoppableSink()) {
            plot.setGrf(new LogGrf(sink));
            AtomicBoolean returned = new AtomicBoolean();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread t = new Thread(
                    () -> {
                        try {
                            plot.grid();
                            returned.set(true);
                        } catch (Throwable e) {
                            failure.set(e);
                        }
                    },
                    "non-finite-tick-grid");
            t.setDaemon(true);
            t.start();
            t.join(FuzzEntry.LIMIT_MILLIS);
            boolean ended = !t.isAlive();
            sink.stopped.set(true);
            t.join();
            assertFalse(ended, attr + ": the grid ended within the limit: the finding is fixed");
            assertFalse(returned.get(), attr);
            assertInstanceOf(AstException.class, failure.get(), attr);
        }
    }
}
