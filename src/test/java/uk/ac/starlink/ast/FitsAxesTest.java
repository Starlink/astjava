package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * FrameSets of arrays with any number and order of pixel axes, written to a FITS-WCS header and read back: a
 * translation of C's {@code ast_tester/testfitsaxes.c}, except for its tests of the CAR projection, which are
 * in {@link FitsProjectionsTest}. After each test, every failure that its checks found is reported.
 */
class FitsAxesTest {

    private static final double TOL = FitsAxesChecks.TOL;
    private static final double PIXTOL = FitsAxesChecks.PIXTOL;
    private static final double TABTOL = FitsAxesChecks.TABTOL;
    private static final double TABPIXTOL = FitsAxesChecks.TABPIXTOL;

    private final FitsAxesChecks checks = new FitsAxesChecks();

    @AfterEach
    void everyCheckPassed() {
        checks.assertPassed();
    }

    private static FrameSet read(String... cards) {
        return FitsHeaders.readFrameSet(FitsHeaders.chan(cards));
    }

    private static FrameSet slice(FrameSet fs, int nax, int[] source, double... pixel) {
        return FitsAxesChecks.slice(fs, nax, source, pixel);
    }

    private static int[] ints(int... v) {
        return v;
    }

    /**
     * Slices through a cube, some of which have an axis with a single pixel. The values on some world axes are
     * constant, except for rounding errors.
     */
    @Test
    void slicesThroughACube() {
        Object[][] spec = {
            {"WAVE", "m", 6.563E-7, 2.5E-10},
            {"WAVE", "m", 1.2E-10, 1.0E-13},
            {"FREQ", "Hz", 1.42E9, 1.0E4},
            {"ENER", "J", 3.02675E-19, -1.153E-22},
            {"VRAD", "m/s", 7000.0, 500.0}
        };
        Object[][] slices = {
            {"cube", 3, ints(1, 2, 3, 0)},
            {"image", 2, ints(1, 2, 0, 0)},
            {"transposed-image", 2, ints(2, 1, 0, 0)},
            {"long-slit", 2, ints(1, 0, 2, 0)},
            {"long-slit-north", 2, ints(0, 2, 1, 0)},
            {"slit", 1, ints(1, 0, 0, 0)},
            {"slit-north", 1, ints(0, 1, 0, 0)},
            {"spectrum", 1, ints(0, 0, 1, 0)},
            {"image-unit3", 3, ints(1, 2, 0, 0)},
            {"image-unit2", 3, ints(1, 3, 0, 0)},
            {"image-unit1", 3, ints(2, 3, 0, 0)},
            {"slit-unit2", 2, ints(1, 0, 0, 0)},
            {"spectrum-unit1", 2, ints(0, 0, 2, 0)},
            {"long-slit-unit34", 4, ints(0, 2, 1, 0)}
        };
        int[] cubedim = {40, 30, 50};

        // Each spectral axis is used in a cube with three axes, and the first one in a cube with four.
        for (int i = 0; i < 12; i++) {
            int n = i / 2 % 5;
            int nax = i / 2 == 5 ? 4 : 3;
            boolean tilted = i % 2 == 1;
            FrameSet whole = FitsAxesChecks.cube(
                    nax, tilted, (String) spec[n][0], (String) spec[n][1], (Double) spec[n][2], (Double) spec[n][3]);

            // Each slice is taken with the world axes in the original order and reversed.
            for (Object[] s : slices) {
                int snax = (Integer) s[1];
                int[] source = (int[]) s[2];
                if (snax > nax) {
                    continue;
                }
                for (boolean reversed : new boolean[] {false, true}) {
                    FrameSet fs = slice(whole, snax, source, 7.123, 12.456, 1.0, 1.0);
                    if (reversed) {
                        int[] perm = new int[nax];
                        for (int k = 0; k < nax; k++) {
                            perm[k] = nax - k;
                        }
                        fs.permAxes(perm);
                    }
                    checks.checkWrite(
                            s[0] + "-" + spec[n][0] + n + "-" + nax + "axes" + (tilted ? "-tilted" : "")
                                    + (reversed ? "-reversed" : ""),
                            fs,
                            FitsAxesChecks.sliceDim(snax, 3, source, cubedim),
                            false,
                            TOL,
                            PIXTOL);
                }
            }
        }
    }

    /**
     * The headers of two slit spectrometers, UIST and ViSP. Each describes three world axes, of which two
     * change along the slit and one along the spectrum.
     */
    @Test
    void slitSpectrometers() {
        FrameSet uist = read(
                "CTYPE1  = 'WAVE    '",
                "CUNIT1  = 'um      '",
                "CTYPE2  = 'RA---TAN'",
                "CTYPE3  = 'DEC--TAN'",
                "CRVAL1  = 1.5225",
                "CDELT1  = -0.0002",
                "CRPIX1  = 512.5",
                "CRVAL2  = 145.7189803",
                "CDELT2  = 0.00003339",
                "CRPIX2  = 480.5",
                "CRVAL3  = 31.8414684",
                "CDELT3  = -0.00003339",
                "CRPIX3  = 480.5",
                "PC2_2   = -0.707107",
                "PC2_3   = -0.707107",
                "PC3_2   = 0.707107",
                "PC3_3   = -0.707107",
                "RADESYS = 'FK5     '",
                "EQUINOX = 2000.0");
        String[] visp = {
            "CTYPE1  = 'DEC--TAN'",
            "CTYPE2  = 'AWAV    '",
            "CTYPE3  = 'RA---TAN'",
            "CUNIT2  = 'nm      '",
            "CRVAL1  = -11.84301419340401",
            "CDELT1  = 8.27777777777777E-06",
            "CRPIX1  = 1177.644487725673",
            "CRVAL2  = 630.2051",
            "CDELT2  = 0.00162511509639976",
            "CRPIX2  = -23.0",
            "CRVAL3  = 209.0605605703389",
            "CDELT3  = 1.48372329380796E-05",
            "CRPIX3  = 538.5158798322228",
            "PC1_1   = 0.8902837701898194",
            "PC1_3   = 0.771966600043408",
            "PC3_1   = 0.2400175993721449",
            "PC3_3   = -0.8915165773587704",
            "LONPOLE = 180.0",
            "RADESYS = 'ICRS    '"
        };
        int[] vispdim = {2555, 976, 1};
        int[] source = {1, 2, 0};
        checks.checkWrite("uist", slice(uist, 2, source, 1.0, 1.0, 1.0), ints(1024, 1024), false, TOL, PIXTOL);
        checks.checkWrite("visp", slice(read(visp), 2, source, 1.0, 1.0, 1.0), vispdim, false, TOL, PIXTOL);
        checks.checkWrite("visp-unit3", read(visp), vispdim, false, TOL, PIXTOL);
    }

