package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * How a FitsChan reads and writes the projections whose meaning depends on more than the projection code: a
 * translation of {@code testgls}, {@code testglssfl}, {@code testshifted}, {@code testequator} and
 * {@code testclass} of C's {@code ast_tester/testfitschan.c}, and of
 * {@code testcar} and {@code testcarsize} of {@code ast_tester/testfitsaxes.c}.
 */
class FitsProjectionsTest {

    private static final double BAD = AstObject.AST__BAD;

    private static String num(double v) {
        return CFormat.format("%.17G", v);
    }

    private static String key(String keyword) {
        return (keyword + "        ").substring(0, 8) + "= ";
    }

    private static FitsChan fitsChan(List<String> cards) {
        FitsChan fc = new FitsChan();
        for (String card : cards) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        return fc;
    }

    private static double[] tran(Mapping map, double... in) {
        return map.tranN(1, in.length, in, true, map.getNout());
    }

    // ---- CAR ----

    /**
     * Images with a CAR projection whose reference pixel is more than 180 degrees from the image. Each
     * one has the reference position on the equator, so that the celestial longitude and latitude are
     * linear functions of the pixel coordinates. Each header has PCi_j and CDELTi cards, then CDi_j.
     */
    @Test
    void aDistantCarImageIsReadWhateverItsOrientation() {
        double c = 0.984807753012208;
        double s = 0.17364817766693;
        Object[][] image = {
            {"car", new double[] {-500.0, 3.0, 5.0}, new double[][] {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}},
            {"car-tilted", new double[] {-500.0, 3.0, 5.0}, new double[][] {{c, -s, 0}, {s, c, 0}, {0, 0, 1}}},
            {"car-transposed", new double[] {3.0, -500.0, 5.0}, new double[][] {{0, -1, 0}, {1, 0, 0}, {0, 0, 1}}},
            {"car-axis3", new double[] {5.0, 3.0, -500.0}, new double[][] {{0, 0, 1}, {0, 1, 0}, {1, 0, 0}}},
            {"car-coupled", new double[] {-500.0, 3.0, 5.0}, new double[][] {{1, 0, 0}, {0, 1, 0}, {0.5, 0, 1}}}
        };
        String[] ctype = {"RA---CAR", "DEC--CAR", "FREQ"};
        double[] crval = {200.0, 0.0, 1.4E9};
        double[] cdelt = {-0.5, 0.5, 1.0E4};
        double[][] pixel = {{1.0, 1.0, 1.0}, {20.0, 1.0, 7.0}, {4.0, 20.0, 20.0}};
        List<Executable> checks = new ArrayList<>();
        for (Object[] im : image) {
            double[] crpix = (double[]) im[1];
            double[][] pc = (double[][]) im[2];
            for (boolean cd : new boolean[] {false, true}) {
                List<String> cards = new ArrayList<>();
                for (int j = 0; j < 3; j++) {
                    cards.add(key("NAXIS" + (j + 1)) + "20");
                    cards.add(key("CTYPE" + (j + 1)) + "'" + ctype[j] + "'");
                    cards.add(key("CRPIX" + (j + 1)) + num(crpix[j]));
                    cards.add(key("CRVAL" + (j + 1)) + num(crval[j]));
                    if (!cd) {
                        cards.add(key("CDELT" + (j + 1)) + num(cdelt[j]));
                    }
                    for (int k = 0; k < 3; k++) {
                        cards.add(key((cd ? "CD" : "PC") + (j + 1) + "_" + (k + 1))
                                + num(cd ? pc[j][k] * cdelt[j] : pc[j][k]));
                    }
                }
                cards.add("CUNIT3  = 'Hz'");
                FrameSet fs = FitsHeaders.readFrameSet(fitsChan(cards));
                String test = im[0] + (cd ? " with CDi_j" : " with PCi_j");
                for (double[] p : pixel) {
                    double[] want = crval.clone();
                    for (int j = 0; j < 3; j++) {
                        for (int k = 0; k < 3; k++) {
                            want[j] += cdelt[j] * pc[j][k] * (p[k] - crpix[k]);
                        }
                    }
                    double[] got = tran(fs, p);
                    checks.add(() -> assertEquals(
                            0.0, Math.IEEEremainder(Math.toDegrees(got[0]) - want[0], 360.0), 1.0E-9, test + ": RA"));
                    checks.add(() -> assertEquals(want[1], Math.toDegrees(got[1]), 1.0E-9, test + ": Dec"));
                    checks.add(() -> assertEquals(want[2], got[2], 1.0E-3, test + ": frequency"));
                }
            }
        }
        assertAll(checks);
    }

