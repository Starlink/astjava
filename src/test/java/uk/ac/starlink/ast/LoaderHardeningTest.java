package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Translation of C {@code ast_tester/testloaderhardening.c}: a Mapping read from a dump whose
 * counts, powers, axis indices, components or numbers of inputs and outputs its class cannot have
 * is refused, with the status C's test checks, and a valid one of each class loads.
 *
 * <p>Divergences from the C:
 *
 * <ul>
 *   <li>The C test checks only the status; the messages are checked too, against C's as {@link
 *       CHardening} records them, and each dump is checked to be the one the C test read.
 *   <li>The checks of C's memory allocation functions have no counterpart here.
 * </ul>
 */
class LoaderHardeningTest {

    private static final String TEST = "testloaderhardening";

    private static final double BAD = AstObject.AST__BAD;

    /** C's {@code check_valid}: the dump of {@code obj} loads as its class. */
    private static void checkValid(int ordinal, AstObject obj) {
        CHardening.assertAccepted(TEST, ordinal, ChannelText.toCString(obj), obj.astClass());
    }

    /** C's {@code splice}: {@code dump} with the text from {@code start} to {@code end} replaced. */
    private static String splice(String dump, int start, int end, String text) {
        return dump.substring(0, start) + text + dump.substring(end);
    }

    /** C's {@code set_value}: the value of the first item {@code key} replaced by {@code value}. */
    private static String setValue(String dump, String key, String value) {
        String needle = " " + key + " = ";
        int start = dump.indexOf(needle);
        assertTrue(start >= 0, key);
        start += needle.length();
        return splice(dump, start, dump.indexOf('\n', start), value);
    }

    /** C's {@code add_lines}: {@code lines} inserted before the last {@code " End "}. */
    private static String addLines(String dump, String lines) {
        int pos = dump.lastIndexOf(" End ");
        assertTrue(pos >= 0, dump);
        return splice(dump, pos, pos, lines);
    }

    /**
     * C's {@code set_object}: the item {@code key}, which extends to the first {@code endline}
     * after it, replaced by {@code text}.
     */
    private static String setObject(String dump, String key, String endline, String text) {
        int start = dump.indexOf(" " + key + " =\n");
        assertTrue(start >= 0, key);
        int end = dump.indexOf(endline, start);
        assertTrue(end >= 0, endline);
        return splice(dump, start, end + endline.length(), text);
    }

    /** C's {@code set_coords}: the first Mapping described given {@code nin} inputs and {@code nout} outputs. */
    private static String setCoords(String dump, int nin, int nout) {
        int pnin = dump.indexOf(" Nin = ");
        int isa = dump.indexOf(" IsA Mapping");
        assertTrue(pnin >= 0 && isa >= 0 && pnin < isa, dump);
        String tmp = dump;
        int pnout = tmp.indexOf(" Nout = ", pnin);
        if (pnout >= 0 && pnout < isa) {
            tmp = splice(tmp, pnout, tmp.indexOf('\n', pnout) + 1, "");
        }
        pnin = tmp.indexOf(" Nin = ");
        return splice(tmp, pnin, tmp.indexOf('\n', pnin) + 1, " Nin = " + nin + "\n Nout = " + nout + "\n");
    }

    /**
     * C's {@code check_coords}: {@code map}'s dump loads, and is refused with AST__LDERR once it is
     * changed to describe a Mapping of {@code nin} inputs and {@code nout} outputs.
     */
    private static void checkCoords(int ordinal, Mapping map, int nin, int nout) {
        checkValid(ordinal, map);
        String dump = ChannelText.toCString(map);
        CHardening.assertRejected(TEST, ordinal + 1, setCoords(dump, nin, nout), AstException.AST__LDERR);
    }

