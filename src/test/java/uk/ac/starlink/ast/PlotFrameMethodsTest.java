package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The Frame methods a Plot uses to choose tick spacing and to split and abbreviate axis labels
 * ({@code gap}, {@code centre}, {@code abbrev} and {@code fields}), checked against the C library:
 * a translation of Rust {@code tests/test_plot_frame_methods.rs} without its tests of {@code
 * minus_signs}, which the Rust port added and C does not have. The expected values are {@code
 * oracle/plot_frame_methods.json}, converted from the output of {@code
 * probes/plot_frame_methods_probe.c} run against the C library at {@code 51123135}.
 *
 * <p>Each case names a Frame by an id that {@link #frame} builds as the probe builds it. A Frame
 * method that is not exposed by jniast is package-private here, as in C it is protected.
 *
 * <p>The gap of a TimeFrame with a date Format is measured from the current time, so the values
 * the probe captured carry the rounding of the moment it ran. Those cases are compared within 8
 * ulp of the current time on the axis, far below the difference between neighbouring steps of the
 * gap ladder, and their division counts exactly.
 */
class PlotFrameMethodsTest {

    private static final JsonNode DATA = ProbeData.load("plot_frame_methods");

    private static final double BAD = AstObject.AST__BAD;

    /** The Frame a probe case id names, built as the probe builds it. */
    private static Frame frame(String id) {
        switch (id) {
            case "basic2":
                return new Frame(2);
            case "sky":
                return new SkyFrame();
            case "sky_perm":
                SkyFrame perm = new SkyFrame();
                perm.permAxes(new int[] {2, 1});
                return perm;
            case "sky_fmt":
                return with(new SkyFrame(), "Format(1)=hms.2,Format(2)=dms.1");
            case "sky_digits":
                return with(new SkyFrame(), "Digits=10");
            case "sky_axdigits":
                return with(new SkyFrame(), "Digits(1)=3");
            case "sky_gal":
                return with(new SkyFrame(), "System=Galactic");
            case "time":
                return new TimeFrame();
            case "cmp_sky_time":
            case "cmp_perm":
                CmpFrame cmp = with(new CmpFrame(new SkyFrame(), timeFrame("time_iso")), "Digits=10");
                if ("cmp_perm".equals(id)) {
                    cmp.permAxes(new int[] {3, 1, 2});
                }
                return cmp;
            case "specflux":
                return new SpecFluxFrame(new SpecFrame(), new FluxFrame());
            case "frameset_sky":
                FrameSet fs = new FrameSet(new Frame(2));
                fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), frame("sky_fmt"));
                return fs;
            case "box_time_iso":
                return new Box(timeFrame("time_iso"), 1, new double[] {56000.0}, new double[] {56001.0}, null);
            case "box_sky":
                return new Box(new SkyFrame(), 1, new double[] {0.0, 0.0}, new double[] {0.1, 0.1}, null);
            case "basic_skyaxis_ra":
                return new SkyFrame().pickAxes(1, new int[] {1}, null);
            case "basic_skyaxis_dec":
                return new SkyFrame().pickAxes(1, new int[] {2}, null);
            default:
                if (id.startsWith("time_")) {
                    return timeFrame(id);
                }
                throw new IllegalArgumentException("unknown frame id " + id);
        }
    }

    /** {@code f} after setting the attributes in {@code options}, as an AST constructor's options string does. */
    private static <T extends AstObject> T with(T f, String options) {
        f.set(options);
        return f;
    }

    /** A TimeFrame the probe builds with a date Format. */
    private static TimeFrame timeFrame(String id) {
        switch (id) {
            case "time_iso":
            case "cmp_sky_time":
            case "cmp_perm":
            case "box_time_iso":
                return with(new TimeFrame(), "Format=iso.0");
            case "time_iso2":
                return with(new TimeFrame(), "Format=iso.2");
            case "time_isodate":
                return with(new TimeFrame(), "Format=iso");
            case "time_jd_iso":
                return with(new TimeFrame(), "System=JD,Unit=d,Format=iso.0");
            case "time_origin_iso":
                return with(new TimeFrame(), "TimeOrigin=56000,Format=iso.0");
            case "time_unit_h_iso":
                return with(new TimeFrame(), "Unit=h,Format=iso.0");
            default:
                throw new IllegalArgumentException("unknown frame id " + id);
        }
    }

    /**
     * Frames whose {@code gap} C and Java measure from the current time, each as {@code id:axis},
     * the clock being read when the case runs.
     */
    private static final List<String> CLOCK_GAP = Arrays.asList(
            "time_iso:1",
            "time_iso2:1",
            "time_isodate:1",
            "time_jd_iso:1",
            "time_origin_iso:1",
            "time_unit_h_iso:1",
            "cmp_sky_time:3",
            "cmp_perm:1",
            "box_time_iso:1");

    private static boolean gapEq(String id, int axis, double got, double want) {
        if (CLOCK_GAP.contains(id + ":" + axis)) {
            double now = timeFrame(id).currentTime();
            return Math.abs(got - want) <= 8.0 * Math.abs(now) * Math.ulp(1.0);
        }
        return got == want;
    }

    private static double d(JsonNode n) {
        return ProbeData.toDouble(n);
    }

    @Test
    void gapMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("GAP_CASES")) {
            String id = c.get(0).asText();
            int axis = c.get(1).asInt();
            double gap = d(c.get(2));
            double want = d(c.get(3));
            Integer wantTick = c.get(4).isNull() ? null : c.get(4).asInt();
            int[] ntick = {-999};
            double got = frame(id).gap(axis, gap, ntick);
            Integer gotTick = ntick[0] == -999 ? null : ntick[0];
            if (!gapEq(id, axis, got, want) || !java.util.Objects.equals(gotTick, wantTick)) {
                failures.add(id + " axis " + axis + " gap " + gap + ": got (" + got + ", " + gotTick + "), C gives ("
                        + want + ", " + wantTick + ")");
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void gapOfZeroLeavesNtickUnset() {
        int[] ntick = {-999};
        assertEquals(0.0, new Frame(2).gap(1, 0.0, ntick));
        assertEquals(-999, ntick[0]);
    }

    /**
     * {@code centre} cases where Java differs from C by decision, as {@code id, axis, value, gap,
     * Java's value}: where C sets the first field that differs between the dates a gap either side
     * of the value to zero, Java, like the Rust port, starts a day at 1 and takes the start of a
     * month or year inside the window (quirk "TimeFrame {@code Centre} zeroes a calendar field that
     * has no zero"). Of the checks of {@code testfields.c} these include {@code (56000.37, 1.0)},
     * where C gives 55986 and Java 55987, and {@code (56000.37, 30.0)}, where C gives a value a
     * gap or less from the value and Java 56018.
     */
    private static final Object[][] CENTRE_EXCLUDED = {
        {"time_iso", 1, 56000.37, 1.0, 55987.0},
        {"time_iso", 1, 56000.37, -1.0, 55987.0},
        {"time_isodate", 1, 56000.37, 3.0, 55987.0},
        {"time_jd_iso", 1, 2456000.87, 1.0, 2455987.5},
        {"time_origin_iso", 1, 0.37, 1.0, -13.0},
        {"box_time_iso", 1, 56000.37, 1.0, 55987.0},
        {"cmp_perm", 1, 56000.37, 1.0, 55987.0},
        {"time_iso", 1, 56000.37, 30.0, 56018.0},
        {"time_iso", 1, 56292.5, 2.0, 56293.0},
    };

    private static boolean sameCase(JsonNode c, Object[] x) {
        return c.get(0).asText().equals(x[0])
                && c.get(1).asInt() == (Integer) x[1]
                && d(c.get(2)) == (Double) x[2]
                && d(c.get(3)) == (Double) x[3];
    }

    /** Java's value for a {@code centre} case in {@link #CENTRE_EXCLUDED}, or null. */
    private static Double centreExcluded(JsonNode c) {
        for (Object[] x : CENTRE_EXCLUDED) {
            if (sameCase(c, x)) {
                return (Double) x[4];
            }
        }
        return null;
    }

    /**
     * Each excluded case is still in the corpus, so the list cannot hold a case that has gone;
     * {@link #centreMatchesTheCLibrary} fails for one that has started to agree with C.
     */
    @Test
    void centreExcludedCasesAreInTheCorpus() {
        for (Object[] x : CENTRE_EXCLUDED) {
            boolean found = false;
            for (JsonNode c : DATA.get("CENTRE_CASES")) {
                found |= sameCase(c, x);
            }
            assertTrue(found, Arrays.toString(x) + " is not in the corpus");
        }
    }

    @Test
    void centreMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("CENTRE_CASES")) {
            String id = c.get(0).asText();
            int axis = c.get(1).asInt();
            double value = d(c.get(2));
            double gap = d(c.get(3));
            double want = d(c.get(4));
            double got = frame(id).centre(axis, value, gap);
            Double java = centreExcluded(c);
            if (java != null) {
                if (got != java || got == want) {
                    failures.add(id + " axis " + axis + " value " + value + " gap " + gap + ": got " + got + ", Java"
                            + " gives " + java + " and C " + want + "; update CENTRE_EXCLUDED");
                }
            } else if (got != want) {
                failures.add(id + " axis " + axis + " value " + value + " gap " + gap + ": got " + got + ", C gives "
                        + want);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void abbrevMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("ABBREV_CASES")) {
            String id = c.get(0).asText();
            int axis = c.get(1).asInt();
            String fmt = c.get(2).asText();
            String str1 = c.get(3).isNull() ? null : c.get(3).asText();
            String str2 = c.get(4).asText();
            int want = c.get(5).asInt();
            int got = frame(id).abbrev(axis, fmt, str1, str2);
            if (got != want) {
                failures.add(id + " axis " + axis + " \"" + fmt + "\" " + str1 + " \"" + str2 + "\": got " + got
                        + ", C gives " + want);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** {@code fields} cases where Java differs from C, as {@code id, axis, fmt, text, maxfld}. */
    private static final Object[][] FIELDS_EXCLUDED = {};

    private static boolean fieldsExcluded(String id, int axis, String fmt, String text, int maxfld) {
        for (Object[] x : FIELDS_EXCLUDED) {
            if (Arrays.equals(x, new Object[] {id, axis, fmt, text, maxfld})) {
                return true;
            }
        }
        return false;
    }

    /** The {@code (start, length)} of each field, as the probe prints them. */
    private static int[][] spans(FieldSplit split) {
        int[][] out = new int[split.count()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = new int[] {split.start(i), split.length(i)};
        }
        return out;
    }

    @Test
    void fieldsMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : DATA.get("FIELDS_CASES")) {
            String id = c.get(0).asText();
            int axis = c.get(1).asInt();
            String fmt = c.get(2).asText();
            String text = c.get(3).asText();
            int maxfld = c.get(4).asInt();
            if (fieldsExcluded(id, axis, fmt, text, maxfld)) {
                continue;
            }
            JsonNode wantSpans = c.get(5);
            int[][] want = new int[wantSpans.size()][];
            for (int i = 0; i < want.length; i++) {
                want[i] = new int[] {
                    wantSpans.get(i).get(0).asInt(), wantSpans.get(i).get(1).asInt()
                };
            }
            double wantValue = d(c.get(6));
            FieldSplit got = frame(id).fields(axis, fmt, text, maxfld);
            if (!Arrays.deepEquals(spans(got), want) || got.value != wantValue) {
                failures.add(id + " axis " + axis + " \"" + fmt + "\" \"" + text + "\" max " + maxfld + ": got "
                        + Arrays.deepToString(spans(got)) + " " + got.value + ", C gives " + Arrays.deepToString(want)
                        + " " + wantValue);
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** Each excluded case is still in the corpus and still differs from C. */
    @Test
    void fieldsExcludedCasesStillDifferFromC() {
        for (Object[] x : FIELDS_EXCLUDED) {
            boolean found = false;
            for (JsonNode c : DATA.get("FIELDS_CASES")) {
                found |= c.get(0).asText().equals(x[0]) && c.get(3).asText().equals(x[3]);
            }
            assertTrue(found, Arrays.toString(x) + " is not in the corpus");
        }
    }

    @Test
    void fieldsWithLeadingSpacesEndAtTheLastNonBlank() {
        FieldSplit split = new Frame(1).fields(1, "%g", "  -7 ", 20);
        assertEquals(1, split.count());
        assertEquals(2, split.start(0));
        assertEquals(2, split.length(0));
        assertEquals(-7.0, split.value);
    }

    /**
     * A sky value missing a separator its Format names has no fields. C dereferenced a null
     * pointer here before it was fixed, so there is no C case to compare with.
     */
    @Test
    void skyFieldsWithoutANamedSeparatorFindNone() {
        SkyFrame f = new SkyFrame();
        FieldSplit split = f.fields(1, "hms", "12:34", 3);
        assertEquals(0, split.count());
        assertEquals(BAD, split.value);
        assertEquals(0, f.abbrev(1, "hms", "12", "12:34:56"));
    }

    /**
     * A TimeFrame's date centre across a month end is the start of the next month, the calendar
     * boundary inside the window.
     */
    @Test
    void timeCentreAcrossAMonthIsTheStartOfTheNextMonth() {
        assertEquals(56018.0, timeFrame("time_iso").centre(1, 56000.37, 30.0));
    }

    /**
     * A Region's {@code fields} reaches its Frame's Axis object, as C's does, so a Region on a
     * TimeFrame splits a date as a plain axis would, finding nothing, where the TimeFrame itself
     * reads it.
     */
    @Test
    void regionFieldsBypassTimeFrameDateSplitting() {
        String date = "2012-03-14 08:52:48";
        Frame region = frame("box_time_iso");
        FieldSplit viaRegion = region.fields(1, "iso.0", date, 20);
        FieldSplit plain = new Frame(1).fields(1, "iso.0", date, 20);
        assertArrayEquals(spans(plain), spans(viaRegion));
        assertEquals(plain.value, viaRegion.value);
        FieldSplit direct = timeFrame("time_iso").fields(1, "iso.0", date, 20);
        assertNotEquals(viaRegion.value, direct.value);
    }

    /**
     * A TimeFrame's date centre of a bad value, which formats as {@code <bad>} with no numeric
     * field to compare, is the value itself, as in C.
     */
    @Test
    void timeCentreOfABadValueIsTheValue() {
        assertEquals(BAD, timeFrame("time_iso").centre(1, BAD, 1.0));
    }

    /**
     * A gap that is not finite, or so small that its power of ten underflows, cannot be made nice:
     * C converts a NaN or infinite ratio to {@code int} there, which is undefined, and Java reports
     * a bad parameter.
     */
    @Test
    void gapThatCannotBeMadeNiceIsAnError() {
        Frame plain = frame("basic2");
        for (double gap : new double[] {
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MIN_VALUE, 2 * Double.MIN_VALUE
        }) {
            AstException e = assertThrows(AstException.class, () -> plain.gap(1, gap, new int[1]), "gap " + gap);
            assertEquals(AstException.AST__BDPAR, e.getStatus(), "gap " + gap);
        }
        AstException e = assertThrows(
                AstException.class, () -> timeFrame("time_iso").gap(1, Double.POSITIVE_INFINITY, new int[1]));
        assertEquals(AstException.AST__BDPAR, e.getStatus());
    }

    /**
     * A CmpFrame's {@code centre} on an axis of its second component lends that axis's own Format,
     * so a component whose Format is not a date is centred as a plain axis whatever the first
     * component's Format is. C lends the Format of the axis of the CmpFrame that has the axis's
     * number in its component (a C bug, {@code docs/c-library-bugs.md}), so it centres the second
     * TimeFrame here as a date, 55986; there is no C value to compare with.
     */
    @Test
    void cmpFrameCentreLendsTheFormatOfTheAxisItself() {
        CmpFrame cmp = new CmpFrame(timeFrame("time_iso"), new TimeFrame());
        assertEquals(55987.0, cmp.centre(1, 56000.37, 1.0));
        assertEquals(56000.0, cmp.centre(2, 56000.37, 1.0));
    }
}
