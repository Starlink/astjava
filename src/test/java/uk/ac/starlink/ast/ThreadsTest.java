package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * What Objects and threads share: the class initialisers, the tables of the process and the values
 * kept for a thread. An Object may pass from one thread to another, but no two use it at once. The
 * hand-over of Objects follows C's {@code testthreadexit.c}, whose memory cache, locks and unloading
 * have no counterpart here, and {@code testthreads.c}.
 *
 * <p>C gives each Object a lock, which a thread must hold to use it. Here nothing locks an Object: the
 * threads that share one arrange between them that one uses it at a time, or each takes a copy. So of
 * {@code testthreads.c} {@code test_unlocked_use_fails} has no counterpart, and the others are {@link
 * #threadsUseCopiesOfOneMappingAtOnce}, {@link #aChebymapTakesItsInverseToAnotherThread} and {@link
 * #aThreadCopiesAnObjectOnceAnotherHasDoneWithIt}; {@code testlockcontention.c}, which is about {@code
 * astLock} alone, has none.
 */
class ThreadsTest {

    private static final int NTHREAD = 8;

    /** The longest any thread or program may take, in seconds. */
    private static final long LIMIT = 60;

    /** The FrameSet of a header whose MJD-OBS is converted to TDB through a pair of TimeFrames. */
    static FrameSet readHeader() throws IOException {
        return (FrameSet) FitsChan.fromHeader(ChannelText.text(
                        "NAXIS   = 2",
                        "NAXIS1  = 100",
                        "NAXIS2  = 100",
                        "CTYPE1  = 'RA---TAN'",
                        "CTYPE2  = 'DEC--TAN'",
                        "CRPIX1  = 50.0",
                        "CRPIX2  = 50.0",
                        "CRVAL1  = 10.0",
                        "CRVAL2  = 20.0",
                        "CDELT1  = -0.001",
                        "CDELT2  = 0.001",
                        "MJD-OBS = 58849.5"))
                .read();
    }

    /** What {@code task} gives in a thread of its own, which has ended when this returns. */
    private static <T> T inNewThread(Callable<T> task)
            throws InterruptedException, ExecutionException, TimeoutException {
        FutureTask<T> run = new FutureTask<>(task);
        Thread thread = new Thread(run);
        thread.setDaemon(true);
        thread.start();
        T result = run.get(LIMIT, TimeUnit.SECONDS);
        thread.join();
        return result;
    }

    // ------------------------------------------------------------------
    // Starting
    // ------------------------------------------------------------------