    /**
     * The example files that describe an array with fewer pixel axes than world axes. The missing pixel axes
     * are added when the header of a spectrum that has WCSAXES of 3 and NAXIS of 1 is read, so that FrameSet is
     * also checked with only the pixel axis that the spectrum has. The Symbol of the wavelength axis in {@code
     * degen1.ast} is a CTYPE value from a draft of FITS-WCS paper III, and is replaced by the standard one.
     */
    @Test
    void exampleFiles() throws IOException {
        checks.checkWrite(
                "ifu", FitsHeaders.readFrameSet(FitsHeaders.fixture("ifu.head")), ints(40, 20, 1), false, TOL, PIXTOL);
        AstObject obj = new Channel(
                        new ByteArrayInputStream(
                                Fixtures.read("wcsconv/inputs/degen1.ast").getBytes(StandardCharsets.UTF_8)),
                        null)
                .read();
        FrameSet degen1 = assertInstanceOf(FrameSet.class, obj);
        degen1.set("Symbol(1)=WAVE");
        checks.checkWrite("degen1", degen1, ints(40, 20, 1), false, TOL, PIXTOL);
        FrameSet degen = FitsHeaders.readFrameSet(FitsHeaders.fixture("wcsconv/inputs/degen-wcsaxes.head"));
        checks.checkWrite("degen-wcsaxes", degen, ints(1024, 1, 1), false, TOL, PIXTOL);
        checks.checkWrite(
                "degen-wcsaxes-spectrum",
                slice(degen, 1, ints(1, 0, 0), 1.0, 1.0, 1.0),
                ints(1024),
                false,
                TOL,
                PIXTOL);
    }

    /**
     * The way in which a header describes the axes. There are several headers that give the right world
     * coordinates for an array that has fewer pixel axes than world axes. These should be the ones that are
     * easiest to use.
     */
    @Test
    void theKeywordsAreEasyToUse() {
        // The wavelength varies across the sky, slowly and then rapidly.
        String[] tilted = {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CTYPE3  = 'WAVE    '",
            "CUNIT3  = 'nm      '",
            "CRPIX1  = 20.5",
            "CRPIX2  = 15.5",
            "CRPIX3  = 5.0",
            "CRVAL1  = 150.125",
            "CRVAL2  = 32.25",
            "CRVAL3  = 656.3",
            "CDELT1  = -5.0E-5",
            "CDELT2  = 5.0E-5",
            "CDELT3  = 0.25",
            "PC3_1   = 0.5",
            "PC3_2   = 0.25"
        };
        String[] steep = {
            "CTYPE1  = 'WAVE    '",
            "CTYPE2  = 'RA---TAN'",
            "CTYPE3  = 'DEC--TAN'",
            "CUNIT1  = 'nm      '",
            "CRPIX1  = 20.5",
            "CRPIX2  = 15.5",
            "CRPIX3  = 5.0",
            "CRVAL1  = 656.3",
            "CRVAL2  = 150.125",
            "CRVAL3  = 32.25",
            "CDELT1  = 0.25",
            "CDELT2  = -5.0E-5",
            "CDELT3  = 5.0E-5",
            "PC1_1   = 5.0",
            "PC1_2   = 2.5",
            "PC1_3   = 1.0",
            "PC2_1   = 1.0",
            "PC2_2   = 0.0",
            "PC3_2   = 1.0",
            "PC3_3   = 0.0"
        };

        // The energy is in joules, so its values are very small. The position at the middle pixel is equivalent
        // to a tiny fraction of a pixel, so it should be written as zero.
        String[] energy = {
            "CTYPE1  = 'POS     '",
            "CTYPE2  = 'ENER    '",
            "CUNIT2  = 'J       '",
            "CRPIX1  = 20.0",
            "CRPIX2  = 1.0",
            "CRVAL1  = 1.0E-10",
            "CRVAL2  = 3.0E-19",
            "CDELT1  = 0.5",
            "CDELT2  = -1.0E-22"
        };

        // No axis depends on more than one other.
        String[] plain = {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CTYPE3  = 'FREQ    '",
            "CUNIT3  = 'Hz      '",
            "CRPIX1  = 20.5",
            "CRPIX2  = 15.5",
            "CRPIX3  = 5.0",
            "CRVAL1  = 150.125",
            "CRVAL2  = 32.25",
            "CRVAL3  = 1.42E+09",
            "CDELT1  = -5.0E-5",
            "CDELT2  = 5.0E-5",
            "CDELT3  = 1.0E+04"
        };

        // The first pixel axis is a slit that is ten degrees or so from north, and is not quite perpendicular
        // to the spectra. Refraction moves the spectra to the east as the wavelength increases.
        String[] refraction = {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CTYPE3  = 'WAVE    '",
            "CUNIT3  = 'nm      '",
            "CRPIX1  = 20.5",
            "CRPIX2  = 15.5",
            "CRPIX3  = 5.0",
            "CRVAL1  = 150.125",
            "CRVAL2  = 32.25",
            "CRVAL3  = 656.3",
            "CDELT1  = -5.0E-5",
            "CDELT2  = 5.0E-5",
            "CDELT3  = 0.25",
            "PC1_1   = 0.1",
            "PC1_2   = 0.05",
            "PC1_3   = 1.0",
            "PC2_1   = 1.0",
            "PC2_2   = 0.0",
            "PC2_3   = -0.1",
            "PC3_1   = 0.5",
            "PC3_2   = 1.0",
            "PC3_3   = 0.0"
        };

        // The wavelength and position are slightly tilted.
        String[] distance = {
            "CTYPE1  = 'WAVE    '",
            "CTYPE2  = 'POS     '",
            "CTYPE3  = 'DIST    '",
            "CUNIT1  = 'um      '",
            "CRPIX1  = 20.0",
            "CRPIX2  = 15.0",
            "CRPIX3  = 1.0",
            "CRVAL1  = 1.5",
            "CRVAL2  = 0.0",
            "CRVAL3  = 1.0",
            "CDELT1  = 4.0E-4",
            "CDELT2  = 0.5",
            "CDELT3  = 100.0",
            "PC1_3   = 2.0E-5",
            "PC2_1   = 1.0E-4"
        };

        // Only the wavelength changes along this spectrum, so it should be the first axis. No other world
        // coordinate can be changed on its own without changing the position in the spectrum.
        checkKeywords(
                "keys-spectrum",
                tilted,
                1,
                ints(0, 0, 1),
                "CTYPE1  = 'WAVE    '",
                "CTYPE2  = 'RA---TAN'",
                "CTYPE3  = 'DEC--TAN'");
        checkKeywords(
                "keys-spectrum-unit13",
                tilted,
                3,
                ints(0, 0, 2),
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'WAVE    '",
                "CTYPE3  = 'DEC--TAN'");

        // A change in distance is exactly parallel to the first pixel axis of this image, but is equivalent to
        // much less than a millionth of a pixel.
        checkKeywords(
                "keys-distance",
                distance,
                2,
                ints(1, 2, 0),
                "CTYPE1  = 'WAVE    '",
                "CTYPE2  = 'POS     '",
                "CTYPE3  = 'DIST    '");

        // The position on the sky should not depend on the third pixel axis, since the image does not have one.
        checkKeywords(
                "keys-image",
                steep,
                2,
                ints(1, 2, 0),
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "CTYPE3  = 'WAVE    '",
                "PC1_3   = 0.0",
                "PC2_3   = 0.0");

        // The size of a pixel on an axis with a constant value is arbitrary. It should be simple, but the value
        // must not be lost to rounding errors when the value at pixel zero is found.
        checkKeywords(
                "keys-constant",
                plain,
                2,
                ints(1, 2, 0),
                "CTYPE3  = 'FREQ    '",
                "CRPIX3  = 1.0",
                "CRVAL3  = 1.41996E+09",
                "CDELT3  = 1.0");
        checkKeywords(
                "keys-energy",
                energy,
                1,
                ints(1, 0),
                "CTYPE2  = 'ENER    '",
                "CRPIX1  = 20.0",
                "CRPIX2  = 1.0",
                "CRVAL1  = 0.0",
                "CRVAL2  = 3.0E-19",
                "CDELT2  = 3.0E-19");

        // The pixel axis that is missing from the image of a slit is perpendicular to the slit, with the same
        // pixel size. Right ascension increases to the left.
        checkKeywords(
                "keys-slit-east",
                plain,
                2,
                ints(1, 0, 2),
                "CTYPE1  = 'RA---TAN'",
                "CTYPE3  = 'DEC--TAN'",
                "CDELT1  = -5.0E-5",
                "CDELT3  = 5.0E-5");
        checkKeywords(
                "keys-slit-north",
                plain,
                2,
                ints(0, 1, 2),
                "CTYPE1  = 'DEC--TAN'",
                "CTYPE3  = 'RA---TAN'",
                "CDELT1  = 5.0E-5",
                "CDELT3  = -5.0E-5");
        checkKeywords(
                "keys-refraction",
                refraction,
                2,
                ints(1, 2, 0),
                "CTYPE1  = 'DEC--TAN'",
                "CTYPE2  = 'WAVE    '",
                "CTYPE3  = 'RA---TAN'",
                "PC1_1   = 0.9950371902",
                "PC1_2   = 0.0",
                "PC1_3   = -0.09950371902");
    }

