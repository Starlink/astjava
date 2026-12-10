package uk.ac.starlink.ast.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.KeyMap;
import uk.ac.starlink.ast.SkyFrame;

/**
 * Calls the parts of KeyMap's C interface that jniast lacks from outside the package, with expected values from
 * {@code ast_tester/testkeymap.c}, cited by line.
 * C has no check of {@code astMapPut0B}, {@code astMapPut1B}, {@code astMapPut1F} or the element calls for the
 * types {@code S}, {@code B} and {@code F}; those are written and read back to the same value.
 */
class KeyMapPublicApiTest {

    /** Scalar puts and gets: testkeymap.c lines 990 to 995, 1000, 1103 to 1130 and 529 to 548. */
    @Test
    void scalars() {
        KeyMap km = new KeyMap();
        km.mapPut0S("Freds", (short) 1999, "com 1");
        km.mapPut0K("Fredk", 1999L, "com 1");
        km.mapPut0F("Fredr", 1999.9f, "com2 ");
        assertEquals((short) 1999, km.mapGet0S("Freds")); // line 1110
        assertEquals(1999L, km.mapGet0K("Fredk")); // line 1103
        assertEquals(1999.9f, km.mapGet0F("Fredr")); // line 1124
        assertNull(km.mapGet0F("absent"));
        assertNull(km.mapGet0S("absent"));
        assertNull(km.mapGet0K("absent"));
        assertNull(km.mapGet0B("absent"));

        // A byte holds 0 to 255; a double beyond the range saturates (lines 536 and 545).
        km.mapPut0D("BIG", 5000000100.0, " ");
        km.mapPut0D("NEG", -5000000100.0, " ");
        assertEquals(255, km.mapGet0B("BIG"));
        assertEquals(0, km.mapGet0B("NEG"));
        assertEquals(Short.MAX_VALUE, km.mapGet0S("BIG")); // line 529
        km.mapPut0B("Byte", 200, " ");
        assertEquals(200, km.mapGet0B("Byte"));
        km.mapPut0B("Wrapped", -1, " ");
        assertEquals(255, km.mapGet0B("Wrapped"));
    }

    /** Vector puts and gets: testkeymap.c lines 1330, 2054 and 2070 to 2085, which give the K values. */
    @Test
    void vectors() {
        KeyMap km = new KeyMap();
        km.mapPut1S("Freds", new short[] {1999, 0}, "com 1"); // line 1330
        assertEquals(2, km.mapLength("Freds")); // line 1332
        assertArrayEquals(new short[] {1999, 0}, km.mapGet1S("Freds"));
        long[] kvec = {-Integer.MAX_VALUE, 10L * Integer.MIN_VALUE};
        km.mapPut1K("AAA", kvec, "com 1"); // line 2054
        assertArrayEquals(kvec, km.mapGet1K("AAA")); // lines 2070 to 2080
        km.mapPut1B("Bytes", new int[] {1, 255, 256, -1}, " ");
        assertArrayEquals(new int[] {1, 255, 0, 255}, km.mapGet1B("Bytes"));
        km.mapPut1F("Floats", new float[] {1.0f, -1999.9f}, " ");
        assertArrayEquals(new float[] {1.0f, -1999.9f}, km.mapGet1F("Floats"));
        assertNull(km.mapGet1F("absent"));
    }

