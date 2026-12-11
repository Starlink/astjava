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
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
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

    /** The reason the rows the STC-X reader does not yet read are pending. */
    private static final String STCX_PENDING = "STC-X reader, Task 8";

    /**
     * The {@code ivoa} rows, and the {@code rejected} rows whose documents the STC-X reader refuses,
     * that cannot be read as C reads them yet, each with the reason.
     */
    private static final Map<String, String> IVOA_PENDING = ivoaPending();

    /** The {@code ivoa} rows the library reads, but not as C does, each with the divergence. */
    private static final Map<String, String> IVOA_EXCLUDED = new TreeMap<>();

    private static Map<String, String> ivoaPending() {
        Map<String, String> m = new TreeMap<>();
        for (Row row : rows()) {
            if (row.kind == Kind.IVOA) {
                m.put(row.name, STCX_PENDING);
            }
        }
        for (String name :
                Arrays.asList("teststc-eg1-strict", "stc-long-unit", "stc-long-timescale", "stc-long-time")) {
            m.put(name, STCX_PENDING);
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
        /** The Strict attribute the row gives, or null if it does not give one. */
        Integer strict;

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
                        row.strict = Integer.valueOf(value);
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
        if (row.strict != null) {
            chan.set("Strict=" + row.strict);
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
            if (IVOA_PENDING.containsKey(row.name)) {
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

    /** The XML of the {@code ivoa} document {@code name}. */
    private static String ivoaXml(String name) {
        return read("ivoa/" + name + ".xml");
    }

    /** {@code xml} without its XML declaration, so that it can follow other text in one source. */
    private static String withoutDeclaration(String xml) {
        return xml.replaceFirst("^<\\?xml[^>]*\\?>", "");
    }

    /**
     * The texts of the warnings of {@code chan}, each followed by a newline, as a {@code .warnings} file holds them.
     */
    private static String warningLines(XmlChan chan) {
        KeyMap map = chan.warnings();
        StringBuilder sb = new StringBuilder();
        if (map != null) {
            for (int i = 1; i <= map.mapSize(); i++) {
                sb.append(map.mapGet0C("Warning_" + i)).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Reads the {@code ivoa} row {@code row} and checks it as the README says, returning the first
     * difference found, or null if the row reads as its files say.
     */
    private static String checkIvoaRow(Row row) throws IOException {
        String name = row.name;
        try {
            XmlChan chan = chanFor(row, ivoaXml(name));
            AstObject obj = chan.read();
            if (obj == null) {
                return name + ": no Object";
            }
            String got = ChannelText.dump(obj);
            String want = read("ivoa/" + name + ".native");
            if (!sameDump(got, want)) {
                return name + ": dump:\n" + got + "expected\n" + want;
            }
            String warnings = warningLines(chan);
            String wantWarnings = read("ivoa/" + name + ".warnings");
            if (!wantWarnings.equals(warnings)) {
                return name + ": warnings:\n" + warnings + "expected\n" + wantWarnings;
            }
            if (chan.read() != null) {
                return name + ": a second Object";
            }
            return null;
        } catch (AstException e) {
            return name + ": " + e.getStatusName() + " " + e.getMsgText();
        }
    }

    @Test
    void everyIvoaDocumentReadsToItsDumpAndWarnings() throws IOException {
        List<String> failures = new ArrayList<>();
        for (Row row : rowsOf(Kind.IVOA)) {
            if (IVOA_PENDING.containsKey(row.name) || IVOA_EXCLUDED.containsKey(row.name)) {
                continue;
            }
            String failure = checkIvoaRow(row);
            if (failure != null) {
                failures.add(failure);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** Each pending row has a reason and still fails, and each excluded row has a reason and a row. */
    @Test
    void pendingAndExcludedRowsAreListedWithReasons() throws IOException {
        Map<String, Row> byName = new TreeMap<>();
        for (Row row : rows()) {
            byName.put(row.name, row);
        }
        for (Map.Entry<String, String> entry : IVOA_PENDING.entrySet()) {
            String name = entry.getKey();
            assertFalse(entry.getValue().isEmpty(), name + ": no reason");
            Row row = byName.get(name);
            assertNotNull(row, name + " is not a row");
            if (row.kind == Kind.IVOA) {
                assertNotNull(checkIvoaRow(row), name + " now reads; remove it from IVOA_PENDING");
            } else {
                assertEquals(Kind.REJECTED, row.kind, name + " is in no pending kind");
                String xml = read("rejected/" + name + ".xml");
                String want = read("rejected/" + name + ".error");
                boolean same;
                try {
                    chanFor(row, xml).read();
                    same = false;
                } catch (AstException e) {
                    same = want.equals(errorText(e));
                }
                assertFalse(same, name + " now fails as C does; remove it from IVOA_PENDING");
            }
        }
        for (Map.Entry<String, String> entry : IVOA_EXCLUDED.entrySet()) {
            String name = entry.getKey();
            assertFalse(entry.getValue().isEmpty(), name + ": no reason");
            Row row = byName.get(name);
            assertNotNull(row, name + " is not a row");
            assertEquals(Kind.IVOA, row.kind, name + " is not an ivoa row");
            assertFalse(IVOA_PENDING.containsKey(name), name + " is pending and excluded");
        }
    }

    /** A Skip 1 channel reads an STC-X element and an AST one in either order, the format default following each. */
    @Test
    @Disabled(STCX_PENDING)
    void ivoaThenNativeAtSkip1ReadsBoth() throws IOException {
        String stcWant = read("ivoa/teststc-eg1.native");
        String zoom = read("zoommap.plain.xml");
        String zoomWant = read("zoommap.native");

        XmlChan chan = XmlChanReadTest.reading(ivoaXml("teststc-eg1") + "\n" + zoom);
        chan.setSkip(true);
        AstObject first = chan.read();
        assertNotNull(first);
        assertTrue(sameDump(ChannelText.dump(first), stcWant));
        assertEquals("IVOA", chan.getXmlFormat());
        AstObject second = chan.read();
        assertNotNull(second);
        assertTrue(sameDump(ChannelText.dump(second), zoomWant));
        assertEquals("NATIVE", chan.getXmlFormat());
        assertNull(chan.read());

        // One declaration at the start gives the document its prologue, which the comments of the
        // STC-X document, outside every element, need.
        chan = XmlChanReadTest.reading(
                "<?xml version=\"1.0\"?>" + zoom + "\n" + withoutDeclaration(ivoaXml("teststc-eg1")));
        chan.setSkip(true);
        first = chan.read();
        assertNotNull(first);
        assertTrue(sameDump(ChannelText.dump(first), zoomWant));
        assertEquals("NATIVE", chan.getXmlFormat());
        second = chan.read();
        assertNotNull(second);
        assertTrue(sameDump(ChannelText.dump(second), stcWant));
        assertEquals("IVOA", chan.getXmlFormat());
        assertNull(chan.read());
    }

    /** The warnings of a read are its own, not added to those of the read before. */
    @Test
    @Disabled(STCX_PENDING)
    void warningsAreClearedBetweenReads() throws IOException {
        String warnings = read("ivoa/teststc-eg1.warnings");
        assertEquals(5, CValues.lines(warnings).size());
        XmlChan chan = XmlChanReadTest.reading(ivoaXml("teststc-eg1") + "\n" + ivoaXml("teststc-eg1"));
        chan.setSkip(true);
        assertNotNull(chan.read());
        assertEquals(warnings, warningLines(chan));
        assertNotNull(chan.read());
        assertEquals(warnings, warningLines(chan));
        assertNull(chan.read());
        assertNull(chan.warnings());
    }

    /** A Strict read that fails leaves the format default as it was, and the channel reads the next document. */
    @Test
    @Disabled(STCX_PENDING)
    void aFailedStrictReadLeavesTheChannelUsable() throws IOException {
        String doc = String.join("", CValues.lines(ivoaXml("teststc-eg1")));
        List<String> lines = Arrays.asList(doc, read("zoommap.plain.xml"));
        Iterator<String> it = lines.iterator();
        XmlChan chan = new XmlChan() {
            @Override
            protected String source() {
                return it.hasNext() ? it.next() : null;
            }
        };
        chan.setSkip(true);
        chan.setStrict(true);
        String before = chan.getXmlFormat();
        AstException e = assertThrows(AstException.class, chan::read);
        assertEquals(read("rejected/teststc-eg1-strict.error"), errorText(e));
        assertEquals(before, chan.getXmlFormat());
        chan.setStrict(false);
        AstObject next = chan.read();
        assertNotNull(next);
        assertTrue(sameDump(ChannelText.dump(next), read("zoommap.native")));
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