    private void checkKeywords(String test, String[] cards, int nax, int[] source, String... want) {
        FrameSet fs = read(cards);
        int[] dim = FitsAxesChecks.sliceDim(nax, fs.getNin(), source, ints(40, 30, 50));
        fs = slice(fs, nax, source, 7.123, 12.456, 1.0);
        checks.checkWrite(test, fs, dim, false, TOL, PIXTOL);
        checks.checkCards(test, checks.writeHeader(test, fs, dim, false), want);
    }

    /**
     * Arrays in which the change along a world axis from one pixel to the next is not much larger than the
     * rounding errors in its values. None of these should need a look-up table, even if one is allowed.
     */
    @Test
    void smallChanges() {
        int[] image = {1, 2, 0};
        int[] dim = {40, 30};
        int[] timedim = {64, 100};

        // The radio velocity, which is found from a frequency that changes by a few times its rounding error
        // over the whole image.
        FrameSet fs = slice(
                read(
                        "CTYPE1  = 'FREQ    '",
                        "CTYPE2  = 'RA---TAN'",
                        "CTYPE3  = 'DEC--TAN'",
                        "CUNIT1  = 'Hz      '",
                        "RESTFRQ = 1.420405752E+09",
                        "CRPIX1  = 1.0",
                        "CRPIX2  = 20.5",
                        "CRPIX3  = 15.5",
                        "CRVAL1  = 1.42E+09",
                        "CRVAL2  = 150.125",
                        "CRVAL3  = 32.25",
                        "CDELT1  = 1.0E+04",
                        "CDELT2  = -5.0E-5",
                        "CDELT3  = 5.0E-5",
                        "PC1_1   = 2.0E-12",
                        "PC1_3   = 1.0",
                        "PC2_1   = 1.0",
                        "PC2_2   = 0.0",
                        "PC3_2   = 1.0",
                        "PC3_3   = 0.0"),
                2,
                image,
                1.0,
                1.0,
                1.0);
        fs.set("System(1)=VRAD,Unit(1)=m/s");
        checks.checkWrite("small-velocity", fs, dim, false, TOL, PIXTOL);
        checks.checkCards(
                "small-velocity", checks.writeHeader("small-velocity", fs, dim, true), "CTYPE3  = 'VRAD    '");

        // The right ascension changes by a billionth of a pixel per channel. Positions within about 1.0E-11
        // degrees of the reference point are not distinguished from it when finding a pixel position.
        fs = slice(
                read(
                        "CTYPE1  = 'RA---TAN'",
                        "CTYPE2  = 'DEC--TAN'",
                        "CTYPE3  = 'WAVE    '",
                        "CUNIT3  = 'nm      '",
                        "CRPIX1  = 250.0",
                        "CRPIX2  = 1.0",
                        "CRPIX3  = 1.0",
                        "CRVAL1  = 150.125",
                        "CRVAL2  = 32.25",
                        "CRVAL3  = 656.3",
                        "CDELT1  = -2.0E-4",
                        "CDELT2  = 2.0E-4",
                        "CDELT3  = 0.1",
                        "PC1_1   = 1.0E-9",
                        "PC1_2   = 1.0",
                        "PC2_2   = 0.0",
                        "PC2_3   = 1.0",
                        "PC3_1   = 1.0",
                        "PC3_3   = 0.0"),
                1,
                ints(1, 0, 0),
                1.0,
                1.0,
                1.0);
        checks.checkWrite("small-drift", fs, ints(500), false, TOL, 0.05);

        // An interferometer image with pixels of a few micro-arcseconds. It is rotated by a small angle, so the
        // change in right ascension along the second pixel axis is small, but is larger than its rounding error.
        fs = slice(
                read(
                        "CTYPE1  = 'RA---SIN'",
                        "CTYPE2  = 'DEC--SIN'",
                        "CTYPE3  = 'FREQ    '",
                        "CUNIT3  = 'Hz      '",
                        "CRPIX1  = 20.5",
                        "CRPIX2  = 15.5",
                        "CRPIX3  = 1.0",
                        "CRVAL1  = 150.125",
                        "CRVAL2  = 32.25",
                        "CRVAL3  = 2.3E+11",
                        "CDELT1  = -1.0E-9",
                        "CDELT2  = 1.0E-9",
                        "CDELT3  = 1.0E+09",
                        "PC1_2   = -1.0E-4",
                        "PC2_1   = 1.0E-4"),
                2,
                image,
                1.0,
                1.0,
                1.0);
        checks.checkWrite("small-vlbi", fs, dim, false, TOL, 10 * PIXTOL);

        // Dates with a spacing of 2.2 microseconds. This is less than four times larger than the interval
        // between numbers that can be told apart.
        Frame time = new Frame(1);
        time.set("Domain=MJD,Symbol(1)=MJD,Unit(1)=d");
        fs = FitsAxesChecks.frameSet(
                new MathMap(1, 1, new String[] {"t=60000+2.55E-11*(y-1)"}, new String[] {"y=1+(t-60000)/2.55E-11"}),
                time);
        checks.checkWrite("small-time", fs, ints(100), false, TOL, 0.5);
        checks.checkCards("small-time", checks.writeHeader("small-time", fs, ints(100), true), "CTYPE1  = 'MJD     '");

        // In a spectrogram, there is a delay between one channel and the next.
        SpecFrame freq = new SpecFrame();
        freq.set("System=FREQ,Unit=Hz");
        fs = FitsAxesChecks.frameSet(
                new MathMap(
                        2, 2, new String[] {"f=1.42E9+1E5*(x-1)", "t=60000+2.55E-11*(y-1+0.5*(x-1))"}, new String[] {
                            "x=1+(f-1.42E9)/1E5", "y=1+(t-60000)/2.55E-11-0.5*(x-1)"
                        }),
                new CmpFrame(freq, time));
        checks.checkWrite("small-spectrogram", fs, timedim, false, TOL, 0.5);

        // A wavelength that is linear in frequency and varies along both pixel axes, as do the dates. The
        // rounding error in a date is equivalent to about a thousandth of a pixel.
        fs = read(
                "CTYPE1  = 'WAVE-F2W'",
                "CTYPE2  = 'MJD     '",
                "CUNIT1  = 'nm      '",
                "CUNIT2  = 'd       '",
                "CRPIX1  = 32.0",
                "CRPIX2  = 1.0",
                "CRVAL1  = 500.0",
                "CRVAL2  = 60000.0",
                "CDELT1  = 0.5",
                "CDELT2  = 1.0E-8",
                "PC1_2   = 0.1",
                "PC2_1   = 0.5");
        checks.checkWrite("small-coupled", fs, timedim, false, 1.0E-4, 0.05);
        checks.checkCards(
                "small-coupled",
                checks.writeHeader("small-coupled", fs, timedim, false),
                "CTYPE1  = 'WAVE-F2W'",
                "CTYPE2  = 'MJD     '");
    }

