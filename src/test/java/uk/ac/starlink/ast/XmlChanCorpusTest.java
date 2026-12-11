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
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.NativeClasses;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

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

    /**
     * The {@code ivoa} rows, and the {@code rejected} rows whose documents the STC-X reader refuses,
     * that cannot be read as C reads them yet, each with the reason. Every reader is ported, so it
     * is empty.
     */
    private static final Map<String, String> IVOA_PENDING = new TreeMap<>();

    /** The {@code ivoa} rows whose documents use the prefix {@code reg} without declaring it. */
    private static final List<String> UNBOUND_REG_ROWS =
            Arrays.asList("teststc-eg6", "teststc-eg7", "teststc-eg8", "teststc-eg9", "teststc-eg10");

    /** Why the rows of {@link #UNBOUND_REG_ROWS} are excluded. */
    private static final String UNBOUND_REG = "uses the prefix reg without declaring it, which Namespaces in XML 1.0 "
            + "section 5 forbids and the reader refuses with AST__XMLNM (docs/c-library-bugs.md, "
            + "std-unbound-prefix); undeclaredRegRowsAreRefusedAndReadWithTheDeclaration reads the document "
            + "with reg declared";

    /** The {@code ivoa} rows the library reads, but not as C does, each with the divergence. */
    private static final Map<String, String> IVOA_EXCLUDED = ivoaExcluded();

    private static Map<String, String> ivoaExcluded() {
        Map<String, String> m = new TreeMap<>();
        for (String name : UNBOUND_REG_ROWS) {
            m.put(name, UNBOUND_REG);
        }
        return m;
    }

    /**
     * The lines of an {@code ivoa} dump that lie on a Box corner, whose values the library computes
     * as C does through a step that amplifies the rounding of elementary functions, so that they
     * differ from C's capture by more than libm rounding: the name of each row, its lines (1-based)
     * and the relative tolerance held to (Rust {@code tests/test_xmlchan_corpus.rs} {@code
     * XML_IVOA_CORNER_LICENSED}, whose eg4 lines and tolerance these are).
     *
     * <p>A Box corner is found by offsetting from the centre along each axis by the geodesic
     * half-length (C's {@code GeoCorner}, box.c:817), the direction taken from a probe point 1e-4 of
     * the half-length away; for these small Boxes the SkyFrame offset makes the probe a rotation
     * axis, the normalised cross product of two nearly equal unit vectors, so a last-bit difference
     * in a sine or cosine moves the corner by up to about 1e-12 rad. Java's elementary functions
     * are not those of the C library's libm. The C library at 25a8d20c built with {@code
     * -ffp-contract=off} on macOS aarch64 reproduces the capture exactly but for eg4's corners, and
     * built with fused multiply-add contraction, a last-bit change of the arithmetic alone, it moves
     * these lines by as much as Java does or more (up to 1.1e-12 relative). eg5 and jniast-m81kpno
     * (the same document) hold the corner of the uncertainty Box of the observation's sky Box (lines
     * 210 and 211) and the corners of the three Boxes of its AstroCoords (lines 322-323, 364-365 and
     * 399-400); on Java 8 for Linux x86-64 the elementary functions round otherwise than on later
     * runtimes and move all four corners, by up to 9.3e-13 relative, while on macOS aarch64 only the
     * first differs from C. 1e-11 keeps a margin over these bounds and stays far below the 1e-6 a
     * missing or extra step would show.
     */
    private static final Map<String, Licence> IVOA_CORNER_LICENSED = cornerLicensed();

    /** Lines of a dump held to a relative tolerance wider than libm rounding. */
    static final class Licence {
        final int[] lines;
        final double rtol;

        Licence(int[] lines, double rtol) {
            this.lines = lines.clone();
            this.rtol = rtol;
        }

        boolean names(int line) {
            for (int l : lines) {
                if (l == line) {
                    return true;
                }
            }
            return false;
        }
    }

    private static Map<String, Licence> cornerLicensed() {
        Map<String, Licence> m = new TreeMap<>();
        m.put("teststc-eg4", new Licence(new int[] {264, 265, 299, 300, 334, 335}, 1.0e-11));
        m.put("teststc-eg5", new Licence(new int[] {210, 211, 322, 323, 364, 365, 399, 400}, 1.0e-11));
        m.put("jniast-m81kpno", new Licence(new int[] {210, 211, 322, 323, 364, 365, 399, 400}, 1.0e-11));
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
     * Whether {@code got}, the dump of the Object of the {@code ivoa} row {@code name}, is its
     * {@code .native} text {@code want}: the same lines, each with its numbers within libm rounding
     * ({@link CValues#withinLibmRounding}) of C's, as Rust compares them off the platform the corpus
     * was captured on, or within the tolerance {@link #IVOA_CORNER_LICENSED} gives the line.
     */
    private static boolean ivoaDumpMatches(String name, String got, String want) {
        return ivoaLinesBeyondLibmRounding(name, got, want, true) == 0;
    }

    /**
     * The number of lines of {@code got} that are not within libm rounding of those of {@code want},
     * counting a line the licence of {@code name} names as matching when {@code licensed} is set and
     * it is within the licence's tolerance; -1 if the texts do not have the same lines.
     */
    private static int ivoaLinesBeyondLibmRounding(String name, String got, String want, boolean licensed) {
        if (got.endsWith("\n") != want.endsWith("\n")) {
            return -1;
        }
        List<String> g = CValues.lines(got);
        List<String> w = CValues.lines(want);
        if (g.size() != w.size()) {
            return -1;
        }
        Licence licence = IVOA_CORNER_LICENSED.get(name);
        int beyond = 0;
        for (int i = 0; i < g.size(); i++) {
            String gl = g.get(i);
            String wl = w.get(i);
            if (CValues.nativeStringsWithinLibmRounding(gl, wl)) {
                continue;
            }
            if (licensed
                    && licence != null
                    && licence.names(i + 1)
                    && CValues.nativeStringsWithinRelative(gl, wl, licence.rtol)) {
                continue;
            }
            beyond++;
        }
        return beyond;
    }

    /**
     * Reads the {@code ivoa} row {@code row} and checks it as the README says, returning the first
     * difference found, or null if the row reads as its files say.
     */
    private static String checkIvoaRow(Row row) throws IOException {
        return checkIvoaRow(row, ivoaXml(row.name));
    }

    /**
     * Reads {@code xml} with the settings of the {@code ivoa} row {@code row} and checks it against
     * the row's files, returning the first difference found, or null if it reads as they say.
     */
    private static String checkIvoaRow(Row row, String xml) throws IOException {
        String name = row.name;
        try {
            XmlChan chan = chanFor(row, xml);
            AstObject obj = chan.read();
            if (obj == null) {
                return name + ": no Object";
            }
            String got = ChannelText.dump(obj);
            String want = read("ivoa/" + name + ".native");
            if (!ivoaDumpMatches(name, got, want)) {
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

    /**
     * The dumps of the Objects of the {@code ivoa} documents, each written through a Channel and
     * read back by the C library ({@code probes/stcx_roundtrip_probe.c}), by document path.
     */
    private static final Map<String, String> ROUND_TRIP_PROBE = ProbeOutput.load("stcx_roundtrip_probe");

    /** The comment of an AstroCoords Region entry that C's Stc {@code Load} stores (stc.c {@code regcom}). */
    private static final Pattern STC_REGION_COMMENT =
            Pattern.compile("\\s*Com[0-9]+ = \"AstroCoords [a-z ]+ region\" \t# Item comment");

    /**
     * Whether {@code got}, the dump of the Object of the {@code ivoa} row {@code name} written
     * through a Channel and read back, is C's ({@code want}): the same lines, each with its numbers
     * within libm rounding of C's, or within the tolerance {@link #IVOA_CORNER_LICENSED} gives the
     * line of the row's {@code .native} text it stands for. Reading an Stc back adds a {@code Com}
     * line to an AstroCoords KeyMap for each Region in it, so a line of {@code got} stands for the
     * line of the {@code .native} text that many lines before it.
     */
    private static boolean roundTripMatches(String name, String got, String want) {
        List<String> g = CValues.lines(got);
        List<String> w = CValues.lines(want);
        if (g.size() != w.size()) {
            return false;
        }
        Licence licence = IVOA_CORNER_LICENSED.get(name);
        int added = 0;
        for (int i = 0; i < g.size(); i++) {
            String gl = g.get(i);
            String wl = w.get(i);
            if (STC_REGION_COMMENT.matcher(wl).matches()) {
                added++;
            }
            boolean licensed = licence != null
                    && licence.names(i + 1 - added)
                    && CValues.nativeStringsWithinRelative(gl, wl, licence.rtol);
            if (!licensed && !CValues.nativeStringsWithinLibmRounding(gl, wl)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The Object of each {@code ivoa} row, written through a default Channel and read back, dumps
     * as the C library's does ({@code probes/stcx_roundtrip_probe.c}). That is not the row's
     * {@code .native} text: reading an Stc back adds a comment to each Region entry of its
     * AstroCoords KeyMaps, and a Polygon read back while it has no Frame of its own may be negated
     * with its vertices reversed (the probe's header says why). A document that uses {@code reg}
     * without declaring it is read with {@code reg} declared, as {@link
     * #undeclaredRegRowsAreRefusedAndReadWithTheDeclaration} reads it.
     */
    @Test
    void everyIvoaRowRoundTripsThroughAChannel() throws IOException {
        List<String> failures = new ArrayList<>();
        assertEquals(rowsOf(Kind.IVOA).size(), ROUND_TRIP_PROBE.size(), "a probe case for each ivoa row");
        for (Row row : rowsOf(Kind.IVOA)) {
            if (IVOA_PENDING.containsKey(row.name)) {
                continue;
            }
            String xml = UNBOUND_REG_ROWS.contains(row.name)
                    ? IvoaReaderTest.declaringReg(row.name + ".xml")
                    : ivoaXml(row.name);
            AstObject obj = chanFor(row, xml).read();
            assertNotNull(obj, row.name);
            String got = ChannelText.dump(ChannelText.read(ChannelText.dump(obj)));
            String want = ROUND_TRIP_PROBE.get("xml/ivoa/" + row.name + ".xml");
            assertNotNull(want, row.name + ": no probe case");
            if (!roundTripMatches(row.name, got, want)) {
                failures.add(row.name + ": dump:\n" + got + "expected\n" + want);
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

    /**
     * Each licensed line is a PointSet value line of an {@code ivoa} row that is held, its tolerance
     * is wider than libm rounding's, and, on the platform it was measured on (macOS aarch64), at
     * least one of the lines of each row needs it, so a licence that is no longer needed is noticed.
     * Elsewhere the runtime's elementary functions may round otherwise, so only the form is checked.
     */
    @Test
    void licensedIvoaLinesStillNeedTheirTolerance() throws IOException {
        Map<String, Row> ivoa = new TreeMap<>();
        for (Row row : rowsOf(Kind.IVOA)) {
            ivoa.put(row.name, row);
        }
        boolean measured =
                System.getProperty("os.name", "").startsWith("Mac") && "aarch64".equals(System.getProperty("os.arch"));
        for (Map.Entry<String, Licence> entry : IVOA_CORNER_LICENSED.entrySet()) {
            String name = entry.getKey();
            Licence licence = entry.getValue();
            Row row = ivoa.get(name);
            assertNotNull(row, name + " is not an ivoa row");
            assertFalse(
                    IVOA_PENDING.containsKey(name) || IVOA_EXCLUDED.containsKey(name),
                    name + " is pending or excluded, so no line of it is held");
            assertTrue(licence.lines.length > 0, name + ": no lines");
            assertTrue(licence.rtol > CValues.LIBM_RTOL, name + ": the tolerance is not wider than libm rounding's");
            String want = read("ivoa/" + name + ".native");
            List<String> w = CValues.lines(want);
            for (int n : licence.lines) {
                assertTrue(n >= 1 && n <= w.size(), name + ": no line " + n);
                assertTrue(
                        w.get(n - 1).trim().matches("X[0-9]+ = .*"),
                        name + ": line " + n + " is not a PointSet value line: " + w.get(n - 1));
            }
            if (measured) {
                AstObject obj = chanFor(row, ivoaXml(name)).read();
                assertNotNull(obj, name);
                assertTrue(
                        ivoaLinesBeyondLibmRounding(name, ChannelText.dump(obj), want, false) > 0,
                        name + ": every licensed line is within libm rounding here; remove it from "
                                + "IVOA_CORNER_LICENSED");
            }
        }
    }

    /** A Skip 1 channel reads an STC-X element and an AST one in either order, the format default following each. */
    @Test
    void ivoaThenNativeAtSkip1ReadsBoth() throws IOException {
        String stcWant = read("ivoa/teststc-eg1.native");
        String zoom = read("zoommap.plain.xml");
        String zoomWant = read("zoommap.native");

        XmlChan chan = XmlChanReadTest.reading(ivoaXml("teststc-eg1") + "\n" + zoom);
        chan.setSkip(true);
        AstObject first = chan.read();
        assertNotNull(first);
        assertTrue(ivoaDumpMatches("teststc-eg1", ChannelText.dump(first), stcWant));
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
        assertTrue(ivoaDumpMatches("teststc-eg1", ChannelText.dump(second), stcWant));
        assertEquals("IVOA", chan.getXmlFormat());
        assertNull(chan.read());
    }

    /** The warnings of a read are its own, not added to those of the read before. */
    @Test
    void warningsAreClearedBetweenReads() throws IOException {
        String warnings = read("ivoa/teststc-eg1.warnings");
        assertEquals(5, CValues.lines(warnings).size());
        XmlChan chan =
                XmlChanReadTest.reading(ivoaXml("teststc-eg1") + "\n" + withoutDeclaration(ivoaXml("teststc-eg1")));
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
    void aFailedStrictReadLeavesTheChannelUsable() throws IOException {
        List<String> lines = new ArrayList<>(CValues.lines(ivoaXml("teststc-eg1")));
        lines.addAll(CValues.lines(read("zoommap.plain.xml")));
        XmlChan chan = XmlChanReadTest.readingLines(lines);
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
     * Each row whose document uses the prefix {@code reg} without declaring it is refused with
     * {@code AST__XMLNM}, and the document with {@code reg} declared on its root element reads to
     * the row's dump and warnings: C never examines the namespace of an element inside the one it
     * reads, so the Object is the same.
     */
    @Test
    void undeclaredRegRowsAreRefusedAndReadWithTheDeclaration() throws IOException {
        Map<String, Row> byName = new TreeMap<>();
        for (Row row : rows()) {
            byName.put(row.name, row);
        }
        for (String name : UNBOUND_REG_ROWS) {
            Row row = byName.get(name);
            assertNotNull(row, name + " is not a row");
            assertEquals(Kind.IVOA, row.kind, name);
            AstException e = assertThrows(
                    AstException.class, () -> chanFor(row, ivoaXml(name)).read(), name);
            assertEquals(AstException.AST__XMLNM, e.getStatus(), name + ": " + e.getMsgText());
            String declared = IvoaReaderTest.declaringReg(name + ".xml");
            assertNull(checkIvoaRow(row, declared), name);
        }
    }

    /**
     * The STC-X readers whose element some {@code ivoa} document names, each with that element
     * name (Rust {@code tests/test_xmlchan_corpus.rs} {@code IVOA_READERS_GATED}).
     *
     * <p>The 29 readers here are named by a corpus document's text, and 28 of them are reached by
     * a read of an {@code ivoa} row. {@code CoordScalarIntervalReader} is not: its element appears
     * only inside a {@code PixelSpace} element ({@code teststc-eg5.xml} and {@code
     * jniast-m81kpno.xml}), which no reader reads, so it is listed here only because the documents
     * name it; {@code IvoaRegionsTest.aCoordScalarIntervalFromEg5} holds it.
     *
     * <p>{@code RegionReader} has no element of its own: it reads the shape inside a {@code Region}
     * element, which {@code StcRegionReader} reads, so {@code Region} stands for both. {@code
     * AstronTimeReader} reads a {@code TimeInstant}, {@code StartTime} or {@code StopTime}; {@code
     * StcMetadataReader} an {@code STCResourceProfile}, {@code SearchLocation}, {@code
     * CatalogEntryLocation}, {@code ObservationLocation} or {@code ObservatoryLocation}.
     */
    private static final String[][] IVOA_READERS_GATED = {
        {"AllSkyReader", "AllSky"},
        {"AstroCoordAreaReader", "AstroCoordArea"},
        {"AstroCoordsReader", "AstroCoords"},
        {"AstroCoordSystemReader", "AstroCoordSystem"},
        {"AstronTimeReader", "TimeInstant"},
        {"BoxReader", "Box"},
        {"CircleReader", "Circle"},
        {"Coord2VecIntervalReader", "Coord2VecInterval"},
        {"CoordScalarIntervalReader", "CoordScalarInterval"},
        {"ObsDataLocationReader", "ObsDataLocation"},
        {"ObservatoryLocationReader", "ObservatoryLocation"},
        {"PolygonReader", "Polygon"},
        {"Position2DReader", "Position2D"},
        {"PositionIntervalReader", "PositionInterval"},
        {"RedshiftFrameReader", "RedshiftFrame"},
        {"RedshiftIntervalReader", "RedshiftInterval"},
        {"RedshiftReader", "Redshift"},
        {"RegionReader", "Region"},
        {"SpaceFrameReader", "SpaceFrame"},
        {"SpectralFrameReader", "SpectralFrame"},
        {"SpectralIntervalReader", "SpectralInterval"},
        {"SpectralReader", "Spectral"},
        {"StcMetadataReader", "STCResourceProfile"},
        {"StcRegionReader", "Region"},
        {"TimeFrameReader", "TimeFrame"},
        {"TimeIntervalReader", "TimeInterval"},
        {"TimeReader", "Time"},
        {"TimeScaleReader", "TimeScale"},
        {"VertexReader", "Vertex"},
    };

    /**
     * The STC-X readers no {@code ivoa} row reaches, each with the element name that would reach it
     * and the document that would expose it (Rust {@code tests/test_xmlchan_corpus.rs} {@code
     * IVOA_READERS_UNGATED}). They are ported from C and reviewed against it, and are gated once a
     * corpus row holds such a document.
     */
    private static final String[][] IVOA_READERS_UNGATED = {
        {"ConstraintReader", "Constraint", "a Region whose shape is a Convex of Constraint elements"},
        {"ConvexReader", "Convex", "a Region whose shape is a Convex"},
        {"Coord3VecIntervalReader", "Coord3VecInterval", "a PositionInterval of a 3-D position, a Coord3VecInterval"},
        {"EllipseReader", "Ellipse", "a Region whose shape is an Ellipse"},
        {
            "Error2PAReader",
            "Error2PA",
            "a Position2D whose error, resolution, size or pixel size is an Error2PA, Resolution2PA, Size2PA or "
                    + "PixSize2PA with a PosAngle"
        },
        {"IntersectionReader", "Intersection", "a Region whose shape is an Intersection"},
        {"NegationReader", "Negation", "a Region whose shape is a Negation"},
        {"PosAngleReader", "PosAngle", "an Ellipse, or an Error2PA-style element, with a PosAngle"},
        {"SphereReader", "Sphere", "an AstroCoordArea holding a Sphere"},
        {"UnionReader", "Union", "a Region whose shape is a Union"},
    };

    /** The local names of {@code elem} and every element inside it, added to {@code names}. */
    private static void addElementNames(XmlElement elem, Set<String> names) {
        names.add(elem.name);
        for (XmlElement.Item item : elem.items) {
            if (item.kind == XmlElement.Item.Kind.ELEMENT) {
                addElementNames(item.element, names);
            }
        }
    }

    /** The local names of the elements of the XML document {@code xml}. */
    private static Set<String> elementNames(String xml) throws IOException {
        XmlElement root = XmlReader.readUsableElement(
                new XmlReadContext(), XmlTokenizerTest.source(CValues.lines(xml)), true, x -> true);
        assertNotNull(root);
        Set<String> names = new TreeSet<>();
        addElementNames(root, names);
        return names;
    }

    /**
     * A text-level proxy for which STC-X readers the {@code ivoa} rows reach: each STC-X element
     * name reaches one reader, so a reader is reached when its element is named in some {@code
     * ivoa} document. Every element of {@link #IVOA_READERS_UNGATED} appears in none of them, and
     * every element of {@link #IVOA_READERS_GATED} in at least one; the two lists name C's 39
     * readers, each once. A document that uses {@code reg} without declaring it is scanned with
     * {@code reg} declared, as {@link #undeclaredRegRowsAreRefusedAndReadWithTheDeclaration} reads
     * it.
     */
    @Test
    void ungatedReadersHaveNoDocumentAndGatedReadersHaveOne() throws IOException {
        Set<String> named = new TreeSet<>();
        for (Row row : rowsOf(Kind.IVOA)) {
            String xml = UNBOUND_REG_ROWS.contains(row.name)
                    ? IvoaReaderTest.declaringReg(row.name + ".xml")
                    : ivoaXml(row.name);
            named.addAll(elementNames(xml));
        }
        List<String> readers = new ArrayList<>();
        for (String[] r : IVOA_READERS_UNGATED) {
            assertFalse(r[2].isEmpty(), r[0] + ": no document");
            assertFalse(
                    named.contains(r[1]), r[0] + ": an ivoa row names <" + r[1] + ">; move it to IVOA_READERS_GATED");
            readers.add(r[0]);
        }
        for (String[] r : IVOA_READERS_GATED) {
            assertTrue(
                    named.contains(r[1]), r[0] + ": no ivoa row names <" + r[1] + ">; move it to IVOA_READERS_UNGATED");
            readers.add(r[0]);
        }
        assertEquals(readers.size(), new TreeSet<>(readers).size(), "a reader is named twice");
        assertEquals(39, readers.size(), "C has 39 readers");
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
