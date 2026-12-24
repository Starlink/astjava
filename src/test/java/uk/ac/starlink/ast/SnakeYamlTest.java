package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.snakeyaml.DumperOptions;
import uk.ac.starlink.ast.snakeyaml.LoaderOptions;
import uk.ac.starlink.ast.snakeyaml.emitter.Emitter;
import uk.ac.starlink.ast.snakeyaml.error.YAMLException;
import uk.ac.starlink.ast.snakeyaml.events.Event;
import uk.ac.starlink.ast.snakeyaml.parser.Parser;
import uk.ac.starlink.ast.snakeyaml.parser.ParserImpl;
import uk.ac.starlink.ast.snakeyaml.reader.StreamReader;
import uk.ac.starlink.ast.testsupport.Fixtures;

/** Tests of the embedded SnakeYAML against libyaml, the parser and emitter the C library uses. */
class SnakeYamlTest {

    /** The number of files {@code reemit.txt} lists. */
    private static final int FILES = 783;

    /** A resource of the tests as a path. */
    private static Path resource(String name) {
        try {
            return Paths.get(SnakeYamlTest.class.getResource("/" + name).toURI());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** The file of a {@code <set>/<file>} name of {@code reemit.txt}. */
    private static Path file(String name) {
        int slash = name.indexOf('/');
        String set = name.substring(0, slash);
        String file = name.substring(slash + 1);
        switch (set) {
            case "native":
                return resource("yamlchan_native_oracle/" + file);
            case "docs":
                return resource("yamlchan_native_oracle/docs/" + file);
            case "write":
                return resource("yamlchan_write_oracle/" + file);
            case "corpus":
                return Fixtures.root().resolve("yaml/" + file);
            case "rejected":
                return Fixtures.root().resolve("yaml/rejected/" + file);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    /** What the emitter writes for the events of {@code text}. */
    private static String reemit(String text, int indent) throws IOException {
        LoaderOptions loader = new LoaderOptions();
        loader.setCodePointLimit(Integer.MAX_VALUE);
        DumperOptions dumper = new DumperOptions();
        dumper.setAllowUnicode(false);
        // libyaml takes an indent outside 2 to 9 to be 2.
        dumper.setIndent(indent < 2 || indent > 9 ? 2 : indent);
        StringWriter out = new StringWriter();
        Emitter emitter = new Emitter(out, dumper);
        Parser parser = new ParserImpl(new StreamReader(new StringReader(text)), loader);
        Event event;
        do {
            event = parser.getEvent();
            emitter.emit(event);
        } while (!event.is(Event.ID.StreamEnd));
        return out.toString();
    }

    private static String reemitted(String text) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (int indent = 1; indent <= 10; indent++) {
            digest.update(reemit(text, indent).getBytes(StandardCharsets.UTF_8));
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    @Test
    void everyFileIsEmittedAsLibyamlEmitsIt() throws Exception {
        List<String> lines = Files.readAllLines(resource("yamlchan_libyaml/reemit.txt"), StandardCharsets.UTF_8);
        assertEquals(FILES, lines.size());
        List<String> problems = new ArrayList<>();
        for (String line : lines) {
            int space = line.indexOf(' ');
            String name = line.substring(space + 1);
            String text = new String(Files.readAllBytes(file(name)), StandardCharsets.UTF_8);
            String got;
            try {
                got = reemitted(text);
            } catch (YAMLException e) {
                got = "refused";
            }
            if (!got.equals(line.substring(0, space))) {
                problems.add(name + ": " + got);
            }
        }
        assertEquals(Collections.emptyList(), problems);
    }

    /** A class outside the package could clash with an application's own SnakeYAML. */
    @Test
    void everyClassIsInThePackage() throws Exception {
        Path root = Paths.get(AstObject.class
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());
        assertTrue(Files.isDirectory(root), root + " is not a directory of classes");
        try (Stream<Path> files = Files.walk(root)) {
            List<String> classes = files.map(f -> root.relativize(f).toString().replace('\\', '/'))
                    .filter(n -> n.endsWith(".class"))
                    .collect(Collectors.toList());
            assertTrue(classes.contains("uk/ac/starlink/ast/snakeyaml/emitter/Emitter.class"));
            assertEquals(
                    Collections.emptyList(),
                    classes.stream()
                            .filter(n -> !n.startsWith("uk/ac/starlink/ast/"))
                            .collect(Collectors.toList()));
        }
    }

    @Test
    void theLicenceIsInTheJar() throws IOException {
        try (InputStream in = AstObject.class.getResourceAsStream("/META-INF/licenses/snakeyaml/LICENSE")) {
            byte[] bytes = new byte[1 << 16];
            int n = 0;
            for (int k = in.read(bytes); k > 0; k = in.read(bytes, n, bytes.length - n)) {
                n += k;
            }
            String text = new String(bytes, 0, n, StandardCharsets.UTF_8);
            assertTrue(text.contains("Apache License"));
            assertTrue(text.contains("Version 2.0"));
        }
    }

    /** The code point limit SnakeYAML sets by default is one the reader of documents must lift. */
    @Test
    void theDefaultCodePointLimitRefusesALongDocument() {
        StringBuilder text = new StringBuilder();
        while (text.length() < 3_200_000) {
            text.append("- 0123456789\n");
        }
        Parser parser = new ParserImpl(new StreamReader(new StringReader(text.toString())), new LoaderOptions());
        assertThrows(YAMLException.class, () -> countEvents(parser));
    }

    private static int countEvents(Parser parser) {
        int n = 1;
        while (!parser.getEvent().is(Event.ID.StreamEnd)) {
            n++;
        }
        return n;
    }
}
