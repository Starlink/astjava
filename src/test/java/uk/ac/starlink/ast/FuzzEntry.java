package uk.ac.starlink.ast;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * What the fuzz targets do with an input, shared by {@link FuzzRegressionTest}, {@link
 * FuzzDriverTest} and {@link OpenFindingsTest}: a translation of the Rust port's {@code
 * tests/fuzz_entry/mod.rs}.
 *
 * <p>Each target reads every Object it can from the input and uses each one: a Mapping transforms
 * a few points each way and is simplified, and every Object is written back as native text, as
 * C's {@code astToString} writes it, and copied. An {@link AstException} is a correct result and
 * is ignored; any other exception or error, a run longer than the time limit, or running out of
 * memory is a finding.
 *
 * <p>Two differences from the Rust: the {@code native_read} target hands the input's bytes to a
 * Channel as they are, since a Channel reads an {@code InputStream} (the Rust reads text decoded
 * from the bytes, replacing what is not UTF-8); and the {@code fitschan_read_write} target clears
 * the Card attribute with {@code clear("Card")}, which is how the Java API clears it.
 */
final class FuzzEntry {

    /**
     * The most Objects read from one input, so that a reader that returns Objects without consuming
     * its input cannot loop for ever.
     */
    static final int MAX_OBJECTS = 16;

    /** The coordinate values of the points each Mapping transforms. */
    private static final double[] VALUES = {0.0, 1.0, -1.0, 0.5, 100.0, -1.0e10};

    /** The time an input may take, in milliseconds, as in the Rust port's fuzzing and replay. */
    static final long LIMIT_MILLIS = 10_000L;

    private FuzzEntry() {}

    /** The readers fuzzed, each named as the Rust fuzz target that reads the same input. */
    enum Target {
        /** A Channel reading a Native dump. */
        NATIVE_READ("native_read"),
        /** A FitsChan reading a FITS header, one card per line, and writing back what it read. */
        FITSCHAN_READ_WRITE("fitschan_read_write");

        /** The name of the target, and of its directories of inputs. */
        final String dir;

        Target(String dir) {
            this.dir = dir;
        }

        /** Runs the target on {@code data} on the calling thread. */
        void run(byte[] data) {
            switch (this) {
                case NATIVE_READ:
                    nativeRead(data);
                    break;
                case FITSCHAN_READ_WRITE:
                    fitschanReadWrite(data);
                    break;
                default:
                    throw new AstException("unexpected fuzz target " + this, AstException.AST__INTER);
            }
        }
    }

    /** What running a target on one input came to. */
    static final class Outcome {
        /** The time taken, in milliseconds, or the limit if the input was still running then. */
        final long millis;

        /** Whether the input was still running when the limit was reached. */
        final boolean timedOut;

        /** What the target threw other than an AstException, or null. */
        final Throwable failure;

        /** The thread still running the input at the limit, or null. */
        final Thread thread;

        Outcome(long millis, boolean timedOut, Throwable failure, Thread thread) {
            this.millis = millis;
            this.timedOut = timedOut;
            this.failure = failure;
            this.thread = thread;
        }

        /** Whether the input met the goal: finished in time, throwing nothing but AstException. */
        boolean passed() {
            return !timedOut && failure == null;
        }

        /** A description of a failure to meet the goal. */
        String describe() {
            if (timedOut) {
                return "still running after " + millis + " ms";
            }
            if (failure != null) {
                return failure.getClass().getName() + ": " + failure.getMessage();
            }
            return "passed in " + millis + " ms";
        }
    }

    /**
     * The stack size of a fuzz thread: 1 MiB, the default of the JVM on the x86-64 Linux CI, so that
     * a run here, where the default is 2 MiB, looks for inputs that overflow the stack with the
     * stack CI has.
     */
    static final long STACK_SIZE = 1L << 20;

    /** How many times the limit on its processor time a thread is waited for. */
    private static final int MAX_WAIT = 6;

    /**
     * Runs {@code target} on {@code data} on a new daemon thread with a stack of {@link
     * #STACK_SIZE}, and waits until it has used {@code limitMillis} of processor time, which does not
     * depend on what else the computer is doing, or for {@link #MAX_WAIT} times as long, in case it
     * is waiting and not working. A thread still running then is interrupted and left to finish on
     * its own, as Java has no way to stop it.
     *
     * @throws InterruptedException if the wait is interrupted
     */
    static Outcome run(Target target, byte[] data, long limitMillis) throws InterruptedException {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread t = new Thread(null, () -> target.run(data), "fuzz " + target.dir, STACK_SIZE);
        t.setDaemon(true);
        t.setUncaughtExceptionHandler((th, e) -> failure.set(e));
        long start = System.nanoTime();
        t.start();
        long millis = 0;
        long used = 0;
        while (used < limitMillis && millis < MAX_WAIT * limitMillis && t.isAlive()) {
            t.join(Math.max(limitMillis - used, 1));
            millis = (System.nanoTime() - start) / 1_000_000L;
            // -1 for a thread that has ended.
            used = ManagementFactory.getThreadMXBean().getThreadCpuTime(t.getId()) / 1_000_000L;
        }
        if (t.isAlive()) {
            t.interrupt();
            return new Outcome(Math.max(millis, limitMillis), true, null, t);
        }
        return new Outcome(millis, false, failure.get(), null);
    }

