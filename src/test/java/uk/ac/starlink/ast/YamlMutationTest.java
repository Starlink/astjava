package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * No YAML document, however damaged, makes a YamlChan's read throw anything but an {@link
 * AstException}, overflow its stack or run without end: after Rust's {@code
 * test_yamlchan_mutation.rs}.
 *
 * <p>Each document is damaged in ways drawn from a generator seeded with its name and the mutation's
 * index: a byte deleted, duplicated or replaced, two lines swapped, a line duplicated, or the document
 * cut short. The documents are the NATIVE ones of {@code yamlchan_native_oracle}, and the ASDF ones of
 * the C library's corpus and of {@code yamlchan_read_oracle}.
 */
class YamlMutationTest {

    private static final long SEED = 0x5eed_a5df_0000_0008L;

    private static final int MUTATIONS_PER_DOCUMENT = 200;

    /** The stack of the thread that reads, in bytes. */
    private static final long READ_STACK = 1 << 20;

    /** The longest one read may take, in milliseconds. */
    private static final long READ_LIMIT = 10_000;

    /** Bytes that mean something to a YAML parser, from which half of the replacements are drawn. */
    private static final byte[] SPECIAL =
            ":-[]{},&*!#|>'\"%@` \t\n\r.0123456789eE+\\".getBytes(StandardCharsets.US_ASCII);

    /**
     * The starts of the internal errors a document can cause, as it can in C: those of a key repeated
     * with a sequence, and of a step of a wcs that is of another class.
     */
    private static final String[] INTERNAL_ERRORS = {
        "astRead(YamlChan): The container for the nested YAML sequence",
        "astRead(StcChan): Expected KeyMap to hold an ASDF step but got a "
    };

    /** The offsets at which the lines of {@code doc} start, and its length. */
    private static List<Integer> lineStarts(byte[] doc) {
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        for (int i = 0; i + 1 < doc.length; i++) {
            if (doc[i] == '\n') {
                starts.add(i + 1);
            }
        }
        starts.add(doc.length);
        return starts;
    }

    private static byte[] join(byte[] doc, int... spans) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < spans.length; i += 2) {
            out.write(doc, spans[i], spans[i + 1] - spans[i]);
        }
        return out.toByteArray();
    }

    /** Mutation {@code index} of the document {@code doc} called {@code name}. */
    private static byte[] mutate(String name, int index, byte[] doc) {
        FuzzMutator.Rng rng = new FuzzMutator.Rng(SEED ^ ((long) name.hashCode() << 20) ^ index * 0x9e37L);
        int n = doc.length;
        if (n == 0) {
            return new byte[] {SPECIAL[rng.below(SPECIAL.length)]};
        }
        int at = rng.below(n);
        List<Integer> starts = lineStarts(doc);
        int nline = starts.size() - 1;
        switch (rng.below(6)) {
            case 0:
                return join(doc, 0, at, at + 1, n);
            case 1:
                return join(doc, 0, at + 1, at, n);
            case 2:
                byte[] replaced = doc.clone();
                replaced[at] = rng.below(2) == 0 ? SPECIAL[rng.below(SPECIAL.length)] : (byte) rng.below(256);
                return replaced;
            case 3:
                int i = rng.below(nline);
                int j = rng.below(nline);
                int a = Math.min(i, j);
                int b = Math.max(i, j);
                if (a == b) {
                    return doc;
                }
                return join(
                        doc,
                        0,
                        starts.get(a),
                        starts.get(b),
                        starts.get(b + 1),
                        starts.get(a + 1),
                        starts.get(b),
                        starts.get(a),
                        starts.get(a + 1),
                        starts.get(b + 1),
                        n);
            case 4:
                int line = rng.below(nline);
                return join(doc, 0, starts.get(line + 1), starts.get(line), n);
            default:
                return join(doc, 0, at);
        }
    }

    private static List<Path> files(Path dir, String ext) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(f -> f.toString().endsWith(ext)).sorted().collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The reads of one document's mutations, in a thread of their own. */
    private static final class Reads {
        final Path file;

        /** The mutation being read, and when its read started, in nanoseconds. */
        final AtomicInteger index = new AtomicInteger();

        final AtomicLong started = new AtomicLong(System.nanoTime());

        /** The number of reads that gave an Object. */
        final AtomicInteger objects = new AtomicInteger();

        /** What a read threw that it may not, which ends the thread, or null. */
        final AtomicReference<Throwable> thrown = new AtomicReference<>();

        Reads(Path file) {
            this.file = file;
        }

        void run() {
            byte[] doc = FuzzEntry.bytes(file);
            String name = file.getFileName().toString();
            for (int i = 0; i < MUTATIONS_PER_DOCUMENT; i++) {
                byte[] mutated = mutate(name, i, doc);
                index.set(i);
                started.set(System.nanoTime());
                try {
                    AstObject obj = new YamlChan(new ByteArrayInputStream(mutated), new ByteArrayOutputStream()).read();
                    if (obj != null) {
                        // What is read can be written, so its Mappings do not nest too deep.
                        new Channel(null, new ByteArrayOutputStream()).write(obj);
                        objects.incrementAndGet();
                    }
                } catch (AstException e) {
                    if (e.getStatus() == AstException.AST__INTER
                            && Arrays.stream(INTERNAL_ERRORS).noneMatch(e.getMsgText()::startsWith)) {
                        throw e;
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }

        /** Reads every mutation, and gives what went wrong, or null. */
        String problem() throws InterruptedException {
            Thread t = new Thread(null, this::run, "mutate " + file, READ_STACK);
            t.setDaemon(true);
            t.setUncaughtExceptionHandler((th, e) -> thrown.set(e));
            t.start();
            while (t.isAlive()) {
                t.join(READ_LIMIT / 10);
                if (t.isAlive() && System.nanoTime() - started.get() > READ_LIMIT * 1_000_000L) {
                    return file + " case " + index + " is still being read";
                }
            }
            return thrown.get() == null ? null : file + " case " + index + ": " + thrown.get();
        }
    }

    /** Reads the mutations of each of {@code files}, and gives the number that gave an Object. */
    private static int readAll(List<Path> files) throws InterruptedException {
        List<String> problems = new ArrayList<>();
        int objects = 0;
        for (Path file : files) {
            Reads reads = new Reads(file);
            String problem = reads.problem();
            if (problem != null) {
                problems.add(problem);
            }
            objects += reads.objects.get();
        }
        assertEquals(Collections.emptyList(), problems);
        return objects;
    }

    @Test
    void damagedNativeDocumentsAreReadOrRefused() throws InterruptedException {
        List<Path> files = new ArrayList<>(files(YamlNativeOracleTest.dir(), ".yaml"));
        files.addAll(files(YamlNativeOracleTest.dir().resolve("docs"), ".yaml"));
        assertEquals(75, files.size());
        // Some damage changes a value alone, so the reads do not all stop at the parser.
        assertTrue(readAll(files) > 1000);
    }

    @Test
    void damagedAsdfDocumentsAreReadOrRefused() throws InterruptedException {
        List<Path> files = new ArrayList<>(files(Fixtures.root().resolve("yaml"), ".asdf"));
        files.addAll(files(Fixtures.root().resolve("yaml/rejected"), ".asdf"));
        for (String dir : new String[] {"step_shape", "reader_branches", "c_written"}) {
            files.addAll(files(YamlNativeOracleTest.dir().resolveSibling("yamlchan_read_oracle/" + dir), ".asdf"));
        }
        assertEquals(339, files.size());
        assertTrue(readAll(files) > 10_000);
    }
}
