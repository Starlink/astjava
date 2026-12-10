package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of Rust {@code tests/test_fitschan_wcs_write.rs}: a FrameSet read from a FITS-WCS
 * header written FITS-WCS into a new FitsChan, and read back. The cards and coordinates expected
 * are those C gives (probe {@code c1.c} beside the task report).
 *
 * <p>Grism axes are also checked against the C probe {@code probes/grismmap_probe.c}: headers
 * with {@code -GRI} and {@code -GRA} axes read with each encoding and written back, and FrameSets
 * whose Mapping ends in a GrismMap written FITS-WCS.
 *
 * <p>The four tests of the {@code lsst2.ast} FrameSet, whose Mapping holds a SplineMap, are checked
 * against C by {@code probes/splinemap_probe.c} too ({@code SplineMapProbeTest}, cases {@code
 * fits_lsst2_*}).
 */
class FitsChanWcsWriteTest {

    /** A two-dimensional TAN header whose reference pixel is (1, 1). */
    private static final String[] MINIMAL_TAN_HEADER = {
        "NAXIS   =                    2 / Number of axes",
        "CRPIX1  =                1.000 / Reference pixel",
        "CRPIX2  =                1.000 / Reference pixel",
        "CRVAL1  =          202.4820000 / Reference RA",
        "CRVAL2  =           47.1750000 / Reference Dec",
        "CDELT1  =       -0.00027778000 / Degrees per pixel",
        "CDELT2  =        0.00027778000 / Degrees per pixel",
        "CTYPE1  = 'RA---TAN'           / RA with TAN projection",
        "CTYPE2  = 'DEC--TAN'           / Dec with TAN projection",
        "RADESYS = 'ICRS    '           / Reference frame",
        "EQUINOX =               2000.0 / Equinox",
    };

    /** The FrameSet read FITS-WCS from {@link #MINIMAL_TAN_HEADER}. */
    private static FrameSet readMinimalTan() {
        FitsChan fc = FitsHeaders.chan(MINIMAL_TAN_HEADER);
        fc.setEncoding("FITS-WCS");
        return FitsHeaders.readFrameSet(fc);
    }

    /** A new FITS-WCS FitsChan holding {@code fs}, which it must write. */
    private static FitsChan written(FrameSet fs) {
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        assertEquals(1, fc.write(fs));
        return fc;
    }