    /**
     * Images with a CAR projection, in a header that may not give the size of the image. The reference
     * pixel can be at the centre of an image of the whole sky, whose corners may be just outside the valid
     * range of longitude, or a long way from a small image, all of which is outside the range. Both
     * directions of longitude are used.
     */
    @Test
    void aCarImageIsReadWhetherOrNotItsSizeIsGiven() {
        double chipass = 1.0 / 15.0;
        Object[][] image = {
            {"allsky", 360, 180, 180.5, 90.5, 1.0, 0.0},
            {"allsky-extra", 361, 181, 181.0, 91.0, 1.0, 0.0},
            {"allsky-offset", 360, 180, 181.0, 91.0, 1.0, 0.0},
            {"allsky-chipass", 5401, 1741, 2701.0, 1351.0, chipass, 0.0},
            {"allsky-tilted", 360, 180, 180.5, 90.5, 1.0, 1.0},
            {"allsky-tilted", 360, 180, 180.5, 90.5, 1.0, -1.0},
            {"allsky-diagonal", 361, 181, 181.0, 91.0, 1.0, 27.0},
            {"allsky-diagonal", 361, 181, 181.0, 91.0, 1.0, -27.0},
            {"allsky-turned", 181, 361, 91.0, 181.0, 1.0, 90.0},
            {"allsky-turned", 181, 361, 91.0, 181.0, 1.0, -90.0},
            {"partsky-turned", 100, 100, 61.4, 97.4, 2.0, -100.0},
            {"distant-left", 20, 20, -500.0, 10.0, 0.5, 0.0},
            {"distant-right", 20, 20, 500.0, 10.0, 0.5, 0.0},
            {"distant-tilted", 20, 20, 500.0, 10.0, 0.5, 10.0},
            {"distant-tilted", 20, 20, 500.0, 10.0, 0.5, -10.0}
        };
        List<Executable> checks = new ArrayList<>();
        for (Object[] im : image) {
            for (int i = 0; i < 4; i++) {
                boolean size = (i & 1) == 0;
                double cdelt = (Double) im[5];
                double cdelt1 = (i & 2) == 0 ? -cdelt : cdelt;
                String test = im[0] + (size ? " with" : " without") + " NAXIS cards, CDELT1 = " + cdelt1 + ", angle = "
                        + im[6];
                checks.add(() -> checkCarSize(test, im, size, cdelt1));
            }
        }
        assertAll(checks);
    }

    /** Checks one image of {@link #aCarImageIsReadWhetherOrNotItsSizeIsGiven}. */
    private static void checkCarSize(String test, Object[] im, boolean size, double cdelt1) {
        int[] dim = {(Integer) im[1], (Integer) im[2]};
        double[] crpix = {(Double) im[3], (Double) im[4]};
        double cdelt = (Double) im[5];
        double angle = Math.toRadians((Double) im[6]);
        double cosa = Math.cos(angle);
        double sina = Math.sin(angle);
        double crval1 = 200.0;
        List<String> cards = new ArrayList<>();
        if (size) {
            cards.add(key("NAXIS1") + dim[0]);
            cards.add(key("NAXIS2") + dim[1]);
        }
        cards.add("CTYPE1  = 'RA---CAR'");
        cards.add("CTYPE2  = 'DEC--CAR'");
        cards.add(key("CRPIX1") + num(crpix[0]));
        cards.add(key("CRPIX2") + num(crpix[1]));
        cards.add(key("CRVAL1") + num(crval1));
        cards.add("CRVAL2  = 0.0");
        cards.add(key("CDELT1") + num(cdelt1));
        cards.add(key("CDELT2") + num(cdelt));
        cards.add(key("PC1_1") + num(cosa));
        cards.add(key("PC1_2") + num(-sina));
        cards.add(key("PC2_1") + num(sina));
        cards.add(key("PC2_2") + num(cosa));
        FrameSet fs = FitsHeaders.readFrameSet(fitsChan(cards));

        // Check positions over the whole of the image, except for any that are not in the same turn as its
        // centre, or are close to the edge of the map. The first position is the centre.
        int bad = 0;
        int good = 0;
        double centre = 0.0;
        for (int j = 0; j <= 11 * 11; j++) {
            int row = j == 0 ? 0 : (j - 1) / 11;
            double fx = j == 0 ? 0.5 : ((j - 1) % 11 + 0.5) / 11.0;
            double fy = j == 0 ? 0.5 : (row + 0.5) / 11.0;
            double gx = 0.5 + dim[0] * fx;
            double gy = 0.5 + dim[1] * fy;
            double dx = gx - crpix[0];
            double dy = gy - crpix[1];
            double x = cdelt1 * (cosa * dx - sina * dy);
            double y = cdelt * (sina * dx + cosa * dy);
            if (j == 0) {
                centre = 360.0 * Math.rint(x / 360.0);
            }
            if (Math.abs(x - centre) > 179.9 || Math.abs(y) > 89.9) {
                continue;
            }
            double[] got = tran(fs, gx, gy);
            if (got[0] != BAD
                    && got[1] != BAD
                    && Math.abs(Math.IEEEremainder(Math.toDegrees(got[0]) - crval1 - x, 360.0)) < 1.0E-9
                    && Math.abs(Math.toDegrees(got[1]) - y) < 1.0E-9) {
                good++;
            } else {
                bad++;
            }
        }
        assertTrue(bad == 0 && good > 0, test + ": " + bad + " of " + (bad + good) + " positions are wrong");
    }

