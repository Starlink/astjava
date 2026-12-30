package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Reads of ASDF documents compared with C's: the YAML corpus of the C library ({@code
 * ast_tester/fixtures/yaml}) and the documents of {@code yamlchan_read_oracle}. What C read from each is
 * beside it, as a default Channel writes it, or the error C gave.
 */
class YamlCorpusTest {

    /**
     * Words in a document of the classes whose reader takes a sine, a cosine or an arc tangent, whose
     * last bit differs from one runtime to another, or simplifies Mappings that hold one.
     */
    private static final String[] RUNTIME_MATH = {"rotate", "fitswcs_imaging", "earthlocation"};

    /** A document, what C gives for it, and whether PreserveName is set. */
    static final class Row {
        final String name;
        final Path document;
        final Path expected;
        final boolean preserveName;

        Row(Path document, Path expected, boolean preserveName) {
            String file = String.valueOf(document.getFileName());
            this.name = file.substring(0, file.lastIndexOf('.'));
            this.document = document;
            this.expected = expected;
            this.preserveName = preserveName;
        }

        boolean isError() {
            return expected.toString().endsWith(".error");
        }

        YamlChan chan() {
            YamlChan chan = new MemoryYamlChan(text(document));
            if (preserveName) {
                chan.setPreserveName(true);
            }
            return chan;
        }
    }

    static String text(Path path) {
        try {
            // A document may be followed by bytes that are not text.
            return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The rows of the corpus. */
    static List<Row> corpus() {
        Path dir = Fixtures.root().resolve("yaml");
        List<Row> rows = new ArrayList<>();
        for (String line : text(dir.resolve("corpus.txt")).split("\n", -1)) {
            String row = line.replaceAll("#.*", "").trim();
            if (row.isEmpty()) {
                continue;
            }
            String[] fields = row.split(" +", 0);
            boolean object = "kind=object".equals(fields[1]);
            Path in = object ? dir : dir.resolve("rejected");
            rows.add(new Row(
                    in.resolve(fields[0] + ".asdf"),
                    in.resolve(fields[0] + (object ? ".native" : ".error")),
                    row.contains("preservename=1")));
        }
        return rows;
    }

    /** The documents of the directory {@code dir} of {@code yamlchan_read_oracle}. */
    static List<Row> captures(String dir) {
        Path root = YamlNativeOracleTest.dir()
                .resolveSibling("yamlchan_read_oracle")
                .resolve(dir);
        try (Stream<Path> files = Files.list(root)) {
            return files.filter(f -> f.toString().endsWith(".asdf"))
                    .sorted()
                    .map(f -> {
                        String stem = f.toString().replaceAll("\\.asdf$", "");
                        Path object = root.resolve(stem + ".native");
                        return new Row(f, Files.exists(object) ? object : root.resolve(stem + ".error"), false);
                    })
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Whether {@code got} is what C gives for {@code row}. */
    private static boolean matches(Row row, String got, String want) {
        if (want.startsWith("AST__LYAML\n")) {
            // The text is the parser's own.
            return got.startsWith("AST__LYAML\n");
        }
        if (row.isError() && row.document.startsWith(Fixtures.root())) {
            // The corpus has the first message alone, without the context that follows it.
            return got.startsWith(want);
        }
        return got.equals(want)
                || (!row.isError()
                        && takesRuntimeMath(text(row.document))
                        && CValues.nativeStringsWithinLibmRounding(got, want));
    }

    /** Whether reading {@code document} may take an elementary function of the runtime. */
    static boolean takesRuntimeMath(String document) {
        return Arrays.stream(RUNTIME_MATH).anyMatch(document::contains);
    }

    private static void assertReadAsCReads(List<Row> rows) {
        List<String> failures = new ArrayList<>();
        for (Row row : rows) {
            YamlChan chan = row.chan();
            String got = YamlNativeOracleTest.outcome(chan);
            String want = text(row.expected);
            if (!matches(row, got, want)) {
                failures.add(row.name + ":\n--- C\n" + want + "--- port\n" + got);
            }
            if (!row.isError() && !(chan.test("YamlEncoding") && "ASDF".equals(chan.getYamlEncoding()))) {
                failures.add(row.name + ": YamlEncoding is not set to ASDF");
            }
        }
        assertEquals(Collections.emptyList(), failures);
    }

    @Test
    void rowsReadAsTheirExpectations() {
        List<Row> rows = corpus().stream().filter(r -> !r.isError()).collect(Collectors.toList());
        assertEquals(101, rows.size());
        assertReadAsCReads(rows);
    }

    @Test
    void rejectedRowsFailAsCDoes() {
        List<Row> rows = corpus().stream().filter(Row::isError).collect(Collectors.toList());
        assertEquals(48, rows.size());
        assertReadAsCReads(rows);
    }

    @Test
    void preserveNameIsSetForSomeRows() {
        assertTrue(corpus().stream().anyMatch(r -> r.preserveName));
    }

    @Test
    void stepShapes() {
        assertEquals(4, captures("step_shape").size());
        assertReadAsCReads(captures("step_shape"));
    }

    @Test
    void readerBranchesMatchC() {
        assertEquals(186, captures("reader_branches").size());
        assertReadAsCReads(captures("reader_branches"));
    }

    @Test
    void documentsCWritesAreRead() {
        assertEquals(2, captures("c_written").size());
        assertReadAsCReads(captures("c_written"));
    }
}
