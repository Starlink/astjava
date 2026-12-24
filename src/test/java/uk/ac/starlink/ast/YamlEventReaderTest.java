package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Tests of {@link YamlEventReader}, translated from Rust's {@code yamlchan/events.rs}. */
class YamlEventReaderTest {

    private static final List<String> HEADER = Arrays.asList(
            "#ASDF 1.0.0",
            "#ASDF_STANDARD 1.5.0",
            "%YAML 1.1",
            "%TAG ! tag:stsci.edu:asdf/",
            "--- !core/asdf-1.1.0",
            "a: &x [1, 2]",
            "b: *x",
            "...");

    private static final List<String> HEADER_EVENTS = Arrays.asList(
            "STREAM_START",
            "DOCUMENT_START",
            "MAPPING_START !<tag:stsci.edu:asdf/core/asdf-1.1.0>",
            "SCALAR 'a'",
            "SEQUENCE_START &x",
            "SCALAR '1'",
            "SCALAR '2'",
            "SEQUENCE_END",
            "SCALAR 'b'",
            "ALIAS &x",
            "MAPPING_END",
            "DOCUMENT_END",
            "STREAM_END");

    /** A source of lines that counts the times it is asked for one. */
    private static final class Source implements NativeStream.LineSource {
        private final List<String> lines;
        int calls;

        Source(List<String> lines) {
            this.lines = lines;
        }

        @Override
        public String next() {
            calls++;
            return calls <= lines.size() ? lines.get(calls - 1) : null;
        }
    }

    private static String text(YamlEvent e) {
        return e.kind
                + (e.anchor == null ? "" : " &" + e.anchor)
                + (e.tag == null ? "" : " !<" + e.tag + ">")
                + (e.value == null ? "" : " '" + e.value + "'")
                + (e.quoted ? " quoted" : "");
    }

    private static List<YamlEvent> events(YamlEventReader reader) throws IOException {
        List<YamlEvent> events = new ArrayList<>();
        do {
            events.add(reader.next());
        } while (events.get(events.size() - 1).kind != YamlEvent.Kind.STREAM_END);
        return events;
    }

    private static List<String> eventsOf(List<String> lines) throws IOException {
        return events(new YamlEventReader(new Source(lines), false)).stream()
                .map(YamlEventReaderTest::text)
                .collect(Collectors.toList());
    }

    @Test
    void eventsOfASmallDocument() throws IOException {
        assertEquals(HEADER_EVENTS, eventsOf(HEADER));
        List<YamlEvent> events = events(new YamlEventReader(new Source(HEADER), false));
        assertEquals("YAML_STREAM_START_EVENT", events.get(0).cName());
        assertEquals("YAML_MAPPING_START_EVENT", events.get(2).cName());
        assertEquals("YAML_SCALAR_EVENT", events.get(3).cName());
        assertEquals("YAML_SEQUENCE_START_EVENT", events.get(4).cName());
        assertEquals("YAML_ALIAS_EVENT", events.get(9).cName());
    }

    @Test
    void quotedScalarsAreMarked() throws IOException {
        List<String> events = eventsOf(Arrays.asList("- 'a'", "- \"b\"", "- c", "- |", "  d"));
        assertEquals(
                Arrays.asList("SCALAR 'a' quoted", "SCALAR 'b' quoted", "SCALAR 'c'", "SCALAR 'd\n'"),
                events.stream().filter(e -> e.startsWith("SCALAR")).collect(Collectors.toList()));
    }

    @Test
    void anchorsAreNamedAsWritten() throws IOException {
        List<String> lines = Arrays.asList(
                "\uFEFF# A comment \u00e9\u00fc with & and * in it",
                "--- !<tag:x.org:top>",
                "a: &s1 plain",
                "b: &q_2 'quoted ''x'' \u00e9 &no'",
                "c: !t1 &afterTag [1, 2]",
                "d: &beforeTag !t2 {k: v}",
                "e: !<tag:x.org:y,2000:z&w> # a comment \u00fc &no",
                "  &across",
                "  - 1",
                "f: |",
                "  block \u00e9 \u00fc",
                "  &not_an_anchor",
                "g: &blk",
                "  k: v",
                "&kk h: [*s1, &inflow x, *inflow, !t3 &tagged_in_flow y]",
                "i: \"dq \\u00e9 & \\t\"",
                "j: &s1 redefined",
                "k: *s1",
                "l: *afterTag",
                "m: &empty",
                "n: *empty");
        List<String> anchors = events(new YamlEventReader(new Source(lines), false)).stream()
                .filter(e -> e.anchor != null)
                .map(e -> e.kind + " " + e.anchor)
                .collect(Collectors.toList());
        assertEquals(
                Arrays.asList(
                        "SCALAR s1",
                        "SCALAR q_2",
                        "SEQUENCE_START afterTag",
                        "MAPPING_START beforeTag",
                        "SEQUENCE_START across",
                        "MAPPING_START blk",
                        "SCALAR kk",
                        "ALIAS s1",
                        "SCALAR inflow",
                        "ALIAS inflow",
                        "SCALAR tagged_in_flow",
                        "SCALAR s1",
                        "ALIAS s1",
                        "ALIAS afterTag",
                        "SCALAR empty",
                        "ALIAS empty"),
                anchors);
    }

