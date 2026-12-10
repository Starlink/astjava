package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of the card-handling tests of Rust {@code tests/test_fitschan.rs}: parsing a header,
 * the typed getters and setters, finding, deleting and emptying cards, the Encoding, FitsDigits
 * and FitsRounding attributes, defaults chosen from a source not yet read and the read that
 * follows them, and {@code FITSCHAN_OPTIONS}; and its tests of the limits C's FitsChan sets on a
 * header (WCSAXES, axis keywords, integer values, grism orders), of the cards made as C makes
 * them (FitsDigits, DATE-OBS, comments) and of the errors C reports for a card it cannot format.
 *
 * <p>Of the tests that write to the FitsChan, {@code native_round_trip_zoommap}, {@code
 * native_round_trip_skyframe}, {@code native_rewind_and_reread} and {@code
 * translate_projp_retains_source_cards} use the NATIVE encoding and are translated here.
 */
class FitsChanTest {

    private static FitsChan sipHeader() {
        return FitsChan.fromHeader(Fixtures.read("wcsconv/inputs/sip.head"));
    }

    @Test
    void parseSipHeader() {
        FitsChan fc = sipHeader();
        assertTrue(fc.getNcard() > 50, "cards: " + fc.getNcard());
        assertEquals(2, (int) fc.getFitsI("NAXIS"));
        assertEquals(256, (int) fc.getFitsI("NAXIS1"));
        assertEquals(256, (int) fc.getFitsI("NAXIS2"));
        assertTrue(fc.getFitsL("SIMPLE"));
        String ctype1 = fc.getFitsS("CTYPE1");
        assertTrue(ctype1.contains("RA"), ctype1);
        assertTrue(ctype1.contains("TAN-SIP"), ctype1);
        assertTrue(Math.abs(fc.getFitsF("CRPIX1") - 128.0) < 1e-10);
    }

    @Test
    void getFitsTypedValues() {
        FitsChan fc = sipHeader();
        assertEquals(2, (int) fc.getFitsI("NAXIS"));
        assertEquals(-32, (int) fc.getFitsI("BITPIX"));
        assertTrue(Math.abs(fc.getFitsF("CRVAL1") - 202.482322805429) < 1e-6);
        assertTrue(Math.abs(fc.getFitsF("CRPIX2") - 128.0) < 1e-10);
        assertTrue(fc.getFitsS("CTYPE1").contains("RA"));
        assertTrue(fc.getFitsS("TELESCOP").contains("Spitzer"));
        assertTrue(fc.getFitsL("SIMPLE"));
        assertFalse(fc.getFitsL("HDRMODE"));
        assertNull(fc.getFitsI("NONEXIST"));
        assertNull(fc.getFitsF("NONEXIST"));
        assertNull(fc.getFitsS("NONEXIST"));
        assertNull(fc.getFitsL("NONEXIST"));
    }

    @Test
    void putFitsFindFitsRoundTrip() {
        FitsChan fc = new FitsChan();
        fc.putFits("TESTKEY =                   42 / A test integer keyword                          ", false);
        assertEquals(1, fc.getNcard());
        fc.clear("Card");
        String found = fc.findFits("TESTKEY", false);
        assertNotNull(found);
        assertEquals(80, found.length());
        assertTrue(found.startsWith("TESTKEY "));
        assertTrue(found.contains("42"));
    }

    @Test
    void setGetRoundTripInteger() {
        FitsChan fc = new FitsChan();
        fc.setFits("NAXIS", 4, "Number of axes", false);
        assertEquals(4, (int) fc.getFitsI("NAXIS"));
    }

    @Test
    void setGetRoundTripFloat() {
        FitsChan fc = new FitsChan();
        fc.setFits("CRVAL1", 123.456789012345, "Reference value", false);
        assertTrue(Math.abs(fc.getFitsF("CRVAL1") - 123.456789012345) < 1e-12);
    }

    @Test
    void setGetRoundTripString() {
        FitsChan fc = new FitsChan();
        fc.setFits("CTYPE1", "RA---TAN-SIP", "Axis type", false);
        assertEquals("RA---TAN-SIP", fc.getFitsS("CTYPE1"));
    }

    @Test
    void setGetRoundTripLogical() {
        FitsChan fc = new FitsChan();
        fc.setFits("SIMPLE", true, "Standard FITS", false);
        assertTrue(fc.getFitsL("SIMPLE"));
        fc.setFits("EXTEND", false, "No extensions", false);
        assertFalse(fc.getFitsL("EXTEND"));
    }

    @Test
    void delFitsRemovesCard() {
        FitsChan fc = new FitsChan();
        fc.setFits("ALPHA", 1, "First", false);
        fc.setFits("BETA", 2, "Second", false);
        fc.setFits("GAMMA", 3, "Third", false);
        assertEquals(3, fc.getNcard());
        fc.clear("Card");
        assertNotNull(fc.findFits("BETA", false));
        fc.delFits();
        assertEquals(2, fc.getNcard());
        assertNull(fc.getFitsI("BETA"));
        assertEquals(1, (int) fc.getFitsI("ALPHA"));
        assertEquals(3, (int) fc.getFitsI("GAMMA"));
    }

