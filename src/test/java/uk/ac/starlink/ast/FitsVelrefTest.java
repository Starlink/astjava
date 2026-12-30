package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Translation of {@code testvelref} of C's {@code ast_tester/testfitschan.c}, and of Rust {@code
 * tests/test_fitschan_velref.rs}: the VELREF keyword of an AIPS header gives the standard of rest of
 * a spectral axis, and says whether a velocity follows the radio or the optical definition.
 */
class FitsVelrefTest {

    /**
     * The CTYPE3, VELREF and SPECSYS values, null if absent; the System of the axis read, null if it is
     * not spectral, and its StdOfRest, null if that is not set; and the VELREF value in an AIPS header
     * written from it, or zero if there is no such header.
     */
    private static final Object[][] CASES = {
        {"FREQ", null, null, "FREQ", null, 0},
        {"FREQ", 0, null, "FREQ", null, 0},
        {"FREQ", 1, null, "FREQ", "LSRK", 1},
        {"FREQ", 257, null, "FREQ", "LSRK", 1},
        {"FREQ", 2, null, "FREQ", "Barycentric", 2},
        {"FREQ", 3, null, "FREQ", "Topocentric", 0},
        {"FREQ", 4, null, "FREQ", "LSRD", 4},
        {"FREQ", 5, null, "FREQ", "Geocentric", 5},
        {"FREQ", 6, null, "FREQ", "Source", 0},
        {"FREQ", 7, null, "FREQ", "Galactic", 0},
        {"FREQ-HEL", 1, null, "FREQ", "LSRK", 1},
        {"FREQ-HEL", 0, null, "FREQ", "Barycentric", 2},
        {"FREQ", 1, "BARYCENT", "FREQ", "Barycentric", 2},
        {"FREQ", 1, " ", "FREQ", "LSRK", 1},
        {"FREQ-LSR", null, "BARYCENT", "FREQ", "Barycentric", 2},
        {"VELO", null, null, "VELO", null, 0},
        {"VELO", 256, null, "VELO", null, 0},
        {"VELO", 1, null, "VOPT", "LSRK", 1},
        {"VELO", 257, null, "VRAD", "LSRK", 257},
        {"VELO", 257, "LSRK", "VRAD", "LSRK", 257},
        {"VELO-HEL", 2, null, "VOPT", "Barycentric", 2},
        {"VELO-HEL", 0, null, "VOPT", "Barycentric", 2},
        {"VELO-HEL", 258, null, "VRAD", "Barycentric", 258},
        {"VELO-HEL", 256, null, "VRAD", "Barycentric", 258},
        {"VELO-LSR", null, null, "VRAD", "LSRK", 257},
        {"FELO", null, null, "VOPT", null, 0},
        {"FELO", 2, null, "VOPT", "Barycentric", 2},
        {"FELO", 257, null, "VOPT", "LSRK", 1},
        {"FELO-HEL", null, null, "VOPT", "Barycentric", 2},
        // Values that are not defined are ignored.
        {"FREQ", 8, null, "FREQ", null, 0},
        {"FREQ", -1, "LSRK", "FREQ", "LSRK", 1},
        {"VELO-HEL", 514, null, "VRAD", "Barycentric", 258},
        // Other types of axis are not affected.
        {"VRAD", 1, null, "VRAD", null, 0},
        {"WAVE", 1, null, "WAVE", null, 0},
        {"STOKES", 1, null, null, null, 0},
    };