    /** A quadratic function of one variable. */
    private static PolyMap quadratic(double c0, double c1, double c2) {
        PolyMap map = new PolyMap(1, 1, 3, new double[] {c0, 1.0, 0.0, c1, 1.0, 1.0, c2, 1.0, 2.0}, 0, null);
        map.set("IterInverse=1,NiterInverse=20,TolInverse=1.0E-12");
        return map;
    }

    private static WinMap winMap(double ina, double inb, double outa, double outb) {
        return new WinMap(1, new double[] {ina}, new double[] {inb}, new double[] {outa}, new double[] {outb});
    }

    private static SpecFrame specFrame(String settings) {
        SpecFrame frame = new SpecFrame();
        frame.set(settings);
        return frame;
    }

    /**
     * Spectral axes that describe one quantity and are linear in another. Each one is checked on its own, in a
     * cube, and in an image across which the wavelength varies.
     */
    @Test
    void spectralAxesLinearInAnotherQuantity() {
        String[][] spec = {
            {"FREQ", "Hz"}, {"ENER", "J"}, {"WAVN", "1/m"}, {"WAVE", "m"}, {"AWAV", "m"},
            {"VRAD", "m/s"}, {"VOPT", "km/s"}, {"ZOPT", " "}, {"BETA", " "}, {"VELO", "km/s"}
        };
        String[] shape = {"spectrum", "cube", "image"};
        MatrixMap tilt = new MatrixMap(3, 3, new double[][] {{1.0, 0.0, 0.0}, {0.0, 1.0, 0.0}, {0.75, 0.25, 1.0}});
        MathMap exp = new MathMap(1, 1, new String[] {"s=exp(x)"}, new String[] {"x=log(s)"});

        // The celestial axes.
        FrameSet whole = FitsAxesChecks.cube(3, false, "WAVE", "m", 1.0, 1.0);
        Frame sky = whole.getFrame(FrameSet.AST__CURRENT).pickAxes(2, ints(1, 2), null);
        Mapping skymap = FitsAxesChecks.mapping(whole).mapSplit(ints(1, 2), new int[3]);

        for (int i = 0; i < 10; i++) {
            for (String linear : new String[] {"FREQ", "WAVE", "AWAV", "VELO", "LOG"}) {
                boolean uselog = "LOG".equals(linear);
                String system = uselog ? spec[i][0] : linear;
                for (double f0 : new double[] {1.42E9, 5.0E14, 1.5E18}) {
                    // Conversions between wavelength in air and in vacuum are only defined for visible light. A
                    // logarithmic axis cannot have negative values.
                    boolean air = "AWAV".equals(system) || "AWAV".equals(spec[i][0]);
                    if ((air && f0 != 5.0E14) || (uselog && i > 4)) {
                        continue;
                    }
                    for (int k = 0; k < 3; k++) {
                        // A spectral Frame that describes the linear quantity, and its values at the two ends of
                        // the spectrum. The source is at the reference position of the celestial axes, if there
                        // are any.
                        SpecFrame frame = specFrame("System=FREQ,Unit=Hz,StdOfRest=Bary,RestFreq=" + f0 + " Hz");
                        if (k > 0) {
                            frame.set("RefRA=10:00:30,RefDec=32:15:00");
                        }
                        SpecFrame linframe = (SpecFrame) frame.copy();
                        linframe.set("System=" + system);
                        linframe.clear("Unit(1)");
                        double[] ends =
                                frame.convert(linframe, " ").tran1(2, new double[] {1.001 * f0, 1.06 * f0}, true);

                        // The spectrum, changed to describe the required quantity.
                        Mapping map = uselog
                                ? new CmpMap(winMap(1.0, 100.0, Math.log(ends[0]), Math.log(ends[1])), exp, true)
                                : winMap(1.0, 100.0, ends[0], ends[1]);
                        FrameSet fs = FitsAxesChecks.frameSet(map, linframe);
                        fs.set("System=" + spec[i][0]);
                        fs.set("Unit(1)=" + spec[i][1]);

                        // If required, it is the spectral axis of a cube, or of a slice that is not perpendicular
                        // to the spectral axis.
                        if (k > 0) {
                            map = new CmpMap(skymap, FitsAxesChecks.mapping(fs), false);
                            if (k == 2) {
                                map = new CmpMap(tilt, map, true);
                            }
                            fs = FitsAxesChecks.frameSet(map, new CmpFrame(sky, fs.getFrame(FrameSet.AST__CURRENT)));
                            if (k == 2) {
                                fs = slice(fs, 2, ints(1, 2, 0), 1.0, 1.0, 10.0);
                            }
                        }
                        checks.checkWrite(
                                shape[k] + "-" + spec[i][0] + "-" + linear + "-" + f0 + "Hz",
                                fs,
                                k > 0 ? ints(40, 30, 100) : ints(100),
                                false,
                                TOL,
                                PIXTOL);
                    }
                }
            }
        }
    }

