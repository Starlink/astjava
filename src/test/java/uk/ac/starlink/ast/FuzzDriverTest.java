package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Fuzzes the readers: each target reads inputs made by mutating the C library's test fixtures and
 * the inputs of {@code fuzz/regressions/} ({@link FuzzMutator}), and each input must finish
 * within {@link FuzzEntry#LIMIT_MILLIS} and throw nothing but {@link AstException}.
 *
 * <p>Input {@code i} of a run with seed {@code s} is made from the seed {@code s + i * }{@link
 * FuzzMutator.Rng#GAMMA} alone, so a run is repeatable and any one input can be made again: a
 * finding is reported with its own seed, which, given as {@code -Dast.fuzz.seed=<seed>} with
 * {@code -Dast.fuzz.iterations=1}, makes that input alone. A finding is also written to {@code
 * target/fuzz-findings/<target>/<seed>}.
 *
 * <p>The suite makes {@value #DEFAULT_ITERATIONS} inputs for each target from a fixed seed; {@code
 * -Dast.fuzz.iterations=<n>} makes {@code n}, and {@code -Dast.fuzz.seed=<seed>} (decimal, or
 * hexadecimal after {@code 0x}) starts from another seed. An input still running at the limit
 * cannot be stopped, so a run stops early once {@value #MAX_RUNNING} are, and its summary gives the
 * seed of the next input, from which another run goes on. An input that is one of the open
 * findings of {@code fuzz/open/<target>/} ({@link OpenFindingsTest}) is made but not run, and the
 * suite's run must make all its inputs.
 */
class FuzzDriverTest {

    /** The system property giving the number of inputs made for each target. */
    static final String ITERATIONS_PROPERTY = "ast.fuzz.iterations";

    /** The system property giving the seed of the first input. */
    static final String SEED_PROPERTY = "ast.fuzz.seed";

    /** The number of inputs the suite makes for each target. */
    static final int DEFAULT_ITERATIONS = 2000;

    /** The seed of the first input the suite makes. */
    static final long DEFAULT_SEED = 0x41535446555a5aL;

    /**
     * The most inputs left running past the limit before a run stops: Java cannot stop a thread,
     * so each takes a processor until it finishes, and would slow the inputs after it.
     */
    private static final int MAX_RUNNING = 4;

    /** The most findings a run lists in its failure message; all are written to files. */
    private static final int MAX_LISTED = 20;

    /**
     * The inputs of {@code fuzz/open/<target>/}, which take longer than the limit as they do in C:
     * a run skips an input it makes that is one of them, rather than leave it running.
     */
    static Set<ByteBuffer> openInputs(FuzzEntry.Target target) {
        Set<ByteBuffer> open = new HashSet<>();
        for (Path f : FuzzEntry.inputs("open", target)) {
            open.add(ByteBuffer.wrap(FuzzEntry.bytes(f)));
        }
        return open;
    }

    /**
     * The test fixtures a target starts from, as the Rust port's {@code fuzz/seed.sh} chooses them:
     * for {@code native_read}, every {@code *.ast} or {@code *.native} file holding a line that is
     * {@code Begin} after any spaces; for {@code fitschan_read_write}, every {@code *.head} or
     * {@code *.fits-*} file.
     */
    static List<Path> fixtures(FuzzEntry.Target target) {
        try (Stream<Path> files = Files.walk(Fixtures.root())) {
            List<Path> out = files.filter(Files::isRegularFile)
                    .filter(f -> isFixtureOf(target, f))
                    .sorted()
                    .collect(Collectors.toList());
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isFixtureOf(FuzzEntry.Target target, Path f) {
        String name = f.getFileName().toString();
        switch (target) {
            case NATIVE_READ:
                if (!name.endsWith(".ast") && !name.endsWith(".native")) {
                    return false;
                }
                for (String line : new String(FuzzEntry.bytes(f), StandardCharsets.ISO_8859_1).split("\n", -1)) {
                    int i = 0;
                    while (i < line.length() && line.charAt(i) == ' ') {
                        i++;
                    }
                    if (line.startsWith("Begin ", i)) {
                        return true;
                    }
                }
                return false;
            case FITSCHAN_READ_WRITE:
                return name.endsWith(".head") || name.contains(".fits-");
            default:
                throw new AstException("unexpected fuzz target " + target, AstException.AST__INTER);
        }
    }

    /** The inputs mutations start from: the fixtures of {@link #fixtures}, then the regression inputs. */
    static List<byte[]> corpus(FuzzEntry.Target target) {
        List<byte[]> corpus = new ArrayList<>();
        for (Path f : fixtures(target)) {
            corpus.add(FuzzEntry.bytes(f));
        }
        for (Path f : FuzzEntry.inputs("regressions", target)) {
            corpus.add(FuzzEntry.bytes(f));
        }
        return corpus;
    }

    /** The mutator of {@code target}, with its dictionary from {@code fuzz/dict/}. */
    static FuzzMutator mutator(FuzzEntry.Target target) {
        String base = System.getProperty("basedir", System.getProperty("user.dir"));
        Path dict = Paths.get(base, "src", "test", "resources", "fuzz", "dict");
        switch (target) {
            case NATIVE_READ:
                return new FuzzMutator(
                        FuzzMutator.Kind.NATIVE, FuzzMutator.readDict(dict.resolve("native.dict")), corpus(target));
            case FITSCHAN_READ_WRITE:
                return new FuzzMutator(
                        FuzzMutator.Kind.FITS, FuzzMutator.readDict(dict.resolve("fits.dict")), corpus(target));
            default:
                throw new AstException("unexpected fuzz target " + target, AstException.AST__INTER);
        }
    }

    /** The seed given by {@value #SEED_PROPERTY}, or {@link #DEFAULT_SEED}. */
    static long seed() {
        String s = System.getProperty(SEED_PROPERTY);
        if (s == null || s.isEmpty()) {
            return DEFAULT_SEED;
        }
        String t = s.trim().toLowerCase(Locale.ROOT);
        return t.startsWith("0x") ? Long.parseUnsignedLong(t.substring(2), 16) : Long.parseLong(t);
    }

    /** The seed of input {@code i} of a run whose first seed is {@code seed}. */
    static long inputSeed(long seed, long i) {
        return seed + i * FuzzMutator.Rng.GAMMA;
    }

    private static String hex(long seed) {
        return "0x" + Long.toHexString(seed);
    }

    /** Writes a finding to {@code target/fuzz-findings/<target>/<seed>}, returning its path. */
    private static Path save(FuzzEntry.Target target, long seed, byte[] data) {
        String base = System.getProperty("basedir", System.getProperty("user.dir"));
        Path dir = Paths.get(base, "target", "fuzz-findings", target.dir);
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(hex(seed));
            Files.write(file, data);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Runs {@code target} on the inputs of a run, prints a summary (the inputs, the time, the
     * slowest input and the number of findings), and fails listing any that break the goal.
     */
    // The summary is printed for the long run made by hand, which reads it from the test output.
    @SuppressWarnings("PMD.SystemPrintln")
    private static void fuzz(FuzzEntry.Target target) throws InterruptedException {
        long seed = seed();
        long iterations = Long.getLong(ITERATIONS_PROPERTY, DEFAULT_ITERATIONS);
        FuzzMutator mutator = mutator(target);
        Set<ByteBuffer> open = openInputs(target);
        List<String> findings = new ArrayList<>();
        long skipped = 0;
        List<Thread> running = new ArrayList<>();
        long slowest = 0;
        long slowestSeed = seed;
        long made = 0;
        long start = System.nanoTime();
        while (made < iterations && running.size() < MAX_RUNNING) {
            long s = inputSeed(seed, made);
            byte[] data = mutator.input(s);
            if (open.contains(ByteBuffer.wrap(data))) {
                made++;
                skipped++;
                continue;
            }
            FuzzEntry.Outcome o = FuzzEntry.run(target, data, FuzzEntry.LIMIT_MILLIS);
            made++;
            if (o.millis > slowest) {
                slowest = o.millis;
                slowestSeed = s;
            }
            if (!o.passed()) {
                Path file = save(target, s, data);
                findings.add(target.dir + " seed " + hex(s) + " (" + file + "): " + o.describe());
            }
            if (o.thread != null) {
                running.add(o.thread);
            }
            running.removeIf(t -> !t.isAlive());
        }
        long seconds = (System.nanoTime() - start) / 1_000_000_000L;
        String summary = String.format(
                Locale.ROOT,
                "%s: %d inputs from seed %s (%d skipped as open findings) in %d s; slowest %d ms (seed %s);"
                        + " %d findings",
                target.dir,
                made,
                hex(seed),
                skipped,
                seconds,
                slowest,
                hex(slowestSeed),
                findings.size());
        if (made < iterations) {
            summary += String.format(
                    Locale.ROOT,
                    "; stopped with %d inputs still running, to go on from seed %s",
                    running.size(),
                    hex(inputSeed(seed, made)));
        }
        System.out.println(summary);
        List<String> listed = findings.subList(0, Math.min(findings.size(), MAX_LISTED));
        assertEquals(Collections.emptyList(), listed, summary);
        if (seed == DEFAULT_SEED && iterations == DEFAULT_ITERATIONS) {
            assertEquals(iterations, made, "the suite's run stopped early: " + summary);
        }
    }

    @Test
    @SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // fuzz asserts.
    void nativeRead() throws InterruptedException {
        fuzz(FuzzEntry.Target.NATIVE_READ);
    }

    @Test
    @SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // fuzz asserts.
    void fitschanReadWrite() throws InterruptedException {
        fuzz(FuzzEntry.Target.FITSCHAN_READ_WRITE);
    }

    /**
     * The corpus holds the fixtures the Rust port's {@code fuzz/seed.sh} chooses from the same
     * fixture directory, and the regression inputs.
     */
    @Test
    void corpusHoldsTheFixturesAndRegressionInputs() {
        assertEquals(419, fixtures(FuzzEntry.Target.NATIVE_READ).size());
        assertEquals(345, fixtures(FuzzEntry.Target.FITSCHAN_READ_WRITE).size());
        assertEquals(419 + 10, corpus(FuzzEntry.Target.NATIVE_READ).size());
        assertEquals(345 + 24, corpus(FuzzEntry.Target.FITSCHAN_READ_WRITE).size());
    }

    /** An input is made again from its seed alone, whatever run it is part of. */
    @Test
    void anInputIsMadeAgainFromItsSeed() {
        for (FuzzEntry.Target target : FuzzEntry.Target.values()) {
            FuzzMutator a = mutator(target);
            FuzzMutator b = mutator(target);
            for (long i = 0; i < 50; i++) {
                long s = inputSeed(DEFAULT_SEED, i);
                assertArrayEquals(a.input(s), b.input(s), target.dir + " seed " + hex(s));
            }
            assertEquals(inputSeed(DEFAULT_SEED, 7), inputSeed(inputSeed(DEFAULT_SEED, 3), 4));
        }
    }
}