    // ---- GLS ----

    /**
     * C's {@code glsheader}: an image with the projection code {@code prj} in the axis description {@code
     * alt}. If that is not the primary description, that has a TAN projection and a reference latitude of
     * 20 degrees.
     */
    private static List<String> glsHeader(String prj, double crval1, double crval2, char alt) {
        List<String> cards = new ArrayList<>();
        cards.add("NAXIS   = 2");
        cards.add("NAXIS1  = 100");
        cards.add("NAXIS2  = 80");
        if (alt != ' ') {
            describe(cards, "TAN", crval1, 20.0, "");
        }
        describe(cards, prj, crval1, crval2, alt == ' ' ? "" : String.valueOf(alt));
        cards.add("EQUINOX = 2000.0");
        return cards;
    }

    private static void describe(List<String> cards, String code, double crval1, double crval2, String alt) {
        cards.add(key("CTYPE1" + alt) + "'RA---" + code + "'");
        cards.add(key("CTYPE2" + alt) + "'DEC--" + code + "'");
        String[] names = {"CRPIX1", "CRPIX2", "CDELT1", "CDELT2", "CRVAL1", "CRVAL2"};
        double[] vals = {50.0, 40.0, -0.25, 0.25, crval1, crval2};
        for (int i = 0; i < 6; i++) {
            cards.add(key(names[i] + alt) + num(vals[i]));
        }
    }

    /** C's {@code checkgls}: that positions agree with the formula that defines the AIPS GLS projection. */
    private static void checkGls(String text, FrameSet fs, double crval1, double crval2) {
        for (double x = 1.0; x < 101.0; x += 33.0) {
            for (double y = 1.0; y < 81.0; y += 26.0) {
                double dec = crval2 + 0.25 * (y - 40.0);
                double ra = crval1 - 0.25 * (x - 50.0) / Math.cos(Math.toRadians(dec));
                // Skip pixels that are beyond a pole, or beyond the edge of the projection.
                if (Math.abs(dec) > 90.0 || Math.abs(ra - crval1) > 180.0) {
                    continue;
                }
                double[] got = tran(fs, x, y);
                String test = text + ": CRVAL=(" + crval1 + "," + crval2 + ") pixel (" + x + "," + y + ")";
                assertTrue(got[0] != BAD && got[1] != BAD, test + " is bad");
                double dra = Math.IEEEremainder(Math.toDegrees(got[0]) - ra, 360.0);
                assertEquals(0.0, dra * Math.cos(Math.toRadians(dec)), 1.0E-9, test + ": RA");
                assertEquals(dec, Math.toDegrees(got[1]), 1.0E-9, test + ": Dec");
            }
        }
    }

    /** The FITS-CLASS header whose CTYPE cards give no projection code for one or both axes. */
    private static FitsChan classHeader(String prj, double lon, double lat, String ctype1) {
        FitsChan fc = new FitsChan();
        for (String card : glsHeader(prj, lon, lat, ' ')) {
            if (card.startsWith("CTYPE1") && ctype1 != null) {
                fc.putFits(key("CTYPE1") + "'" + ctype1 + "'", false);
            } else if (card.startsWith("CTYPE2")) {
                fc.putFits(key("CTYPE2") + "'DEC-    '", false);
            } else {
                fc.putFits(card, false);
            }
        }
        fc.putFits("RESTFREQ= 1.1E11", false);
        fc.setEncoding("FITS-CLASS");
        fc.clear("Card");
        return fc;
    }

