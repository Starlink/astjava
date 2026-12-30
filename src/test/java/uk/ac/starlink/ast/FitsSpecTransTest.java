package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.internal.pal.Pal;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of the unit tests of Rust {@code fitschan/spec_trans.rs}: the standard equivalents of
 * non-standard FITS-WCS keywords (fitschan.c {@code SpecTrans}).
 *
 * <p>Many Rust tests run under FITS-PC although the translation they test is not gated on the
 * encoding; those run here under FITS-WCS, which C translates the same way, and those of the
 * translations only FITS-PC and FITS-IRAF make run under that encoding. C marks the cards a translation reads as
 * used rather than deleting them, so where Rust asserts a card has gone, these tests assert it was
 * consumed. Rust's {@code rename_keyword} tests run as the RADECSYS and LONGPOLE translations C
 * makes in its place. The tests after the translated ones check behaviour of C that the Rust port
 * does not share, each citing the C it follows.
 */
class FitsSpecTransTest {

    private static FitsCardList run(String header, FitsSpecTrans.TransAttrs attrs, FitsSpecTrans.TransWarnings w) {
        FitsCardList cards = FitsCardList.fromHeader(header);
        FitsSpecTrans.specTransInplace(cards, FitsChan.Encoding.FITS_WCS, attrs, w);
        return cards;
    }

    private static FitsCardList wcs(String header) {
        return run(header, new FitsSpecTrans.TransAttrs(), new FitsSpecTrans.TransWarnings());
    }

    /** The cards of {@code header} translated under {@code encoding}. */
    private static FitsCardList under(FitsChan.Encoding encoding, String header) {
        FitsCardList cards = FitsCardList.fromHeader(header);
        FitsSpecTrans.specTransInplace(
                cards, encoding, new FitsSpecTrans.TransAttrs(), new FitsSpecTrans.TransWarnings());
        return cards;
    }

    private static FitsCardList pc(String header) {
        return under(FitsChan.Encoding.FITS_PC, header);
    }

    private static FitsCardList iraf(String header) {
        return under(FitsChan.Encoding.FITS_IRAF, header);
    }

    private static boolean consumed(FitsCardList cards, String keyword) {
        return cards.takeConsumedNames().contains(keyword);
    }

    @Test
    void specTransIsANoOpWhenAllKeywordsAreAlreadyStandard() {
        FitsCardList cards = FitsCardList.fromHeader("CRVAL1  =                180.0\n"
                + "CRVAL2  =                 45.0\n"
                + "CTYPE1  = 'RA---TAN'\n"
                + "CTYPE2  = 'DEC--TAN'\n"
                + "RADESYS = 'FK5     '\n"
                + "EQUINOX =               2000.0\n"
                + "END");
        int before = cards.len();
        FitsSpecTrans.specTransInplace(
                cards, FitsChan.Encoding.FITS_WCS, new FitsSpecTrans.TransAttrs(), new FitsSpecTrans.TransWarnings());
        assertEquals(before, cards.len());
        assertEquals("FK5     ", cards.getStoredString("RADESYS", 10));
    }

    @Test
    void zeroCdeltIsReplacedWithOne() {
        FitsCardList cards = wcs("CTYPE1  = 'WAVE    '\n"
                + "CTYPE2  = 'RA---TAN'\n"
                + "CTYPE3  = 'DEC--TAN'\n"
                + "CDELT1  =            1.000E-10\n"
                + "CDELT2  =                  0.0\n"
                + "CDELT3  =                  0.0\n"
                + "END");
        // A zero CDELT becomes 1.0, since 1.0E-6 times the zero CDELT is still zero
        // (fitschan.c:31700-31706).
        assertEquals(1.0e-10, cards.getStoredFloat("CDELT1"));
        assertEquals(1.0, cards.getStoredFloat("CDELT2"));
        assertEquals(1.0, cards.getStoredFloat("CDELT3"));
    }

    @Test
    void zeroCdeltHandlesAlternateVersions() {
        FitsCardList cards = wcs("CDELT1A =                  0.0\nCDELT2A =                  2.5\nEND");
        assertEquals(1.0, cards.getStoredFloat("CDELT1A"));
        assertEquals(2.5, cards.getStoredFloat("CDELT2A"));
    }

    @Test
    void cdjjjiiiSurvivesAnEncodingThatDoesNotTranslateIt() {
        // Only FITS-IRAF turns CDjjjiii into a PC matrix (fitschan.c:31735), so under FITS-WCS the
        // cards are neither read nor consumed.
        FitsCardList cards = wcs("CD001001=                  1.0\nCD002002=                  1.0\nEND");
        assertNotNull(cards.find("CD001001"));
        assertNotNull(cards.find("CD002002"));
        assertNull(cards.find("PC1_1"));
        assertFalse(consumed(cards, "CD001001"));
    }

    @Test
    void translatesCrotaToPcMatrix() {
        // CROTA2 = 30 degrees, CDELT2/CDELT1 = -1, so lambda = -1.
        FitsCardList cards = wcs("CTYPE1  = 'RA---TAN'\n"
                + "CTYPE2  = 'DEC--TAN'\n"
                + "CRPIX1  =                  0.0\n"
                + "CRPIX2  =                  0.0\n"
                + "CRVAL1  =                  0.0\n"
                + "CRVAL2  =                  0.0\n"
                + "CDELT1  =                 -1.0\n"
                + "CDELT2  =                  1.0\n"
                + "CROTA2  =                 30.0\n"
                + "END");
        assertTrue(consumed(cards, "CROTA2"));
        double cos30 = Math.cos(Math.toRadians(30.0));
        assertTrue(Math.abs(cards.getStoredFloat("PC1_1") - cos30) < 1e-10);
        assertTrue(Math.abs(cards.getStoredFloat("PC2_2") - cos30) < 1e-10);
        assertEquals(-1.0, cards.getStoredFloat("CDELT1"));
        assertEquals(1.0, cards.getStoredFloat("CDELT2"));
    }