    /** Element puts and gets: testkeymap.c lines 1621 to 1645, 1750 to 1759 and 2032 to 2077. */
    @Test
    void elements() {
        KeyMap km = new KeyMap();
        km.mapPut1I("Fredi", new int[] {1, 2}, "com 1");
        km.mapPutElemI("Fredi", 0, -1); // line 1621
        assertEquals(-1, km.mapGetElemI("Fredi", 0)); // line 1622
        km.mapPutElemI("Fredi", 9, -2); // beyond the end appends, line 1630
        assertEquals(-2, km.mapGetElemI("Fredi", 2)); // line 1631
        km.mapPutElemI("Fredi", -1, -3); // line 1639
        assertEquals(-3, km.mapGetElemI("Fredi", 3)); // line 1640
        assertEquals(4, km.mapLength("Fredi")); // line 1646

        for (double d : new double[] {1.0, 2.0, 3.0, 4.0, 15.0}) {
            km.mapPutElemD("HHH", -1, d); // lines 2035 to 2039
        }
        assertEquals(5, km.mapLength("HHH")); // line 2040
        assertEquals(15.0, km.mapGetElemD("HHH", 4));

        km.mapPut0C(" B ", "NO", " ");
        km.mapPutElemC(" B ", 2, "YES YES"); // line 1751
        assertEquals(2, km.mapLength(" B")); // line 1753
        assertEquals("YES YES", km.mapGetElemC(" B ", 1)); // line 1756

        km.mapPut1K("AAA", new long[] {-Integer.MAX_VALUE, 10L * Integer.MIN_VALUE}, " ");
        km.mapPutElemI("AAA", -1, 1); // line 2055
        km.mapPutElemK("AAA", -1, 1L); // line 2056
        assertEquals(4, km.mapLength("AAA")); // line 2057
        assertEquals(10L * Integer.MIN_VALUE, km.mapGetElemK("AAA", 1)); // line 2063
        assertEquals(1L, km.mapGetElemK("AAA", 3));

        km.mapPutElemS("S", 0, (short) 7);
        assertEquals((short) 7, km.mapGetElemS("S", 0));
        km.mapPutElemB("B", 0, 255);
        assertEquals(255, km.mapGetElemB("B", 0));
        km.mapPutElemF("F", 0, 2.5f);
        assertEquals(2.5f, km.mapGetElemF("F", 0));

        SkyFrame sky = new SkyFrame();
        km.mapPutElemA("A", 0, sky);
        assertSame(sky, km.mapGetElemA("A", 0)); // line 1659
        assertNull(km.mapGetElemA("NOSUCH", 0));
        km.mapPutElemA("A", 1, null);
        assertNull(km.mapGetElemA("A", 1));
    }

    /** Undefined keys, MapDefined, LenC and GetC: testkeymap.c lines 1004 to 1021, 1141 to 1155, 1390, 1517 to 1527 and 1932 to 1945. */
    @Test
    void definedLenCAndGetC() {
        KeyMap km = new KeyMap();
        km.mapPut0I("Fredi", 1999, "com 1");
        km.mapPut0C("Fredc", "Hello", " ");
        km.mapPut0A("Freda", new SkyFrame(), " ");
        assertTrue(km.mapDefined("Freda")); // line 1004
        assertEquals(4, km.mapLenC("Fredi")); // line 1008
        assertEquals(0, km.mapLenC("Freda")); // line 1013
        assertEquals(5, km.mapLenC("Fredc")); // line 1018
        assertEquals("Hello", km.mapGetC("Fredc")); // line 1142
        km.mapPut1C("Fredc", new String[] {"Hello", " ", "  Hello"}, " ");
        assertEquals(7, km.mapLenC("Fredc")); // line 1390
        assertEquals("(Hello, ,  Hello)", km.mapGetC("Fredc")); // line 1519
        assertNull(km.mapGetC("absent"));

        km.mapPutU("GG", "A comment"); // line 1932
        assertFalse(km.mapDefined("GG")); // line 1933
        assertTrue(km.mapHasKey("GG")); // line 1945
        assertNull(km.mapGet0S("GG")); // line 1937
        km.mapPut0I("GG", 0, " ");
        assertTrue(km.mapDefined("GG"));
    }

    /** Rename and copy: testkeymap.c lines 1966 to 1983, 2007 to 2025 and 1787. */
    @Test
    void renameAndCopy() {
        KeyMap km = new KeyMap();
        km.mapPut0I("GG", 0, " ");
        km.mapRename("GG", "GGNEW"); // line 1966
        assertFalse(km.mapHasKey("GG")); // line 1967
        assertEquals(0, km.mapGet0I("GGNEW")); // line 1969
        km.mapRename("GGNEW", "GG"); // line 1975
        assertFalse(km.mapHasKey("GGNEW")); // line 1976
        assertEquals(0, km.mapGet0I("GG")); // line 1978

        KeyMap src = new KeyMap();
        src.mapPut0C("bb1", "No", " "); // line 2003
        src.mapPut0I("aa2", 20, " ");
        KeyMap dst = new KeyMap();
        dst.mapPut0C("aa1", "Yes", " "); // lines 1995 and 1996
        dst.mapPut0I("aa2", 2, " ");
        dst.mapPut0A("aa3", new KeyMap(), " ");
        dst.mapCopyEntry("bb1", src, false); // line 2007
        assertEquals(4, dst.mapSize()); // line 2008
        assertEquals("No", dst.mapGet0C("bb1")); // line 2011
        dst.mapCopyEntry("absent", src, false);
        assertEquals(4, dst.mapSize());

        dst.mapCopy(src); // line 1787
        assertEquals(4, dst.mapSize());
        assertEquals(20, dst.mapGet0I("aa2"));
    }
}