    /**
     * The graticule of an AIPS GLS projection is not rotated, whatever its reference latitude. CLASS uses
     * the same projection if its header does not name one for either or both of the axes.
     */
    @Test
    void glsIsUprightWhateverItsReferenceLatitude() {
        List<Executable> checks = new ArrayList<>();
        for (double lat : new double[] {0.0, 5.0, 45.0, -33.7, 62.93279, -71.123456789}) {
            for (double lon : new double[] {80.0, 180.0}) {
                checks.add(() ->
                        checkGls("GLS", FitsHeaders.readFrameSet(fitsChan(glsHeader("GLS", lon, lat, ' '))), lon, lat));
                String ctype1 = lon == 180.0 ? "RA--    " : null;
                checks.add(() ->
                        checkGls("CLASS", FitsHeaders.readFrameSet(classHeader("GLS", lon, lat, ctype1)), lon, lat));
            }
        }
        // The reference point can be at a pole.
        for (double lon : new double[] {80.0, 180.0}) {
            for (double lat : new double[] {90.0, -90.0}) {
                checks.add(() -> checkGls(
                        "GLS at a pole",
                        FitsHeaders.readFrameSet(fitsChan(glsHeader("GLS", lon, lat, ' '))),
                        lon,
                        lat));
            }
        }
        assertAll(checks);
    }

    /** CLASS's default projection is not used if the header names another projection for one axis. */
    @Test
    void aClassHeaderWithTanOnOneAxisIsRefused() {
        FitsChan fc = classHeader("TAN", 80.0, 45.0, null);
        AstException e = assertThrows(AstException.class, fc::read);
        assertEquals(AstException.AST__BDFTS, e.getStatus());
    }

    /** The reference latitude is that of the axis description that has the GLS projection. */
    @Test
    void anAlternateGlsDescriptionUsesItsOwnReferenceLatitude() {
        FitsChan fc = fitsChan(glsHeader("GLS", 80.0, 45.0, 'A'));
        fc.setEncoding("FITS-WCS");
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        for (int i = 1; i <= fs.getNframe(); i++) {
            fs.setCurrent(i);
            if ("A".equals(fs.getFrame(FrameSet.AST__CURRENT).getIdent())) {
                checkGls("alternate", fs, 80.0, 45.0);
                return;
            }
        }
        fail("no alternate GLS description");
    }

    /** C's {@code checksame}: that two FrameSets give the same positions. */
    private static void checkSame(String text, FrameSet fs1, FrameSet fs2) {
        for (double x = 1.0; x <= 100.0; x += 33.0) {
            for (double y = 1.0; y <= 80.0; y += 26.0) {
                double[] a = tran(fs1, x, y);
                double[] b = tran(fs2, x, y);
                assertTrue(
                        a[0] != BAD
                                && b[0] != BAD
                                && Math.abs(Math.sin(0.5 * (b[0] - a[0])) * Math.cos(a[1])) <= 1.0E-11
                                && Math.abs(b[1] - a[1]) <= 1.0E-11,
                        text + ": pixel (" + x + "," + y + ") is at (" + b[0] + "," + b[1] + "), not (" + a[0] + ","
                                + a[1] + ")");
            }
        }
    }

    /**
     * GLS is another name for SFL in a header with the keywords that IRAF or the FITS-PC encoding uses for
     * the rotation of an image or for a secondary axis description. The last header has the start of such
     * a description. Galactic coordinates need no keyword to say which equinox is used, and there is then
     * less in a header to show which encoding it has.
     */
    @Test
    void glsIsSflInHeadersWithTheKeywordsOfIrafOrFitsPc() {
        String[][] extra = {
            {"CD1_1   = -0.25", "CD2_2   = 0.25"},
            {"CD001001= -0.25", "CD002002= 0.25"},
            {"PC001001= 1.0", "PC002002= 1.0"},
            {"C1VAL1  = 10.0", "C1VAL2  = 20.0"}
        };
        List<Executable> checks = new ArrayList<>();
        for (double lat : new double[] {0.0, 45.0, -33.7}) {
            for (boolean gal : new boolean[] {false, true}) {
                List<String> sfl = glsHeader("SFL", 80.0, lat, ' ');
                for (String[] add : extra) {
                    List<String> gls = glsHeader("GLS", 80.0, lat, ' ');
                    gls.add(add[0]);
                    gls.add(add[1]);
                    String test =
                            "GLS with " + add[0].substring(0, 8) + ", latitude " + lat + (gal ? ", Galactic" : "");
                    checks.add(() -> checkSame(
                            test,
                            FitsHeaders.readFrameSet(fitsChan(gal ? galactic(sfl) : sfl)),
                            FitsHeaders.readFrameSet(fitsChan(gal ? galactic(gls) : gls))));
                }
            }
        }
        assertAll(checks);
    }

    private static List<String> galactic(List<String> cards) {
        List<String> out = new ArrayList<>();
        for (String card : cards) {
            out.add(card.replace("'RA---", "'GLON-").replace("'DEC--", "'GLAT-"));
        }
        return out;
    }

    /** C's {@code glsencs}. */
    private static final String[] GLS_ENCODINGS = {"FITS-WCS", "FITS-AIPS++", "FITS-PC", "FITS-IRAF", "FITS-AIPS"};

