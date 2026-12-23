package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of C {@code ast_tester/teststc.c}: the Stc classes read from STC-X documents through
 * an XmlChan, their classes, Frames, attributes, bounds, AstroCoords elements, uncertainties,
 * transformations and overlaps. One test per C function, each C check an assertion whose message
 * names it ("Error 1a" and so on), in C's order; the documents are {@code
 * ast_tester/fixtures/programs/teststc/teststc_eg<N>.xml}.
 *
 * <p>Divergences from the C:
 *
 * <ul>
 *   <li>C runs the functions in one program and stops at the first failure; each is a test here.
 *   <li>C names some checks twice within a function (Example1's "Error 25b", Example2's and
 *       Example3's "Error 1b" and "Error 3d"); each message here adds what the check is about.
 *   <li>C's {@code astGetStcCoord} gives a KeyMap; jniast's {@link Stc#getStcCoord} gives an
 *       {@link AstroCoords}, whose fields are the KeyMap's entries. The size of the KeyMap is the
 *       number of fields that are set, and {@code astMapGet0A} or {@code astMapGet1C} finding no
 *       entry is the field being null.
 *   <li>C's {@code checkdump} writes the Object with {@code astToString} and reads it back with
 *       {@code astFromString}; here it is written by a Channel with the settings {@code
 *       astToString} uses ({@link ChannelText#toCString}) and read back by a default Channel.
 *   <li>{@code teststc_eg6.xml} to {@code teststc_eg10.xml} use the prefix {@code reg} without
 *       declaring it, which this library refuses ({@link #theUndeclaredRegDocumentsAreRefused});
 *       {@link #misc} reads them with the declaration added to the root element.
 *   <li>C compares a difference with a tolerance using {@code >}, so a NaN passes in C and fails
 *       here.
 * </ul>
 */
class TestStcCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** The lines of {@code teststc_eg<n>.xml}, without their newlines (C's {@code puteg}). */
    private static List<String> puteg(int n) {
        return CValues.lines(Fixtures.read("programs/teststc/teststc_eg" + n + ".xml"));
    }

    /**
     * The lines of {@code teststc_eg<n>.xml} with {@code xmlns:reg} declared on its root element.
     * The document uses the prefix {@code reg} without declaring it; C takes such an element as in
     * no namespace and reads it, while this library refuses the document, as Namespaces in XML 1.0
     * §5 (NSC Prefix Declared) requires. The readers find the elements by their local names, so
     * the declaration does not change what they read.
     */
    private static List<String> putegDeclaringReg(int n) {
        String name = "teststc_eg" + n + ".xml";
        return CValues.lines(IvoaReaderTest.declaringReg(Fixtures.read("programs/teststc/" + name), name));
    }

    /** What C's {@code xmlread} gives: the Object read and the XmlChan's warnings. */
    private static final class Read {
        final AstObject obj;
        final KeyMap warnings;

        Read(AstObject obj, KeyMap warnings) {
            this.obj = obj;
            this.warnings = warnings;
        }
    }

    /** Reads {@code lines} through a new XmlChan given the settings {@code opts} (C's {@code xmlread}). */
    private static Read xmlreadWith(List<String> lines, String opts) {
        XmlChan ch = XmlChanReadTest.readingLines(lines);
        if (!CValues.isBlank(opts)) {
            ch.set(opts);
        }
        try {
            AstObject obj = ch.read();
            assertNotNull(obj, "xmlread: Failed to read STC object from XmlChan.");
            return new Read(obj, ch.warnings());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The Object {@code lines} read to through a default XmlChan. */
    private static AstObject xmlread(List<String> lines) {
        return xmlreadWith(lines, " ").obj;
    }

    /** {@code obj} simplified (C's {@code astSimplify}). */
    private static AstObject simplify(AstObject obj) {
        return ((Mapping) obj).simplify();
    }

    /** {@code obj} negated and simplified twice, as each Example tests simplification. */
    private static AstObject negateSimplifyTwice(AstObject obj) {
        Region reg = (Region) obj;
        reg.negate();
        reg = (Region) reg.simplify();
        reg.negate();
        return reg.simplify();
    }

    /**
     * C's {@code checkdump}: {@code obj} written as {@code astToString} writes it, read back and
     * written again gives the same text, or else the Object read back overlaps {@code obj} as
     * identical.
     */
    private static void checkdump(AstObject obj, String text) {
        String s1 = ChannelText.toCString(obj);
        AstObject obj2 = ChannelText.read(s1);
        assertNotNull(obj2, text);
        String s2 = ChannelText.toCString(obj2);
        if (!s1.equals(s2)) {
            int overlap = ((Region) obj).overlap((Region) obj2);
            assertEquals(5, overlap, text + ": checkdump overlap: " + overlap);
        }
    }

    /** {@code s} without its trailing spaces. */
    private static String trimEnd(String s) {
        int n = s.length();
        while (n > 0 && s.charAt(n - 1) == ' ') {
            n--;
        }
        return s.substring(0, n);
    }

    /** C's {@code strcmpTrim} check of the attribute {@code attrib} of {@code obj}. */
    private static void assertAttr(AstObject obj, String attrib, String want, String what) {
        assertEquals(trimEnd(want), trimEnd(obj.getC(attrib)), what + ": " + attrib);
    }

    /** C's {@code fabs( got - want ) > tol} check, which fails the check {@code what}. */
    private static void near(String what, double got, double want, double tol) {
        assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " should be " + want + " within " + tol);
    }

    /**
     * The points whose axis values {@code in} gives, one array per axis (C's {@code
     * in[coord][point]}), transformed by {@code obj} (C's {@code astTranN}): the points {@code
     * inside} unchanged (else the check {@code errIn} fails) and every other point to bad values
     * (else {@code errOut} fails).
     */
    private static void checkTran(AstObject obj, double[][] in, int[] inside, String errIn, String errOut) {
        int ncoord = in.length;
        int npoint = in[0].length;
        double[] flat = new double[ncoord * npoint];
        for (int j = 0; j < ncoord; j++) {
            System.arraycopy(in[j], 0, flat, j * npoint, npoint);
        }
        double[] out = ((Mapping) obj).tranN(npoint, ncoord, flat, true, ncoord);
        for (int i = 0; i < npoint; i++) {
            boolean in1 = false;
            for (int k : inside) {
                in1 |= k == i;
            }
            for (int j = 0; j < ncoord; j++) {
                double got = out[j * npoint + i];
                String where = ": point " + (i + 1) + " axis " + (j + 1);
                if (in1) {
                    assertEquals(in[j][i], got, 0.0, errIn + where);
                } else {
                    assertEquals(BAD, got, 0.0, errOut + where);
                }
            }
        }
    }

    /**
     * C's {@code astConvert} from {@code from} to {@code to}: fails the check {@code errNone} if it
     * gives no FrameSet, and {@code errUnit} if its Mapping does not simplify to a UnitMap.
     */
    private static void convertsByUnitMap(AstObject from, Region to, String errNone, String errUnit) {
        FrameSet fs = ((Frame) from).convert(to, " ");
        assertNotNull(fs, errNone);
        Mapping m = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT).simplify();
        assertInstanceOf(UnitMap.class, m, errUnit);
    }

    /**
     * The number of entries of the AstroCoords KeyMap {@code ac} stands for (C's {@code
     * astMapSize}): one for each field that is set.
     */
    private static int mapSize(AstroCoords ac) {
        Object[] fields = {ac.getName(), ac.getValue(), ac.getError(), ac.getResolution(), ac.getSize(), ac.getPixSize()
        };
        int n = 0;
        for (Object f : fields) {
            if (f != null) {
                n++;
            }
        }
        return n;
    }

    /**
     * {@code teststc_eg6.xml} to {@code teststc_eg10.xml} use the prefix {@code reg} without declaring it, and are
     * refused.
     */
    @Test
    void theUndeclaredRegDocumentsAreRefused() {
        for (int n = 6; n <= 10; n++) {
            XmlChan ch = XmlChanReadTest.readingLines(puteg(n));
            AstException e = assertThrows(AstException.class, ch::read, "teststc_eg" + n);
            assertEquals(AstException.AST__XMLNM, e.getStatus(), "teststc_eg" + n + ": " + e.getMsgText());
        }
    }

    // teststc.c:186-257.
    @Test
    void misc() {
        AstObject obj1 = simplify(xmlread(putegDeclaringReg(6)));
        checkdump(obj1, "checkdump 1");

        AstObject obj2 = simplify(xmlread(putegDeclaringReg(7)));
        checkdump(obj2, "checkdump 2");

        int overlap = ((Region) obj1).overlap((Region) obj2);
        assertEquals(4, overlap, "Error 1: Overlap is " + overlap + " (should be 4)");

        obj2 = simplify(xmlread(putegDeclaringReg(8)));
        checkdump(obj2, "checkdump 3");

        overlap = ((Region) obj1).overlap((Region) obj2);
        assertEquals(3, overlap, "Error 2: Overlap is " + overlap + " (should be 3)");

        overlap = ((Region) obj2).overlap((Region) obj1);
        assertEquals(2, overlap, "Error 3: Overlap is " + overlap + " (should be 2)");

        obj2 = xmlread(putegDeclaringReg(9));
        overlap = ((Region) obj1).overlap((Region) obj2);
        assertEquals(1, overlap, "Error 4: Overlap is " + overlap + " (should be 1)");

        obj2 = xmlread(putegDeclaringReg(10));
        double[][] out = ((Mapping) obj2).tran2(1, new double[] {2.4958208}, new double[] {0.73303829}, true);
        assertTrue(
                out[0][0] == 2.4958208 && out[1][0] == 0.73303829, "Error 5: (" + out[0][0] + ", " + out[1][0] + ")");

        out = ((Mapping) obj2).tran2(1, new double[] {2.4958208}, new double[] {-0.73303829}, true);
        assertTrue(out[0][0] == BAD && out[1][0] == BAD, "Error 6: (" + out[0][0] + ", " + out[1][0] + ")");
    }

    // teststc.c:263-670.
    @Test
    void example1() {
        // An STCResourceProfile, read and simplified, written out and read back.
        AstObject obj = simplify(xmlread(puteg(1)));
        checkdump(obj, "checkdump 1");

        // Simplification tested by negating and simplifying twice.
        obj = negateSimplifyTwice(obj);

        assertInstanceOf(StcResourceProfile.class, obj, "Error 1");
        assertInstanceOf(Interval.class, ((Stc) obj).getStcRegion(), "Error 1a");

        // The time scale, origin and bounds, TT then TAI then TT.
        assertAttr(obj, "timescale", "TT", "Error 0a");
        near("Error 0b", obj.getD("TimeOrigin"), 51382.6666666, 1.0e-7);
        double[][] b = ((Region) obj).getRegionBounds();
        assertEquals(0.0, b[0][2], 0.0, "Error 0c");

        obj.set("timescale=tai");
        assertAttr(obj, "timescale", "TAI", "Error 0d");
        near("Error 0e", obj.getD("TimeOrigin"), 51382.6662941667, 1.0e-7);
        b = ((Region) obj).getRegionBounds();
        near("Error 0f", b[0][2], 0.0, 1.0e-6);

        obj.set("timescale=tt");
        obj = simplify(obj);
        assertAttr(obj, "timescale", "TT", "Error 0g");
        near("Error 0h", obj.getD("TimeOrigin"), 51382.6666666, 1.0e-7);
        b = ((Region) obj).getRegionBounds();
        near("Error 0i", b[0][2], 0.0, 1.0e-6);

        // Other tests.
        assertEquals(0.02, obj.getD("fillfactor"), 0.0, "Error 1b");
        assertAttr(obj, "ident", "AllSky-CXO", "Error 1c");
        assertAttr(obj, "domain(3)", "TIME", "Error 2");
        assertAttr(obj, "title(3)", "Time", "Error 2a");
        assertAttr(obj, "label(3)", "Modified Julian Date offset from 1999-07-23 16:00:00", "Error 2b");
        assertAttr(obj, "domain(1)", "SKY", "Error 3");
        assertAttr(obj, "system(1)", "ICRS", "Error 3a");
        assertAttr(obj, "label(1)", "Right ascension", "Error 3b");
        assertAttr(obj, "label(2)", "Declination", "Error 3c");
        assertAttr(obj, "title(2)", "Space", "Error 3d");
        assertAttr(obj, "domain(2)", "SKY", "Error 4");
        assertAttr(obj, "domain(4)", "SPECTRUM", "Error 5");
        assertAttr(obj, "system(4)", "ENER", "Error 5a");
        assertAttr(obj, "stdofrest", "Topocentric", "Error 5b");
        assertAttr(obj, "title(4)", "Energy (Topocentric)", "Error 5c");
        assertAttr(obj, "unit(4)", "keV", "Error 5d");
        assertEquals(4, obj.getI("naxes"), "Error 6");

        // Eight points, of which the third and sixth are inside.
        checkTran(
                obj,
                new double[][] {
                    {10.0, -10.0, 0.0, -1.0, 10.0, -10.0, 0.0, -1.0},
                    {10.0, 10.0, 0.0, 1.0, 10.0, 10.0, 0.0, 1.0},
                    {-0.1, 0.1, 100.0, -100.0, -1000.0, 1000.0, 10.0, -10.0},
                    {0.11, 0.11, 0.13, 0.13, 9.9, 9.9, 10.1, 10.1}
                },
                new int[] {2, 5},
                "Error 7",
                "Error 8");

        // The AstroCoords element.
        Stc stc = (Stc) obj;
        assertEquals(1, stc.getStcNCoord(), "Error 25");
        AstroCoords km = stc.getStcCoord(1);
        assertEquals(4, mapSize(km), "Error 25b: size of the AstroCoords KeyMap");

        // Its error Region.
        Region r = km.getError();
        assertNotNull(r, "Error 26");
        assertInstanceOf(Box.class, r, "Error 27");
        assertEquals(4, r.getI("naxes"), "Error 28");
        convertsByUnitMap(obj, r, "Error 29", "Error 30");
        b = r.getRegionBounds();
        double[] lbnd = b[0];
        double[] ubnd = b[1];
        near("Error 31a", lbnd[0], -2.42406841e-06, 0.0001e-6);
        near("Error 31b", ubnd[0], 2.42406841e-06, 0.0001e-6);
        near("Error 31c", lbnd[1], -2.42406841e-06, 0.0001e-6);
        near("Error 31d", ubnd[1], 2.42406841e-06, 0.0001e-6);
        near("Error 31e", 0.5 * (ubnd[2] + lbnd[2]), 0.0, 1.0e-10);
        near("Error 31e2", 0.5 * (ubnd[2] - lbnd[2]), 0.578703703718e-09, 1.0e-15);
        near("Error 31g", lbnd[3], 5.01, 0.00001);
        near("Error 31h", ubnd[3], 5.11, 0.00001);

        // The axis names.
        String[] names = km.getName();
        assertNotNull(names, "Error 32");
        assertEquals(4, names.length, "Error 33");
        assertEquals("Position", names[0], "Error 34a");
        assertEquals("Position", names[1], "Error 34b");
        assertEquals("Time", names[2], "Error 34c");
        assertEquals("Energy", names[3], "Error 34d");

        // Its resolution Region.
        r = km.getResolution();
        assertNotNull(r, "Error 35");
        assertInstanceOf(Box.class, r, "Error 36");
        assertEquals(4, r.getI("naxes"), "Error 37");
        convertsByUnitMap(obj, r, "Error 38", "Error 39");
        b = r.getRegionBounds();
        lbnd = b[0];
        ubnd = b[1];
        near("Error 40a", lbnd[0], -1.2120342e-06, 0.0001e-6);
        near("Error 40b", ubnd[0], 1.2120342e-06, 0.0001e-6);
        near("Error 40c", lbnd[1], -1.2120342e-06, 0.0001e-6);
        near("Error 40d", ubnd[1], 1.2120342e-06, 0.0001e-6);
        near("Error 40e", 86400.0 * (ubnd[2] - lbnd[2]), 1.6e-5, 1.0e-10);
        near("Error 40f", 0.5 * (ubnd[2] + lbnd[2]), 0.0, 1.0e-10);
        near("Error 40g", lbnd[3], 5.05, 0.00001);
        near("Error 40h", ubnd[3], 5.07, 0.00001);

        // Its size Region.
        r = km.getSize();
        assertNotNull(r, "Error 41");
        assertInstanceOf(Box.class, r, "Error 42");
        assertEquals(4, r.getI("naxes"), "Error 43");
        convertsByUnitMap(obj, r, "Error 44", "Error 45");
        b = r.getRegionBounds();
        lbnd = b[0];
        ubnd = b[1];
        near("Error 46a", lbnd[0], -0.00242406841, 0.01e-6);
        near("Error 46b", ubnd[0], 0.00242406841, 0.01e-6);
        near("Error 46c", lbnd[1], -0.00242406841, 0.01e-6);
        near("Error 46d", ubnd[1], 0.00242406841, 0.01e-6);
        near("Error 46e", 86400.0 * (ubnd[2] - lbnd[2]), 1000.0, 1.0e-10);
        near("Error 46f", 0.5 * (ubnd[2] + lbnd[2]), 0.0, 1.0e-10);
        near("Error 46g", lbnd[3], 4.06, 0.001);
        near("Error 46h", ubnd[3], 6.06, 0.001);

        // A copy given the Epoch 2005 while not Adaptive, then changed to galactic coordinates.
        AstObject obj2 = obj.copy();
        obj2.setL("Adaptive", 0);
        obj2.setC("epoch", "2005");
        obj2.clear("Adaptive");
        obj2.setC("system(1)", "galactic");

        Stc stc2 = (Stc) obj2;
        assertEquals(1, stc2.getStcNCoord(), "Error 25b: number of AstroCoords in the galactic copy");
        km = stc2.getStcCoord(1);
        assertEquals(3, mapSize(km), "Error 25bb");

        // Its error Region, mapped into galactic coordinates.
        r = km.getError();
        assertNotNull(r, "Error 26b");
        assertInstanceOf(Prism.class, r, "Error 27b");
        assertEquals(4, r.getI("naxes"), "Error 28b");
        convertsByUnitMap(obj2, r, "Error 29b", "Error 30b");
        b = r.getRegionBounds();
        lbnd = b[0];
        ubnd = b[1];
        near("Error 31ab", lbnd[0], 1.68139639, 1.0e-7);
        near("Error 31bb", ubnd[0], 1.68140922, 1.0e-7);
        near("Error 31cb", lbnd[1], -1.05049161, 1.0e-7);
        near("Error 31db", ubnd[1], -1.05048523, 1.0e-7);
        near("Error 31eb", 0.5 * 86400.0 * (ubnd[2] - lbnd[2]), 5.0e-5, 1.0e-10);
        near("Error 31fb", 0.5 * 86400.0 * (ubnd[2] + lbnd[2]), 0.0, 1.0e-10);
        near("Error 31gb", lbnd[3], 5.01, 0.000001);
        near("Error 31hb", ubnd[3], 5.11, 0.000001);

        // After changing the system, the axis names are not present.
        assertNull(km.getName(), "Error 32b");

        // The uncertainty.
        Region unc = ((Region) obj).getUnc(true);
        assertNotNull(unc, "Error 9");
        assertNull(unc.getUnc(false), "Error 9a");
        b = unc.getRegionBounds();
        lbnd = b[0];
        ubnd = b[1];
        near("Error 10", lbnd[0], -2.42406841e-06, 0.0000001e-06);
        near("Error 11", lbnd[1], -2.42406841e-06, 0.0000001e-06);
        near("Error 13", lbnd[3], 0.07, 0.0001);
        near("Error 14", ubnd[0], 2.42406841e-06, 0.0000001e-06);
        near("Error 15", ubnd[1], 2.42406841e-06, 0.0000001e-06);
        near("Error 17", ubnd[3], 0.17, 0.0001);

        try {
            obj.setC("Unit(4)", "J");
        } catch (AstException e) {
            fail("Error 20: " + e.getMsgText());
        }

        // Tests on reference values.
        assertFalse(obj.test("RefRA(4)"), "Error 21");
        assertFalse(obj.test("RefDec(4)"), "Error 22");
    }

    // teststc.c:676-720.
    @Test
    void example1b() {
        // Strict gives AST__BADIN.
        XmlChan ch = XmlChanReadTest.readingLines(puteg(1));
        ch.set("Strict=1");
        try {
            ch.read();
            fail("Error 1: no error");
        } catch (AstException e) {
            assertEquals(AstException.AST__BADIN, e.getStatus(), "Error 1: " + e.getMsgText());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        // Without Strict there are warnings.
        KeyMap warns = xmlreadWith(puteg(1), "Strict=0").warnings;
        assertNotNull(warns, "Error 2");
        assertEquals(5, warns.mapSize(), "Error 3");
        String value = warns.mapGet0C("Warning_1");
        assertNotNull(value, "Error 4");
        String expected = "astRead(XmlChan): Warning whilst reading a Position2D element: "
                + "contains more than one <Size> element. AST can only use the first";
        assertTrue(value.startsWith(expected), "Error 5: " + value);
    }

    /** The RA and Dec values of the twelve points of Example2 and Example3. */
    private static final double[] RA12 = {
        4.71238, 4.71240, 4.71238, 4.71238, 4.71238, 4.71238, 1.5709, 1.5707, 1.5709, 1.5709, 1.5709, 1.5709
    };

    private static final double[] DEC12 = {
        1.2216, 1.2216, 1.2218, 1.2216, 1.2216, 1.2216, 0.3492, 0.3492, 0.3490, 0.3492, 0.3492, 0.3492
    };

    private static final double[] REDSHIFT12 = {
        9999.9, 9999.9, 9999.9, 9999.9, 9999.9, 10000.1, 5000, 5000, 5000, 5000, 5000, 1000
    };

    // teststc.c:726-895.
    @Test
    void example2() {
        AstObject obj = simplify(xmlread(puteg(2)));
        obj = negateSimplifyTwice(obj);
        checkdump(obj, "checkdump 1");

        assertInstanceOf(StcCatalogEntryLocation.class, obj, "Error 1");
        assertInstanceOf(Interval.class, ((Stc) obj).getStcRegion(), "Error 1a");
        assertNull(((Region) obj).getUnc(false), "Error 1b: the Stc has an uncertainty");

        // Other tests.
        assertEquals(5, obj.getI("naxes"), "Error 1ab");
        assertEquals(1.0, obj.getD("fillfactor"), 0.0, "Error 1b: fillfactor");
        assertAttr(obj, "ident", "RA6-18hDec20-70deg", "Error 1c");
        assertAttr(obj, "domain(3)", "TIME", "Error 2");
        assertAttr(obj, "title(3)", "Julian Date [TT] offset from 1968-05-23 12:00:00", "Error 2a");
        assertAttr(obj, "label(3)", "Julian Date offset from 1968-05-23 12:00:00", "Error 2b");
        assertAttr(obj, "domain(1)", "SKY", "Error 3");
        assertAttr(obj, "system(1)", "FK4", "Error 3a");
        assertAttr(obj, "label(1)", "Right ascension", "Error 3b");
        assertAttr(obj, "label(2)", "Declination", "Error 3c");
        assertAttr(obj, "title(2)", "PosEq", "Error 3d: title(2)");
        assertEquals(1950.0, obj.getD("Equinox"), 0.0, "Error 3d: Equinox");
        assertAttr(obj, "domain(2)", "SKY", "Error 4");
        assertAttr(obj, "domain(4)", "SPECTRUM", "Error 5");
        assertAttr(obj, "system(4)", "WAVE", "Error 5a");
        assertAttr(obj, "stdofrest", "Topocentric", "Error 5b");
        assertFalse(obj.test("title(4)"), "Error 5c");
        assertEquals(5, obj.getI("naxes"), "Error 6");
        assertAttr(obj, "domain(5)", "REDSHIFT", "Error 6a");
        assertAttr(obj, "system(5)", "VOPT", "Error 6b");
        assertAttr(obj, "label(5)", "Optical velocity", "Error 6c");
        assertAttr(obj, "unit(5)", "km/s", "Error 6d");
        assertAttr(obj, "unit(4)", "Angstrom", "Error 6e");

        // Twelve points, of which the first, seventh and twelfth are inside.
        checkTran(
                obj,
                new double[][] {
                    RA12,
                    DEC12,
                    {1, 1, 1, -0.6, 1, 1, 999.6, 999.6, 999.6, 1000.4, 999.6, 999.6},
                    {6499.9, 6499.9, 6499.9, 6499.9, 6500.1, 6499.9, 5000.1, 5000.1, 5000.1, 5000.1, 4999.9, 5000.1},
                    REDSHIFT12
                },
                new int[] {0, 6, 11},
                "Error 7",
                "Error 8");

        // Tests on reference values.
        assertFalse(obj.test("RefRA(4)"), "Error 9");
        assertFalse(obj.test("RefDec(4)"), "Error 10");
        assertFalse(obj.test("RestFreq(5)"), "Error 14");
    }

    // teststc.c:901-1094.
    @Test
    void example3() {
        AstObject obj = simplify(xmlread(puteg(3)));
        obj = negateSimplifyTwice(obj);
        checkdump(obj, "checkdump 1");

        assertInstanceOf(StcCatalogEntryLocation.class, obj, "Error 1");
        Region reg = ((Stc) obj).getStcRegion();
        assertInstanceOf(Interval.class, reg, "Error 1a: " + reg.getC("Class"));
        assertNull(((Region) obj).getUnc(false), "Error 1b: the Stc has an uncertainty");
        assertEquals(5, obj.getI("naxes"), "Error 1ab");

        // The rest frequency of the redshift axis is 5000 Angstrom.
        near("Error A1", obj.getD("restfreq(5)"), 599584.916, 0.001);

        // The epoch of every axis is JD 2440000.
        near("Error B1", obj.getD("epoch(1)"), 1968.39212, 0.00001);
        near("Error B2", obj.getD("epoch(2)"), 1968.39212, 0.00001);
        near("Error B3", obj.getD("epoch(3)"), 1968.39212, 0.00001);
        near("Error B4", obj.getD("epoch(4)"), 1968.39212, 0.00001);
        near("Error B5", obj.getD("epoch(5)"), 1968.39212, 0.00001);

        // Other tests.
        assertEquals(1.0, obj.getD("fillfactor"), 0.0, "Error 1b: fillfactor");
        assertAttr(obj, "ident", "RA6-18hDec20-70deg", "Error 1c");
        assertAttr(obj, "domain(3)", "TIME", "Error 2");
        assertAttr(obj, "label(3)", "Julian Date offset from 1968-05-23 12:00:00", "Error 2b");
        assertAttr(obj, "domain(1)", "SKY", "Error 3");
        assertAttr(obj, "system(1)", "FK4", "Error 3a");
        assertAttr(obj, "label(1)", "Right ascension", "Error 3b");
        assertAttr(obj, "label(2)", "Declination", "Error 3c");
        assertAttr(obj, "title(2)", "PosEq", "Error 3d: title(2)");
        assertEquals(1950.0, obj.getD("Equinox"), 0.0, "Error 3d: Equinox");
        assertAttr(obj, "domain(2)", "SKY", "Error 4");
        assertAttr(obj, "domain(4)", "SPECTRUM", "Error 5");
        assertAttr(obj, "system(4)", "WAVE", "Error 5a");
        assertAttr(obj, "stdofrest", "Topocentric", "Error 5b");
        assertFalse(obj.test("title(4)"), "Error 5c");
        assertEquals(5, obj.getI("naxes"), "Error 6");
        assertAttr(obj, "domain(5)", "REDSHIFT", "Error 6a");
        assertAttr(obj, "system(5)", "VOPT", "Error 6b");
        assertAttr(obj, "label(5)", "Optical velocity", "Error 6c");
        assertAttr(obj, "unit(5)", "km/s", "Error 6d");
        assertAttr(obj, "unit(4)", "Angstrom", "Error 6e");

        // Twelve points, of which the first, seventh and twelfth are inside.
        checkTran(
                obj,
                new double[][] {
                    RA12,
                    DEC12,
                    {0.0, 0.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.0, 0.0, 39999.4, 0.0, 0.0},
                    {5000, 5000, 5000, 5000, 6500.1, 5000, 5000, 5000, 5000, 5000, 4999.9, 5000},
                    REDSHIFT12
                },
                new int[] {0, 6, 11},
                "Error 7",
                "Error 8");

        // Tests on reference values.
        assertFalse(obj.test("RefRA(4)"), "Error 9");
        assertFalse(obj.test("RefDec(4)"), "Error 10");
        assertTrue(obj.test("Epoch(4)"), "Error 11");
        assertTrue(obj.test("Epoch(1)"), "Error 12");
        assertTrue(obj.test("Epoch(2)"), "Error 13");
        assertTrue(obj.test("RestFreq(5)"), "Error 14");
    }

    // teststc.c:1100-1262.
    @Test
    void example4() {
        AstObject obj = simplify(xmlread(puteg(4)));
        obj = negateSimplifyTwice(obj);
        checkdump(obj, "checkdump 1");

        assertInstanceOf(StcSearchLocation.class, obj, "Error 1");
        assertInstanceOf(Prism.class, ((Stc) obj).getStcRegion(), "Error 1a");
        assertNull(((Region) obj).getUnc(false), "Error 1b: the Stc has an uncertainty");

        // Other tests.
        assertEquals(4, obj.getI("naxes"), "Error 1ab");
        assertEquals(1.0, obj.getD("fillfactor"), 0.0, "Error 1b: fillfactor");
        assertAttr(obj, "ident", "M81", "Error 1c");
        assertAttr(obj, "domain(3)", "TIME", "Error 2");
        assertAttr(obj, "label(3)", "Modified Julian Date offset from 1900-01-01", "Error 2b");
        assertAttr(obj, "domain(1)", "SKY", "Error 3");
        assertAttr(obj, "system(1)", "ICRS", "Error 3a");
        assertAttr(obj, "label(1)", "Right ascension", "Error 3b");
        assertAttr(obj, "label(2)", "Declination", "Error 3c");
        assertAttr(obj, "title(2)", "Equatorial", "Error 3d");
        assertFalse(obj.test("Equinox"), "Error 3d2");
        assertAttr(obj, "domain(2)", "SKY", "Error 4");
        assertAttr(obj, "domain(4)", "SPECTRUM", "Error 5");
        assertAttr(obj, "system(4)", "WAVE", "Error 5a");
        assertAttr(obj, "stdofrest", "Barycentric", "Error 5b");
        assertAttr(obj, "title(4)", "Wavelength", "Error 5c");
        assertEquals(4, obj.getI("naxes"), "Error 6");
        assertAttr(obj, "unit(4)", "Angstrom", "Error 6e");

        Frame frm = ((Region) obj).getRegionFrame();
        assertAttr(frm, "Ident", "ICRS-TT-BARY", "Error 7");

        // Tests on reference values.
        assertFalse(obj.test("RefRA(4)"), "Error 9");
        assertFalse(obj.test("RefDec(4)"), "Error 10");
        assertFalse(obj.test("RestFreq(4)"), "Error 14");
        near("Error 12b", obj.getD("Epoch(3)"), 1900.00051056532, 0.0001);
        near("Error 12c", obj.getD("TimeOrigin"), 15020.0, 0.0001);

        // Twelve points, of which the first and seventh are inside.
        checkTran(
                obj,
                new double[][] {
                    {
                        2.51126532207628, 2.5094191311777, 2.51126532207628,
                        2.51126532207628, 2.5094191311777, 2.51126532207628,
                        2.51682141503858, 2.51524001365674, 2.51682141503858,
                        2.51682141503858, 2.51524001365674, 2.51682141503858
                    },
                    {
                        1.22218015796595, 1.22248014367694, 1.22218015796595,
                        1.22218015796595, 1.22248014367694, 1.22218015796595,
                        1.18868060989363, 1.18830732379242, 1.18868060989363,
                        1.18868060989363, 1.18830732379242, 1.18868060989363
                    },
                    {0.01, 0.01, 0.01, -0.2, -0.2, -0.2, 0.01, 0.01, 0.01, -0.2, -0.2, -0.2},
                    {4001, 4001, 3999, 4001, 4001, 3999, 6999, 6999, 7001, 6999, 6999, 7001}
                },
                new int[] {0, 6},
                "Error 13c",
                "Error 14c");
    }

    // teststc.c:1268-1406.
    @Test
    void example5() {
        AstObject obj = xmlread(puteg(5));
        checkdump(obj, "checkdump 2");
        obj = simplify(obj);
        obj = negateSimplifyTwice(obj);
        checkdump(obj, "checkdump 1");

        assertInstanceOf(StcObsDataLocation.class, obj, "Error 1");
        assertInstanceOf(Prism.class, ((Stc) obj).getStcRegion(), "Error 1a");

        // Other tests.
        assertEquals(1.0, obj.getD("fillfactor"), 0.0, "Error 1b");
        assertAttr(obj, "ident", "M81", "Error 1c");
        assertAttr(obj, "domain(3)", "TIME", "Error 2");
        assertAttr(obj, "label(3)", "Modified Julian Date offset from 2004-07-15 08:23:56", "Error 2b");
        assertAttr(obj, "domain(1)", "SKY", "Error 3");
        assertAttr(obj, "system(1)", "ICRS", "Error 3a");
        assertAttr(obj, "label(1)", "Right ascension", "Error 3b");
        assertAttr(obj, "label(2)", "Declination", "Error 3c");
        assertAttr(obj, "title(2)", "Equatorial", "Error 3d");
        assertAttr(obj, "domain(2)", "SKY", "Error 4");
        assertAttr(obj, "domain(4)", "SPECTRUM", "Error 5");
        assertAttr(obj, "system(4)", "WAVE", "Error 5a");
        assertAttr(obj, "stdofrest", "Topocentric", "Error 5b");
        assertAttr(obj, "title(4)", "Wavelength", "Error 5c");
        assertAttr(obj, "unit(4)", "Angstrom", "Error 5d");
        assertEquals(4, obj.getI("naxes"), "Error 6");

        // The bounds of the Region, the centre in place of the lower bound as C computes it.
        double[][] b = ((Region) obj).getRegionBounds();
        double[] lbnd = b[0];
        double[] ubnd = b[1];
        for (int i = 0; i < 4; i++) {
            lbnd[i] = 0.5 * (lbnd[i] + ubnd[i]);
        }
        near("Error 10", lbnd[0], 2.59858948190075, 1e-06);
        near("Error 11", lbnd[1], 1.20541670934471, 1e-06);
        near("Error 12", lbnd[2], 0.0, 1e-5);
        near("Error 13", lbnd[3], 4600, 0.0001);
        near("Error 14", ubnd[0], 2.61080678666471, 1e-06);
        near("Error 15", ubnd[1], 1.2097800324747, 1e-06);
        near("Error 16", ubnd[2], 380.0, 1e-5);
        near("Error 17", ubnd[3], 4800, 0.0001);

        assertAttr(obj, "ObsLon", "W111:35:39.84", "Error 18");
        assertAttr(obj, "ObsLat", "N31:57:30.96", "Error 19");

        // The uncertainty.
        Region unc = ((Region) obj).getUnc(true);
        assertNotNull(unc, "Error 20");
        b = unc.getRegionBounds();
        lbnd = b[0];
        ubnd = b[1];
        for (int i = 0; i < 4; i++) {
            lbnd[i] = 0.5 * (lbnd[i] + ubnd[i]);
        }
        near("Error 21", lbnd[0], 2.59858948190075, 1e-05);
        near("Error 22", lbnd[1], 1.20541670934471, 1e-05);
        near("Error 23", lbnd[2], 0.0, 1.0e-05);
        near("Error 24", lbnd[3], 4600.0, 0.0001);
        near("Error 25", ubnd[0], 2.59859209989462, 1e-05);
        near("Error 26", ubnd[1], 1.20541932733859, 1e-05);
        near("Error 27", ubnd[2], 0.380314321262176e-03, 1e-05);
        near("Error 28", ubnd[3], 4600.0002, 0.000001);
    }
}
