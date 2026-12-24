package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * How strings are quoted, escaped and folded in the NATIVE encoding, at every Indent: as C writes them,
 * for the strings of {@code yamlchan_strings_cases.txt}, which {@code yamlchan_strings_probe.c} writes.
 */
class YamlStringsTest {

    private static final int CASES = 407;

    /** The text of a case, with its escapes, each a byte of UTF-8, replaced. */
    private static String unescape(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("\\x", i)) {
                out.write(Integer.parseInt(text.substring(i + 2, i + 4), 16));
                i += 4;
            } else {
                out.write(text.charAt(i++));
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    void everyStringIsWrittenAsCWritesIt() throws IOException {
        Map<String, String> c = ProbeOutput.load("yamlchan_strings_probe");
        List<String> differ = new ArrayList<>();
        int n = 0;
        for (String line : CValues.lines(YamlNativeOracleTest.text("../probes/yamlchan_strings_cases.txt"))) {
            if (line.startsWith("#")) {
                continue;
            }
            int space = line.indexOf(' ');
            String string = unescape(line.substring(space + 1));
            KeyMap km = new KeyMap();
            km.mapPut0C("S", string, null);
            MemoryYamlChan chan = new MemoryYamlChan();
            chan.setYamlEncoding("NATIVE");
            chan.setIndent(Integer.parseInt(line.substring(0, space)));
            chan.write(km);
            String text = chan.text();
            if (!ProbeOutput.trimLines(text).equals(c.get(String.valueOf(n)))) {
                differ.add(n + ":\n" + c.get(String.valueOf(n)) + text);
            }
            assertEquals(string, ((KeyMap) new MemoryYamlChan(text).read()).mapGet0C("S"));
            n++;
        }
        assertEquals(Collections.emptyList(), differ);
        assertEquals(CASES, n);
    }
}
