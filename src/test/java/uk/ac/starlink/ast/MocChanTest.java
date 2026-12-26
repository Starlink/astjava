package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of C {@code ast_tester/testmocchan.c}, by way of Rust {@code tests/test_mocchan.rs}:
 * writing Mocs as text and reading them back, and the native dump of a MocChan. The Rust tests that
 * use the real standard input and output run a child copy of the test program; here standard input
 * and output are replaced for the duration of the test.
 */
class MocChanTest {

    private static Moc read(String text) throws IOException {
        return (Moc) new MemoryMocChan(text).read();
    }

    private static String write(Moc moc, String format) throws IOException {
        MemoryMocChan ch = new MemoryMocChan();
        ch.setMocFormat(format);
        assertEquals(1, ch.write(moc));
        return String.join("\n", ch.written);
    }

    /** Reads {@code text}, which is {@code moc} in the form {@code format}. */
    private static void assertReads(Moc moc, String format, String text) throws IOException {
        MemoryMocChan ch = new MemoryMocChan(text.split("\n", -1));
        assertTrue(moc.astEqual(ch.read()), text);
        assertEquals(format, ch.getMocFormat());
    }

    @Test
    void cellsRoundTrip() throws IOException {
        Moc moc = new Moc();
        moc.setMaxOrder(9);
        moc.addCell(Moc.AST__OR, 7, 1000);
        moc.addCell(Moc.AST__OR, 7, 1001);
        moc.addCell(Moc.AST__OR, 7, 1002);
        moc.addCell(Moc.AST__OR, 7, 997);
        moc.addCell(Moc.AST__OR, 6, 500);
        String text = write(moc, "UNKNOWN");
        assertEquals("6/500 7/997 1000-1002 9/", text);
        assertReads(moc, "STRING", text);
        text = write(moc, "JSON");
        assertEquals("{\"6\":[500],\"7\":[997,1000,1001,1002],\"9\":[]}", text);
        assertReads(moc, "JSON", text);
    }

    @Test
    void aCircleRoundTrips() throws IOException {
        Moc moc = MocAddTest.ordered(15, 12);
        moc.addRegion(Moc.AST__OR, MocAddTest.circle(1.0, 1.0, 0.01));
        String text = write(moc, "STRING");
        assertTrue(text.contains("\n"), "the text takes more than a line");
        assertReads(moc, "STRING", text);
        assertReads(moc, "JSON", write(moc, "JSON"));
    }

    @Test
    void aLineOfNoLengthIsTooShort() {
        MocChan ch = new MemoryMocChan();
        ch.setMocLineLen(-5);
        assertEquals(0, ch.getMocLineLen());
        AstException e = assertThrows(AstException.class, () -> ch.write(MocTest.mocOf("3/5")));
        assertEquals(AstException.AST__SMBUF, e.getStatus());
        assertTrue(e.getMessage().contains("astWrite(Moc): Supplied buffer length (0) is too small."), e.getMessage());
    }

    /** A dump names the format by the name of the other, as every version of C has. */
    @Test
    void aDumpNamesTheFormatTheOtherWayRound() throws IOException {
        for (String[] f : new String[][] {{"STRING", "JSON"}, {"JSON", "STRING"}}) {
            for (boolean comments : new boolean[] {true, false}) {
                MocChan ch = new MocChan();
                ch.setMocFormat(f[0]);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                Channel dump = new Channel(null, out);
                dump.setComment(comments);
                dump.write(ch);
                String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
                assertTrue(text.contains("MocEnc = \"" + f[1] + "\""), text);
                assertEquals(comments, text.contains(f[1] + " means " + f[0] + " (backwards compatibility)"), text);
                assertEquals(comments, text.contains("#"), text);
                assertEquals(f[0], ((MocChan) ChannelText.read(text)).getMocFormat());
            }
        }
    }