    /**
     * An image with the AIPS GLS projection is written in FITS-WCS and in the encodings that use the code
     * GLS, and in FITS-PC and FITS-IRAF, where that code means SFL, if the reference latitude is zero, when
     * the two are the same. The header then gives the same positions.
     */
    @Test
    void glsIsWrittenWhereTheEncodingHasIt() {
        List<Executable> checks = new ArrayList<>();
        for (double lat : new double[] {0.0, 5.0, 45.0, -33.7, 62.93279, -71.123456789}) {
            for (double lon : new double[] {80.0, 180.0}) {
                checks.add(() -> checkGlsEncodings(fitsChan(glsHeader("GLS", lon, lat, ' ')), lon, lat));
                String ctype1 = lon == 180.0 ? "RA--    " : null;
                checks.add(() -> checkGlsEncodings(classHeader("GLS", lon, lat, ctype1), lon, lat));
            }
        }
        // The reference point can be at a pole.
        for (double lon : new double[] {80.0, 180.0}) {
            for (double lat : new double[] {90.0, -90.0}) {
                checks.add(() -> checkGlsEncodings(fitsChan(glsHeader("GLS", lon, lat, ' ')), lon, lat));
            }
        }
        assertAll(checks);
    }

    private static void checkGlsEncodings(FitsChan fc, double lon, double lat) {
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        for (String encoding : GLS_ENCODINGS) {
            String test = encoding + ", reference latitude " + lat;
            boolean sfl = "FITS-PC".equals(encoding) || "FITS-IRAF".equals(encoding);
            FitsChan out = write(fs, encoding);
            assertEquals(!sfl || lat == 0.0, out != null, test + ": written");
            if (out != null) {
                out.clear("Encoding");
                checkGls(test, FitsHeaders.readFrameSet(out), lon, lat);
            }
        }
    }

    /**
     * An image with the SFL projection is written with the code SFL in FITS-WCS and FITS-AIPS++, and GLS in
     * FITS-PC and FITS-IRAF, and in FITS-AIPS only if the reference latitude is zero. The same is so if the
     * WcsMap has the type GLS, as one read from a dump may have.
     */
    @Test
    void sflIsWrittenWithTheCodeOfEachEncoding() {
        List<Executable> checks = new ArrayList<>();
        for (double lat : new double[] {0.0, 45.0, -33.7}) {
            for (boolean gal : new boolean[] {false, true}) {
                List<String> cards = glsHeader("SFL", 80.0, lat, ' ');
                FrameSet sfl = FitsHeaders.readFrameSet(fitsChan(gal ? galactic(cards) : cards));
                String dump = sfl.toString();
                assertTrue(dump.contains("Type = \"SFL\""), dump);
                FrameSet gls = (FrameSet) ChannelText.read(dump.replace("Type = \"SFL\"", "Type = \"GLS\""));
                String test = "latitude " + lat + (gal ? ", Galactic" : "");
                checks.add(() -> checkSflEncodings("SFL, " + test, sfl, lat));
                checks.add(() -> checkSflEncodings("GLS WcsMap, " + test, gls, lat));
            }
        }
        assertAll(checks);
    }

    private static void checkSflEncodings(String text, FrameSet fs, double lat) {
        for (String encoding : GLS_ENCODINGS) {
            String test = text + " in " + encoding;
            FitsChan out = write(fs, encoding);
            assertEquals(!"FITS-AIPS".equals(encoding) || lat == 0.0, out != null, test + ": written");
            if (out != null) {
                boolean sfl = "FITS-WCS".equals(encoding) || "FITS-AIPS++".equals(encoding);
                assertEquals(sfl ? "SFL" : "GLS", out.getFitsS("CTYPE1").substring(5, 8), test);
                out.clear("Card");
                out.clear("Encoding");
                checkSame(test, fs, FitsHeaders.readFrameSet(out));
            }
        }
    }

    // ---- Shifted fiducial points ----

    /** Writes {@code fs} in an encoding, for an image of 100 by 80 pixels; null if it is not written. */
    private static FitsChan write(FrameSet fs, String encoding) {
        FitsChan out = new FitsChan();
        out.setEncoding(encoding);
        out.putFits("NAXIS   = 2", false);
        out.putFits("NAXIS1  = 100", false);
        out.putFits("NAXIS2  = 80", false);
        int written = out.write(fs);
        assertEquals(written == 0 ? 3 : 4, Math.min(out.getNcard(), 4), encoding + ": the number of cards");
        out.clear("Card");
        return written == 0 ? null : out;
    }

