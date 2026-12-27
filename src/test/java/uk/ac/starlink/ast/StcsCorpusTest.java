package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/** The STC-S corpus against what the C library reads and writes (Rust's {@code test_stcschan_corpus.rs}). */
class StcsCorpusTest {

    static List<StcsCorpus.Row> rows() {
        return StcsCorpus.rows();
    }

    @Test
    void everyDocumentHasARowAndEveryRowADocument() throws IOException {
        SortedSet<String> files;
        try (Stream<Path> list = Files.list(StcsCorpus.dir())) {
            files = list.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(".stcs"))
                    .map(n -> n.substring(0, n.length() - ".stcs".length()))
                    .collect(Collectors.toCollection(TreeSet::new));
        }
        List<String> names = rows().stream().map(r -> r.name).collect(Collectors.toList());
        assertEquals(files, new TreeSet<>(names));
        assertEquals(files.size(), names.size(), "a name is in two rows");
        assertTrue(names.size() >= 54, names.size() + " rows");
    }

    /** A StcsChan at ReportLevel 3 that reads {@code text}. */
    static MemoryStcsChan reader(String text, boolean area, boolean coords, boolean props) {
        MemoryStcsChan chan = new MemoryStcsChan(text);
        chan.setReportLevel(3);
        chan.setStcsArea(area);
        chan.setStcsCoords(coords);
        chan.setStcsProps(props);
        return chan;
    }

    @ParameterizedTest
    @MethodSource("rows")
    void aDocumentReadsAsCReadsIt(StcsCorpus.Row row) throws IOException {
        MemoryStcsChan chan = reader(StcsCorpus.text(row.name), true, true, true);
        String error = StcsCorpus.file(row.name, ".error");
        if (error != null) {
            AstException e = assertThrows(AstException.class, chan::read);
            String[] lines = error.split("\n", -1);
            assertEquals(lines[0], e.getStatusName());
            // The file has only the first message C reports.
            assertEquals(lines[1], e.getMsgText().split("\n", -1)[0]);
            return;
        }
        AstObject obj = chan.read();
        StcsCorpus.assertSameText(StcsCorpus.file(row.name, ".native"), ChannelText.dump(obj), "the dump");
        assertEquals(CValues.lines(StcsCorpus.file(row.name, ".warnings")), chan.warningTexts());
        AstObject props = reader(StcsCorpus.text(row.name), false, false, true).read();
        assertNotNull(props);
        StcsCorpus.assertSameText(
                StcsCorpus.file(row.name, ".props.native"), ChannelText.dump(props), "the properties' dump");
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    /** The Indent and StcsLength of each file of the text written, by its suffix. */
    private static final String[][] VARIANTS = {{".out", "0", "70"}, {".out-20", "1", "20"}, {".out-indent", "1", "70"}
    };

    /** The document that reads as an Interval with no limits on the sky, which cannot be written. */
    private static final String WRITES_NOTHING = "timeinterval-allsky";

    /** The document written with its position twice, which cannot be read back. */
    private static final String NOT_READ_BACK = "position";

    static List<StcsCorpus.Row> readable() {
        return rows().stream()
                .filter(r -> StcsCorpus.file(r.name, ".error") == null)
                .collect(Collectors.toList());
    }

    private static AstObject readAll(String text) throws IOException {
        AstObject obj = reader(text, true, true, true).read();
        assertNotNull(obj);
        return obj;
    }

    /** Writes {@code obj} as for the file with the suffix {@code variant[0]}, checking the number written. */
    private static MemoryStcsChan write(AstObject obj, String[] variant, int count) throws IOException {
        MemoryStcsChan chan = new MemoryStcsChan();
        chan.setReportLevel(3);
        chan.setIndent(Integer.parseInt(variant[1]));
        chan.setStcsLength(Integer.parseInt(variant[2]));
        assertEquals(count, chan.write(obj), variant[0]);
        return chan;
    }

    private static String text(MemoryStcsChan chan) {
        return chan.written.stream().map(s -> s + "\n").collect(Collectors.joining());
    }

    @ParameterizedTest
    @MethodSource("readable")
    void aDocumentIsWrittenAsCWritesIt(StcsCorpus.Row row) throws IOException {
        AstObject obj = readAll(StcsCorpus.text(row.name));
        String warnings = StcsCorpus.file(row.name, ".write-warnings");
        for (String[] variant : VARIANTS) {
            String expected = StcsCorpus.file(row.name, variant[0]);
            assertEquals(row.indent || !".out-indent".equals(variant[0]), expected != null, variant[0]);
            if (expected == null) {
                continue;
            }
            MemoryStcsChan chan = write(obj, variant, WRITES_NOTHING.equals(row.name) ? 0 : 1);
            StcsCorpus.assertSameText(expected, text(chan), variant[0]);
            assertEquals(warnings == null ? Collections.emptyList() : CValues.lines(warnings), chan.warningTexts());
        }
    }

    /**
     * What is written, read back and written again is the same text. The Objects read are not the
     * same, since the text holds words, such as TOPOCENTER, that the document may leave out.
     */
    @ParameterizedTest
    @MethodSource("readable")
    void whatIsWrittenReadsBack(StcsCorpus.Row row) throws IOException {
        String out = StcsCorpus.file(row.name, ".out");
        if (WRITES_NOTHING.equals(row.name)) {
            assertEquals("", out);
            return;
        }
        if (NOT_READ_BACK.equals(row.name)) {
            AstException e = assertThrows(AstException.class, () -> readAll(out));
            assertEquals(AstException.AST__BADIN, e.getStatus());
            return;
        }
        for (String[] variant : VARIANTS) {
            String text = StcsCorpus.file(row.name, variant[0]);
            if (text != null) {
                StcsCorpus.assertSameText(out, text(write(readAll(text), VARIANTS[0], 1)), variant[0]);
            }
        }
    }

    // ------------------------------------------------------------------
    // The comparison
    // ------------------------------------------------------------------

    private static void assertDiffer(String a, String b) {
        assertThrows(AssertionError.class, () -> StcsCorpus.assertSameText(a, b, "texts"), a + " and " + b);
    }

    @Test
    void theComparisonToleratesOnlyTheLastDigitsOfNumbers() {
        StcsCorpus.assertSameText("Circle 1.5 2\n", "Circle 1.500000000000001 2.0\n", "texts");
        assertDiffer("Circle 1.5 2\n", "Circle 1.5000000015 2\n");
        assertDiffer("Circle 1.5 2\n", "Circle  1.5 2\n");
        assertDiffer("Circle 1.5 2 \n", "Circle 1.5 2\n");
        assertDiffer("Circle 1.5 2\n", "Circle 1.5 2");
        assertDiffer("Circle 1.5 2\n", "circle 1.5 2\n");
        assertDiffer("Circle 1.5 2\n", "Circle 1.5 NaN\n");
    }
}
