package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * FrameSets that a FitsChan can describe only in part, or not at all: a translation of C {@code
 * ast_tester/testfitswrite.c}, and of the tests Rust {@code tests/test_fitswrite.rs} adds to it.
 *
 * <p>Each C case writes a small FrameSet that a FitsChan can describe only in part or not at all,
 * and checks that the write neither reads nor writes memory it should not, nor recurses without
 * end, nor reports an internal error, and that a header it writes describes the FrameSet. The test
 * names are C's case descriptions.
 *
 * <p>Divergences from the C test:
 *
 * <ul>
 *   <li>Where C accepts any value from the write, the case requires the value the C library returns
 *       at the pinned commit, as Rust's test does.
 *   <li>The tests after the C cases are Rust's, with the values Rust took from the C library at the
 *       pinned commit.
 * </ul>
 */
class FitsWriteCTest {

    private static final double[] LUT1 = {0.0, 0.001, 0.004, 0.009, 0.016};
    private static final double[] LUT2 = {0.0, 1.0, 4.0, 9.0, 16.0};
    private static final double[] LUT3 = {0.0, 1.0, 0.0};
    private static final double[] LUT4 = {-1.0, 0.0, 1.0, 8.0, 27.0};
    private static final double[] COEFFS1 = {2.0, 1, 1, 0, 1.0E-6, 1, 2, 0, 2.0, 2, 0, 1};
    private static final double[] COEFFS2 = {1.0, 1, 1, 0, 1.0E-3, 1, 2, 0, 1.0, 2, 0, 1};
    private static final double[] COEFFS3 = {1.0E-4, 1, 0, 2, 1.0E-4, 2, 2, 0};
    private static final double[] COEFFS4 = {1.0E200, 1, 1, 0, 1.0E-4, 1, 2, 0, 1.0E200, 2, 0, 1, 1.0E-4, 2, 0, 2};

    private static final String[] TAN_CARDS = {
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
        "CDELT2  = 0.001"
    };

    private static final String[] SIP_CARDS = {
        "NAXIS   = 2",
        "NAXIS1  = 100",
        "NAXIS2  = 200",
        "CRPIX1  = 50",
        "CRPIX2  = 100",
        "CRVAL1  = 10",
        "CRVAL2  = 20",
        "CTYPE1  = 'RA---TAN-SIP'",
        "CTYPE2  = 'DEC--TAN-SIP'",
        "CDELT1  = -0.001",
        "CDELT2  = 0.001",
        "A_ORDER = 2",
        "A_1_0   = -1.0",
        "A_0_2   = 1.0E-4",
        "B_ORDER = 2",
        "B_0_1   = -1.0",
        "B_2_0   = 1.0E-4"
    };

    private static final String[] SIN_CARDS = {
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
        "CRPIX1A = 50",
        "CRPIX2A = 100",
        "CRVAL1A = 10",
        "CRVAL2A = 20",
        "CTYPE1A = 'RA---SIN'",
        "CTYPE2A = 'DEC--SIN'",
        "CDELT1A = -0.001",
        "CDELT2A = 0.001",
        "PV2_1A  = 0.1",
        "PV2_2A  = 0.2"
    };

    private static final String[] TPN_CARDS = {
        "NAXIS   = 2",
        "NAXIS1  = 100",
        "NAXIS2  = 200",
        "CRPIX1  = 50",
        "CRPIX2  = 100",
        "CRVAL1  = 10",
        "CRVAL2  = 20",
        "CTYPE1  = 'RA---TPN'",
        "CTYPE2  = 'DEC--TPN'",
        "CDELT1  = -0.001",
        "CDELT2  = 0.001",
        "PV1_1   = 1.0",
        "PV2_1   = 1.0"
    };

    /** C's {@code read_cards}: the FrameSet a FITS-WCS header of {@code cards} reads as. */
    private static FrameSet readCards(String... cards) {
        FitsChan fc = fitsChan("Encoding=FITS-WCS");
        for (String card : cards) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        return FitsHeaders.readFrameSet(fc);
    }

    /** C's {@code tan_frameset}: a 100 by 200 pixel image of the sky with a gnomonic projection. */
    private static FrameSet tanFrameSet() {
        return readCards(TAN_CARDS);
    }

