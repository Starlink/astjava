package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A translation of C {@code ast_tester/testxmlchan.c} at {@code bd21b6d2}, each check cited by
 * line: {@link #testxmlchan}, its {@code main}, and {@link #testxmllength}. Rust's translations are
 * {@code native_and_quoted_xml_round_trip_through_a_channel} and {@code
 * xml_length_sixty_splits_the_deep_cmpmap_and_reads_back} of {@code tests/test_xmlchan.rs}.
 *
 * <p>C keeps three "files" of lines in memory: a sink (testxmlchan.c:31-37) that drops an empty
 * line and keeps at most {@link #LINELEN} - 1 characters of a line, and a source (:24-29) that
 * gives a file's lines in turn. The Channel and XmlChan here have the same sink and source.
 */
class XmlChanCTest {

    /** The length of a line of a file, its last character the terminating NUL (testxmlchan.c:16). */
    private static final int LINELEN = 2048;

    /** The most lines a file holds (testxmlchan.c:15). */
    private static final int MXLINE = 500;

    /** The lines of a file, as the sink keeps them (testxmlchan.c:31-37). */
    private static void keep(List<String> file, String line) {
        if (line != null && !line.isEmpty() && file.size() < MXLINE) {
            file.add(cut(line));
        }
    }

    /** {@code line} as {@code strncpy} into a buffer of {@link #LINELEN} bytes keeps it: its first LINELEN - 1 bytes. */
    private static String cut(String line) {
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        return bytes.length < LINELEN ? line : new String(bytes, 0, LINELEN - 1, StandardCharsets.UTF_8);
    }

    /** A Channel whose sink keeps lines in {@code file}. */
    private static Channel channelTo(List<String> file) {
        return new Channel() {
            @Override
            protected void sink(String line) {
                keep(file, line);
            }
        };
    }

    /** An XmlChan whose sink keeps lines in {@code file}. */
    private static XmlChan xmlChanTo(List<String> file) {
        return new XmlChan() {
            @Override
            protected void sink(String line) {
                keep(file, line);
            }
        };
    }

    /** An XmlChan whose source gives the lines of {@code file} in turn (testxmlchan.c:24-29). */
    private static XmlChan xmlChanFrom(List<String> file) {
        Iterator<String> it = file.iterator();
        return new XmlChan() {
            @Override
            protected String source() {
                return it.hasNext() ? it.next() : null;
            }
        };
    }

    /** {@code chanwrite} (testxmlchan.c:40-51): {@code obj} written through a Channel. */
    private static List<String> chanwrite(AstObject obj) throws IOException {
        List<String> file = new ArrayList<>();
        assertEquals(1, channelTo(file).write(obj), "Failed to write object to Channel");
        return file;
    }

    /**
     * {@code xmlwrite} (testxmlchan.c:54-67): {@code obj} written through an XmlChan with {@code
     * indent=1,comment=1}, XmlLength {@link #LINELEN} and XmlFormat {@code fmt}.
     */
    private static List<String> xmlwrite(AstObject obj, String fmt) throws IOException {
        List<String> file = new ArrayList<>();
        XmlChan ch = xmlChanTo(file);
        ch.set("indent=1,comment=1");
        ch.setXmlLength(LINELEN);
        ch.setXmlFormat(fmt);
        assertEquals(1, ch.write(obj), "Failed to write object to XmlChan");
        return file;
    }

    /** {@code xmlread} (testxmlchan.c:70-84): the Object a default XmlChan reads from {@code file}. */
    private static AstObject xmlread(List<String> file) throws IOException {
        AstObject obj = xmlChanFrom(file).read();
        assertNotNull(obj, "Failed to read object from XmlChan");
        return obj;
    }

    /**
     * The test of {@code main} (testxmlchan.c:186-243): a FrameSet of a Frame titled "A new title"
     * and a SkyFrame joined by a 2-D UnitMap (:200-207) written through a Channel (:210), then for
     * each of the formats NATIVE and QUOTED (:190, :214) written through an XmlChan (:217), read
     * back (:220) and written through a Channel again (:223), the two Channel files the same, line
     * for line (:226, {@code samefiles} :87-102).
     */
    @Test
    void testxmlchan() throws IOException {
        SkyFrame sf = new SkyFrame();
        Frame f = new Frame(2);
        f.setC("Title", "A new title");
        Mapping m = new UnitMap(2);
        FrameSet fs = new FrameSet(f);
        fs.addFrame(1, m, sf);
        AstObject obj = fs;

        List<String> file0 = chanwrite(obj);
        for (String fmt : new String[] {"native", "quoted"}) {
            List<String> file1 = xmlwrite(obj, fmt);
            AstObject obj2 = xmlread(file1);
            List<String> file2 = chanwrite(obj2);
            assertEquals(file0, file2, "Test failed on XmlFormat '" + fmt + "'");
        }
    }

    /**
     * {@code testxmllength} (testxmlchan.c:112-184): a ZoomMap wrapped in six series CmpMaps
     * (:121-124), whose XML ends in seven closing tags, 66 characters with no space or quote, is
     * written through an XmlChan without a limit as one line (:127-136), and with XmlLength 60 as
     * lines of at most 60 characters (:139-155) that hold the unsplit text in order (:156-173) and
     * read back to the Object (:176-180).
     */
    @Test
    void testxmllength() throws IOException {
        Mapping m = new ZoomMap(1, 7.0);
        for (int k = 6; k >= 1; k--) {
            m = new CmpMap(new ZoomMap(1, k), m, true);
        }

        List<String> file0 = chanwrite(m);
        List<String> file1 = new ArrayList<>();
        assertEquals(1, xmlChanTo(file1).write(m));
        assertEquals(1, file1.size(), "XmlLength: writing without a limit gave " + file1.size() + " lines, not 1");
        // The comment at testxmlchan.c:104-111.
        String run = "/></ZoomMap></CmpMap></CmpMap></CmpMap></CmpMap></CmpMap></CmpMap>";
        assertEquals(66, run.length());
        assertTrue(file1.get(0).endsWith(run), file1.get(0));

        List<String> file2 = new ArrayList<>();
        XmlChan ch = xmlChanTo(file2);
        ch.set("XmlLength=60");
        assertEquals(1, ch.write(m), "XmlLength: writing with XmlLength=60 failed");
        int total = 0;
        for (int i = 0; i < file2.size(); i++) {
            String line = file2.get(i);
            assertTrue(line.length() <= 60, "XmlLength: line " + (i + 1) + " has " + line.length() + " characters");
            assertTrue(
                    file1.get(0).startsWith(line, total),
                    "XmlLength: line " + (i + 1) + " is not the next piece of the unsplit text: '" + line + "'");
            total += line.length();
        }
        assertEquals(file1.get(0).length(), total);

        AstObject obj2 = xmlread(file2);
        assertEquals(file0, chanwrite(obj2), "Test failed on XmlLength=60");
    }
}
