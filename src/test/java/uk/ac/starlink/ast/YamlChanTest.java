package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.ac.starlink.ast.testsupport.Fixtures;

/** Tests of {@link YamlChan}, translated from C's {@code testyamlchan.c} as Rust's {@code test_yamlchan.rs} has it. */
class YamlChanTest {

    private static YamlChan load(String text) {
        return (YamlChan) ChannelText.read(text);
    }

    private static YamlChan allSet(String encoding) {
        YamlChan chan = new YamlChan();
        chan.setVerboseRead(true);
        chan.setPreserveName(true);
        chan.setYamlEncoding(encoding);
        return chan;
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    @Test
    void attributeDefaults() {
        YamlChan chan = new YamlChan();
        assertFalse(chan.test("YamlEncoding") || chan.test("VerboseRead") || chan.test("PreserveName"));
        assertEquals("ASDF", chan.getYamlEncoding());
        assertFalse(chan.getVerboseRead());
        assertFalse(chan.getPreserveName());
        assertEquals(2, chan.getI("Indent"));
        assertFalse(chan.test("Indent"));
    }

    @Test
    void setTestClearCycle() {
        YamlChan chan = allSet("NATIVE");
        assertTrue(chan.test("YamlEncoding") && chan.test("VerboseRead") && chan.test("PreserveName"));
        assertEquals("NATIVE", chan.getYamlEncoding());
        assertTrue(chan.getVerboseRead() && chan.getPreserveName());
        chan.clear("YamlEncoding");
        chan.clear("VerboseRead");
        chan.clear("PreserveName");
        assertFalse(chan.test("YamlEncoding") || chan.test("VerboseRead") || chan.test("PreserveName"));
        assertEquals("ASDF", chan.getYamlEncoding());
    }

    @Test
    void yamlEncodingFromText() {
        YamlChan chan = new YamlChan();
        chan.setYamlEncoding("NATIVE");
        chan.setYamlEncoding("asdf");
        assertEquals("ASDF", chan.getYamlEncoding());
        chan.setYamlEncoding("Native");
        assertEquals("NATIVE", chan.getYamlEncoding());
        // yamlchan.c SetAttrib compares as many characters as the value has.
        chan.set("YamlEncoding=as");
        assertEquals("ASDF", chan.getYamlEncoding());
        chan.set("YamlEncoding=n  ");
        assertEquals("NATIVE", chan.getYamlEncoding());
        AstException e = assertThrows(AstException.class, () -> chan.set("YamlEncoding=fits"));
        assertEquals(AstException.AST__BADAT, e.getStatus());
        assertEquals(
                "astSet(YamlChan): Unknown YAML encoding 'fits' requested for a YamlChan.",
                e.getMsgText().split("\n", -1)[0]);
        assertThrows(AstException.class, () -> chan.set("YamlEncoding=NATIVES"));
        assertEquals("NATIVE", chan.getYamlEncoding());
    }

    @Test
    void attributesWorkByName() {
        YamlChan chan = new YamlChan();
        chan.set("verboseREAD=1, PRESERVEname=5, yamlENCODING=native");
        assertEquals("1", chan.getC("VerboseRead"));
        assertEquals("1", chan.getC("preservename"));
        assertEquals("NATIVE", chan.getC("YAMLENCODING"));
        assertTrue(chan.test("verboseread") && chan.test("PreserveName") && chan.test("yamlencoding"));
        chan.set("VerboseRead=0");
        assertTrue(chan.test("VerboseRead"));
        assertEquals("0", chan.getC("VerboseRead"));
        chan.clear("verboseread, preservename, yamlencoding");
        assertFalse(chan.test("VerboseRead") || chan.test("PreserveName") || chan.test("YamlEncoding"));
    }

    @Test
    void indentRange() {
        YamlChan chan = new YamlChan();
        for (int ok : new int[] {1, 10}) {
            chan.set("Indent=" + ok);
            assertEquals(ok, chan.getI("Indent"));
        }
        for (int bad : new int[] {0, 11}) {
            AstException e = assertThrows(AstException.class, () -> chan.setIndent(bad));
            assertEquals(AstException.AST__ATSER, e.getStatus());
            assertEquals(
                    "astSetIndent(YamlChan): Supplied Indent value (" + bad + ") is illegal for a YamlChan.\n"
                            + "Indent must be in the range 1 to 10 inclusive.",
                    e.getMsgText());
            assertEquals(10, chan.getI("Indent"));
        }
        assertThrows(AstException.class, () -> chan.set("Indent=0"));
    }

    // ------------------------------------------------------------------
    // Dump and load
    // ------------------------------------------------------------------

    @Test
    void dumpMatchesC() {
        assertEquals(
                " Begin YamlChan \t# YAML I/O Channel\n"
                        + "#   YamlEnc = \"ASDF\" \t# Encoding system\n"
                        + " End YamlChan\n",
                ChannelText.dump(new YamlChan()));
        for (String encoding : new String[] {"NATIVE", "ASDF"}) {
            assertEquals(
                    " Begin YamlChan \t# YAML I/O Channel\n"
                            + "    VerboseRead = 1 \t# Echo YAML as it is read\n"
                            + "    PreserveName = 1 \t# Store ASDF 'name' as AST 'Ident'\n"
                            + "    YamlEnc = \"" + encoding + "\" \t# Encoding system\n"
                            + " End YamlChan\n",
                    ChannelText.dump(allSet(encoding)));
        }
    }

    @Test
    void dumpLoadsBack() {
        for (String encoding : new String[] {null, "NATIVE", "ASDF"}) {
            YamlChan chan = new YamlChan();
            if (encoding != null) {
                chan.setYamlEncoding(encoding);
            }
            YamlChan back = load(ChannelText.dump(chan));
            assertEquals(chan.test("YamlEncoding"), back.test("YamlEncoding"));
            assertEquals(chan.getYamlEncoding(), back.getYamlEncoding());
            assertFalse(back.test("VerboseRead") || back.test("PreserveName"));
        }
    }

    /** A Channel reads an item name of at most eight characters, so these two items do not read back. */
    @Test
    void itemsWithNamesOverEightCharactersDoNotReadBack() {
        YamlChan chan = new YamlChan();
        chan.setVerboseRead(true);
        AstException e = assertThrows(AstException.class, () -> ChannelText.read(ChannelText.dump(chan)));
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertEquals(
                "astRead(Channel): Cannot interpret the input data: \"VerboseRead = 1\".\n"
                        + "Error while reading a YamlChan from a Channel.",
                e.getMsgText());
    }

    @Test
    void loadLongItemName() {
        YamlChan chan = new YamlChan();
        chan.setIndent(3);
        chan.setPreserveName(true);
        chan.setYamlEncoding("NATIVE");
        AstException e = assertThrows(AstException.class, () -> ChannelText.read(ChannelText.dump(chan)));
        assertTrue(e.getMsgText().contains("PreserveName = 1"), e.getMsgText());
    }

    /** XML has no limit on an item's name, so an XmlChan reads back what a Channel cannot. */
    @Test
    void everyAttributeReadsBackThroughXml() throws Exception {
        MemoryXmlChan xml = new MemoryXmlChan();
        xml.write(allSet("NATIVE"));
        YamlChan back = (YamlChan) xml.read();
        assertTrue(back.getVerboseRead() && back.getPreserveName());
        assertEquals("NATIVE", back.getYamlEncoding());
    }

    @Test
    void loadAcceptsAnyIndent() {
        YamlChan chan = load(" Begin YamlChan\n    Indnt = 0\n IsA Channel\n End YamlChan\n");
        assertTrue(chan.test("Indent"));
        assertEquals(0, chan.getI("Indent"));
        assertTrue(ChannelText.dump(chan).contains("Indnt = 0"));
    }

    @Test
    void aSetIndentSurvivesTheDump() {
        YamlChan chan = new YamlChan();
        chan.setIndent(5);
        YamlChan back = load(ChannelText.dump(chan));
        assertTrue(back.test("Indent"));
        assertEquals(5, back.getI("Indent"));
    }

    @Test
    void unknownEncodingInADumpIsUnset() {
        YamlChan chan = load(" Begin YamlChan\n    YamlEnc = \"UNKNOWN\"\n End YamlChan\n");
        assertFalse(chan.test("YamlEncoding"));
        assertEquals("ASDF", chan.getYamlEncoding());
    }

    @Test
    void lowerCaseUnknownIsNotTheUnsetMarker() {
        AstException e = assertThrows(
                AstException.class, () -> load(" Begin YamlChan\n    YamlEnc = \"unknown\"\n End YamlChan\n"));
        assertEquals(AstException.AST__RDERR, e.getStatus());
    }

    /** As C's {@code astChrLen} counts them, only the characters from {@code !} to {@code ~} are not blank. */
    @Test
    void aTagOfSpaceOrUnprintableCharactersIsBlank() {
        KeyMap km = new KeyMap();
        for (String tag : new String[] {"", " ", "\u000b", " \t\u000b\f\r\n", "\u0001\u007f", "\u00e9"}) {
            km.mapPut0C(YamlTree.ASDF_CLASS, tag, null);
            AstException e = assertThrows(AstException.class, () -> YamlNativeReader.nativeClass(km));
            assertEquals(AstException.AST__INTER, e.getStatus());
            assertTrue(e.getMessage().contains("Blank ASDFclass"), e.getMessage());
        }
        km.mapPut0C(YamlTree.ASDF_CLASS, YamlEmitter.AST_TAG + "ZoomMap\u000b", null);
        assertEquals("ZoomMap\u000b", YamlNativeReader.nativeClass(km));
    }

    @Test
    void encodingNameInADumpIsMatchedWithoutRegardToCase() {
        YamlChan chan = load(" Begin YamlChan\n    YamlEnc = \"native\"\n End YamlChan\n");
        assertTrue(chan.test("YamlEncoding"));
        assertEquals("NATIVE", chan.getYamlEncoding());
    }

    @Test
    void anIllegalEncodingNameFailsTheLoad() {
        for (String name : new String[] {"unknown", "FITS"}) {
            AstException e = assertThrows(
                    AstException.class, () -> load(" Begin YamlChan\n    YamlEnc = \"" + name + "\"\n End YamlChan\n"));
            assertEquals(AstException.AST__RDERR, e.getStatus());
            assertTrue(
                    e.getMsgText()
                            .startsWith("astRead(Channel): Illegal value '" + name
                                    + "' supplied for the YamlChan component 'YamlEnc'."),
                    e.getMsgText());
        }
    }

    @Test
    void aCopyHasTheAttributes() {
        YamlChan copy = (YamlChan) allSet("NATIVE").copy();
        assertTrue(copy.getVerboseRead() && copy.getPreserveName());
        assertEquals("NATIVE", copy.getYamlEncoding());
    }

    // ------------------------------------------------------------------
    // Reading and writing
    // ------------------------------------------------------------------

    /** What ASDF cannot hold, and an Object that is not a Mapping, writes nothing. */
    @Test
    void anAsdfWriteOfWhatAsdfCannotHoldWritesNothing() throws IOException {
        FrameSet spectrum = new FrameSet(new Frame(1));
        spectrum.addFrame(FrameSet.AST__BASE, new ZoomMap(1, 2.0), new SpecFrame());
        Circle circle = new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0}, null);
        for (AstObject obj : new AstObject[] {new KeyMap(), new SpecFrame(), spectrum, circle}) {
            MemoryYamlChan chan = new MemoryYamlChan();
            assertEquals(0, chan.write(obj));
            assertEquals("", chan.text());
        }
    }

    /** An error of the sink in an ASDF write is the caller's, and the next write is as any other. */
    @Test
    void aSinkFailureLeavesTheChannelUsable() throws IOException {
        Frame frame = new Frame(2);
        MemoryYamlChan good = new MemoryYamlChan();
        assertEquals(1, good.write(frame));
        int lines = good.text().split("\n", 0).length;
        for (int failing = 0; failing < lines; failing++) {
            int[] left = {failing};
            StringBuilder sb = new StringBuilder();
            YamlChan chan = new YamlChan() {
                @Override
                protected void sink(String line) throws IOException {
                    if (left[0]-- == 0) {
                        throw new IOException("sink failure");
                    }
                    sb.append(line).append('\n');
                }
            };
            IOException e = assertThrows(IOException.class, () -> chan.write(frame));
            assertEquals("sink failure", e.getMessage());
            sb.setLength(0);
            assertEquals(1, chan.write(frame));
            assertEquals(good.text(), sb.toString());
        }
    }

    /** The SinkFile is made by the first line written to it, so not by a write that writes nothing. */
    @Test
    void anAsdfWriteOfNothingMakesNoFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("none.yaml");
        YamlChan chan = new YamlChan();
        chan.setSinkFile(file.toString());
        assertEquals(0, chan.write(new KeyMap()));
        assertFalse(Files.exists(file));
        assertEquals(1, chan.write(new Frame(1)));
        assertTrue(Files.exists(file));
    }

    /** Upper and lower case do not depend on the language of the user. */
    @Test
    void anAsdfDocumentDoesNotDependOnTheLocale() throws IOException {
        Frame pixel = new Frame(2);
        pixel.setDomain("PIXEL");
        Frame world = new Frame(2);
        world.setDomain("WORLDI");
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 1234.5), world);
        MemoryYamlChan root = new MemoryYamlChan();
        root.write(fs);
        assertTrue(root.text().contains("name: pixel") && root.text().contains("name: worldi"), root.text());
        Locale saved = Locale.getDefault();
        try {
            for (String language : new String[] {"tr", "de", "ar-EG-u-nu-arab"}) {
                Locale.setDefault(Locale.forLanguageTag(language));
                MemoryYamlChan chan = new MemoryYamlChan();
                chan.write(fs);
                assertEquals(root.text(), chan.text());
            }
        } finally {
            Locale.setDefault(saved);
        }
    }

    @Test
    void theEncodingDecidesWhatIsWritten() throws IOException {
        FrameSet fs = new FrameSet(new Frame(1));
        MemoryYamlChan chan = new MemoryYamlChan();
        chan.setYamlEncoding("NATIVE");
        assertEquals(1, chan.write(fs));
        assertEquals(YamlNativeOracleTest.writeNative(fs, 0), chan.text());
        for (String encoding : new String[] {"ASDF", null}) {
            MemoryYamlChan asdf = new MemoryYamlChan();
            if (encoding != null) {
                asdf.setYamlEncoding(encoding);
            }
            assertEquals(1, asdf.write(fs));
            assertTrue(asdf.text().contains("wcs: !<tag:stsci.edu:gwcs/wcs-1.0.0>"), asdf.text());
            assertEquals(encoding != null, asdf.test("YamlEncoding"));
        }
    }

    /** What a YamlChan in the NATIVE encoding reads back from what another writes for {@code obj}. */
    private static AstObject nativeRoundTrip(AstObject obj) throws IOException {
        MemoryYamlChan chan = new MemoryYamlChan(YamlNativeOracleTest.writeNative(obj, 0));
        chan.setYamlEncoding("NATIVE");
        return chan.read();
    }

    private static String zoomMapDocument(String items) {
        return "%YAML 1.1\n%TAG ! tag:starlink.ac.uk:ast/\n---\nZoomMap: !ZoomMap\n" + items + "...\n";
    }

    private static AstException readError(String text) {
        return assertThrows(AstException.class, () -> new MemoryYamlChan(text).read());
    }

    @Test
    void nativeEncodingRoundTripsThroughFiles(@TempDir Path dir) throws IOException {
        FrameSet fs = (FrameSet) ChannelText.read(new String(
                Files.readAllBytes(Fixtures.root().resolve("programs/testyamlchan/lsst_wcs.txt")),
                StandardCharsets.UTF_8));
        String file = dir.resolve("nativetest.yaml").toString();
        YamlChan chan = new YamlChan();
        chan.setYamlEncoding("NATIVE");
        chan.setSinkFile(file);
        assertEquals(1, chan.write(fs));
        chan.clear("YamlEncoding");
        chan.clear("SinkFile");
        chan.setSourceFile(file);
        AstObject back = chan.read();
        chan.clear("SourceFile");
        assertEquals(ChannelText.dump(fs), ChannelText.dump(back));
        assertTrue(chan.test("YamlEncoding"));
        assertEquals("NATIVE", chan.getYamlEncoding());
    }

    /** The SoR item follows the second IsA, and has a name as long as IsA's. */
    @Test
    void anItemAfterASecondIsAIsRead() throws IOException {
        SpecFrame spec = new SpecFrame();
        spec.setIdent("spec");
        spec.setStdOfRest("Barycentric");
        spec.setRestFreq(1.4204e9);
        SpecFrame back = (SpecFrame) nativeRoundTrip(spec);
        assertTrue(back.test("StdOfRest"));
        assertEquals(spec.getStdOfRest(), back.getStdOfRest());
        assertEquals("spec", back.getIdent());
        assertEquals(spec.getRestFreq(), back.getRestFreq());
    }

    @Test
    void quotedText() throws IOException {
        Frame frame = new Frame(2);
        frame.setTitle("2300.0");
        frame.setLabel(1, "1.0");
        frame.setLabel(2, "1e3");
        Frame back = (Frame) nativeRoundTrip(frame);
        assertEquals("2300.0", back.getTitle());
        assertEquals("1.0", back.getLabel(1));
        assertEquals("1e3", back.getLabel(2));

        ZoomMap zoom =
                (ZoomMap) new MemoryYamlChan(zoomMapDocument("  Nin: '2'\n  IsA: Mapping\n  Zoom: '3.0'\n")).read();
        assertEquals(2, zoom.getNin());
        assertEquals(3.0, zoom.getZoom());

        // A repeated item is read from its first value.
        zoom = (ZoomMap)
                new MemoryYamlChan(zoomMapDocument("  Nin: 2\n  IsA: Mapping\n  Zoom: 3.0\n  Zoom: '4.0'\n")).read();
        assertEquals(3.0, zoom.getZoom());
    }

    @Test
    void everyDigitOfADoubleIsKept() throws IOException {
        double[] values = {
            Math.nextUp(0.5), Math.nextDown(0.17), Math.nextUp(20.0), Math.nextUp(1.0e-26), -Math.nextDown(50.0)
        };
        for (double value : values) {
            assertEquals(value, ((ZoomMap) nativeRoundTrip(new ZoomMap(2, value))).getZoom());
        }
    }

    @Test
    void anItemThatIsNotTaggedAsAnObjectIsAnError() {
        String[] documents = {
            zoomMapDocument("  Nin: 1\n  IsA: Mapping\n  Zoom:\n    value: 2.5\n"),
            "%YAML 1.1\n%TAG ! tag:starlink.ac.uk:ast/\n---\nCmpMap: !CmpMap\n  Nin: 1\n  IsA: Mapping\n"
                    + "  MapA: !<tag:stsci.edu:asdf/transform/shift-1.2.0>\n    offset: 4.0\n"
                    + "  MapB: !ZoomMap\n    Nin: 1\n    IsA: Mapping\n    Zoom: 2.0\n...\n"
        };
        for (String document : documents) {
            AstException e = readError(document);
            assertEquals(AstException.AST__BADIN, e.getStatus());
            assertTrue(
                    e.getMsgText().contains("is a YAML mapping or sequence that is not tagged as an AST Object"),
                    e.getMsgText());
        }
    }

    @Test
    void everyDigitOfALargeIntegerIsKept() throws IOException {
        long[] values = {9_007_199_254_740_993L, Long.MAX_VALUE, Long.MIN_VALUE, 3_000_000_000L};
        KeyMap km = new KeyMap();
        for (int i = 0; i < values.length; i++) {
            km.mapPut0K("k" + i, values[i], null);
        }
        KeyMap back = (KeyMap) nativeRoundTrip(km);
        for (int i = 0; i < values.length; i++) {
            assertEquals(values[i], back.mapGet0K("k" + i));
        }
    }

    @Test
    void anObjectUnderIsAOrEndIsAnItem() {
        String[] items = {"  IsA: !ZoomMap\n", "  IsA: Mapping\n  End: !ZoomMap\n"};
        for (String item : items) {
            AstException e = readError("%YAML 1.1\n%TAG ! tag:starlink.ac.uk:ast/\n---\nCmpMap: !CmpMap\n  Nin: 1\n"
                    + item + "    Nin: 1\n    IsA: Mapping\n    Zoom: 2.0\n...\n");
            assertEquals(AstException.AST__LDERR, e.getStatus());
            assertTrue(e.getMsgText().contains("The first component Mapping is missing"), e.getMsgText());
        }
    }

    /** With an item of its own named as the key of the kept texts, a mapping keeps none. */
    @Test
    void anItemNamedAsTheKeptTexts() throws IOException {
        ZoomMap zoom = (ZoomMap) new MemoryYamlChan(zoomMapDocument("  SOURCE_TEXT: 5\n  Ident: '1.0'\n"
                        + "  IsA: Object\n  Nin: 1\n  IsA: Mapping\n  Zoom: '2.5'\n"))
                .read();
        assertEquals(2.5, zoom.getZoom());
        assertEquals("1", zoom.getIdent());
    }

    /** C crashes on this document ({@code docs/c-library-bugs/yamlchan_source_text_object.c}). */
    @Test
    void anObjectAmongTheKeptTextsIsAnError() {
        AstException e = assertThrows(
                AstException.class,
                () -> new MemoryYamlChan(zoomMapDocument(
                                "  Nin: 1\n  IsA: Mapping\n  SOURCE_TEXT: {Zoom: !UnitMap {Nin: 1}}\n  Zoom: 2.0\n"))
                        .read());
        assertEquals(AstException.AST__MPGER, e.getStatus());
    }

    @Test
    void aReadAfterAFailedReadStartsAfresh() throws IOException {
        MemoryYamlChan chan =
                new MemoryYamlChan(zoomMapDocument("  Nin: 1\n  Extra: 3\n  IsA: Mapping\n  Zoom: 2.0\n"));
        assertEquals(2.0, ((ZoomMap) chan.read()).getZoom());
        assertEquals(
                Collections.singletonList("The value \"extra = 3\" was not recognised as valid input."),
                chan.warningTexts());
        for (int i = 0; i < 2; i++) {
            AstException e = assertThrows(AstException.class, chan::read);
            assertEquals(AstException.AST__YAML, e.getStatus());
            assertEquals(
                    "astRead(YamlChan): Cannot interpret the supplied YAML text: expected a document-start event.",
                    e.getMsgText());
            assertEquals(Collections.emptyList(), chan.warningTexts());
        }
    }

    @Test
    void anAsdfFileIsReadAsAFrameSet() throws IOException {
        YamlChan chan = new YamlChan();
        chan.setSourceFile(Fixtures.root().resolve("yaml/shift.asdf").toString());
        assertInstanceOf(FrameSet.class, chan.read());
        assertTrue(chan.test("YamlEncoding"));
        assertEquals("ASDF", chan.getYamlEncoding());
    }

    @Test
    void aSourceFailureReachesTheCaller() {
        IOException failure = new IOException("the connection is lost");
        YamlChan chan = new YamlChan() {
            @Override
            protected String source() throws IOException {
                throw failure;
            }
        };
        assertSame(failure, assertThrows(IOException.class, chan::read));
    }
}