    @Test
    void polyMapCountsAndPowers() {
        CHardening.assertAccepted(
                TEST,
                0,
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 2\n NCF1 = 1\n CF1 = 1\n PF1 = 1\n IterInv = 0\n"
                        + " End PolyMap\n",
                "PolyMap");
        CHardening.assertRejected(
                TEST,
                1,
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 2\n NCF1 = 1\n CF1 = 1\n PF1 = 1000\n IterInv = 0\n"
                        + " End PolyMap\n",
                AstException.AST__BADPW);
        CHardening.assertRejected(
                TEST,
                2,
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 2\n NCF1 = -1\n IterInv = 0\n End PolyMap\n",
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                3,
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = -1\n NCF1 = 0\n IterInv = 0\n End PolyMap\n",
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                4,
                " Begin PolyMap\n Nin = 1\n IsA Mapping\n MPF1 = 2\n NCF1 = 1\n CF1 = 1\n PF1 = 1\n MPI1 = 2\n"
                        + " NCI1 = -1\n IterInv = 0\n End PolyMap\n",
                AstException.AST__LDERR);
        PolyMap pm = new PolyMap(1, 1, 1, new double[] {1.0, 1.0, 2.0}, 0, null);
        pm.set("IterInverse=0");
        checkValid(5, pm);
    }

    /**
     * A LutMap needs two entries and an increment that is not zero, and has no inverse if fewer
     * than two entries are good; one that is not monotonic but has two good entries keeps the
     * inverse its dump records.
     */
    @Test
    void lutMapEntriesAndInverse() {
        CHardening.assertRejected(
                TEST,
                6,
                " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = 1\n LutInt = 0\n L1 = 1\n End LutMap\n",
                AstException.AST__LUTIN);
        CHardening.assertRejected(
                TEST,
                7,
                " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = 2\n Incr = 0\n L1 = 1\n L2 = 2\n End LutMap\n",
                AstException.AST__LUTII);
        String[] dumps = {
            " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = 2\n L1 = 1\n L2 = 2\n End LutMap\n",
            " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = 3\n L1 = 1\n L2 = 3\n L3 = 2\n End LutMap\n",
            " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = 2\n L1 = 1\n End LutMap\n",
            " Begin LutMap\n Nin = 1\n IsA Mapping\n Nlut = 2\n End LutMap\n"
        };
        int[] wanted = {1, 1, 0, 0};
        for (int i = 0; i < 4; i++) {
            Mapping m = (Mapping) CHardening.assertAccepted(TEST, 8 + i, dumps[i], "LutMap");
            assertEquals(wanted[i], m.getI("TranInverse"), dumps[i]);
            double[] xin = {0.5, 1.0, 2.5};
            if (wanted[i] == 1) {
                m.tran1(3, xin, false);
            } else {
                AstException e = assertThrows(AstException.class, () -> m.tran1(3, xin, false), dumps[i]);
                assertEquals(AstException.AST__TRNND, e.getStatus(), dumps[i]);
            }
        }
        checkValid(12, new LutMap(new double[] {1.0, 2.0, 4.0, 8.0}, 0.0, 1.0));
    }

    private static String mathMap(int nin, int nout, String items) {
        return " Begin MathMap\n Nin = " + nin + "\n Nout = " + nout + "\n IsA Mapping\n" + items + " End MathMap\n";
    }

    /** A MathMap has a forward function for each output and an inverse one for each input, each present. */
    @Test
    void mathMapFunctionCounts() {
        CHardening.assertAccepted(TEST, 13, mathMap(1, 1, " Fwd1 = \"y=x\"\n Inv1 = \"x=y\"\n"), "MathMap");
        CHardening.assertAccepted(
                TEST, 14, mathMap(1, 1, " Nfwd = 2\n Fwd1 = \"a=x+1\"\n Fwd2 = \"y=a*a\"\n Inv1 = \"x\"\n"), "MathMap");
        CHardening.assertRejected(
                TEST, 15, mathMap(1, 3, " Nfwd = 1\n Fwd1 = \"y1=x\"\n Inv1 = \"x=y1\"\n"), AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST, 16, mathMap(2, 1, " Fwd1 = \"y=x1\"\n Ninv = 1\n Inv1 = \"x1=y\"\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 17, mathMap(1, 1, " Nfwd = 0\n Inv1 = \"x=y\"\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 18, mathMap(1, 1, " Fwd1 = \"y=x\"\n Ninv = -5\n"), AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                19,
                mathMap(1, 1, " Nfwd = 3\n Fwd1 = \"a=x\"\n Fwd3 = \"y=a\"\n Inv1 = \"x\"\n"),
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                20,
                mathMap(2, 2, " Fwd1 = \"y1=x1\"\n Fwd2 = \"y2=x2\"\n Inv1 = \"x1=y1\"\n"),
                AstException.AST__LDERR);
    }

