package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;

/**
 * What a YamlChan writes and reads in the NATIVE encoding against what the C library does: the
 * captures of {@code yamlchan_native_oracle}, whose README describes them. Translated from Rust's
 * {@code test_yamlchan_native.rs}.
 */
class YamlNativeOracleTest {

    /** The number of {@code write} and {@code write-read-error} rows of {@code cases.txt}. */
    private static final int WRITE_CASES = 36;

    /** A row of {@code cases.txt}. */
    static final class Case {
        final String name;
        final String kind;
        final int full;

        Case(String line) {
            String[] fields = line.split(" ", 4);
            name = fields[0];
            kind = fields[1];
            full = Integer.parseInt(fields[2]);
        }

        boolean writes() {
            return kind.startsWith("write");
        }
    }

    static Path dir() {
        try {
            return Paths.get(YamlNativeOracleTest.class
                    .getResource("/yamlchan_native_oracle")
                    .toURI());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static String text(String name) {
        try {
            return new String(Files.readAllBytes(dir().resolve(name)), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Case> cases() {
        return CValues.lines(text("cases.txt")).stream()
                .filter(l -> !l.isEmpty() && !l.startsWith("#"))
                .map(Case::new)
                .collect(Collectors.toList());
    }

    static List<Case> writeCases() {
        List<Case> cases = cases().stream().filter(Case::writes).collect(Collectors.toList());
        assertEquals(WRITE_CASES, cases.size());
        return cases;
    }

    /** The Object of a write case. */
    static AstObject input(String name) {
        String dump = text("inputs/" + name + ".native");
        if ("double-infinite".equals(name)) {
            // A Channel refuses the text of an infinity, so the probe's ShiftMap is built here.
            AstObject obj = new ShiftMap(new double[] {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY});
            assertEquals(dump, ChannelText.dump(obj));
            return obj;
        }
        return ChannelText.read(dump);
    }

    /** What a YamlChan in the NATIVE encoding writes for {@code obj}. */
    static String writeNative(AstObject obj, int full) {
        MemoryYamlChan chan = new MemoryYamlChan();
        chan.setYamlEncoding("NATIVE");
        chan.setFull(full);
        try {
            assertEquals(1, chan.write(obj));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return chan.text();
    }

    @Test
    void everyObjectWritesAsCWrites() {
        List<String> failures = new ArrayList<>();
        for (Case c : writeCases()) {
            String got = writeNative(input(c.name), c.full);
            String want = text(c.name + ".yaml");
            if (!got.equals(want)) {
                failures.add(c.name + ":\n--- C\n" + want + "--- port\n" + got);
            }
        }
        assertEquals(Collections.emptyList(), failures);
    }

    @Test
    void writtenObjectsAreUnchanged() {
        for (Case c : writeCases()) {
            AstObject obj = input(c.name);
            String before = ChannelText.dump(obj);
            String first = writeNative(obj, c.full);
            assertEquals(before, ChannelText.dump(obj), c.name);
            assertEquals(first, writeNative(obj, c.full), c.name);
        }
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /** The number of {@code doc}, {@code doc-native} and {@code doc-asdf} rows of {@code cases.txt}. */
    private static final int DOC_CASES = 38;

    /** The number of reads of a {@code doc-reads} case. */
    private static final int DOC_READS = 3;

    /**
     * The document whose warnings differ from C's. C loads the WinMap as it reads the CmpMap's MapB
     * and warns of the Nin the WinMap left unread before the CmpMap's loader fails; the whole
     * description is read here before it is loaded, and no unread item is reported after a loader fails.
     */
    private static final String WARNINGS_DIFFER = "truncated-in-object";

    /** The document read in the ASDF encoding, which cannot yet be read. */
    private static final String ASDF_DOCUMENT = "encoding-asdf";

    /**
     * What a read of {@code chan} gives, in the form of the oracle's files: the Native dump of the
     * Object; for an error, the name of its status and then each of its messages, one to a line; or an
     * empty string for no Object.
     */
    static String outcome(YamlChan chan) {
        AstObject obj;
        try {
            obj = chan.read();
        } catch (AstException e) {
            return e.getStatusName() + "\n" + e.getMsgText() + "\n";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return obj == null ? "" : ChannelText.dump(obj);
    }

    /** The text of the one file {@code <name>.<ext>} of C's that exists. */
    private static String cOutcome(String name, String... exts) {
        List<String> found = new ArrayList<>();
        for (String ext : exts) {
            if (Files.exists(dir().resolve(name + "." + ext))) {
                found.add(text(name + "." + ext));
            }
        }
        assertEquals(1, found.size(), name);
        return found.get(0);
    }

    /** The warnings of {@code chan}, each followed by a newline, as the oracle has them. */
    private static String warnings(YamlChan chan) {
        return chan.warningTexts().stream().map(w -> w + "\n").collect(Collectors.joining());
    }

    /** The warnings C's read left, from a file there is only if it left some. */
    private static String cWarnings(String name) {
        String file = "docs/" + name + ".warnings";
        return Files.exists(dir().resolve(file)) ? text(file) : "";
    }

    private static String encoding(YamlChan chan) {
        return chan.test("YamlEncoding") ? chan.getYamlEncoding() : "unset";
    }

    private static void compare(String what, String want, String got, List<String> failures) {
        if (!got.equals(want)) {
            failures.add(what + ":\n--- C\n" + want + "--- port\n" + got);
        }
    }

    /** The document case {@code c}, in a YamlChan with YamlEncoding as its kind says. */
    private static YamlChan document(Case c) {
        YamlChan chan = new MemoryYamlChan(text("docs/" + c.name + ".yaml"));
        if ("doc-native".equals(c.kind)) {
            chan.setYamlEncoding("NATIVE");
        } else if ("doc-asdf".equals(c.kind)) {
            chan.setYamlEncoding("ASDF");
        }
        return chan;
    }

    private static List<Case> documentCases() {
        List<Case> cases = cases().stream()
                .filter(c -> c.kind.startsWith("doc") && !"doc-reads".equals(c.kind))
                .collect(Collectors.toList());
        assertEquals(DOC_CASES, cases.size());
        return cases;
    }

    @Test
    void everyWrittenDocumentReadsBackAsCReadsIt() {
        List<String> failures = new ArrayList<>();
        for (Case c : writeCases()) {
            YamlChan chan = new MemoryYamlChan(text(c.name + ".yaml"));
            String got = outcome(chan);
            compare(c.name, cOutcome(c.name, "readback.native", "readback.error"), got, failures);
            compare(c.name + " YamlEncoding", "NATIVE", encoding(chan), failures);
        }
        assertEquals(Collections.emptyList(), failures);
    }

    @Test
    void everyDocumentReadsAsCReadsIt() {
        List<String> failures = new ArrayList<>();
        for (Case c : documentCases()) {
            YamlChan chan = document(c);
            String want = cOutcome("docs/" + c.name, "readback.native", "error", "none");
            if (ASDF_DOCUMENT.equals(c.name)) {
                want = "AST__NOYAML\nastRead(YamlChan): The ASDF encoding cannot yet be read.\n";
            }
            compare(c.name, want, outcome(chan), failures);
            if (!WARNINGS_DIFFER.equals(c.name)) {
                compare(c.name + " warnings", cWarnings(c.name), warnings(chan), failures);
            }
            compare(c.name + " YamlEncoding", text("docs/" + c.name + ".encoding"), encoding(chan) + "\n", failures);
        }
        assertEquals(Collections.emptyList(), failures);
    }

    @Test
    void excludedDocumentWarningsStillDiffer() {
        Case c = documentCases().stream()
                .filter(d -> WARNINGS_DIFFER.equals(d.name))
                .findFirst()
                .get();
        YamlChan chan = document(c);
        outcome(chan);
        assertNotEquals(cWarnings(c.name), warnings(chan));
    }

    @Test
    void everyDocumentStreamReadsAsCReadsIt() {
        List<String> failures = new ArrayList<>();
        List<Case> streams =
                cases().stream().filter(c -> "doc-reads".equals(c.kind)).collect(Collectors.toList());
        assertEquals(1, streams.size());
        for (Case c : streams) {
            YamlChan chan = document(c);
            for (int n = 1; n <= DOC_READS; n++) {
                String read = c.name + ".read" + n;
                compare(read, cOutcome("docs/" + read, "readback.native", "error", "none"), outcome(chan), failures);
                compare(read + " warnings", cWarnings(read), warnings(chan), failures);
            }
            compare(c.name + " YamlEncoding", text("docs/" + c.name + ".encoding"), encoding(chan) + "\n", failures);
        }
        assertEquals(Collections.emptyList(), failures);
    }

    /** Strings that YAML would read as another type if they were not quoted keep their text. */
    @Test
    void stringsThatLookTypedKeepTheirText() throws IOException {
        String[] texts = {"1.0", "0x10", "true", "~", " 2 ", ""};
        KeyMap km = new KeyMap();
        for (int i = 0; i < texts.length; i++) {
            km.mapPut0C("k" + i, texts[i], null);
        }
        KeyMap back = (KeyMap) new MemoryYamlChan(writeNative(km, 0)).read();
        for (int i = 0; i < texts.length; i++) {
            assertEquals(texts[i], back.mapGet0C("k" + i), "k" + i);
        }
    }

    @Test
    void encodingSelectsWhatIsRead() throws IOException {
        YamlChan chan = new MemoryYamlChan("%YAML 1.1\n%TAG ! tag:starlink.ac.uk:ast/\n---\n"
                + "ZoomMap: !ZoomMap\n  Nin: 2\n  IsA: Mapping\n  Zoom: 0.5\n...\n");
        assertEquals("unset", encoding(chan));
        assertEquals(0.5, ((ZoomMap) chan.read()).getZoom());
        assertEquals("NATIVE", encoding(chan));

        chan = new MemoryYamlChan(text("docs/asdf-document.yaml"));
        chan.setYamlEncoding("NATIVE");
        assertEquals(text("docs/asdf-document.error"), outcome(chan));
        assertEquals("NATIVE", encoding(chan));
    }
}