    /**
     * An image whose projection parameters move the fiducial point is written in an encoding only if that can
     * describe it, and the header then gives the same positions. The last string of each case holds the
     * encodings, other than FITS-WCS, that must be able to.
     */
    @Test
    void aShiftedFiducialPointIsWrittenOnlyWhereItCanBeDescribed() {
        String gls = "FITS-AIPS++ FITS-AIPS ";
        String pc = "FITS-PC FITS-AIPS++ ";
        String sin = pc + "FITS-IRAF FITS-AIPS ";
        Object[][] cases = {
            // The usual positions, so the parameters have no effect.
            {"CAR", null, 35.0, 0.0, 0.0, null, pc},
            {"TAN", null, 35.0, 0.0, 90.0, null, pc + "DSS "},
            {"SIN", null, 35.0, 0.0, 90.0, null, sin},
            {"COE", "PV2_1   = 40.0", 35.0, 0.0, 40.0, null, pc},
            // So are these, since a native pole has no definite longitude.
            {"TAN", null, 35.0, 10.0, 90.0, null, pc + "DSS "},
            {"SIN", null, 35.0, 10.0, 90.0, null, sin},
            // Shifted fiducial points.
            {"CAR", null, 35.0, 0.0, 20.0, null, ""},
            {"CAR", null, 35.0, 10.0, 0.0, null, ""},
            {"TAN", null, 35.0, 0.0, 70.0, null, ""},
            {"TAN", null, 35.0, 10.0, 70.0, null, ""},
            {"SIN", null, 35.0, 0.0, 70.0, null, ""},
            {"SIN", null, 35.0, 10.0, 70.0, null, ""},
            {"COE", "PV2_1   = 40.0", 35.0, 0.0, 30.0, null, ""},
            {"SFL", null, 35.0, 0.0, 20.0, null, ""},
            {"SFL", null, 35.0, 10.0, 35.0, null, ""},
            // The fiducial point is at a celestial pole, and so close to a native pole that the two are
            // taken to be the same.
            {"CAR", null, 90.0, 0.0, 89.9999999, null, ""},
            {"CAR", null, 90.0, 0.0, 89.9999999, "LONPOLE = 50.0", ""},
            // An SFL projection that is the same as AIPS GLS. LONPOLE has no effect on it unless the
            // fiducial point is at a pole.
            {"SFL", null, 35.0, 0.0, 35.0, null, gls},
            {"SFL", null, 35.0, 0.0, 35.0, "LONPOLE = 180.0", gls},
            {"SFL", null, 35.0, 0.0, 35.0, "LONPOLE = 30.0", gls},
            {"SFL", null, 90.0, 0.0, 90.0, "LONPOLE = 180.0", gls},
            {"SFL", null, -90.0, 0.0, -90.0, null, gls},
            // SFL projections that have the fiducial point of an AIPS GLS projection, but a graticule that
            // is rotated by LONPOLE or LATPOLE.
            {"SFL", null, 35.0, 0.0, 35.0, "LATPOLE = -20.0", ""},
            {"SFL", null, 90.0, 0.0, 90.0, null, ""},
            {"SFL", null, -90.0, 0.0, -90.0, "LONPOLE = 180.0", ""},
            // AIPS GLS, but in an image with shear. FITS-AIPS++ needs CDi_j keywords for this, and GLS does
            // not mean the AIPS projection in a header that has them.
            {"SFL", null, 35.0, 0.0, 35.0, "PC1_2   = 0.1", ""},
            // If the usual position is at the celestial north pole, the default LONPOLE is zero. The
            // formulae for a DSS image are those for a value of 180 degrees.
            {"TAN", null, 90.0, 0.0, 90.0, null, pc},
            {"TAN", null, 90.0, 0.0, 90.0, "LONPOLE = 180.0", pc + "DSS "}
        };
        List<Executable> checks = new ArrayList<>();
        for (Object[] c : cases) {
            List<String> cards = glsHeader((String) c[0], 80.0, (Double) c[2], ' ');
            for (Object extra : new Object[] {c[1], c[5]}) {
                if (extra != null) {
                    cards.add((String) extra);
                }
            }
            cards.add("PV1_0   = 1.0");
            cards.add("PV1_1   = " + num((Double) c[3]));
            cards.add("PV1_2   = " + num((Double) c[4]));
            String test = c[0] + " CRVAL2=" + c[2] + " PV1_1=" + c[3] + " PV1_2=" + c[4] + " " + c[5];
            for (String enc : new String[] {"FITS-WCS", "FITS-PC", "FITS-AIPS++", "FITS-IRAF", "FITS-AIPS", "DSS"}) {
                // FITS-AIPS++ headers are read without their projection parameters.
                if (c[1] != null && "FITS-AIPS++".equals(enc)) {
                    continue;
                }
                boolean required = "FITS-WCS".equals(enc) || ((String) c[6]).contains(enc + " ");
                checks.add(() -> checkShifted(test + " in " + enc, cards, enc, required));
            }
        }
        assertAll(checks);
    }