    /**
     * A WcsMap's longitude and latitude axes are distinct axes it has, and it has as many outputs as
     * inputs; the axes of a WcsMap with no projection are not checked.
     */
    @Test
    void wcsMapAxes() {
        CHardening.assertAccepted(
                TEST, 21, " Begin WcsMap\n Nin = 2\n IsA Mapping\n Type = \"TAN\"\n End WcsMap\n", "WcsMap");
        CHardening.assertRejected(
                TEST,
                22,
                " Begin WcsMap\n Nin = 2\n IsA Mapping\n Type = \"TAN\"\n WcsAx2 = 99\n End WcsMap\n",
                AstException.AST__WCSAX);
        CHardening.assertRejected(
                TEST,
                23,
                " Begin WcsMap\n Nin = 2\n IsA Mapping\n Type = \"TAN\"\n WcsAx1 = 2\n WcsAx2 = 2\n End WcsMap\n",
                AstException.AST__WCSAX);
        CHardening.assertRejected(
                TEST,
                24,
                " Begin WcsMap\n Nin = 3\n Nout = 2\n IsA Mapping\n Type = \"TAN\"\n WcsAx1 = 3\n WcsAx2 = 1\n"
                        + " End WcsMap\n",
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                25,
                " Begin WcsMap\n Nin = 2\n Nout = 9\n IsA Mapping\n Type = \"TAN\"\n End WcsMap\n",
                AstException.AST__LDERR);
        checkValid(26, new WcsMap(2, WcsMap.AST__SIN, 1, 2));
        checkValid(27, new WcsMap(1, WcsMap.AST__WCSBAD, 1, 1));
        checkValid(28, new WcsMap(2, WcsMap.AST__WCSBAD, 1, 1));
        checkValid(29, new WcsMap(3, WcsMap.AST__WCSBAD, 0, 0));
    }

    private static final String SPLINE_TAIL = " TX1 = 0\n TX2 = 0.5\n TX3 = 1\n TY1 = 0\n TY2 = 0.5\n TY3 = 1\n"
            + " CU1 = 0\n CU2 = 1\n CU3 = 2\n CU4 = 3\n CV1 = 0\n CV2 = 1\n CV3 = 2\n CV4 = 3\n End SplineMap\n";

    /** C's {@code check_spline_values}: the spline is evaluated only where it is defined. */
    private static void checkSplineValues(Mapping map) {
        double[] xin = {0.5, 0.5, 0.5, 0.5, 0.5};
        double[] yin = {0.25, 0.5, 0.75, 1.5, 1.75};
        double[] uexp = {BAD, 10.0, 15.0, 30.0, BAD};
        double[] vexp = {BAD, 1.0, 1.5, 3.0, BAD};
        double[][] out = map.tran2(5, xin, yin, true);
        for (int i = 0; i < 5; i++) {
            if (uexp[i] == BAD) {
                assertEquals(BAD, out[0][i], "u at " + yin[i]);
                assertEquals(BAD, out[1][i], "v at " + yin[i]);
            } else {
                // The C test's own tolerance.
                assertEquals(uexp[i], out[0][i], 1e-12, "u at " + yin[i]);
                assertEquals(vexp[i], out[1][i], 1e-12, "v at " + yin[i]);
            }
        }
    }