    /** Spectral axes that are almost linear, or have a very small range of values. */
    @Test
    void almostLinearAndNarrowSpectra() {
        int[] source = {1, 2, 0};
        int[] dim = {40, 30, 100};

        // A wavelength scale that departs from a straight line by a twentieth of a pixel is close enough to be
        // written as linear. The header should still give the rest frame.
        FrameSet fs =
                FitsAxesChecks.frameSet(quadratic(500.0, 0.5, 1.0E-5), specFrame("System=WAVE,Unit=nm,StdOfRest=Topo"));
        checks.checkWrite("almost-linear", fs, ints(100), false, 1.0E-3, 0.1);

        // The echo of a planetary radar. The range of frequencies is so small that the rounding errors in them
        // are significant compared with the largest departure from a straight line that is usually allowed. The
        // header should still use the original units.
        fs = FitsAxesChecks.frameSet(
                winMap(1.0, 100.0, 2.38E9, 2.38E9 + 0.99), specFrame("System=FREQ,Unit=Hz,StdOfRest=Topo"));
        checks.checkWrite("narrow-spectrum", fs, ints(100), false, TOL, 1.0E-3);
        checks.checkCards(
                "narrow-spectrum",
                checks.writeHeader("narrow-spectrum", fs, ints(100), false),
                "CTYPE1  = 'FREQ    '",
                "CUNIT1  = 'Hz      '",
                "SPECSYS = 'TOPOCENT'");

        // Images in which the value on the third world axis changes by about 1.0E-9 (frequency) or 1.0E-10
        // (distance) of itself. A departure from a straight line of a few rounding errors is then about 1.0E-7
        // of the change in value. The axis should always be described as linear, and not by some algorithm that
        // happens to fit as well.
        for (int i = 0; i < 60; i++) {
            double change = Math.pow(10.0, -8.94 + 0.007 * i);
            fs = slice(
                    FitsAxesChecks.cube(3, true, "FREQ", "Hz", 1.42E9, 1.42E9 * change / 27.5),
                    2,
                    source,
                    1.0,
                    1.0,
                    10.0);
            String test = "tiny-change-FREQ-" + i;
            checks.checkCards(test, checks.writeHeader(test, fs, dim, false), "CTYPE3  = 'FREQ    '");
            change = Math.pow(10.0, -10.2 + 0.007 * i);
            fs = slice(
                    FitsAxesChecks.cube(3, true, "DIST", "m", 244.6, 244.6 * change / 27.5), 2, source, 1.0, 1.0, 10.0);
            test = "tiny-change-DIST-" + i;
            checks.checkCards(test, checks.writeHeader(test, fs, dim, false), "CTYPE3  = 'DIST    '");
        }

        // The velocities in this cube differ by less than a millimetre per second, so the effect of rounding
        // errors is not negligible. The header should not say that the velocity, which is linear in frequency,
        // is related to frequency by a non-linear algorithm.
        fs = FitsAxesChecks.cube(3, true, "VRAD", "m/s", 1.5E6, 2.0E-6);
        checks.checkCards(
                "tiny-velocity",
                checks.writeHeader("tiny-velocity", fs, ints(40, 30, 20), false),
                "CTYPE3  = 'VRAD    '");

        // The header of a cube with a single channel should still say that the wavelength is linear in
        // frequency.
        fs = FitsAxesChecks.cube(3, false, "WAVE-F2W", "m", 6.563E-7, 2.5E-10);
        checks.checkWrite("one-channel", fs, ints(40, 30, 1), false, TOL, PIXTOL);
        checks.checkCards(
                "one-channel", checks.writeHeader("one-channel", fs, ints(40, 30, 1), false), "CTYPE3  = 'WAVE-F2W'");
    }

    /**
     * Radio spectra in which the frequency decreases from 1.4 GHz in steps of 10 MHz. There are 100 channels,
     * but if this is not known when the header is written then a larger number is assumed, and the frequency is
     * not positive in some of those. The wavelength is infinite in one of them, and a velocity does not depend
     * on the sign of the frequency. The same is then done for cubes of unknown size, and slices through them, in
     * which the spectral value changes along every pixel axis.
     */
    @Test
    void wideSpectraOfUnknownLength() {
        for (String system : new String[] {"WAVE", "VELO", "VOPT", "BETA"}) {
            FrameSet fs = FitsAxesChecks.frameSet(
                    winMap(1.0, 100.0, 1.4E9, 1.4E9 - 99.0E7),
                    specFrame("System=FREQ,Unit=Hz,StdOfRest=Topo,RestFreq=1.42E9 Hz"));
            fs.set("System=" + system);
            checks.checkWrite("wide-spectrum-" + system, fs, ints(-100), false, TOL, PIXTOL);
        }
        for (String ctype : new String[] {"WAVE-F2W", "FREQ-W2F"}) {
            FrameSet fs = "WAVE-F2W".equals(ctype)
                    ? FitsAxesChecks.cube(3, true, ctype, "m", 6.563E-7, 5.0E-9)
                    : FitsAxesChecks.cube(3, true, ctype, "Hz", 4.57E14, 4.0E12);
            int[] dim = {-40, -30, -20};
            checks.checkWrite("wide-cube-" + ctype, fs, dim, false, TOL, PIXTOL);
            checks.checkWrite(
                    "wide-image-" + ctype, slice(fs, 2, ints(1, 2, 0), 1.0, 1.0, 10.0), dim, false, TOL, PIXTOL);
        }
    }

    /**
     * Arrays in which a spectral axis, a simple axis or a pair of celestial axes can only be described by a
     * look-up table, with every order of the pixel axes and of the world axes. Each world axis varies along a
     * different pixel axis, or is constant, or the two celestial axes both vary along the same pixel axis (as
     * they do along a slit).
     */
    @Test
    void lookUpTablesWithEveryOrderOfTheAxes() {
        int[][] order = {{1, 2, 3}, {1, 3, 2}, {2, 1, 3}, {2, 3, 1}, {3, 1, 2}, {3, 2, 1}};
        int[][] source = {
            {1, 2, 3}, {1, 3, 2}, {2, 1, 3}, {2, 3, 1}, {3, 1, 2}, {3, 2, 1}, {1, 2, 0},
            {2, 1, 0}, {1, 0, 2}, {2, 0, 1}, {0, 1, 2}, {0, 2, 1}, {1, 1, 2}, {2, 2, 1}
        };
        int[] full = {60, 60, 100};

        for (String name : new String[] {"spectrum", "simple", "sky", "all"}) {
            boolean skyTable = "sky".equals(name) || "all".equals(name);
            for (int j = 0; j < 14; j++) {
                // A pair of celestial axes cannot be described by a look-up table if one of them is constant.
                if (skyTable && (source[j][0] == 0 || source[j][1] == 0)) {
                    continue;
                }
                int nax = j < 6 ? 3 : 2;
                for (int[] perm : order) {
                    FrameSet fs = slice(tableCube(name, skyTable), nax, source[j], 15.0, 15.0, 15.0);
                    fs.permAxes(perm.clone());
                    checks.checkWrite(
                            String.format(
                                    Locale.ROOT,
                                    "%s-table-%d%d%d-%d%d%d",
                                    name,
                                    source[j][0],
                                    source[j][1],
                                    source[j][2],
                                    perm[0],
                                    perm[1],
                                    perm[2]),
                            fs,
                            FitsAxesChecks.sliceDim(nax, 3, source[j], full),
                            true,
                            TABTOL,
                            TABPIXTOL);
                }
            }
        }

        // A spectrum with no celestial axes.
        checks.checkWrite(
                "spectrum-only-table",
                FitsAxesChecks.frameSet(quadratic(1.0E6, 1.0E3, 10.0), specFrame("System=FREQ,Unit=Hz")),
                ints(100),
                true,
                TABTOL,
                TABPIXTOL);
    }

