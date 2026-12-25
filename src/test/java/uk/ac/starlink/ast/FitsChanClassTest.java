package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Translation of Rust {@code tests/test_fitschan_class.rs}: the celestial projection of FrameSets
 * read from FITS-CLASS headers. The expected projections are those C gives reading the same
 * headers ({@code astGetC} of Projection on the SkyFrame {@code astFindFrame} finds in the current
 * Frame).
 */
class FitsChanClassTest {

    /**
     * A FITS-CLASS header whose celestial CTYPEs have no projection code; DELTAV and a VELO-xxx
     * keyword make the encoding guessed FITS-CLASS.
     */
    private static final String CLASS_BLANK_PROJECTION = String.join(
            "\n",
            "SIMPLE  =                    T",
            "BITPIX  =                  -32",
            "NAXIS   =                    3",
            "NAXIS1  =                 1024",
            "NAXIS2  =                    1",
            "NAXIS3  =                    1",
            "CTYPE1  = 'FREQ    '",
            "CTYPE2  = 'RA--    '",
            "CTYPE3  = 'DEC-    '",
            "CRVAL1  =                  0.0",
            "CRVAL2  =               40.738",
            "CRVAL3  =               62.933",
            "CRPIX1  =              512.500",
            "CRPIX2  =                  0.5",
            "CRPIX3  =                  0.5",
            "CDELT1  =              39062.5",
            "CDELT2  =              -0.0100",
            "CDELT3  =               0.0100",
            "EQUINOX =               2000.0",
            "RADESYS = 'FK5     '",
            "RESTFREQ=       1.102013543E11",
            "VELO-OBS=               2500.0",
            "DELTAV  =             -106.266",
            "");

    /** Galactic celestial axes with an explicit {@code -GLS} projection code. */
    private static final String EXPLICIT_GLS = String.join(
            "\n",
            "NAXIS   =                    2",
            "NAXIS1  =                  100",
            "NAXIS2  =                  100",
            "CTYPE1  = 'GLON-GLS'",
            "CTYPE2  = 'GLAT-GLS'",
            "CRVAL1  =                 10.0",
            "CRVAL2  =                 20.0",
            "CRPIX1  =                 50.5",
            "CRPIX2  =                 50.5",
            "CDELT1  =                -0.01",
            "CDELT2  =                 0.01",
            "");

    /** The Projection of the SkyFrame in the current Frame of the FrameSet {@code header} reads as. */
    private static String projection(String header) {
        FrameSet fs = FitsHeaders.readFrameSet(FitsChan.fromHeader(header));
        Frame cur = fs.getFrame(FrameSet.AST__CURRENT);
        SkyFrame template = new SkyFrame();
        template.setMaxAxes(100);
        FrameSet found = cur.findFrame(template, "");
        assertNotNull(found, "a SkyFrame in the current Frame");
        return found.getC("Projection");
    }

    @Test
    void blankClassProjectionBecomesSfl() {
        // C's ClassTrans gives a blank projection code -GLS, which SpecTrans translates to -SFL.
        assertEquals("Sanson-Flamsteed", projection(CLASS_BLANK_PROJECTION));
    }

    @Test
    void explicitGlsProjectionBecomesSfl() {
        assertEquals("Sanson-Flamsteed", projection(EXPLICIT_GLS));
    }

    /** The header of a FITS-CLASS spectrum of a source at 2500 km/s, from C's {@code testclassref}. */
    private static final String[] CLASS_SPECTRUM = {
        "NAXIS   = 3",
        "NAXIS1  = 921",
        "NAXIS2  = 1",
        "NAXIS3  = 1",
        "CTYPE1  = 'FREQ'",
        "CRVAL1  = 0.0",
        "CDELT1  = 39062.5",
        "CRPIX1  = 578.812988281",
        "CTYPE2  = 'RA---GLS'",
        "CRVAL2  = 315.384333333",
        "CDELT2  = 0.00835555750817",
        "CRPIX2  = 0.0",
        "CTYPE3  = 'DEC--GLS'",
        "CRVAL3  = 68.174875",
        "CDELT3  = 0.00505729609368",
        "CRPIX3  = 0.0",
        "RADESYS = 'FK5'",
        "EQUINOX = 2000.0",
        "RESTFREQ= 110201354300.0",
        "VELO-LSR= 2500.0",
        "VLSR    = 2500.0",
        "SPECSYS = 'LSRK'",
        "DELTAV  = -106.265872717",
        "DATE-OBS= '2009-09-07T18:47:46.352'"
    };

