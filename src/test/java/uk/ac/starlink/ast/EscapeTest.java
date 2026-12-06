package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.GrfEscape;

/**
 * A translation of jniast's {@code EscapeTest}: the escape sequences of AST text and the switch
 * that keeps them in a value read as a string. Its cases that draw through a Plot wait for Plot;
 * the same checks are made here on Frames.
 */
class EscapeTest {

    private static final String H2SO4 = "H%v50+2%v+SO%v50+4%v+";

    @AfterEach
    void escapesOff() {
        GrfEscape.setEscapes(false);
    }

    @Test
    void escapesAreStrippedUnlessSwitchedOn() {
        Frame f1 = new Frame(2);
        f1.setTitle(H2SO4);
        assertFalse(GrfEscape.getEscapes());
        assertEquals("H2SO4", f1.getTitle());
        GrfEscape.setEscapes(true);
        assertTrue(GrfEscape.getEscapes());
        assertEquals(H2SO4, f1.getTitle());
        GrfEscape.setEscapes(false);
        assertEquals("H2SO4", f1.getTitle());
    }

    @Test
    void findEscapesSplitsTextIntoStringsAndEscapes() {
        Object[] seq = {
            "H",
            new GrfEscape(GrfEscape.GRF__ESSUB, 50),
            "2",
            new GrfEscape(GrfEscape.GRF__ESSUB, -1),
            "SO",
            new GrfEscape(GrfEscape.GRF__ESSUB, 50),
            "4",
            new GrfEscape(GrfEscape.GRF__ESSUB, -1),
        };
        assertArrayEquals(seq, GrfEscape.findEscapes(H2SO4));
    }

    /** The types and values of C's {@code astFindEscape}. */
    @Test
    void findEscapesGivesCsTypesAndValues() {
        Object[] seq = GrfEscape.findEscapes("a%%b%^7+c%>12+d%<3+e%s+f%w2+g%f4+h%c5+i%t6+j%-k%+l%h+m%g+n");
        Object[] want = {
            "a",
            new GrfEscape(1, 0),
            "b",
            new GrfEscape(2, 7),
            "c",
            new GrfEscape(4, 12),
            "d",
            new GrfEscape(5, 3),
            "e",
            new GrfEscape(6, -1),
            "f",
            new GrfEscape(7, 2),
            "g",
            new GrfEscape(8, 4),
            "h",
            new GrfEscape(9, 5),
            "i",
            new GrfEscape(10, 6),
            "j",
            new GrfEscape(12, 0),
            "k",
            new GrfEscape(11, 0),
            "l",
            new GrfEscape(13, -1),
            "m",
            new GrfEscape(14, -1),
            "n",
        };
        assertArrayEquals(want, seq);
        assertArrayEquals(new Object[] {"100% sure"}, GrfEscape.findEscapes("100% sure"));
    }

    @Test
    void getTextRebuildsTheText() {
        StringBuilder sb = new StringBuilder();
        for (Object o : GrfEscape.findEscapes(H2SO4)) {
            if (o instanceof String) {
                sb.append((String) o);
            } else if (o instanceof GrfEscape) {
                sb.append(((GrfEscape) o).getText());
            } else {
                fail();
            }
        }
        assertEquals(H2SO4, sb.toString());
    }

    private static void checkText(int code, int value, String rep) {
        assertEquals(rep, new GrfEscape(code, value).getText());
    }

    @Test
    void codesHaveTheirTextualForm() {
        checkText(GrfEscape.GRF__ESPER, 0, "%%");
        checkText(GrfEscape.GRF__ESSUP, 1, "%^1+");
        checkText(GrfEscape.GRF__ESSUP, -1, "%^+");
        checkText(GrfEscape.GRF__ESSUB, 1, "%v1+");
        checkText(GrfEscape.GRF__ESSUB, -1, "%v+");
        checkText(GrfEscape.GRF__ESGAP, 1, "%>1+");
        checkText(GrfEscape.GRF__ESBAC, 1, "%<1+");
        checkText(GrfEscape.GRF__ESSIZ, 1, "%s1+");
        checkText(GrfEscape.GRF__ESSIZ, -1, "%s+");
        checkText(GrfEscape.GRF__ESWID, 1, "%w1+");
        checkText(GrfEscape.GRF__ESWID, -1, "%w+");
        checkText(GrfEscape.GRF__ESFON, 1, "%f1+");
        checkText(GrfEscape.GRF__ESFON, -1, "%f+");
        checkText(GrfEscape.GRF__ESCOL, 1, "%c1+");
        checkText(GrfEscape.GRF__ESCOL, -1, "%c+");
        checkText(GrfEscape.GRF__ESSTY, 1, "%t1+");
        checkText(GrfEscape.GRF__ESSTY, -1, "%t+");
        checkText(GrfEscape.GRF__ESPOP, 0, "%-");
        checkText(GrfEscape.GRF__ESPSH, 0, "%+");
    }