    @Test
    void crotaSurvivesWhenPcAlreadyPresent() {
        // The CROTA reads are inside the !gotpcij gate (fitschan.c:31723-31724).
        FitsCardList cards = wcs("CTYPE1  = 'RA---TAN'\n"
                + "CTYPE2  = 'DEC--TAN'\n"
                + "CDELT1  =                  1.0\n"
                + "CDELT2  =                  1.0\n"
                + "PC1_1   =                  1.0\n"
                + "PC2_2   =                  1.0\n"
                + "CROTA2  =                 30.0\n"
                + "END");
        assertEquals(30.0, cards.getStoredFloat("CROTA2"));
        assertFalse(consumed(cards, "CROTA2"));
        assertEquals(1.0, cards.getStoredFloat("PC1_1"));
    }

    @Test
    void crotaSuppressedByPcOnANonCelestialAxis() {
        // The gate is a template sweep over every card, so a PC keyword naming only the spectral
        // axis still suppresses the CROTA translation.
        FitsCardList cards = wcs("CTYPE1  = 'RA---TAN'\n"
                + "CTYPE2  = 'DEC--TAN'\n"
                + "CTYPE3  = 'FREQ'\n"
                + "CDELT1  =                 -1.0\n"
                + "CDELT2  =                  1.0\n"
                + "CDELT3  =                  1.0\n"
                + "PC3_3   =                  1.0\n"
                + "CROTA2  =                 30.0\n"
                + "END");
        assertEquals(30.0, cards.getStoredFloat("CROTA2"));
        assertNull(cards.find("PC1_1"));
        assertNull(cards.find("PC1_2"));
        assertNull(cards.find("PC2_1"));
        assertNull(cards.find("PC2_2"));
        assertEquals(1.0, cards.getStoredFloat("PC3_3"));
    }

    @Test
    void projpSkippedWhenConsistentPvSetPresent() {
        // PV1_0, PV1_1 and PV1_2 on the longitude axis: C trusts the PV values and does not read
        // PROJP (fitschan.c:31910-31947).
        FitsCardList cards = wcs("CTYPE1  = 'RA---ZPN'\n"
                + "CTYPE2  = 'DEC--ZPN'\n"
                + "PROJP0  =                999.0\n"
                + "PV1_0   =                  0.0\n"
                + "PV1_1   =                  1.0\n"
                + "PV1_2   =                 -0.4\n"
                + "END");
        assertNotNull(cards.find("PROJP0"));
        assertNull(cards.find("PV2_0"));
        assertFalse(consumed(cards, "PROJP0"));
    }

    @Test
    void cnxxxTranslationSkippedForFitsWcs() {
        // C reads CmYPEi under every encoding but writes CTYPEis only for FITS-PC and FITS-IRAF
        // (fitschan.c:32002-32020).
        FitsCardList cards = wcs("C1YPE1  = 'GLON-TAN'\nEND");
        assertNotNull(cards.find("C1YPE1"));
        assertNull(cards.find("CTYPE1A"));
        assertTrue(consumed(cards, "C1YPE1"));
    }

    @Test
    void translatesEpochToEquinox() {
        FitsCardList cards = wcs("EPOCH   =               1995.0\nEND");
        assertTrue(consumed(cards, "EPOCH"));
        assertEquals(1995.0, cards.getStoredFloat("EQUINOX"));
    }

    @Test
    void epochZeroBecomesB1950Equinox() {
        FitsCardList cards = wcs("EPOCH   =                  0.0\nEND");
        assertEquals(1950.0, cards.getStoredFloat("EQUINOX"));
    }

    @Test
    void epochConsumedWhenEquinoxPresent() {
        FitsCardList cards = wcs("EPOCH   =               1995.0\nEQUINOX =               2000.0\nEND");
        assertTrue(consumed(cards, "EPOCH"));
        assertEquals(2000.0, cards.getStoredFloat("EQUINOX"));
    }

    @Test
    void equinoxZeroBecomesB1950() {
        FitsCardList cards = wcs("EQUINOX =                  0.0\nEND");
        assertEquals(1950.0, cards.getStoredFloat("EQUINOX"));
    }

    @Test
    void translatesEquinoxB1995StringToJulianNumber() {
        FitsCardList cards = wcs("EQUINOX = 'B1995.0'\nEND");
        // C: dval = palEpj( palEpb2d( dval ) ) (fitschan.c:32136).
        assertEquals(Pal.epj(Pal.epb2d(1995.0)), cards.getStoredFloat("EQUINOX"));
    }

    @Test
    void translatesEquinoxJ2000StringToPlainNumber() {
        FitsCardList cards = wcs("EQUINOX = 'J2000.0'\nEND");
        assertEquals(2000.0, cards.getStoredFloat("EQUINOX"));
    }

    @Test
    void translatesDateObsToMjdObs() {
        FitsCardList cards = wcs("DATE-OBS= '2000-01-15T12:00:00'\nEND");
        assertTrue(Math.abs(cards.getStoredFloat("MJD-OBS") - 51558.5) < 1e-6);
        assertNotNull(cards.find("DATE-OBS"));
    }

    @Test
    void dateObsSkippedWhenMjdObsPresent() {
        FitsCardList cards = wcs("DATE-OBS= '2000-01-15T12:00:00'\nMJD-OBS =              50000.0\nEND");
        assertEquals(50000.0, cards.getStoredFloat("MJD-OBS"));
        // MJD-OBS is read only as a test for its presence (fitschan.c:32170-32175).
        List<String> names = cards.takeConsumedNames();
        assertTrue(names.contains("DATE-OBS"));
        assertFalse(names.contains("MJD-OBS"));
    }

