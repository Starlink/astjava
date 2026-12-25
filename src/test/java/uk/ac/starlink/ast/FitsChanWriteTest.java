package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.OracleSection;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Writing FrameSets as FITS-WCS through {@link FitsChan#write}: what a failed write leaves, where
 * the cards of a successful one go, that the cards read back transform as the FrameSet written,
 * also for FITS-PC, FITS-IRAF, FITS-AIPS and FITS-AIPS++, and that writes in several threads
 * agree. The cards expected come from C probes of the pinned library (fitschan.c {@code Write},
 * {@code FitsFromStore}, {@code WcsFromStore}, {@code PCFromStore}, {@code IRAFFromStore}, {@code
 * AIPSFromStore}, {@code AIPSPPFromStore}).
 */
class FitsChanWriteTest {

    /** The cards {@code fc} holds, consumed or not, as {@code findFits} lists them, and its current card. */
    private static String state(FitsChan fc) {
        int card = fc.getCard();
        String cards = String.join("\n", FitsHeaders.foundCards(fc));
        fc.setCard(card);
        return "card " + card + "\n" + cards;
    }

    /** A 1-D FrameSet whose world axis is {@code c0 + c1 p + c2 p^2} of the pixel axis. */
    private static FrameSet quadratic(double c0, double c1, double c2) {
        PolyMap pm = new PolyMap(1, 1, 3, new double[] {c0, 1, 0, c1, 1, 1, c2, 1, 2}, 0, new double[0]);
        pm.set("IterInverse=1");
        Frame pixel = new Frame(1);
        pixel.setDomain("GRID");
        Frame wcs = new Frame(1);
        wcs.setDomain("WORLD");
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(FrameSet.AST__BASE, pm, wcs);
        return fs;
    }

    /** The FrameSet a TAN header with 100 by 100 pixels reads as, with {@code extra} cards. */
    private static FrameSet tan(String... extra) {
        List<String> cards = new ArrayList<>(Arrays.asList(
                "NAXIS   = 2",
                "NAXIS1  = 100",
                "NAXIS2  = 100",
                "CRPIX1  = 50",
                "CRPIX2  = 50",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "RADESYS = 'ICRS'"));
        cards.addAll(Arrays.asList(extra));
        return FitsHeaders.readFrameSet(FitsHeaders.chan(cards.toArray(new String[0])));
    }

    /** The cards a FITS-WCS write of {@link #tan(String...)} with no extra cards adds (C probe). */
    private static final List<String> TAN_CARDS = Arrays.asList(
            "WCSAXES =                    2 / Number of WCS axes                             ",
            "CRPIX1  =                 50.0 / Reference pixel on axis 1                      ",
            "CRPIX2  =                 50.0 / Reference pixel on axis 2                      ",
            "CRVAL1  =                 10.0 / Value at ref. pixel on axis 1                  ",
            "CRVAL2  =                 20.0 / Value at ref. pixel on axis 2                  ",
            "CTYPE1  = 'RA---TAN'           / Type of co-ordinate on axis 1                  ", // codespell:ignore
            "CTYPE2  = 'DEC--TAN'           / Type of co-ordinate on axis 2                  ", // codespell:ignore
            "CDELT1  =               -0.001 / Pixel size on axis 1                           ",
            "CDELT2  =                0.001 / Pixel size on axis 2                           ",
            "RADESYS = 'ICRS    '           / Reference frame for RA/DEC values              ");

    private static String card(String keyword, String value) {
        return String.format("%-8s= %20s", keyword, value) + String.format("%50s", "");
    }

    @Test
    void aFailedWriteLeavesTheCardsAsTheyWere() {
        // C probe: a non-linear axis whose CRVAL is zero cannot be described, so write returns 0,
        // and the cards and the current card are as they were.
        FitsChan fc = FitsHeaders.chan(
                "NAXIS   = 1", "NAXIS1  = 100", "CRVAL1  = 3.0 / a WCS card", "DDD     = 4", "EEE     = 5");
        fc.setEncoding("FITS-WCS");
        fc.setCard(3);
        String before = state(fc);
        assertEquals(0, fc.write(quadratic(-25, 0, 0.01)));
        assertEquals(before, state(fc));
        assertEquals(3, fc.getCard());
        assertEquals(5, fc.getNcard());
    }

    @Test
    void aFailedWriteKeepsACardItReplaced() {
        // C probe: FITS-PC stores CRVAL1, replacing the card of that keyword, before it refuses
        // the TPN projection; the write returns 0, removes the cards it wrote and puts back the
        // card it replaced, and the current card is as it was.
        FrameSet fs = FitsHeaders.readFrameSet(FitsHeaders.chan(
                "NAXIS   = 2",
                "NAXIS1  = 100",
                "NAXIS2  = 100",
                "CRPIX1  = 50",
                "CRPIX2  = 50",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "CTYPE1  = 'RA---TPN'",
                "CTYPE2  = 'DEC--TPN'",
                "RADESYS = 'ICRS'",
                "PV1_1 = 1.0",
                "PV2_1 = 1.0",
                "PV1_4 = 0.001"));
        FitsChan fc = FitsHeaders.chan("AAA     = 1", "CTYPE1  = 'XXX' / mine", "CRVAL1  = 5 / mine", "ZZZ     = 1");
        fc.setEncoding("FITS-PC");
        fc.setCard(2);
        assertEquals(0, fc.write(fs));
        assertEquals(
                "card 2\n" + card("AAA", "1") + "\n"
                        + "CTYPE1  = 'XXX     '           / mine                                           \n"
                        + "CRVAL1  =                    5 / mine                                           \n"
                        + card("ZZZ", "1"),
                state(fc));
    }

    @Test
    void aSlightlyNonLinearAxisIsWrittenAsLinear() {
        // The logarithm of 10 + p + 1e-6 p^2 is not linear, so C's LogAxis returns NULL, and the
        // axis described as linear is within FitsTol of the FrameSet (C probe loglin.c).
        FitsChan fc = FitsHeaders.chan("NAXIS1  = 100");
        fc.setEncoding("FITS-WCS");
        assertEquals(1, fc.write(quadratic(10, 1, 1e-6)));
        List<String> want = Arrays.asList(
                "NAXIS1  =                  100                                                  ",
                "WCSAXES =                    1 / Number of WCS axes                             ",
                "WCSNAME = 'WORLD   '           / Reference name for the coord. frame            ",
                "CRPIX1  =                 50.0 / Reference pixel on axis 1                      ",
                "CRVAL1  =              60.0025 / Value at ref. pixel on axis 1                  ",
                "CTYPE1  = 'WORLD1  '           / Type of co-ordinate on axis 1                  ", // codespell:ignore
                "CDELT1  =             1.000101 / Pixel size on axis 1                           ");
        assertEquals(want, FitsHeaders.foundCards(fc));
    }

    @Test
    void strictWriteFailsAndLeavesTheCards() {
        // A FrameSet with an MJD-OBS written to a FitsChan holding TIMESYS = 'ET' raises a badval
        // warning, which Strict makes an error (C probe, FitsChanAstwarnTest).
        FrameSet fs = tan("MJD-OBS =                55000");
        FitsChan fc = FitsHeaders.chan("AAA     = 1", "TIMESYS = 'ET'", "CCC     = 3", "DDD     = 4", "EEE     = 5");
        fc.setEncoding("FITS-WCS");
        fc.set("Strict=1,Warnings=badval");
        fc.setCard(3);
        String before = state(fc);
        AstException e = assertThrows(AstException.class, () -> fc.write(fs));
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertEquals(before, state(fc));
        assertEquals(3, fc.getCard());
    }

    /**
     * C's {@code FitsFromStore} puts the cards after the last card {@code FindWcs} recognises as
     * describing WCS, whichever card is current, or at the end if there is none; the write then
     * leaves the FitsChan at end-of-file (C probe).
     */
    @Test
    void cardsGoAfterTheLastWcsCard() {
        String a = card("EPOCH", "2000.0");
        String b = card("BBB", "2");
        String c = card("CCC", "3");
        List<String> want = new ArrayList<>();
        want.add(a);
        want.addAll(TAN_CARDS);
        want.add(b);
        want.add(c);
        for (int current : new int[] {2, 3}) {
            FitsChan fc = FitsHeaders.chan(a, b, c);
            fc.setEncoding("FITS-WCS");
            fc.setCard(current);
            assertEquals(1, fc.write(tan()));
            assertEquals(14, fc.getCard(), "end-of-file");
            assertEquals(want, FitsHeaders.foundCards(fc), "card " + current + " current");
        }

        // With no card describing WCS the cards go at the end.
        String aaa = card("AAA", "1");
        FitsChan fc = FitsHeaders.chan(aaa, b, c);
        fc.setEncoding("FITS-WCS");
        fc.setCard(2);
        assertEquals(1, fc.write(tan()));
        List<String> atEnd = new ArrayList<>(Arrays.asList(aaa, b, c));
        atEnd.addAll(TAN_CARDS);
        assertEquals(atEnd, FitsHeaders.foundCards(fc));
    }

    /**
     * Written into the FitsChan it was read from, a FrameSet's new cards go in front of the card
     * after the last card describing WCS though the read consumed that card (here WCSAXES): C's
     * {@code GetCDMatrix} saves and restores the current card itself, not its index among the
     * cards not consumed (Rust c-library-quirks.md, upstream 35f3a372; C probe {@code p6.c}).
     */
    @Test
    void cardsGoInFrontOfAConsumedCurrentCard() {
        FitsChan fc = FitsHeaders.chan(
                "NAXIS   = 2",
                "NAXIS1  = 100",
                "NAXIS2  = 100",
                "CRPIX1  = 50",
                "CRPIX2  = 50",
                "CRVAL1  = 10",
                "CRVAL2  = 20",
                "CDELT1  = -0.001",
                "CDELT2  = 0.001",
                "CTYPE1  = 'RA---TAN'",
                "CTYPE2  = 'DEC--TAN'",
                "RADESYS = 'ICRS'",
                "WCSAXES = 2",
                "AAA     = 1");
        FrameSet fs = FitsHeaders.readFrameSet(fc);
        fs.set("Epoch=MJD 55000");
        fc.setEncoding("FITS-WCS");
        fc.clear("Card");
        assertEquals(1, fc.write(fs));
        List<String> want =
                new ArrayList<>(Arrays.asList(card("NAXIS", "2"), card("NAXIS1", "100"), card("NAXIS2", "100")));
        for (String t : TAN_CARDS.subList(1, 5)) {
            want.add(t);
        }
        want.add(TAN_CARDS.get(7));
        want.add(TAN_CARDS.get(8));
        want.add(TAN_CARDS.get(5));
        want.add(TAN_CARDS.get(6));
        want.add(TAN_CARDS.get(9));
        want.add("MJD-OBS =   54999.999233975963 / Modified Julian Date of observation            ");
        want.add("DATE-OBS= '2009-06-17T23:58:53.816' / Date of observation                       ");
        want.add(card("AAA", "1"));
        assertTrue(
                FitsHeaders.cardsMatchC(FitsHeaders.foundCards(fc), want),
                String.join("\n", FitsHeaders.foundCards(fc)));
    }

    /** The outcome of a header whose write returns 0. */
    private static final String WRITE_FAILS = "the write returns 0";

    /** The outcome of a header whose cards read back do not transform as C's read of the header. */
    private static final String DIFFERS = "the cards read back transform differently";

    /** The outcome of a header whose cards the read rejects with {@code AST__BDFTS}. */
    private static final String READ_FAILS = "the cards written do not read back";

    /**
     * The headers that do not round-trip, with their outcome, which C's gives too (C probes {@code
     * p3.c} for FITS-WCS and {@code rt.c} for the other encodings, beside the task reports, and
     * {@code rt7.c} and {@code rtc.c} of the final review fixes for the offset SkyFrames): C's
     * write returns 0 (for FITS-IRAF, a description with a LONPOLE or projection parameters, or a
     * TNX or ZPX projection read as TPN or ZPN; for FITS-WCS, crota-3d, a spectral cube whose
     * celestial axes are rotated: C probe {@code write_probe} of Task 8; for FITS-CLASS, class-noproj,
     * class-spec and class-spec-hel: C probe {@code classrt.c} of Task 10), or C's cards read back give values where C's read
     * of the header gives BAD (the CAR headers whose longitude range the projection bounds, among
     * them the FITS-AIPS header cmap_3years_GP_D2), or BAD where C's read of the header gives values
     * (the CAR sweep headers car and car-oblique, 800 pixels at 0.45 degrees a pixel, at every
     * sampled point), or other values (csc-oblique, whose written description C reads back with
     * CSC's single-precision polynomials at a reference point of its own, giving positions up to
     * 3e-4 radians from those of the header at 14 of the 24 sampled points; and hpx-chipass, whose
     * PC matrix turns the axes through 45 degrees, so that each WCS axis is at nearly the same
     * angle to both pixel axes and C's write, without multiply-add contraction, gives GLAT to
     * pixel axis 1, and the cards read back give the two outputs swapped, where the build that
     * contracts keeps the header's order: C probe {@code fitschan_header_roundtrip_probe}, checked by
     * {@link #cRoundTripsTheProbeHeadersAsListed}; scp, at a point 1.3E-6 radians
     * from the pole, where longitude changes fast; the offset SkyFrames, whose offset
     * coordinates C describes without a projection, with the absolute coordinates as an alternate
     * description; and vopt-f2w, vopt-geo, vrad-v2f and vrad-wav, whose velocity axes, sampled
     * linearly in frequency or wavelength, C writes with the {@code -X2P} algorithm, the reference
     * at pixel 1 and a CDELT from the numerical rate of the conversion there, so that the cards
     * read back give velocities up to 1e-3 m/s from those of the header, the same values as C's
     * read of C's cards: C probe {@code roundtrip_probe} of Task 8; and freq-log, whose axis
     * spans so narrow a range (1 Hz at 1.42e9 Hz) that it is linear, and C's IsMapLinear rejects
     * the conversion from Hz to GHz over it, so that C writes the axis in GHz and the cards read
     * back give GHz where the header gives Hz: case {@code freq_log_head} of {@code
     * probes/fitslog_probe.c}; and ener-vel, an energy axis in joules sampled linearly in velocity,
     * which C's IsMapLinear takes to be linear, its values being below the absolute floor of {@code
     * astEQUAL}, so that C writes a linear ENER axis whose cards read back give energies up to ten
     * pixels from those of the header: {@code docs/c-library-bugs.md}, "{@code IsMapLinear} takes an
     * axis whose values are all below 1e-12 to be linear"), or C's read of the cards written fails (skyref, whose
     * alternate description, CTYPE1A {@code RA} and CTYPE2A {@code Dec}, C's read rejects as a longitude axis without a
     * latitude axis).
     */
    private static final Map<String, String> NOT_ROUND_TRIPPED = notRoundTripped();

    private static Map<String, String> notRoundTripped() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String h : Arrays.asList(
                "programs/joye_car_headers/CHIPASS_Equ.head",
                "wcsconv/inputs/car6.head",
                "wcsconv/inputs/class-noproj.head",
                "wcsconv/inputs/class-spec-hel.head",
                "wcsconv/inputs/class-spec.head",
                "wcsconv/inputs/crota-3d.head",
                "wcsconv/inputs/tsc.head",
                "wcsconv/inputs/iraf-longpole.head",
                "wcsconv/inputs/projp-nopv0.head",
                "wcsconv/inputs/projp-pv.head",
                "wcsconv/inputs/projp-pv0only.head",
                "wcsconv/inputs/projp.head",
                "wcsconv/inputs/tnx-cheb.head",
                "wcsconv/inputs/tnx.head",
                "wcsconv/inputs/zpx.head")) {
            m.put(h, WRITE_FAILS);
        }
        // pin c0962e3d: Task 7
        m.put("ifu.head", DIFFERS);
        for (String h : Arrays.asList(
                "programs/joye_car_headers/car1.head",
                "programs/joye_car_headers/car2.head",
                "programs/joye_car_headers/cmap_3years_GP_D2.head",
                "plot/proj/car-oblique.head",
                "plot/proj/car.head",
                "plot/proj/csc-oblique.head",
                "wcsconv/inputs/hpx-chipass.head",
                "wcsconv/inputs/car1.head",
                "wcsconv/inputs/car2.head",
                "wcsconv/inputs/ener-vel.head",
                "wcsconv/inputs/freq-log.head",
                "wcsconv/inputs/offset-sky-pole.head",
                "wcsconv/inputs/offset-sky.head",
                "wcsconv/inputs/offset-sref.head",
                "wcsconv/inputs/scp.head",
                "wcsconv/inputs/vopt-f2w.head",
                "wcsconv/inputs/vopt-geo.head",
                "wcsconv/inputs/vrad-v2f.head",
                "wcsconv/inputs/vrad-wav.head")) {
            m.put(h, DIFFERS);
        }
        m.put("wcsconv/inputs/skyref.head", READ_FAILS);
        // The descriptions of absolute coordinates of its two offset sky systems take letters B
        // and C, and C's own write of them does not read back either.
        m.put("wcsconv/inputs/skyref-alt.head", READ_FAILS);
        return Collections.unmodifiableMap(m);
    }

    /**
     * What a header gives when its FrameSet is written with {@code encoding} into a new FitsChan
     * and read back: null if the FrameSet read back transforms the inputs of the header's forward
     * section to the outputs C recorded, within the section's tolerances, and otherwise {@link
     * #WRITE_FAILS}, {@link #DIFFERS}, {@link #READ_FAILS} or the class the write needs.
     */
    private static String roundTrip(
            OracleSection s,
            FrameSet fs,
            String encoding,
            TransformOracleTest.Overrides overrides,
            Map<String, TransformOracleTest.ExcusedRows> excused) {
        FitsChan out = new FitsChan();
        out.setEncoding(encoding);
        try {
            if (out.write(fs) != 1) {
                return WRITE_FAILS;
            }
        } catch (UnsupportedOperationException e) {
            return FitsHeaders.outOfScope(e);
        }
        out.clear("Card");
        FrameSet back;
        try {
            back = FitsHeaders.readFrameSet(out);
        } catch (AstException e) {
            if (e.getStatus() != AstException.AST__BDFTS) {
                throw e;
            }
            return READ_FAILS;
        }
        // A header has a pixel axis for each WCS axis, and one that the original lacks is degenerate.
        int nin = Math.max(s.nin, s.nout);
        double[][] inputs = Arrays.copyOf(s.inputs(), nin);
        for (int i = s.nin; i < nin; i++) {
            inputs[i] = new double[s.npoint()];
            Arrays.fill(inputs[i], 1.0);
        }
        double[][] live = back.tranP(s.npoint(), nin, inputs, true, s.nout);
        List<TransformOracleTest.AxisMiss> misses = new ArrayList<>();
        if (!overrides.goldenOff(s.path, true)) {
            misses = TransformOracleTest.compareGolden(
                    TransformOracleTest.CheckKind.GOLDEN_FWD,
                    live,
                    s.outputs(),
                    TransformOracleTest.angularFlags(back, s),
                    overrides.goldenSkipRows(s.path, true),
                    s.rtol,
                    s.atol);
        }
        TransformOracleTest.ExcusedRows listed = excused.get(TransformOracleTest.sectionKey(s.path, true));
        if (listed != null) {
            misses = TransformOracleTest.excuseRows(misses, listed.rows).misses;
        }
        return misses.isEmpty() ? null : DIFFERS;
    }

    /**
     * The values of one case of {@code probes/fitschan_header_roundtrip_probe.c}: C's read-back
     * FrameSet's forward transformation of the inputs of {@code s}, as {@code [nout][npoint]}.
     */
    private static double[][] probeRoundTrip(String text, OracleSection s) {
        String[] lines = text.split("\n", -1);
        assertEquals("write " + FitsHeaders.fixture(s.path).getEncoding() + " 1", lines[0], s.path);
        double[][] out = new double[s.nout][s.npoint()];
        for (int p = 0; p < s.npoint(); p++) {
            String[] toks = CValues.splitWhitespace(lines[p + 1]);
            assertEquals(s.nout, toks.length, s.path + " row " + p);
            for (int a = 0; a < s.nout; a++) {
                if ("BAD".equals(toks[a])) {
                    out[a][p] = CValues.BAD;
                } else {
                    Double v = CValues.parseRustFloat(toks[a]);
                    assertNotNull(v, s.path + " row " + p);
                    out[a][p] = v;
                }
            }
        }
        assertEquals("", lines[s.npoint() + 1], s.path + ": rows beyond the section");
        return out;
    }

    /**
     * C's own write and read-back of each header of {@code probes/fitschan_header_roundtrip_probe.c},
     * compared with the outputs {@code headers.oracle} records by the golden rule, gives the
     * outcome {@link #NOT_ROUND_TRIPPED} lists for it in the build without multiply-add contraction,
     * which the round trip here reproduces value for value; in the build that contracts,
     * hpx-chipass round-trips and the others do not.
     */
    @Test
    void cRoundTripsTheProbeHeadersAsListed() {
        Map<String, String> probe = ProbeOutput.load("fitschan_header_roundtrip_probe");
        Map<String, String> contract = ProbeOutput.load("fitschan_header_roundtrip_probe_contract");
        TransformOracleTest.Overrides overrides = TransformOracleTest.committedOverrides();
        Map<String, String> contracted = new LinkedHashMap<>();
        for (OracleSection s : TransformOracleTest.parseOracle("headers")) {
            if (!s.forward || !probe.containsKey(s.path)) {
                continue;
            }
            FitsChan in = FitsHeaders.fixture(s.path);
            String encoding = in.getEncoding();
            FrameSet fs = FitsHeaders.readFrameSet(in);
            boolean[] angular = TransformOracleTest.angularFlags(fs, s);
            double[][] c = probeRoundTrip(probe.get(s.path), s);
            assertEquals(
                    NOT_ROUND_TRIPPED.get(s.path),
                    goldenOutcome(c, s, angular, overrides),
                    s.path + ": C's round trip without contraction");
            contracted.put(s.path, goldenOutcome(probeRoundTrip(contract.get(s.path), s), s, angular, overrides));
            FitsChan out = new FitsChan();
            out.setEncoding(encoding);
            assertEquals(1, out.write(fs), s.path);
            out.clear("Card");
            double[][] live = FitsHeaders.readFrameSet(out).tranP(s.npoint(), s.nin, s.inputs(), true, s.nout);
            List<TransformOracleTest.AxisMiss> misses = TransformOracleTest.compareGolden(
                    TransformOracleTest.CheckKind.GOLDEN_FWD, live, c, angular, 0L, s.rtol, s.atol);
            assertTrue(
                    misses.isEmpty(),
                    s.path + ": the round trip here differs from C's at " + misses.size() + " values");
        }
        Map<String, String> want = new LinkedHashMap<>();
        want.put("plot/proj/car.head", DIFFERS);
        want.put("plot/proj/car-oblique.head", DIFFERS);
        want.put("plot/proj/csc-oblique.head", DIFFERS);
        want.put("wcsconv/inputs/hpx-chipass.head", null);
        assertEquals(want, contracted, "C's round trips with contraction");
        assertEquals(probe.keySet(), contract.keySet());
    }

    /** {@link #DIFFERS} if {@code values} miss the outputs {@code s} records by the golden rule, else null. */
    private static String goldenOutcome(
            double[][] values, OracleSection s, boolean[] angular, TransformOracleTest.Overrides overrides) {
        List<TransformOracleTest.AxisMiss> misses = TransformOracleTest.compareGolden(
                TransformOracleTest.CheckKind.GOLDEN_FWD,
                values,
                s.outputs(),
                angular,
                overrides.goldenSkipRows(s.path, true),
                s.rtol,
                s.atol);
        return misses.isEmpty() ? null : DIFFERS;
    }

    /** The encodings whose headers {@link #everyInScopeHeaderRoundTrips} writes and reads back. */
    private static final Set<String> ROUND_TRIP_ENCODINGS = new LinkedHashSet<>(
            Arrays.asList("FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++", "FITS-CLASS", "DSS"));

    /**
     * Every FITS-WCS, FITS-PC, FITS-IRAF, FITS-AIPS, FITS-AIPS++, FITS-CLASS and DSS header of {@code
     * headers.oracle} whose sections match C here, read, written with its own encoding into a new
     * FitsChan and read back, transforms the inputs of its forward section to the outputs C
     * recorded, within the section's tolerances, unless it is in {@link #NOT_ROUND_TRIPPED} with
     * the outcome it gives, which is checked. {@code headers.oracle} has no DSS header (C probe
     * {@code rt.c} of Task 9); {@code FitsEncDssTest.writtenAndReadBackAsC} round-trips C's DSS
     * header.
     */
    @Test
    void everyInScopeHeaderRoundTrips() {
        Map<String, String> deferredHeaders = Deferred.load("headers");
        TransformOracleTest.Overrides overrides = TransformOracleTest.committedOverrides();
        Map<String, TransformOracleTest.ExcusedRows> excused = TransformOracleTest.committedOracleRows();
        Set<String> seen = new LinkedHashSet<>();
        List<String> failed = new ArrayList<>();
        int roundTripped = 0;
        for (OracleSection s : TransformOracleTest.parseOracle("headers")) {
            if (!s.forward || !s.path.endsWith(".head") || deferredHeaders.containsKey(s.path) || !seen.add(s.path)) {
                continue;
            }
            FitsChan in = FitsHeaders.fixture(s.path);
            String encoding = in.getEncoding();
            if (!ROUND_TRIP_ENCODINGS.contains(encoding)) {
                continue;
            }
            String got = roundTrip(s, FitsHeaders.readFrameSet(in), encoding, overrides, excused);
            String want = NOT_ROUND_TRIPPED.get(s.path);
            if (got == null && want == null) {
                roundTripped++;
            } else if (got == null || !got.equals(want)) {
                failed.add(s.path + " gives \"" + got + "\", listed as \"" + want + "\"");
            }
        }
        for (String h : NOT_ROUND_TRIPPED.keySet()) {
            if (!seen.contains(h) && !deferredHeaders.containsKey(h)) {
                failed.add(h + " is listed but is not an in-scope header of headers.oracle of those encodings");
            }
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
        assertTrue(roundTripped > 0, "headers round-tripped");
    }

    // MODERN-JAVA(19): ExecutorService is AutoCloseable; try-with-resources would replace shutdown.
    @SuppressWarnings("PMD.CloseResource") // shut down in the finally block, as Java 8 allows
    @Test
    void threadsWriteCopiesIdentically() throws Exception {
        FitsChan in = FitsHeaders.fixture("wcsconv/inputs/sip.head");
        FrameSet fs = FitsHeaders.readFrameSet(in);
        int nthread = 4;
        ExecutorService pool = Executors.newFixedThreadPool(nthread);
        try {
            List<Future<List<String>>> results = new ArrayList<>();
            for (int i = 0; i < nthread; i++) {
                FrameSet copy = (FrameSet) fs.copy();
                Callable<List<String>> task = () -> {
                    FitsChan out = new FitsChan();
                    out.setEncoding("FITS-WCS");
                    assertEquals(1, out.write(copy));
                    return FitsHeaders.foundCards(out);
                };
                results.add(pool.submit(task));
            }
            List<String> first = results.get(0).get();
            assertNotNull(first);
            assertTrue(first.size() > 10, "cards written");
            for (Future<List<String>> r : results) {
                assertEquals(first, r.get());
            }
        } finally {
            pool.shutdown();
        }
    }

    /**
     * A spectral cube (wcsconv's skyspec3d, FITS-WCS with RA, Dec and frequency axes) written with
     * each of FITS-WCS, FITS-PC, FITS-IRAF, FITS-AIPS and FITS-AIPS++ into a new FitsChan and read
     * back transforms as the header does: C's write of each returns 1, and C's read of C's cards
     * gives these values at these pixels (C probe {@code roundtrip_probe} of Task 8).
     */
    @Test
    void spectralCubeRoundTripsInEachEncoding() {
        double[][] pixels = {{1, 1, 1}, {10, 20, 30}, {64, 64, 128}};
        double[][] want = {
            {-3.1296012703025604, 0.7768103146506354, 1371400000},
            {-3.1317713222141985, 0.780138109793003, 1400400000},
            {3.138128627580643, 0.7878386196480921, 1498400000},
        };
        FrameSet fs = FitsHeaders.readFrameSet(FitsHeaders.fixture("wcsconv/inputs/skyspec3d.head"));
        for (String encoding : new String[] {"FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS", "FITS-AIPS++"}) {
            FitsChan out = new FitsChan();
            out.setEncoding(encoding);
            assertEquals(1, out.write(fs), encoding);
            out.clear("Card");
            FrameSet back = FitsHeaders.readFrameSet(out);
            for (int i = 0; i < pixels.length; i++) {
                double[] got = back.tranN(1, 3, pixels[i], true, 3);
                for (int j = 0; j < 3; j++) {
                    assertTrue(
                            CValues.ulpClose(got[j], want[i][j], 4),
                            encoding + " pixel " + i + " axis " + j + ": " + got[j] + " vs C " + want[i][j]);
                }
            }
        }
    }
}