    @Test
    void theSwitchAppliesToIdsToo() {
        String tricky = "Axis %^50+ %s50+ one %s+ %^+";
        String tidy = "Axis   one  ";
        Frame frm = new Frame(1);
        frm.setID(tricky);
        GrfEscape.setEscapes(true);
        assertEquals(tricky, frm.getID());
        GrfEscape.setEscapes(false);
        assertEquals(tidy, frm.getID());
        frm.set("ID=" + tricky);
        GrfEscape.setEscapes(true);
        assertEquals(tricky, frm.getID());
        GrfEscape.setEscapes(false);
        assertEquals(tidy, frm.getID());
    }

    /** The typed getters give what getC gives, and the other readers see the value as set. */
    @Test
    void typedGettersStripLikeGetC() {
        String tricky = "Axis %^50+ %s50+ one %s+ %^+";
        String tidy = "Axis   one  ";
        Frame frm = new Frame(1);
        frm.setTitle(tricky);
        frm.setLabel(1, tricky);
        frm.setSymbol(1, tricky);
        frm.setIdent(tricky);
        assertEquals(tidy, frm.getTitle());
        assertEquals(tidy, frm.getLabel(1));
        assertEquals(tidy, frm.getSymbol(1));
        assertEquals(tidy, frm.getIdent());
        // A copy keeps the stored value, and so does the text dump.
        Frame copy = (Frame) frm.copy();
        GrfEscape.setEscapes(true);
        assertEquals(tricky, copy.getTitle());
        assertEquals(tricky, copy.getIdent());
    }

    @Test
    void settingLabelsWithEscapesOn() {
        GrfEscape.setEscapes(true);
        exerciseSet("LabelOne", "LabelTwo");
        exerciseSet("%%%%%%%%", "label %d %s");
        exerciseSet("label %d %s", "  %% %%x% %% ");
        assertTrue(GrfEscape.getEscapes());
    }

    private static void exerciseSet(String l1, String l2) {
        Frame frm = new Frame(2);
        frm.set("label(1)=" + l1 + ",label(2)=" + l2);
        assertEquals(l1, frm.getLabel(1));
        assertEquals(l2, frm.getLabel(2));
    }

    /** The switch is one for the whole program: set on one thread, it is seen on another. */
    @Test
    void theSwitchIsGlobalAndSafeAcrossThreads() throws InterruptedException {
        Frame frm = new Frame(1);
        frm.setTitle(H2SO4);
        GrfEscape.setEscapes(true);
        AtomicBoolean seen = new AtomicBoolean();
        String[] title = new String[1];
        Thread t = new Thread(() -> {
            seen.set(GrfEscape.getEscapes());
            title[0] = frm.getTitle();
            GrfEscape.setEscapes(false);
        });
        t.start();
        t.join();
        assertTrue(seen.get());
        assertEquals(H2SO4, title[0]);
        assertFalse(GrfEscape.getEscapes());
        assertNotEquals(H2SO4, frm.getTitle());
    }

    /** C's internal readers (astGetLabel, astGetDomain) see the text as stored; only astGetC strips. */
    @Test
    void internalReadersSeeTheStoredText() {
        Frame pixel = new Frame(2);
        Frame world = new Frame(2);
        world.setLabel(1, "AB%^5+C");
        world.setLabel(2, "DE%^5+F");
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(1, new UnitMap(2), world);
        FitsChan out = new FitsChan();
        out.setEncoding("FITS-WCS");
        out.write(fs);
        String header = String.join("\n", FitsHeaders.headerLines(out));
        assertTrue(header.contains("%^5+"), header);

        Frame a = new Frame(1);
        a.setDomain("A%^5+B");
        Frame same = new Frame(1);
        same.setDomain("A%^5+B");
        Frame stripped = new Frame(1);
        stripped.setDomain("AB");
        assertNotNull(a.convert(same, ""));
        assertNull(a.convert(stripped, ""));
    }

    /** A CmpFrame's composed default Domain is stripped of escapes like any other typed getter. */
    @Test
    void cmpFrameDefaultDomainIsStripped() {
        Frame a = new Frame(1);
        a.setDomain("A%^5+B");
        Frame b = new Frame(1);
        b.setDomain("C");
        assertEquals("AB-C", new CmpFrame(a, b).getDomain());
    }
}
