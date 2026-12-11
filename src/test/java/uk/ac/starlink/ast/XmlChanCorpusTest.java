package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.NativeClasses;

/**
 * The XML corpus, {@code ast_tester/fixtures/xml/} indexed by its {@code corpus.txt}, whose layout
 * the directory's {@code README.md} describes: each document read through an XmlChan and compared
 * with its expectation files, and each Object written through an XmlChan and compared with its
 * {@code .xml} files (Rust {@code tests/test_xmlchan_corpus.rs}).
 *
 * <ul>
 *   <li>Every row has its files and every file its row.
 *   <li>Each {@code .xml} file of an object row, read through a default XmlChan, gives an Object
 *       whose dump through a default Channel is the row's {@code .native} file, every byte equal
 *       but numbers, which may differ by 4 units in the last place.
 *   <li>Each rejected document fails with the status and message of its {@code .error} file,
 *       compared exactly.
 *   <li>Each wrapped document gives its {@code n} Objects in turn, each dumped as its {@code
 *       .<k>.native} file, and then no Object.
 *   <li>The Object of each object row's {@code .native} file, written through an XmlChan in each
 *       setting of the README, gives the row's {@code .<setting>.xml} file, every byte equal but
 *       numbers, which may differ by 4 units in the last place (in XML a number is inside a token
 *       such as {@code value="0.5"/>}, so in effect every byte is compared); and what is written
 *       reads back to the Object. C writes the unset {@code RefCnt} and {@code Nobj} of the Object
 *       part at Full 1, the counts of the C process that wrote the file, which Java never writes,
 *       so their lines are dropped from each {@code .full1.xml} file before it is compared, as
 *       {@code FixtureFullDumpOracleTest} drops them from C's Native dumps.
 * </ul>
 *
 * <p>An object row whose Object needs a class the library does not have is listed in {@code
 * deferred/xml-corpus.txt}, and {@link #theDeferredRowsStillFail} checks that it still fails for
 * that reason; its Object cannot be read from its {@code .native} file to be written either.
 *
 * <p>C ancestor: {@code ast_tester/check_xml_corpus.c}, which checks the C library against the
 * same files.
 */
class XmlChanCorpusTest {

    /** The units in the last place by which a number of a dump may differ from C's. */
    private static final long MAX_ULPS = 4;

    /** The settings each Object is written in: the names its {@code .xml} files carry. */
    private static final List<String> SETTINGS =
            Arrays.asList("plain", "indent", "quoted", "full0", "full1", "len60", "len60-indent", "prefix");

    /** The starts of the lines of the live process counts C writes at Full 1. */
    private static final List<String> LIVE_COUNTS =
            Arrays.asList("<_attribute name=\"RefCnt\" ", "<_attribute name=\"Nobj\" ");

    /** The rows that cannot be read yet, each with the reason. */
    private static final Map<String, String> DEFERRED = Deferred.load("xml-corpus");

    /** The rejected rows whose documents the STC-X reader refuses, which is not yet ported, each with the reason. */
    private static final Map<String, String> PENDING_REJECTED = pendingRejected();

    private static Map<String, String> pendingRejected() {
        Map<String, String> m = new TreeMap<>();
        for (String name :
                Arrays.asList("teststc-eg1-strict", "stc-long-unit", "stc-long-timescale", "stc-long-time")) {
            m.put(name, "STC-X reader, Task 8");
        }
        return m;
    }

    /** What a row of {@code corpus.txt} is. */
    enum Kind {
        OBJECT,
        REJECTED,
        WRAPPED,
        IVOA
    }

    /** One row of {@code corpus.txt}. */
    static final class Row {
        final String name;
        Kind kind;
        boolean skip;
        boolean strict;
        String format;
        int n;

        Row(String name) {
            this.name = name;
        }
    }

    /** The corpus directory. */
    private static Path dir() {
        return Fixtures.root().resolve("xml");
    }

