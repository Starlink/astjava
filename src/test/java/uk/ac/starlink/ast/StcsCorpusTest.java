package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
