package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * What a YamlChan reads from ASDF documents, and the errors it gives, against the C library: the
 * documents of {@code yamlchan_asdf_cases.txt}, which {@code yamlchan_asdf_probe.c} reads.
 */
class YamlAsdfTest {

    /** The number of cases. */
    private static final int NUMBER_OF_CASES = 471;

    /** The parts of the document of a case, in order, and what each is if the case does not say. */
    private static final String PARTS = "WNFTGE";

    private static final String[] DEFAULTS = {
        "@g/wcs-1.4.0",
        "''",
        "!<@g/frame-1.2.0> {name: in}",
        "!transform/identity-1.2.0 {n_dims: 2}",
        "!<@g/frame-1.2.0> {name: out}",
        "null"
    };

    /** What stands for the text of an error of the YAML parser, which is its own. */
    private static final String PARSER_ERROR = "(the parser's error)\n";

    /** The cases read otherwise than by C, each with what is read here. */
    private static final Map<String, String> DIFFERENT = listed();

    private static Map<String, String> listed() {
        Map<String, String> m = new LinkedHashMap<>();
        // C scales an axis in radians beside one in other units by a value it never sets.
        m.put("sky-rad-deg", radians(1));
        m.put("sky-deg-rad", radians(2));
        return m;
    }

    /** The error for an axis {@code axis} in radians beside one in other units. */
    private static String radians(int axis) {
        return "status AST__BASDF\n"
                + "astRead(YamlChan): The supplied ASDF celestial_frame uses unit 'rad' on axis " + axis
                + " and a scaled unit on the other, which this port does not read.\n"
                + "Error occurred when reading an ASDF 'celestial_frame' object.\n"
                + "Error occurred when reading an ASDF 'frame' object.\n"
                + "Error occurred when reading an ASDF 'step' object.\n"
                + "Error occurred when reading an ASDF 'wcs' object.\n"
                + "encoding ASDF\n";
    }

    /** A document with what to do with it. */
    private static final class Case {
        final Map<Character, String> parts = new HashMap<>();
        final List<String> lines = new ArrayList<>();
        String settings = "";
        int reads = 1;

        String document() {
            List<String> doc = new ArrayList<>();
            doc.add("%YAML 1.1");
            doc.add("%TAG ! tag:stsci.edu:asdf/");
            doc.add("--- !core/asdf-1.1.0");
            if (lines.isEmpty()) {
                String[] p = DEFAULTS.clone();
                parts.forEach((letter, text) -> p[PARTS.indexOf(letter)] = text);
                doc.add("wcs: !<" + p[0] + ">");
                doc.add("  name: " + p[1]);
                doc.add("  steps:");
                for (int i = 2; i < p.length; i += 2) {
                    doc.add("  - !<@g/step-1.3.0>");
                    doc.add("    frame: " + p[i]);
                    doc.add("    transform: " + p[i + 1]);
                }
            } else {
                doc.addAll(lines);
            }
            doc.add("...");
            return String.join("\n", doc)
                            .replace("@a/", "tag:astropy.org:astropy/coordinates/")
                            .replace("@g/", "tag:stsci.edu:gwcs/")
                    + "\n";
        }
    }

    /** The cases, by name. */
    private static Map<String, Case> cases() {
        Map<String, Case> cases = new LinkedHashMap<>();
        Case c = null;
        for (String line : CValues.lines(YamlNativeOracleTest.text("../probes/yamlchan_asdf_cases.txt"))) {
            if (line.startsWith("#")) {
                continue;
            }
            char letter = line.charAt(0);
            String text = line.length() > 1 ? line.substring(2) : "";
            if (letter == '=') {
                c = new Case();
                cases.put(line.substring(3), c);
            } else if (letter == 'A') {
                c.settings = text;
            } else if (letter == 'R') {
                c.reads = 2;
            } else if (letter == 'D') {
                c.lines.add(text);
            } else {
                c.parts.put(letter, text);
            }
        }
        return cases;
    }

    /** {@code text} without the white space that ends its lines, which the probe's output lacks. */
    private static String trimmed(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : CValues.lines(text)) {
            sb.append(line.replaceAll("\\s+$", "")).append('\n');
        }
        return sb.toString();
    }

    /** What the reads of {@code c} give, in the form of the probe's output. */
    private static String outcome(Case c) {
        YamlChan chan = new MemoryYamlChan(c.document());
        if (!c.settings.isEmpty()) {
            chan.set(c.settings);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < c.reads; i++) {
            try {
                AstObject obj = chan.read();
                sb.append(obj == null ? "null\n" : ChannelText.dump(obj));
            } catch (AstException e) {
                sb.append("status ").append(e.getStatusName()).append('\n');
                if (e.getStatus() == AstException.AST__LYAML) {
                    sb.append(PARSER_ERROR);
                } else {
                    sb.append(e.getMsgText()).append('\n');
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        sb.append("encoding ").append(chan.test("YamlEncoding") ? chan.getYamlEncoding() : "unset");
        return trimmed(sb.append('\n').toString());
    }

    /**
     * Whether {@code got} is {@code want}, but for the rounding of the runtime's elementary functions
     * and the sign of a NaN ({@link RegionProbeText#unsignedNan}).
     */
    private static boolean matches(Case c, String got, String want) {
        return RegionProbeText.unsignedNan(got).equals(RegionProbeText.unsignedNan(want))
                || (YamlCorpusTest.takesRuntimeMath(c.document())
                        && CValues.nativeStringsWithinLibmRounding(got, want));
    }

    @Test
    void everyDocumentIsReadAsCReadsItOrAsListed() {
        Map<String, String> fromC = ProbeOutput.load("yamlchan_asdf_probe");
        Map<String, Case> cases = cases();
        assertEquals(NUMBER_OF_CASES, cases.size());
        assertEquals(fromC.keySet(), cases.keySet());
        List<String> failures = new ArrayList<>();
        cases.forEach((name, c) -> {
            String got = outcome(c);
            String want = DIFFERENT
                    .getOrDefault(name, fromC.get(name))
                    .replaceAll("(status AST__LYAML\n).*\n.*\n", "$1" + PARSER_ERROR);
            if (!matches(c, got, want)) {
                failures.add(name + ":\n--- C\n" + want + "--- port\n" + got);
            }
        });
        assertEquals(Collections.emptyList(), failures);
        DIFFERENT.forEach((name, here) -> assertNotEquals(here, fromC.get(name), name));
    }

    /** What follows the wcs, such as the rest of a large file, is never asked for. */
    @Test
    void nothingAfterTheWcsIsAskedFor() throws IOException {
        Deque<String> lines = new ArrayDeque<>(CValues.lines(new Case().document()));
        lines.removeLast();
        lines.add("after:");
        lines.add("  one: 1");
        YamlChan chan = new YamlChan() {
            @Override
            protected String source() throws IOException {
                if (lines.isEmpty()) {
                    throw new IOException("asked for a line after the wcs");
                }
                return lines.remove();
            }
        };
        assertEquals(2, ((FrameSet) chan.read()).getNframe());
    }

    @Test
    void framesOfTwoReadsAreIndependent() throws IOException {
        String text = new Case().document();
        FrameSet first = (FrameSet) new MemoryYamlChan(text).read();
        FrameSet second = (FrameSet) new MemoryYamlChan(text).read();
        String dump = ChannelText.dump(second);
        assertEquals(dump, ChannelText.dump(first));
        first.setDomain("CHANGED");
        first.getFrame(1).setTitle("changed");
        first.setID("changed");
        assertEquals(dump, ChannelText.dump(second));
    }
}