    /** The text of the corpus file {@code rel}. */
    private static String read(String rel) {
        return Fixtures.read("xml/" + rel);
    }

    /** The rows of {@code corpus.txt}, in order. */
    static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (String line : CValues.lines(read("corpus.txt"))) {
            int hash = line.indexOf('#');
            String[] fields = CValues.splitWhitespace(hash < 0 ? line : line.substring(0, hash));
            if (fields.length == 0) {
                continue;
            }
            Row row = new Row(fields[0]);
            for (int i = 1; i < fields.length; i++) {
                int eq = fields[i].indexOf('=');
                assertTrue(eq > 0, row.name + ": field " + fields[i]);
                String key = fields[i].substring(0, eq);
                String value = fields[i].substring(eq + 1);
                switch (key) {
                    case "kind":
                        row.kind = Kind.valueOf(value.toUpperCase(Locale.ROOT));
                        break;
                    case "skip":
                        row.skip = "1".equals(value);
                        break;
                    case "strict":
                        row.strict = "1".equals(value);
                        break;
                    case "format":
                        row.format = value;
                        break;
                    case "n":
                        row.n = Integer.parseInt(value);
                        break;
                    default:
                        throw new IllegalStateException(row.name + ": field " + fields[i]);
                }
            }
            assertNotNull(row.kind, row.name + ": no kind");
            rows.add(row);
        }
        return rows;
    }

    /** The rows of one kind. */
    private static List<Row> rowsOf(Kind kind) {
        List<Row> out = new ArrayList<>();
        for (Row r : rows()) {
            if (r.kind == kind) {
                out.add(r);
            }
        }
        assertFalse(out.isEmpty(), "no " + kind + " rows");
        return out;
    }

    /** An XmlChan reading {@code text} with the Skip and XmlFormat of {@code row}. */
    private static XmlChan chanFor(Row row, String text) {
        XmlChan chan = XmlChanReadTest.reading(text);
        chan.setSkip(row.skip);
        if (row.strict) {
            chan.set("Strict=1");
        }
        if (row.format != null) {
            chan.setXmlFormat(row.format);
        }
        return chan;
    }

    /**
     * The status name and the first message of {@code e}, each followed by a newline, as a
     * rejected row's {@code .error} file holds them.
     */
    static String errorText(AstException e) {
        String msg = e.getMsgText();
        int nl = msg.indexOf('\n');
        return AstException.statusName(e.getStatus()) + "\n" + (nl < 0 ? msg : msg.substring(0, nl)) + "\n";
    }

    /** The names of the files in {@code d}, other than directories. */
    private static Set<String> fileNames(Path d) {
        try (Stream<Path> s = Files.list(d)) {
            Set<String> out = new TreeSet<>();
            s.filter(Files::isRegularFile).forEach(p -> out.add(p.getFileName().toString()));
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Whether {@code got}, a dump, is the expected dump {@code want}, but for numbers within {@link #MAX_ULPS}. */
    private static boolean sameDump(String got, String want) {
        return CValues.nativeStringsEquivalent(got, want, MAX_ULPS);
    }

    /** Sets the attributes the README gives {@code setting} on {@code chan}. */
    private static void configure(XmlChan chan, String setting) {
        switch (setting) {
            case "plain":
                break;
            case "indent":
                chan.set("Indent=1,Comment=1");
                break;
            case "quoted":
                chan.set("XmlFormat=quoted,Indent=1,Comment=1");
                break;
            case "full0":
                chan.set("Indent=1,Comment=1,Full=0");
                break;
            case "full1":
                chan.set("Indent=1,Comment=1,Full=1");
                break;
            case "len60":
                chan.set("XmlLength=60");
                break;
            case "len60-indent":
                chan.set("Indent=1,XmlLength=60");
                break;
            case "prefix":
                chan.set("XmlPrefix=ast,Indent=1");
                break;
            default:
                throw new IllegalStateException("no setting " + setting);
        }
    }

    /** Whether a line of a {@code .full1.xml} file is one of C's live process counts. */
    private static boolean isLiveCount(String line) {
        String t = line.trim();
        for (String start : LIVE_COUNTS) {
            if (t.startsWith(start)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The text of {@code <name>.<setting>.xml} that what Java writes is compared with: the file
     * itself, without the lines of the live counts for {@code full1}.
     */
    private static String expectedXml(String name, String setting) {
        String text = read(name + "." + setting + ".xml");
        if (!"full1".equals(setting)) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        for (String line : CValues.lines(text)) {
            if (!isLiveCount(line)) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /** The object rows that are not deferred. */
    private static List<Row> writableRows() {
        List<Row> out = new ArrayList<>();
        for (Row row : rowsOf(Kind.OBJECT)) {
            if (!DEFERRED.containsKey(row.name)) {
                out.add(row);
            }
        }
        return out;
    }

    @Test
    void everyRowHasItsFilesAndEveryFileItsRow() {
        Set<String> top = new TreeSet<>(Arrays.asList("corpus.txt", "README.md"));
        Set<String> rejected = new TreeSet<>();
        Set<String> wrapped = new TreeSet<>();
        Set<String> ivoa = new TreeSet<>();
        List<Row> rows = rows();
        Set<String> names = new TreeSet<>();
        for (Row row : rows) {
            assertTrue(names.add(row.name), row.name + " is not unique");
            switch (row.kind) {
                case OBJECT:
                    top.add(row.name + ".native");
                    for (String setting : SETTINGS) {
                        top.add(row.name + "." + setting + ".xml");
                    }
                    break;
                case REJECTED:
                    rejected.add(row.name + ".xml");
                    rejected.add(row.name + ".error");
                    break;
                case WRAPPED:
                    assertTrue(row.n > 0, row.name + ": no n");
                    wrapped.add(row.name + ".xml");
                    for (int k = 1; k <= row.n; k++) {
                        wrapped.add(row.name + "." + k + ".native");
                    }
                    break;
                case IVOA:
                    ivoa.add(row.name + ".xml");
                    ivoa.add(row.name + ".native");
                    ivoa.add(row.name + ".warnings");
                    break;
                default:
                    throw new IllegalStateException(row.name + ": kind " + row.kind);
            }
        }
        assertEquals(top, fileNames(dir()));
        assertEquals(rejected, fileNames(dir().resolve("rejected")));
        assertEquals(wrapped, fileNames(dir().resolve("wrapped")));
        assertEquals(ivoa, fileNames(dir().resolve("ivoa")));
    }

    @Test
    void everyXmlFileReadsBackToItsNativeDump() throws IOException {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (Row row : rowsOf(Kind.OBJECT)) {
            if (DEFERRED.containsKey(row.name)) {
                continue;
            }
            String want = read(row.name + ".native");
            for (String setting : SETTINGS) {
                String file = row.name + "." + setting + ".xml";
                try {
                    AstObject obj = XmlChanReadTest.reading(read(file)).read();
                    if (obj == null) {
                        failures.add(file + ": no Object");
                        continue;
                    }
                    String got = ChannelText.dump(obj);
                    if (!sameDump(got, want)) {
                        failures.add(file + ":\n" + got + "expected\n" + want);
                    }
                } catch (AstException e) {
                    failures.add(file + ": " + e.getStatusName() + " " + e.getMsgText());
                }
                checked++;
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertEquals(14 * SETTINGS.size(), checked);
    }

    @Test
    void everyRejectedDocumentFailsAsCFails() {
        List<Row> rows = rowsOf(Kind.REJECTED);
        assertEquals(22, rows.size());
        for (Row row : rows) {
            if (PENDING_REJECTED.containsKey(row.name)) {
                continue;
            }
            String xml = read("rejected/" + row.name + ".xml");
            String want = read("rejected/" + row.name + ".error");
            AstException e =
                    assertThrows(AstException.class, () -> chanFor(row, xml).read(), row.name);
            assertEquals(want, errorText(e), row.name);
        }
    }

    @Test
    void everyWrappedDocumentReadsInTurn() throws IOException {
        List<Row> rows = rowsOf(Kind.WRAPPED);
        assertEquals(2, rows.size());
        for (Row row : rows) {
            XmlChan chan = chanFor(row, read("wrapped/" + row.name + ".xml"));
            for (int k = 1; k <= row.n; k++) {
                String file = "wrapped/" + row.name + "." + k + ".native";
                AstObject obj = chan.read();
                assertNotNull(obj, file);
                String got = ChannelText.dump(obj);
                String want = read(file);
                assertTrue(sameDump(got, want), file + ":\n" + got + "expected\n" + want);
            }
            assertNull(chan.read(), row.name + ": an Object past the last");
        }
    }

    @Test
    void everyObjectWritesAsItsXmlFiles() throws IOException {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (Row row : writableRows()) {
            AstObject obj = XmlChanWriteTest.nativeObject(row.name);
            for (String setting : SETTINGS) {
                String file = row.name + "." + setting + ".xml";
                String got = XmlChanWriteTest.writeXml(obj, c -> configure(c, setting));
                String want = expectedXml(row.name, setting);
                if (!sameDump(got, want)) {
                    failures.add(file + ":\n" + got + "expected\n" + want);
                }
                checked++;
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertEquals(14 * SETTINGS.size(), checked);
    }

    @Test
    void full1FilesHoldTheLiveCountsTheComparisonDrops() {
        for (Row row : rowsOf(Kind.OBJECT)) {
            for (String setting : SETTINGS) {
                String file = row.name + "." + setting + ".xml";
                List<String> lines = CValues.lines(read(file));
                for (String start : LIVE_COUNTS) {
                    boolean held = false;
                    for (String line : lines) {
                        held |= line.trim().startsWith(start);
                    }
                    assertEquals("full1".equals(setting), held, file + ": " + start);
                }
            }
        }
    }

    @Test
    void everyWrittenXmlReadsBackToTheObject() throws IOException {
        for (Row row : writableRows()) {
            String want = read(row.name + ".native");
            AstObject obj = XmlChanWriteTest.nativeObject(row.name);
            for (String setting : SETTINGS) {
                String what = row.name + "." + setting + ": Java's text";
                String xml = XmlChanWriteTest.writeXml(obj, c -> configure(c, setting));
                AstObject back = XmlChanReadTest.reading(xml).read();
                assertNotNull(back, what);
                String got = ChannelText.dump(back);
                assertTrue(sameDump(got, want), what + ":\n" + got + "expected\n" + want);
            }
        }
    }

    /**
     * Each row of {@code deferred/xml-corpus.txt} is an object row whose every document still fails
     * to read, for the reason the list gives: the classes its Object needs that the library does
     * not have.
     */
    @Test
    void theDeferredRowsStillFail() {
        assertFalse(DEFERRED.isEmpty());
        Set<String> objects = new TreeSet<>();
        for (Row row : rowsOf(Kind.OBJECT)) {
            objects.add(row.name);
        }
        for (Map.Entry<String, String> entry : DEFERRED.entrySet()) {
            String name = entry.getKey();
            assertTrue(objects.contains(name), name + " is not an object row");
            String needs = NativeClasses.needs(read(name + ".native"));
            assertNull(Deferred.reasonProblem(entry.getValue(), needs), name);
            assertNotNull(needs, name);
            String first = needs.substring("needs ".length()).split(", ", -1)[0];
            for (String setting : SETTINGS) {
                String file = name + "." + setting + ".xml";
                AstException e = assertThrows(
                        AstException.class,
                        () -> XmlChanReadTest.reading(read(file)).read(),
                        file);
                assertEquals(AstException.AST__LDERR, e.getStatus(), file + ": " + e.getMsgText());
                assertEquals("unknown AST class: " + first, e.getMsgText(), file);
            }
        }
    }
}