    @Test
    void translatesNcpToSinWithPv22() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---NCP'\nCTYPE2  = 'DEC--NCP'\nCRVAL2  =                 30.0\nEND");
        assertEquals("RA---SIN", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--SIN", cards.getStoredString("CTYPE2", 10));
        double cot30 = 1.0 / Math.tan(Math.toRadians(30.0));
        assertTrue(Math.abs(cards.getStoredFloat("PV2_2") - cot30) < 1e-10);
        assertEquals(0.0, cards.getStoredFloat("PV2_1"));
    }

    @Test
    void translatesGlsToSfl() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---GLS'\nCTYPE2  = 'DEC--GLS'\nEND");
        assertEquals("RA---SFL", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--SFL", cards.getStoredString("CTYPE2", 10));
    }

    @Test
    void ncpAtEquatorLeftAlone() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---NCP'\nCTYPE2  = 'DEC--NCP'\nCRVAL2  =                  0.0\nEND");
        assertEquals("DEC--NCP", cards.getStoredString("CTYPE2", 10));
    }

    @Test
    void earlyPaperIiiWaveFrqBecomesWaveF2w() {
        assertEquals("WAVE-F2W", wcs("CTYPE3  = 'WAVE-FRQ'\nEND").getStoredString("CTYPE3", 10));
    }

    @Test
    void earlyPaperIiiVeloVelRedundantBlanks() {
        assertEquals("VELO    ", wcs("CTYPE3  = 'VELO-VEL'\nEND").getStoredString("CTYPE3", 10));
    }

    @Test
    void translatesSaoCoToPvAndTpv() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---TAN'\n"
                + "CTYPE2  = 'DEC--TAN'\n"
                + "CO1_1   =                  0.0\n"
                + "CO1_2   =                  1.0\n"
                + "CO1_3   =                  0.0\n"
                + "CO1_5   =                  0.5\n"
                + "CO2_1   =                  0.0\n"
                + "CO2_2   =                  1.0\n"
                + "CO2_3   =                  0.0\n"
                + "CO2_5   =                  0.7\n"
                + "END");
        assertEquals("RA---TPN", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--TPN", cards.getStoredString("CTYPE2", 10));
        assertEquals(1.0, cards.getStoredFloat("PV1_1"));
        assertEquals(1.0, cards.getStoredFloat("PV2_2"));
        assertEquals(1.0, cards.getStoredFloat("PC1_1"));
        assertEquals(1.0, cards.getStoredFloat("CDELT1"));
    }

    @Test
    void translatesAtfToAit() {
        // The ATF translation has no encoding test (fitschan.c:32245-32257).
        FitsCardList cards = wcs("CTYPE1  = 'RA---ATF'\nCTYPE2  = 'DEC--ATF'\nEND");
        assertEquals("RA---AIT", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--AIT", cards.getStoredString("CTYPE2", 10));
    }

    @Test
    void translatesQvToPvAndTanToTpn() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---TAN'\n"
                + "CTYPE2  = 'DEC--TAN'\n"
                + "QV2_1   =                  0.5\n"
                + "QV2_2   =                  0.7\n"
                + "END");
        assertEquals("RA---TPN", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--TPN", cards.getStoredString("CTYPE2", 10));
        assertEquals(0.5, cards.getStoredFloat("PV2_1"));
        assertEquals(0.7, cards.getStoredFloat("PV2_2"));
        assertTrue(consumed(cards, "QV2_1"));
    }

    @Test
    void translatesTpvToTpn() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---TPV'\nCTYPE2  = 'DEC--TPV'\nEND");
        assertEquals("RA---TPN", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--TPN", cards.getStoredString("CTYPE2", 10));
    }

    @Test
    void translatesZpxToZpnAndExtractsProjp() {
        FitsCardList cards = wcs(
                "CTYPE1  = 'RA---ZPX'\n" + "CTYPE2  = 'DEC--ZPX'\n" + "WAT2_001= 'projp1=1.0 projp2=-0.4'\n" + "END");
        assertEquals("RA---ZPN-ZPX", cards.getStoredString("CTYPE1", 10));
        assertEquals(1.0, cards.getStoredFloat("PV2_1"));
        assertEquals(-0.4, cards.getStoredFloat("PV2_2"));
    }

    @Test
    void translatesTnxToTpn() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---TNX'\nCTYPE2  = 'DEC--TNX'\nEND");
        assertEquals("RA---TPN", cards.getStoredString("CTYPE1", 10));
        assertEquals("DEC--TPN", cards.getStoredString("CTYPE2", 10));
    }

    @Test
    void translatesMsxCarWrapsCrpix() {
        FitsCardList cards = wcs("CTYPE1  = 'RA---CAR'\n"
                + "CTYPE2  = 'DEC--CAR'\n"
                + "NAXIS1  =                  100\n"
                + "CRPIX1  =               1000.0\n"
                + "CDELT1  =                 -1.0\n"
                + "END");
        double crpix1 = cards.getStoredFloat("CRPIX1");
        assertTrue(Math.abs(crpix1) < 250.0, "CRPIX1 not wrapped: " + crpix1);
    }

    @Test
    void carlinSuppressesTheMsxCarWrap() {
        // car4.head has CRPIX1 = 211076 and a CD matrix; C takes the longitude CDELT from the
        // translation of the CD matrix and gates the wrap on !CarLin (fitschan.c:32473).
        String text = Fixtures.read("wcsconv/inputs/car4.head");
        FitsCardList wrapped = run(text, new FitsSpecTrans.TransAttrs(), new FitsSpecTrans.TransWarnings());
        assertNotEquals(211076.0, wrapped.getStoredFloat("CRPIX1"));
        FitsSpecTrans.TransAttrs carLin = new FitsSpecTrans.TransAttrs();
        carLin.carLin = true;
        FitsCardList kept = run(text, carLin, new FitsSpecTrans.TransWarnings());
        assertEquals(211076.0, kept.getStoredFloat("CRPIX1"));
    }

    @Test
    void translatesRestfreqToRestfrqWithGhzScale() {
        FitsCardList cards = wcs("RESTFREQ=                1.42 / Rest frequency in GHz\nEND");
        assertTrue(consumed(cards, "RESTFREQ"));
        assertTrue(Math.abs(cards.getStoredFloat("RESTFRQ") - 1.42e9) < 1.0);
    }

    @Test
    void translatesVeloLsrToVradPlusSpecsys() {
        FitsCardList cards = wcs("CTYPE3  = 'VELO-LSR'\nEND");
        assertEquals("VRAD    ", cards.getStoredString("CTYPE3", 10));
        assertEquals("LSRK", cards.getStoredString("SPECSYS", 10));
    }

    @Test
    void translatesLambdaToWave() {
        assertEquals("WAVE", wcs("CTYPE3  = 'LAMBDA  '\nEND").getStoredString("CTYPE3", 10));
    }

    @Test
    void translatesCunitCaseInsensitively() {
        // C compares the whole value without regard to case but with its trailing spaces
        // (Ustrcmp, fitschan.c:32597-32604), so only an unpadded value is translated.
        FitsCardList cards =
                wcs("CUNIT1  = 'HZ'\n" + "CUNIT2  = 'M/S'\n" + "CUNIT3  = 'KM/S'\n" + "CUNIT4  = 'HZ      '\n" + "END");
        assertEquals("Hz", cards.getStoredString("CUNIT1", 10));
        assertEquals("m/s", cards.getStoredString("CUNIT2", 10));
        assertEquals("km/s", cards.getStoredString("CUNIT3", 10));
        assertEquals("HZ      ", cards.getStoredString("CUNIT4", 10));
    }

    @Test
    void irafMiniWcsKeywordsStripped() {
        // C marks WAT%d_%d, LTM%d_%d, LTV%d, WSV%d_LEN and WSV%d_%d (fitschan.c:32618-32637), not MWCS.
        FitsCardList cards = wcs("WAT1_001= 'foo'\n"
                + "WAT2_001= 'bar'\n"
                + "MWCS1   =                   1\n"
                + "LTM1_1  =                  1.0\n"
                + "LTV1    =                  0.0\n"
                + "WSV1_LEN=                   3\n"
                + "END");
        List<String> names = cards.takeConsumedNames();
        for (String k : new String[] {"WAT1_001", "WAT2_001", "LTM1_1", "LTV1", "WSV1_LEN"}) {
            assertTrue(names.contains(k), k);
        }
        assertFalse(names.contains("MWCS1"));
    }

    // ------------------------------------------------------------------
    // The translations of FITS-PC and FITS-IRAF
    // ------------------------------------------------------------------

    @Test
    void renameKeywordMovesValueAndCommentToNewName() {
        // C writes RADESYS with the comment of the FitsChan's current card, the first card at the
        // start of a read (CardComm( this ), fitschan.c:31663), which here is RADECSYS itself.
        FitsCardList cards = pc("RADECSYS= 'FK5     '           / Reference frame\nEND");
        assertTrue(consumed(cards, "RADECSYS"));
        assertEquals("FK5     ", cards.getStoredString("RADESYS", 10));
        assertEquals("Reference frame", cards.find("RADESYS").comment);
    }

    @Test
    void renameKeywordNoOpWhenSourceAbsent() {
        FitsCardList cards = pc("END");
        assertNull(cards.find("RADECSYS"));
        assertNull(cards.find("RADESYS"));
    }

    @Test
    void renameKeywordReplacesTheDestinationWhenAlreadyPresent() {
        // Rust keeps RADESYS; C writes the RADECSYS value as RADESYS into the FitsChan of
        // translations, whose values replace those of the header (WcsToStore), so RADECSYS wins
        // (C probe p2 (a): the SkyFrame's System is FK4).
        FitsCardList cards =
                pc("RADECSYS= 'FK4     '           / Old\n" + "RADESYS = 'FK5     '           / New\n" + "END");
        assertTrue(consumed(cards, "RADECSYS"));
        assertEquals("FK4     ", cards.getStoredString("RADESYS", 10));
    }

    @Test
    void renameKeywordHandlesFloatValues() {
        FitsCardList cards = pc("LONGPOLE=                180.0 / Old name\nEND");
        assertEquals(180.0, cards.getStoredFloat("LONPOLE"));
        assertTrue(consumed(cards, "LONGPOLE"));
    }

    @Test
    void translatesRadecsysToRadesys() {
        FitsCardList cards = pc("RADECSYS= 'FK5     '           / Old-style frame\nEND");
        assertTrue(consumed(cards, "RADECSYS"));
        assertEquals("FK5     ", cards.getStoredString("RADESYS", 10));
    }

    @Test
    void radecsysReplacesRadesysWhenBothPresent() {
        // Rust's keeps_radesys_when_both_present; C gives the RADECSYS value (C probe p2 (a)).
        FitsCardList cards = pc("RADECSYS= 'FK4     '\nRADESYS = 'FK5     '\nEND");
        assertEquals("FK4     ", cards.getStoredString("RADESYS", 10));
    }

    @Test
    void translatesLongpoleToLonpole() {
        FitsCardList cards = pc("LONGPOLE=                180.0 / Old name\nEND");
        assertTrue(consumed(cards, "LONGPOLE"));
        assertEquals(180.0, cards.getStoredFloat("LONPOLE"));
    }

    @Test
    void translatesCdjjjiiiToPcWithUnitCdeltForFitsIraf() {
        FitsCardList cards = iraf("CD001001=                 -2.0\n"
                + "CD001002=                  0.0\n"
                + "CD002001=                  0.0\n"
                + "CD002002=                  3.0\n"
                + "END");
        assertTrue(consumed(cards, "CD001001"));
        assertEquals(-2.0, cards.getStoredFloat("PC1_1"));
        assertEquals(3.0, cards.getStoredFloat("PC2_2"));
        // CDELT is 1.0 for every row that had a CDjjjiii.
        assertEquals(1.0, cards.getStoredFloat("CDELT1"));
        assertEquals(1.0, cards.getStoredFloat("CDELT2"));
    }

    @Test
    void cdjjjiiiTranslatedAndConsumedUnderFitsIraf() {
        FitsCardList cards = iraf("CD001001=                  1.0\nCD002002=                  1.0\nEND");
        List<String> names = cards.takeConsumedNames();
        assertTrue(names.contains("CD001001"));
        assertTrue(names.contains("CD002002"));
        assertEquals(1.0, cards.getStoredFloat("PC1_1"));
        assertEquals(1.0, cards.getStoredFloat("PC2_2"));
    }

    @Test
    void translatesProjpToPvOnLatitudeAxis() {
        // C reads PROJP with GetValue2, which marks the card used but does not delete it.
        FitsCardList cards = pc("CTYPE1  = 'RA---ZPN'\n"
                + "CTYPE2  = 'DEC--ZPN'\n"
                + "PROJP0  =                  0.0\n"
                + "PROJP1  =                  1.0\n"
                + "PROJP2  =                 -0.4\n"
                + "END");
        assertNotNull(cards.find("PROJP0"));
        assertNotNull(cards.find("PROJP1"));
        assertTrue(consumed(cards, "PROJP1"));
        assertEquals(0.0, cards.getStoredFloat("PV2_0"));
        assertEquals(1.0, cards.getStoredFloat("PV2_1"));
        assertEquals(-0.4, cards.getStoredFloat("PV2_2"));
    }

    @Test
    void projpUsedWhenPvSetIsIncomplete() {
        // PV1_1 and PV1_2 without PV1_0: the PV values are not trusted (fitschan.c:31929-31935).
        FitsCardList cards = pc("CTYPE1  = 'RA---ZPN'\n"
                + "CTYPE2  = 'DEC--ZPN'\n"
                + "PROJP0  =                  0.0\n"
                + "PV1_1   =                  1.0\n"
                + "PV1_2   =                 -0.4\n"
                + "END");
        assertEquals(0.0, cards.getStoredFloat("PV2_0"));
    }

    @Test
    void translatesCnxxxToAltLetterFormForFitsPc() {
        FitsCardList cards = pc("C1YPE1  = 'GLON-TAN'\n"
                + "C1YPE2  = 'GLAT-TAN'\n"
                + "C1VAL1  =              101.255\n"
                + "C1VAL2  =               16.177\n"
                + "C1PIX1  =                 50.5\n"
                + "C1PIX2  =                 50.5\n"
                + "C1ELT1  =                -0.01\n"
                + "C1ELT2  =                 0.01\n"
                + "END");
        List<String> names = cards.takeConsumedNames();
        assertTrue(names.contains("C1YPE1"));
        assertTrue(names.contains("C1ELT1"));
        assertEquals("GLON-TAN", cards.getStoredString("CTYPE1A", 10));
        assertEquals("GLAT-TAN", cards.getStoredString("CTYPE2A", 10));
        assertEquals(101.255, cards.getStoredFloat("CRVAL1A"));
        assertEquals(50.5, cards.getStoredFloat("CRPIX1A"));
        assertEquals(-0.01, cards.getStoredFloat("CDELT1A"));
        // The unit PC matrix, there being no PCjjjiii.
        assertEquals(1.0, cards.getStoredFloat("PC1_1A"));
        assertEquals(0.0, cards.getStoredFloat("PC1_2A"));
        assertEquals(1.0, cards.getStoredFloat("PC2_2A"));
    }

    @Test
    void cnxxxZeroCdeltFallsBackToCrvalOrOne() {
        // A zero CmELTi becomes 0.01 times CRVALiA, the translated C1VAL1 (fitschan.c:32063-32068).
        FitsCardList cards = pc("C1YPE1  = 'GLON-TAN'\n"
                + "C1VAL1  =                100.0\n"
                + "C1ELT1  =                  0.0\n"
                + "END");
        assertEquals(1.0, cards.getStoredFloat("CDELT1A"));
    }

    @Test
    void translatesClassSpectralCrvalAndSpecsys() {
        // C's ClassTrans: the spectral CRVAL is an offset from RESTFREQ, so 0 becomes 1e9; the
        // spectral axis is in the source's rest frame; VELO-LSR gives SSYSSRC LSRK, and ZSOURCE
        // is the redshift of the source velocity VELO-LSR less the reference channel's radio
        // velocity, which is zero at the incremented CRVAL.
        FitsCardList cards = FitsCardList.fromHeader("CTYPE1  = 'RA---GLS'\n"
                + "CTYPE2  = 'DEC--GLS'\n"
                + "CTYPE3  = 'FREQ    '\n"
                + "CRVAL1  =                  0.0\n"
                + "CRVAL2  =                  0.0\n"
                + "CRVAL3  =                  0.0\n"
                + "RESTFREQ=                1.0E9 / [Hz] Rest frequency\n"
                + "VELO-LSR=               1.0E4\n"
                + "END");
        FitsSpecTrans.specTransInplace(
                cards, FitsChan.Encoding.FITS_CLASS, new FitsSpecTrans.TransAttrs(), new FitsSpecTrans.TransWarnings());
        assertEquals(1.0e9, cards.getStoredFloat("CRVAL3"));
        assertEquals("SOURCE", cards.getString("SPECSYS"));
        assertEquals("LSRK", cards.getString("SSYSSRC"));
        double c = 299792458.0;
        assertEquals(c / (c - 1.0e4) - 1.0, cards.getStoredFloat("ZSOURCE"));
    }

    /** A FITS-CLASS header of three axes, whose spectral CRVAL3 is an offset from RESTFREQ. */
    private static final String CLASS_TRANS_HEADER = "NAXIS   =                    3\n"
            + "CTYPE1  = 'RA---GLS'\n"
            + "CTYPE2  = 'DEC--GLS'\n"
            + "CTYPE3  = 'FREQ    '\n"
            + "CRVAL1  =                  0.0\n"
            + "CRVAL2  =                  0.0\n"
            + "CRVAL3  =                  0.0\n"
            + "CRPIX1  =                  1.0\n"
            + "CRPIX2  =                  1.0\n"
            + "CRPIX3  =                  1.0\n"
            + "CDELT1  =                 -0.1\n"
            + "CDELT2  =                  0.1\n"
            + "CDELT3  =                1.0E6\n"
            + "RESTFREQ=                1.0E9 / [Hz] Rest frequency\n"
            + "VELO-LSR=               1.0E4\n"
            + "END";

    /** The RESTFREQ card of {@link #CLASS_TRANS_HEADER}. */
    private static final String CLASS_RESTFREQ = "RESTFREQ=                1.0E9 / [Hz] Rest frequency\n";

    /** The VELO-LSR card of {@link #CLASS_TRANS_HEADER}. */
    private static final String CLASS_VELO_LSR = "VELO-LSR=               1.0E4\n";

    // ------------------------------------------------------------------
    // C behaviour beyond the Rust tests
    // ------------------------------------------------------------------

    @Test
    void fitsClassReportsAMissingRestFrequency() {
        // C's ClassTrans reports AST__BDFTS when there is neither RESTFRQ nor RESTFREQ; the message
        // is C's, from a read of CLASS_TRANS_HEADER without RESTFREQ (C probe of the task report).
        AstException e = assertThrows(
                AstException.class,
                () -> under(FitsChan.Encoding.FITS_CLASS, CLASS_TRANS_HEADER.replace(CLASS_RESTFREQ, "")));
        assertEquals(AstException.AST__BDFTS, e.getStatus());
        assertTrue(
                e.getMessage().contains("astRead(FitsChan): Keyword RESTFREQ not found in CLASS FITS header."),
                e.getMessage());
    }

    @Test
    void fitsClassReportsASpectralAxisOtherThanFrequency() {
        // C's ClassTrans reports AST__BDFTS for a spectral CTYPE other than FREQ, quoting the value
        // with its trailing spaces (C probe).
        AstException e = assertThrows(
                AstException.class,
                () -> under(FitsChan.Encoding.FITS_CLASS, CLASS_TRANS_HEADER.replace("'FREQ    '", "'VRAD    '")));
        assertEquals(AstException.AST__BDFTS, e.getStatus());
        assertTrue(
                e.getMessage()
                        .contains("astRead(FitsChan): FITS-CLASS keyword CTYPE3 has value \"VRAD    \" - CLASS support"
                                + " in AST only includes \"FREQ\" axes."),
                e.getMessage());
    }

    @Test
    void fitsClassWithoutAVelocityKeywordAssumesLsrk() {
        // C's ClassTrans warns (badval) that it assumes LSRK with a reference velocity of zero,
        // before the scan for QV cards (C probe: the ASTWARN cards go in front of the first card).
        FitsSpecTrans.TransWarnings w = new FitsSpecTrans.TransWarnings();
        FitsCardList cards = FitsCardList.fromHeader(CLASS_TRANS_HEADER.replace(CLASS_VELO_LSR, ""));
        FitsSpecTrans.specTransInplace(cards, FitsChan.Encoding.FITS_CLASS, new FitsSpecTrans.TransAttrs(), w);
        assertEquals(1, w.entry.size());
        assertTrue(w.end.isEmpty());
        assertEquals("badval", w.entry.get(0).condition);
        assertEquals(
                "A FITS-CLASS header was identified (DELTAV and VLSR/VELO-xxx present) but no usable velocity"
                        + " reference keyword was found. Assuming LSRK.",
                w.entry.get(0).text);
        assertEquals("LSRK", cards.getString("SSYSSRC"));
        assertEquals(0.0, cards.getStoredFloat("ZSOURCE"));
    }

    @Test
    void fitsClassReadGivesCsSourceVelocity() {
        // The SpecFrame read from CLASS_TRANS_HEADER: C gives StdOfRest Source, RestFreq 1e9 Hz,
        // SourceVRF LSRK and SourceVel 10000.166782032104 m/s (C probe, astShow of the FrameSet).
        FitsChan fc = FitsChan.fromHeader(CLASS_TRANS_HEADER);
        fc.setEncoding("FITS-CLASS");
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        SpecFrame spec = (SpecFrame) fs.pickAxes(1, new int[] {3}, null);
        assertEquals("Source", spec.getC("StdOfRest"));
        assertEquals(1.0e9, spec.restFreqValue());
        assertEquals("LSRK", spec.getC("SourceVRF"));
        assertEquals(10000.166782032104, spec.sourceVelValue());
    }

    @Test
    void translatedCardsTakeTheCommentOfTheFirstCard() {
        // C gives the cards it translates from RADECSYS, LONGPOLE, PROJPm and CmXXXi the comment of
        // the current card of the FitsChan read (CardComm( this ), fitschan.c:31663-31673,
        // 31956-32034), which is the first card when a read starts.
        FitsCardList cards = pc("NAXIS   =                    2 / first card\n"
                + "LONGPOLE=                180.0 / Old name\n"
                + "C1VAL1  =                 10.0 / CRVAL1 of A\n"
                + "END");
        assertEquals("first card", cards.find("LONPOLE").comment);
        assertEquals("first card", cards.find("CRVAL1A").comment);
    }

    @Test
    void radecsysWinsOverRadesysInARead() {
        // C probe p2 (a): with both, the FITS-PC read's SkyFrame takes the RADECSYS system.
        FitsChan fc = FitsHeaders.chan(
                "NAXIS   = 2 / first card comment",
                "NAXIS1  = 100",
                "NAXIS2  = 100",
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "CRPIX1  = 50",
                "CRPIX2  = 50",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "RADECSYS= 'FK4'",
                "RADESYS = 'FK5'",
                "EQUINOX = 1950.0");
        fc.setEncoding("FITS-PC");
        assertEquals("FK4", FitsHeaders.readFrameSet(fc).getC("System"));
    }

    @Test
    void projpParametersReachTheProjectionOnlyUnderPcAndIraf() {
        // C probe p2 (c): a ZPN projection whose parameters are PROJPm. Under FITS-PC and FITS-IRAF
        // they become PV2_m; under FITS-WCS they are only read, and the projection has none.
        String[] header = {
            "NAXIS   = 2",
            "NAXIS1  = 100",
            "NAXIS2  = 100",
            "CTYPE1  = 'RA---ZPN'",
            "CTYPE2  = 'DEC--ZPN'",
            "CRPIX1  = 50",
            "CRPIX2  = 50",
            "CRVAL1  = 10",
            "CRVAL2  = 80",
            "CDELT1  = -0.01",
            "CDELT2  = 0.01",
            "PROJP1  = 1.0",
            "PROJP3  = 0.5"
        };
        for (String enc : new String[] {"FITS-PC", "FITS-IRAF"}) {
            FitsChan fc = FitsHeaders.chan(header);
            fc.setEncoding(enc);
            double[] out = FitsHeaders.tran(FitsHeaders.readFrameSet(fc), new double[] {10.0, 90.0}, true);
            assertEquals(0.21636900620530422, out[0], 1e-15, enc);
            assertEquals(1.4031004897573576, out[1], 1e-15, enc);
        }
        FitsChan fc = FitsHeaders.chan(header);
        fc.setEncoding("FITS-WCS");
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        assertThrows(AstException.class, () -> FitsHeaders.tran(fs, new double[] {10.0, 90.0}, true));
    }

    @Test
    void radecsysAndLongpoleAreConsumedUnderFitsWcs() {
        // C reads both under every encoding, and writes RADESYS and LONPOLE only for FITS-PC and
        // FITS-IRAF (fitschan.c:31659-31675).
        FitsCardList cards = wcs("RADECSYS= 'FK5'\nLONGPOLE=                180.0\nEND");
        List<String> names = cards.takeConsumedNames();
        assertTrue(names.contains("RADECSYS"));
        assertTrue(names.contains("LONGPOLE"));
        assertNull(cards.find("RADESYS"));
        assertNull(cards.find("LONPOLE"));
    }

    @Test
    void theNamesOfFitsPcReplaceTheStandardOnes() {
        FitsCardList cards = pc("C1VAL1  = 30.0\nCRVAL1A = 100.0\nLONPOLE = 180.0\nLONGPOLE= 170.0\nEND");
        assertEquals(30.0, cards.getStoredFloat("CRVAL1A"));
        assertEquals(170.0, cards.getStoredFloat("LONPOLE"));
    }

    @Test
    void everyDescriptionOfAFitsPcHeaderHasItsMatrix() {
        FitsCardList cards = pc("CDELT1  = -0.1\nCDELT2  = 0.1\n"
                + "PC001001= 0.8\nPC001002= -0.6\nPC002001= 0.6\nPC002002= 0.8\n"
                + "C2ELT1  = -0.2\nC2ELT2  = 0.2\nC3ELT1  = -0.3\nC3ELT2  = 0.3\nEND");
        for (String s : new String[] {"", "A", "B"}) {
            assertEquals(0.8, cards.getStoredFloat("PC1_1" + s));
            assertEquals(-0.6, cards.getStoredFloat("PC1_2" + s));
            assertEquals(0.6, cards.getStoredFloat("PC2_1" + s));
            assertEquals(0.8, cards.getStoredFloat("PC2_2" + s));
        }
        // The first number in use is that of version A.
        assertEquals(-0.2, cards.getStoredFloat("CDELT1A"));
        assertEquals(-0.3, cards.getStoredFloat("CDELT1B"));
    }

    @Test
    void aFitsPcDescriptionNeedsTheScaleOfEveryAxis() {
        AstException e = assertThrows(AstException.class, () -> pc("C1ELT2  = 0.2\nEND"));
        assertEquals(AstException.AST__BDFTS, e.getStatus());
    }

    @Test
    void cdMatrixSizeIsTheHighestColumnIndex() {
        // astKeyFields( this, "CD%d_%d", 1, &naxis, ... ) (fitschan.c:31767) returns one field, and
        // C's Match stores the fields from the last (fitschan.c:22790), so naxis is the highest
        // column index: a matrix with one column is a 1x1 matrix.
        FitsCardList cards = wcs("CD1_1   =                  2.0\nCD2_1   =                  1.0\nEND");
        assertEquals(2.0, cards.getStoredFloat("CDELT1"));
        assertEquals(1.0, cards.getStoredFloat("PC1_1"));
        assertNull(cards.find("CDELT2"));
        assertNull(cards.find("PC2_1"));
        assertFalse(consumed(cards, "CD2_1"));
    }

    @Test
    void crotaIsTranslatedOnlyForThePrimaryDescription() {
        // fitschan.c:31862 requires s == ' '; the alternate CROTA is still read.
        FitsCardList cards = wcs("CTYPE1A = 'RA---TAN'\n"
                + "CTYPE2A = 'DEC--TAN'\n"
                + "CDELT1A =                 -1.0\n"
                + "CDELT2A =                  1.0\n"
                + "CROTA2A =                 30.0\n"
                + "END");
        assertNull(cards.find("PC1_1A"));
        assertTrue(consumed(cards, "CROTA2A"));
    }

    @Test
    void crotaNeedsCdeltOnBothCelestialAxes() {
        // The CDELT values are read with report set (fitschan.c:31870-31875).
        AstException e = assertThrows(
                AstException.class,
                () -> wcs("CTYPE1  = 'RA---TAN'\n"
                        + "CTYPE2  = 'DEC--TAN'\n"
                        + "CDELT1  =                 -1.0\n"
                        + "CROTA2  =                 30.0\n"
                        + "END"));
        assertEquals(AstException.AST__BDFTS, e.getStatus());
        assertTrue(e.getMessage().startsWith("astRead(FitsChan): Unable to find a value for FITS keyword \"CDELT2\"."));
    }

    @Test
    void cmeltIsTranslatedUnderEveryEncoding() {
        // The CmELTi block writes CDELTis and PCj_is with no encoding test (fitschan.c:32042-32098),
        // while CmVALi is only read (fitschan.c:31962-31980).
        FitsCardList cards = wcs("C1VAL1  =                 10.0\n"
                + "C1ELT1  =                  2.0\n"
                + "C1ELT2  =                  3.0\n"
                + "END");
        assertEquals(2.0, cards.getStoredFloat("CDELT1A"));
        assertEquals(3.0, cards.getStoredFloat("CDELT2A"));
        assertEquals(1.0, cards.getStoredFloat("PC1_1A"));
        assertEquals(0.0, cards.getStoredFloat("PC1_2A"));
        assertNull(cards.find("CRVAL1A"));
        assertTrue(consumed(cards, "C1VAL1"));
    }

    @Test
    void zeroPolyTanCoefficientsWarnAndAreDeleted() {
        // GetUsedPolyTan (fitschan.c:14104): every latitude PVi_m is zero, so a warning is raised,
        // the PV cards are deleted and the projection stays TAN.
        FitsSpecTrans.TransWarnings w = new FitsSpecTrans.TransWarnings();
        FitsCardList cards = run(
                "CTYPE1  = 'RA---TAN'\n"
                        + "CTYPE2  = 'DEC--TAN'\n"
                        + "PV2_1   =                  0.0\n"
                        + "PV2_2   =                  0.0\n"
                        + "END",
                new FitsSpecTrans.TransAttrs(),
                w);
        assertEquals("RA---TAN", cards.getStoredString("CTYPE1", 10));
        assertNull(cards.find("PV2_1"));
        assertNull(cards.find("PV2_2"));
        assertTrue(w.entry.isEmpty());
        assertEquals(1, w.end.size());
        assertEquals("badpv", w.end.get(0).condition);
    }

    @Test
    void strictTurnsATranslationWarningIntoAnError() {
        FitsCardList cards = FitsCardList.fromHeader(
                "CTYPE1  = 'RA---TAN'\n" + "CTYPE2  = 'DEC--TAN'\n" + "PV2_1   =                  0.0\n" + "END");
        AstException e = assertThrows(
                AstException.class,
                () -> FitsSpecTrans.specTrans(
                        cards,
                        FitsChan.Encoding.FITS_WCS,
                        new FitsSpecTrans.TransAttrs(),
                        new FitsSpecTrans.TransWarnings(),
                        FitsWarnings.strict("BadPV", "astRead")));
        assertEquals(AstException.AST__BADIN, e.getStatus());
    }

    @Test
    void specTransLeavesTheSuppliedCardsAndRecordsWhatItWrites() {
        FitsCardList cards = FitsCardList.fromHeader("CTYPE1  = 'RA---TPV'\nCTYPE2  = 'DEC--TPV'\nEND");
        FitsCardList trans = FitsSpecTrans.specTrans(
                cards,
                FitsChan.Encoding.FITS_WCS,
                new FitsSpecTrans.TransAttrs(),
                new FitsSpecTrans.TransWarnings(),
                new FitsWarnings());
        assertEquals("RA---TPV", cards.getStoredString("CTYPE1", 10));
        assertEquals("RA---TPN", trans.getStoredString("CTYPE1", 10));
        List<String> written = trans.takeWrittenNames();
        assertTrue(written.contains("CTYPE1"));
        assertTrue(written.contains("CTYPE2"));
    }

    @Test
    void tnxSurfaceThatIsNotATpnIsWarnedOf() {
        // A legendre surface (type 2) cannot be a TPN (fitschan.c WATCoeffs), so the tnx warning
        // is raised at end-of-file (fitschan.c:32460).
        FitsSpecTrans.TransWarnings w = new FitsSpecTrans.TransWarnings();
        run(
                "CTYPE1  = 'RA---TNX'\n"
                        + "CTYPE2  = 'DEC--TNX'\n"
                        + "WAT1_001= 'wtype=tnx axtype=ra lngcor = \"2 2 2 2 0 1 0 1 0 0 0\"'\n"
                        + "END",
                new FitsSpecTrans.TransAttrs(),
                w);
        assertEquals(1, w.end.size());
        assertEquals("tnx", w.end.get(0).condition);
    }

    @Test
    void watCoeffsOfASimplePolynomial() {
        // Surface type 3, order 2, half cross-terms: the coefficients of 1, xi and eta, with the
        // linear term on the longitude axis increased by one (fitschan.c WATCoeffs).
        FitsSpecTrans.WatCoeffs c = FitsSpecTrans.watCoeffs("lngcor = \"3 2 2 2 0 0 0 0 0.1 0.2 0.3\"", 0);
        assertTrue(c.ok);
        assertArrayEquals(new int[] {0, 1, 2}, c.m);
        assertArrayEquals(new double[] {0.1, 1.2, 0.3}, c.value);
        FitsSpecTrans.WatCoeffs none = FitsSpecTrans.watCoeffs("wtype=tnx", 0);
        assertTrue(none.ok);
        assertEquals(0, none.m.length);
    }

    @Test
    void watCoeffsWithAWordThatIsNotANumberIsAnError() {
        AstException e = assertThrows(AstException.class, () -> FitsSpecTrans.watCoeffs("lngcor = \"3 2 2 abc\"", 0));
        assertEquals(AstException.AST__BDFTS, e.getStatus());
    }

    @Test
    void concatWatJoinsTheCardsOfAnAxisInOrder() {
        FitsCardList cards = FitsCardList.fromHeader("WAT1_001= 'abc '\nWAT1_002= 'def'\nWAT2_001= 'xyz'\nEND");
        assertEquals("abc def", FitsSpecTrans.concatWat(cards, 1));
        assertEquals("xyz", FitsSpecTrans.concatWat(cards, 2));
        assertEquals("", FitsSpecTrans.concatWat(cards, 3));
    }
}
