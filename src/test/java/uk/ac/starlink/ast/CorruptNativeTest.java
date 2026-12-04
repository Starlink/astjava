package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Native dumps from the C test fixtures with one value made corrupt: a count or an index that the
 * rest of the dump does not support, or a number no {@code int} holds. Each read raises an {@link
 * AstException} with a status, never another exception, either when it is read or later when the
 * Object is used.
 *
 * <p>The status and messages are C's (checked against the pinned C library).
 */
class CorruptNativeTest {

    /**
     * The fixture at {@code rel} with line {@code lineNo} (from 1), which must name {@code key},
     * given the value {@code value}.
     */
    private static String corrupt(String rel, int lineNo, String key, String value) {
        List<String> lines = CValues.lines(Fixtures.read(rel));
        String line = lines.get(lineNo - 1);
        assertTrue(line.trim().startsWith(key + " ="), rel + " line " + lineNo + " is " + line);
        lines.set(lineNo - 1, line.substring(0, line.indexOf('=') + 1) + " " + value);
        return String.join("\n", lines) + "\n";
    }

    /** The error of reading {@code text} and using what is read, which must be an AstException. */
    // Any exception other than an AstException is caught to report its type, as one C cannot raise.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static AstException readError(String text) {
        try {
            AstObject obj = ChannelText.reader(text).read();
            use(obj);
        } catch (AstException e) {
            return e;
        } catch (IOException | RuntimeException e) {
            throw new AssertionError("the read threw " + e.getClass().getName() + ", which C cannot", e);
        }
        return fail("the corrupt dump was read and used without an error");
    }

    /** Transforms a point through {@code obj}, if it is a Mapping, and writes it. */
    private static void use(AstObject obj) {
        if (obj instanceof Mapping) {
            Mapping map = (Mapping) obj;
            int nin = map.getNin();
            double[][] in = new double[nin][1];
            for (int i = 0; i < nin; i++) {
                in[i][0] = 0.1 * (i + 1);
            }
            map.tranP(1, nin, in, true, map.getNout());
        }
        ChannelText.dump(obj);
    }

    /** Checks that {@code e} has {@code status} and C's whole ordered list of {@code messages}. */
    private static void assertC(AstException e, int status, String... messages) {
        assertEquals(status, e.getStatus(), e.getMessage());
        assertEquals(String.join("\n", messages), e.getMsgText());
    }

    private static void assertBadIn(AstException e, String message) {
        assertEquals(AstException.AST__BADIN, e.getStatus(), e.getMessage());
        assertTrue(e.getMsgText().contains(message), e.getMsgText());
    }

    @Test
    void aFrameCountBelowTheCurrentFrame() {
        AstException e = readError(corrupt("wcsconv/framesets/date-z-head.ast", 15, "Nframe", "1"));
        assertC(
                e,
                AstException.AST__FRSIN,
                "astLoadFrameSet(FrameSet): Invalid or corrupt FrameSet read from the dump - a Frame, node, variants"
                        + " or Base/Current index is out of range.",
                "Error while reading a FrameSet from a Channel.");
    }

    @Test
    void aSystemInTheFramePartOfAFrameSet() {
        // The line is the commented System of the FrameSet's Frame part, made active, which is
        // looked up in a current Frame that has not yet been read.
        String text = corrupt("wcsconv/framesets/pc-sparse-head.ast", 8, "#   System", "\"FK5\"")
                .replace("#   System = \"FK5\"", "    System = \"FK5\"");
        AstException e = readError(text);
        assertC(
                e,
                AstException.AST__ATTIN,
                "astGetFrame(FrameSet): Invalid or corrupt FrameSet - the Current Frame index (0) is outside the range"
                        + " 1 to 0.",
                "astRead(Channel): Invalid System description \"FK5\".",
                "Error while reading a FrameSet from a Channel.");
    }

    @Test
    void anAxisPermutationOutOfRange() {
        AstException e = readError(corrupt("serialisation/degen1.ast", 112, "Axp2", "-1"));
        assertC(
                e,
                AstException.AST__PRMIN,
                "astLoadCmpFrame(CmpFrame): Invalid axis permutation array.",
                "Each axis index should lie in the range 1 to 3 and should occur only once.",
                "Failed to read the \"frm4\" Object value.",
                "Error while reading a FrameSet from a Channel.");
    }

    @Test
    void aBaseFrameIndexNoIntHolds() {
        AstException e = readError(corrupt("wcsconv/framesets/dss-fits-dss.ast", 16, "Base", "99999999999"));
        assertBadIn(e, "astRead(Channel): The value \"base = 99999999999\" cannot be read as an integer.");
    }

    @Test
    void aFrameOnNodeZero() {
        AstException e = readError(corrupt("wcsconv/framesets/timj-ast.ast", 21, "Nod3", "0"));
        assertC(
                e,
                AstException.AST__FRSIN,
                "astLoadFrameSet(FrameSet): Invalid or corrupt FrameSet read from the dump - a Frame, node, variants"
                        + " or Base/Current index is out of range.",
                "Error while reading a FrameSet from a Channel.");
    }

    @Test
    void aSphMapWithOneInput() {
        AstException e = readError(corrupt("wcsconv/framesets/ecliptic-tan-head.ast", 98, "Nin", "1"));
        assertC(
                e,
                AstException.AST__LDERR,
                "astLoad(SphMap): Invalid numbers of inputs (1) and outputs (2) read for a SphMap - there should be 3"
                        + " and 2.",
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a FrameSet from a Channel.");
    }

    @Test
    void aPolyMapPowerNoIntHolds() {
        AstException e = readError(corrupt("wcsconv/framesets/lsst-ast.ast", 197, "PF27", "-2147483649"));
        assertBadIn(e, "astRead(Channel): The value \"pf27 = -2147483649\" cannot be read as an integer.");
    }

    @Test
    void aSkyFrameWithOneAxis() {
        AstException e = readError(corrupt("wcsconv/framesets/projp-pv0only-head.ast", 40, "Naxes", "1"));
        assertC(
                e,
                AstException.AST__LDERR,
                "astLoad(SkyFrame): The SkyFrame read has 1 axes, but a SkyFrame must have 2.",
                "Failed to read the \"frm2\" Object value.",
                "Error while reading a FrameSet from a Channel.");
    }

    @Test
    void anAxisCountNoIntHolds() {
        AstException e = readError(corrupt("wcsconv/framesets/timeplot-head.ast", 14, "Naxes", "99999999999"));
        assertBadIn(e, "astRead(Channel): The value \"naxes = 99999999999\" cannot be read as an integer.");
    }

    @Test
    void aMatrixMapInputCountNoIntHolds() {
        AstException e = readError(corrupt("wcsconv/framesets/skyref-alt-head.ast", 146, "Nin", "99999999999"));
        assertBadIn(e, "astRead(Channel): The value \"nin = 99999999999\" cannot be read as an integer.");
    }

    @Test
    void aFrameCountThatIsNotANumberInAFitsChan() {
        List<String> lines = CValues.lines(Fixtures.read("wcsconv/inputs/polco.head"));
        assertTrue(lines.get(5).startsWith("NFRAME_A="), lines.get(5));
        lines.set(5, "NFRAME_A= 'abc'");
        FitsChan fc = FitsHeaders.chanFromLines(String.join("\n", lines));
        AstException e = assertInstanceOf(AstException.class, readFitsError(fc));
        // As C reports it (checked against the pinned C library).
        assertBadIn(e, "astRead(FitsChan): The value \"nframe = abc\" cannot be read as an integer.");
        assertTrue(e.getMsgText().endsWith("Error while reading a FrameSet from a FitsChan."), e.getMsgText());
    }

    /**
     * A loader names the class of the Channel reading it in its errors, as C's names {@code
     * astGetClass(channel)}. Each Object is written to a NATIVE FitsChan, the first card of the
     * named item is given a value the loader does not know, and the read's messages are those a
     * scratch C program doing the same at {@code 51123135} gave.
     */
    @Test
    void aLoaderErrorNamesTheClassOfTheChannel() {
        SlaMap sla = new SlaMap();
        sla.add("GALEQ", new double[0]);
        FitsChan inner = new FitsChan();
        inner.setEncoding("FITS-WCS");
        inner.putFits("NAXIS   = 2", false);
        Object[][] cases = {
            {frameWith("System=Cartesian"), "SYSTEM_A", "Invalid System description \"BOGUS\".", "Frame"},
            {dsbWith("SideBand=LSB"), "SIDEBN_A", "Invalid SideBand description \"BOGUS\".", "DSBSpecFrame"},
            {
                new MatrixMap(2, 2, new double[] {1.0, 2.0}),
                "FORM_A",
                "Illegal value 'BOGUS' supplied for the MatrixMap component 'Form'.",
                "MatrixMap"
            },
            {timeMapOf("MJDTOJD"), "TIME1_A", "Invalid time conversion type \"BOGUS\" in TimeMap data.", "TimeMap"},
            {sla, "SLA1_A", "Invalid SLALIB sky conversion type \"BOGUS\" in SlaMap data.", "SlaMap"},
            {specMapOf("FRTOVL"), "SPEC1_A", "Invalid spectral conversion type \"BOGUS\" in SpecMap data.", "SpecMap"},
            {timeFrameWith("TimeScale=TAI"), "TMSCL_A", "Invalid time scale description \"BOGUS\".", "TimeFrame"},
            {specFrameWith("StdOfRest=LSRK"), "SOR_A", "Invalid standard of rest description \"BOGUS\".", "SpecFrame"},
            {inner, "ENCOD_A", "Illegal value 'BOGUS' supplied for the FitsChan component 'Encod'.", "FitsChan"},
            {inner, "TY1_A", "Illegal value 'BOGUS' supplied for a FitsChan keyword data type.", "FitsChan"}
        };
        for (Object[] c : cases) {
            FitsChan fc = new FitsChan();
            fc.setEncoding("NATIVE");
            fc.write((AstObject) c[0]);
            fc.clear("Card");
            assertNotNull(fc.findFits((String) c[1], false), (String) c[1]);
            fc.setFits((String) c[1], "BOGUS", null, true);
            fc.clear("Card");
            AstException e = assertInstanceOf(AstException.class, readFitsError(fc), (String) c[1]);
            assertEquals(
                    "astRead(FitsChan): " + c[2] + "\nError while reading a " + c[3] + " from a FitsChan.",
                    e.getMsgText(),
                    (String) c[1]);
        }
    }

    private static Frame frameWith(String settings) {
        Frame f = new Frame(2);
        f.set(settings);
        return f;
    }

    private static DSBSpecFrame dsbWith(String settings) {
        DSBSpecFrame f = new DSBSpecFrame();
        f.set(settings);
        return f;
    }

    private static TimeFrame timeFrameWith(String settings) {
        TimeFrame f = new TimeFrame();
        f.set(settings);
        return f;
    }

    private static SpecFrame specFrameWith(String settings) {
        SpecFrame f = new SpecFrame();
        f.set(settings);
        return f;
    }

    private static TimeMap timeMapOf(String cvt) {
        TimeMap m = new TimeMap();
        m.timeAdd(cvt, new double[2]);
        return m;
    }

    private static SpecMap specMapOf(String cvt) {
        SpecMap m = new SpecMap(1, 0);
        m.specAdd(cvt, new double[1]);
        return m;
    }

    // Any exception other than an AstException is caught to report its type, as one C cannot raise.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static Throwable readFitsError(FitsChan fc) {
        try {
            use(fc.read());
        } catch (AstException e) {
            return e;
        } catch (RuntimeException e) {
            throw new AssertionError("the read threw " + e.getClass().getName() + ", which C cannot", e);
        }
        return fail("the corrupt header was read and used without an error");
    }
}