    /**
     * A SplineMap's coefficients are at least its order, its knots in order, its coefficients few
     * enough to index, and it has two inputs and two outputs.
     */
    @Test
    void splineMapSizesAndKnots() {
        CHardening.assertAccepted(
                TEST,
                30,
                " Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 1\n KY = 1\n NX = 2\n NY = 2\n" + SPLINE_TAIL,
                "SplineMap");
        CHardening.assertRejected(
                TEST,
                31,
                " Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 3\n KY = 1\n NX = 2\n NY = 2\n"
                        + " TX1 = 0\n TX2 = 0.5\n TX3 = 1\n TX4 = 1\n TX5 = 1\n TY1 = 0\n TY2 = 0.5\n TY3 = 1\n"
                        + " CU1 = 0\n CU2 = 1\n CU3 = 2\n CU4 = 3\n CV1 = 0\n CV2 = 1\n CV3 = 2\n CV4 = 3\n"
                        + " End SplineMap\n",
                AstException.AST__ATTIN);
        CHardening.assertRejected(
                TEST,
                32,
                " Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 1\n KY = 1\n NX = 3\n NY = 3\n"
                        + " TX1 = 0\n TX2 = 0.9\n TX3 = 0.1\n TX4 = 1\n TY1 = 0\n TY2 = 0.4\n TY3 = 0.6\n TY4 = 1\n"
                        + " CU1=0\n CU2=1\n CU3=2\n CU4=3\n CU5=4\n CU6=5\n CU7=6\n CU8=7\n CU9=8\n"
                        + " CV1=0\n CV2=1\n CV3=2\n CV4=3\n CV5=4\n CV6=5\n CV7=6\n CV8=7\n CV9=8\n End SplineMap\n",
                AstException.AST__ATTIN);
        CHardening.assertRejected(
                TEST,
                33,
                " Begin SplineMap\n Nin = 2\n IsA Mapping\n KX = 1\n KY = 1\n NX = 65536\n NY = 65537\n"
                        + " End SplineMap\n",
                AstException.AST__ATTIN);
        CHardening.assertRejected(
                TEST,
                34,
                " Begin SplineMap\n Nin = 1\n IsA Mapping\n KX = 1\n KY = 1\n NX = 2\n NY = 2\n" + SPLINE_TAIL,
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                35,
                " Begin SplineMap\n Nin = 2\n Nout = 1\n IsA Mapping\n KX = 1\n KY = 1\n NX = 2\n NY = 2\n"
                        + SPLINE_TAIL,
                AstException.AST__LDERR);
        double[] k = {0.0, 0.5, 1.0};
        double[] c = {0.0, 1.0, 2.0, 3.0};
        checkValid(36, new SplineMap(1, 1, 2, 2, k, k, c, c));

        SplineMap m = new SplineMap(
                1,
                2,
                1,
                3,
                new double[] {0.0, 1.0},
                new double[] {0.0, 0.5, 1.0, 1.5, 2.0},
                new double[] {10.0, 20.0, 30.0},
                new double[] {1.0, 2.0, 3.0});
        Mapping m2 = (Mapping) CHardening.assertAccepted(TEST, 37, ChannelText.toCString(m), "SplineMap");
        checkSplineValues(m);
        checkSplineValues(m2);
    }

    /** Classes with as many outputs as inputs. */
    @Test
    void mappingsWithAsManyOutputsAsInputs() {
        checkCoords(58, new UnitMap(2), 2, 3);
        checkCoords(60, new ZoomMap(2, 2.0), 3, 2);
        checkCoords(62, new ShiftMap(new double[] {1.0, 2.0}), 2, 3);
        checkCoords(
                64,
                new WinMap(2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {2.0, 2.0}, new double[] {
                    4.0, 5.0
                }),
                3,
                2);
    }

    /** Classes with fixed numbers of inputs and outputs. */
    @Test
    void mappingsWithFixedNumbersOfInputsAndOutputs() {
        double[] args = {2000.0, 0.0};
        checkCoords(66, new LutMap(new double[] {1.0, 2.0, 4.0, 8.0}, 0.0, 1.0), 1, 2);
        checkCoords(68, new PcdMap(0.01, new double[] {0.0, 0.0}), 1, 2);
        SlaMap slamap = new SlaMap(0);
        slamap.add("FK45Z", new double[] {2000.0});
        checkCoords(70, slamap, 2, 1);
        checkCoords(72, new SphMap(), 2, 2);
        TimeMap timemap = new TimeMap(0);
        timemap.timeAdd("MJDTOJD", args);
        checkCoords(74, timemap, 1, 2);
        checkCoords(76, new GrismMap(), 2, 1);
        SpecMap specmap1 = new SpecMap(1, 0);
        specmap1.specAdd("WVTOFR", new double[0]);
        checkCoords(78, specmap1, 2, 2);
        SpecMap specmap3 = new SpecMap(3, 0);
        specmap3.specAdd("WVTOFR", new double[0]);
        checkCoords(80, specmap3, 3, 2);
        checkCoords(82, new UnitNormMap(2, new double[] {0.5, 0.5}), 2, 2);
        CHardening.assertAccepted(
                TEST,
                84,
                " Begin XphMap\n Nin = 2\n IsA Mapping\n Order = 8\n Type = \"HPX12\"\n End XphMap\n",
                "XphMap");
        CHardening.assertRejected(
                TEST,
                85,
                " Begin XphMap\n Nin = 2\n Nout = 3\n IsA Mapping\n Order = 8\n Type = \"HPX12\"\n End XphMap\n",
                AstException.AST__LDERR);
    }