    @Test
    void emptyFitsClearsHeader() {
        FitsChan fc = sipHeader();
        assertTrue(fc.getNcard() > 0);
        fc.emptyFits();
        assertEquals(0, fc.getNcard());
        assertNull(fc.getFitsI("NAXIS"));
        assertNull(fc.getFitsS("CTYPE1"));
    }

    @Test
    void findFitsIterationWithInc() {
        FitsChan fc = new FitsChan();
        fc.setFits("KEY1", 10, "", false);
        fc.setFits("KEY2", 20, "", false);
        fc.setFits("KEY3", 30, "", false);
        fc.setFits("KEY4", 40, "", false);
        fc.clear("Card");
        assertTrue(fc.findFits("KEY1", true).contains("10"));
        assertTrue(fc.findFits("KEY2", true).contains("20"));
        assertTrue(fc.findFits("KEY3", true).contains("30"));
        assertTrue(fc.findFits("KEY4", true).contains("40"));
    }

    @Test
    void findFitsSearchesForwardOnly() {
        FitsChan fc = new FitsChan();
        fc.setFits("FIRST", 1, "", false);
        fc.setFits("SECOND", 2, "", false);
        fc.setFits("THIRD", 3, "", false);
        fc.clear("Card");
        fc.findFits("SECOND", true);
        // C's astFindFits searches forward from the current card only, leaving end-of-file.
        assertNull(fc.findFits("FIRST", true));
        assertEquals(fc.getNcard() + 1, fc.getCard());
    }

    @Test
    void nativeRoundTripZoommap() {
        FitsChan fc = new FitsChan();
        fc.setEncoding("NATIVE");
        assertEquals(1, fc.write(new ZoomMap(3, 2.5)));
        assertTrue(fc.getNcard() > 0, "the FitsChan holds cards after the write");

        fc.clear("Card");
        AstObject obj = fc.read();
        assertNotNull(obj, "read should return an object");
        Mapping mapping = (Mapping) obj;
        assertEquals(3, mapping.getNin());
        assertEquals(3, mapping.getNout());
        double[] out = mapping.tranN(1, 3, new double[] {1.0, 2.0, 3.0}, true, 3);
        assertTrue(Math.abs(out[0] - 2.5) < 1e-10);
        assertTrue(Math.abs(out[1] - 5.0) < 1e-10);
        assertTrue(Math.abs(out[2] - 7.5) < 1e-10);
    }

    @Test
    void nativeRoundTripSkyframe() {
        SkyFrame sky = new SkyFrame();
        sky.set("System=FK5,Epoch=MJD 51544.0,Equinox=MJD 51544.0");

        FitsChan fc = new FitsChan();
        fc.setEncoding("NATIVE");
        assertEquals(1, fc.write(sky));
        assertTrue(fc.getNcard() > 0);

        fc.clear("Card");
        AstObject obj = fc.read();
        assertNotNull(obj, "read should return an object");
        Frame frame = (Frame) obj;
        assertEquals(2, frame.getNaxes());
        assertEquals("FK5", frame.getSystem());
    }

    /**
     * A NATIVE read removes the cards it read (C's {@code Read} calls {@code FixUsed} with {@code
     * remove} set for the NATIVE encoding), so after a rewind there is nothing left to read.
     */
    @Test
    void nativeRewindAndReread() {
        FitsChan fc = new FitsChan();
        fc.setEncoding("NATIVE");
        fc.write(new ZoomMap(2, 3.0));

        fc.clear("Card");
        AstObject obj1 = fc.read();
        assertNotNull(obj1, "first read");
        assertEquals(2, ((Mapping) obj1).getNin());

        fc.clear("Card");
        assertNull(fc.read(), "second read should find no object");
    }

    @Test
    void encodingDefaultForEmptyChanIsNative() {
        // C's astGetEncoding (fitschan.c:12603): NATIVE when no WCS keyword is present.
        assertEquals("NATIVE", new FitsChan().getEncoding());
    }

    @Test
    void encodingSetAndGet() {
        FitsChan fc = new FitsChan();
        for (String e : new String[] {"NATIVE", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "DSS"}) {
            fc.setEncoding(e);
            assertEquals(e, fc.getEncoding());
        }
    }

    @Test
    void encodingFromHeaderAutoDetects() {
        // CDi_j without RADECSYS, PROJP or CmVAL: FITS-WCS (fitschan.c:12596).
        assertEquals("FITS-WCS", sipHeader().getEncoding());
    }