    private static void checkShifted(String test, List<String> cards, String encoding, boolean required) {
        FrameSet fs = FitsHeaders.readFrameSet(fitsChan(cards));
        FitsChan out = write(fs, encoding);
        if (out == null) {
            assertFalse(required, test + ": header not written");
            return;
        }
        FrameSet fs2 = FitsHeaders.readFrameSet(out);
        for (double x = 20.0; x < 81.0; x += 30.0) {
            for (double y = 10.0; y < 71.0; y += 15.0) {
                double[] a = tran(fs, x, y);
                double[] b = tran(fs2, x, y);
                String text = test + ": pixel (" + x + "," + y + ")";
                assertEquals(a[0] == BAD, b[0] == BAD, text + " is bad");
                if (a[0] != BAD) {
                    assertEquals(0.0, Math.sin(0.5 * (b[0] - a[0])) * Math.cos(a[1]), 1.0E-10, text);
                    assertEquals(a[1], b[1], 1.0E-10, text);
                }
            }
        }
    }

    /**
     * The celestial poles of an image whose reference point is on the equator are at the native poles, so
     * LONPOLE has no effect and is left out, whatever the longitude of that point.
     */
    @Test
    void anImageWithItsReferencePointOnTheEquatorNeedsNoLonpole() {
        List<Executable> checks = new ArrayList<>();
        for (double lon : new double[] {0.0, 80.0, 180.0, 266.4}) {
            for (String enc : new String[] {"FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++"}) {
                checks.add(() -> {
                    String test = "CAR in " + enc + ", longitude " + lon;
                    FrameSet fs = FitsHeaders.readFrameSet(fitsChan(glsHeader("CAR", lon, 0.0, ' ')));
                    FitsChan out = write(fs, enc);
                    assertNotNull(out, test + ": header not written");
                    for (String name : new String[] {"LONPOLE", "LONGPOLE"}) {
                        out.clear("Card");
                        assertNull(out.getFitsF(name), test + ": unnecessary LONPOLE");
                    }
                    out.clear("Card");
                    checkSame(test, fs, FitsHeaders.readFrameSet(out));
                });
            }
        }
        assertAll(checks);
    }

    // ---- FITS-CLASS ----

