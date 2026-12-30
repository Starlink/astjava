package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
        assertWrittenAsCDoes(cases);
    }

    @Test
    void frameSetsAreWrittenAsCDoes() {
        List<Case> cases = cases("frameset");
        assertCounts(cases, 352, 40, 0);
        assertWrittenAsCDoes(cases);
        assertEquals(650, cases(null).size());
    }

    /** A document that nests deeper than the reader's limit, which C does not have. */
    private static final String TOO_DEEP_TO_READ = "size-chain-120";

    private static List<Case> documents() {
        return cases(null).stream().filter(c -> c.expects("asdf")).collect(Collectors.toList());
    }

    /** A channel holding the document C wrote for {@code c}, with its PreserveName. */
    private static MemoryYamlChan reader(Case c) {
        MemoryYamlChan chan = new MemoryYamlChan(YamlCorpusTest.text(DIR.resolve(c.name + ".asdf")));
        chan.setPreserveName("1".equals(c.fields.get("preservename")));
        return chan;
    }

    @Test
    void documentsReadBackAsCReadsThem() {
        List<String> failures = new ArrayList<>();
        int objects = 0;
        int errors = 0;
        for (Case c : documents()) {
            String got = YamlNativeOracleTest.outcome(reader(c));
            Path object = DIR.resolve(c.name + ".readback.native");
            boolean read = Files.exists(object);
            objects += read ? 1 : 0;
            errors += read ? 0 : 1;
            String want = YamlCorpusTest.text(read ? object : DIR.resolve(c.name + ".readback.error"));
            String document = YamlCorpusTest.text(DIR.resolve(c.name + ".asdf"));
            if (TOO_DEEP_TO_READ.equals(c.name)) {
                assertTrue(got.startsWith("AST__YAML\n"), got);
            } else if (!got.equals(want)
                    && !(read
                            && YamlCorpusTest.takesRuntimeMath(document)
                            && CValues.nativeStringsWithinLibmRounding(got, want))) {
                failures.add(c.name + ":\n--- C\n" + want + "--- port\n" + got);
            }
        }
        assertEquals(Collections.emptyList(), failures);
        assertEquals(352, objects);
        assertEquals(209, errors);
    }

    /**
     * How closely a FrameSet read back transforms as the one written: every number is written so that it
     * reads back the same, and the two differ only by the rounding of Mappings merged in the write.
     */
    private static final double ROUND_TRIP = 1.0E-12;

    /**
     * The FrameSets whose inverses are compared more loosely, with the tolerance. Each takes fine pixels
     * to the sky, so that its inverse turns the last place of a sky position, some 2e-16 radians, into
     * 2e-16 divided by the size of a pixel: 1e-7 radians in imaging_wcs, 2.7e-7 in the fitswcs_imaging
     * built by hand and 1e-6 in the two with fitted distortions.
     */
    private static final Map<String, Double> INVERSE_RELAXED = inverseRelaxed();

    private static Map<String, Double> inverseRelaxed() {
        Map<String, Double> map = new HashMap<>();
        for (String name : new String[] {
            "corpus-imaging_wcs",
            "settings-indent-1",
            "settings-indent-2",
            "settings-indent-4",
            "settings-indent-9",
            "settings-indent-10"
        }) {
            map.put(name, 5.0E-8);
        }
        for (String name :
                new String[] {"tyc-fitswcs-handbuilt", "settings-indent-1-fitswcs", "settings-indent-10-fitswcs"}) {
            map.put(name, 5.0E-9);
        }
        map.put("tyc-tansip", 1.0E-9);
        map.put("tyc-lsst", 1.0E-9);
        return map;
    }

    /** The largest difference between two sets of values, as a fraction of 1 and the second value. */
    private static double difference(double[][] got, double[][] want) {
        double largest = 0.0;
        for (int i = 0; i < want.length; i++) {
            for (int j = 0; j < want[i].length; j++) {
                double g = got[i][j];
                double w = want[i][j];
                boolean badGot = g == AstObject.AST__BAD || Double.isNaN(g);
                boolean badWant = w == AstObject.AST__BAD || Double.isNaN(w);
                if (badGot || badWant) {
                    largest = badGot && badWant ? largest : Double.POSITIVE_INFINITY;
                } else if (g != w) {
                    largest = Math.max(largest, Math.abs(g - w) / (1.0 + Math.abs(w)));
                }
            }
        }
        return largest;
    }

    @Test
    void framesetsReadBackTransformPointsAsWritten() throws IOException {
        List<String> failures = new ArrayList<>();
        int compared = 0;
        for (Case c : documents()) {
            if (!"frameset".equals(c.fields.get("root")) || TOO_DEEP_TO_READ.equals(c.name)) {
                continue;
            }
            compared++;
            FrameSet written = (FrameSet) c.object();
            FrameSet back = (FrameSet) reader(c).read();
            int nin = written.getNin();
            int nout = written.getNout();
            assertEquals(nin, back.getNin(), c.name);
            assertEquals(nout, back.getNout(), c.name);
            double[][] in = new double[nin][3];
            for (int i = 0; i < nin; i++) {
                for (int j = 0; j < 3; j++) {
                    in[i][j] = 0.1 + 0.4 * j + 0.13 * i;
                }
            }
            double[][] out = written.tranP(3, nin, in, true, nout);
            double forward = difference(back.tranP(3, nin, in, true, nout), out);
            double inverse = written.getTranInverse()
                    ? difference(back.tranP(3, nout, out, false, nin), written.tranP(3, nout, out, false, nin))
                    : 0.0;
            Double relaxed = INVERSE_RELAXED.get(c.name);
            if (forward > ROUND_TRIP || inverse > (relaxed == null ? ROUND_TRIP : relaxed)) {
                failures.add(c.name + ": forward " + forward + ", inverse " + inverse);
            }
            if (relaxed != null && inverse <= ROUND_TRIP) {
                failures.add(c.name + " needs no relaxed tolerance");
            }
        }
        assertEquals(Collections.emptyList(), failures);
        assertEquals(351, compared);
    }

    /** The dump of {@code obj} with every item, set or not. */
    private static String fullDump(AstObject obj) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Channel chan = new Channel(null, out);
        chan.setFull(1);
        chan.write(obj);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * A write changes nothing in an Object. The one trace it leaves is on an inverted ChebyMap, as in C:
     * finding its domain simplifies it, which records that it is as simple as it can be.
     */
    @Test
    void writtenObjectsAreUnchanged() throws IOException {
        String unmarked = "#   IsSimp = 0 \t# Mapping has not been simplified\n";
        String marked = "    IsSimp = 1 \t# Mapping has been simplified\n";
        for (Case c : cases(null)) {
            AstObject obj = c.object();
            String before = fullDump(obj);
            String first = outcome(c.chan(), obj);
            boolean marks = "chebymap-1d-inverted".equals(c.name);
            assertEquals(marks ? before.replace(unmarked, marked) : before, fullDump(obj), c.name);
            assertEquals(first, outcome(c.chan(), obj), c.name);
        }
    }

    /** The transform of the first step of the document of {@code name}, each line indented by {@code by} more. */
    private static String firstTransform(String name, int by) {
        String text = YamlCorpusTest.text(DIR.resolve(name + ".asdf"));
        int start = text.indexOf("    transform: ") + "    transform: ".length();
        int end = text.indexOf("\n  - ", start) + 1;
        String[] lines = text.substring(start, end).split("\n", 0);
        StringBuilder sb = new StringBuilder(lines[0]).append('\n');
        for (int i = 1; i < lines.length; i++) {
            for (int j = 0; j < by; j++) {
                sb.append(' ');
            }
            sb.append(lines[i].substring(6)).append('\n');
        }
        return sb.toString();
    }

    /**
     * What a {@code divide} and a {@code fitswcs_imaging} are read as is written as they were, alone as
     * in the step it was read from.
     */
    @Test
    void aMappingReadFromOneTransformIsWrittenAsIt() throws IOException {
        String head = "1\n#ASDF 1.0.0\n#ASDF_STANDARD 1.5.0\n%YAML 1.1\n%TAG ! tag:stsci.edu:asdf/\n"
                + "--- !core/asdf-1.1.0\ntransform: ";
        String scale = "    - !transform/scale-1.2.0\n      name: AST__DD2R\n      factor: 0.017453292519943295\n";
        String divide = firstTransform("corpus-divide", 2);
        String imaging = firstTransform("corpus-fitswcs_imaging", 4);
        assertTrue(divide.startsWith("!transform/divide-1.2.0\n"), divide);
        assertTrue(imaging.startsWith("!<tag:stsci.edu:gwcs/fitswcs_imaging-1.0.0>\n"), imaging);
        String[] expected = {
            head + divide + "...\n",
            // The FrameSet's SkyFrame takes the radians that the Mapping alone must give.
            head + "!transform/compose-1.2.0\n  forward:\n  - " + imaging
                    + "  - !transform/concatenate-1.2.0\n    name: AST__DD2R\n    forward:\n" + scale + scale + "...\n"
        };
        String[] names = {"divide", "fitswcs_imaging"};
        for (int i = 0; i < names.length; i++) {
            FrameSet fs = (FrameSet) new MemoryYamlChan(Fixtures.read("yaml/" + names[i] + ".asdf")).read();
            Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
            assertEquals(expected[i], outcome(new MemoryYamlChan(), map));
        }
    }
}