    @Test
    void fitsDigitsDefaultAndSet() {
        FitsChan fc = new FitsChan();
        // AST__DBL_DIG (fitschan.c:43079).
        assertEquals(17, fc.getFitsDigits());
        fc.setFitsDigits(15);
        assertEquals(15, fc.getFitsDigits());
        fc.setFitsDigits(0);
        assertEquals(0, fc.getFitsDigits());
        fc.setFitsDigits(-5);
        assertEquals(-5, fc.getFitsDigits());
        fc.setFitsDigits(25);
        assertEquals(25, fc.getFitsDigits());
        assertTrue(fc.test("FitsDigits"));
        fc.clear("FitsDigits");
        assertEquals(17, fc.getFitsDigits());
        assertFalse(fc.test("FitsDigits"));
        // C tests the value, not whether one was set.
        fc.setFitsDigits(17);
        assertFalse(fc.test("FitsDigits"));
    }

    @Test
    void overwriteTrueReplacesCard() {
        FitsChan fc = new FitsChan();
        fc.setFits("NAXIS", 2, "Original", false);
        assertEquals(1, fc.getNcard());
        fc.clear("Card");
        fc.setFits("NAXIS", 3, "Updated", true);
        assertEquals(1, fc.getNcard());
        assertEquals(3, (int) fc.getFitsI("NAXIS"));
    }

    @Test
    void overwriteFalseAppendsDuplicate() {
        FitsChan fc = new FitsChan();
        fc.setFits("NAXIS", 2, "First", false);
        fc.setFits("NAXIS", 3, "Second", false);
        assertEquals(2, fc.getNcard());
    }

    /** The steps of testfitschan.c {@code test_fitsrounding}: card to put, FitsRounding, C's text. */
    private static final Object[][] ROUNDING_STEPS = {
        {"DUMMY   =  1.0000010001", null, "DUMMY   =         1.0000010001"},
        {"DUMMY   =  1.00000100001", null, "DUMMY   =             1.000001"},
        {"DUMMY   =  1.0000019991", null, "DUMMY   =         1.0000019991"},
        {"DUMMY   =  1.00000199991", null, "DUMMY   =             1.000002"},
        {"DUMMY   =  -1.0000010000001", null, "DUMMY   =            -1.000001"},
        {null, 5, "DUMMY   =                 -1.0"},
        {"DUMMY   =  1.9999969999993E-02", null, "DUMMY   =           0.01999997"},
        {null, 5, "DUMMY   =                 0.02"},
        {"DUMMY   =  1.9999969999993E-08", 10, "DUMMY   =          1.999997E-8"},
        {null, 5, "DUMMY   =               2.0E-8"},
        {"DUMMY   =  9.999999E-6", 5, "DUMMY   =              10.0E-6"},
        {"DUMMY   =  -9.999999", 5, "DUMMY   =                -10.0"},
        {null, null, "DUMMY   =            -9.999999"},
        {null, 6, "DUMMY   =                -10.0"},
        {null, 7, "DUMMY   =            -9.999999"},
        {"DUMMY   =  -0.0019999912", 6, "DUMMY   =        -0.0019999912"},
        {null, 5, "DUMMY   =               -0.002"},
    };

    @Test
    void fitsRoundingFormatsFoundCards() {
        FitsChan fc = new FitsChan();
        assertEquals(10, fc.getI("FitsRounding"));
        for (int i = 0; i < ROUNDING_STEPS.length; i++) {
            Object[] step = ROUNDING_STEPS[i];
            if (step[1] == null) {
                fc.clear("FitsRounding");
            } else {
                fc.setI("FitsRounding", (Integer) step[1]);
            }
            if (step[0] != null) {
                fc.putFits((String) step[0], false);
            }
            fc.clear("Card");
            String found = fc.findFits("DUMMY", false);
            assertNotNull(found, "step " + (i + 1));
            assertEquals(step[2], found.replaceAll(" +$", ""), "step " + (i + 1));
        }
        fc.clear("FitsRounding");
        assertEquals(10, fc.getI("FitsRounding"));
    }

    /**
     * {@code FitsCardList.put} stores a card as {@code putFits} does. C probe: cards A, B, C with
     * the second current, then astPutFits of X=9 (insert), Y=8 (overwrite) and A=7 (overwrite) gives
     * A / first, X, Y / second, A / third, with Card 5.
     */
    @Test
    void cardListPutOverwritesTheCurrentCard() {
        FitsCardList list = FitsCardList.fromHeader("A       =                    1 / first\n"
                + "B       =                    2 / second\n"
                + "C       =                    3 / third");
        list.setPosition(1);
        list.put(FitsCard.parse("X       =                    9"), false);
        list.put(FitsCard.parse("Y       =                    8"), true);
        list.put(FitsCard.parse("A       =                    7"), true);
        List<String> got = new ArrayList<>();
        for (FitsCard c : list.cards()) {
            got.add(c.keyword + " " + c.value.i + " " + c.comment);
        }
        assertEquals(Arrays.asList("A 1 first", "X 9 null", "Y 8 second", "A 7 third"), got);
        assertEquals(4, list.position());
    }

