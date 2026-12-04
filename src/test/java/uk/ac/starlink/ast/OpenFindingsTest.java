package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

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
                assertEquals(cards.size(), fc.getNcard(), path + ": the cards");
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
     * A header of ten WCS axes, whose write takes about eight times as long for each axis; one of
     * 40 WCS axes with a spectral axis, whose write matches every part of the WCS axes; and one
     * whose read translates a CD matrix of 300 by 300 elements.
     */
    @TestFactory
    List<DynamicTest> fitschanReadWrite() throws IOException {
        return check(FuzzEntry.Target.FITSCHAN_READ_WRITE, 3);
    }
}