    /** A NormMap has an input and an output for each axis of its Frame, which is there and is a Frame. */
    @Test
    void normMapFrame() {
        NormMap normmap = new NormMap(new SkyFrame());
        checkCoords(86, normmap, 3, 3);
        String dump = ChannelText.toCString(normmap);
        CHardening.assertRejected(TEST, 88, setObject(dump, "Frame", " End SkyFrame\n", ""), AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                89,
                setObject(
                        dump,
                        "Frame",
                        " End SkyFrame\n",
                        " Frame =\n Begin UnitMap\n Nin = 2\n IsA Mapping\n End UnitMap\n"),
                AstException.AST__LDERR);
    }

    /**
     * A CmpMap has the inputs and outputs its components imply, which are there and are Mappings,
     * the outputs of the first in series matching the inputs of the second.
     */
    @Test
    void cmpMapComponents() {
        CmpMap series = new CmpMap(new ShiftMap(new double[] {1.0, 2.0}), new ZoomMap(2, 2.0), true);
        checkCoords(90, series, 2, 3);
        CmpMap parallel = new CmpMap(new UnitMap(1), new ZoomMap(2, 2.0), false);
        checkCoords(92, parallel, 4, 3);
        String dump = ChannelText.toCString(series);
        CHardening.assertRejected(TEST, 94, setObject(dump, "MapB", " End ZoomMap\n", ""), AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                95,
                setObject(dump, "MapB", " End ZoomMap\n", " MapB =\n Begin KeyMap\n End KeyMap\n"),
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                96,
                setObject(
                        dump,
                        "MapB",
                        " End ZoomMap\n",
                        " MapB =\n Begin ZoomMap\n Nin = 3\n IsA Mapping\n Zoom = 2\n End ZoomMap\n"),
                AstException.AST__LDERR);
    }

    @Test
    void tranMapComponents() {
        checkCoords(97, new TranMap(new UnitMap(2), new ZoomMap(2, 3.0)), 2, 3);
    }

