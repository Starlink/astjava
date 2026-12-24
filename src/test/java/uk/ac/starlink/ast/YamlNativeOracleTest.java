package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;

/**
 * What a YamlChan writes and reads in the NATIVE encoding against what the C library does: the
 * captures of {@code yamlchan_native_oracle}, whose README describes them. Translated from Rust's
 * {@code test_yamlchan_native.rs}.
 */
class YamlNativeOracleTest {

    /** The number of {@code write} and {@code write-read-error} rows of {@code cases.txt}. */
    private static final int WRITE_CASES = 36;

    /** A row of {@code cases.txt}. */
    static final class Case {
        final String name;
        final String kind;
        final int full;

        Case(String line) {
            String[] fields = line.split(" ", 4);
            name = fields[0];
            kind = fields[1];
            full = Integer.parseInt(fields[2]);
        }

        boolean writes() {
            return kind.startsWith("write");
        }
    }

    static Path dir() {
        try {
            return Paths.get(YamlNativeOracleTest.class
                    .getResource("/yamlchan_native_oracle")
                    .toURI());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static String text(String name) {
        try {
            return new String(Files.readAllBytes(dir().resolve(name)), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Case> cases() {
        return CValues.lines(text("cases.txt")).stream()
                .filter(l -> !l.isEmpty() && !l.startsWith("#"))
                .map(Case::new)
                .collect(Collectors.toList());
    }

    static List<Case> writeCases() {
        List<Case> cases = cases().stream().filter(Case::writes).collect(Collectors.toList());
        assertEquals(WRITE_CASES, cases.size());
        return cases;
    }

    /** The Object of a write case. */
    static AstObject input(String name) {
        String dump = text("inputs/" + name + ".native");
        if ("double-infinite".equals(name)) {
            // A Channel refuses the text of an infinity, so the probe's ShiftMap is built here.
            AstObject obj = new ShiftMap(new double[] {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY});
            assertEquals(dump, ChannelText.dump(obj));
            return obj;
        }
        return ChannelText.read(dump);
    }

    /** What a YamlChan in the NATIVE encoding writes for {@code obj}. */
    static String writeNative(AstObject obj, int full) {
        MemoryYamlChan chan = new MemoryYamlChan();
        chan.setYamlEncoding("NATIVE");
        chan.setFull(full);
        try {
            assertEquals(1, chan.write(obj));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return chan.text();
    }

    @Test
    void everyObjectWritesAsCWrites() {
        List<String> failures = new ArrayList<>();
        for (Case c : writeCases()) {
            String got = writeNative(input(c.name), c.full);
            String want = text(c.name + ".yaml");
            if (!got.equals(want)) {
                failures.add(c.name + ":\n--- C\n" + want + "--- port\n" + got);
            }
        }
        assertEquals(Collections.emptyList(), failures);
    }

    @Test
    void writtenObjectsAreUnchanged() {
        for (Case c : writeCases()) {
            AstObject obj = input(c.name);
            String before = ChannelText.dump(obj);
            String first = writeNative(obj, c.full);
            assertEquals(before, ChannelText.dump(obj), c.name);
            assertEquals(first, writeNative(obj, c.full), c.name);
        }
    }
}