    /** {@link #CLASS_SPECTRUM} with the cards of {@code changes} in place of those with the same keyword. */
    private static FitsChan spectrum(String... changes) {
        FitsChan fc = new FitsChan();
        for (String card : CLASS_SPECTRUM) {
            String put = card;
            for (String change : changes) {
                if (change.startsWith(card.substring(0, 8))) {
                    put = change;
                }
            }
            fc.putFits(put, false);
        }
        fc.clear("Card");
        return fc;
    }

    /**
     * Headers from which the velocity of the source cannot be found, from C's {@code testclassref}. The
     * first has a reference channel at a frequency close to zero, as AST V9.6.0 may write.
     */
    @Test
    void theSourceVelocityIsUndefinedInAMeaninglessHeader() {
        String[][] changes = {
            {
                "CRPIX1  = -2820642.0",
                "CRVAL1  = -110201347656.25",
                "VELO-LSR= 299792440.06560808",
                "VLSR    = 299792440.06560808",
                "DELTAV  = -106.390605032444"
            },
            {"RESTFREQ= 0.0", "CRVAL1  = 1.0E6"},
            {"VELO-LSR= 299792458.0"}
        };
        for (String[] change : changes) {
            FrameSet fs = FitsHeaders.readFrameSet(spectrum(change));
            assertFalse(fs.test("SourceVel(1)"), change[0]);
        }
    }

    /**
     * A source whose velocity cannot be found is taken to be at rest in the standard of rest that the CLASS
     * keyword names, and a FITS-WCS header says so too, from C's {@code testclassref}.
     */
    @Test
    void theRestFrameOfASourceWithNoVelocityIsWritten() {
        FrameSet fs = FitsHeaders.readFrameSet(spectrum("VELO-LSR= 299792458.0"));
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        assertEquals(1, fc.write(fs));
        fc.clear("Card");
        FrameSet fs2 = FitsHeaders.readFrameSet(fc);
        assertEquals(0.0, fs2.getD("SourceVel(1)"));
        assertEquals("LSRK", fs2.getC("SourceVRF(1)"));
    }

    /**
     * Every CLASS velocity keyword is used by a read, whichever of them gives the velocity, since they all
     * describe the same axis. A header that kept one would still be taken to be FITS-CLASS after its
     * description had been replaced by one in another encoding.
     */
    @Test
    void aReadUsesEveryVelocityKeyword() {
        FitsChan fc = spectrum();
        FitsHeaders.readFrameSet(fc);
        List<String> left = FitsHeaders.keywords(fc);
        for (String keyword : new String[] {"DELTAV", "VLSR", "VELO-LSR"}) {
            assertFalse(left.contains(keyword), keyword + " is among " + left);
        }
    }

    /**
     * Headers with different numbers and orders of axes, translated from C's {@code testclassaxes}. CRVAL
     * is an offset from the rest frequency if there is a frequency axis, wherever it is.
     */
    @Test
    void theFrequencyAxisIsFoundWhereverItIs() {
        String[][] ctypes = {
            {"FREQ"},
            {"VELO"},
            {"FREQ", "STOKES"},
            {"STOKES", "FREQ"},
            {"FREQ", "RA---GLS", "DEC--GLS"},
            {"RA---GLS", "FREQ", "DEC--GLS"},
            {"RA---GLS", "DEC--GLS", "FREQ"},
            {"FREQ", "RA---GLS", "DEC--GLS", "STOKES"},
            {"STOKES", "FREQ", "RA---GLS", "DEC--GLS"},
            {"RA---GLS", "DEC--GLS", "STOKES", "FREQ"},
            {"VELO", "RA---GLS", "DEC--GLS"}
        };
        List<Executable> checks = new ArrayList<>();
        for (String[] ctype : ctypes) {
            checks.add(() -> checkFrequencyAxis(ctype));
        }
        assertAll(checks);
    }