    /** A RateMap's axes select an input and an output of its Mapping, which is there. */
    @Test
    void rateMapAxes() {
        RateMap ratemap = new RateMap(new ZoomMap(2, 2.0), 1, 1);
        checkCoords(99, ratemap, 2, 2);
        String dump = ChannelText.toCString(ratemap);
        CHardening.assertRejected(TEST, 101, addLines(dump, " IIn = 7\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 102, addLines(dump, " IOut = -1\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 103, setObject(dump, "Map", " End ZoomMap\n", ""), AstException.AST__LDERR);
    }

    /** A SelectorMap has an input for each axis of its Regions and one output, and holds only Regions. */
    @Test
    void selectorMapRegions() {
        Frame frame = new Frame(2);
        Region[] regs = {
            new Box(frame, 1, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, null),
            new Box(frame, 1, new double[] {2.0, 2.0}, new double[] {3.0, 3.0}, null)
        };
        SelectorMap selector = new SelectorMap(regs, BAD);
        checkCoords(104, selector, 2, 2);
        String dump = ChannelText.toCString(selector);
        CHardening.assertRejected(
                TEST,
                106,
                setObject(
                        dump, "Reg1", " End Box\n", " Reg1 =\n Begin UnitMap\n Nin = 2\n IsA Mapping\n End UnitMap\n"),
                AstException.AST__LDERR);
    }

    @Test
    void switchMapRoutes() {
        MathMap selector = new MathMap(1, 1, new String[] {"y=1+qif(x>0.5,1,0)"}, new String[] {"x"});
        SwitchMap sm = new SwitchMap(selector, null, new Mapping[] {new UnitMap(1), new ZoomMap(1, 2.0)});
        checkCoords(107, sm, 1, 2);
    }

    /**
     * A Plot's base Frame must not have more axes than the per-axis arrays hold, the numbers of tick
     * mark values cannot be negative, and the clipping Frame must be a Frame of the Plot with one pair
     * of bounds for each of its axes; a valid Plot loads, with and without clipping.
     */
    @Test
    void plotLimits() {
        CHardening.assertRejected(
                TEST,
                38,
                " Begin Plot\n Nframe = 2\n Currnt = 2\n Lnk2 = 1\n"
                        + " Frm1 =\n Begin Frame\n Naxes = 4\n Domain = \"GRAPHICS\"\n End Frame\n"
                        + " Frm2 =\n Begin Frame\n Naxes = 4\n Domain = \"GRID\"\n End Frame\n"
                        + " Map2 =\n Begin WinMap\n Nin = 4\n IsA Mapping\n End WinMap\n"
                        + " IsA FrameSet\n End Plot\n",
                AstException.AST__NAXIN);
        Plot plot = new Plot(null, new float[] {0f, 0f, 1f, 1f}, new double[] {0, 0, 1, 1});
        String dump = ChannelText.toCString(plot);
        CHardening.assertRejected(TEST, 39, addLines(dump, " NMjTk1 = -1\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 40, addLines(dump, " NMnTk2 = -3\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 41, addLines(dump, " ClpAxs = 2\n ClpFrm = 77\n"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 42, addLines(dump, " ClpAxs = 50\n ClpFrm = 2\n"), AstException.AST__LDERR);
        checkValid(43, plot);
        plot.clip(FrameSet.AST__CURRENT, new double[] {0.1, 0.1}, new double[] {0.9, 0.9});
        checkValid(44, plot);
    }

    /** The start of a Moc dump, up to the data for the Moc class itself (C's {@code MOC_HEAD}). */
    private static final String MOC_HEAD = " Begin Moc\n Adapt = 1\n Frm =\n Begin SkyFrame\n Naxes = 2\n"
            + " System = \"ICRS\"\n IsA Frame\n End SkyFrame\n RegAxes = 2\n IsA Region\n";

    /** A Plot3D's axes are labelled by axes its Plots have, and each of its three Plots is there and is one. */
    @Test
    void plot3DLabellingAndPlots() {
        Plot3D plot = new Plot3D(null, new float[] {-1f, -1f, -1f, 1f, 1f, 1f}, new double[] {-1, -1, -1, 1, 1, 1});
        plot.set("MinTickLen=0");
        String dump = ChannelText.toCString(plot);
        CHardening.assertRejected(TEST, 45, setValue(dump, "AxPlX1", "9"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 46, setValue(dump, "AxInX1", "99"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 47, setValue(dump, "BasePl", "7"), AstException.AST__LDERR);
        CHardening.assertRejected(TEST, 48, setObject(dump, "PlotXY", " End Plot\n", ""), AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                49,
                setObject(dump, "PlotXZ", " End Plot\n", " PlotXZ =\n Begin Frame\n Naxes = 2\n End Frame\n"),
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                50,
                setObject(
                        dump,
                        "PlotYZ",
                        " End Plot\n",
                        " PlotYZ =\n Begin UnitMap\n Nin = 2\n IsA Mapping\n End UnitMap\n"),
                AstException.AST__LDERR);
        checkValid(51, plot);
    }

    /** A Moc that holds any ranges must have a valid MaxOrder, as many ranges as it says, and none below zero. */
    @Test
    void mocRanges() {
        CHardening.assertAccepted(
                TEST, 52, MOC_HEAD + " MaxOrder = 4\n NRange = 1\n I0 = 80\n K0 = 95\n End Moc\n", "Moc");
        CHardening.assertRejected(
                TEST, 53, MOC_HEAD + " NRange = 1\n I0 = 8\n K0 = 9\n End Moc\n", AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST, 54, MOC_HEAD + " MaxOrder = 4\n NRange = -1\n End Moc\n", AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                55,
                MOC_HEAD + " MaxOrder = 4\n NRange = 1\n I0 = -5\n J0 = -1\n K0 = 95\n End Moc\n",
                AstException.AST__LDERR);
        CHardening.assertRejected(
                TEST,
                56,
                MOC_HEAD + " MaxOrder = 4\n NRange = 2147483647\n I0 = 80\n K0 = 95\n End Moc\n",
                AstException.AST__LDERR);
        Moc moc = new Moc();
        moc.setMaxOrder(4);
        moc.addCell(Moc.AST__OR, 2, 5);
        checkValid(57, moc);
    }
}