    @Test
    void eventsPastTheEndAreInternalErrors() throws IOException {
        YamlEventReader reader = new YamlEventReader(new Source(HEADER), false);
        events(reader);
        for (int i = 0; i < 2; i++) {
            assertEquals(
                    AstException.AST__INTER,
                    assertThrows(AstException.class, reader::next).getStatus());
        }
    }

    /** What follows a document, such as the binary blocks of an ASDF file, is not read. */
    @Test
    void theSourceIsReadLazily() throws IOException {
        List<String> lines = new ArrayList<>(HEADER);
        lines.add("---");
        for (int i = 0; i < 100; i++) {
            lines.add("k" + i + ": " + i);
        }
        Source source = new Source(lines);
        YamlEventReader reader = new YamlEventReader(source, false);
        assertEquals(0, source.calls);
        while (reader.next().kind != YamlEvent.Kind.MAPPING_END) {
            assertTrue(source.calls < 12, "read " + source.calls + " lines");
        }
        assertTrue(source.calls < 12, "read " + source.calls + " lines");
    }

    @Test
    void theSourceIsAskedForItsEndOnce() throws IOException {
        Source source = new Source(HEADER);
        YamlEventReader reader = new YamlEventReader(source, false);
        events(reader);
        assertThrows(AstException.class, reader::next);
        assertEquals(HEADER.size() + 1, source.calls);
    }

    @Test
    void tagsAreResolved() throws IOException {
        List<YamlEvent> events = events(new YamlEventReader(
                new Source(Arrays.asList("- !<tag:example.org:x> a", "- !!str b", "- ! c", "- !foo d", "- e")), false));
        assertEquals(
                Arrays.asList("tag:example.org:x", "tag:yaml.org,2002:str", "!", "!foo", null),
                events.stream()
                        .filter(e -> e.kind == YamlEvent.Kind.SCALAR)
                        .map(e -> e.tag)
                        .collect(Collectors.toList()));
    }

    @Test
    void emptyLinesAreDropped() throws IOException {
        assertTrue(eventsOf(Arrays.asList("a: |", "  x", "", "  y", "")).contains("SCALAR 'x\ny\n'"));
    }

    @Test
    void crlfAndByteOrderMark() throws IOException {
        List<String> bom = new ArrayList<>(HEADER);
        bom.set(0, "\uFEFF" + bom.get(0));
        assertEquals(HEADER_EVENTS, eventsOf(bom));
        assertEquals(HEADER_EVENTS, eventsOf(HEADER.stream().map(l -> l + "\r").collect(Collectors.toList())));
    }

    @Test
    void aParseErrorIsLyaml() {
        AstException e = assertThrows(AstException.class, () -> eventsOf(Arrays.asList("a: [1, 2", "b: 3")));
        assertEquals(AstException.AST__LYAML, e.getStatus());
        assertTrue(e.getMsgText().startsWith("astRead(YamlChan): SnakeYAML parse error:\n"), e.getMsgText());
        assertTrue(e.getMsgText().contains("line 2"), e.getMsgText());
    }

    @Test
    void aControlCharacterIsLyaml() {
        AstException e = assertThrows(AstException.class, () -> eventsOf(Arrays.asList("a: b\u0001c")));
        assertEquals(AstException.AST__LYAML, e.getStatus());
        assertTrue(e.getMsgText().contains("0x1"), e.getMsgText());
    }

    @Test
    void nothingIsReadAfterAnError() {
        Source source = new Source(Arrays.asList("a: b\u0001c", "d: e"));
        YamlEventReader reader = new YamlEventReader(source, false);
        assertThrows(AstException.class, () -> events(reader));
        int calls = source.calls;
        assertEquals(
                AstException.AST__INTER,
                assertThrows(AstException.class, reader::next).getStatus());
        assertEquals(calls, source.calls);
    }

    @Test
    void aSourceFailureIsPassedOnUnchanged() {
        IOException failure = new IOException("the connection is lost");
        int[] calls = {0};
        YamlEventReader reader = new YamlEventReader(
                () -> {
                    if (++calls[0] == 5) {
                        throw failure;
                    }
                    return "k" + calls[0] + ": 1";
                },
                false);
        assertSame(failure, assertThrows(IOException.class, () -> events(reader)));
    }

    @Test
    void aDocumentLongerThanSnakeYamlsLimitIsRead() throws IOException {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            lines.add("- 0123456789012345678901234567890123456789");
        }
        // The events of the stream, the document, the sequence and its elements.
        assertEquals(
                100_006, events(new YamlEventReader(new Source(lines), false)).size());
    }

    @Test
    // The constructor that takes a Charset is Java 10's, and standard output is not the test's to close.
    @SuppressWarnings({"JdkObsolete", "PMD.CloseResource"})
    void verboseReadEchoesEachLine() throws IOException {
        PrintStream out = System.out;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream captured = new PrintStream(bytes, true, StandardCharsets.UTF_8.name())) {
            System.setOut(captured);
            events(new YamlEventReader(new Source(Arrays.asList("a: 1", "", "b: 2")), true));
        } finally {
            System.setOut(out);
        }
        assertEquals(
                "a: 1\nb: 2\n",
                new String(bytes.toByteArray(), StandardCharsets.UTF_8).replace(System.lineSeparator(), "\n"));
    }
}
