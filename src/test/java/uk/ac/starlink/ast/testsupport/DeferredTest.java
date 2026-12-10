package uk.ac.starlink.ast.testsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DeferredTest {

    /**
     * The start of the reason of an entry deferred because the reference pins moved, built from
     * parts so that this source does not hold it whole and the search of the test sources in {@link
     * #noPinMoveReasonsRemain} does not find it here.
     */
    private static final String PIN_MOVE = "pin " + "8f08a9bd:";

    /** The directory {@code src/test/<sub>} of the project root. */
    private static Path testDir(String sub) {
        String base = System.getProperty("basedir", System.getProperty("user.dir"));
        return Paths.get(base, "src", "test", sub);
    }

    /**
     * The entries whose reason starts with {@link #PIN_MOVE} in every deferred list, and the test
     * sources that hold that text, each as {@code <file>: <entry or line>}.
     */
    static List<String> pinMoveReasons(Path deferredDir, Path sourceDir) throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> lists = Files.list(deferredDir)) {
            for (Path list :
                    lists.filter(f -> f.toString().endsWith(".txt")).sorted().collect(Collectors.toList())) {
                String text = new String(Files.readAllBytes(list), StandardCharsets.UTF_8);
                for (Map.Entry<String, String> e :
                        Deferred.parse(text, list.toString()).entrySet()) {
                    if (e.getValue().startsWith(PIN_MOVE)) {
                        found.add(list.getFileName() + ": " + e.getKey() + " | " + e.getValue());
                    }
                }
            }
        }
        try (Stream<Path> sources = Files.walk(sourceDir)) {
            for (Path src :
                    sources.filter(f -> f.toString().endsWith(".java")).sorted().collect(Collectors.toList())) {
                int lineNo = 0;
                for (String line : Files.readAllLines(src, StandardCharsets.UTF_8)) {
                    lineNo++;
                    if (line.contains(PIN_MOVE)) {
                        found.add(sourceDir.relativize(src) + ":" + lineNo + ": " + line.trim());
                    }
                }
            }
        }
        return found;
    }

    /**
     * No entry is deferred because the reference pins moved: no reason in a deferred list starts
     * with {@link #PIN_MOVE}, and no test source holds that text, as the in-test deferrals of the
     * oracle tests did.
     */
    @Test
    void noPinMoveReasonsRemain() throws IOException {
        assertEquals(
                Collections.emptyList(), pinMoveReasons(testDir("resources").resolve("deferred"), testDir("java")));
    }

    /** The search of {@link #noPinMoveReasonsRemain} finds a reason in a list and in a source. */
    @Test
    void pinMoveReasonsAreFound(@TempDir Path dir) throws IOException {
        Path lists = Files.createDirectory(dir.resolve("deferred"));
        Path sources = Files.createDirectory(dir.resolve("java"));
        Files.write(
                lists.resolve("a.txt"),
                ("# " + PIN_MOVE + " in a comment\nkept | needs WcsMap\nmoved | " + PIN_MOVE + " Task 9 (x)\n")
                        .getBytes(StandardCharsets.UTF_8));
        Files.write(
                sources.resolve("A.java"),
                ("class A {\n  String r = \"" + PIN_MOVE + " Task 9\";\n}\n").getBytes(StandardCharsets.UTF_8));
        assertEquals(
                Arrays.asList(
                        "a.txt: moved | " + PIN_MOVE + " Task 9 (x)",
                        "A.java:2: String r = \"" + PIN_MOVE + " Task 9\";"),
                pinMoveReasons(lists, sources));
    }

    @Test
    void parsesKeysAndReasons() {
        Map<String, String> d = Deferred.parse(
                "# comment\n\nsimplify/a.map | needs SpecMap\n wcsconv/inputs/b.head |  needs FitsChan \n", "test");
        assertEquals(2, d.size());
        assertEquals("needs SpecMap", d.get("simplify/a.map"));
        assertEquals("needs FitsChan", d.get("wcsconv/inputs/b.head"));
    }

    @Test
    void lineWithoutReasonIsAnError() {
        assertThrows(IllegalArgumentException.class, () -> Deferred.parse("simplify/a.map\n", "test"));
    }

    @Test
    void duplicateKeyIsAnError() {
        assertThrows(IllegalArgumentException.class, () -> Deferred.parse("a | x\na | y\n", "test"));
    }

    @Test
    void missingListIsAnError() {
        assertThrows(IllegalStateException.class, () -> Deferred.load("no-such-list"));
    }

    @Test
    void handWrittenReasonsAreNeitherMeasuredNorUnexplained() {
        assertTrue(Deferred.isHandWritten(PIN_MOVE + " Task 6 (row 5.5)"));
        assertFalse(Deferred.isHandWritten("needs SpecMap"));
        assertFalse(Deferred.isHandWritten("encoding FITS-CLASS"));
        assertFalse(Deferred.isHandWritten(Deferred.UNEXPLAINED));
    }

    @Test
    void newReasonPrefersNeedsThenAHandWrittenCause() {
        assertEquals("needs WcsMap", Deferred.newReason("needs WcsMap", "measured cause"));
        assertEquals("measured cause", Deferred.newReason(null, "measured cause"));
        assertEquals(Deferred.UNEXPLAINED, Deferred.newReason(null, "needs WcsMap"));
        assertEquals(Deferred.UNEXPLAINED, Deferred.newReason(null, Deferred.UNEXPLAINED));
        assertEquals(Deferred.UNEXPLAINED, Deferred.newReason(null, null));
    }

    @Test
    void reasonProblemRejectsUnexplainedAndStaleNeeds() {
        assertNull(Deferred.reasonProblem("needs WcsMap", "needs WcsMap"));
        assertNull(Deferred.reasonProblem("measured cause", null));
        assertNotNull(Deferred.reasonProblem(Deferred.UNEXPLAINED, null));
        assertNotNull(Deferred.reasonProblem("needs SphMap, WcsMap", "needs WcsMap"));
        assertNotNull(Deferred.reasonProblem("needs WcsMap", null));
        assertNotNull(Deferred.reasonProblem("measured cause", "needs WcsMap"));
    }

    @Test
    void encodingReasonsAreMeasured() {
        assertEquals(Deferred.UNEXPLAINED, Deferred.newReason(null, "encoding FITS-IRAF"));
        assertEquals("encoding FITS-PC", Deferred.newReason("encoding FITS-PC", "needs SpecFrame"));
        assertNull(Deferred.reasonProblem("encoding FITS-IRAF", "encoding FITS-IRAF"));
        assertNotNull(Deferred.reasonProblem("encoding FITS-IRAF", null));
        assertNotNull(Deferred.reasonProblem("encoding FITS-IRAF", "needs SpecFrame"));
    }

    @Test
    void unavailableReasonIsMeasuredFromTheMessage() {
        assertEquals(
                "needs SpecFrame",
                Deferred.unavailableReason("FitsChan: the spectral axis 3 (CTYPE 'FREQ') needs SpecFrame"));
        assertEquals(
                "needs FitsTable",
                Deferred.unavailableReason("FitsChan: the -TAB table in extension 'WCS-TAB' needs FitsTable"));
        assertEquals(
                "encoding FITS-IRAF",
                Deferred.unavailableReason("FitsChan: reading the FITS-IRAF encoding is not available"));
        assertNull(Deferred.unavailableReason("FitsChan: reading the  encoding is not available"));
        assertNull(Deferred.unavailableReason("something else"));
        assertNull(Deferred.unavailableReason(null));
    }
}