    /** What {@link ThreadsStartChild} prints in a new JVM. */
    private static String start(String mode, Path dir) throws IOException, InterruptedException {
        File out = dir.resolve(mode + ".out").toFile();
        Process p = new ProcessBuilder(
                        Paths.get(System.getProperty("java.home"), "bin", "java")
                                .toString(),
                        // On macOS a thread of AWT, which a Plot starts, can keep the program from ending.
                        "-Djava.awt.headless=true",
                        "-cp",
                        System.getProperty("java.class.path"),
                        ThreadsStartChild.class.getName(),
                        mode)
                .redirectErrorStream(true)
                .redirectOutput(out)
                .start();
        boolean ended = p.waitFor(LIMIT, TimeUnit.SECONDS);
        p.destroyForcibly();
        String text = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8);
        assertTrue(ended, mode + " did not end: " + text);
        assertEquals(0, p.exitValue(), text);
        return text;
    }

    /**
     * Threads that each make the first use of a different class at the same moment neither wait for
     * one another's class initialisers for ever nor see a half-made table.
     */
    @Test
    void manyThreadsCanStartTheLibraryTogether(@TempDir Path dir) throws IOException, InterruptedException {
        String want = start("one", dir);
        assertTrue(want.contains("End FrameSet"), want);
        for (int i = 0; i < 5; i++) {
            assertEquals(want, start("together", dir));
        }
    }

    // ------------------------------------------------------------------
    // Reading headers
    // ------------------------------------------------------------------

    @Test
    // ExecutorService is not AutoCloseable before Java 19; the pool is shut down in the finally block.
    @SuppressWarnings("PMD.CloseResource")
    void threadsReadingHeadersTogetherReadTheSameFrameSet() throws Exception {
        String want = ChannelText.dump(readHeader());
        // MODERN-JAVA(19): try-with-resources on the ExecutorService
        ExecutorService pool = Executors.newFixedThreadPool(NTHREAD);
        try {
            CountDownLatch ready = new CountDownLatch(NTHREAD);
            List<Future<List<String>>> futures = new ArrayList<>();
            for (int t = 0; t < NTHREAD; t++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    ready.await();
                    List<String> dumps = new ArrayList<>();
                    for (int r = 0; r < 5; r++) {
                        dumps.add(ChannelText.dump(readHeader()));
                    }
                    return dumps;
                }));
            }
            for (Future<List<String>> f : futures) {
                for (String got : f.get(LIMIT, TimeUnit.SECONDS)) {
                    assertEquals(want, got);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** A thread that has read a header, and is alive with its FrameSet, does not hold up another. */
    @Test
    void aThreadHoldingItsFrameSetDoesNotHoldUpAnother() throws Exception {
        CountDownLatch read = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        FutureTask<String> holder = new FutureTask<>(() -> {
            FrameSet held = readHeader();
            read.countDown();
            release.await();
            return ChannelText.dump(held);
        });
        Thread thread = new Thread(holder);
        thread.setDaemon(true);
        thread.start();
        assertTrue(read.await(LIMIT, TimeUnit.SECONDS), "the first thread reads");
        String other = inNewThread(() -> ChannelText.dump(readHeader()));
        assertTrue(thread.isAlive(), "the first thread still holds its FrameSet");
        release.countDown();
        assertEquals(other, holder.get(LIMIT, TimeUnit.SECONDS));
    }

    // ------------------------------------------------------------------
    // Objects that outlive their threads
    // ------------------------------------------------------------------

    private static SkyFrame galactic() {
        SkyFrame sky = new SkyFrame();
        sky.setSystem("Galactic");
        return sky;
    }

    /** Two positions converted from {@code sky} to ICRS. */
    private static double[][] toIcrs(SkyFrame sky) {
        SkyFrame icrs = new SkyFrame();
        icrs.setSystem("ICRS");
        return sky.convert(icrs, "").tran2(2, new double[] {0.1, 3.0}, new double[] {0.2, -1.0}, true);
    }

    private static void checkGalactic(SkyFrame sky) {
        assertEquals("GALACTIC", sky.getSystem());
        double[][] want = toIcrs(galactic());
        double[][] got = toIcrs(sky);
        assertArrayEquals(want[0], got[0]);
        assertArrayEquals(want[1], got[1]);
    }

    @Test
    void anObjectOutlivesTheThreadThatMadeIt() throws Exception {
        SkyFrame sky = inNewThread(ThreadsTest::galactic);
        checkGalactic(sky);
        SkyFrame another = inNewThread(ThreadsTest::galactic);
        inNewThread(() -> {
            checkGalactic(another);
            return null;
        });
    }

    @Test
    void aCopyOutlivesTheOriginalAndBothTheirThreads() throws Exception {
        SkyFrame copy = inNewThread(() -> {
            SkyFrame original = inNewThread(ThreadsTest::galactic);
            SkyFrame made = (SkyFrame) original.copy();
            original.setSystem("FK5");
            return made;
        });
        checkGalactic(copy);
    }

    /** Each of two threads transforms with a copy of its own, both at the same moment. */
    @Test
    void threadsUseCopiesOfOneMappingAtOnce() throws Exception {
        UnitMap original = new UnitMap(1);
        CyclicBarrier start = new CyclicBarrier(2);
        List<FutureTask<Double>> runs = new ArrayList<>();
        for (UnitMap map : new UnitMap[] {original, (UnitMap) original.copy()}) {
            FutureTask<Double> run = new FutureTask<>(() -> {
                start.await(LIMIT, TimeUnit.SECONDS);
                return map.tran1(1, new double[] {1.5}, true)[0];
            });
            runs.add(run);
            Thread thread = new Thread(run);
            thread.setDaemon(true);
            thread.start();
        }
        for (FutureTask<Double> run : runs) {
            assertEquals(1.5, run.get(LIMIT, TimeUnit.SECONDS));
        }
    }

    private static ChebyMap iterativeChebymap() {
        double[] coeffs = {1.0, 1.0, 1.0, 0.125, 1.0, 2.0};
        ChebyMap map = new ChebyMap(1, 1, 2, coeffs, 0, null, new double[] {0.0}, new double[] {10.0}, null, null);
        map.set("NiterInverse=20,TolInverse=1e-12");
        return map;
    }

    /**
     * What a ChebyMap keeps from its first inverse, found by iteration, goes with it to another thread,
     * which inverts the ChebyMap and gets the inverse a ChebyMap of its own gives.
     */
    @Test
    void aChebymapTakesItsInverseToAnotherThread() throws Exception {
        double[] target = {0.0};
        ChebyMap used = iterativeChebymap();
        double here = used.tran1(1, target, false)[0];
        used.invert();
        double there = inNewThread(() -> used.tran1(1, target, true)[0]);
        double own = inNewThread(() -> iterativeChebymap().tran1(1, target, false)[0]);
        // The value and the tolerance are the C test's.
        assertEquals(5.0 * (1.0 + 0.25 / (1.0 + Math.sqrt(1.125))), there, 1.0e-10);
        assertEquals(here, there);
        assertEquals(own, there);
    }

    /**
     * A thread can have a reference to an Object that another is using, wait until the other has done
     * with it, and take a copy, which is its own to use and change. In C it takes the reference with
     * {@code astClone} and waits in {@code astLock}.
     */
    @Test
    void aThreadCopiesAnObjectOnceAnotherHasDoneWithIt() throws Exception {
        ZoomMap map = new ZoomMap(1, 4.0);
        CountDownLatch hasReference = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        FutureTask<Double> waiter = new FutureTask<>(() -> {
            hasReference.countDown();
            assertTrue(done.await(LIMIT, TimeUnit.SECONDS), "the first thread has done with the ZoomMap");
            ZoomMap copy = (ZoomMap) map.copy();
            double result = copy.tran1(1, new double[] {1.0}, true)[0];
            copy.setZoom(5.0);
            return result;
        });
        Thread thread = new Thread(waiter);
        thread.setDaemon(true);
        thread.start();
        assertTrue(hasReference.await(LIMIT, TimeUnit.SECONDS), "the second thread starts");
        map.setZoom(2.0);
        done.countDown();
        assertEquals(2.0, waiter.get(LIMIT, TimeUnit.SECONDS));
        assertEquals(2.0, map.getZoom());
    }

    // ------------------------------------------------------------------
    // Errors in a thread that is used again
    // ------------------------------------------------------------------

    /** A ZoomMap whose merge with its neighbours fails while {@code failing} is true. */
    private static final class FailingZoom extends ZoomMap {
        private final AtomicBoolean failing;

        FailingZoom(AtomicBoolean failing) {
            super(1, 2.0);
            this.failing = failing;
        }

        @Override
        int mapMerge(MergeList list, int where, boolean series) {
            if (failing.get()) {
                throw new AstException("merge fails", AstException.AST__INTER);
            }
            return super.mapMerge(list, where, series);
        }
    }

    /** A Transformer that doubles, and fails for a value of zero. */
    private static final class Doubler extends Transformer {
        @Override
        public boolean canTransformCoords(int nin, int nout) {
            return nin == 1 && nout == 1;
        }

        @Override
        public double[][] tranP(int npoint, int ncoordIn, double[][] in, boolean forward, int ncoordOut)
                throws IOException {
            double[][] out = new double[1][npoint];
            for (int i = 0; i < npoint; i++) {
                if (in[0][i] == 0.0) {
                    throw new IOException("zero");
                }
                out[0][i] = 2.0 * in[0][i];
            }
            return out;
        }

        @Override
        public String getPurpose() {
            return "Double";
        }

        @Override
        public String getAuthor() {
            return "nobody";
        }

        @Override
        public String getContact() {
            return "nowhere";
        }
    }

    /**
     * Runs {@code fails}, which throws, and then {@code after} in one thread, and compares what
     * {@code after} gives with what it gives in a thread that has done nothing else.
     */
    private static void checkNothingIsLeft(Executable fails, Callable<String> after) throws Exception {
        String want = inNewThread(after);
        String got = inNewThread(() -> {
            assertThrows(AstException.class, fails);
            return after.call();
        });
        assertEquals(want, got);
    }

    @Test
    void anErrorInASimplificationLeavesNothingForTheNextUseOfItsThread() throws Exception {
        AtomicBoolean failing = new AtomicBoolean();
        CmpMap map = new CmpMap(new FailingZoom(failing), new ZoomMap(1, 3.0), true);
        checkNothingIsLeft(
                () -> {
                    failing.set(true);
                    try {
                        map.simplify();
                    } finally {
                        failing.set(false);
                    }
                },
                () -> ChannelText.dump(((CmpMap) map.copy()).simplify()));
    }

    /** The functions registered with a Channel whose read fails are not found in its thread afterwards. */
    @Test
    void anErrorInAReadLeavesNothingForTheNextUseOfItsThread() throws Exception {
        String bad = ChannelText.text(
                " Begin IntraMap", "    Nin = 3", " IsA Mapping", "    Fname = \"threadstest\"", " End IntraMap");
        Doubler doubler = new Doubler();
        checkNothingIsLeft(
                () -> {
                    Channel ch = ChannelText.reader(bad);
                    ch.registerIntra("threadstest", 1, 1, doubler);
                    ch.read();
                },
                () -> IntraRegistry.lookup("threadstest") == null ? "not found" : "found");
        checkNothingIsLeft(
                () -> FitsChan.fromHeader(ChannelText.text(
                                "CTYPE1  = 'FREQ'",
                                "CRPIX1  = 1.0",
                                "CDELT1  = 1.0E5",
                                "CRVAL1  = 1.4E9",
                                "SPECSYS = 'BOGUS'"))
                        .read(),
                () -> ChannelText.dump(readHeader()));
    }

    @Test
    void anErrorInATransformationLeavesNothingForTheNextUseOfItsThread() throws Exception {
        IntraMap map = new IntraMap(new Doubler(), 1, 1);
        checkNothingIsLeft(
                () -> map.tran1(1, new double[] {0.0}, true),
                () -> String.valueOf(map.tran1(1, new double[] {4.0}, true)[0]));
    }

    /** Drawing a grid keeps the escape sequences of the labels it reads; other reads remove them. */
    @Test
    void anErrorInAGridLeavesNothingForTheNextUseOfItsThread() throws Exception {
        checkNothingIsLeft(
                () -> {
                    Rectangle2D.Float box = new Rectangle2D.Float(0, 0, 1, 1);
                    Plot plot = new Plot(new Frame(2), box, new double[] {0.0, 0.0, 1.0, 1.0});
                    plot.setGrf(new PlotDrawTest.FailingGrf());
                    plot.grid();
                },
                () -> {
                    Frame frame = new Frame(1);
                    frame.setTitle("10%^50+2%+");
                    return frame.getTitle();
                });
    }

    // ------------------------------------------------------------------
    // YamlChans
    // ------------------------------------------------------------------

    /**
     * What writing each Object of {@code YamlNativeOracleTest} as YAML and reading it back gives: each
     * text, and what the read gave; what reading each tenth ASDF document of the corpus gives; and what
     * writing each tenth Object of {@code YamlWriteOracleTest} as ASDF gives.
     */
    private static List<String> yamlRoundTrips() {
        List<String> out = new ArrayList<>();
        for (YamlNativeOracleTest.Case c : YamlNativeOracleTest.writeCases()) {
            String yaml = YamlNativeOracleTest.writeNative(YamlNativeOracleTest.input(c.name), c.full);
            out.add(yaml);
            out.add(YamlNativeOracleTest.outcome(new MemoryYamlChan(yaml)));
        }
        List<YamlCorpusTest.Row> corpus = YamlCorpusTest.corpus();
        for (int i = 0; i < corpus.size(); i += 10) {
            out.add(YamlNativeOracleTest.outcome(corpus.get(i).chan()));
        }
        List<YamlWriteOracleTest.Case> writes = YamlWriteOracleTest.cases(null);
        for (int i = 0; i < writes.size(); i += 10) {
            YamlWriteOracleTest.Case c = writes.get(i);
            out.add(YamlWriteOracleTest.outcome(c.chan(), c.object()));
        }
        return out;
    }

    @Test
    // ExecutorService is not AutoCloseable before Java 19; the pool is shut down in the finally block.
    @SuppressWarnings("PMD.CloseResource")
    void yamlChansOnThreadsGiveWhatOneThreadGives() throws Exception {
        List<String> want = yamlRoundTrips();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(NTHREAD);
        try {
            List<Future<List<String>>> runs = new ArrayList<>();
            for (int i = 0; i < NTHREAD; i++) {
                runs.add(pool.submit(() -> {
                    go.await();
                    List<String> last = null;
                    for (int k = 0; k < 5; k++) {
                        last = yamlRoundTrips();
                        assertEquals(want, last);
                    }
                    return last;
                }));
            }
            go.countDown();
            for (Future<List<String>> run : runs) {
                assertEquals(want, run.get(LIMIT, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * A write changes nothing in an Object, so threads may write the same one at once. What one thread
     * writes is compared with C by {@code YamlWriteOracleTest}.
     */
    @Test
    // ExecutorService is not AutoCloseable before Java 19; the pool is shut down in the finally block.
    @SuppressWarnings("PMD.CloseResource")
    void oneObjectIsWrittenByManyThreads() throws Exception {
        List<String> names = Arrays.asList(
                "corpus-imaging_wcs",
                "corpus-divide",
                "tyc-lsst",
                // Mappings that hold others in the direction their Invert does not show.
                "fitswcs-imaging-inverted",
                "ident-affine-after-write",
                "repeated-matrixmap");
        List<YamlWriteOracleTest.Case> shared = new ArrayList<>();
        List<AstObject> objects = new ArrayList<>();
        List<String> want = new ArrayList<>();
        for (YamlWriteOracleTest.Case c : YamlWriteOracleTest.cases(null)) {
            if (names.contains(c.name)) {
                shared.add(c);
                objects.add(c.object());
                want.add(YamlWriteOracleTest.outcome(c.chan(), c.object()));
            }
        }
        assertEquals(names.size(), shared.size());
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(NTHREAD);
        try {
            List<Future<Integer>> runs = new ArrayList<>();
            for (int i = 0; i < NTHREAD; i++) {
                runs.add(pool.submit(() -> {
                    go.await();
                    int written = 0;
                    for (int k = 0; k < 20; k++) {
                        for (int j = 0; j < shared.size(); j++) {
                            assertEquals(
                                    want.get(j),
                                    YamlWriteOracleTest.outcome(shared.get(j).chan(), objects.get(j)));
                            written++;
                        }
                    }
                    return written;
                }));
            }
            go.countDown();
            for (Future<Integer> run : runs) {
                assertEquals(20 * names.size(), run.get(LIMIT, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** What a thread makes of a Plot3D of its own, built, changed and copied. */
    private static List<String> plot3DChanges() {
        Plot3D p = Plot3DCases.attrsStart("test1");
        Plot3D copy = (Plot3D) p.copy();
        copy.setRootCorner("ULU");
        copy.setCurrent(3);
        p.setTitle("changed");
        List<String> out = new ArrayList<>(Plot3DCases.dumps(p));
        out.addAll(Plot3DCases.dumps(copy));
        return out;
    }

    /** Threads that each build, change and copy a Plot3D of their own get what one thread gets. */
    @Test
    // ExecutorService is not AutoCloseable before Java 19; the pool is shut down in the finally block.
    @SuppressWarnings("PMD.CloseResource")
    void plot3DsOnThreadsGiveWhatOneThreadGives() throws Exception {
        List<String> want = plot3DChanges();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<List<String>>> runs = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                runs.add(pool.submit(() -> {
                    go.await();
                    for (int k = 0; k < 4; k++) {
                        assertEquals(want, plot3DChanges());
                    }
                    return plot3DChanges();
                }));
            }
            go.countDown();
            for (Future<List<String>> run : runs) {
                assertEquals(want, run.get(LIMIT, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
