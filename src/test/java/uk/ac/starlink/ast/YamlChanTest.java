package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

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

    @Test
    void anAsdfWriteIsNotYetSupported() {
        MemoryYamlChan chan = new MemoryYamlChan();
        AstException e = assertThrows(AstException.class, () -> chan.write(new ZoomMap(1, 2.0)));
        assertEquals(AstException.AST__NOYAML, e.getStatus());
        assertEquals("astWrite(YamlChan): The ASDF encoding cannot yet be written.", e.getMsgText());
        assertEquals("", chan.text());
    }
}