    /** A cube in which the axes that {@code name} says need a look-up table. */
    private static FrameSet tableCube(String name, boolean skyTable) {
        FrameSet whole = FitsAxesChecks.cube(3, false, "FREQ", "Hz", 3.45E11, 1.0E7);
        Frame world = whole.getFrame(FrameSet.AST__CURRENT);
        Frame sky = world.pickAxes(2, ints(1, 2), null);
        Frame other = world.pickAxes(1, ints(3), null);
        Mapping skymap = FitsAxesChecks.mapping(whole).mapSplit(ints(1, 2), new int[3]);
        Mapping othermap = FitsAxesChecks.mapping(whole).mapSplit(ints(3), new int[3]);

        // The source is taken to be at the position of the first pixel when a header with a look-up table for
        // the celestial axes is read.
        if (skyTable) {
            SkyFrame icrs = new SkyFrame();
            icrs.set("System=ICRS");
            sky = icrs;
            skymap = new CmpMap(quadratic(2.6, 1.0E-4, 1.0E-6), quadratic(0.5, 1.0E-4, 1.0E-6), false);
            ((SpecFrame) other).setRefPos(icrs, 2.600101, 0.500101);
        }

        // The name of a simple axis cannot have more than four characters, since "-TAB" is added to it in the
        // header. The frequencies are so far below the default rest frequency that the corresponding velocities
        // are all equal to the speed of light.
        if ("simple".equals(name)) {
            other = new Frame(1);
            other.set("Domain=DIST,Symbol(1)=DIST,Unit(1)=mm");
            othermap = quadratic(500.0, 0.5, 0.005);
        } else if ("all".equals(name)) {
            other.set("System=WAVE,Unit(1)=nm");
            othermap = quadratic(500.0, 0.5, 0.005);
        } else if ("spectrum".equals(name)) {
            other.clear("RestFreq");
            othermap = quadratic(1.0E6, 1.0E3, 10.0);
        }
        return FitsAxesChecks.frameSet(new CmpMap(skymap, othermap, false), new CmpFrame(sky, other));
    }

    /**
     * An array with one pixel axis and two world axes, of which the first is logarithmic. The inverse
     * transformation finds the pixel position from both world coordinates. If the second is held fixed, the
     * position is a linear function of the first, even though the first is not a linear function of position.
     */
    @Test
    void aLogarithmicAxis() {
        Frame frame = new Frame(2);
        frame.set("Domain=DIST-POS,Symbol(1)=DIST,Symbol(2)=POS");
        FrameSet fs = FitsAxesChecks.frameSet(
                new MathMap(1, 2, new String[] {"d=exp(0.01*x)", "p=0.5*x"}, new String[] {"x=2*p*d/exp(0.02*p)"}),
                frame);
        checks.checkWrite("log-axis", fs, ints(100), false, TOL, PIXTOL);
        checks.checkCards(
                "log-axis",
                checks.writeHeader("log-axis", fs, ints(100), false),
                "CTYPE1  = 'DIST-LOG'",
                "CTYPE2  = 'POS     '");
    }

    /**
     * An array with 1000 pixels on each of two axes, in which the first world coordinate is {@code x + k*( x -
     * 500 )*( y - 500 )} and any others are linear.
     */
    private static FrameSet crossTerm(String k, int nout) {
        String[] fwd = {"u=x+" + k + "*(x-500)*(y-500)", "v=y", "w=x+2*y"};
        String[] inv = {"x=(u+500*" + k + "*(v-500))/(1+" + k + "*(v-500))", "y=v"};
        Frame frame = null;
        for (int i = 1; i <= nout; i++) {
            Frame axis = new Frame(1);
            axis.set("Domain=AX" + i + ",Symbol(1)=AX" + i);
            frame = frame == null ? axis : new CmpFrame(frame, axis);
        }
        return FitsAxesChecks.frameSet(new MathMap(2, nout, Arrays.copyOf(fwd, nout), inv), frame);
    }

    /**
     * Mappings that are linear along every line that is parallel to a pixel axis, but are not linear as a whole.
     */
    @Test
    void aMappingWithACrossTerm() {
        // The effect of one axis depends on the position on another. This changes the first world coordinate by
        // up to 25 pixels.
        checks.checkRefused("cross-term", crossTerm("1.0E-4", 2), 1000, 1000);
        checks.checkRefused("cross-term-3axes", crossTerm("1.0E-4", 3), 1000, 1000);

        // It does not matter if the array has a single pixel on the other axis. This is so for an axis with an
        // index larger than the value of NAXIS.
        checks.checkWrite("cross-term-one-row", crossTerm("1.0E-4", 2), ints(1000, 1), false, TOL, PIXTOL);
        checks.checkWrite("cross-term-beyond-naxis", crossTerm("1.0E-4", 2), ints(1000, 0), false, TOL, PIXTOL);

        // If the change is no more than 0.025 of a pixel, it can be ignored.
        checks.checkWrite("small-cross-term", crossTerm("1.0E-7", 2), ints(1000, 1000), false, 1.0E-4, 0.1);
        checks.checkWrite("small-cross-term-3axes", crossTerm("1.0E-7", 3), ints(1000, 1000), false, 1.0E-4, 0.1);

        // An image slicer. Every 100 rows of the image show a different slit, and the slits are side by side, so
        // the position along a slit increases with row number within each group of rows but then starts again.
        Mapping[] slit = new Mapping[10];
        for (int i = 0; i < 10; i++) {
            slit[i] = new CmpMap(
                    new CmpMap(
                            new ShiftMap(new double[] {0.0, -100.0 * i}),
                            new MatrixMap(2, 3, new double[][] {{1.0, 0.0}, {0.0, 1.0}, {0.0, 0.0}}),
                            true),
                    new ShiftMap(new double[] {0.0, 0.0, 7.0 * i}),
                    true);
        }
        MathMap selector = new MathMap(2, 1, new String[] {"slit=int((y-1)/100)+1"}, new String[] {"x", "y"});
        checks.checkRefused(
                "slicer", FitsAxesChecks.frameSet(new SwitchMap(selector, null, slit), new Frame(3)), 1000, 1000);
    }

    /**
     * Images of a cube with an extra pixel axis that has no effect on the world coordinates. It has several
     * pixels, or its length is not known, or its index is larger than the value of NAXIS.
     */
    @Test
    void aPixelAxisWithNoEffect() {
        FrameSet fs =
                slice(FitsAxesChecks.cube(3, false, "FREQ", "Hz", 1.42E9, 1.0E4), 3, ints(1, 2, 0), 7.123, 12.456, 1.0);
        checks.checkRefused("unused-axis", fs, 40, 30, 50);
        checks.checkRefused("unused-axis-length-unknown", fs, 40, 30, -1);
        checks.checkWrite("unused-axis-beyond-naxis", fs, ints(40, 30, 0), false, TOL, PIXTOL);
    }