    /** A FITS-WCS header with a CD matrix, given through a source. */
    private static final String[] CD_WCS_SOURCE = {
        "NAXIS   =                    2",
        "NAXIS1  =                  100",
        "NAXIS2  =                  100",
        "CTYPE1  = 'RA---TAN'",
        "CTYPE2  = 'DEC--TAN'",
        "CRPIX1  =                   50",
        "CRPIX2  =                   50",
        "CRVAL1  =                   10",
        "CRVAL2  =                   20",
        "CD1_1   =               -0.001",
        "CD2_2   =                0.001",
    };

    private static FitsChan withCdSource() {
        return new FitsChan(Arrays.asList(CD_WCS_SOURCE).iterator());
    }

    /**
     * Encoding, CDMatrix and DefB1950 read a source not yet read before choosing a default. C
     * probe: on a fresh FitsChan with this source, Encoding is FITS-WCS, CDMatrix 1 and DefB1950 0.
     */
    @Test
    void defaultsReadASourceNotYetRead() {
        assertEquals("FITS-WCS", withCdSource().getEncoding());
        assertTrue(withCdSource().getCDMatrix());
        assertFalse(withCdSource().getDefB1950());
    }

    /**
     * Asked first, CDMatrix leaves the FitsChan at end-of-file, since the card it puts back is the
     * one current before the source was read, while Encoding and DefB1950 leave the first source
     * card current. C probe: CDMatrix first gives Card 12 of 11 cards, and a following read returns
     * null with no error, a FITS-WCS read needing the first card current; Encoding or DefB1950
     * first gives Card 1.
     */
    @Test
    void cdMatrixFromASourceLeavesEndOfFileAsCDoes() {
        FitsChan fc = withCdSource();
        assertTrue(fc.getCDMatrix());
        assertEquals(12, fc.getCard());
        assertNull(fc.read());

        fc = withCdSource();
        fc.getEncoding();
        assertEquals(1, fc.getCard());
        fc = withCdSource();
        fc.getDefB1950();
        assertEquals(1, fc.getCard());
    }

    /** A set Encoding is given without reading a source (C probe). */
    @Test
    void setEncodingReadsNoSource() {
        final int[] calls = {0};
        Iterator<String> counting = new Iterator<String>() {
            @Override
            public boolean hasNext() {
                calls[0]++;
                return false;
            }

            @Override
            public String next() {
                throw new NoSuchElementException();
            }
        };
        FitsChan fc = new FitsChan(counting);
        fc.setEncoding("FITS-WCS");
        assertEquals("FITS-WCS", fc.getEncoding());
        assertEquals(0, calls[0]);
    }