    @Test
    void dumpsFromBeforeTheNamesWereExplainedLoad() throws IOException {
        for (String format : new String[] {"STRING", "JSON"}) {
            Path path = Fixtures.root()
                    .resolve(
                            "programs/testmocchan/backcompat_" + (format.startsWith("S") ? "string" : "json") + ".ast");
            Channel ch = new Channel(null, null);
            ch.setSourceFile(path.toString());
            MocChan back = (MocChan) ch.read();
            assertTrue(back.test("MocFormat"));
            assertEquals(format, back.getMocFormat());
        }
    }

    @Test
    void aLoadedLineLengthAndFormatAreThoseTheSettersGive() {
        MocChan ch = (MocChan) ChannelText.read(" Begin MocChan\n    MocLLn = -3\n End MocChan");
        assertEquals(0, ch.getMocLineLen());
        ch = (MocChan) ChannelText.read(" Begin MocChan\n    MocEnc = \"string  \"\n End MocChan");
        assertEquals("JSON", ch.getMocFormat());
    }

    @Test
    void onlyAMocIsWritten() throws IOException {
        MemoryMocChan ch = new MemoryMocChan();
        assertEquals(0, ch.write(new Frame(2)));
        assertEquals(Collections.emptyList(), ch.written);
    }

    @Test
    void theTextIsUsedByOneRead() throws IOException {
        MocChan ch = new MemoryMocChan("1/3 ", "2/3", "7");
        assertEquals("1/3 2/37", ((Moc) ch.read()).getMocString(false));
        assertEquals(
                AstException.AST__INMOC,
                assertThrows(AstException.class, ch::read).getStatus());
    }

    @Test
    void theFormatMayBeAbbreviated() {
        MocChan ch = new MocChan();
        ch.set("MocFormat=js, MocLineLen=20");
        assertEquals("JSON", ch.getMocFormat());
        assertEquals(20, ch.getMocLineLen());
        ch.setMocFormat("Str");
        assertEquals("STRING", ch.getMocFormat());
        AstException e = assertThrows(AstException.class, () -> ch.setMocFormat("FITS"));
        assertEquals(AstException.AST__BADAT, e.getStatus());
        assertTrue(e.getMessage().contains("astSet(MocChan): Unknown MOC form 'FITS' requested."), e.getMessage());
        assertEquals("STRING", ch.getMocFormat());
    }

    /** An exception from the source or sink of a subclass is passed on. */
    @Test
    void anErrorOfTheSourceOrSinkIsPassedOn() {
        final IOException failure = new IOException("no more");
        MocChan ch = new MocChan() {
            @Override
            protected String source() throws IOException {
                throw failure;
            }

            @Override
            protected void sink(String line) throws IOException {
                throw failure;
            }
        };
        assertSame(failure, assertThrows(IOException.class, ch::read));
        assertSame(failure, assertThrows(IOException.class, () -> ch.write(MocTest.mocOf("1/3"))));
    }

    // ------------------------------------------------------------------
    // Source and sink
    // ------------------------------------------------------------------

    @Test
    void aSourceFileReplacesTheSource(@TempDir Path dir) throws IOException {
        Path path = dir.resolve("source.moc");
        Files.write(path, "1/3 2/37,101-103\n".getBytes(StandardCharsets.UTF_8));
        MocChan ch = new MemoryMocChan("0/1");
        ch.setSourceFile(path.toString());
        assertEquals("1/3 2/37 101-103", ((Moc) ch.read()).getMocString(false));
        ch.clear("SourceFile");
        assertEquals("0/1", ((Moc) ch.read()).getMocString(false));
        // The file is opened again, from its start.
        ch.setSourceFile(path.toString());
        assertEquals("1/3 2/37 101-103", ((Moc) ch.read()).getMocString(false));
    }