    /**
     * Which headers show that a pixel axis with no NAXISi keyword has a single pixel. An axis with an index
     * larger than the value of NAXIS does, but only if NAXIS gives the number of axes in the image. The header
     * of a table does not say how many axes an image that is stored in it has. A FITS-CLASS header always
     * describes three axes, whatever the value of NAXIS. The FrameSet written is that of an image which has a
     * third pixel axis that has no effect, or that of a CLASS cube.
     */
    @Test
    void theLengthOfAnAxisBeyondNaxis() {
        String[] two = {"NAXIS   = 2", "NAXIS1  = 40", "NAXIS2  = 30"};
        assertEquals(1, writeUnused(two));
        assertEquals(1, writeUnused("XTENSION= 'IMAGE   '", two[0], two[1], two[2]));
        assertEquals(0, writeUnused(two[1], two[2]));
        assertEquals(0, writeUnused());
        assertEquals(0, writeUnused("NAXIS   = 0"));
        assertEquals(0, writeUnused("NAXIS   = 3", two[1], two[2]));
        assertEquals(0, writeUnused("XTENSION= 'BINTABLE'", two[0], two[1], two[2]));

        FitsChan fc = FitsHeaders.chan("NAXIS   = 1", "NAXIS1  = 1024");
        fc.setEncoding("FITS-CLASS");
        FrameSet cls = FitsHeaders.readFrameSet(FitsHeaders.fixture("wcsconv/inputs/class-sfl.head"));
        assertEquals(1, fc.write(cls));
    }

    private static int writeUnused(String... cards) {
        FitsChan fc = FitsHeaders.chan(cards);
        fc.setEncoding("FITS-WCS");
        return fc.write(slice(
                FitsAxesChecks.cube(3, false, "FREQ", "Hz", 1.42E9, 1.0E4), 3, ints(1, 2, 0), 7.123, 12.456, 1.0));
    }

    // ---- Projections ----

    /**
     * The tolerances for the CSC projection, which is defined by one polynomial for each direction; they are
     * not exactly the inverse of each other.
     */
    private static final double CSCTOL = 1.0E-3;

    private static final double CSCPIXTOL = 0.1;

    private static List<String> image(String name, double crpix1, double crpix2, double crval2, double pixel) {
        List<String> cards = new ArrayList<>();
        cards.add("CTYPE1  = 'RA---" + name + "'");
        cards.add("CTYPE2  = 'DEC--" + name + "'");
        cards.add("RADESYS = 'ICRS'");
        cards.add("CRPIX1  = " + crpix1);
        cards.add("CRPIX2  = " + crpix2);
        cards.add("CRVAL1  = 120.0");
        cards.add("CRVAL2  = " + CFormat.format("%.17G", crval2));
        cards.add("CDELT1  = " + -pixel);
        cards.add("CDELT2  = " + pixel);
        return cards;
    }

    private static FrameSet readImage(List<String> cards) {
        return FitsHeaders.readFrameSet(FitsHeaders.chan(cards.toArray(new String[0])));
    }

    private static boolean hasCard(FitsChan fc, String name) {
        fc.clear("Card");
        return fc.testFits(name);
    }

    /** Images of the whole sky, whose corners are outside the projection, in another coordinate system. */
    @Test
    void imagesOfTheWholeSky() {
        String[] name = {
            "CYP", "CEA", "CAR", "MER", "SFL", "PAR", "MOL", "AIT", "HPX", "ARC", "ZEA", "XPH", "TSC", "QSC"
        };
        for (int i = 0; i < name.length; i++) {
            double[] crpix = {50.5, 25.5};
            int[] dim = {100, 50};
            if (i == 10) {
                crpix = new double[] {32.5, 32.5};
                dim = new int[] {64, 64};
            } else if (i == 9 || i == 11) {
                crpix = new double[] {50.5, 50.5};
                dim = new int[] {100, 100};
            } else if (i > 11) {
                crpix = new double[] {88.0, 38.0};
                dim = new int[] {100, 75};
            }
            for (double dec : new double[] {0.0, 60.0}) {
                FrameSet fs = readImage(image(name[i], crpix[0], crpix[1], dec, 3.6));
                fs.setC("System", "ECLIPTIC");
                checks.checkWrite(
                        "wholesky-" + name[i] + "-dec" + dec,
                        fs,
                        dim,
                        false,
                        FitsAxesChecks.TOL,
                        FitsAxesChecks.PIXTOL);
            }
        }
    }

    /**
     * Maps of the whole sky in the HPX projection. Near the poles the sky is cut into facets, whose edges
     * are at 45 degrees to the pixel axes and pass through many pixel centres. A position on an edge has the
     * same celestial coordinates as one on the edge of the next facet, and the two can be confused because
     * of rounding errors. That must not make the map appear to be distorted.
     */
    @Test
    void facetsOfTheHpxProjection() {
        for (int i = 0; i < 16; i++) {
            int facets = (i & 1) == 0 ? 4 : 3;
            double lon = (i >> 1 & 1) == 0 ? 0.0 : 180.0;
            boolean sized = (i >> 2 & 1) == 1;
            boolean reversed = (i >> 3 & 1) == 1;
            int[] dim = {sized ? 720 : -720, sized ? 360 : -360};
            String test = "facets-" + facets + "-ra" + lon + (reversed ? "-reversed" : "") + (sized ? "" : "-nosize");
            FrameSet fs = readImage(Arrays.asList(
                    "CTYPE1  = 'RA---HPX'",
                    "CTYPE2  = 'DEC--HPX'",
                    "RADESYS = 'ICRS'",
                    "PV2_1   = " + facets,
                    "PV2_2   = 3",
                    "CRPIX1  = 360.5",
                    "CRPIX2  = 180.5",
                    "CRVAL1  = " + lon,
                    "CRVAL2  = 0.0",
                    "CDELT1  = -0.5",
                    "CDELT2  = 0.5"));

            // Reverse the direction of longitude in half of them.
            if (reversed) {
                MatrixMap flip = new MatrixMap(2, 2, MatrixMap.DIAGONAL, new double[] {-1.0, 1.0});
                fs = FitsAxesChecks.frameSet(
                        new CmpMap(FitsAxesChecks.mapping(fs), flip, true), fs.getFrame(FrameSet.AST__CURRENT));
            }
            checks.checkWrite(test, fs, dim, false, FitsAxesChecks.TOL, FitsAxesChecks.PIXTOL);
        }
    }

