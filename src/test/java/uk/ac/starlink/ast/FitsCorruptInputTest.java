package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Corrupt FITS headers must give the C library's error, and never fail otherwise or hang: a
 * translation of C {@code ast_tester/testcorruptinput.c}'s {@code test_fits} and the FitsChan part
 * of its {@code test_documents}, and of the FITS tests of Rust {@code tests/test_corruptinput.rs}.
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>The C test checks only the status; where {@code probes/fitschan_read_fail_probe.c} or the
 *       Rust test gives C's messages, they are compared too.
 *   <li>C's {@code check_survives}, {@code check_dateobs} and {@code check_steps} run with a 10 s
 *       limit, as Rust's do, so that a hang fails rather than stalls.
 *   <li>The headers whose read the probe refuses with a card of no value, or with an alternate
 *       WCSAXES out of range, are smaller forms of Rust's open fuzz findings {@code
 *       undefined-cd-value-*} and {@code invalid-alternate-wcsaxes}.
 * </ul>
 */
class FitsCorruptInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static final String[] SKY = {
        "CTYPE1  = 'RA---TAN'",
        "CTYPE2  = 'DEC--TAN'",
        "CRVAL1  =                180.0",
        "CRVAL2  =                 45.0",
        "CRPIX1  =                256.5",
        "CRPIX2  =                256.5",
        "CDELT1  =              -0.0003",
        "CDELT2  =               0.0003"
    };

    private static String[] with(String[] base, String... extra) {
        List<String> out = new ArrayList<>(Arrays.asList(base));
        out.addAll(Arrays.asList(extra));
        return out.toArray(new String[0]);
    }

    /** C's {@code read_header}: the Object a FitsChan of the default attributes reads from {@code cards}. */
    private static AstObject readHeader(String... cards) {
        return FitsHeaders.chan(cards).read();
    }

    /**
     * The probe's account of a read of {@code cards} from a FitsChan with {@code settings}: the
     * messages of a failure, each as C's error report prints it, then its status, or the class read.
     */
    private static String probeText(String settings, String... cards) {
        FitsChan fc = new FitsChan();
        fc.set(settings);
        for (String card : cards) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        AstObject obj;
        try {
            obj = fc.read();
        } catch (AstException e) {
            StringBuilder sb = new StringBuilder();
            for (String m : HardeningOracleTest.messages(e)) {
                sb.append("!  ").append(m).append('\n');
            }
            return sb.append("status ").append(e.getStatus()).append('\n').toString();
        }
        return obj == null ? "read none\n" : "read " + obj.astClass() + "\n";
    }

    /** Fails unless {@code e} has {@code status} and C's whole ordered list of {@code messages}. */
    private static void assertC(AstException e, int status, String... messages) {
        assertEquals(status, e.getStatus(), e.getMsgText());
        assertEquals(String.join("\n", messages), e.getMsgText());
    }

    /**
     * C's {@code check_survives}: the header is read, the Object read transforms a position if it
     * is a 2-D Mapping, and is written as a dump and to a FitsChan, within 10 s; an {@link
     * AstException} is allowed anywhere, as C clears any error.
     */
    private static void survives(String... cards) {
        assertTimeoutPreemptively(
                LIMIT,
                () -> {
                    AstObject obj;
                    try {
                        obj = readHeader(cards);
                    } catch (AstException e) {
                        return;
                    }
                    if (obj == null) {
                        return;
                    }
                    if (obj instanceof Mapping) {
                        Mapping map = (Mapping) obj;
                        if (map.getNin() == 2 && map.getNout() == 2) {
                            try {
                                map.tran2(1, new double[] {10.0}, new double[] {20.0}, true);
                            } catch (AstException ignored) {
                                // C clears the error and goes on.
                            }
                            try {
                                map.tran2(1, new double[] {10.0}, new double[] {20.0}, false);
                            } catch (AstException ignored) {
                                // C clears the error and goes on.
                            }
                        }
                    }
                    try {
                        ChannelText.toCString(obj);
                    } catch (AstException ignored) {
                        // C clears the error and goes on.
                    }
                    try {
                        new FitsChan().write(obj);
                    } catch (AstException ignored) {
                        // C clears the error.
                    }
                },
                cards[cards.length - 1]);
    }

    /** C's {@code check_dateobs}: the DATE-OBS card of a FITS-WCS write of the header read, or null. */
    private static String dateObs(String... cards) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            AstObject obj = readHeader(cards);
            if (obj == null) {
                return null;
            }
            FitsChan fc = new FitsChan();
            fc.setEncoding("FITS-WCS");
            fc.write(obj);
            fc.clear("Card");
            return fc.findFits("DATE-OBS", false);
        });
    }

    /**
     * C's {@code check_steps}: the step in each world coordinate for one pixel along its own axis
     * of the FrameSet read, which must equal {@code want} to 1.0E-6 of its size.
     */
    private static void assertSteps(String what, String[] cards, double[] want) {
        double[] got = assertTimeoutPreemptively(LIMIT, () -> {
            AstObject obj = readHeader(cards);
            assertInstanceOf(FrameSet.class, obj, what);
            FrameSet fs = (FrameSet) obj;
            assertEquals(2, fs.getNin(), what);
            assertEquals(2, fs.getNout(), what);
            double[][] out = fs.tran2(3, new double[] {10.0, 11.0, 10.0}, new double[] {20.0, 20.0, 21.0}, true);
            for (double v : new double[] {out[0][0], out[0][1], out[1][0], out[1][2]}) {
                assertNotEquals(AstObject.AST__BAD, v, what);
            }
            return new double[] {out[0][1] - out[0][0], out[1][2] - out[1][0]};
        });
        for (int i = 0; i < 2; i++) {
            // C's own tolerance.
            assertEquals(want[i], got[i], 1.0e-6 * Math.abs(want[i]), what + " axis " + (i + 1));
        }
    }

    /**
     * C's {@code test_documents}: a floating value is formatted with FitsDigits digits in what is
     * left of the card, so -300 gives a card; the two parts of a complex value share the card; and
     * 300 digits, used as they are, do not fit, with Rust's message, which is C's.
     */
    @Test
    void fitsDigits() {
        FitsChan fc = new FitsChan();
        fc.setFitsDigits(-300);
        fc.setFits("VAL", 1.0E-300, null, false);
        fc.clear("Card");
        String card = fc.findFits("VAL", false);
        assertNotNull(card);
        assertTrue(card.contains("1.0E-300"), card);

        FitsChan cfc = new FitsChan();
        cfc.setFitsDigits(40);
        cfc.setFits("CVAL", -1.0 / 3.0, 1.0E-300, null, false);
        cfc.clear("Card");
        try {
            cfc.findFits("CVAL", false);
        } catch (AstException ignored) {
            // C clears any error: only a fault would fail the case.
        }

        FitsChan big = new FitsChan();
        big.setFitsDigits(300);
        big.setFits("VAL", 1.0E-20 / 3.0, null, false);
        big.clear("Card");
        assertC(
                assertThrows(AstException.class, () -> big.findFits("VAL", false)),
                AstException.AST__BDFTS,
                "astFindFits(FitsChan): Cannot encode floating point value 3.33333e-21 into a FITS header card for"
                        + " keyword 'VAL'.");
    }

    /** WCSAXES values that are not a number of axes FITS can describe are refused, with C's message. */
    @Test
    void fitsAxisCounts() {
        assertNotNull(readHeader(with(SKY, "WCSAXES =                    2")));
        Map<String, String> probe = ProbeOutput.load("fitschan_read_fail_probe");
        for (String value : new String[] {"2147483647", "1000", "1.0E300", "0", "-3"}) {
            String bad = String.format("WCSAXES = %20s", value);
            AstException e = assertThrows(AstException.class, () -> readHeader(with(SKY, bad)), bad);
            assertEquals(AstException.AST__BDFTS, e.getStatus(), bad);
        }
        for (String value :
                new String[] {"2147483647", "1000", "1.0E300", "0", "-3", "999.6", "0.4", "100", "2", "1.6", "99"}) {
            String name = "wcsaxes " + value;
            assertEquals(ProbeOutput.errorCase(probe, name), probeText(" ", with(SKY, "WCSAXES = " + value)), name);
        }
    }

    /** Hostile headers are read, written and transformed within 10 s, failing only with an AstException. */
    @Test
    @SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // survives asserts.
    void fitsSurvives() {
        survives(
                "WCSAXES =                    1",
                "CTYPE1  = 'RA---TAN-SIP'",
                "CTYPE2  = 'DEC--TAN-SIP'",
                "CRVAL1  =                180.0",
                "CRVAL2  =                 45.0",
                "CRPIX1  =                256.5",
                "CRPIX2  =                256.5",
                "CD1_1   =              -0.0003",
                "CD2_2   =               0.0003",
                "A_ORDER =                    2",
                "A_2_0   =               1.0E-6",
                "B_ORDER =                    2",
                "B_0_2   =               1.0E-6");
        survives(
                "CTYPE1  = ''",
                "CRVAL1  =                  1.0",
                "CRPIX1  =                  1.0",
                "CDELT1  =                  1.0");
        survives(
                "CTYPE1  = 'X'",
                "CRVAL1  =                  1.0",
                "CRPIX1  =                  1.0",
                "CDELT1  =                  1.0");
        for (String wat : new String[] {"WAT1_002=", "WAT1_002=                    5"}) {
            survives(
                    "CTYPE1  = 'RA---TNX'",
                    "CTYPE2  = 'DEC--TNX'",
                    "CRVAL1  =                110.5",
                    "CRVAL2  =                 55.8",
                    "CRPIX1  =               4189.8",
                    "CRPIX2  =                -30.1",
                    "CD1_1   =              -7.6E-7",
                    "CD2_1   =              -1.2E-4",
                    "CD1_2   =               1.2E-4",
                    "CD2_2   =              -1.3E-6",
                    "WAT0_001= 'system=image'",
                    "WAT1_001= 'wtype=tnx axtype=ra lngcor = \"3. 2. 2. 2. 0.005 0.49 '",
                    wat,
                    "WAT1_003= '0.25 0.49 -0.2 0.005 -0.001 \"'",
                    "WAT2_001= 'wtype=tnx axtype=dec latcor = \"3. 2. 2. 2. 0.005 0.49 '",
                    "WAT2_002= '0.25 0.49 0.15 -0.003 6.5E-4 \"'");
        }
        // Two longitude axes.
        survives(
                "CTYPE1  = 'RA---NCP'",
                "CTYPE2  = 'DEC--NCP'",
                "CTYPE3  = 'RA---TAN'",
                "CRVAL1  =                180.0",
                "CRVAL2  =                 45.0",
                "CRPIX1  =                256.5",
                "CRPIX2  =                256.5",
                "CDELT1  =              -0.0003",
                "CDELT2  =               0.0003");
        // A reference latitude that has 302 digits of degrees.
        survives(
                "CTYPE1  = 'RA---CAR'",
                "CTYPE2  = 'DEC--CAR'",
                "CRVAL1  =                  0.0",
                "CRVAL2  =              1.0E300",
                "CRPIX1  =                  1.0",
                "CRPIX2  =                  1.0",
                "CDELT1  =                 -1.0",
                "CDELT2  =                  1.0");
        // An equinox that puts the sidereal time far out of range.
        survives(with(SKY, "RADESYS = 'FK5'", "EQUINOX =           2147483647"));
        // A pixel size so small that its reciprocal is infinite: simplifying the Mapping must stop
        // when two Mappings hold the same infinite value.
        survives(
                "CTYPE1  = 'WAVE'",
                "CRVAL1  =               5.5E-7",
                "CRPIX1  =                513.0",
                "CDELT1  =               1e-320",
                "CUNIT1  = 'm'");
        // More WCS axes than pixel axes, rotated or celestial.
        survives(
                "WCSAXES =                   20",
                "CTYPE1  = 'PIXEL'",
                "CTYPE2  = 'PIXEL'",
                "CRVAL1  =                  0.0",
                "CRVAL2  =                  0.0",
                "CRPIX1  =                 50.0",
                "CRPIX2  =                 50.0",
                "CD1_1   =                  1.0",
                "CD1_2   =                  0.5",
                "CD2_1   =                 -0.5",
                "CD2_2   =                  1.0");
        survives(with(SKY, "WCSAXES =                   20"));
        // A logarithmic axis with a negative reference value that has a three digit exponent.
        survives(
                "CTYPE1  = 'FREQ-LOG'",
                "CRVAL1  = -1.2345678901234567E-300",
                "CRPIX1  =                512.5",
                "CDELT1  =                  1.0",
                "CUNIT1  = 'Hz'");
        // A rest frequency so small that the first step used to find a rate of change is zero.
        survives(
                "CTYPE1  = 'BETA-FRQ'",
                "CRVAL1  =               1.0E-6",
                "CRPIX1  =                512.5",
                "CDELT1  =               1.0E-8",
                "RESTFRQ =               1e-320",
                "SPECSYS = 'BARYCENT'");
        // A cube with two spectral axes.
        survives(
                "CTYPE1  = 'FREQ'",
                "CTYPE2  = 'PIXEL'",
                "CTYPE3  = 'FREQ-F2W'",
                "CRVAL1  =             1.4204E9",
                "CRVAL2  =                  0.0",
                "CRVAL3  =                  0.0",
                "CRPIX1  =                513.0",
                "CRPIX2  =                 50.0",
                "CRPIX3  =                 50.0",
                "CDELT1  =           2147483648",
                "CDELT2  =                  1.0",
                "CDELT3  =                  1.0",
                "CUNIT1  = 'Hz'",
                "SPECSYS = 'BARYCENT'",
                "RESTFRQ =             1.4204E9");
        // A spectral axis beside an axis with a blank CTYPE, and so a blank label.
        survives(
                "CTYPE1  = 'WAVE-F2W'",
                "CTYPE2  = ''",
                "CTYPE3  = 'GLAT-TAN'",
                "CRVAL1  =         2.1106114E-1",
                "CRVAL2  =               45.000",
                "CRVAL3  =                5.000",
                "CRPIX1  =              513.000",
                "CRPIX2  =               50.500",
                "CRPIX3  =                  NaN",
                "CDELT1  =         1.4868E-4",
                "CDELT2  =        -0.00083333",
                "CDELT3  =         0.00083333",
                "CUNIT1  = 'm       '",
                "RESTFRQ =       1.420405752E9",
                "SPECSYS = 'BARYCENT'",
                "MJD-OBS =            52413.59");
    }

    /** DATE-OBS is written for an epoch that has a calendar date, and not for one far beyond any date. */
    @Test
    void fitsDateObs() {
        String card = dateObs(with(SKY, "MJD-OBS =              55000.5"));
        assertNotNull(card);
        assertTrue(card.substring(10).startsWith("'2009-06-18T1"), card);
        for (String far : new String[] {"MJD-OBS =              1.0E300", "MJD-OBS =               1.0E10"}) {
            assertNull(dateObs(with(SKY, far)), far);
        }
    }

    /**
     * An axis with no CDELT card, or one that is not a number, has the default pixel size of 1.0;
     * a CDELT of zero is replaced by a millionth of CRVAL, or by 1.0 if CRVAL is zero or absent.
     */
    @Test
    void fitsPixelSteps() {
        String crval = "CRVAL1  =               5000.0";
        String zero = "CDELT1  =                  0.0";
        double[] unit = {1.0, 0.5};
        assertSteps("CDELT2 but no CDELT1", linear(crval), unit);
        assertSteps("CDELT1 = 'abc'", linear(crval, "CDELT1  = 'abc'"), unit);
        assertSteps("CDELT1 = 0.0, CRVAL1 = 5000.0", linear(crval, zero), new double[] {0.005, 0.5});
        assertSteps("CDELT1 = 0.0, CRVAL1 = 0.0", linear("CRVAL1  =                  0.0", zero), unit);
        assertSteps("CDELT1 = 0.0 and no CRVAL1", linear("COMMENT no reference value for axis 1", zero), unit);
    }

    /**
     * A CRVAL that is a number followed by other text does not convert, as {@code CnvType}'s
     * prologue says and as the Rust port reads it, so a zero CDELT beside it becomes 1.0; C's
     * {@code sscanf} leaves the number it read from the start of the text, and C gives 1.25E-5
     * (the Rust port's departure).
     */
    @Test
    void aCrvalThatIsNotWhollyANumberDoesNotConvert() {
        assertSteps(
                "CDELT1 = 0.0, CRVAL1 = '12.5abc'",
                linear("CRVAL1  = '12.5abc'", "CDELT1  =                  0.0"),
                new double[] {1.0, 0.5});
    }

    private static String[] linear(String crval1, String... cdelt1) {
        return with(
                new String[] {
                    "CTYPE1  = 'XPOS'",
                    "CTYPE2  = 'YPOS'",
                    crval1,
                    "CRVAL2  =                 10.0",
                    "CRPIX1  =                 10.0",
                    "CRPIX2  =                 20.0",
                    "CDELT2  =                  0.5"
                },
                cdelt1);
    }

    /**
     * A celestial axis with no partner is treated in the same way whatever projection its CTYPE
     * names: a CTYPE card on its own is ignored, and a header describing the whole axis is refused
     * with C's message.
     */
    @Test
    void fitsLoneCelestialAxis() {
        String[] lone = {
            "CTYPE1  = 'XPOS'",
            "CTYPE2  = 'YPOS'",
            "CRVAL1  =                 10.0",
            "CRVAL2  =                 20.0",
            "CRPIX1  =                 50.0",
            "CRPIX2  =                100.0",
            "CDELT1  =                  1.0",
            "CDELT2  =                  1.0"
        };
        String[] rest = {
            "CRVAL3  =                  5.0", "CRPIX3  =                  1.0", "CDELT3  =                  1.0"
        };
        Map<String, String> probe = ProbeOutput.load("fitschan_read_fail_probe");
        for (String ctype : new String[] {
            "DEC--GLS",
            "RA---GLS",
            "DEC--ATF",
            "RA---NCP",
            "DEC--NCP",
            "DEC--CAR",
            "RA---CAR",
            "DEC--ZPX",
            "RA---TNX",
            "DEC--TPV"
        }) {
            String[] cards = with(lone, "CTYPE3  = '" + ctype + "'");
            assertNotNull(readHeader(cards), ctype);
            assertEquals(ProbeOutput.errorCase(probe, "lone " + ctype), probeText(" ", cards), ctype);
            String[] full = with(cards, rest);
            AstException e = assertThrows(AstException.class, () -> readHeader(full), ctype);
            assertEquals(AstException.AST__BDFTS, e.getStatus(), ctype);
            assertEquals(ProbeOutput.errorCase(probe, "lone " + ctype + " full"), probeText(" ", full), ctype);
        }
    }

    /** A floating keyword value an int cannot hold is not converted to one. */
    @Test
    void fitsIntegerOverflow() {
        FitsChan fc = FitsHeaders.chan("NAXIS1  =              -1.0E300", "NAXIS2  =                100.0");
        assertEquals(100, fc.getFitsI("NAXIS2"));
        Integer naxis1;
        try {
            naxis1 = fc.getFitsI("NAXIS1");
        } catch (AstException e) {
            naxis1 = null;
        }
        assertNull(naxis1);
    }

    /**
     * An image dimension that is not a number fails a read, with C's messages, as the dimensions
     * are read with {@code astGetFitsF}; one that is missing does not.
     */
    @Test
    void fitsImageDimensionThatIsNotANumber() {
        String[] tail = {
            "CRVAL2  =                0.000 / Reference offset lat (deg)",
            "CRPIX2  =               50.500 / Reference pixel"
        };
        for (String naxis2 : new String[] {"NAXIS2  =          `      1000", "NAXIS2  = 'abc'"}) {
            AstException e = assertThrows(AstException.class, () -> readHeader(with(new String[] {naxis2}, tail)));
            assertEquals(AstException.AST__FTCNV, e.getStatus(), naxis2);
            List<String> messages = HardeningOracleTest.messages(e);
            assertTrue(
                    messages.contains("astGetFitsF(FitsChan): Cannot convert FITS keyword 'NAXIS2' to floating point."),
                    naxis2 + ": " + messages);
            assertTrue(
                    messages.contains("astGetFitsF(FitsChan): Cannot get value for FITS keyword 'NAXIS2'."),
                    naxis2 + ": " + messages);
        }
        readHeader(tail);
    }

    /**
     * A write reads the image dimensions from the FitsChan it writes to, as C's does, so one
     * holding an image dimension that is not a number fails it.
     */
    @Test
    void fitsWriteWithAnImageDimensionThatIsNotANumber() {
        AstObject obj = FitsHeaders.fixture("programs/joye_car_headers/CHIPASS_Equ.head")
                .read();
        assertNotNull(obj);
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.putFits("NAXIS1  = 'abc'", false);
        AstException e = assertThrows(AstException.class, () -> fc.write(obj));
        assertEquals(AstException.AST__FTCNV, e.getStatus(), e.getMsgText());
        assertTrue(
                HardeningOracleTest.messages(e)
                        .contains("astGetFitsF(FitsChan): Cannot convert FITS keyword 'NAXIS1' to floating point."),
                e.getMsgText());
    }

    /** A header whose CROTA must become a PC matrix fails without the CDELT of each celestial axis. */
    @Test
    void fitsCrotaWithoutBothCdelts() {
        String[] head = {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CRVAL1  =                150.0",
            "CRVAL2  =                  0.0",
            "CRPIX1  =                 10.0",
            "CROTA2  =                 30.0"
        };
        String[][] cases = {{"CDELT2  =                 0.01", "CDELT1"}, {"CDELT1  =                -0.01", "CDELT2"}};
        for (String[] c : cases) {
            AstException e = assertThrows(AstException.class, () -> readHeader(with(head, c[0])), c[0]);
            assertEquals(AstException.AST__BDFTS, e.getStatus(), c[0] + ": " + e.getMsgText());
            assertTrue(
                    HardeningOracleTest.messages(e)
                            .contains("astRead(FitsChan): Unable to find a value for FITS keyword \"" + c[1] + "\"."),
                    c[0] + ": " + e.getMsgText());
        }
    }

    /** A CAR header must give the longitude axis a CDELT, which C reads to bring the image into range. */
    @Test
    void fitsCarWithoutALongitudeCdelt() {
        AstException e = assertThrows(
                AstException.class,
                () -> readHeader(
                        "CTYPE1  = 'RA---CAR'",
                        "CTYPE2  = 'DEC--CAR'",
                        "CRVAL1  =                  0.0",
                        "CRVAL2  =                  0.0",
                        "CRPIX1  =                 10.0",
                        "CRPIX2  =                 10.0",
                        "CDELT2  =                 0.01"));
        assertEquals(AstException.AST__BDFTS, e.getStatus(), e.getMsgText());
        assertTrue(
                HardeningOracleTest.messages(e)
                        .contains("astRead(FitsChan): Unable to find a value for FITS keyword \"CDELT1\"."),
                e.getMsgText());
    }

    /**
     * Inside an Object written in the Native encoding, a card that is neither a comment nor an item
     * of a string or numeric value fails the read, with C's messages.
     */
    @Test
    void fitsNativeObjectWithACardItCannotHold() {
        String[][] cases = {{"ZOOM_A  =                    T", "ZOOM_A"}, {"CTYPE1  = 'x'", "CTYPE1"}};
        for (String[] c : cases) {
            AstException e = assertThrows(
                    AstException.class,
                    () -> readHeader(
                            "BEGAST_A= 'ZoomMap '",
                            "NIN_A   =                    1",
                            "ISA_A   = 'Mapping '",
                            c[0],
                            "ENDAST_A= 'ZoomMap '"));
            assertC(
                    e,
                    AstException.AST__BADIN,
                    "astRead(FitsChan): Cannot interpret the input data given by FITS keyword \"" + c[1] + "\".",
                    "Error while reading a ZoomMap from a FitsChan.");
        }
        AstObject obj = readHeader(
                "BEGAST_A= 'ZoomMap '",
                "NIN_A   =                    1",
                "ISA_A   = 'Mapping '",
                "COMMENT just a comment",
                "ENDAST_A= 'ZoomMap '");
        assertInstanceOf(ZoomMap.class, obj);
    }

    /** A WCS keyword with no value fails the read with C's message. */
    @Test
    void fitsWcsKeywordWithNoValue() {
        AstException e = assertThrows(
                AstException.class,
                () -> readHeader(
                        "CTYPE1  = 'RA---TAN'",
                        "CTYPE2  = 'DEC--TAN'",
                        "CRVAL1  =                 10.0",
                        "CRVAL2  =                 20.0",
                        "CRPIX1  =                  1.0",
                        "CRPIX2  =                  1.0",
                        "CDELT1  =",
                        "CDELT2  =                  0.1"));
        assertC(e, AstException.AST__FUNDEF, "The FITS keyword 'CDELT1' has an undefined value.");
    }

    /** A PC matrix that cannot be inverted fails the read with C's message. */
    @Test
    void fitsSingularPcMatrix() {
        AstException e = assertThrows(
                AstException.class,
                () -> readHeader(
                        "CTYPE1  = 'RA---TAN'",
                        "CTYPE2  = 'DEC--TAN'",
                        "CRVAL1  =                 10.0",
                        "CRVAL2  =                 20.0",
                        "CRPIX1  =                  1.0",
                        "CRPIX2  =                  1.0",
                        "CDELT1  =                 -0.1",
                        "CDELT2  =                  0.1",
                        "PC1_1   =                  1.0",
                        "PC1_2   =                  2.0",
                        "PC2_1   =                  2.0",
                        "PC2_2   =                  4.0"));
        assertC(
                e,
                AstException.AST__BDFTS,
                "astRead(FitsChan): Unusable rotation matrix (PC or CD) found in the FITS-WCS header - the matrix cannot"
                        + " be inverted.");
    }

    private static final String[] CD_PRIMARY = {
        "NAXIS   =                    2",
        "NAXIS1  =                  100",
        "NAXIS2  =                  100",
        "CTYPE1  = 'RA---TAN'",
        "CTYPE2  = 'DEC--TAN'",
        "CRVAL1  =                 10.0",
        "CRVAL2  =                 20.0",
        "CRPIX1  =                 50.0",
        "CRPIX2  =                 50.0",
        "CD1_1   =               -0.001",
        "CD2_2   ="
    };

    private static final String[] CD_ALTERNATE = {
        "NAXIS   =                    2",
        "NAXIS1  =                  100",
        "NAXIS2  =                  100",
        "CTYPE1  = 'RA---TAN'",
        "CTYPE2  = 'DEC--TAN'",
        "CRVAL1  =                 10.0",
        "CRVAL2  =                 20.0",
        "CRPIX1  =                 50.0",
        "CRPIX2  =                 50.0",
        "CDELT1  =               -0.001",
        "CDELT2  =                0.001",
        "CTYPE1B = 'GLON-TAN'",
        "CTYPE2B = 'GLAT-TAN'",
        "CRVAL1B =                 10.0",
        "CRVAL2B =                 20.0",
        "CRPIX1B =                 50.0",
        "CRPIX2B =                 50.0",
        "CD1_1B  =               -0.001",
        "CD2_1B  =",
        "CD2_2B  =                0.001"
    };

    /**
     * A CD matrix card with no value, in the primary description or an alternate one, fails the
     * read in every encoding with C's {@code AST__FUNDEF} and message, as C's {@code GetValue}
     * refuses it (FITS-CLASS refuses the alternate header first for its missing rest frequency).
     */
    @Test
    void anUndefinedCdValueFailsTheRead() {
        Map<String, String> probe = ProbeOutput.load("fitschan_read_fail_probe");
        String[] settings = {
            " ",
            "Encoding=FITS-WCS",
            "Encoding=FITS-PC",
            "Encoding=FITS-IRAF",
            "Encoding=FITS-AIPS",
            "Encoding=FITS-AIPS++",
            "Encoding=FITS-CLASS"
        };
        String[] names = {"default", "FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++", "FITS-CLASS"};
        for (int i = 0; i < settings.length; i++) {
            String primary = "cd primary " + names[i];
            assertEquals(ProbeOutput.errorCase(probe, primary), probeText(settings[i], CD_PRIMARY), primary);
            String alternate = "cd alternate " + names[i];
            assertEquals(ProbeOutput.errorCase(probe, alternate), probeText(settings[i], CD_ALTERNATE), alternate);
        }
    }

    /** An alternate description whose WCSAXES is out of range fails the read, as C's {@code GetWcsAxes} refuses it. */
    @Test
    void anInvalidAlternateWcsaxesFailsTheRead() {
        Map<String, String> probe = ProbeOutput.load("fitschan_read_fail_probe");
        String[] cards = {
            "NAXIS   =                    2",
            "NAXIS1  =                  100",
            "NAXIS2  =                  100",
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CRVAL1  =                 10.0",
            "CRVAL2  =                 20.0",
            "CRPIX1  =                 50.0",
            "CRPIX2  =                 50.0",
            "CDELT1  =               -0.001",
            "CDELT2  =                0.001",
            "WCSAXESA=           2147483648",
            "CTYPE1A = 'GLON-TAN'",
            "CTYPE2A = 'GLAT-TAN'",
            "CRVAL1A =                 10.0",
            "CRVAL2A =                 20.0",
            "CRPIX1A =                 50.0",
            "CRPIX2A =                 50.0",
            "CDELT1A =               -0.001",
            "CDELT2A =                0.001"
        };
        assertEquals(ProbeOutput.errorCase(probe, "wcsaxesA"), probeText(" ", cards));
    }

    /**
     * The probe's text for the read of a TAN header with the cards {@code more} added: the messages
     * and status of a failure, or the class and number of Frames read, and the cards left.
     */
    private static String probeCards(int ignoreBadAlt, String... more) {
        FitsChan fc = new FitsChan();
        fc.setWarnings("BadVal BadUnit BadAlt");
        fc.setI("IgnoreBadAlt", ignoreBadAlt);
        for (String card : with(SKY, more)) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        StringBuilder sb = new StringBuilder();
        try {
            AstObject obj = fc.read();
            sb.append(obj == null ? "read none\n" : "read " + obj.astClass() + " " + obj.getI("Nframe") + "\n");
        } catch (AstException e) {
            for (String m : HardeningOracleTest.messages(e)) {
                sb.append("!  ").append(m).append('\n');
            }
            sb.append("status ").append(e.getStatus()).append('\n');
        }
        fc.clear("Card");
        for (String card = fc.findFits("%f", true); card != null; card = fc.findFits("%f", true)) {
            sb.append("card ").append(ProbeOutput.trimLines(card)).append('\n');
        }
        return sb.toString();
    }

    /**
     * A WCSAXES that cannot be used is an error of its axis description, which IgnoreBadAlt leaves
     * out if it is an alternate one, and the warnings about the units of all the descriptions come
     * first.
     */
    @Test
    void anUnusableWcsaxesIsAnErrorOfItsDescription() {
        Map<String, String> probe = ProbeOutput.load("fitschan_read_fail_probe");
        for (String value : new String[] {"1000", "200"}) {
            String[] alternate = {
                "WCSAXESA= " + value,
                "CUNIT1A = 'Jy'",
                "CTYPE1A = 'RA---TAN'",
                "CTYPE2A = 'DEC--TAN'",
                "CRVAL1A =                181.0",
                "CRVAL2A =                 45.0",
                "CRPIX1A =                256.5",
                "CRPIX2A =                256.5",
                "CDELT1A =              -0.0003",
                "CDELT2A =               0.0003"
            };
            String name = "wcsaxesA " + value;
            assertEquals(ProbeOutput.errorCase(probe, name), probeCards(0, alternate), name);
            String ignored = name + " ignored";
            assertEquals(ProbeOutput.errorCase(probe, ignored), probeCards(1, alternate), ignored);
            String units = "wcsaxes " + value + " units";
            assertEquals(
                    ProbeOutput.errorCase(probe, units), probeCards(0, "WCSAXES = " + value, "CUNIT1  = 'Jy'"), units);
        }
    }

    /** A detail of the observation must have a value, and one that does not convert gives a warning. */
    @Test
    void observationDetailsAreCheckedAsCChecksThem() {
        Map<String, String> probe = ProbeOutput.load("fitschan_read_fail_probe");
        int n = 0;
        for (String name : probe.keySet()) {
            if (!name.startsWith("observation ")) {
                continue;
            }
            String card = name.substring("observation ".length());
            int dtai = card.indexOf(" DTAI");
            String[] cards = dtai < 0
                    ? new String[] {card}
                    : new String[] {"TELESCOP= '" + card.substring(0, dtai) + "'", card.substring(dtai + 1)};
            assertEquals(ProbeOutput.errorCase(probe, name), probeCards(0, cards), name);
            n++;
        }
        assertEquals(21, n);
    }
}