    private static void checkFrequencyAxis(String... ctype) {
        String test = "axes " + String.join(" ", ctype);
        FitsChan fc = new FitsChan();
        double[] in = new double[ctype.length];
        int spec = -1;
        boolean freq = false;
        for (int i = 0; i < ctype.length; i++) {
            boolean spectral = "FREQ".equals(ctype[i]) || "VELO".equals(ctype[i]);
            if (spectral) {
                spec = i;
                freq = "FREQ".equals(ctype[i]);
            }
            in[i] = spectral ? 512.5 : 1.0;
            int axis = i + 1;
            fc.putFits("CTYPE" + axis + "  = '" + ctype[i] + "'", false);
            fc.putFits("CRPIX" + axis + "  = " + in[i], false);
            fc.putFits("CRVAL" + axis + "  = " + (spectral ? "1000000.0" : "10.0"), false);
            fc.putFits("CDELT" + axis + "  = 1.0", false);
        }
        fc.putFits("RESTFREQ= 110201354300.0", false);
        fc.putFits("VELO-LSR= 2500.0", false);
        fc.putFits("DELTAV  = -0.0027204", false);
        fc.clear("Card");
        assertEquals("FITS-CLASS", fc.getEncoding(), test);
        if (!freq && ctype.length > 1) {
            AstException e = assertThrows(AstException.class, fc::read, test);
            assertEquals(AstException.AST__BDFTS, e.getStatus(), test);
            return;
        }
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        assertEquals(ctype.length, fs.getNin(), test);

        // The source velocity can only be found from a frequency.
        double value = 1.0E6;
        double vel = 0.0;
        if (freq) {
            value += 110201354300.0;
            vel = 299792.458 * (1.0 - (1.0 - 2.5 / 299792.458) * 110201354300.0 / value);
        }
        String attr = "SourceVel(" + (spec + 1) + ")";
        assertEquals(value, FitsHeaders.tran(fs, in, true)[spec], 1.0E-3, test);
        assertEquals(freq, fs.test(attr), test);
        assertEquals(vel, fs.getD(attr), 1.0E-3, test);
    }

    /**
     * A FITS-CLASS spectrum of a source with a large velocity, read and then written to the same
     * FitsChan, from C's {@code testclassref}. The reference channel must stay near the spectrum. A
     * header with another encoding must not keep any FITS-CLASS keywords.
     */
    @Test
    void aFitsWcsHeaderWrittenOverAClassHeaderIsTheSame() {
        assertEquals("FITS-WCS", checkWrittenOver("FITS-WCS"));
    }

    /** As {@link #aFitsWcsHeaderWrittenOverAClassHeaderIsTheSame}, writing FITS-CLASS. */
    @Test
    void aClassHeaderWrittenOverItselfIsTheSame() {
        assertEquals("FITS-CLASS", checkWrittenOver("FITS-CLASS"));
    }

    /** Checks the header written over a FITS-CLASS header in {@code encoding}; the encoding it is read as. */
    private static String checkWrittenOver(String encoding) {
        FitsChan fc = spectrum();
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        fc.setEncoding(encoding);
        assertEquals(1, fc.write(fs), encoding);
        fc.clear("Card");
        assertEquals(578.8, fc.getFitsF("CRPIX1"), 1.0, encoding);
        fc.clear("Card,Encoding");
        String found = fc.getEncoding();
        FrameSet fs2 = FitsHeaders.readFrameSet(fc);
        double[] in = {1.0, 1.0, 1.0};
        double[] out = FitsHeaders.tran(fs, in, true);
        double[] out2 = FitsHeaders.tran(fs2, in, true);
        assertEquals(out[0], out2[0], 1.0E-12 * out[0], encoding);
        assertEquals(out[1], out2[1], 1.0E-11, encoding);
        assertEquals(out[2], out2[2], 1.0E-11, encoding);
        assertEquals(fs.getD("SourceVel(1)"), fs2.getD("SourceVel(1)"), 1.0E-9, encoding);
        return found;
    }
}
