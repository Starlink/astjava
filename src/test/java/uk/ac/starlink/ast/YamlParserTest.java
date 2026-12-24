package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Which YAML a YamlChan reads, and what as, against the C library, which parses it with libyaml:
 * the documents of {@code yamlchan_parser_cases.txt}, which {@code yamlchan_parser_probe.c} reads.
 */
class YamlParserTest {

    /** The number of cases. */
    private static final int CASES = 247;

    private static final List<String> START = Arrays.asList("%YAML 1.1", "%TAG ! tag:starlink.ac.uk:ast/", "---");

    private static final List<String> ITEMS =
            Arrays.asList("  IsA: Object", "  Nin: 1", "  IsA: Mapping", "  Zoom: 2.0");

    private static final String REFUSED = "status AST__LYAML\n";

    /** The cases read otherwise than by C, each with what is read here. */
    private static final Map<String, String> DIFFERENT = listed();

    private static Map<String, String> listed() {
        Map<String, String> m = new LinkedHashMap<>();
        // libyaml refuses each of these but the last two.
        // An unknown directive is ignored, as YAML 1.1 (6.8.1) has it.
        m.put("directive-unknown", object(null));
        // libyaml reads versions 1.1 and 1.2 only.
        m.put("yaml-1.0", object(null));
        m.put("yaml-1.3", object(null));
        m.put("yaml-1.9", object(null));
        // The text of every Channel is decoded before it is read, each fault giving U+FFFD.
        m.put("not-utf-8-comment", object(null));
        m.put("not-utf-8", object("a\uFFFDb"));
        m.put("not-utf-8-cut", object("a\uFFFD"));
        m.put("not-utf-8-surrogate", object("a\uFFFDb"));
        m.put("not-utf-8-overlong", object("a\uFFFD\uFFFDb"));
        // A byte order mark that does not start the text is a character like any other. libyaml passes over
        // one that starts a line, but counts it in the indentation.
        m.put("bom-before-key", object(null));
        m.put("bom-twice-in-line", object(null));
        m.put("bom-comment-twice", "status AST__YAML\n");
        // libyaml reads a comment that no space sets off from the "|", which YAML does not allow.
        m.put("literal-comment-no-space", REFUSED);
        return m;
    }

    /** The Object of every document, with the Ident {@code ident} unless it is null. */
    private static String object(String ident) {
        ZoomMap map = new ZoomMap(1, 2.0);
        if (ident != null) {
            map.setIdent(ident);
        }
        return trimmed(ChannelText.dump(map));
    }

    /** {@code text} without the white space that ends its lines, which the probe's output lacks. */
    private static String trimmed(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : CValues.lines(text)) {
            sb.append(line.replaceAll("\\s+$", "")).append('\n');
        }
        return sb.toString();
    }

    /** The text of a line of a case, with its escapes replaced, as the bytes of ISO 8859-1. */
    private static String unescape(String line) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < line.length()) {
            if (line.charAt(i) != '\\') {
                sb.append(line.charAt(i++));
            } else if (line.charAt(i + 1) == 'x') {
                sb.append((char) Integer.parseInt(line.substring(i + 2, i + 4), 16));
                i += 4;
            } else {
                sb.append(line.charAt(i + 1));
                i += 2;
            }
        }
        return sb.toString();
    }

    /** The documents of the cases, by name. */
    private static Map<String, byte[]> documents() {
        Map<String, byte[]> documents = new LinkedHashMap<>();
        Map<Character, List<String>> parts = new LinkedHashMap<>();
        String name = null;
        List<String> lines =
                new ArrayList<>(CValues.lines(YamlNativeOracleTest.text("../probes/yamlchan_parser_cases.txt")));
        lines.add("== ");
        for (String line : lines) {
            if (line.startsWith("== ")) {
                if (name != null) {
                    documents.put(name, document(parts));
                }
                name = line.substring(3);
                parts.clear();
            } else if (!line.startsWith("#")) {
                parts.computeIfAbsent(line.charAt(0), k -> new ArrayList<>())
                        .add(line.length() > 1 ? unescape(line.substring(2)) : "");
            }
        }
        return documents;
    }

    private static byte[] document(Map<Character, List<String>> parts) {
        List<String> lines = new ArrayList<>(parts.getOrDefault('D', START));
        lines.addAll(parts.getOrDefault('T', Collections.emptyList()));
        lines.add("Z: !ZoomMap");
        lines.addAll(parts.getOrDefault('I', Collections.emptyList()));
        lines.addAll(ITEMS);
        lines.addAll(parts.getOrDefault('E', Collections.singletonList("...")));
        return (String.join("\n", lines) + "\n").getBytes(StandardCharsets.ISO_8859_1);
    }

    /** What a read of {@code document} gives, in the form of the probe's output. */
    private static String outcome(byte[] document) {
        try {
            return trimmed(ChannelText.dump(
                    new YamlChan(new ByteArrayInputStream(document), new ByteArrayOutputStream()).read()));
        } catch (AstException e) {
            return "status " + e.getStatusName() + "\n";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void everyDocumentIsReadAsCReadsItOrAsListed() {
        Map<String, String> c = ProbeOutput.load("yamlchan_parser_probe");
        Map<String, byte[]> documents = documents();
        assertEquals(CASES, documents.size());
        assertEquals(c.keySet(), documents.keySet());
        List<String> failures = new ArrayList<>();
        documents.forEach((name, document) -> {
            String got = outcome(document);
            String want = DIFFERENT.getOrDefault(name, c.get(name));
            if (!got.equals(want)) {
                failures.add(name + "\n--- expected\n" + want + "--- port\n" + got);
            }
        });
        assertEquals("", String.join("\n", failures));
        DIFFERENT.forEach((name, here) -> assertNotEquals(here, c.get(name), name));
    }
}