    /**
     * Every projection, with its reference point at each celestial pole and between them, with a default and
     * another LONPOLE, and in a coordinate system that is changed after the header has been read, which
     * changes the value of LONPOLE.
     */
    @Test
    void everyProjectionIsWrittenBack() {
        // The projections and their parameters, with the native latitude of the reference point.
        String[] name = {
            "AZP", "TAN", "STG", "SIN", "ARC", "ZPN", "ZEA", "AIR", "AZP", "SZP", "SIN", "XPH", "SZP", "SZP", "CYP",
            "CEA", "CAR", "MER", "SFL", "PAR", "MOL", "AIT", "COP", "COE", "COD", "COO", "BON", "PCO", "TSC", "CSC",
            "QSC", "HPX"
        };
        double[][] pv = new double[name.length][];
        pv[0] = new double[] {2.0, 0.0, 0.0};
        pv[5] = new double[] {1.0, 0.0, 0.1};
        pv[7] = new double[] {45.0, 0.0, 0.0};
        pv[8] = new double[] {2.0, 30.0, 0.0};
        pv[9] = new double[] {2.0, 30.0, 60.0};
        pv[10] = new double[] {0.1, 0.2, 0.0};
        pv[12] = new double[] {2.0, 90.0, 60.0};
        pv[13] = new double[] {2.0, 30.0, 90.0};
        pv[14] = new double[] {1.0, 0.7, 0.0};
        pv[15] = new double[] {0.5, 0.0, 0.0};
        for (int i = 22; i < 26; i++) {
            pv[i] = new double[] {45.0, 25.0, 0.0};
        }
        pv[26] = new double[] {45.0, 0.0, 0.0};
        pv[31] = new double[] {4.0, 3.0, 0.0};

        // The size of a pixel in degrees, and whether LONPOLE is included with its default value (1) or
        // another value (2).
        String[] form = {"small", "wide", "wide-default", "small-lonpole", "wide-lonpole", "small-ecliptic"};
        double[] pixel = {0.2, 3.6, 3.6, 0.2, 3.6, 0.2};
        int[] given = {0, 0, 1, 2, 2, 0};
        int[] dim = {100, 100};
        for (int i = 0; i < name.length; i++) {
            double theta0 = i < 14 ? 90.0 : i >= 22 && i < 26 ? 45.0 : 0.0;
            for (double dec : new double[] {-90.0, -30.0, 60.0, 90.0}) {
                for (int f = 0; f < form.length; f++) {
                    double lonpole = dec >= theta0 ? 0.0 : 180.0;

                    // If the reference point is at a celestial pole, but not at a native one, the default is
                    // the only possible value of LONPOLE.
                    if (given[f] == 2) {
                        if (Math.abs(dec) == 90.0 && theta0 != 90.0) {
                            continue;
                        }
                        lonpole += 30.0;
                    }

                    // The faces of a cube cover native longitudes from -45 to 315 degrees.
                    boolean cube = name[i].endsWith("SC");
                    List<String> cards = image(name[i], cube && pixel[f] > 1.0 ? 88.0 : 40.5, 45.5, dec, pixel[f]);
                    for (int m = 0; m < 3 && pv[i] != null; m++) {
                        if (pv[i][m] != 0.0) {
                            cards.add("PV2_" + (m + 1) + "   = " + pv[i][m]);
                        }
                    }
                    if (given[f] != 0) {
                        cards.add("LONPOLE = " + lonpole);
                    }
                    String test = "proj" + (i + 1) + "-" + name[i] + "-dec" + dec + "-" + form[f];
                    FrameSet fs = readImage(cards);
                    if (f == 5) {
                        fs.setC("System", "ECLIPTIC");
                    }
                    // The native pole of these images is on the celestial equator, the limit beyond which there is
                    // no solution for its position. A rounding error in LONPOLE then moves it by about 2.5E-7
                    // degrees, which can put a pixel that is on the edge of a face of the cube on another face.
                    // The image does not then appear to be linear, and is not written (docs/c-library-bugs.md, "An
                    // image of a whole cube with an extreme value of LONPOLE is not always written"). For
                    // CRVAL1=120 it depends on the last bit of the cosine of 120 degrees.
                    if (cube && f == 4 && dec == 60.0 && checks.writeHeader(test, fs, dim, false) == null) {
                        continue;
                    }

                    boolean csc = "CSC".equals(name[i]);
                    checks.checkWrite(
                            test,
                            fs,
                            dim,
                            false,
                            csc ? CSCTOL : FitsAxesChecks.TOL,
                            csc ? CSCPIXTOL : FitsAxesChecks.PIXTOL);

                    // The original header did not need LONPOLE and LATPOLE in the first two forms, so the new
                    // one does not need them either.
                    FitsChan fc = checks.writeHeader(test, fs, dim, false);
                    if (fc != null && f < 2 && (hasCard(fc, "LONPOLE") || hasCard(fc, "LATPOLE"))) {
                        checks.fail(test, "the header has a LONPOLE or LATPOLE keyword");
                    }
                }
            }
        }
    }

    /** Images whose reference point is at or very close to a celestial pole and a native pole. */
    @Test
    void aReferencePointNearACelestialPole() {
        String[][] proj = {
            {"AZP", "PV2_1   = 2.0", "PV2_2   = 30.0"},
            {"SZP", "PV2_1   = 2.0", "PV2_2   = 30.0", "PV2_3   = 60.0"},
            {"SIN", "PV2_1   = 0.1", "PV2_2   = 0.2"},
            {"XPH"},
            {"CAR", "PV1_0   = 1.0", "PV1_1   = 0.0", "PV1_2   = 90.0"}
        };
        for (String[] p : proj) {
            for (double distance : new double[] {0.0, 1.0E-13, 1.0E-12, 1.0E-10, 1.0E-8, 1.0E-6}) {
                for (boolean south : new boolean[] {false, true}) {
                    for (boolean lonpole : new boolean[] {false, true}) {
                        double dec = south ? -(90.0 - distance) : 90.0 - distance;
                        List<String> cards = image(p[0], 40.5, 45.5, dec, 0.2);
                        cards.addAll(Arrays.asList(p).subList(1, p.length));
                        if (lonpole) {
                            cards.add("LONPOLE = 50.0");
                        }
                        checks.checkWrite(
                                "nearpole-" + p[0] + (south ? "-south" : "-north") + distance
                                        + (lonpole ? "-lonpole" : "-default"),
                                readImage(cards),
                                new int[] {100, 100},
                                false,
                                FitsAxesChecks.TOL,
                                FitsAxesChecks.PIXTOL);
                    }
                }
            }
        }
    }

    /**
     * Projections whose fiducial point is moved by parameters. The default LONPOLE depends on the native
     * longitude of that point in the FITS Standard, but not in FITS-WCS paper II, so if it is not zero the
     * header must give a value.
     */
    @Test
    void aShiftedFiducialPoint() {
        double[][] point = {{0.0, 85.0}, {0.0, 60.0}, {20.0, 60.0}, {-110.0, 35.0}};
        int[] dim = {100, 100};
        for (String name : new String[] {"TAN", "SIN", "ARC", "ZEA", "STG", "SZP", "SFL", "CAR", "AIT"}) {
            for (double[] pt : point) {
                for (String system : new String[] {"ICRS", "ECLIPTIC"}) {
                    List<String> cards = image(name, 40.5, 45.5, 25.0, 0.1);
                    cards.add("PV1_0   = 1.0");
                    cards.add("PV1_1   = " + pt[0]);
                    cards.add("PV1_2   = " + pt[1]);
                    if ("SZP".equals(name)) {
                        cards.add("PV2_1   = 2.0");
                    }
                    cards.add("LONPOLE = 180.0");
                    String test = "fiducial-" + name + "-" + pt[0] + "-" + pt[1] + "-" + system;
                    FrameSet fs = readImage(cards);
                    fs.setC("System", system);
                    checks.checkWrite(test, fs, dim, false, FitsAxesChecks.TOL, FitsAxesChecks.PIXTOL);
                    FitsChan fc = checks.writeHeader(test, fs, dim, false);
                    if (fc != null && pt[0] != 0.0 && !hasCard(fc, "LONPOLE")) {
                        checks.fail(test, "the header has no LONPOLE keyword");
                    }
                }
            }
        }
    }
}