    /**
     * C's {@code skyplane}: the Mapping from the two spatial pixel axes of a cube whose first pixel axis is
     * spectral to celestial longitude and latitude, on one plane of the cube.
     */
    private static FrameSet skyPlane(FrameSet fs) {
        int[] inperm = new int[3];
        int[] outperm = new int[2];
        for (int i = 0; i < 3; i++) {
            if ("SKY".equals(fs.getC("Domain(" + (i + 1) + ")"))) {
                inperm[i] = fs.getI("IsLonAxis(" + (i + 1) + ")") != 0 ? 1 : 2;
                outperm[inperm[i] - 1] = i + 1;
            }
        }
        PermMap plane = new PermMap(2, new int[] {2, 3}, 3, new int[] {-1, 1, 2}, new double[] {512.0});
        PermMap sky = new PermMap(3, inperm, 2, outperm, null);
        Mapping map = new CmpMap(plane, fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT), true);
        FrameSet result = new FrameSet(new Frame(2));
        result.addFrame(FrameSet.AST__BASE, new CmpMap(map, sky, true), new SkyFrame());
        return result;
    }

    /**
     * C's {@code testclass}: a cube, and one with a single spatial pixel, with each projection. It is
     * written as FITS-CLASS only if CLASS has that projection, and then each pixel has the same position. The
     * last two values of each case are whether the cube and the single pixel must be written.
     */
    @Test
    void aClassCubeIsWrittenOnlyInAProjectionThatClassHas() {
        Object[][] cases = {
            {"TAN", 80.0, 35.0, null, null, true, true},
            {"SIN", 80.0, 35.0, null, null, true, true},
            {"ARC", 80.0, 35.0, null, null, true, true},
            {"STG", 80.0, 35.0, null, null, true, true},
            {"AIT", 0.0, 0.0, null, null, true, false},
            {"AIT", 80.0, 35.0, null, null, false, false},
            // The AIPS projection, at any reference point.
            {"GLS", 0.0, 0.0, null, null, true, true},
            {"GLS", 80.0, 0.0, null, null, true, true},
            {"GLS", 80.0, 45.0, null, null, true, true},
            {"GLS", 180.0, -33.7, null, null, true, true},
            {"GLS", 80.0, 90.0, null, null, true, true},
            {"GLS", 80.0, -90.0, null, null, true, true},
            {"SFL", 80.0, 0.0, null, null, true, true},
            {"SFL", 80.0, 35.0, 35.0, null, true, true},
            // An SFL projection with a graticule that is rotated.
            {"SFL", 80.0, 35.0, null, null, false, true},
            {"SFL", 80.0, 35.0, 35.0, "LATPOLE = -20.0", false, true},
            // Shifted fiducial points.
            {"TAN", 80.0, 35.0, 70.0, null, false, true},
            {"SIN", 80.0, 35.0, 70.0, null, false, true},
            {"ARC", 80.0, 35.0, 70.0, null, false, true},
            {"STG", 80.0, 35.0, 70.0, null, false, true},
            {"AIT", 0.0, 0.0, 20.0, null, false, false},
            {"SFL", 0.0, 0.0, 20.0, null, false, true},
            // The default LONPOLE is 180 degrees, except at the celestial north pole.
            {"TAN", 80.0, 35.0, null, "LONPOLE = 180.0", true, true},
            {"TAN", 80.0, 35.0, null, "LONPOLE = -180.0", true, true},
            {"TAN", 80.0, 35.0, null, "LONPOLE = 90.0", false, true},
            {"TAN", 80.0, 90.0, null, null, true, true},
            {"TAN", 80.0, 90.0, null, "LONPOLE = 180.0", false, true}
        };
        List<Executable> checks = new ArrayList<>();
        for (Object[] c : cases) {
            checks.add(() -> checkClass(c, false));
            checks.add(() -> checkClass(c, true));
        }
        assertAll(checks);
    }

    private static void checkClass(Object[] c, boolean single) {
        String prj = (String) c[0];
        double crval1 = (Double) c[1];
        double crval2 = (Double) c[2];
        String test =
                (single ? "single " : "cube ") + prj + " (" + crval1 + "," + crval2 + ") theta0 " + c[3] + " " + c[4];
        List<String> size = new ArrayList<>();
        size.add("NAXIS   = 3");
        size.add("NAXIS1  = 1024");
        size.add("NAXIS2  = " + (single ? 1 : 100));
        size.add("NAXIS3  = " + (single ? 1 : 80));
        List<String> cards = new ArrayList<>(size);
        cards.add("CTYPE1  = 'FREQ'");
        cards.add("CRPIX1  = 512.0");
        cards.add("CRVAL1  = 1.102E11");
        cards.add("CDELT1  = 39062.5");
        cards.add("CUNIT1  = 'Hz'");
        cards.add("SPECSYS = 'SOURCE'");
        cards.add("RESTFRQ = 1.10201354E11");
        cards.add("CTYPE2  = 'RA---" + prj + "'");
        cards.add("CTYPE3  = 'DEC--" + prj + "'");
        cards.add("CRVAL2  = " + crval1);
        cards.add("CRVAL3  = " + crval2);
        cards.add("CRPIX2  = 50.0");
        // A single pixel must not be beyond the pole.
        cards.add("CRPIX3  = " + (single && crval2 < 0.0 ? -40.0 : 40.0));
        cards.add("CDELT2  = -0.25");
        cards.add("CDELT3  = 0.25");
        cards.add("EQUINOX = 2000.0");
        if (c[3] != null) {
            cards.add("PV2_0   = 1.0");
            cards.add("PV2_1   = 0.0");
            cards.add("PV2_2   = " + c[3]);
        }
        if (c[4] != null) {
            cards.add((String) c[4]);
        }
        FrameSet fs = FitsHeaders.readFrameSet(fitsChan(cards));
        FrameSet sky = skyPlane(fs);
        FitsChan out = fitsChan(size);
        out.setI("Card", 5);
        out.setEncoding("FITS-CLASS");
        boolean written = out.write(fs) != 0;
        assertEquals(c[single ? 6 : 5], written, test + ": written");
        if (!written) {
            return;
        }

        // Each pixel still has the same position. That of a pixel in a GLS projection is given by a formula.
        out.clear("Card");
        FrameSet sky2 = skyPlane(FitsHeaders.readFrameSet(out));
        if (single) {
            double[] a = tran(sky, 1.0, 1.0);
            double[] b = tran(sky2, 1.0, 1.0);
            assertTrue(a[0] != BAD && b[0] != BAD, test + " is bad");
            assertEquals(0.0, Math.sin(0.5 * (b[0] - a[0])) * Math.cos(a[1]), 1.0E-11, test);
            assertEquals(a[1], b[1], 1.0E-11, test);
        } else if ("GLS".equals(prj)) {
            checkGls(test + ", read", sky, crval1, crval2);
            checkGls(test + ", written", sky2, crval1, crval2);
        } else {
            checkSame(test, sky, sky2);
        }
    }
}