    private static FitsChan header(String ctype, Integer velref, String specsys) {
        boolean freq = ctype.startsWith("FREQ");
        boolean wave = "WAVE".equals(ctype);
        FitsChan fc = new FitsChan();
        fc.putFits("CTYPE1  = 'RA---SIN'", false);
        fc.putFits("CTYPE2  = 'DEC--SIN'", false);
        fc.setFits("CTYPE3", ctype, null, false);
        fc.putFits("CRVAL1  = 267.25", false);
        fc.putFits("CRVAL2  = 70.125", false);
        fc.setFits("CRVAL3", freq ? 1.42033693682E9 : wave ? 0.21 : 1.5E6, null, false);
        fc.putFits("CRPIX1  = 50.0", false);
        fc.putFits("CRPIX2  = 60.0", false);
        fc.putFits("CRPIX3  = 1.0", false);
        fc.putFits("CDELT1  = -8.0E-4", false);
        fc.putFits("CDELT2  = 8.0E-4", false);
        fc.setFits("CDELT3", freq ? 2.44140625E4 : wave ? 1.0E-5 : 5.0E3, null, false);
        fc.putFits("CROTA2  = 0.0", false);
        fc.putFits("RESTFREQ= 1.420405752E9", false);
        fc.putFits("EPOCH   = 2000.0", false);
        if (velref != null) {
            fc.setFits("VELREF", velref.intValue(), null, false);
        }
        if (specsys != null) {
            fc.setFits("SPECSYS", specsys, null, false);
        }
        fc.clear("Card");
        return fc;
    }

    /** The System and any StdOfRest that is set of the third axis; null if it is not a spectral axis. */
    private static String spectral(FrameSet fs) {
        if (!fs.hasAttribute("StdOfRest(3)")) {
            return null;
        }
        return fs.getC("System(3)") + " " + (fs.test("StdOfRest(3)") ? fs.getC("StdOfRest(3)") : "unset");
    }

    /** The value of the third axis at one pixel. */
    private static double value(FrameSet fs) {
        return fs.tranN(1, 3, new double[] {20.0, 30.0, 40.0}, true, 3)[2];
    }

    /**
     * VELREF is used with the same precedence as in WCSLIB (SPECSYS, then VELREF, and then a standard of
     * rest in CTYPE), and a header written in an AIPS encoding has the VELREF value that other software
     * needs.
     */
    @Test
    void velrefGivesTheStandardOfRestAndTheVelocityDefinition() {
        for (Object[] c : CASES) {
            String text = c[0] + ", VELREF " + c[1] + ", SPECSYS " + c[2];
            FrameSet fs = (FrameSet)
                    header((String) c[0], (Integer) c[1], (String) c[2]).read();
            assertNotNull(fs, text);
            String expected = c[3] == null ? null : c[3] + " " + (c[4] == null ? "unset" : c[4]);
            assertEquals(expected, spectral(fs), text);
            if (expected != null) {
                for (String encoding : new String[] {"FITS-AIPS", "FITS-AIPS++"}) {
                    checkWritten(fs, encoding, (Integer) c[5], text + ", " + encoding);
                }
            }
        }
    }

    /** Writes the axis over a header that already has another value of VELREF. */
    private static void checkWritten(FrameSet fs, String encoding, int written, String text) {
        FitsChan fc = new FitsChan();
        fc.set("Encoding=" + encoding + ",FitsDigits=17");
        fc.putFits("VELREF  = 99", false);
        fc.putFits("NAXIS1  = 100", false);
        if (fc.write(fs) == 0) {
            assertEquals(0, written, text + " is not written");
            return;
        }
        assertEquals(written, fc.getFitsI("VELREF"), text);
        fc.clear("Card,Encoding");
        FrameSet back = (FrameSet) fc.read();
        assertNotNull(back, text);
        assertEquals(spectral(fs), spectral(back), text);
        double a = value(fs);
        assertTrue(Math.abs(value(back) - a) < 1.0E-9 * Math.abs(a), text);
    }

    /** VELREF is removed with the other WCS cards, since it changes the meaning of a VELO axis. */
    @Test
    void velrefIsAWcsKeyword() {
        FitsChan fc = new FitsChan();
        for (String card : new String[] {
            "CTYPE1  = 'VRAD'",
            "CRVAL1  = 1.5E6",
            "CRPIX1  = 1.0",
            "CDELT1  = 5.0E3",
            "SPECSYS = 'LSRK'",
            "VELREF  = 257",
            "OBJECT  = 'M31'",
        }) {
            fc.putFits(card, false);
        }
        fc.purgeWCS();
        assertFalse(fc.testFits("VELREF"));
        assertEquals(1, fc.getI("Ncard"));
    }
}