    @Test
    void aSinkFileReplacesTheSink(@TempDir Path dir) throws IOException {
        Path first = dir.resolve("sink1.moc");
        Path second = dir.resolve("sink2.moc");
        Moc a = read("1/3");
        Moc b = read("2/37");
        MemoryMocChan ch = new MemoryMocChan();
        ch.setSinkFile(first.toString());
        ch.write(a);
        ch.setSinkFile(second.toString());
        ch.write(b);
        ch.clear("SinkFile");
        ch.write(a);
        ch.setSinkFile(first.toString());
        ch.write(b);
        ch.clear("SinkFile");
        assertEquals(Collections.singletonList("2/37"), Files.readAllLines(first, StandardCharsets.UTF_8));
        assertEquals(Collections.singletonList("2/37"), Files.readAllLines(second, StandardCharsets.UTF_8));
        assertEquals(Collections.singletonList("1/3"), ch.written);
    }

    @Test
    void aFileThatCannotBeOpenedIsAnError(@TempDir Path dir) {
        String missing = dir.resolve("none").resolve("x.moc").toString();
        MocChan ch = new MemoryMocChan("1/3");
        ch.setSourceFile(missing);
        AstException e = assertThrows(AstException.class, ch::read);
        assertEquals(AstException.AST__RDERR, e.getStatus());
        assertTrue(e.getMessage().contains("astRead(MemoryMocChan): Failed to open input SourceFile"), e.getMessage());
        ch.setSinkFile(missing);
        e = assertThrows(AstException.class, () -> ch.write(MocTest.mocOf("1/3")));
        assertEquals(AstException.AST__WRERR, e.getStatus());
        assertTrue(e.getMessage().contains("astWrite(MemoryMocChan): Failed to open output SinkFile"), e.getMessage());
    }

    @Test
    void aCopySharesTheSinkButNotTheFiles() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MocChan ch = new MocChan(null, out);
        ch.setMocLineLen(50);
        MocChan copy = (MocChan) ch.copy();
        ch.write(read("1/3"));
        copy.write(read("1/3"));
        assertEquals("1/3\n1/3\n", new String(out.toByteArray(), StandardCharsets.UTF_8));
        assertEquals(50, copy.getMocLineLen());
        ch.setSourceFile("a.moc");
        ch.setSinkFile("b.moc");
        copy = (MocChan) ch.copy();
        assertFalse(copy.test("SourceFile"));
        assertFalse(copy.test("SinkFile"));
    }

    /** Runs {@code body} with standard input and output replaced, and returns what it wrote. */
    // Java 8 has no PrintStream constructor taking a Charset; the saved streams are restored, not
    // closed.
    @SuppressWarnings({"JdkObsolete", "PMD.CloseResource"})
    private static String withStandardStreams(String input, StreamUser body) throws IOException {
        InputStream in = System.in;
        PrintStream out = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        // MODERN-JAVA(10): new PrintStream(captured, true, StandardCharsets.UTF_8)
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8.name()));
        try {
            body.run();
        } finally {
            System.setIn(in);
            System.setOut(out);
        }
        return new String(captured.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Something that uses standard input or output. */
    @FunctionalInterface
    private interface StreamUser {
        void run() throws IOException;
    }

    @Test
    void withNoSourceOrSinkStandardInputAndOutputAreUsed() throws IOException {
        String out = withStandardStreams("1/3 2/37,\n101-103\n", () -> {
            MocChan ch = new MocChan(null, null);
            AstObject moc = ch.read();
            assertEquals("1/3 2/37 101-103", ((Moc) moc).getMocString(false));
            ch.write(moc);
        });
        assertTrue(out.contains("1/3 2/37 101-103\n"), out);
    }

    @Test
    void aMocChanReadFromADumpHasNoSource() throws IOException {
        MocChan ch = (MocChan) ChannelText.read(ChannelText.dump(new MocChan()));
        withStandardStreams(
                "",
                () -> assertEquals(
                        AstException.AST__INMOC,
                        assertThrows(AstException.class, ch::read).getStatus()));
    }
}
