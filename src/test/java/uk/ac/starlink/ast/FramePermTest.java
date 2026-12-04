package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testframeperm.c}: a Frame or CmpFrame read from a dump whose
 * axis permutation is not a permutation of its axes is refused with AST__PRMIN, and a valid
 * permuted Frame, CmpFrame or FrameSet loads and writes back unchanged.
 *
 * <p>The C test checks only the status; the messages are checked too, against C's as {@link
 * CHardening} records them. Each dump is checked to be the one the C test read.
 */
class FramePermTest {

    private static final String TEST = "testframeperm";

    @Test
    void invalidPermutationsAreRefused() {
        CHardening.assertRejected(
                TEST, 0, " Begin Frame\n Naxes = 2\n Prm1 = 6\n Prm2 = 1\n End Frame\n", AstException.AST__PRMIN);
        CHardening.assertRejected(
                TEST, 1, " Begin Frame\n Naxes = 2\n Prm1 = 100000\n Prm2 = 1\n End Frame\n", AstException.AST__PRMIN);
        CHardening.assertRejected(
                TEST, 2, " Begin Frame\n Naxes = 2\n Prm1 = 0\n Prm2 = 2\n End Frame\n", AstException.AST__PRMIN);
        CHardening.assertRejected(
                TEST, 3, " Begin Frame\n Naxes = 2\n Prm1 = 1\n Prm2 = 1\n End Frame\n", AstException.AST__PRMIN);
    }

    @Test
    void aPermutedFrameReadsAndWritesTheSame() {
        Frame f = new Frame(3);
        f.permAxes(new int[] {3, 1, 2});
        String dump1 = ChannelText.toCString(f);
        AstObject obj = CHardening.assertAccepted(TEST, 4, dump1, "Frame");
        assertEquals(dump1, ChannelText.toCString(obj));
    }

    /** A class whose number of axes is not known while its Frame part is loaded still loads. */
    @Test
    void aCmpFrameLoads() {
        CmpFrame cmp = new CmpFrame(new Frame(1), new Frame(1));
        CHardening.assertAccepted(TEST, 5, ChannelText.toCString(cmp), "CmpFrame");
    }

    /**
     * A CmpFrame's own permutation ({@code Axp}) is checked as a Frame's is: a valid one loads,
     * writes back unchanged and can be used, and one out of range is refused.
     */
    @Test
    void aPermutedCmpFrameReadsAndAnInvalidOneIsRefused() {
        Frame a = new Frame(1);
        a.setDomain("A");
        Frame b = new Frame(1);
        b.setDomain("B");
        CmpFrame cmp = new CmpFrame(a, b);
        cmp.permAxes(new int[] {2, 1});
        String dump1 = ChannelText.toCString(cmp);
        AstObject obj = CHardening.assertAccepted(TEST, 6, dump1, "CmpFrame");
        assertEquals(dump1, ChannelText.toCString(obj));
        ((Frame) obj).norm(new double[] {0.1, 0.2});

        int at = dump1.indexOf("Axp1 = ") + "Axp1 = ".length();
        String bad = dump1.substring(0, at) + "9" + dump1.substring(at + 1);
        CHardening.assertRejected(TEST, 7, bad, AstException.AST__PRMIN);
    }

    @Test
    void aFrameSetLoads() {
        FrameSet fs = new FrameSet(new Frame(2));
        CHardening.assertAccepted(TEST, 8, ChannelText.toCString(fs), "FrameSet");
    }
}