    /**
     * Every new FitsChan takes the settings in {@code FITSCHAN_OPTIONS}. The variable is set only for
     * a child JVM running {@link FitsChanOptionsChild}, so no other test sees it. C: astFitsChan
     * applies the variable through astEnvSet, and a bad setting makes the constructor fail; a
     * variable set to "None" is ignored.
     */
    @Test
    void fitschanOptionsAppliesToEveryNewFitschan() throws IOException, InterruptedException {
        String env = System.getenv("FITSCHAN_OPTIONS");
        assertTrue(env == null || env.isEmpty(), "FITSCHAN_OPTIONS is set for the test process; unset it");
        String[][] modes = {
            {"good", "Encoding=fits_wcs, FitsDigits = 8 , Warnings=\"badval\""},
            {"bad", "FitsDigits=8, Bogus=1"},
            {"none", "None"},
        };
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        for (String[] mode : modes) {
            ProcessBuilder pb = new ProcessBuilder(
                    java, "-cp", System.getProperty("java.class.path"), FitsChanOptionsChild.class.getName(), mode[0]);
            pb.environment().put("FITSCHAN_OPTIONS", mode[1]);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String out = readAll(p.getInputStream());
            assertEquals(0, p.waitFor(), mode[0] + ": " + out);
            assertTrue(out.contains("passed"), mode[0] + ": " + out);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) {
            buf.write(b, 0, n);
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    void translateProjpRetainsSourceCards() {
        // C reads PROJPm only when the PV values of the longitude axis look incomplete
        // (fitschan.c:31910-31947); with PV1_0, PV1_1 and PV1_2 it trusts them, so the PROJP cards
        // are not read, not consumed, and are kept by a later write.
        String header = String.join(
                "\n",
                "SIMPLE  =                    T / Fits standard",
                "NAXIS   =                    2 / Number of dimensions",
                "CTYPE1  = 'RA---TAN'           / Axis type",
                "CTYPE2  = 'DEC--TAN'           / Axis type",
                "CRVAL1  =                 40.0 / Reference value",
                "CRVAL2  =                 60.0 / Reference value",
                "CRPIX1  =                256.0 / Reference pixel",
                "CRPIX2  =                256.0 / Reference pixel",
                "CDELT1  =                -0.01 / Pixel size",
                "CDELT2  =                 0.01 / Pixel size",
                "PROJP0  =                999.0 / Projection parameter",
                "PROJP1  =                999.0 / Projection parameter",
                "PROJP2  =                999.0 / Projection parameter",
                "PV1_0   =                  0.0 / Standard PV",
                "PV1_1   =                  0.0 / Standard PV",
                "PV1_2   =                  0.0 / Standard PV",
                "END",
                "");
        FitsChan fc = FitsChan.fromHeader(header);
        AstObject obj = fc.read();
        assertNotNull(obj);
        fc.setEncoding("NATIVE");
        assertEquals(1, fc.write(obj));
        String out = fc.toHeader();
        for (String key : new String[] {"PROJP0", "PROJP1", "PROJP2"}) {
            assertTrue(out.contains(key), key + " is kept");
        }
    }

    // ------------------------------------------------------------------
    // Rust tests whose values the Rust port took from the C library at its pinned commit
    // ------------------------------------------------------------------

    /** The cards {@code fc} holds, rewound and listed with {@code %f}, without trailing blanks. */
    private static List<String> trimmedCards(FitsChan fc) {
        List<String> out = new ArrayList<>();
        for (String card : FitsHeaders.foundCards(fc)) {
            out.add(FitsCard.trimEnd(card));
        }
        return out;
    }

    /** A value is written within its card whatever FitsDigits asks for. */
    @Test
    void fitsDigitsOfAnySizeWritesTheCard() {
        for (int digits : new int[] {1000, -100000, -1000, 15, -15, 73, -73, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            FitsChan fc = new FitsChan();
            fc.setFitsDigits(digits);
            fc.setFits("A", 1e300, null, false);
            fc.setFits("B", 0.1, null, false);
            fc.setFits("C", -5.1e-4, 1e300, null, false);
            assertEquals(
                    Arrays.asList(
                            "A       =             1.0E+300",
                            "B       =                  0.1",
                            "C       =              -5.1E-4            1.0E+300"),
                    trimmedCards(fc),
                    "FitsDigits " + digits);
        }
    }

    /**
     * DATE-OBS as C writes it from MJD-OBS: {@code DD/MM/YY} before 1999, with the year less 1900
     * or 2000 whatever its sign, ISO 8601 from then on, and no card for a date with no calendar
     * equivalent.
     */
    @Test
    void dateObsIsWrittenAsTheCLibraryWritesIt() {
        String[][] cases = {
            {"55000.5", "'2009-06-18T12:00:00.000'"},
            {"1.0E10", null},
            {"1.0E300", null},
            {"-2468570", "'01/03/-6800'"},
            {"-50000.6", "'24/12/-179'"},
            {"51179.9999999999", "'1999-01-01T24:00:00.000'"},
            {"51178.5", "'31/12/98'"},
            {"40000.0", "'24/05/68'"},
            {"51179.0", "'1999-01-01T00:00:00.000'"},
            {"-5.0", "'12/11/-42'"},
            {"0.0", "'17/11/-42'"},
            {"59999.123456789", "'2023-02-24T02:57:46.667'"},
            {"-678941.0", "'01/01/-1900'"},
            {"-2400000.5", "'24/11/-6613'"},
            {"-2399963.5", "'31/12/-6613'"},
            {"2973483.0", "'9999-12-31T00:00:00.000'"}
        };
        for (String[] c : cases) {
            FitsChan fc = new FitsChan();
            fc.setEncoding("FITS-WCS");
            for (String card : new String[] {
                "NAXIS   = 2",
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "CRPIX1  = 1",
                "CRPIX2  = 1",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "MJD-OBS = " + c[0]
            }) {
                fc.putFits(card, false);
            }
            fc.clear("Card");
            AstObject obj = fc.read();
            assertNotNull(obj, c[0]);
            FitsChan out = new FitsChan();
            out.setEncoding("FITS-WCS");
            assertEquals(1, out.write(obj), "MJD-OBS " + c[0]);
            out.clear("Card");
            String card = out.findFits("DATE-OBS", false);
            String got =
                    card == null ? null : card.substring(10).split(" /", -1)[0].trim();
            assertEquals(c[1], got, "MJD-OBS " + c[0]);
        }
    }

    /** A FitsChan holding {@code cards}, one each, with the encoding {@code encoding}, rewound. */
    private static FitsChan withEncoding(String encoding, String... cards) {
        FitsChan fc = new FitsChan();
        fc.setEncoding(encoding);
        for (String card : cards) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        return fc;
    }

    /** null for a read that gives an Object, or the status and message of its failure. */
    private static String readFailure(FitsChan fc) {
        try {
            return fc.read() == null ? "no object read" : null;
        } catch (AstException e) {
            return e.getStatus() + " " + e.getMsgText();
        }
    }

    /** WCSAXES must be from 1 to 999, and FITS keywords index at most 99 intermediate axes. */
    @Test
    void wcsaxesOutOfRangeIsRefusedAsCRefusesIt() {
        String bdfts = AstException.AST__BDFTS + " astRead(FitsChan): The FITS keyword WCSAXES  has an invalid value (";
        String tail = ") - it should be an integer between 1 and 999.";
        String[][] cases = {
            {"2147483647", bdfts + "2.14748e+09" + tail},
            {"1000", bdfts + "1000" + tail},
            {"1.0E300", bdfts + "1e+300" + tail},
            {"0", bdfts + "0" + tail},
            {"-3", bdfts + "-3" + tail},
            {"999.6", bdfts + "999.6" + tail},
            {"0.4", bdfts + "0.4" + tail},
            {
                "100",
                AstException.AST__INTER
                        + " GetItemC(fitschan): AST internal error; intermediate axis index 99 is invalid."
            },
            {"2", null},
            {"1.6", null},
            {"99", null}
        };
        for (String[] c : cases) {
            FitsChan fc = withEncoding(
                    "FITS-WCS",
                    "CTYPE1  = 'RA---TAN'",
                    "CTYPE2  = 'DEC--TAN'",
                    "CRVAL1  =                180.0",
                    "CRVAL2  =                 45.0",
                    "CRPIX1  =                256.5",
                    "CRPIX2  =                256.5",
                    "CDELT1  =              -0.0003",
                    "CDELT2  =               0.0003",
                    "WCSAXES = " + c[0]);
            assertEquals(
                    c[1], assertTimeoutPreemptively(Duration.ofSeconds(10), () -> readFailure(fc)), "WCSAXES " + c[0]);
        }
    }

    /**
     * An axis keyword whose index C's store has no room for (an intermediate axis past 99 or below
     * 1, a pixel axis or parameter past 100 or below its first) is refused as C refuses it, at the
     * first such card, even when it names no axis the header describes.
     */
    @Test
    void anAxisKeywordPastTheStoresLimitsIsRefusedAsCRefusesIt() {
        String[][] cases = {
            {"CDELT100= 1", "SetItem", "intermediate axis", "99"},
            {"CRPIX100= 1", "GetItemC", "intermediate axis", "99"},
            {"CRPIX101= 1", "SetItem", "pixel axis or parameter", "100"},
            {"CRVAL100= 1", "SetItem", "intermediate axis", "99"},
            {"CTYPE100= 'X'", "SetItemC", "intermediate axis", "99"},
            {"PC1_100 = 1", null},
            {"PC1_101 = 1", "SetItem", "pixel axis or parameter", "100"},
            {"PC100_1 = 1", "SetItem", "intermediate axis", "99"},
            {"PV1_99  = 1", null},
            {"PV1_100 = 1", "SetItem", "pixel axis or parameter", "100"},
            {"PV100_1 = 1", "SetItem", "intermediate axis", "99"},
            {"CD1_101 = 1", "SetItem", "pixel axis or parameter", "100"},
            {"CDELT99 = 1", null},
            {"CROTA100= 1", null},
            {"CUNIT100= 'm'", "SetItemC", "intermediate axis", "99"},
            {"PS1_100 = 'x'", "SetItemC", "pixel axis or parameter", "100"},
            {"CRVAL0  = 1", "SetItem", "intermediate axis", "-1"},
            {"CRPIX0  = 1", "SetItem", "pixel axis or parameter", "-1"},
            {"PC0_1   = 1", "SetItem", "intermediate axis", "-1"},
            {"PC1_0   = 1", "SetItem", "pixel axis or parameter", "-1"},
            {"PV1_0   = 1", null},
            {"PV0_1   = 1", "SetItem", "intermediate axis", "-1"},
            {"CRVAL01 = 1", null},
            {"CRVAL100= 'abc'", null},
            {"A_0_0   = 1", null},
            {"A_99_0  = 1", "SetItem", "intermediate axis", "99"},
            {"A_98_0  = 1", null},
            {"A_0_99  = 1", null},
            {"A_0_100 = 1", "SetItem", "pixel axis or parameter", "100"},
            {"SREF100 = 1", "SetItem", "intermediate axis", "99"},
            {"AXREF100= 1", "SetItem", "intermediate axis", "99"},
            {"SREFP100= 1", "SetItem", "intermediate axis", "99"},
            {"CNAME100= 'x'", "SetItemC", "intermediate axis", "99"},
            {"CRVAL1Z = 1", null},
            {"CDELT999= 1", "SetItem", "intermediate axis", "998"},
            {"PC1_1000= 1", "SetItem", "pixel axis or parameter", "999"},
            {"CTYPE0  = 'x'", "SetItemC", "intermediate axis", "-1"}
        };
        List<String> wrong = new ArrayList<>();
        String[] encodings = {"FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++"};
        for (String encoding : encodings) {
            int ncase = "FITS-WCS".equals(encoding) ? cases.length : 3;
            for (int i = 0; i < ncase; i++) {
                String[] c = cases[i];
                String want = c[1] == null
                        ? null
                        : AstException.AST__INTER + " " + c[1] + "(fitschan): AST internal error; " + c[2] + " index "
                                + c[3] + " is invalid.";
                String got = readFailure(withEncoding(
                        encoding,
                        "NAXIS   = 2",
                        "NAXIS1  = 100",
                        "NAXIS2  = 200",
                        "CRPIX1  = 50",
                        "CRPIX2  = 100",
                        "CRVAL1  = 10",
                        "CRVAL2  = 20",
                        "CTYPE1  = 'RA---TAN'",
                        "CTYPE2  = 'DEC--TAN'",
                        "CDELT1  = -0.001",
                        "CDELT2  = 0.001",
                        c[0]));
                if (!Objects.equals(want, got)) {
                    wrong.add(encoding + " " + c[0] + ": got " + got + ", want " + want);
                }
            }
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** A floating value the integer type asked for cannot hold is not converted, with C's error. */
    @Test
    void aFloatAnIntegerCannotHoldIsNotConverted() {
        for (String value : new String[] {"-1.0E300", "2147483648.0", "-2147483649.0"}) {
            FitsChan fc = FitsHeaders.chan("NAXIS1  = " + value);
            AstException e = assertThrows(AstException.class, () -> fc.getFitsI("NAXIS1"), "I " + value);
            assertEquals(AstException.AST__FTCNV, e.getStatus(), "I " + value);
            assertEquals(refused("astGetFitsI", "integer"), e.getMsgText(), "I " + value);
        }
        assertEquals(
                Integer.MAX_VALUE, FitsHeaders.chan("NAXIS1  = 2147483647.0").getFitsI("NAXIS1"));
        assertEquals(
                Integer.MIN_VALUE, FitsHeaders.chan("NAXIS1  = -2147483648.0").getFitsI("NAXIS1"));
        for (String value : new String[] {"9.3E18", "-9.3E18"}) {
            FitsChan fc = FitsHeaders.chan("NAXIS1  = " + value);
            AstException e = assertThrows(AstException.class, () -> fc.getFitsK("NAXIS1"), "K " + value);
            assertEquals(AstException.AST__FTCNV, e.getStatus(), "K " + value);
            assertEquals(refused("astGetFitsK", "64 bit integer"), e.getMsgText(), "K " + value);
        }
        assertEquals(
                9_200_000_000_000_000_000L, FitsHeaders.chan("NAXIS1  = 9.2E18").getFitsK("NAXIS1"));
        FitsChan fc = FitsHeaders.chan("NAXIS1  = 3.0E9");
        AstException e = assertThrows(AstException.class, () -> fc.getFitsCI("NAXIS1"));
        assertEquals(refused("astGetFitsCI", "complex integer"), e.getMsgText());
    }

    private static String refused(String method, String what) {
        return method + "(FitsChan): Cannot convert FITS keyword 'NAXIS1' to " + what + ".\n" + method
                + "(FitsChan): Cannot get value for FITS keyword 'NAXIS1'.";
    }

    /** A grism header with diffraction order {@code order} and reference wavelength {@code crval}. */
    private static FitsChan grism(String order, String crval) {
        return withEncoding(
                "FITS-WCS",
                "NAXIS   = 1",
                "CTYPE1  = 'WAVE-GRI'",
                "CRPIX1  = 1",
                "CRVAL1  = " + crval,
                "CDELT1  = 1.0E-10",
                "CUNIT1  = 'm'",
                "PV1_0   = 1.0E6",
                "PV1_1   = " + order);
    }

    /** A grism diffraction order an {@code int} cannot hold is refused when the header is read. */
    @Test
    void aGrismOrderOutOfRangeIsRefused() {
        String[][] cases = {{"1.0E10", "1e+10"}, {"-2147483647", "-2.14748e+09"}};
        for (String[] c : cases) {
            AstException e =
                    assertThrows(AstException.class, () -> grism(c[0], "5.0E-7").read(), c[0]);
            assertEquals(AstException.AST__BDFTS, e.getStatus(), c[0]);
            assertEquals(
                    "astRead(FitsChan): The FITS keyword PV1_1  has an invalid value (" + c[1]
                            + ") for the diffraction order of a grism.",
                    e.getMsgText(),
                    c[0]);
        }
        assertNotNull(grism("-1", "5.0E-7").read());
    }

    /**
     * A grism whose equation has no solution at the reference wavelength, one that diffracts the
     * reference ray along the grating (orders 2 and -2 put G*m*lambda at exactly +/-1, so the
     * grism parameter has no rate there), or one whose order is zero, cannot be read, with C's two
     * messages; orders that work at the reference wavelength read.
     */
    @Test
    void aGrismUnusableAtTheReferencePointIsRefused() {
        String[][] good = {{"1", "5.0E-7"}, {"1000", "1.0E-10"}};
        for (String[] c : good) {
            assertNotNull(grism(c[0], c[1]).read(), "order " + c[0] + " at " + c[1]);
        }
        String[][] bad = {
            {"2", "5.0E-7"},
            {"-2", "5.0E-7"},
            {"3", "5.0E-7"},
            {"-3", "5.0E-7"},
            {"1000", "5.0E-7"},
            {"2", "9.99E-7"},
            {"0", "5.0E-7"}
        };
        for (String[] c : bad) {
            AstException e =
                    assertThrows(AstException.class, () -> grism(c[0], c[1]).read());
            assertEquals(AstException.AST__BDFTS, e.getStatus());
            assertEquals(
                    "astRead(FitsChan): Cannot implement spectral algorithm code '-GRI' specified in FITS keyword"
                            + " 'CTYPE1'.\nastRead(FitsChan): Unknown algorithm code or unusable parameter values.",
                    e.getMsgText(),
                    "order " + c[0] + " at " + c[1]);
        }
    }

    /**
     * A card's comment loses its leading blanks, and leading Unicode white space, as C's cards
     * lose leading blanks: one given to {@code setFits}, and the one written for an offset sky axis.
     */
    @Test
    void aCommentLosesItsLeadingBlanks() {
        FitsChan fc = new FitsChan();
        fc.setFits("A", "x", "   leading blanks", false);
        fc.clear("Card");
        assertEquals("A       = 'x       '           / leading blanks", FitsCard.trimEnd(fc.findFits("A", false)));

        FitsChan in = withEncoding(
                "FITS-WCS",
                "NAXIS   = 2",
                "NAXIS1  = 100",
                "NAXIS2  = 200",
                "CRPIX1  = 50",
                "CRPIX2  = 100",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001");
        FrameSet offsetSky = (FrameSet) in.read();
        offsetSky.setC("SkyRef", "0:40:00, 20:00:00");
        offsetSky.setC("SkyRefIs", "Origin");
        FrameSet fs = (FrameSet) offsetSky.copy();
        fs.setC("Symbol(1)", "");
        FitsChan out = withEncoding("FITS-WCS");
        out.write(fs);
        out.clear("Card");
        assertEquals(
                "CTYPE1  = 'OFLN-TAN'           / offset from 0:40:00.0, 20:00:00",
                FitsCard.trimEnd(out.findFits("CTYPE1", false)));

        FitsChan em = new FitsChan();
        em.setFits("A", "x", "\u2003em space", false);
        em.clear("Card");
        assertEquals("A       = 'x       '           / em space", FitsCard.trimEnd(em.findFits("A", false)));
        FrameSet fs2 = (FrameSet) offsetSky.copy();
        fs2.setC("Symbol(1)", "D\u2003a");
        FitsChan out2 = withEncoding("FITS-WCS");
        out2.write(fs2);
        out2.clear("Card");
        assertEquals(
                "CTYPE1  = 'OFLN-TAN'           / a offset from 0:40:00.0, 20:00:00",
                FitsCard.trimEnd(out2.findFits("CTYPE1", false)));
    }

    private static final String CANNOT_FORMAT = "astFindFits(FitsChan): Cannot encode imaginary part of a complex"
            + " floating point value [-0.333333,0.666667] into a FITS header card for keyword 'A'.";

    /** A card {@code findFits} cannot format is reported as C's {@code astFindFits} reports it. */
    @Test
    void aCardFindFitsCannotFormatNamesTheMethod() {
        FitsChan fc = new FitsChan();
        fc.setFits("A", -1.0 / 3.0, 2.0 / 3.0, null, false);
        fc.setFitsDigits(1000);
        fc.clear("Card");
        AstException e = assertThrows(AstException.class, () -> fc.findFits("A", false));
        assertEquals(AstException.AST__BDFTS, e.getStatus());
        assertEquals(CANNOT_FORMAT, e.getMsgText());
    }

    /**
     * {@code writeFits} writes the cards before one it cannot format, then reports that card as C's
     * {@code astWriteFits} does, and the FitsChan is left empty.
     */
    @Test
    void writeFitsStopsAtACardItCannotFormat() {
        List<String> lines = new ArrayList<>();
        FitsChan fc = new FitsChan() {
            @Override
            protected void sink(String line) {
                lines.add(FitsCard.trimEnd(line));
            }
        };
        fc.setFits("B", 1.0, null, false);
        fc.setFits("A", -1.0 / 3.0, 2.0 / 3.0, null, false);
        fc.setFitsDigits(1000);
        AstException e = assertThrows(AstException.class, fc::writeFits);
        assertEquals(CANNOT_FORMAT, e.getMsgText());
        assertEquals(Arrays.asList("B       =                  1.0"), lines);
        assertEquals(0, fc.getNcard());
    }
}