    /** Runs {@code body}, ignoring an AstException, as the Rust ignores each {@code Err}. */
    @SuppressWarnings("PMD.EmptyCatchBlock")
    private static void ignoringAstErrors(Runnable body) {
        try {
            body.run();
        } catch (AstException e) {
            // An error is a correct result for hostile input.
        }
    }

    /** Uses {@code obj} as the C fuzz harness did: transform, simplify, write and copy. */
    static void exercise(AstObject obj) {
        if (obj instanceof Mapping) {
            Mapping map = (Mapping) obj;
            ignoringAstErrors(() -> {
                if (map.getTranForward()) {
                    transform(map, true, map.getNin(), map.getNout());
                }
            });
            ignoringAstErrors(() -> {
                if (map.getTranInverse()) {
                    transform(map, false, map.getNout(), map.getNin());
                }
            });
            ignoringAstErrors(map::simplify);
        }
        ignoringAstErrors(() -> ChannelText.toCString(obj));
        ignoringAstErrors(obj::copy);
    }

    /** Transforms the points of {@link #VALUES}, each with every coordinate the same. */
    private static void transform(Mapping map, boolean forward, int nin, int nout) {
        if (nin <= 0) {
            return;
        }
        int npoint = VALUES.length;
        double[] in = new double[nin * npoint];
        for (int c = 0; c < nin; c++) {
            System.arraycopy(VALUES, 0, in, c * npoint, npoint);
        }
        map.tranN(npoint, nin, in, forward, nout);
    }

    /** Reads every Object from {@code data} as a Native dump. */
    static void nativeRead(byte[] data) {
        Channel ch = new Channel(new ByteArrayInputStream(data), null);
        for (int i = 0; i < MAX_OBJECTS; i++) {
            AstObject obj;
            try {
                obj = ch.read();
            } catch (AstException e) {
                break;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (obj == null) {
                break;
            }
            exercise(obj);
        }
    }

    /**
     * {@code data} as FITS header cards: the bytes decoded as UTF-8, with anything that is not
     * replaced by U+FFFD, then each line, cut into cards of 80 characters (Unicode code points, as
     * the Rust counts {@code char}s). A line ends at a line feed, and a carriage return before it
     * is dropped, as Rust's {@code str::lines} does; an empty line gives no card.
     */
    static List<String> cards(byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8);
        List<String> cards = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int nl = text.indexOf('\n', start);
            int end = nl < 0 ? text.length() : nl;
            int lineEnd = end > start && text.charAt(end - 1) == '\r' ? end - 1 : end;
            String line = text.substring(start, lineEnd);
            int pos = 0;
            while (pos < line.length()) {
                int next = line.offsetByCodePoints(pos, Math.min(80, line.codePointCount(pos, line.length())));
                cards.add(line.substring(pos, next));
                pos = next;
            }
            start = end + 1;
        }
        return cards;
    }

    /**
     * Reads every Object from {@code data} as a FITS header with the default Encoding, and writes
     * each back through a FitsChan of the Encoding that read it.
     */
    static void fitschanReadWrite(byte[] data) {
        FitsChan fc = new FitsChan();
        for (String card : cards(data)) {
            ignoringAstErrors(() -> fc.putFits(card, false));
        }
        try {
            fc.clear("Card");
        } catch (AstException e) {
            return;
        }
        String encoding;
        try {
            encoding = fc.getEncoding();
        } catch (AstException e) {
            encoding = "NATIVE";
        }
        for (int i = 0; i < MAX_OBJECTS; i++) {
            AstObject obj;
            try {
                obj = fc.read();
            } catch (AstException e) {
                break;
            }
            if (obj == null) {
                break;
            }
            exercise(obj);
            String enc = encoding;
            ignoringAstErrors(() -> {
                FitsChan out = new FitsChan();
                out.setEncoding(enc);
                out.write(obj);
            });
        }
    }

    /**
     * The inputs under {@code src/test/resources/fuzz/<kind>/<target>/} of the project root, in
     * order of name, without the hidden files that keep an empty directory in git.
     *
     * @param kind {@code regressions} or {@code open}
     */
    static List<Path> inputs(String kind, Target target) {
        String base = System.getProperty("basedir", System.getProperty("user.dir"));
        Path dir = Paths.get(base, "src", "test", "resources", "fuzz", kind, target.dir);
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path f : files) {
                if (Files.isRegularFile(f) && !f.getFileName().toString().startsWith(".")) {
                    out.add(f);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Collections.sort(out);
        return out;
    }

    /** The bytes of {@code file}. */
    static byte[] bytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
