package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of jniast's {@code StcTest}: {@code testConstructors}, each of the four Stc classes
 * made from a Box and two AstroCoords elements, and {@code testReads} and {@code testChandra}, two
 * STC-X documents read through an XmlChan. jniast reads the documents as class resources; here
 * they are read from the C library's XML corpus, which holds them as {@code xml/ivoa/jniast-chandra.xml}
 * and {@code xml/ivoa/jniast-m81kpno.xml}.
 */
class StcTest {

    @Test
    void constructors() {
        Region region = box(-100, -100, 100, 100);
        AstroCoords ac1 = new AstroCoords(new String[] {"X", "Y"});
        ac1.setValue(box(1, 1, 5, 10));
        AstroCoords ac2 = new AstroCoords(new String[] {"RA", "DEC"});
        ac2.setError(box(-1, -1, 1, 1));
        AstroCoords[] acs = {ac1, ac2};

        checkStc(new StcCatalogEntryLocation(region, acs), region, acs);
        checkStc(new StcObsDataLocation(region, acs), region, acs);
        checkStc(new StcResourceProfile(region, acs), region, acs);
        checkStc(new StcSearchLocation(region, acs), region, acs);
    }

    @Test
    void reads() throws IOException {
        // Example STC files acquired from http://hea-www.harvard.edu/~arots/nvometa/.
        assertInstanceOf(StcResourceProfile.class, readStc("jniast-chandra.xml"));
        assertInstanceOf(StcObsDataLocation.class, readStc("jniast-m81kpno.xml"));
    }

    @Test
    void chandra() throws IOException {
        Stc stc = readStc("jniast-chandra.xml");
        assertInstanceOf(StcResourceProfile.class, stc);
        assertEquals(Interval.class, stc.getStcRegion().getClass());
        assertEquals(1, stc.getStcNCoord());
        AstroCoords ac = stc.getStcCoord(1);

        String[] axisNames = ac.getName();
        assertEquals(4, axisNames.length);
        assertArrayEquals(new String[] {"Position", "Position", "Time", "Energy"}, ac.getName());

        Region error = ac.getError();
        assertEquals(4, error.getNaxes());

        assertNull(ac.getPixSize());
    }

    /** The jniast test document {@code filename}, as the C library's XML corpus holds it. */
    private static Path jniastDocument(String filename) {
        return Fixtures.root().resolve("xml").resolve("ivoa").resolve(filename);
    }

    /**
     * The Stc the jniast test document {@code filename} reads to, checked as jniast's {@code
     * readStc} checks it: read in the IVOA format, with a Region and each of its AstroCoords
     * elements.
     */
    private static Stc readStc(String filename) throws IOException {
        Stc stc;
        XmlChan chan;
        try (InputStream in = Files.newInputStream(jniastDocument(filename))) {
            chan = new XmlChan(in, null);
            stc = (Stc) chan.read();
        }
        assertEquals("IVOA", chan.getXmlFormat());

        assertNotNull(stc.getStcRegion());

        int ncoord = stc.getStcNCoord();
        for (int i = 0; i < ncoord; i++) {
            assertNotNull(stc.getStcCoord(i + 1));
        }
        return stc;
    }

    private static void checkStc(Stc stc, Region region, AstroCoords[] acs) {
        assertSameShape(region, stc.getStcRegion());
        assertEquals(acs.length, stc.getStcNCoord());
        for (int i = 0; i < acs.length; i++) {
            AstroCoords ac = stc.getStcCoord(i + 1);
            if (acs[i].getName() == null) {
                assertNull(ac.getName());
            } else {
                assertArrayEquals(acs[i].getName(), ac.getName());
            }
        }
    }

    private static Box box(double x1, double y1, double x2, double y2) {
        return new Box(new Frame(2), 1, new double[] {x1, y1}, new double[] {x2, y2}, null);
    }

    private static void assertSameShape(Region region1, Region region2) {
        int ov = region1.overlap(region2);
        assertEquals(Region.OVERLAP_SAME, ov, "Regions don't match (" + ov + ")");
    }
}