    /** A FitsChan with {@code settings}, holding {@code cards}. */
    private static FitsChan fitsChan(String settings, String... cards) {
        FitsChan fc = new FitsChan();
        fc.set(settings);
        for (String card : cards) {
            fc.putFits(card, false);
        }
        return fc;
    }

    private static Frame frame(int naxes, String settings) {
        Frame f = new Frame(naxes);
        f.set(settings);
        return f;
    }

    private static FrameSet twoFrames(Frame base, Mapping map, Frame current) {
        FrameSet fs = new FrameSet(base);
        fs.addFrame(FrameSet.AST__BASE, map, current);
        return fs;
    }

    private static Mapping baseToCurrent(FrameSet fs) {
        return fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
    }

    private static Frame base(FrameSet fs) {
        return fs.getFrame(FrameSet.AST__BASE);
    }

    private static Frame current(FrameSet fs) {
        return fs.getFrame(FrameSet.AST__CURRENT);
    }

    /** C's {@code check_write}: the write throws nothing and returns {@code expect}. */
    private static void checkWrite(FitsChan fc, FrameSet fs, int expect) {
        int nobj;
        try {
            nobj = fc.write(fs);
        } catch (AstException e) {
            throw new AssertionError("the write reported " + e.getStatus() + ": " + e.getMsgText(), e);
        }
        assertEquals(expect, nobj, "the value the write returned");
    }

    /**
     * C's {@code check_card}: {@code name} is present or absent and, if {@code value} is given and
     * the card present, its value starts with {@code value}.
     */
    private static void checkCard(FitsChan fc, String name, boolean present, String value) {
        fc.clear("Card");
        String card = fc.findFits(name, false);
        if (card != null && !present) {
            fail("unexpected card \"" + card + "\"");
        } else if (card == null && present) {
            fail("no " + name + " card");
        } else if (card != null && value != null && !card.substring(10).startsWith(value)) {
            fail("card \"" + card + "\" does not have a value starting " + value);
        }
    }

    /** C's {@code poly_sky}: {@code coeffs} about the reference pixel of {@code fs}, then its sky Mapping. */
    private static Mapping polySky(FrameSet fs, double[] coeffs) {
        PolyMap poly = new PolyMap(2, 2, coeffs.length / 4, coeffs, 0, new double[0]);
        poly.set("IterInverse=1");
        return new CmpMap(
                new CmpMap(new ShiftMap(new double[] {-50.0, -100.0}), poly, true),
                new CmpMap(new ShiftMap(new double[] {50.0, 100.0}), baseToCurrent(fs), true),
                true);
    }