    /**
     * A SIP-shaped PolyMap followed by a MathMap that is not linear over the image is not written
     * as a SIP description; the plain linear approximation is good enough, so the write succeeds.
     */
    @Test
    void aSipDescriptionIsRejectedWhenItIsNotLinearOverTheImage() {
        FrameSet tan = FitsHeaders.readFrameSet(FitsHeaders.chan(
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "CRPIX1  =                  0.0",
                "CRPIX2  =                  0.0",
                "CRVAL1  =                180.0",
                "CRVAL2  =                  0.0",
                "CD1_1   =             -5.5E-05",
                "CD1_2   =                  0.0",
                "CD2_1   =                  0.0",
                "CD2_2   =              5.5E-05",
                "RADESYS = 'ICRS'"));
        // A unit linear term per axis plus one quadratic term, as the SIP conventions require.
        PolyMap poly = new PolyMap(
                2, 2, 4, new double[] {1.0, 1, 1, 0, 1.0e-9, 1, 2, 0, 1.0, 2, 0, 1, 1.0e-9, 2, 0, 2}, 4, new double[] {
                    1.0, 1, 1, 0, -1.0e-9, 1, 2, 0, 1.0, 2, 0, 1, -1.0e-9, 2, 0, 2
                });
        // The cubic term sits between the PolyMap and the CD matrix, so it is part of the Mapping
        // whose linearity the SIP test judges.
        MathMap cubic = new MathMap(
                2, 2, new String[] {"u = x + 1.0E-15*x*x*x", "v = y"}, new String[] {"x = u - 1.0E-15*u*u*u", "y = v"});
        Mapping total = new CmpMap(
                new CmpMap(new CmpMap(new ShiftMap(new double[] {20000.0, 20000.0}), poly, true), cubic, true),
                tan.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT),
                true);
        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        FrameSet fs = new FrameSet(grid);
        fs.addFrame(FrameSet.AST__BASE, total, (Frame)
                tan.getFrame(FrameSet.AST__CURRENT).copy());
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.setCDMatrix(true);
        fc.putFits("NAXIS1  =                 4000", false);
        fc.putFits("NAXIS2  =                 4000", false);
        assertEquals(1, fc.write(fs), "the plain linear approximation is good enough");
        assertFalse(
                FitsHeaders.keywords(fc).contains("A_ORDER"),
                "a SIP description must not be accepted when the Mapping after the SIP polynomial is not linear");
    }

    @Test
    void writeProducesFitsCards() {
        FitsChan fc = written(readMinimalTan());
        List<String> want = FitsHeaders.padded(
                "WCSAXES =                    2 / Number of WCS axes",
                "CRPIX1  =                  1.0 / Reference pixel on axis 1",
                "CRPIX2  =                  1.0 / Reference pixel on axis 2",
                "CRVAL1  =              202.482 / Value at ref. pixel on axis 1",
                "CRVAL2  =               47.175 / Value at ref. pixel on axis 2",
                "CTYPE1  = 'RA---TAN'           / Type of co-ordinate on axis 1", // codespell:ignore
                "CTYPE2  = 'DEC--TAN'           / Type of co-ordinate on axis 2", // codespell:ignore
                "CDELT1  =           -2.7778E-4 / Pixel size on axis 1",
                "CDELT2  =           0.00027778 / Pixel size on axis 2",
                "MJD-OBS =   51544.499257130781 / Modified Julian Date of observation",
                "DATE-OBS= '2000-01-01T11:58:55.816' / Date of observation",
                "RADESYS = 'ICRS    '           / Reference frame for RA/DEC values");
        assertEquals(12, fc.getNcard());
        List<String> got = FitsHeaders.foundCards(fc);
        assertTrue(FitsHeaders.cardsMatchC(got, want), got.toString());
    }

    @Test
    void writeCelestialHasCorrectCtype() {
        FitsChan fc = written(readMinimalTan());
        assertEquals("RA---TAN", fc.getFitsS("CTYPE1"));
        fc.clear("Card");
        assertEquals("DEC--TAN", fc.getFitsS("CTYPE2"));
    }

    @Test
    void writeCelestialHasRadesys() {
        FitsChan fc = written(readMinimalTan());
        assertEquals("ICRS", fc.getFitsS("RADESYS"));
    }

    @Test
    void roundTripReadWriteRead() {
        FrameSet fs1 = readMinimalTan();
        FitsChan fc = written(fs1);
        fc.clear("Card");
        FrameSet fs2 = FitsHeaders.readFrameSet(fc);
        double[] want = {-2.7492077311564285, 0.8233590746283249};
        CValues.assertCValues(FitsHeaders.tran(fs1, new double[] {1, 1}, true), want, "the original at (1, 1)");
        CValues.assertCValues(FitsHeaders.tran(fs2, new double[] {1, 1}, true), want, "read back, at (1, 1)");
        CValues.assertCValues(
                FitsHeaders.tran(fs2, new double[] {2, 2}, true),
                new double[] {-2.7492148633663933, 0.8233639227912407},
                "read back, at (2, 2)");
    }

    /**
     * A FrameSet whose Mapping has no inverse cannot be described: C derives CRPIX by
     * transforming the IWC origin back to grid coordinates. The write gives 0 and leaves the cards
     * it was given.
     */
    @Test
    void aFrameSetWhoseMappingHasNoInverseWritesNothing() {
        // Forward only, and IterInverse off, so there is no numerical inverse either.
        PolyMap poly = new PolyMap(2, 2, 2, new double[] {1.0, 1, 1, 0, 1.0, 2, 0, 1}, 0, null);
        poly.set("IterInverse=0");
        assertFalse(poly.getTranInverse());
        Frame pixel = new Frame(2);
        pixel.setDomain("PIXEL");
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(FrameSet.AST__BASE, poly, new Frame(2));

        FitsChan fc = FitsHeaders.chan("NAXIS1  =                  100", "NAXIS2  =                  100");
        fc.setEncoding("FITS-WCS");
        assertEquals(0, fc.write(fs));
        assertEquals(
                FitsHeaders.padded("NAXIS1  =                  100", "NAXIS2  =                  100"),
                FitsHeaders.foundCards(fc));
    }

    // ------------------------------------------------------------------
    // SIP descriptions validated over the image: the lsst2.ast FrameSet
    // ------------------------------------------------------------------

    /**
     * The FrameSet of {@code wcsconv/inputs/lsst2.ast}, whose pixel to sky Mapping holds a
     * SplineMap, so has no exact FITS-WCS description. Its SIP reference point lies some 20000
     * pixels outside the image, and its SplineMap sets OutUnit.
     */
    private static FrameSet readLsst2() {
        return (FrameSet) ChannelText.read(Fixtures.read("wcsconv/inputs/lsst2.ast"));
    }

    /** A FITS-WCS FitsChan holding a 1000 by 1000 image size, with FitsTol {@code tol} if not null. */
    private static FitsChan chanWithDims(Double tol) {
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        if (tol != null) {
            fc.setD("FitsTol", tol);
        }
        fc.putFits("NAXIS1  =                 1000", false);
        fc.putFits("NAXIS2  =                 1000", false);
        return fc;
    }

    /** The keywords of the cards {@code fc} holds, in order, without END. */
    private static List<String> keywordsWithoutEnd(FitsChan fc) {
        List<String> out = new ArrayList<>(FitsHeaders.keywords(fc));
        out.remove("END");
        return out;
    }

    /**
     * At a FitsTol tight enough that no linear approximation spans the image, the FrameSet has no
     * FITS-WCS description, so the write gives 0 and leaves only the cards it was given (Rust's
     * ancestor: testfitschan.c {@code stopit( 906, ... )}).
     */
    @Test
    void aSplinemapFramesetWritesNothingAtATightFitsTol() {
        FitsChan fc = chanWithDims(1.0e-4);
        assertEquals(0, fc.write(readLsst2()));
        assertEquals(Arrays.asList("NAXIS1", "NAXIS2"), keywordsWithoutEnd(fc));
    }

    /**
     * The same FrameSet wrapped as {@code lsst.images}' {@code Transform.as_fits_wcs} writes it, in
     * an outer FrameSet whose base Frame carries the FITS one-based origin shift, writes nothing
     * either (Rust's ancestor: testfitschan.c {@code stopit( 907, ... )}).
     */
    @Test
    void theAsFitsWcsWrappingOfASplinemapFramesetAlsoWritesNothing() {
        Frame detector = new Frame(2);
        detector.set("Ident=detector");
        FrameSet outer = new FrameSet(detector);
        outer.addFrame(FrameSet.AST__BASE, readLsst2(), new SkyFrame());
        int sky = outer.getNframe();
        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        outer.addFrame(FrameSet.AST__BASE, new ShiftMap(new double[] {1.0, 1.0}), grid);
        outer.setBase(outer.getNframe());
        outer.setCurrent(sky);
        FitsChan fc = chanWithDims(1.0e-4);
        fc.setCDMatrix(true);
        assertEquals(0, fc.write(outer));
    }

    /**
     * An alternate axis description qualifies a primary one, so a FrameSet whose primary description
     * cannot be written writes nothing, though its alternates could be: at the default FitsTol every
     * description is written, the new alternate included, and at a tolerance the primary cannot
     * meet, none is (C's {@code if( !primok ) break;} in fitschan.c).
     */
    @Test
    void alternateDescriptionsAreWithheldWhenThePrimaryCannotBeWritten() {
        FrameSet fs = readLsst2();
        int sky = fs.getNframe();
        Frame alt = new Frame(2);
        alt.setDomain("MYALT");
        alt.set("Ident=A");
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), alt);
        fs.setCurrent(sky);

        FitsChan fc = chanWithDims(null);
        assertEquals(1, fc.write(fs), "the default FitsTol should describe this FrameSet");
        List<String> kw = keywordsWithoutEnd(fc);
        assertTrue(kw.contains("CTYPE1A"), kw.toString());

        fc = chanWithDims(1.0e-4);
        assertEquals(0, fc.write(fs), "a failed primary description should write nothing");
        assertEquals(Arrays.asList("NAXIS1", "NAXIS2"), keywordsWithoutEnd(fc));
    }

    /**
     * At the default FitsTol the FrameSet has an adequate linear approximation, so the write succeeds
     * with a primary axis description and no SIP description (Rust's ancestor: testfitschan.c {@code
     * stopit( 908, ... )} and {@code stopit( 909, ... )}).
     */
    @Test
    void aSplinemapFramesetWritesACompleteHeaderAtTheDefaultFitsTol() {
        FitsChan fc = chanWithDims(null);
        assertEquals(1, fc.write(readLsst2()));
        List<String> kw = keywordsWithoutEnd(fc);
        assertTrue(kw.contains("CTYPE1") && kw.contains("CTYPE2"), kw.toString());
        assertFalse(kw.contains("A_ORDER"), kw.toString());
    }

    /** Rust's {@code SPECTRAL_HEADER}: a frequency axis in Hz. */
    private static final String[] SPECTRAL_HEADER = {
        "NAXIS   =                    1 / Number of axes",
        "CRPIX1  =                  1.0 / Reference pixel",
        "CRVAL1  =          1.42040575E9 / Reference frequency (Hz)",
        "CDELT1  =           1000000.00 / Frequency step (Hz)",
        "CTYPE1  = 'FREQ    '           / Frequency axis",
        "CUNIT1  = 'Hz      '           / Units",
        "SPECSYS = 'BARYCENT'           / Reference frame",
        "RESTFRQ =          1.42040575E9 / Rest frequency (Hz)",
    };

    /** The FrameSet read FITS-WCS from {@link #SPECTRAL_HEADER}. */
    private static FrameSet readSpectral() {
        FitsChan fc = FitsHeaders.chan(SPECTRAL_HEADER);
        fc.setEncoding("FITS-WCS");
        return FitsHeaders.readFrameSet(fc);
    }

    @Test
    void writeSpectralFrameset() {
        // C probe roundtrip_probe of Task 8, on Rust's SPECTRAL_HEADER.
        FitsChan fc = written(readSpectral());
        List<String> want = FitsHeaders.padded(
                "WCSAXES =                    1 / Number of WCS axes",
                "CRPIX1  =                  1.0 / Reference pixel on axis 1",
                "CRVAL1  =         1420405750.0 / Value at ref. pixel on axis 1",
                "CTYPE1  = 'FREQ    '           / Type of co-ordinate on axis 1", // codespell:ignore
                "CDELT1  =            1000000.0 / Pixel size on axis 1",
                "CUNIT1  = 'Hz      '           / Units for axis 1",
                "SPECSYS = 'BARYCENT'           / Standard of rest for spectral axis",
                "VELOSYS =   29327.576999844281 / [m/s] Topo. apparent velocity of rest frame",
                "RESTFRQ =         1420405750.0 / [Hz] Rest frequency");
        List<String> got = FitsHeaders.foundCards(fc);
        assertTrue(FitsHeaders.cardsMatchC(got, want), got.toString());
        fc.clear("Card");
        assertEquals("FREQ", fc.getFitsS("CTYPE1"));
    }

    @Test
    void writeSpectralRoundTrip() {
        // C probe roundtrip_probe of Task 8: both FrameSets give these frequencies.
        FrameSet fs1 = readSpectral();
        FitsChan fc2 = written(fs1);
        fc2.clear("Card");
        FrameSet fs2 = FitsHeaders.readFrameSet(fc2);
        double[] pix = {1, 2, 100};
        double[] want = {1420405750.0, 1421405750.0, 1519405750.0};
        assertArrayEquals(want, fs1.tran1(3, pix, true), 0.0);
        assertArrayEquals(want, fs2.tran1(3, pix, true), 0.0);
    }

    // ------------------------------------------------------------------
    // tests/test_fitschan_wcs_write.rs: grism axes
    // ------------------------------------------------------------------

    /**
     * A FITS grism header keeps its interference order, which is commonly negative, through a
     * read and write, with its reference pixel and pixel size (C's {@code testgrismorder},
     * testfitschan.c).
     */
    @Test
    void grismInterferenceOrderSurvivesARoundTrip() {
        for (double morder : new double[] {1.0, -1.0, -2.0}) {
            FitsChan in = FitsHeaders.chan(
                    "CTYPE1  = 'WAVE-GRI'",
                    "CRVAL1  =            5.0E-7",
                    "CRPIX1  =                1.0",
                    "CDELT1  =            1.0E-9",
                    "CUNIT1  = 'm       '",
                    "PV1_0   =            9.0E5",
                    String.format(java.util.Locale.ROOT, "PV1_1   = %20.1f", morder),
                    "PV1_2   =                0.0",
                    "PV1_3   =                1.0",
                    "PV1_4   =                0.0",
                    "PV1_5   =                0.0",
                    "PV1_6   =                0.0");
            FitsChan out = written(FitsHeaders.readFrameSet(in));
            out.clear("Card");
            assertEquals(morder, out.getFitsF("PV1_1"), "grism interference order not preserved");
            out.clear("Card");
            assertEquals(1.0, out.getFitsF("CRPIX1"), "grism output must carry a reference pixel");
            out.clear("Card");
            assertEquals(1.0e-9, out.getFitsF("CDELT1"), 1.0e-12, "grism output CDELT1");
        }
    }

    /**
     * A grism axis whose dispersion departs from linear by more than the linearity tolerance is
     * written with the grism algorithm, with the cards C writes, and the header written gives the
     * same wavelengths across the whole axis (C's errors 842 to 846, testfitschan.c). The header
     * describes a 300 lines/mm grating whose 10000 pixels span 450 to 550 nm, over which the
     * dispersion departs from linear by up to 6 pixels; at the reference pixel alone any linear
     * approximation would agree, so five pixels are compared.
     */
    @Test
    void aNonLinearGrismAxisWritesAHeaderThatReadsBack() {
        FrameSet obj = FitsHeaders.readFrameSet(FitsHeaders.chan(
                "NAXIS   =                    1",
                "NAXIS1  =                10000",
                "CTYPE1  = 'WAVE-GRI'",
                "CRVAL1  =            5.000E-07",
                "CRPIX1  =               5000.0",
                "CDELT1  =            1.000E-11",
                "CUNIT1  = 'm'",
                "RESTFRQ =           5.996E+14",
                "SPECSYS = 'BARYCENT'",
                "PV1_0   =            3.000E+05",
                "PV1_1   =                    1",
                "PV1_2   =                  0.0"));
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.putFits("NAXIS   =                    1", false);
        fc.putFits("NAXIS1  =                10000", false);
        assertEquals(1, fc.write(obj), "a grism FrameSet should write one description");
        fc.clear("Card");
        assertEquals("WAVE-GRI", fc.getFitsS("CTYPE1"), "a grism axis too non-linear for a WAVE axis");
        List<String> want = FitsHeaders.padded(
                "NAXIS   =                    1",
                "NAXIS1  =                10000",
                "CRPIX1  =               5000.0 / Reference pixel on axis 1",
                "CRVAL1  =               5.0E-7 / Value at ref. pixel on axis 1",
                "CTYPE1  = 'WAVE-GRI'           / Type of co-ordinate on axis 1", // codespell:ignore
                "CDELT1  =             10.0E-12 / Pixel size on axis 1",
                "CUNIT1  = 'm       '           / Units for axis 1",
                "PV1_0   =             300000.0 / Projection parameter",
                "PV1_1   =                  1.0 / Projection parameter",
                "SPECSYS = 'BARYCENT'           / Standard of rest for spectral axis",
                "VELOSYS =   29327.576999871173 / [m/s] Topo. apparent velocity of rest frame",
                "RESTWAV = 4.9998742161440962E-7 / [m] Rest wavelength");
        List<String> got = FitsHeaders.foundCards(fc);
        assertTrue(FitsHeaders.cardsMatchC(got, want), got.toString());
        fc.clear("Card");
        FrameSet obj2 = FitsHeaders.readFrameSet(fc);
        double[] pix = {1.0, 2500.0, 5000.0, 7500.0, 10000.0};
        double[] w1 = obj.tran1(pix.length, pix, true);
        double[] w2 = obj2.tran1(pix.length, pix, true);
        for (int k = 0; k < pix.length; k++) {
            assertTrue(
                    Math.abs(w1[k] - w2[k]) <= 1.0e-9 * Math.abs(w1[k]),
                    "grism round-trip mismatch at pixel " + pix[k] + ": " + w1[k] + " vs " + w2[k]);
        }
    }

    /**
     * A FrameSet from pixels to a WAVE SpecFrame in metres through a WinMap to the grism parameter
     * and {@code grism}.
     */
    private static FrameSet grismFrameSet(GrismMap grism) {
        Frame pixel = new Frame(1);
        pixel.setDomain("GRID");
        SpecFrame spec = new SpecFrame();
        spec.set("System=WAVE,Unit=m");
        WinMap toGrismParameter =
                new WinMap(1, new double[] {1.0}, new double[] {1000.0}, new double[] {-0.5}, new double[] {0.5});
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(FrameSet.AST__BASE, new CmpMap(toGrismParameter, grism, true), spec);
        return fs;
    }

    /** {@code fs} written FITS-WCS into a FitsChan holding a 1000-pixel NAXIS1: the count written. */
    private static FitsChan writtenOver1000Pixels(FrameSet fs, int[] nwritten) {
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.putFits("NAXIS   =                    1", false);
        fc.putFits("NAXIS1  =                 1000", false);
        nwritten[0] = fc.write(fs);
        fc.clear("Card");
        return fc;
    }

    /**
     * A spectral axis described by a GrismMap that gives no wavelengths cannot be written: the
     * reference wavelength of 10 microns is not diffracted by 450 lines/mm in first order, so the
     * GrismMap has no rate at the reference point and gives a bad value for every pixel, and the
     * write writes nothing, in particular no {@code WAVE-GRI} axis with a scale formed from the
     * undefined rate (C's errors 847 and 848, testfitschan.c).
     */
    @Test
    void anUndiffractedGrismWritesNoHeader() {
        GrismMap grism = new GrismMap();
        grism.set("GrismG=4.5E5,GrismM=1,GrismAlpha=0.47,GrismWaveR=1.0E-5");
        FrameSet fs = grismFrameSet(grism);
        assertEquals(AstObject.AST__BAD, fs.tran1(1, new double[] {500.0}, true)[0], "a wavelength");
        int[] n = new int[1];
        FitsChan fc = writtenOver1000Pixels(fs, n);
        assertEquals(0, n[0], "an undiffracted grism must write no description");
        assertNull(fc.getFitsS("CTYPE1"), "an undiffracted grism must write no CTYPE1");
    }

    /**
     * A spectral axis described by a GrismMap whose reference ray leaves the grism at grazing
     * diffraction cannot be written, although the GrismMap gives a wavelength for every pixel: a
     * 1000 lines/mm grating in second order diffracts the reference wavelength of 500 nm at
     * sin(beta_r) = 1 exactly, so the rate at the reference wavelength, from which the grism
     * algorithm forms the axis scale, is undefined. The wavelengths are C's (Rust's test, whose
     * values are those of the reference library at {@code f1473813}).
     */
    @Test
    void aGrismAtGrazingDiffractionWritesNoHeader() {
        GrismMap grism = new GrismMap();
        grism.set("GrismNR=1.0,GrismNRP=0.0,GrismWaveR=5.0E-7,GrismAlpha=0.0,GrismG=1.0E6,GrismM=2");
        grism.set("GrismEps=0.0,GrismTheta=0.1");
        FrameSet fs = grismFrameSet(grism);
        double[] pix = {1.0, 500.5, 1000.0};
        double[] want = {4.67302820896257e-07, 4.975020826390128e-07, 4.226559596865836e-07};
        double[] out = fs.tran1(pix.length, pix, true);
        for (int k = 0; k < pix.length; k++) {
            assertTrue(
                    Math.abs(out[k] - want[k]) <= 1.0e-12 * want[k],
                    "pixel " + pix[k] + " gives " + out[k] + ", C " + want[k]);
        }
        int[] n = new int[1];
        FitsChan fc = writtenOver1000Pixels(fs, n);
        assertEquals(0, n[0], "a grism at grazing diffraction must write no description");
        assertNull(fc.getFitsS("CTYPE1"), "a grism at grazing diffraction must write no CTYPE1");
    }

    // ------------------------------------------------------------------
    // Grism axes against the C probe probes/grismmap_probe.c
    // ------------------------------------------------------------------

    private static final java.util.Map<String, String> GRISM_PROBE =
            uk.ac.starlink.ast.testsupport.ProbeOutput.load("grismmap_probe");

    private static String g(double v) {
        return CFormat.format("%.17g", v);
    }

    /** The probe's {@code pixels}: pixels 1, 50 and 100 transformed forward, and back. */
    private static void pixels(List<String> out, FrameSet fs) {
        double[] pix = {1.0, 50.0, 100.0};
        double[] w = fs.tran1(3, pix, true);
        double[] back = fs.tran1(3, w, false);
        for (int i = 0; i < 3; i++) {
            out.add("pixel " + g(pix[i]) + " -> " + g(w[i]) + " -> " + g(back[i]));
        }
    }

    /** The probe's report of an error, without the line naming the C source. */
    private static void error(List<String> out, AstException e) {
        for (String line : uk.ac.starlink.ast.testsupport.ProbeOutput.trimLines(e.getMsgText())
                .split("\n", -1)) {
            out.add("!  " + line);
        }
        out.add("status " + e.getStatus());
    }

    /** {@code text}'s lines, trailing white space removed, without the last newline. */
    private static void addText(List<String> out, String text) {
        String t = uk.ac.starlink.ast.testsupport.ProbeOutput.trimLines(text);
        out.add(t.endsWith("\n") ? t.substring(0, t.length() - 1) : t);
    }

    /** The cards of {@code fc}, as the probe lists them. */
    private static void cards(List<String> out, FitsChan fc) {
        for (String card : FitsHeaders.foundCards(fc)) {
            out.add(uk.ac.starlink.ast.testsupport.ProbeOutput.trimLines(card));
        }
    }

    /** The probe's {@code fitsrw}: the header read with the encoding, written with it and read back. */
    private static String fitsrw(String encoding, String... header) {
        List<String> out = new ArrayList<>();
        FitsChan fc = FitsHeaders.chan(header);
        fc.setEncoding(encoding);
        fc.clear("Card");
        AstObject obj;
        try {
            obj = fc.read();
        } catch (AstException e) {
            error(out, e);
            return String.join("\n", out) + "\n";
        }
        if (obj == null) {
            return "read nothing\n";
        }
        FrameSet fs = (FrameSet) obj;
        out.add("read " + fs.astClass());
        pixels(out, fs);
        addText(
                out,
                ChannelText.dump(
                        fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT).simplify()));
        FitsChan wfc = new FitsChan();
        wfc.setEncoding(encoding);
        int n = wfc.write(fs);
        out.add("-- written " + n);
        cards(out, wfc);
        if (n != 0) {
            wfc.clear("Card");
            try {
                AstObject back = wfc.read();
                if (back == null) {
                    out.add("-- read back nothing");
                } else {
                    out.add("-- read back " + back.astClass());
                    pixels(out, (FrameSet) back);
                }
            } catch (AstException e) {
                error(out, e);
            }
        }
        return String.join("\n", out) + "\n";
    }

    /** The probe's {@code fitswrite}: a FrameSet from a GRID Frame to the SpecFrame written FITS-WCS. */
    private static String fitswrite(Mapping map, String specattrs) {
        List<String> out = new ArrayList<>();
        Frame grid = new Frame(1);
        grid.setDomain("GRID");
        FrameSet fs = new FrameSet(grid);
        SpecFrame sf = new SpecFrame();
        sf.set(specattrs);
        fs.addFrame(FrameSet.AST__BASE, map, sf);
        FitsChan wfc = new FitsChan();
        wfc.setEncoding("FITS-WCS");
        int n = wfc.write(fs);
        out.add("written " + n);
        cards(out, wfc);
        pixels(out, fs);
        if (n != 0) {
            wfc.clear("Card");
            out.add("-- read back");
            pixels(out, (FrameSet) wfc.read());
        }
        return String.join("\n", out) + "\n";
    }

    /**
     * The relative difference from C's allowed the values that depend on the rate of change of the
     * grism parameter at CRVAL: the WinMap's scale and shift in a read Mapping, the world
     * coordinates and the pixel coordinates transformed back, and CDELT. C's {@code astRate}
     * estimates the rate numerically from the Mapping's values at points about CRVAL, and
     * java.lang.Math's {@code asin} and {@code tan} give some of those values 1 ULP, and near
     * CRVAL, where the grism parameter is the difference of two nearly equal angles, up to 32 ULP
     * from C's libm (measured against the pinned C library for the {@code AWAV-GRA} and nm cases).
     * The rates then differ from C's by 1.7e-10 and 8e-10 of their values in those cases.
     */
    private static final double GRISM_RTOL = 1.0e-8;

    /**
     * Whether a line holds values that depend on the rate (see {@link #GRISM_RTOL}): a {@code
     * pixel} line, the WinMap's {@code Sft1} or {@code Scl1}, or a CDELT card.
     */
    private static boolean rateDerived(String line) {
        String t = line.trim();
        return t.startsWith("pixel ") || t.startsWith("Sft1 =") || t.startsWith("Scl1 =") || line.startsWith("CDELT");
    }

    /**
     * Whether {@code got} is C's {@code want} without the lines naming the C source of an error:
     * each line the same, but for the numbers of a line holding rate-derived values ({@link
     * #rateDerived}), which need be within {@link #GRISM_RTOL} of C's, and the numbers of other
     * lines, which need be within libm rounding; a number on a card may be written to a width the
     * white space beside it absorbs.
     */
    static boolean grismMatchesC(String got, String want) {
        List<String> g = CValues.lines(got);
        List<String> w = new ArrayList<>();
        for (String line : CValues.lines(want)) {
            if (!line.contains("AST: Error in routine")) {
                w.add(line);
            }
        }
        if (g.size() != w.size()) {
            return false;
        }
        for (int i = 0; i < g.size(); i++) {
            String gl = g.get(i) + "\n";
            String wl = w.get(i) + "\n";
            boolean ok = rateDerived(w.get(i))
                    ? CValues.nativeStringsWithinRelative(gl, wl, GRISM_RTOL)
                    : CValues.nativeStringsWithinLibmRounding(gl, wl);
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static void assertGrismProbe(String name, String got) {
        String want = GRISM_PROBE.get(name);
        if (want == null || !grismMatchesC(got, want)) {
            assertEquals(want, got, name);
        }
    }

    private static final String[] GRI_HEADER = {
        "CTYPE1  = 'WAVE-GRI'",
        "CRVAL1  =            5.0E-7",
        "CRPIX1  =                1.0",
        "CDELT1  =            1.0E-9",
        "CUNIT1  = 'm       '",
        "PV1_0   =            9.0E5",
        "PV1_1   =                1.0",
        "PV1_2   =                0.0",
        "PV1_3   =                1.0",
        "PV1_4   =                0.0",
        "PV1_5   =                0.0",
        "PV1_6   =                0.0"
    };

    private static final String[] GRA_HEADER = {
        "CTYPE1  = 'AWAV-GRA'",
        "CRVAL1  =            5.0E-7",
        "CRPIX1  =               10.0",
        "CDELT1  =            1.0E-9",
        "CUNIT1  = 'm       '",
        "PV1_0   =            6.0E5",
        "PV1_1   =               -2.0",
        "PV1_2   =               10.0",
        "PV1_3   =                1.5",
        "PV1_4   =             -100.0",
        "PV1_5   =                2.0",
        "PV1_6   =                3.0"
    };

    /**
     * {@code -GRI} and {@code -GRA} headers read with each encoding, and written back with it, as
     * C reads and writes them: FITS-WCS writes the grism axis with each parameter that differs
     * from its default; FITS-PC and FITS-IRAF write the CTYPE without the parameters, so the
     * header does not read back; FITS-AIPS and FITS-AIPS++ write nothing; FITS-CLASS and DSS
     * refuse the header, and NATIVE finds nothing in it.
     */
    @Test
    void grismHeadersReadAndWriteAsC() {
        for (String enc : new String[] {
            "FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++", "FITS-CLASS", "NATIVE", "DSS"
        }) {
            assertGrismProbe("fits_gri_" + enc, fitsrw(enc, GRI_HEADER));
            assertGrismProbe("fits_gra_" + enc, fitsrw(enc, GRA_HEADER));
        }
    }

    /**
     * Grism axes in vacuum wavelength dispersed in air, in frequency, and in nm read and written
     * as C does; a fractional order is rounded, and a radio velocity axis, which does not convert
     * to wavelength, and an order whose rounding puts the reference ray outside the grism, are
     * refused.
     */
    @Test
    void otherGrismHeadersReadAndWriteAsC() {
        assertGrismProbe(
                "fits_wave_gra",
                fitsrw(
                        "FITS-WCS",
                        "CTYPE1  = 'WAVE-GRA'",
                        "CRVAL1  =            5.0E-7",
                        "CRPIX1  =                1.0",
                        "CDELT1  =            1.0E-9",
                        "CUNIT1  = 'm       '",
                        "PV1_0   =            9.0E5",
                        "PV1_1   =                1.0"));
        assertGrismProbe(
                "fits_freq_gri",
                fitsrw(
                        "FITS-WCS",
                        "CTYPE1  = 'FREQ-GRI'",
                        "CRVAL1  =           6.0E14",
                        "CRPIX1  =                1.0",
                        "CDELT1  =           1.0E12",
                        "CUNIT1  = 'Hz      '",
                        "PV1_0   =            9.0E5",
                        "PV1_1   =                1.0"));
        assertGrismProbe(
                "fits_gri_nm",
                fitsrw(
                        "FITS-WCS",
                        "CTYPE1  = 'WAVE-GRI'",
                        "CRVAL1  =              500.0",
                        "CRPIX1  =                1.0",
                        "CDELT1  =                1.0",
                        "CUNIT1  = 'nm      '",
                        "PV1_0   =            9.0E5",
                        "PV1_1   =                1.0"));
        assertGrismProbe(
                "fits_vrad_gri",
                fitsrw(
                        "FITS-WCS",
                        "CTYPE1  = 'VRAD-GRI'",
                        "CRVAL1  =              100.0",
                        "CRPIX1  =                1.0",
                        "CDELT1  =                1.0",
                        "PV1_0   =            9.0E5",
                        "PV1_1   =                1.0"));
        assertGrismProbe(
                "fits_gri_half_order",
                fitsrw(
                        "FITS-WCS",
                        "CTYPE1  = 'WAVE-GRI'",
                        "CRVAL1  =            5.0E-7",
                        "CRPIX1  =                1.0",
                        "CDELT1  =            1.0E-9",
                        "CUNIT1  = 'm       '",
                        "PV1_0   =            9.0E5",
                        "PV1_1   =                1.5"));
        assertGrismProbe(
                "fits_gri_negative_half_order",
                fitsrw(
                        "FITS-WCS",
                        "CTYPE1  = 'WAVE-GRI'",
                        "CRVAL1  =            5.0E-7",
                        "CRPIX1  =                1.0",
                        "CDELT1  =            1.0E-9",
                        "CUNIT1  = 'm       '",
                        "PV1_0   =            9.0E5",
                        "PV1_1   =               -2.5"));
    }

    private static Mapping pixelToGrism() {
        return new CmpMap(new ShiftMap(new double[] {-50.0}), new ZoomMap(1, 0.002), true);
    }

    private static GrismMap grism() {
        GrismMap g = new GrismMap();
        g.set("GrismG=9.0E5,GrismM=1,GrismWaveR=5.0E-7");
        return g;
    }

    /**
     * FrameSets whose Mapping ends in a GrismMap are written as {@code -GRI} axes, as C writes
     * them: in wavelength, and in frequency, whose Mapping ends in a GrismMap once the SpecFrame
     * is set to wavelength; a GrismMap inverted twice is still not inverted. A GrismMap followed
     * by a ShiftMap is not at the end of the Mapping, and one followed by a ZoomMap to nm is not
     * written either.
     */
    @Test
    void grismFrameSetsWriteAsC() {
        assertGrismProbe(
                "write_shift_zoom_grism", fitswrite(new CmpMap(pixelToGrism(), grism(), true), "System=WAVE,Unit=m"));
        assertGrismProbe(
                "write_grism_then_zoom_nm",
                fitswrite(
                        new CmpMap(pixelToGrism(), new CmpMap(grism(), new ZoomMap(1, 1.0e9), true), true),
                        "System=WAVE,Unit=nm"));
        SpecMap w2f = new SpecMap(1, 0);
        w2f.specAdd("WVTOFR", new double[0]);
        assertGrismProbe(
                "write_grism_freq",
                fitswrite(new CmpMap(pixelToGrism(), new CmpMap(grism(), w2f, true), true), "System=FREQ,Unit=Hz"));
        assertGrismProbe(
                "write_grism_then_shift",
                fitswrite(
                        new CmpMap(
                                new CmpMap(pixelToGrism(), grism(), true), new ShiftMap(new double[] {1.0e-9}), true),
                        "System=WAVE,Unit=m"));
        GrismMap twice = grism();
        twice.invert();
        twice.invert();
        assertGrismProbe(
                "write_grism_inverted", fitswrite(new CmpMap(pixelToGrism(), twice, true), "System=WAVE,Unit=m"));
    }
}
