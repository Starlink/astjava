package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The units of celestial axes in FITS headers: a translation of the functions {@code
 * testcelestialunits}, {@code testtabunits} and {@code testunitsoverwritten} of C {@code
 * ast_tester/testfitschan.c}, as Rust {@code tests/test_fitschan_celestial_units.rs} divides them,
 * and of the unit tests of Rust {@code fitschan/celestial_units.rs}.
 *
 * <p>The CUNIT keywords of a celestial axis give the units of its CRVAL, CDELT and CD keywords,
 * which are converted to degrees. A header is always written in degrees, and must not keep the
 * units of an older header. The headers and the tolerance are C's.
 */
class FitsCelestialUnitsTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final String[] SIZE = {
        "NAXIS   = 2", "NAXIS1  = 100", "NAXIS2  = 100", "CRPIX1  = 50", "CRPIX2  = 50", "RADESYS = 'ICRS'"
    };
    private static final String[] TAN = {"CTYPE1  = 'RA---TAN'", "CTYPE2  = 'DEC--TAN'"};
    private static final String[] NCP = {"CTYPE1  = 'RA---NCP'", "CTYPE2  = 'DEC--NCP'"};
    private static final String[] GLS = {"CTYPE1  = 'RA---GLS'", "CTYPE2  = 'DEC--GLS'"};
    private static final String[] DEG = {"CRVAL1  = 10", "CRVAL2  = 20", "CDELT1  = -0.001", "CDELT2  = 0.001"};

    /** The values of {@link #DEG} in arcseconds. */
    private static final String[] ARCSEC = {
        "CRVAL1  = 36000",
        "CRVAL2  = 72000",
        "CDELT1  = -3.6",
        "CDELT2  = 3.6",
        "CUNIT1  = 'arcsec'",
        "CUNIT2  = 'arcsec'"
    };

    /** The values of {@link #DEG} with the latitude axis in arcseconds. */
    private static final String[] MIXED = {
        "CRVAL1  = 10", "CRVAL2  = 72000", "CDELT1  = -0.001", "CDELT2  = 3.6", "CUNIT2  = 'arcsec'"
    };

    private static final String[] ARCMIN_CD = {
        "CRVAL1  = 600",
        "CRVAL2  = 1200",
        "CD1_1   = -0.06",
        "CD2_2   = 0.06",
        "CUNIT1  = 'arcmin'",
        "CUNIT2  = 'arcmin'"
    };

    /**
     * A CAR header whose reference pixel is far enough outside the image for a CDELT taken to be in
     * degrees to move it by a whole turn.
     */
    private static final String[] CAR = {
        "NAXIS   = 2",
        "NAXIS1  = 100",
        "NAXIS2  = 100",
        "CRPIX1  = -1000",
        "CRPIX2  = 50",
        "CTYPE1  = 'GLON-CAR'",
        "CTYPE2  = 'GLAT-CAR'"
    };

    private static final String[] CROTA = {"CROTA2  = 30"};

    /** An alternate description in arcseconds, of the image that SIZE, TAN and DEG describe. */
    private static final String[] ALTERNATE = {
        "CRPIX1A = 50",
        "CRPIX2A = 50",
        "CTYPE1A = 'RA---TAN'",
        "CTYPE2A = 'DEC--TAN'",
        "CRVAL1A = 36000",
        "CRVAL2A = 72000",
        "CDELT1A = -3.6",
        "CDELT2A = 3.6",
        "CUNIT1A = 'arcsec'",
        "CUNIT2A = 'arcsec'"
    };

    private static final String[] IMAGE = {
        "NAXIS   = 2",
        "NAXIS1  = 100",
        "NAXIS2  = 100",
        "CRPIX1  = 50",
        "CRPIX2  = 50",
        "CTYPE1  = 'RA---TAN'",
        "CTYPE2  = 'DEC--TAN'",
        "EQUINOX = 2000.0"
    };

    private static String[] cards(String... cards) {
        return cards;
    }

    /** The cards of {@code groups}, in order. */
    private static String[] join(String[]... groups) {
        List<String> all = new ArrayList<>();
        for (String[] group : groups) {
            all.addAll(Arrays.asList(group));
        }
        return all.toArray(new String[0]);
    }

    /** An empty FitsChan with the given encoding. */
    private static FitsChan fitsChan(String encoding) {
        FitsChan fc = new FitsChan();
        fc.setEncoding(encoding);
        return fc;
    }

    /** Appends cards to a FitsChan and rewinds it. */
    private static void put(FitsChan fc, String... cards) {
        for (String card : cards) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
    }

    /** The FrameSet in a FitsChan, read from its start. */
    private static FrameSet read(FitsChan fc) {
        fc.clear("Card");
        return FitsHeaders.readFrameSet(fc);
    }

    /** A FitsChan holding {@code cards} that keeps BadUnit warnings only. */
    private static FitsChan header(String... cards) {
        FitsChan fc = fitsChan("FITS-WCS");
        fc.setWarnings("BadUnit");
        put(fc, cards);
        return fc;
    }

    /** The FrameSet that some cards describe. */
    private static FrameSet readCards(String... cards) {
        return read(header(cards));
    }

    /** Writes a FrameSet to a rewound FitsChan, and rewinds it. */
    private static void write(FitsChan fc, FrameSet fs, String what) {
        fc.clear("Card");
        assertEquals(1, fc.write(fs), what + ": not written");
        fc.clear("Card");
    }

    /** The CUNIT cards of a header. */
    private static List<String> cunits(FitsChan fc) {
        fc.clear("Card");
        List<String> found = new ArrayList<>();
        for (String card = fc.findFits("%f", true); card != null; card = fc.findFits("%f", true)) {
            if (card.startsWith("CUNIT")) {
                found.add(card);
            }
        }
        return found;
    }

    /**
     * Checks that two FrameSets put three pixels at the same sky positions. {@code lon} and {@code
     * lat} are the zero-based indices of the celestial axes, of {@code naxis}.
     */
    private static void checkSameSky(FrameSet fs, FrameSet ref, String what, int naxis, int lon, int lat) {
        for (double[] pixel : new double[][] {{1, 1}, {50, 50}, {100, 20}}) {
            double[] in = new double[naxis];
            Arrays.fill(in, 1.0);
            in[lon] = pixel[0];
            in[lat] = pixel[1];
            double[] got = fs.tranN(1, naxis, in, true, naxis);
            double[] want = ref.tranN(1, naxis, in, true, naxis);
            for (int axis : new int[] {lon, lat}) {
                assertTrue(
                        want[axis] != BAD && Math.abs(got[axis] - want[axis]) <= 1.0E-13,
                        what + ": axis " + axis + " of pixel " + Arrays.toString(pixel) + " is " + got[axis] + ", not "
                                + want[axis]);
            }
        }
    }

    /** Makes the alternate description "A" the current Frame. */
    private static void selectAlternate(FrameSet fs) {
        for (int i = fs.getNframe(); i > 1; i--) {
            if ("A".equals(fs.getFrame(i).getIdent())) {
                fs.setCurrent(i);
                return;
            }
        }
        throw new AssertionError("the alternate description was not read");
    }

    private static void checkUnits(String what, String[] cards, String[] reference, int nwarn) {
        FitsChan fc = header(cards);
        FrameSet fs = read(fc);
        KeyMap warnings = fc.warnings();
        assertEquals(nwarn, warnings == null ? 0 : warnings.mapSize(), "warnings for " + what);
        checkSameSky(fs, readCards(reference), what, 2, 0, 1);
    }

    /**
     * CRVAL, CDELT and the CD matrix of a celestial axis are in the units of its CUNIT keyword.
     * Units that are not angles are ignored, with a warning.
     */
    @Test
    void cunitGivesTheUnitsOfACelestialAxis() {
        String[] degrees = join(SIZE, TAN, DEG);
        String[] empty = {"CUNIT1  = ''", "CUNIT2  = ''"};
        checkUnits("arcsec", join(SIZE, TAN, ARCSEC), degrees, 0);
        checkUnits("arcmin CD matrix", join(SIZE, TAN, ARCMIN_CD), degrees, 0);
        checkUnits("arcsec latitude", join(SIZE, TAN, MIXED), degrees, 0);
        checkUnits("DEGREES", join(degrees, cards("CUNIT1  = 'DEGREES'", "CUNIT2  = 'DEGREES'")), degrees, 0);
        checkUnits("furlong", join(degrees, cards("CUNIT1  = 'furlong'")), degrees, 1);
        checkUnits("log(deg)", join(degrees, cards("CUNIT2  = 'log(deg)'")), degrees, 1);
        checkUnits("empty CUNIT", join(degrees, cards("CUNIT1  = ''")), degrees, 0);
        // Projections whose translation on reading uses CRVAL or CDELT.
        checkUnits("empty CUNIT with NCP", join(SIZE, NCP, DEG, empty), join(SIZE, NCP, DEG), 0);
        checkUnits("NCP in arcsec", join(SIZE, NCP, ARCSEC), join(SIZE, NCP, DEG), 0);
        checkUnits("GLS in arcsec", join(SIZE, GLS, ARCSEC), join(SIZE, GLS, DEG), 0);
        checkUnits("CAR in arcsec", join(CAR, ARCSEC), join(CAR, DEG), 0);
        checkUnits("CROTA with mixed units", join(SIZE, TAN, MIXED, CROTA), join(SIZE, TAN, DEG, CROTA), 0);
    }

    /** A CUNIT card with no value is an error. */
    @Test
    void aCunitCardWithNoValueIsAnError() {
        FitsChan fc = header(join(SIZE, TAN, DEG, cards("CUNIT1  =")));
        AstException e = assertThrows(AstException.class, fc::read);
        assertEquals(AstException.AST__FUNDEF, e.getStatus());
    }

    /**
     * A FitsChan whose Warnings attribute is unset puts the warning about units that are not
     * angles in its cards.
     */
    @Test
    void unusableUnitsGiveAWarningByDefault() {
        FitsChan fc = new FitsChan();
        put(fc, join(SIZE, TAN, DEG, cards("CUNIT1  = 'furlong'")));
        read(fc);
        fc.clear("Card");
        int n = 0;
        for (String card = fc.findFits("ASTWARN", true); card != null; card = fc.findFits("ASTWARN", true)) {
            if (card.contains("furlong")) {
                n++;
            }
        }
        assertEquals(1, n);
    }

    /** The units of an axis description of which no Frame is made are still reported. */
    @Test
    void unusableUnitsOfADescriptionWithNoFrameGiveAWarning() {
        FitsChan fc = header(join(SIZE, TAN, DEG, cards("CTYPE1B = 'RA---TAN'", "CUNIT1B = 'furlong'")));
        read(fc);
        KeyMap warnings = fc.warnings();
        assertNotNull(warnings);
        assertEquals(1, warnings.mapSize());
        assertEquals("CUNIT1B='furlong' is not an angle: degrees assumed", warnings.mapGet0C("Warning_1"));
    }

    /** The units of the primary and of an alternate description are separate. */
    @Test
    void anAlternateDescriptionHasItsOwnUnits() {
        FrameSet fs = readCards(join(SIZE, TAN, DEG, ALTERNATE));
        FrameSet ref = readCards(join(SIZE, TAN, DEG));
        checkSameSky(fs, ref, "primary beside alternate", 2, 0, 1);
        selectAlternate(fs);
        checkSameSky(fs, ref, "alternate", 2, 0, 1);
    }

    /** The celestial axes need not be adjacent, nor in the usual order. */
    @Test
    void celestialAxesOfACubeHaveUnitsInAnyOrder() {
        String[] cube = {
            "NAXIS   = 3",
            "NAXIS1  = 100",
            "NAXIS2  = 10",
            "NAXIS3  = 100",
            "CRPIX1  = 50",
            "CRPIX2  = 1",
            "CRPIX3  = 50",
            "CTYPE1  = 'DEC--TAN'",
            "CTYPE2  = 'WAVE'",
            "CTYPE3  = 'RA---TAN'",
            "CRVAL2  = 5.0E-7",
            "CDELT2  = 1.0E-9",
            "CUNIT2  = 'm'",
            "RADESYS = 'ICRS'"
        };
        FrameSet ref =
                readCards(join(cube, cards("CRVAL1  = 20", "CDELT1  = 0.001", "CRVAL3  = 10", "CDELT3  = -0.001")));
        FrameSet fs = readCards(join(
                cube,
                cards(
                        "CRVAL1  = 72000",
                        "CDELT1  = 3.6",
                        "CRVAL3  = 36000",
                        "CDELT3  = -3.6",
                        "CUNIT1  = 'arcsec'",
                        "CUNIT3  = 'arcsec'")));
        checkSameSky(fs, ref, "latitude, wavelength, longitude", 3, 2, 0);
    }

    /**
     * A header written back to the FitsChan it was read from does not mix the new values, in
     * degrees, with the old units.
     */
    @Test
    void aHeaderIsWrittenBackInDegrees() {
        FrameSet ref = readCards(join(SIZE, TAN, DEG));
        for (boolean alternate : new boolean[] {false, true}) {
            String what = alternate ? "alternate" : "arcsec";
            FitsChan fc = header(alternate ? join(SIZE, TAN, DEG, ALTERNATE) : join(SIZE, TAN, ARCSEC));
            write(fc, read(fc), what);
            for (String card : cunits(fc)) {
                assertFalse(card.contains("arcsec"), what + ": " + card);
            }
            FrameSet fs = read(fc);
            checkSameSky(fs, ref, what, 2, 0, 1);
            if (alternate) {
                selectAlternate(fs);
                checkSameSky(fs, ref, what, 2, 0, 1);
            }
        }
    }

    /**
     * CUNIT describes the look-up table of a {@code -TAB} axis, and does not rescale the values
     * that index the table.
     */
    @Test
    void cunitDoesNotRescaleTheIndexOfATabAxis() {
        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        FrameSet fs = new FrameSet(grid);
        fs.addFrame(
                FrameSet.AST__BASE,
                new CmpMap(
                        new LutMap(new double[] {0.10, 0.11, 0.13, 0.16, 0.20}, 1.0, 1.0),
                        new LutMap(new double[] {0.30, 0.31, 0.33, 0.36, 0.40}, 1.0, 1.0),
                        false),
                new SkyFrame());
        FitsChan fc = fitsChan("FITS-WCS");
        fc.set("TabOK=1");
        put(fc, "NAXIS1  = 5", "NAXIS2  = 5");
        write(fc, fs, "-TAB");
        FrameSet ref = read(fc);
        fc.clear("Card");
        fc.write(fs);
        fc.setFits("CUNIT1", "arcsec", null, true);
        fc.setFits("CUNIT2", "arcsec", null, true);
        checkSameSky(read(fc), ref, "-TAB with CUNIT", 2, 0, 1);

        // A CROTA rotation, which is read only in the absence of a PC or CD matrix, uses the ratio of
        // the CDELT values.
        checkSameSky(readWithCrota(fc, fs, "arcsec"), readWithCrota(fc, fs, null), "-TAB with CROTA", 2, 0, 1);
    }

    /** {@code fs} written to {@code fc} with a rotation by CROTA2, and with {@code cunit} as CUNIT2, and read. */
    private static FrameSet readWithCrota(FitsChan fc, FrameSet fs, String cunit) {
        write(fc, fs, "-TAB with CROTA");
        while (fc.findFits("PC%1d_%1d", false) != null) {
            fc.delFits();
        }
        fc.setFits("CROTA2", 30.0, null, true);
        if (cunit != null) {
            fc.setFits("CUNIT2", cunit, null, true);
        }
        return read(fc);
    }

    /**
     * Writes {@code fs} over the cards of {@code over}, and checks that the header reads back to
     * the same sky positions.
     */
    private static void checkWrittenOver(
            String encoding, FrameSet fs, String[] over, String what, boolean alternate, int naxis, int lon, int lat) {
        String label = encoding + " over " + what;
        FitsChan fc = fitsChan(encoding);
        put(fc, over);
        write(fc, fs, label);
        FrameSet back = read(fc);
        checkSameSky(back, fs, label, naxis, lon, lat);
        if (alternate) {
            selectAlternate(back);
            checkSameSky(back, fs, label, naxis, lon, lat);
        }
    }

    /**
     * A header written over one which has not been read does not leave the units of the old header
     * beside values in degrees.
     */
    @Test
    void aHeaderWrittenOverAnotherDoesNotKeepItsUnits() {
        String[] noValue = {
            "CRVAL1  = 36000", "CRVAL2  = 72000", "CDELT1  = -3.6", "CDELT2  = 3.6", "CUNIT1  =", "CUNIT2  ="
        };
        FrameSet fs = readCards(join(IMAGE, DEG));
        for (String encoding : new String[] {"FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++"}) {
            checkWrittenOver(encoding, fs, join(IMAGE, ARCSEC), "arcsec", false, 2, 0, 1);
            checkWrittenOver(encoding, fs, join(IMAGE, noValue), "blank units", false, 2, 0, 1);

            // Writing back to the FitsChan a header was read from does not bring back the cards which
            // were read.
            FitsChan fc = fitsChan(encoding);
            put(fc, join(IMAGE, ARCSEC));
            write(fc, read(fc), encoding + " written back");
            assertEquals(Collections.emptyList(), cunits(fc), encoding + " brought back a CUNIT card");

            // No card is added to a header which had none.
            fc = fitsChan(encoding);
            write(fc, fs, encoding);
            assertEquals(Collections.emptyList(), cunits(fc), encoding + " added a CUNIT card");
        }
    }

    /** As the last test, for the units of an alternate description. */
    @Test
    void anAlternateWrittenOverAnotherDoesNotKeepItsUnits() {
        // FITS-PC writes an alternate only if it shares the primary equinox, so these headers use
        // ICRS, which has none.
        String[] icrs = {
            "NAXIS   = 2",
            "NAXIS1  = 100",
            "NAXIS2  = 100",
            "CRPIX1  = 50",
            "CRPIX2  = 50",
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "RADESYS = 'ICRS'",
            "RADESYSA= 'ICRS'"
        };
        String[] inDegrees = {
            "CRPIX1A = 50",
            "CRPIX2A = 50",
            "CTYPE1A = 'RA---TAN'",
            "CTYPE2A = 'DEC--TAN'",
            "CRVAL1A = 10",
            "CRVAL2A = 20",
            "CDELT1A = -0.001",
            "CDELT2A = 0.001"
        };
        // The names which FITS-PC gives to the units of an alternate.
        String[] pcNames = {"C1NIT1  = 'arcsec'", "C1NIT2  = 'arcsec'"};
        FrameSet fs = readCards(join(icrs, DEG, inDegrees));
        checkWrittenOver("FITS-WCS", fs, join(icrs, ALTERNATE), "an alternate", true, 2, 0, 1);
        checkWrittenOver("FITS-PC", fs, join(icrs, ALTERNATE), "an alternate", true, 2, 0, 1);
        checkWrittenOver("FITS-PC", fs, join(icrs, pcNames), "C1NITi", true, 2, 0, 1);
    }

    /** As the last tests, for a FITS-CLASS header. */
    @Test
    void aClassHeaderWrittenOverAnotherDoesNotKeepItsUnits() {
        String[] axes = {
            "NAXIS1  = 1024",
            "NAXIS2  = 100",
            "NAXIS3  = 100",
            "CTYPE1  = 'FREQ'",
            "CTYPE2  = 'RA---TAN'",
            "CTYPE3  = 'DEC--TAN'",
            "CRVAL1  = 1.420405752E9",
            "CRPIX1  = 513.0",
            "CRPIX2  = 50.0",
            "CRPIX3  = 50.0",
            "CDELT1  = 1.0E6",
            "CUNIT1  = 'Hz'",
            "RESTFRQ = 1.420405752E9",
            "SPECSYS = 'BARYCENT'",
            "RADESYS = 'FK5'",
            "EQUINOX = 2000.0"
        };
        String[] inDegrees = {"CRVAL2  = 100.0", "CRVAL3  = 45.0", "CDELT2  = -0.01", "CDELT3  = 0.01"};
        String[] arcsec = {
            "CRVAL2  = 360000",
            "CRVAL3  = 162000",
            "CDELT2  = -36",
            "CDELT3  = 36",
            "CUNIT2  = 'arcsec'",
            "CUNIT3  = 'arcsec'"
        };
        FrameSet fs = readCards(join(axes, inDegrees));
        checkWrittenOver("FITS-CLASS", fs, join(axes, arcsec), "arcsec", false, 3, 1, 2);
    }

    private static void checkAxis(String ctype, FitsCelestialUnits.Kind kind, String system) {
        FitsCelestialUnits.Axis axis = FitsCelestialUnits.celestialAxis(ctype);
        if (kind == null) {
            assertNull(axis, ctype);
        } else {
            assertNotNull(axis, ctype);
            assertEquals(kind, axis.kind, ctype);
            assertEquals(system, axis.system, ctype);
        }
    }

    @Test
    void celestialAxesAreRecognisedWithOrWithoutAProjection() {
        checkAxis("RA---TAN", FitsCelestialUnits.Kind.LONGITUDE, "EQU");
        checkAxis("RA", FitsCelestialUnits.Kind.LONGITUDE, "EQU");
        checkAxis("DEC--TAN", FitsCelestialUnits.Kind.LATITUDE, "EQU");
        checkAxis("AZ---SIN", FitsCelestialUnits.Kind.LONGITUDE, "AZL");
        checkAxis("EL", FitsCelestialUnits.Kind.LATITUDE, "AZL");
        checkAxis("GLON-CAR", FitsCelestialUnits.Kind.LONGITUDE, "G");
        checkAxis("HPLT-TAN", FitsCelestialUnits.Kind.LATITUDE, "HP");
        checkAxis("HPLN", FitsCelestialUnits.Kind.LONGITUDE, "HP");
        checkAxis("RAD", null, null);
        checkAxis("ELEV", null, null);
        checkAxis("GLONG", null, null);
        checkAxis("FREQ", null, null);
        checkAxis("", null, null);
    }

    @Test
    void unitsApplyUnlessTheAxisUsesATable() {
        assertTrue(FitsCelestialUnits.unitApplies("RA---TAN"));
        assertTrue(FitsCelestialUnits.unitApplies("GLAT"));
        assertFalse(FitsCelestialUnits.unitApplies("RA---TAB"));
        assertTrue(FitsCelestialUnits.unitApplies("RA--"));
        assertFalse(FitsCelestialUnits.unitApplies("GLON-TAB"));
        assertFalse(FitsCelestialUnits.unitApplies("WAVE"));
    }

    @Test
    void onlyUnitsOfAngleHaveAFactor() {
        assertEquals(1.0, FitsCelestialUnits.celestialFactor(""), 0.0);
        assertEquals(1.0, FitsCelestialUnits.celestialFactor("  "), 0.0);
        assertEquals(1.0, FitsCelestialUnits.celestialFactor("deg"), 0.0);
        assertEquals(1.0, FitsCelestialUnits.celestialFactor("arcsec") * 3600.0, 1.0E-15);
        for (String notAnAngle : new String[] {"m", "log(deg)", "nonsense(", "Hz"}) {
            assertEquals(BAD, FitsCelestialUnits.celestialFactor(notAnAngle), 0.0, notAnAngle);
        }
    }
}