    /** A primary description with no celestial axes, and a secondary one that is a sky coordinate system. */
    private static FrameSet skyAndPrim() {
        FrameSet sky = tanFrameSet();
        FrameSet fs = new FrameSet(base(sky));
        fs.addFrame(FrameSet.AST__BASE, baseToCurrent(sky), current(sky));
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), frame(2, "Domain=PRIM"));
        return fs;
    }

    private static FrameSet offsetSky() {
        FrameSet fs = tanFrameSet();
        fs.setC("SkyRef", "0:40:00, 20:00:00");
        fs.setC("SkyRefIs", "Origin");
        return fs;
    }

    // ------------------------------------------------------------------
    // test_ident
    // ------------------------------------------------------------------

    @Test
    void aCmpMapWithAnIdent() {
        FrameSet fs = tanFrameSet();
        CmpMap map = new CmpMap(baseToCurrent(fs), new UnitMap(2), true);
        map.setIdent("X");
        checkWrite(fitsChan("Encoding=FITS-WCS"), twoFrames(base(fs), map, current(fs)), 0);
    }

    // ------------------------------------------------------------------
    // test_tab
    // ------------------------------------------------------------------

    @Test
    void skyAxesTabulatedAgainstTwoPixelAxesEach() {
        PermMap pm = new PermMap(4, new int[] {1, 1, 2, 2}, 2, new int[] {1, 3}, null);
        Mapping lm = new CmpMap(new LutMap(LUT1, 1.0, 1.0), new LutMap(LUT1, 1.0, 1.0), false);
        FrameSet fs = twoFrames(frame(4, "Domain=GRID"), new CmpMap(pm, lm, true), new SkyFrame());
        FitsChan fc = fitsChan(
                "Encoding=FITS-WCS,TabOK=1,FitsAxisOrder=<copy>",
                "NAXIS1  = 5",
                "NAXIS2  = 5",
                "NAXIS3  = 5",
                "NAXIS4  = 5");
        checkWrite(fc, fs, 0);
    }

    @Test
    void anAxisTabulatedAgainstTwoPixelAxes() {
        PermMap pm = new PermMap(3, new int[] {1, 1, 2}, 2, new int[] {1, 3}, null);
        Mapping lm = new CmpMap(new LutMap(LUT2, 1.0, 1.0), new UnitMap(1), false);
        FrameSet fs = twoFrames(frame(3, "Domain=GRID"), new CmpMap(pm, lm, true), frame(2, "Domain=WORLD"));
        FitsChan fc =
                fitsChan("Encoding=FITS-WCS,TabOK=1,FitsAxisOrder=<copy>", "NAXIS1  = 5", "NAXIS2  = 5", "NAXIS3  = 5");
        checkWrite(fc, fs, 0);
    }

    /**
     * C describes the first world axis with the table of its LutMap, in a FitsTable, before it
     * finds that the FrameSet cannot be written and returns 0.
     */
    @Test
    void twoAxesThatDependOnOnePixelAxis() {
        PermMap pm = new PermMap(3, new int[] {-1, -1, 1}, 2, new int[] {3, 3}, new double[] {1.0});
        Mapping lm = new CmpMap(new LutMap(LUT3, 1.0, 1.0), new UnitMap(1), false);
        FrameSet fs = twoFrames(frame(3, "Domain=GRID"), new CmpMap(pm, lm, true), frame(2, "Domain=WORLD"));
        FitsChan fc = fitsChan("Encoding=FITS-WCS,TabOK=1");
        checkWrite(fc, fs, 0);
        assertTrue(FitsHeaders.foundCards(fc).isEmpty());
    }

    @Test
    void anAxisThatIsNotLinear() {
        FrameSet fs = twoFrames(frame(1, "Domain=GRID"), new LutMap(LUT4, 1.0, 1.0), frame(1, "Domain=WORLD"));
        checkWrite(fitsChan("Encoding=FITS-WCS", "NAXIS1  = 5"), fs, 0);
    }

    // ------------------------------------------------------------------
    // test_sip
    // ------------------------------------------------------------------

    @Test
    void aPolynomialThatEndsWithALinearTerm() {
        FrameSet fs = tanFrameSet();
        PolyMap poly = new PolyMap(2, 2, 3, COEFFS1, 0, new double[0]);
        poly.set("IterInverse=1");
        FrameSet fs2 = twoFrames(base(fs), new CmpMap(poly, baseToCurrent(fs), true), current(fs));
        checkWrite(fitsChan("Encoding=FITS-WCS", "NAXIS1  = 100", "NAXIS2  = 200"), fs2, 1);
    }

    /**
     * The inverse of a polynomial with no linear terms is undefined at the reference point, so the
     * CRPIX values cannot be found.
     */
    @Test
    void aPolynomialWithNoLinearTerms() {
        FrameSet fs = tanFrameSet();
        FrameSet fs2 = twoFrames(base(fs), polySky(fs, COEFFS3), current(fs));
        checkWrite(fitsChan("Encoding=FITS-WCS", "NAXIS1  = 100", "NAXIS2  = 200"), fs2, 0);
    }

    /** The coefficients cancel the linear terms. */
    @Test
    void aSipHeaderWithNoLinearTerms() {
        FitsChan fc = fitsChan("Encoding=FITS-WCS", "NAXIS1  = 100", "NAXIS2  = 200");
        checkWrite(fc, readCards(SIP_CARDS), 0);
    }

    /** The other terms are lost when they are divided by the linear ones, so the polynomial is kept as it is. */
    @Test
    void aPolynomialWithHugeLinearTerms() {
        FrameSet fs = tanFrameSet();
        FrameSet fs2 = twoFrames(base(fs), polySky(fs, COEFFS4), current(fs));
        FitsChan fc = fitsChan("Encoding=FITS-WCS", "NAXIS1  = 100", "NAXIS2  = 200");
        checkWrite(fc, fs2, 1);
    }

    @Test
    void distortedSkyAxesAndAThirdAxis() {
        FrameSet fs = tanFrameSet();
        Mapping map = new CmpMap(polySky(fs, COEFFS2), new UnitMap(1), false);
        FrameSet fs2 = twoFrames(frame(3, "Domain=GRID"), map, new CmpFrame(current(fs), frame(1, "Domain=OTHER")));
        FitsChan fc = fitsChan("Encoding=FITS-WCS", "NAXIS1  = 100", "NAXIS2  = 200", "NAXIS3  = 10");
        checkWrite(fc, fs2, 1);
        checkCard(fc, "A_ORDER", true, null);
        checkCard(fc, "CTYPE1", true, "'RA---TAN-SIP'");
    }

    @Test
    void distortedSkyAxesAndTwoAxesThatShareAPixelAxis() {
        FrameSet fs = tanFrameSet();
        PermMap pm = new PermMap(4, new int[] {1, 2, 3, -1}, 4, new int[] {1, 2, 3, 3}, new double[] {1.0});
        Mapping map = new CmpMap(pm, new CmpMap(polySky(fs, COEFFS2), new UnitMap(2), false), true);
        FrameSet fs2 = twoFrames(frame(4, "Domain=GRID"), map, new CmpFrame(current(fs), frame(2, "Domain=OTHER")));
        FitsChan fc = fitsChan("Encoding=FITS-WCS", "NAXIS1  = 100", "NAXIS2  = 200", "NAXIS3  = 10", "NAXIS4  = 1");
        checkWrite(fc, fs2, 0);
    }

    // ------------------------------------------------------------------
    // test_versions
    // ------------------------------------------------------------------

    @Test
    void moreFramesThanVersionLetters() {
        FrameSet fs = tanFrameSet();
        int icur = fs.getCurrent();
        for (int i = 0; i < 27; i++) {
            fs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 2.0 + i), frame(2, "Domain=EXTRA"));
        }
        fs.setCurrent(icur);
        FitsChan fc = fitsChan("Encoding=FITS-WCS");
        checkWrite(fc, fs, 1);
        checkCard(fc, "CDELT1A", true, "                 2.0");
        checkCard(fc, "CDELT1Z", true, "                27.0");
    }

    @Test
    void anOffsetSkySystemAndAnIdent() {
        FrameSet fs = offsetSky();
        int icur = fs.getCurrent();
        fs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 3.0), frame(2, "Domain=FOO,Ident=A"));
        fs.setCurrent(icur);
        FitsChan fc = fitsChan("Encoding=FITS-WCS");
        checkWrite(fc, fs, 1);
        checkCard(fc, "CTYPE1A", true, "'FOO1");
        checkCard(fc, "RADESYSA", false, null);
        checkCard(fc, "CTYPE1B", true, "'RA---TAN'");
    }

    // ------------------------------------------------------------------
    // test_pc
    // ------------------------------------------------------------------

    @Test
    void aSecondarySkySystemWithNoPrimaryOne() {
        FitsChan fc = fitsChan("Encoding=FITS-PC", "NAXIS1  = 100", "NAXIS2  = 200");
        checkWrite(fc, skyAndPrim(), 1);
        checkCard(fc, "C1YPE1", false, null);
    }

    @Test
    void secondaryProjectionParametersWithNoPrimaryOnes() {
        FitsChan fc = fitsChan("Encoding=FITS-PC", "NAXIS1  = 100", "NAXIS2  = 200");
        checkWrite(fc, readCards(SIN_CARDS), 1);
        checkCard(fc, "C1YPE1", false, null);
    }

    @Test
    void aSecondaryDescriptionWithAnExtraAxis() {
        FrameSet fs = new FrameSet(frame(2, "Domain=GRID"));
        fs.addFrame(
                FrameSet.AST__BASE,
                new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, new double[] {4.0}),
                frame(3, "Domain=ALT"));
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), frame(2, "Domain=PRIM"));
        FitsChan fc = fitsChan("Encoding=FITS-PC", "NAXIS1  = 10", "NAXIS2  = 10");
        checkWrite(fc, fs, 1);
        checkCard(fc, "C1YPE1", false, null);
    }

    // ------------------------------------------------------------------
    // test_class
    // ------------------------------------------------------------------

    @Test
    void aFourAxisCubeWithOneSpatialPixel() {
        FrameSet sky = readCards(
                "NAXIS   = 2",
                "CRPIX1  = 5",
                "CRPIX2  = 5",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "RADESYS = 'FK5'",
                "EQUINOX = 2000");
        Frame freq = frame(1, "Symbol(1)=FREQ,Unit(1)=Hz,Label(1)=Frequency");
        WinMap win = new WinMap(
                1, new double[] {0.0}, new double[] {1.0}, new double[] {1.0E11}, new double[] {1.0E11 + 1.0E6});
        Mapping map = new CmpMap(new CmpMap(win, baseToCurrent(sky), false), new UnitMap(1), false);
        Frame wcs = new CmpFrame(new CmpFrame(freq, current(sky)), frame(1, "Symbol(1)=STOKES"));
        FrameSet fs = twoFrames(frame(4, "Domain=GRID"), map, wcs);
        FitsChan fc = fitsChan(
                "Encoding=FITS-CLASS", "NAXIS   = 4", "NAXIS1  = 10", "NAXIS2  = 1", "NAXIS3  = 1", "NAXIS4  = 1");
        checkWrite(fc, fs, 0);
    }

    // ------------------------------------------------------------------
    // test_text
    // ------------------------------------------------------------------

    @Test
    void aLongSymbolForAnOffsetSkyAxis() {
        FrameSet fs = offsetSky();
        fs.setC(
                "Symbol(1)",
                "AVERYLONGSYMBOLNAMEAVERYLONGSYMBOLNAMEAVERYLONGSYMBOLNAMEAVERYLONGSYMBOLNAME" + "AVERYLONGSYMBOLNAME");
        FitsChan fc = fitsChan("Encoding=FITS-WCS");
        checkWrite(fc, fs, 1);
        checkCard(fc, "CTYPE1", true, "'OFLN-TAN'");
    }

    @Test
    void aDomainThatIsNearlyTheAxisSymbol() {
        FrameSet fs = twoFrames(frame(1, "Domain=GRID"), new UnitMap(1), frame(1, "Symbol(1)=ABCD,Domain=ABCX"));
        FitsChan fc = fitsChan("Encoding=FITS-WCS");
        checkWrite(fc, fs, 1);
        checkCard(fc, "WCSNAME", true, "'ABCX");
    }

    @Test
    void aDomainThatIsTheAxisSymbol() {
        FrameSet fs = twoFrames(frame(1, "Domain=GRID"), new UnitMap(1), frame(1, "Symbol(1)=ABCD,Domain=abcd"));
        FitsChan fc = fitsChan("Encoding=FITS-WCS");
        checkWrite(fc, fs, 1);
        checkCard(fc, "WCSNAME", false, null);
    }

    @Test
    void aBlankSymbolOverABlankCtype() {
        FrameSet fs = twoFrames(frame(1, "Domain=GRID"), new UnitMap(1), frame(1, "Symbol(1)= "));
        FitsChan fc = fitsChan("Encoding=FITS-WCS", "CTYPE1  = ' '                  / old");
        checkWrite(fc, fs, 1);
    }

    // ------------------------------------------------------------------
    // test_failed_write
    // ------------------------------------------------------------------

    @Test
    void aProjectionThatFitsPcCannotDescribe() {
        FitsChan fc = fitsChan(
                "Encoding=FITS-PC",
                "NAXIS1  = 100",
                "CRVAL1  = 5 / mine",
                "NAXIS2  = 200",
                "CRPIX2  = 7.5 / also mine");
        List<String> before = FitsHeaders.foundCards(fc);
        fc.clear("Card");
        checkWrite(fc, readCards(TPN_CARDS), 0);
        assertEquals(before, FitsHeaders.foundCards(fc));
    }

    @Test
    void aSecondaryDescriptionThatFitsPcCannotDescribe() {
        FitsChan fc = fitsChan("Encoding=FITS-PC", "NAXIS1  = 100", "NAXIS2  = 200", "C1VAL1  = 7 / mine");
        fc.clear("Card");
        checkWrite(fc, skyAndPrim(), 1);
        checkCard(fc, "C1VAL1", true, "                   7 ");
        checkCard(fc, "CRVAL1", true, null);
    }

    // ------------------------------------------------------------------
    // Rust's further cases
    // ------------------------------------------------------------------

    /**
     * {@code testcorruptinput.c}'s {@code spec2} header, a cube with two spectral axes: C's {@code
     * MakeFitsFrameSet} gives no FrameSet for it, so no FITS encoding writes anything.
     */
    @Test
    void twoSpectralAxesAreWrittenByNoFitsEncoding() {
        FrameSet fs = readCards(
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
        for (String encoding :
                Arrays.asList("FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++", "FITS-CLASS", "DSS")) {
            FitsChan fc = fitsChan("Encoding=" + encoding);
            checkWrite(fc, fs, 0);
            assertTrue(FitsHeaders.foundCards(fc).isEmpty(), encoding + " left cards");
        }
    }

    /**
     * A FITS description treats a SkyFrame as celestial only when its Domain is SKY: beside a
     * celestial SkyFrame, a second SkyFrame with Domain POLANAL is written as two ordinary axes,
     * while a second celestial one leaves nothing written.
     */
    @Test
    void aSkyFrameOutsideTheSkyDomainIsAnOrdinaryAxis() {
        FrameSet sky = tanFrameSet();
        for (String domain : Arrays.asList("SKY", "POLANAL")) {
            int expect = "SKY".equals(domain) ? 0 : 1;
            SkyFrame second = new SkyFrame();
            second.setDomain(domain);
            FrameSet fs = twoFrames(
                    frame(4, "Domain=GRID"),
                    new CmpMap(baseToCurrent(sky), new UnitMap(2), false),
                    new CmpFrame(current(sky), second));
            for (String encoding : Arrays.asList("FITS-WCS", "FITS-PC")) {
                FitsChan fc = fitsChan("Encoding=" + encoding);
                checkWrite(fc, fs, expect);
                if (expect == 1) {
                    checkCard(fc, "CTYPE3", true, "'RA      '");
                    checkCard(fc, "CTYPE4", true, "'Dec     '");
                    checkCard(fc, "CRVAL3", true, "  57.295779513082323");
                }
            }
        }
    }

    /**
     * A degenerate axis of a SkyFrame outside the SKY Domain has the scale of its partner axis, with the
     * opposite sign, as in the SKY Domain.
     */
    @Test
    void aDegenerateAxisOutsideTheSkyDomainHasTheScaleOfItsPartner() {
        FrameSet sky = tanFrameSet();
        SkyFrame second = new SkyFrame();
        second.setDomain("POLANAL");
        FrameSet fs = twoFrames(
                frame(3, "Domain=GRID"),
                new CmpMap(
                        baseToCurrent(sky),
                        new CmpMap(
                                new ZoomMap(1, 0.01),
                                new PermMap(1, new int[] {1}, 2, new int[] {1, -1}, new double[] {0.5}),
                                true),
                        false),
                new CmpFrame(current(sky), second));
        for (String encoding : Arrays.asList("FITS-WCS", "FITS-PC")) {
            FitsChan fc = fitsChan("Encoding=" + encoding);
            checkWrite(fc, fs, 1);
            checkCard(fc, "CDELT3", true, " 0.57295779513082312");
            checkCard(fc, "CDELT4", true, "-0.57295779513082312");
            checkCard(fc, "CRVAL4", true, "  28.647889756541161");
        }
    }

    /**
     * FITS-CLASS describes a cube only when its SkyFrame is in the SKY Domain; with the same
     * SkyFrame in the POLANAL Domain C writes nothing.
     */
    @Test
    void classNeedsASkyFrameInTheSkyDomain() {
        FrameSet fs = readCards(
                "NAXIS   = 3",
                "NAXIS1  = 10",
                "NAXIS2  = 1",
                "NAXIS3  = 1",
                "CTYPE1  = 'FREQ'",
                "CTYPE2  = 'RA---SIN'",
                "CTYPE3  = 'DEC--SIN'",
                "CRPIX1  = 1",
                "CRPIX2  = 5",
                "CRPIX3  = 5",
                "CRVAL1  = 1.0E11",
                "CRVAL2  = 10",
                "CRVAL3  = 20",
                "CDELT1  = 1.0E6",
                "CDELT2  = -0.1",
                "CDELT3  = 0.1",
                "SPECSYS = 'LSRK'",
                "RESTFREQ= 1.0E11");
        String[] naxes = {"NAXIS1  = 10", "NAXIS2  = 1", "NAXIS3  = 1"};
        checkWrite(fitsChan("Encoding=FITS-CLASS", naxes), fs, 1);

        Frame cur = current(fs);
        Frame sky = cur.pickAxes(2, new int[] {2, 3}, null);
        sky.setDomain("POLANAL");
        FrameSet polanal =
                twoFrames(base(fs), baseToCurrent(fs), new CmpFrame(cur.pickAxes(1, new int[] {1}, null), sky));
        FitsChan fc = fitsChan("Encoding=FITS-CLASS", naxes);
        checkWrite(fc, polanal, 0);
        assertEquals(3, FitsHeaders.foundCards(fc).size());
    }

    /**
     * A failed write leaves a FitsChan with the cards and the current card it had, when the write
     * replaced cards on both sides of the current card.
     */
    @Test
    void aFailedWriteKeepsTheCurrentCardAndReplacedCards() {
        FitsChan fc = fitsChan(
                "Encoding=FITS-PC",
                "NAXIS1  = 100",
                "CRVAL1  = 5 / mine",
                "NAXIS2  = 200",
                "CRPIX2  = 7.5 / also mine",
                "CDELT1  = 3 / x",
                "FOO     = 1");
        fc.setCard(3);
        checkWrite(fc, readCards(TPN_CARDS), 0);
        assertEquals(3, fc.getCard());
        List<String> trimmed = new ArrayList<>();
        for (String card : FitsHeaders.foundCards(fc)) {
            trimmed.add(FitsCard.trimEnd(card));
        }
        assertEquals(
                Arrays.asList(
                        "NAXIS1  =                  100",
                        "CRVAL1  =                    5 / mine",
                        "NAXIS2  =                  200",
                        "CRPIX2  =                  7.5 / also mine",
                        "CDELT1  =                    3 / x",
                        "FOO     =                    1"),
                trimmed);
    }

    /**
     * Cards with no value are over-written like any others, except for a CRVAL, which C reads for
     * the reference point before it writes and reports as undefined. The cards are C's.
     */
    @Test
    void cardsWithNoValueAreOverwritten() {
        FitsChan fc = fitsChan(
                "Encoding=FITS-WCS",
                "CRPIX1  = / a",
                "CRPIX2  =",
                "CTYPE1  = / b",
                "CDELT1  = / f",
                "CDELT2  = 0.001 / g",
                "CUNIT1  = / h");
        fc.clear("Card");
        checkWrite(fc, tanFrameSet(), 1);
        List<String> trimmed = new ArrayList<>();
        for (String card : FitsHeaders.foundCards(fc)) {
            trimmed.add(FitsCard.trimEnd(card));
        }
        assertEquals(
                Arrays.asList(
                        "CRPIX1  =                 50.0 / Reference pixel on axis 1",
                        "CRPIX2  =                100.0 / Reference pixel on axis 2",
                        "CTYPE1  = 'RA---TAN'           / Type of co-ordinate on axis 1", // codespell:ignore
                        "CDELT1  =               -0.001 / Pixel size on axis 1",
                        "CDELT2  =                0.001 / g",
                        "CUNIT1  = 'deg     '           / Units for celestial axis",
                        "WCSAXES =                    2 / Number of WCS axes",
                        "CRVAL1  =                 10.0 / Value at ref. pixel on axis 1",
                        "CRVAL2  =                 20.0 / Value at ref. pixel on axis 2",
                        "CTYPE2  = 'DEC--TAN'           / Type of co-ordinate on axis 2", // codespell:ignore
                        "RADESYS = 'ICRS    '           / Reference frame for RA/DEC values"),
                trimmed);

        for (String keyword : new String[] {"CRVAL1", "CRVAL2"}) {
            FitsChan none = fitsChan("Encoding=FITS-WCS", "CRVAL1  = 3", keyword + "  =");
            if ("CRVAL1".equals(keyword)) {
                none.setCard(1);
                none.delFits();
            }
            none.clear("Card");
            AstException e = assertThrows(AstException.class, () -> none.write(tanFrameSet()));
            assertEquals(AstException.AST__FUNDEF, e.getStatus(), keyword);
        }
    }
}
