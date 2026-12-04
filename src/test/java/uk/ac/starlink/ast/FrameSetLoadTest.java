package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testframesetload.c} and Rust {@code tests/test_framesetload.rs}:
 * a FrameSet read from a dump whose Current, Base, node, link or variants index is out of range
 * is refused with AST__FRSIN; a valid one loads, writes back unchanged and can be used; and one
 * whose variant Frames mirror each other in a loop loads, after which asking for its Variant
 * reports the corruption rather than looping.
 *
 * <p>The C test checks only the status; the messages are checked too, against C's as {@link
 * CHardening} records them. Each dump is checked to be the one the C test read.
 */
class FrameSetLoadTest {

    private static final String TEST = "testframesetload";

    /** The dump of the C test's valid FrameSet: two 2-axis Frames joined by a UnitMap. */
    private static String validDump() {
        Frame f1 = new Frame(2);
        f1.setDomain("BASE");
        FrameSet fs = new FrameSet(f1);
        Frame f2 = new Frame(2);
        f2.setDomain("CURR");
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), f2);
        return ChannelText.toCString(fs);
    }

    /** {@code src} with the first {@code find} replaced by {@code repl}. */
    private static String replace(String src, String find, String repl) {
        int at = src.indexOf(find);
        assertTrue(at >= 0, find);
        return src.substring(0, at) + repl + src.substring(at + find.length());
    }

    /** {@code src} with {@code text} inserted after the first {@code marker}. */
    private static String insert(String src, String marker, String text) {
        int at = src.indexOf(marker);
        assertTrue(at >= 0, marker);
        at += marker.length();
        return src.substring(0, at) + text + src.substring(at);
    }

    @Test
    void aValidFrameSetReadsWritesAndCanBeUsed() {
        String dump = validDump();
        FrameSet fs = (FrameSet) CHardening.assertAccepted(TEST, 0, dump, "FrameSet");
        assertEquals(dump, ChannelText.toCString(fs));
        assertNotNull(fs.getFrame(FrameSet.AST__BASE));
        assertNotNull(fs.getFrame(FrameSet.AST__CURRENT));
        assertNotNull(fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT));
    }

    @Test
    void indicesOutOfRangeAreRefused() {
        String dump = validDump();
        String current = replace(dump, "Currnt = 2", "Currnt = 99"); // codespell:ignore currnt
        CHardening.assertRejected(TEST, 1, current, AstException.AST__FRSIN);
        CHardening.assertRejected(TEST, 2, insert(dump, "Nframe = 2\n", " Base = 99\n"), AstException.AST__FRSIN);
        CHardening.assertRejected(TEST, 3, insert(dump, "Nframe = 2\n", " Nod1 = 99\n"), AstException.AST__FRSIN);
        CHardening.assertRejected(TEST, 4, replace(dump, "Lnk2 = 1", "Lnk2 = 99"), AstException.AST__FRSIN);
        CHardening.assertRejected(TEST, 5, insert(dump, "Nframe = 2\n", " Vfr1 = 99\n"), AstException.AST__FRSIN);
    }

    /** Rust's {@code a_loop_of_mirrored_variants_is_reported}, which has C's message. */
    @Test
    void aLoopOfMirroredVariantsIsReported() {
        String cyc = insert(validDump(), "Nframe = 2\n", " Vfr1 = 2\n Vfr2 = 1\n");
        AstObject obj = CHardening.assertAccepted(TEST, 6, cyc, "FrameSet");
        AstException e = assertThrows(AstException.class, () -> obj.getC("Variant"));
        assertEquals(AstException.AST__FRSIN, e.getStatus());
        assertEquals(
                "astGetVarFrm(FrameSet): Invalid or corrupt FrameSet - the chain of mirrored Frames is not valid.",
                e.getMsgText());
    }
}
