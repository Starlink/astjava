package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * What a YamlChan writes in the ASDF encoding against what the C library writes: the captures of
 * {@code yamlchan_write_oracle}, whose README describes them. Translated from Rust's {@code
 * test_yamlchan_write.rs}.
 */
class YamlWriteOracleTest {

    private static final Path DIR = Paths.get("src/test/resources/yamlchan_write_oracle");

    /**
     * What is in a document that holds a number the writer takes from an elementary function, whose last
     * bits belong to the runtime: the place of an observer in Cartesian coordinates, and Euler angles.
     */
    private static final String[] RUNTIME_MATH = {"x: !unit/quantity", "!transform/rotate3d"};

    /** The cases of sequences of Mappings that one ASDF transform describes, which are not yet matched. */
    private static final List<String> WAITING = Arrays.asList(
            "rotate3d",
            "rotate3d-unit-matrix",
            "rotate3d-in-chain",
            "rotate3d-inverted",
            "affine-bare",
            "affine-inverted-matrix",
            "affine-in-chain",
            "affine-two",
            "notasdf-affine-after-inverted-write",
            "affine-inverted-matrix-in-chain",
            "affine-in-chain-id",
            "affine-bare-id",
            "notasdf-affine-in-parallel",
            "notasdf-stops-at-tranmap",
            "notasdf-component-affine",
            "notasdf-component-affine-reset",
            "notasdf-component-after-write",
            "ident-affine-after-write",
            "repeated-matrixmap",
            "fitswcs-imaging-inverted",
            "divide-bare",
            "divide-2d",
            "divide-a-inverted",
            "divide-in-chain",
            "divide-hidden-a",
            "divide-hidden-b",
            "divide-hidden-ab");

    /** A row of {@code cases.txt}. */
    static final class Case {
        final String name;
        final Map<String, String> fields = new HashMap<>();

        Case(String line) {
            String[] words = line.split("\\s+", 0);
            name = words[0];
            for (int i = 1; i < words.length; i++) {
                int eq = words[i].indexOf('=');
                fields.put(words[i].substring(0, eq), words[i].substring(eq + 1));
            }
        }

        boolean expects(String outcome) {
            return outcome.equals(fields.get("expect"));
        }

        /** The Object written. */
        AstObject object() {
            String input = fields.get("input");
            if ("built".equals(input)) {
                return YamlWriteCases.built(name);
            }
            String file = input.substring(input.indexOf(':') + 1);
            Path path = file.startsWith("../fixtures/")
                    ? Fixtures.root().resolve(file.substring("../fixtures/".length()))
                    : DIR.resolve(file);
            return ChannelText.read(YamlCorpusTest.text(path));
        }

        /** An empty channel with the settings of the case. */
        MemoryYamlChan chan() {
            MemoryYamlChan chan = new MemoryYamlChan();
            chan.setYamlEncoding("ASDF");
            if (fields.containsKey("indent")) {
                chan.setIndent(Integer.parseInt(fields.get("indent")));
            }
            chan.setPreserveName("1".equals(fields.get("preservename")));
            return chan;
        }
    }

    /** The cases of the root {@code root}, or every case if it is null. */
    static List<Case> cases(String root) {
        return CValues.lines(YamlCorpusTest.text(DIR.resolve("cases.txt"))).stream()
                .map(l -> l.indexOf('#') < 0 ? l : l.substring(0, l.indexOf('#')))
                .map(String::trim)
                .filter(l -> !l.isEmpty())
                .map(Case::new)
                .filter(c -> root == null || root.equals(c.fields.get("root")))
                .collect(Collectors.toList());
    }

    /** What C gave: the document, nothing, or the error. */
    private static String expected(Case c) {
        if (c.expects("nothing")) {
            return "0\n";
        }
        return c.expects("error")
                ? YamlCorpusTest.text(DIR.resolve(c.name + ".error"))
                : "1\n" + YamlCorpusTest.text(DIR.resolve(c.name + ".asdf"));
    }

    /** What writing {@code obj} to {@code chan} gives, in the form of {@link #expected}. */
    static String outcome(MemoryYamlChan chan, AstObject obj) {
        try {
            int n = chan.write(obj);
            return n + "\n" + chan.text();
        } catch (AstException e) {
            return e.getStatusName() + "\n" + e.getMsgText() + "\n" + chan.text();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void assertWrittenAsCDoes(List<Case> cases) {
        List<String> failures = new ArrayList<>();
        for (Case c : cases) {
            String got = outcome(c.chan(), c.object());
            String want = expected(c);
            if (!got.equals(want)
                    && !(Arrays.stream(RUNTIME_MATH).anyMatch(want::contains)
                            && CValues.nativeStringsWithinLibmRounding(got, want))) {
                failures.add(c.name + ":\n--- C\n" + want + "--- port\n" + got);
            }
        }
        assertEquals(Collections.emptyList(), failures);
    }

    private static void assertCounts(List<Case> cases, int documents, int nothing, int errors) {
        assertEquals(documents, cases.stream().filter(c -> c.expects("asdf")).count());
        assertEquals(nothing, cases.stream().filter(c -> c.expects("nothing")).count());
        assertEquals(errors, cases.stream().filter(c -> c.expects("error")).count());
    }

    @Test
    void framesAreWrittenAsCDoes() {
        List<Case> cases = cases("frame");
        assertCounts(cases, 50, 10, 0);
        assertWrittenAsCDoes(cases);
    }

    @Test
    void mappingsAreWrittenAsCDoes() {
        List<Case> cases = cases("mapping");
        assertCounts(cases, 159, 35, 4);
        assertWrittenAsCDoes(
                cases.stream().filter(c -> !WAITING.contains(c.name)).collect(Collectors.toList()));
        for (Case c : cases) {
            if (WAITING.contains(c.name)) {
                assertNotEquals(expected(c), outcome(c.chan(), c.object()), c.name);
            }
        }
    }
}
